package com.filestech.sms.system.startup

import android.content.Context
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.dao.AttachmentDao
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.repository.ApercuDeMedia
import com.filestech.sms.data.repository.ConversationMirror
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.settings.AdvancedSettings
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the one-shot cold-start migrations that **open the SQLCipher database**.
 *
 * v1.24.0 — before this collaborator, `MainApplication.onCreate` launched three of these as
 * separate `appScope.launch` blocks, each with its own `settingsRepository.flow.first()` read.
 * They all hit the same encrypted database, so running them in parallel produced only lock
 * contention, and every cold start re-read the settings three times just to check flags that were
 * usually already set.
 *
 * Here they run **sequentially, after a single settings read**, and — the real win — a global
 * guard ([AdvancedSettings.startupDbMigrationsDone]) lets an up-to-date install return **without
 * opening SQLCipher at all**. Each migration keeps its own flag as the source of truth; the global
 * guard is only set once all three individual flags are, so it can never skip work that has not
 * actually completed.
 *
 * The lighter cold-start repairs that never touch the database (emergency-state repair, monotonic
 * drift, blocklist import) stay in `MainApplication`: moving them here would add risk without any
 * database-contention benefit.
 *
 * The DAOs are [Lazy] because this class is resolved from `MainApplication` on the main thread; a
 * direct injection would provision `AppDatabase` there. [run] is called from an IO coroutine, where
 * `get()` is safe.
 */
@Singleton
class StartupMigrations @Inject constructor(
    private val settings: SettingsRepository,
    private val messageDao: Lazy<MessageDao>,
    private val conversationDao: Lazy<ConversationDao>,
    private val attachmentDao: Lazy<AttachmentDao>,
    private val conversationMirror: Lazy<ConversationMirror>,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /**
     * Runs every pending database migration, then records completion globally.
     *
     * Must be called from a background coroutine — it opens SQLCipher, which the caller must never
     * do on the main thread (cf. `LegacyZeroKeyRekey`).
     */
    suspend fun run() = withContext(io) {
        val advanced = runCatching { settings.flow.first().advanced }.getOrNull() ?: return@withContext

        // v1.24.0 — réparation one-shot des aperçus de conversation périmés par des suppressions
        // sous ≤ 1.23.4. INDÉPENDANTE de la garde globale : elle doit tourner même sur une install
        // déjà migrée qui passe à 1.24.0. Ciblée (ne touche que les conversations dont le dernier
        // message a été supprimé), donc sûre à exécuter une fois.
        if (!advanced.staleConversationPreviewsRepairedV1240) {
            runCatching {
                val fixed = messageDao.get().repairStaleConversationPreviews()
                settings.update { s ->
                    s.copy(advanced = s.advanced.copy(staleConversationPreviewsRepairedV1240 = true))
                }
                if (fixed > 0) Timber.i("Repaired %d stale conversation preview(s)", fixed)
            }.onFailure { Timber.w(it, "stale conversation preview repair failed") }
        }

        // 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-05 / LP-07) — DEUX REPARATIONS QUI DOIVENT
        // TOURNER SUR UN PARC DEJA MARQUE.
        //
        // Elles sont placees AVANT le court-circuit global, comme la reparation des apercus
        // ci-dessus, et pour la meme raison : une installation VICTIME des deux defauts a
        // precisement deja tous les anciens drapeaux a `true`. C est la signature du probleme, pas
        // son absence. Les gader derriere `startupDbMigrationsDone` revenait a ne jamais reparer
        // les bases que ces correctifs visent.
        runCatching { repairIdentityDedupV1272(advanced) }
            .onFailure { Timber.w(it, "v1.27.2 identity dedup repair failed") }
        runCatchingCancellable { purgeEmptyConversations(advanced) }
            .onFailure { Timber.w(it, "empty conversations purge failed") }

        // 2026-12-19 (v1.35.0, Santiago) — les aperçus « 🖼️ out-…jpg » déjà écrits. AVANT le court-circuit, pour la
        // raison écrite au-dessus : le parc visé l'a déjà à `true`.
        runCatchingCancellable { retirerLesNomsDeFichierDesApercusV1350(advanced) }
            .onFailure { Timber.w(it, "v1.35.0 media preview file names repair failed") }

        // v1.28.12 (S7) — le format de réaction du parc existant, ramené une fois au défaut de
        // la v1.14.4. Ici encore AVANT le court-circuit, et pour la raison déjà écrite au-dessus :
        // le parc visé est précisément celui qui a tous les anciens drapeaux à `true`. Ne touche
        // pas la base — c'est une seule écriture DataStore.
        runCatching {
            // La langue RÉSOLUE de l'application : elle suit la langue par application (API 33+)
            // quand il y en a une, la langue système sinon — donc exactement celle dans laquelle
            // l'utilisateur lit ses écrans, et celle qui dit si la forme française a du sens.
            val langue = context.resources.configuration.locales[0].language
            if (settings.migrerFormatDeReaction(langue)) {
                Timber.i("v1.28.12 migration: reaction format READABLE_FR -> EMOJI_WITH_QUOTE")
            }
        }.onFailure { Timber.w(it, "v1.28.12 reaction format migration failed") }

        // Global short-circuit: an up-to-date install does no migration work and never opens the
        // database. This is the whole point of the consolidation.
        if (advanced.startupDbMigrationsDone) return@withContext

        runCatching { unreadResetV180(advanced) }
            .onFailure { Timber.w(it, "v1.8.0 migration unreadResetV180 failed") }
        runCatching { migrateAttachmentsToFilesDirIfNeeded(advanced) }
            .onFailure { Timber.w(it, "v1.14.7 attachments migration failed") }
        runCatching { dedupeSameNumberConversations(advanced) }
            .onFailure { Timber.w(it, "dedupeSameNumberConversations failed") }

        maybeMarkAllDone()
    }

    /**
     * Sets the global short-circuit only when all three individual flags are set. Re-reads the
     * settings once (the flags may have flipped during this run). Safe by construction: a migration
     * still pending keeps its own flag false, so the guard stays off and we re-run next cold start.
     */
    private suspend fun maybeMarkAllDone() {
        runCatching {
            val a = settings.flow.first().advanced
            val allDone = a.unreadResetV180 && a.attachmentsMovedToFilesDirV147 && a.dedupSameNumberV1230
            if (allDone && !a.startupDbMigrationsDone) {
                settings.update { s -> s.copy(advanced = s.advanced.copy(startupDbMigrationsDone = true)) }
            }
        }.onFailure { Timber.w(it, "startupDbMigrationsDone flag update failed") }
    }

    // ---------------------------------------------------------------------------------------------
    // Migration bodies — moved VERBATIM from MainApplication (v1.24.0). Only the injected
    // collaborator names changed; the logic and audit history are unchanged.
    // ---------------------------------------------------------------------------------------------

    /**
     * v1.8.0 (post-audit fix unread badges) — purge l'état legacy v1.7.1 : marque tous les
     * INCOMING lus + recompute les compteurs. Le flag `unreadResetV180` empêche le rejeu.
     */
    private suspend fun unreadResetV180(advanced: AdvancedSettings) {
        if (advanced.unreadResetV180) return
        val touched = messageDao.get().markAllIncomingAsRead()
        conversationDao.get().recomputeAllUnreadCounts()
        settings.update { s -> s.copy(advanced = s.advanced.copy(unreadResetV180 = true)) }
        Timber.i(
            "v1.8.0 migration unreadResetV180 done: marked %d incoming messages as read",
            touched,
        )
    }

    /**
     * 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-05) — rejoue la déduplication avec **l'identité
     * région-aware corrigée**.
     *
     * `dedupSameNumberV1230` ne peut pas servir de garde : une installation victime du défaut l'a
     * déjà à `true`. Elle avait comparé les numéros sur une région lue **avant hydratation** —
     * donc souvent celle de la SIM au lieu du réglage — conclu que la base était propre, et posé le
     * drapeau. Le correctif d'identité ne rejouait jamais là où il servait.
     *
     * Le drapeau n'est posé que si la passe rend `false`, c'est-à-dire si plus rien n'a été
     * fusionné : tant qu'elle travaille encore, on rejoue au démarrage suivant. Même contrat que
     * la passe d'origine, nouveau numéro de version.
     */
    private suspend fun repairIdentityDedupV1272(advanced: AdvancedSettings) {
        if (advanced.identityDedupRepairedV1272) return
        val merged = conversationMirror.get().dedupeSameNumberConversations()
        if (!merged) {
            settings.update { s -> s.copy(advanced = s.advanced.copy(identityDedupRepairedV1272 = true)) }
            Timber.i("v1.27.2 identity dedup repair: base propre")
        } else {
            Timber.i("v1.27.2 identity dedup repair: doublons fusionnes, rejeu au prochain demarrage")
        }
    }

    /**
     * 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-07) — retire les conversations **coquilles** déjà
     * créées avant le correctif.
     *
     * Le nettoyage ajouté à `reconcileDeletions` ne s'applique qu'aux conversations dont un message
     * vient d'être supprimé. Une coquille déjà vide n'a plus aucun message : elle ne peut donc plus
     * être candidate, et restait affichée indéfiniment — sans aperçu, datée du 1ᵉʳ janvier 1970.
     *
     * ⚠️ Mêmes gardes que [ConversationDao.deleteIfEmpty] : brouillon, envoi programmé, Coffre.
     * « Aucun message » ne veut pas dire « rien à perdre ».
     *
     * 2026-12-23 (Santiago, v1.35.0) — rejouée UNE fois de plus, sous [AdvancedSettings.emptyConversationsPurgedV2] :
     * supprimer le dernier message d'une conversation (« Supprimer » sur sa notification, ou dans le fil) en
     * laissait une autre, datée de 1970, jusqu'au correctif de `ConversationEraser.eraseMessage`. Le nouveau drapeau
     * suffit à la décider ; l'ancien est posé avec lui, la passe étant la même. Elle garde désormais aussi les
     * coquilles qui portent un réglage (épinglée, en sourdine, nom, couleur, photo), cf.
     * [ConversationDao.deleteAllEmptyConversations].
     */
    private suspend fun purgeEmptyConversations(advanced: AdvancedSettings) {
        if (advanced.emptyConversationsPurgedV2) return
        val removed = conversationDao.get().deleteAllEmptyConversations()
        settings.update { s ->
            s.copy(advanced = s.advanced.copy(emptyConversationsPurgedV1272 = true, emptyConversationsPurgedV2 = true))
        }
        if (removed > 0) Timber.i("%d conversation(s) coquille(s) retiree(s)", removed)
    }

    /**
     * 2026-12-19 (v1.35.0, Santiago, Galaxy S25) — un MMS envoyé sans texte s'annonçait dans la liste par le nom que
     * l'appli donne au fichier (« 🖼️ out-1797647140292-1941ab2c.jpg »). Les envois n'écrivent plus que le libellé ;
     * cette passe y ramène les aperçus déjà écrits, que seul un nouveau message de la conversation aurait remplacés.
     */
    private suspend fun retirerLesNomsDeFichierDesApercusV1350(advanced: AdvancedSettings) {
        if (advanced.mediaPreviewFileNamesRemovedV1350) return
        val corriges = ApercuDeMedia.retirerLesNomsDeFichier(conversationDao.get())
        settings.update { s -> s.copy(advanced = s.advanced.copy(mediaPreviewFileNamesRemovedV1350 = true)) }
        if (corriges > 0) Timber.i("v1.35.0: %d media preview(s) without file name", corriges)
    }

    /**
     * v1.22.x — dédup one-heal des doublons de conversations du même numéro. On ne mémorise la
     * complétion QUE lorsque la base est propre (retour `false` = rien à fusionner) : tant que la
     * passe fusionne encore des doublons, on re-scanne au prochain cold-start.
     */
    private suspend fun dedupeSameNumberConversations(advanced: AdvancedSettings) {
        if (advanced.dedupSameNumberV1230) return
        val merged = conversationMirror.get().dedupeSameNumberConversations()
        if (!merged) {
            settings.update { s -> s.copy(advanced = s.advanced.copy(dedupSameNumberV1230 = true)) }
        }
    }

    /**
     * v1.14.7 — déplace les attachments MMS reçus de `cacheDir/mms_incoming/` (volatile) vers
     * `filesDir/mms_attachments/` (persistant) et réécrit les `AttachmentEntity.local_uri`.
     *
     * Corps déplacé verbatim ; `cacheDir`/`filesDir` deviennent `context.cacheDir`/`context.filesDir`.
     */
    private suspend fun migrateAttachmentsToFilesDirIfNeeded(advanced: AdvancedSettings) {
        if (advanced.attachmentsMovedToFilesDirV147) return

        val oldDir = File(context.cacheDir, "mms_incoming")
        val newDir = File(context.filesDir, "mms_attachments").apply { mkdirs() }
        // v1.14.7 audit S1 — canonicalFile sur newDir pour le path-traversal check ultérieur.
        val newDirCanonical = runCatching { newDir.canonicalFile }.getOrNull() ?: run {
            Timber.w("v1.14.7 migration: cannot canonicalize newDir %s", newDir.absolutePath)
            return
        }
        val oldPrefixAbs = oldDir.absolutePath + File.separator

        // 2026-12-06 — une lecture impossible n'est plus prise pour « rien à déplacer » : elle posait le drapeau, et la
        // migration n'était jamais retentée. Elle le sera au démarrage suivant.
        val candidates = com.filestech.sms.core.result.runCatchingCancellable {
            attachmentDao.get().findByLocalUriPrefix(oldPrefixAbs)
        }.getOrElse {
            Timber.w(it, "v1.14.7 migration: attachments unreadable, retried at next start")
            return
        }

        if (candidates.isEmpty()) {
            // Pas de migration à faire — on flippe le flag pour éviter de re-tenter à chaque cold-start.
            runCatching {
                settings.update { s -> s.copy(advanced = s.advanced.copy(attachmentsMovedToFilesDirV147 = true)) }
            }
            return
        }

        Timber.i("v1.14.7 attachments migration: %d rows to move from cacheDir to filesDir", candidates.size)

        var moved = 0
        var skipped = 0
        for (att in candidates) {
            val srcFile = File(att.localUri)
            val fileName = srcFile.name
            val dstFile = File(newDir, fileName)
            val dstCanonical = runCatching { dstFile.canonicalFile }.getOrNull()
            if (dstCanonical == null || !dstCanonical.toPath().startsWith(newDirCanonical.toPath())) {
                Timber.w("v1.14.7 migration: path traversal rejected for %s → %s", att.localUri, dstFile.absolutePath)
                continue
            }
            runCatching {
                if (!srcFile.exists()) {
                    // Fichier source disparu (cache déjà clearé par Android) — on flippe quand même
                    // le local_uri vers le nouveau chemin pour ne pas confondre ce row orphelin avec
                    // les futurs MMS reçus qui iront direct dans filesDir.
                    skipped++
                    if (att.localUri != dstFile.absolutePath) {
                        attachmentDao.get().updateLocalUri(att.id, dstFile.absolutePath)
                    }
                    return@runCatching
                }
                if (dstFile.exists()) {
                    // Destination existe déjà (re-migration partielle, ou collision de nom) — on
                    // garde la destination + supprime la source pour ne pas laisser de doublon.
                    runCatching { srcFile.delete() }
                    attachmentDao.get().updateLocalUri(att.id, dstFile.absolutePath)
                    moved++
                    return@runCatching
                }
                val renamed = srcFile.renameTo(dstFile)
                if (!renamed) {
                    // Fallback : copy + delete (cas partition différente, rare sur Android moderne).
                    srcFile.inputStream().use { input ->
                        dstFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    runCatching { srcFile.delete() }
                }
                attachmentDao.get().updateLocalUri(att.id, dstFile.absolutePath)
                moved++
            }.onFailure { Timber.w(it, "v1.14.7 migration: failed to move %s", att.localUri) }
        }

        Timber.i("v1.14.7 attachments migration: moved=%d skipped=%d", moved, skipped)
        runCatching {
            settings.update { s -> s.copy(advanced = s.advanced.copy(attachmentsMovedToFilesDirV147 = true)) }
        }
    }
}
