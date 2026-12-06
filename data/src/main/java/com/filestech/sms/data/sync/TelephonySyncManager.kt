package com.filestech.sms.data.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.blocking.BlockedNumberSystem
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.SQLITE_HOST_PARAM_LIMIT
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.repository.ConversationMirror
import com.filestech.sms.data.sms.TelephonyReader
import com.filestech.sms.di.ApplicationScope
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.repository.BlockedNumberRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v1.1.1 sync manager — cursor-based, single-flight, no ContentObserver.
 *
 * The richer ContentObserver-driven variant kept triggering an opaque KSP `PROCESSING_ERROR`
 * during the v1.1 build that we could not isolate. Until kotlinc surfaces a real error, the
 * live-arrival path is covered by the `SmsDeliverReceiver` + `MmsDownloadedReceiver`, and a
 * 12 h `TelephonySyncWorker` plays safety-net.
 *
 * What this class still owns:
 *  - **First-run bulk import** triggered from [start] when [AdvancedSettings.lastSyncedSmsId] is
 *    still `0L` (fresh install or post-panic wipe). One Room transaction per page of 500 rows,
 *    so a 5000-message inbox commits in ~10 batches without flooding the UI with intermediate
 *    invalidations.
 *  - **On-demand delta sync** via [requestSync] — reads `content://sms` with `_ID > cursor`,
 *    bulk-imports the delta, advances + persists the cursor. Called by `MainActivity`'s pull-to-
 *    refresh and by the `TelephonySyncWorker`.
 *  - **Single-flight gate**: a `Mutex` serializes concurrent calls so two pull-to-refreshes
 *    cannot race and double-import the same rows. Idempotency is also enforced by the UNIQUE
 *    index on `messages.telephony_uri` (`OnConflictStrategy.IGNORE`), but the mutex avoids the
 *    wasted I/O.
 */
@Singleton
class TelephonySyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val telephonyReader: TelephonyReader,
    private val mirror: ConversationMirror,
    private val messageDao: MessageDao,
    private val conversationDao: com.filestech.sms.data.local.db.dao.ConversationDao,
    // v1.27.2 (audit externe 2026-08-04 #6) — transaction Room pour [reconcileDeletions] :
    // suppression + recalcul des aperçus atomiques, même recette que `purgeHistoryNow` (H9).
    private val database: AppDatabase,
    // v1.28.7 — un message effacé côté système par une autre application ne doit pas rester
    // lisible dans le volet : la réconciliation annule les notifications de ce qu'elle retire.
    private val notifications: com.filestech.sms.domain.notification.ConversationNotificationCanceller,
    private val blockedRepo: BlockedNumberRepository,
    private val blockedSystem: BlockedNumberSystem,
    private val phoneIdentity: com.filestech.sms.data.sms.PhoneIdentity,
    /**
     * v1.8.0 (audit bug "numéros bloqués importés") — la blocklist système était
     * mirror-ée vers Room **uniquement** au cold-start (`MainApplication.onCreate`).
     * Conséquence : sur fresh install d'un user qui était sur Samsung Messages avec
     * des numéros bloqués via le Téléphone Samsung (qui posent dans
     * `BlockedNumberContract` AOSP standard), si SMS Tech n'avait pas encore le
     * rôle SMS-default au cold-start, `listSystemBlocked()` retournait empty
     * (lecture refusée par l'OS). Une fois le rôle accordé, le mirror n'était
     * plus jamais re-tenté tant que l'app n'était pas redémarrée. Les
     * conversations des numéros bloqués étaient donc importées sans filtre puis
     * persistaient indéfiniment.
     *
     * Le fix : appeler `importFromSystem()` (qui mirror la blocklist ET purge
     * les conversations matching) au début de chaque `runSync()`. Idempotent et
     * rapide (~50 ms typique d'après doc `MainApplication.kt`).
     */
    private val blockedNumbersImporter: com.filestech.sms.data.blocking.BlockedNumbersImporter,
    // 2026-11-06 (issue #76) — les destinataires des MMS importés avant la v15.
    private val rattrapageDestinataires: RattrapageDestinatairesMms,
    // 2026-11-06 — fils de groupe du fournisseur : import en groupe, et réparation des imports d'avant.
    private val filsDeGroupe: FilsDeGroupe,
    // 2026-11-19 (issue #98) — la copie système des MMS reçus, sous le verrou de la synchronisation.
    private val copieMmsRecus: CopieMmsRecus,
    private val journalCopies: JournalCopiesMms,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    sealed interface State {
        data object Idle : State
        data class Running(val isFirstRun: Boolean, val importedSoFar: Int) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Serializes sync work. `tryLock` semantics elsewhere would silently drop a refresh request;
     * we prefer to *queue* (await the lock) so the user-visible state machine always converges,
     * but the queue depth is naturally bounded by Mutex's single-waiter behaviour combined with
     * the conflated dispatch from the receivers/worker.
     */
    private val syncMutex = Mutex()

    @Volatile private var started: Boolean = false

    /**
     * v1.27.2 (audit Codex du 2026-08-05, C-03 / C-04) — URI vues absentes du fournisseur a la
     * passe PRECEDENTE.
     *
     * Une suppression n'est appliquee qu'a la deuxieme observation consecutive de l'absence, sur
     * deux lectures separees dans le temps. Deux requetes consecutives contre le meme fournisseur
     * ne sont pas deux observations independantes ; deux passes espacees le sont bien davantage.
     *
     * Memoire de processus, delibrement : la perdre au redemarrage ne coute qu'une passe de plus
     * avant de converger — l'erreur penche du bon cote.
     */
    @Volatile private var pendingDeletion: Set<String> = emptySet()

    /**
     * 2026-12-02 (L4) — l'empreinte du fournisseur ([TelephonyReader.snapshotSmsFingerprint]) prise juste avant la
     * dernière lecture complète. [reconcileDeletions] ne relit pas tout tant qu'aucune suppression n'a pu avoir lieu
     * depuis ([DeletionReconciliation.suppressionPossible]). Mémoire de processus comme [pendingDeletion] : un
     * processus qui démarre relit une fois.
     */
    @Volatile private var empreinteRapprochee: TelephonyReader.SmsFingerprint? = null

    /** `SystemClock.elapsedRealtime()` de la dernière relecture complète, cf. [RELECTURE_COMPLETE_MAX_MS]. */
    @Volatile private var instantRelectureComplete: Long = 0L

    /**
     * 2026-12-02 (relecture GPT du point L4) — une suppression vue une première fois attend sa seconde constatation
     * ([pendingDeletion]), et rien ne garantit qu'une passe vienne : dans un profil secondaire qui ne reçoit plus rien
     * et qu'on n'ouvre pas, le message effacé dans le profil principal restait affiché, sa notification aussi.
     * L'appelant qui le peut programme alors une passe de confirmation (`ArriveesDuProfilPrincipalWorker`). Pas une
     * minuterie dans ce processus : Android le gèle dix secondes après la passe (mesuré, Android 16), et elle ne
     * partirait qu'au dégel.
     */
    fun aDesSuppressionsEnAttente(): Boolean = pendingDeletion.isNotEmpty()

    /**
     * Called from [com.filestech.sms.MainApplication.onCreate]. Idempotent — the `started` guard
     * keeps repeated calls (Application instances on configuration change, defensive call from
     * `TelephonySyncWorker.doWork`) cheap.
     *
     * Kicks off an initial bulk import in the background when the cursor is still zero. We do
     * NOT await it: the UI lights up empty for a brief moment, then the first batch commits and
     * the `ConversationDao.observe` Flow re-emits with the imported rows. Awaiting here would
     * block `Application.onCreate` on a potentially 5 s import.
     */
    fun start() {
        if (started) return
        started = true
        Timber.i("TelephonySyncManager.start()")
        if (!hasReadSmsPermission()) {
            Timber.i("READ_SMS not granted yet; skipping initial import (will retry on requestSync)")
            return
        }
        appScope.launch { runSync(reason = "start") }
    }

    fun stop() {
        // Cursor-based sync has no live resources to release. Kept for API symmetry with the
        // historical ContentObserver variant — callers in `MainApplication` / future tests
        // expect `stop()` to exist.
        Timber.i("TelephonySyncManager.stop()")
    }

    /**
     * Queues a delta sync. Safe to call from any thread / context (broadcast receiver, worker,
     * pull-to-refresh). The actual work is dispatched on [io] inside the mutex.
     */
    fun requestSync(reason: String) {
        if (!hasReadSmsPermission()) {
            Timber.i("requestSync(%s) skipped — no READ_SMS", reason)
            return
        }
        appScope.launch { runSync(reason = reason) }
    }

    /**
     * 2026-11-27 (issue #98, profil secondaire) — la synchronisation de [requestSync], mais ATTENDUE : l'appelant lit
     * ce qu'elle a importé dès son retour (`ArriveesDuProfilPrincipal`, qui notifie les arrivées d'un profil
     * secondaire).
     */
    suspend fun synchroniserMaintenant(reason: String) {
        if (!hasReadSmsPermission()) {
            Timber.i("synchroniserMaintenant(%s) skipped — no READ_SMS", reason)
            return
        }
        // Dans la portée de l'application, comme [requestSync] : l'arrêt du travail qui attend (WorkManager) ne coupe
        // pas une synchronisation partagée en plein import, qui laissait l'état « en cours » affiché (relecture
        // Claude, M3).
        appScope.async(io) { runSync(reason = reason) }.await()
    }

    /**
     * 2026-11-19 (issue #98) — recopie dans `content://mms` les MMS reçus qui n'y sont pas encore, cf.
     * [CopieMmsRecus]. Appelé par le traitement d'un MMS reçu, juste après son écriture chez nous : les autres
     * profils le voient sans attendre la passe suivante. Sous le même verrou que l'import, qui ne peut donc pas lire
     * une copie avant qu'elle soit reliée à son message.
     */
    fun copierMmsRecus() {
        if (!hasReadSmsPermission()) return
        appScope.launch(io) { syncMutex.withLock { copierMmsRecusSousVerrou() } }
    }

    /**
     * À appeler sous [syncMutex]. Un échec n'arrête rien : le passage suivant reprend.
     *
     * 2026-11-19 (relecture Claude, 2e vague) — un passage qui a écrit des copies en programme un second, juste après
     * le délai de vérification du journal : une copie dont le message a été supprimé pendant qu'on la reliait est
     * effacée en une minute et demie, et non au prochain passage venu (jusqu'à douze heures), pendant lesquelles les
     * autres profils pouvaient l'importer.
     */
    private suspend fun copierMmsRecusSousVerrou() {
        runCatching { copieMmsRecus.copier(depuis = debutDeLaCopieDesMmsRecus()) }
            .onSuccess { relies ->
                if (relies > 0) {
                    appScope.launch(io) {
                        kotlinx.coroutines.delay(CopieMmsRecus.DELAI_VERIFICATION_MS + MARGE_VERIFICATION_MS)
                        copierMmsRecus()
                    }
                }
            }
            .onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Timber.w(it, "Copie systeme des MMS recus en echec")
            }
    }

    /**
     * 2026-11-19 (issue #98) — le début de la copie système des MMS reçus, posé au premier passage de cette version :
     * les MMS reçus avant ne sont pas recopiés (cf. [CopieMmsRecus]). Une marge couvre un MMS arrivé pendant le
     * démarrage, avant ce premier passage.
     */
    private suspend fun debutDeLaCopieDesMmsRecus(): Long {
        val pose = settings.flow.first().advanced.copieMmsRecusDepuis
        if (pose > 0L) return pose
        val debut = System.currentTimeMillis() - MARGE_DEBUT_COPIE_MS
        settings.update { s -> s.copy(advanced = s.advanced.copy(copieMmsRecusDepuis = debut)) }
        return debut
    }

    private suspend fun runSync(reason: String) = withContext(io) {
        if (syncMutex.isLocked) {
            // A sync is already in-flight; the new call will await its turn. We log here so the
            // logcat shows back-pressure, not silent waits.
            Timber.i("runSync(%s) waiting for in-flight sync", reason)
        }
        syncMutex.withLock {
            // v1.8.0 fix — mirror system blocklist into Room AT THE START of every sync.
            // Critical for the fresh-install case where the user grants SMS-default role
            // AFTER the first cold-start sync: at that first sync `listSystemBlocked()`
            // returned empty (no role yet), the messages were imported unfiltered, and
            // the blocklist mirror was never retried until app restart. Now each sync
            // re-mirrors + re-purges, so the very first `requestSync("permission granted")`
            // after the user accepts the SMS role purges any blocked conversation that
            // slipped in during the role-less import. Idempotent: re-running on every
            // tick is cheap (~50 ms) when nothing has changed.
            //
            // Wrapped in runCatching so a blocklist failure (provider quirks on OEM ROMs)
            // never blocks the SMS sync itself — silent log + continue.
            // v1.28.4 — le miroir de la liste noire est étranglé ; une première synchronisation
            // (ou une resynchronisation complète, curseur remis à zéro) le force.
            val miroirForce = settings.flow.first().advanced.lastSyncedSmsId == 0L
            runCatching { blockedNumbersImporter.importFromSystem(force = miroirForce) }
                .onFailure {
                    Timber.w(it, "runSync(%s): system blocklist mirror failed; continuing", reason)
                }

            // Read a fresh cursor snapshot inside the lock; another concurrent caller may have
            // just advanced it.
            val advanced = settings.flow.first().advanced
            val current = advanced.lastSyncedSmsId
            val isFirstRun = current == 0L
            // 2026-11-27 (issue #98) — la première passe des MMS, distincte de celle des SMS
            // ([estUnePremierePasseMms]).
            val premierePasseMms = estUnePremierePasseMms(current, advanced.mmsImportCompleted)
            _state.value = State.Running(isFirstRun = isFirstRun, importedSoFar = 0)
            Timber.i("runSync(%s) starting; cursor=%d firstRun=%b", reason, current, isFirstRun)

            // MMS import : the SMS-cursor delta (below) doesn't catch `content://mms` rows
            // and re-reading the entire MMS table on every sync would be wasteful. We trigger
            // it when EITHER the cursor is still zero (first install) OR Room currently has
            // zero MMS rows (reinstall under a different package id — typical when switching
            // from the debug-suffixed package to the release package, the SMS cursor in the
            // release DataStore was populated by a previous install while Room is fresh).
            // Idempotent: telephony_uri UNIQUE + OnConflictStrategy.IGNORE.
            // v1.27.2 (audit Codex du 2026-08-05, P-10) — 🔴 `hasAnyMms` ne prouve RIEN d'autre
            // qu'une page écrite.
            //
            // L'import écrit page par page. Une exception après la première page laissait
            // `hasAnyMms = true` et, le curseur SMS avançant juste après, `isFirstRun = false` :
            // `needsMmsImport` devenait faux et **les pages restantes n'étaient jamais relues**.
            // L'historique MMS restait durablement amputé, sans que rien ne le signale.
            //
            // Le marqueur ci-dessous est la seule preuve de complétion, et il n'est posé qu'après
            // la DERNIÈRE page. Tant qu'il manque, on rejoue — l'insertion est idempotente.
            val hasAnyMms = runCatching { messageDao.hasAnyMms() }.getOrDefault(false)
            // 2026-11-27 (issue #98) — plus `isFirstRun` : depuis le marqueur, il ne valait plus que dans un profil
            // sans aucun SMS (curseur des SMS toujours à zéro), où il refaisait l'import complet à chaque passe.
            val needsMmsImport = !advanced.mmsImportCompleted || !hasAnyMms
            // 2026-11-19 (issue #98) — AVANT tout import : une copie interrompue avant son lien est retrouvée et reliée
            // ici, au lieu d'être importée comme un second exemplaire.
            copierMmsRecusSousVerrou()
            // 2026-11-06 — les fils de groupe du fournisseur, lus une fois par passe quand un import complet ou la
            // réparation en a besoin. Une synchronisation ordinaire ne les lit que si elle a des SMS à importer (plus
            // bas). `null` = illisible : l'import range alors comme avant, et la réparation attend le passage suivant.
            val filsLus = if (needsMmsImport || isFirstRun || !advanced.groupThreadsRegroupedV1300) {
                filsDeGroupe.lire()
            } else {
                null
            }
            val fils = filsLus.orEmpty()
            if (needsMmsImport) {
                runCatching {
                    // v1.2.4 audit P3: paged read + per-chunk insert. The previous
                    // `readAllMms()` materialised the entire MMS table (with all part bytes
                    // resolved) in memory before the first Room insert — a power user with
                    // 500+ MMS spiked RSS by 200-400 MB and held the dispatch queue for
                    // 5-10 s. The chunk size is 200, balancing transaction lock duration
                    // against per-page overhead.
                    var imported = 0
                    // 2026-11-19 (issue #98) — le curseur des NOUVEAUX MMS, pris AVANT la lecture : une ligne écrite
                    // pendant l'import sera relue par la passe suivante (sans doublon : index unique).
                    val plusGrandAvant = telephonyReader.plusGrandIdMms()
                    // 2026-11-19 (issue #98) — ni une ligne non terminée (brouillon, envoi en cours, copie en écriture :
                    // elle entre en liste d'attente, cf. [CurseurMms]), ni une copie de chez nous pas encore vérifiée.
                    val nonTerminees = ArrayList<Long>()
                    // Journal illisible : pas d'import cette passe (il n'est pas déclaré complet, il sera rejoué).
                    val exclues = copiesNonVerifiees() ?: return@runCatching
                    // 2026-11-06 (issue #76) — la clé d'identité rapproche les destinataires d'un envoi groupé.
                    val identite = phoneIdentity.snapshot()
                    val complete = telephonyReader.readMmsBatched(pageSize = 200, cle = identite::key) { lue ->
                        val (enCours, terminees) = lue.partition { it.status == MessageStatus.PENDING }
                        nonTerminees += enCours.map { it.telephonyId }
                        val page = terminees.filterNot { it.telephonyId in exclues }
                        // v1.8.0 (post-audit fix badges fresh install S24) — au 1er
                        // sync (Room vide), tous les messages historiques sont
                        // considérés comme déjà vus. Sans ça, l'user voit des
                        // badges sur des messages parfois vieux de plusieurs jours/
                        // mois à la 1ʳᵉ ouverture, alors qu'il les a évidemment
                        // déjà lus dans son ancienne app SMS. Comportement aligné
                        // sur Google Messages / Samsung Messages.
                        // Les vrais nouveaux MMS arrivent ensuite via
                        // `MmsDownloadedReceiver` avec `read=false` → badge normal.
                        val pageForImport = if (premierePasseMms) {
                            page.map { it.copy(read = true) }
                        } else page
                        mirror.bulkImportMmsFromTelephony(pageForImport, fils)
                        imported += pageForImport.size
                    }
                    // 🔴 v1.27.2 (audit Codex du 2026-08-05, C-05) — LE RETOUR NE PROUVAIT RIEN.
                    //
                    // La premiere version posait le marqueur des que `readMmsBatched` revenait
                    // normalement. Or un `resolver.query(...)` rendant `null` — fournisseur
                    // indisponible, permission retiree — faisait sortir `?.use {}` sans rien
                    // executer, et la fonction revenait justement... normalement. L'historique MMS
                    // restait ampute DE FACON PERMANENTE, puisque les passes suivantes sautent
                    // alors l'import. Le meme motif que `readAllSmsIds()` rendant un tableau vide
                    // sur echec : le jumeau qui n'avait pas ete corrige.
                    //
                    // `readMmsBatched` rend desormais un drapeau explicite : curseur principal,
                    // adresses et parts doivent TOUS avoir ete lus pour qu'il vaille `true`.
                    // 2026-11-19 (issue #98) — sans le plus grand identifiant, le curseur des nouveaux MMS ne pourrait
                    // être posé qu'au maximum de la passe suivante, et tout ce qui est écrit entre-temps serait sauté
                    // (relecture Claude) : l'import n'est pas déclaré complet, il sera rejoué.
                    if (complete && plusGrandAvant != null) {
                        val maintenant = System.currentTimeMillis()
                        settings.update { s ->
                            s.copy(
                                advanced = s.advanced.copy(
                                    mmsImportCompleted = true,
                                    lastSyncedMmsId = maxOf(s.advanced.lastSyncedMmsId, plusGrandAvant),
                                    // Dédoublonnée et bornée, comme l'attente de l'import des nouveaux MMS (GPT, 2e vague).
                                    mmsNonTermines = CurseurMms.ajouter(
                                        s.advanced.mmsNonTermines.mapNotNull(IdDate::decoder),
                                        nonTerminees,
                                        maintenant,
                                    ).mapTo(HashSet()) { it.encoder() },
                                ),
                            )
                        }
                    } else {
                        Timber.w(
                            "runSync(%s) import MMS INCOMPLET (lecture fournisseur partielle) — rejeu au prochain passage",
                            reason,
                        )
                    }
                    if (imported > 0) {
                        Timber.i("runSync(%s) imported %d MMS rows (firstRun=%b hasAnyMms=%b)", reason, imported, isFirstRun, hasAnyMms)
                    } else {
                        Timber.i("runSync(%s) MMS import: 0 rows in system provider", reason)
                    }
                }.onFailure {
                    // v1.27.2 (relecture Gemini du 2026-08-05) — une annulation n'est PAS un
                    // échec. `runCatching` attrape `Throwable`, donc `CancellationException`
                    // comprise : une mise en veille pendant l'import était journalisée comme
                    // « MMS import failed » et la coroutine continuait comme si de rien n'était,
                    // alors qu'elle est censée s'arrêter. Le motif a déjà mordu sur ce dépôt.
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Timber.w(it, "MMS import failed")
                }
            }
            // 2026-11-06 (issue #76) — une tranche du rattrapage des destinataires à chaque passe ; ne lit
            // plus rien une fois l'historique regardé. Son échec n'arrête pas la synchronisation des SMS.
            runCatching {
                val identite = phoneIdentity.snapshot()
                val regardees = rattrapageDestinataires.rattraper(identite::key)
                if (regardees > 0) Timber.i("runSync(%s) destinataires MMS regardes : %d", reason, regardees)
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Timber.w(it, "Rattrapage des destinataires MMS en echec")
            }
            // 2026-11-06 — réparation UNIQUE des fils de groupe que l'import d'avant la 1.30.0 a versés dans la 1-à-1
            // d'un de leurs membres. Après l'import des MMS, avant celui des SMS : ceux-ci trouvent alors le
            // `thread_id` du groupe déjà tenu par sa conversation.
            if (!advanced.groupThreadsRegroupedV1300 && filsLus != null) {
                runCatching {
                    if (filsDeGroupe.regrouper(filsLus)) {
                        settings.update { s -> s.copy(advanced = s.advanced.copy(groupThreadsRegroupedV1300 = true)) }
                    }
                }.onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Timber.w(it, "Regroupement des fils de groupe en echec")
                }
            }
            // Union the Room mirror with a fresh read of the system blocklist. The Room snapshot
            // covers app-initiated blocks; the live system read covers entries the user already
            // had in Téléphone / Samsung Messages before the importer had a chance to mirror them.
            // v1.26.1 (audit H4) — `blockKey()` des DEUX côtés, plus `phoneSuffix8()`. Jumeau
            // exact de [TelephonySyncWorker] : voir là-bas le détail des deux effets (perte
            // silencieuse et définitive de messages d'un numéro NON bloqué qui partage ses
            // 8 derniers chiffres avec un numéro bloqué ; et blocage inopérant sur les
            // expéditeurs alphanumériques, dont la clé se réduisait à la chaîne vide).
            // v1.27.2 (audit Codex du 2026-08-05, C-08) — formes BRUTES et comparaison
            // region-aware. Les cles de neuf chiffres confondaient `+33612345678` et
            // `+15612345678` ; la ligne du tiers etait filtree ET son identifiant franchissait
            // quand meme le curseur, donc le message etait perdu pour de bon.
            // 2026-11-19 (issue #98) — extrait dans [filtreListeNoire], que l'import des MMS du worker partage.
            val isBlockedAddress = filtreListeNoire(reason)

            var imported = 0
            var skipped = 0
            // Relecture Claude du 2026-11-06 — un fil de groupe apparu depuis le dernier import n'est tenu par aucune
            // conversation : sans ses membres, ses SMS retomberaient dans la 1-à-1 de l'adresse de leur première
            // ligne. Lus à la première page qui importe, une fois par passe. Jumeau de `TelephonySyncWorker`.
            var filsPourLesSms: Map<Long, List<String>>? = filsLus
            // 2026-12-02 — un identifiant de SMS redonné à un autre message, cf. [IdentifiantsRedonnes].
            val depart = if (isFirstRun) {
                current
            } else {
                rattraperLesIdentifiantsRedonnes(current, isBlockedAddress) {
                    filsPourLesSms ?: filsDeGroupe.lire().orEmpty().also { filsPourLesSms = it }
                }
            }
            val newCursor = try {
                telephonyReader.readSmsSince(sinceId = depart, pageSize = 500) { page ->
                    val filtered = page.filterNot { isBlockedAddress(it.entity.address) }
                    skipped += page.size - filtered.size
                    if (filtered.isNotEmpty()) {
                        // v1.8.0 (post-audit fix badges fresh install S24) — au
                        // 1er sync, on force `read = true` sur tous les messages
                        // historiques. Sinon l'user voit des badges sur des
                        // messages vieux de plusieurs jours/mois à l'ouverture
                        // initiale (le système Android conserve `READ=0` pour
                        // les messages jamais notifiés "lus" par une app SMS,
                        // ce qui est très fréquent après changement d'app).
                        // Les vrais nouveaux SMS arrivent ensuite via
                        // `SmsDeliverReceiver` avec `read=false` → badge normal.
                        val entitiesForImport = if (isFirstRun) {
                            filtered.map { it.entity.copy(read = true) }
                        } else {
                            filtered.map { it.entity }
                        }
                        val filsDesSms = filsPourLesSms ?: filsDeGroupe.lire().orEmpty().also { filsPourLesSms = it }
                        mirror.bulkImportFromTelephony(entitiesForImport, filsDesSms)
                        imported += filtered.size
                    }
                    _state.value = State.Running(isFirstRun = isFirstRun, importedSoFar = imported)
                }
            } catch (t: Throwable) {
                Timber.w(t, "runSync(%s) failed", reason)
                _state.value = State.Idle
                return@withLock
            }
            if (newCursor != current) {
                settings.update { s ->
                    s.copy(advanced = s.advanced.copy(lastSyncedSmsId = newCursor))
                }
                Timber.i("runSync(%s) done; imported=%d skipped(blocked)=%d cursor=%d→%d", reason, imported, skipped, current, newCursor)
            } else {
                Timber.i("runSync(%s) done; no new rows (skipped(blocked)=%d)", reason, skipped)
            }
            // 2026-11-19 (issue #98) — APRÈS les SMS : la même liste noire, et les fils de groupe déjà lus.
            if (!needsMmsImport) {
                importerNouveauxMms(reason, isBlockedAddress) {
                    filsPourLesSms ?: filsDeGroupe.lire().orEmpty().also { filsPourLesSms = it }
                }
            }
            reconcileDeletions()
            // Après le rapprochement : c'est lui qui confirme qu'aucun message d'ici ne survit à un fournisseur vidé.
            noterUnFournisseurVide()
            _state.value = State.Idle
        }
    }

    /**
     * 2026-11-19 (issue #98) — **la part MMS de la synchronisation, pour le worker de 12 h** : copie des MMS reçus et
     * import des nouveaux MMS, sous le même verrou et par les mêmes fonctions que [runSync]. Le worker n'importait
     * que les SMS : un profil où l'application ne s'ouvre pas ne recevait jamais ses MMS en arrière-plan, et une copie
     * dont le lancement avait été tué attendait la prochaine ouverture (relectures des trois modèles).
     */
    suspend fun synchroniserMms(reason: String) = withContext(io) {
        if (!hasReadSmsPermission()) return@withContext
        syncMutex.withLock {
            copierMmsRecusSousVerrou()
            // L'import complet reste l'affaire de [runSync], qui le rejouera ; ici, seulement les nouveaux. La
            // condition ne dépend que de l'import complet des MMS — pas du curseur des SMS, qui peut rester à zéro
            // sur un téléphone sans SMS (relecture GPT, 2e vague).
            if (settings.flow.first().advanced.mmsImportCompleted) {
                importerNouveauxMms(reason, filtreListeNoire(reason)) { filsDeGroupe.lire().orEmpty() }
            }
        }
    }

    /**
     * La liste noire du système et de l'application, en une fonction (v1.26.1 H4, v1.27.2 C-08 : formes BRUTES et
     * comparaison region-aware). 2026-11-19 — extraite de [runSync] pour [synchroniserMms].
     */
    private suspend fun filtreListeNoire(reason: String): (String) -> Boolean {
        // Union the Room mirror with a fresh read of the system blocklist. The Room snapshot
        // covers app-initiated blocks; the live system read covers entries the user already
        // had in Téléphone / Samsung Messages before the importer had a chance to mirror them.
        // v1.26.1 (audit H4) — `blockKey()` des DEUX côtés, plus `phoneSuffix8()`. Jumeau
        // exact de [TelephonySyncWorker] : voir là-bas le détail des deux effets (perte
        // silencieuse et définitive de messages d'un numéro NON bloqué qui partage ses
        // 8 derniers chiffres avec un numéro bloqué ; et blocage inopérant sur les
        // expéditeurs alphanumériques, dont la clé se réduisait à la chaîne vide).
        // v1.27.2 (audit Codex du 2026-08-05, C-08) — formes BRUTES et comparaison
        // region-aware. Les cles de neuf chiffres confondaient `+33612345678` et
        // `+15612345678` ; la ligne du tiers etait filtree ET son identifiant franchissait
        // quand meme le curseur, donc le message etait perdu pour de bon.
        // 2026-12-06 — une annulation n'est plus prise pour « aucun numéro bloqué » : seule la suspension suivante
        // empêchait d'importer avec une liste vide les messages d'un numéro bloqué.
        val roomBlocked = runCatchingCancellable { blockedRepo.blockedRawSnapshot() }.getOrDefault(emptyList())
        val systemBlocked = runCatching { blockedSystem.listSystemBlocked() }.getOrDefault(emptyList())
        Timber.i(
            "runSync(%s) blocked sources: room=%d system=%d",
            reason,
            roomBlocked.size,
            systemBlocked.size,
        )
        return phoneIdentity.snapshot().blockedMatcher(roomBlocked + systemBlocked)
    }

    /**
     * 2026-11-19 (issue #98) — les copies de MMS reçus pas encore vérifiées : aucun import de ce profil ne les prend.
     * `null` si le journal ne se lit pas : l'import attend alors la passe suivante, plutôt que de les laisser passer
     * (contrôle de cohérence). Une annulation remonte.
     */
    private suspend fun copiesNonVerifiees(): Set<Long>? =
        runCatchingCancellable { journalCopies.lire().mapTo(HashSet()) { it.id } }
            .onFailure { Timber.w(it, "Journal des copies MMS illisible : import reporte") }
            .getOrNull()

    /**
     * 2026-11-19 (issue #98, plusieurs profils) — **importe les MMS apparus dans `content://mms` depuis la passe
     * précédente**, comme `readSmsSince` le fait pour les SMS.
     *
     * L'import des MMS ne tournait qu'une fois (`mmsImportCompleted`) : un MMS écrit ensuite par un autre profil du
     * téléphone — envoyé depuis ce profil, ou reçu par le profil principal ([CopieMmsRecus]) — n'arrivait jamais
     * ici. Les nôtres sont relus aussi, et écartés par [ConversationMirror.bulkImportMmsFromTelephony] : un envoi
     * par son `mms_system_id`, une réception par son lien ; une copie pas encore vérifiée l'est ici.
     *
     * Le curseur ne saute rien : une ligne non terminée entre en liste d'attente et s'importe une fois terminée
     * ([CurseurMms]). Une installation qui avait déjà fait son import complet pose le curseur en relisant les
     * [RELECTURE_A_LA_MISE_A_JOUR_MS] derniers jours seulement : de quoi prendre les copies qu'un autre profil a
     * écrites avant que celui-ci ne s'ouvre sur la nouvelle version, sans relire tout l'historique — relire ferait
     * revenir les MMS supprimés ici dont la copie système a résisté. Curseur et attente n'avancent qu'après une
     * lecture complète.
     */
    private suspend fun importerNouveauxMms(
        reason: String,
        estBloquee: (String) -> Boolean,
        fils: suspend () -> Map<Long, List<String>>,
    ) {
        runCatching {
            val advanced = settings.flow.first().advanced
            val maintenant = System.currentTimeMillis()
            val curseur = if (advanced.lastSyncedMmsId >= 0L) {
                advanced.lastSyncedMmsId
            } else {
                curseurDeDepart(maintenant) ?: return@runCatching
            }
            val attente = advanced.mmsNonTermines.mapNotNull(IdDate::decoder)
            val nouveaux = telephonyReader.lireEtatsMmsApres(curseur) ?: return@runCatching
            val etatsDeLAttente = telephonyReader.lireEtatsMms(attente.map { it.id }) ?: return@runCatching
            val avance = CurseurMms.avancer(curseur, nouveaux, attente, etatsDeLAttente, maintenant)
            val exclues = copiesNonVerifiees() ?: return@runCatching
            var importes = 0
            val identite = phoneIdentity.snapshot()
            val importer: suspend (List<TelephonyReader.MmsImportRow>) -> Unit = { page ->
                val gardes = page.filterNot { it.telephonyId in exclues || estBloquee(it.address) }
                if (gardes.isNotEmpty()) {
                    mirror.bulkImportMmsFromTelephony(gardes, fils())
                    importes += gardes.size
                }
            }
            // Une ligne terminée mais illisible (sans adresse, ou vide) est peut-être encore en cours d'écriture par
            // une autre application — AOSP écrit la ligne avant ses adresses : elle repasse UNE fois par l'attente
            // (relecture Claude, 2e vague). Relue par son identifiant et toujours illisible, elle n'y revient pas.
            val illisibles = ArrayList<Long>()
            val lire: suspend (TelephonyReader.TrancheMms, ((Long) -> Unit)?) -> Boolean = { tranche, surIgnoree ->
                telephonyReader.readMmsBatched(
                    pageSize = 200,
                    cle = identite::key,
                    tranche = tranche,
                    surIgnoree = surIgnoree,
                    onPage = importer,
                )
            }
            var complete = avance.jusqua <= curseur ||
                lire(TelephonyReader.TrancheMms.entre(curseur, avance.jusqua)) { illisibles += it }
            for (lot in avance.aImporter.chunked(TelephonyReader.LOT_IDS)) {
                if (!lire(TelephonyReader.TrancheMms.parmi(lot), null)) complete = false
            }
            if (complete) {
                val attente = CurseurMms.ajouter(avance.attente, illisibles, maintenant)
                settings.update { s ->
                    s.copy(
                        advanced = s.advanced.copy(
                            lastSyncedMmsId = maxOf(s.advanced.lastSyncedMmsId, avance.jusqua),
                            mmsNonTermines = attente.mapTo(HashSet()) { it.encoder() },
                        ),
                    )
                }
            }
            Timber.i(
                "runSync(%s) nouveaux MMS : %d importe(s), curseur %d -> %d, %d en attente%s",
                reason,
                importes,
                curseur,
                avance.jusqua,
                avance.attente.size,
                if (complete) "" else " (lecture incomplete, rien d'avance)",
            )
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Timber.w(it, "runSync(%s) import des nouveaux MMS en echec", reason)
        }
    }

    /**
     * 2026-11-19 (issue #98) — le curseur d'une installation qui avait déjà fait son import complet : juste avant la
     * PLUS PETITE ligne datée des [RELECTURE_A_LA_MISE_A_JOUR_MS] derniers jours ; sans ligne récente, au bout du
     * fournisseur. `null` = lecture impossible ; la passe suivante réessaie.
     *
     * Pas « la plus grande ligne plus ancienne » (relecture Claude, 2e vague) : les identifiants ne suivent pas les
     * dates — une application de sauvegarde qui restaure de vieux MMS leur donne de grands identifiants, et le curseur
     * aurait sauté par-dessus les lignes récentes qu'on voulait justement relire.
     */
    private fun curseurDeDepart(maintenant: Long): Long? {
        val toutes = telephonyReader.lireEtatsMmsApres(0L) ?: return null
        val limiteSec = (maintenant - RELECTURE_A_LA_MISE_A_JOUR_MS) / 1000L
        val premiereRecente = toutes.filter { it.dateSec >= limiteSec }.minOfOrNull { it.id }
        return if (premiereRecente != null) premiereRecente - 1 else toutes.maxOfOrNull { it.id } ?: 0L
    }

    /**
     * v1.26.1 (audit F6) — passe de réconciliation des suppressions.
     *
     * Le triptyque `listMirroredTelephonyUris` / `readAllSmsIds` / `deleteByTelephonyUris`
     * existait, complet, avec **zéro appelant** — alors que les trois KDoc affirmaient la
     * fonctionnalité implémentée. Conséquence : un SMS effacé depuis une autre application ou
     * depuis les réglages système restait visible indéfiniment ici, l'utilisateur croyant l'avoir
     * supprimé.
     *
     * ⚠️ C'est la passe la plus dangereuse de l'application : elle EFFACE des messages. Trois
     * garde-fous, chacun bloquant, parce que ce chemin naïf détruit toute la base :
     *
     *  1. **SMS uniquement.** `listMirroredTelephonyUris()` rend aussi les URI de MMS
     *     (`ConversationMirror` écrit `content://mms/<id>`), or `readAllSmsIds()` ne lit que
     *     `content://sms`. Sans ce filtre, TOUS les MMS miroités seraient vus comme supprimés.
     *  2. **Jamais sur une lecture impossible.** `readAllSmsIds()` rend désormais `null` quand la
     *     requête échoue (permission retirée en cours de route, fournisseur indisponible) et un
     *     tableau vide quand le fournisseur est réellement vide — v1.27.2, audit Codex P-09. Les
     *     deux étaient indiscernables, et le repli échouait du mauvais côté sur le seul chemin de
     *     l'application qui efface. `null` interdit toute suppression ; un fournisseur vidé est
     *     traité comme une suppression massive, donc soumis à la règle 5.
     *  3. **Découpage sous la limite SQLite** de 999 paramètres hôtes.
     *
     * v1.27.2 (audit externe 2026-08-04 #6) — 4ᵉ règle : **toute suppression recalcule les
     * aperçus**, dans la même transaction (même contrat que `deleteMessage` v1.24.0 et
     * `purgeHistoryNow` H9).
     *
     * ⚠️ Le recalcul est **CIBLÉ** sur les seules conversations touchées, relevées avant le
     * `DELETE`. La première version employait `refreshAllConversationPreviewsAfterPurge`, qui
     * réécrit TOUTES les conversations depuis `messages.body` : une suppression dans un fil
     * vidait alors l'aperçu d'un MMS sans légende situé dans un fil **étranger** à l'opération.
     * Défaut trouvé par la relecture Codex, figé par `ReconcileDeletionsPreviewTest`.
     *
     * Le coffre est déjà exclu par la requête elle-même (`c.in_vault = 0`) : ses messages
     * n'existent que dans notre base et n'ont rien à réconcilier.
     */
    private suspend fun reconcileDeletions() {
        if (!hasReadSmsPermission()) return
        runCatching {
            // 2026-12-02 (point L4 de l'audit de la 1.32.0) — rien à relire si aucune suppression n'a pu avoir lieu
            // depuis la dernière lecture complète, et si aucune n'attend sa seconde constatation. Chaque écriture
            // dans le stockage partagé (un message lu, envoyé, reçu) déclenchait cette relecture entière, du
            // fournisseur et de la base, jusque dans chaque profil secondaire.
            // Une relecture complète au moins toutes les [RELECTURE_COMPLETE_MAX_MS] de vie du processus, quoi que dise
            // l'empreinte : le filet de ses angles morts (relecture GPT), qu'un processus qui redémarre relit de toute
            // façon.
            val empreinte = telephonyReader.snapshotSmsFingerprint()
            val maintenant = SystemClock.elapsedRealtime()
            val relectureDue = maintenant - instantRelectureComplete > RELECTURE_COMPLETE_MAX_MS
            if (pendingDeletion.isEmpty() && !relectureDue &&
                !DeletionReconciliation.suppressionPossible(empreinteRapprochee, empreinte)
            ) {
                empreinteRapprochee = empreinte
                return@runCatching
            }
            val mirrored = messageDao.listMirroredTelephonyUris()
                .filter { it.startsWith(SMS_URI_PREFIX) }
            if (mirrored.isEmpty()) {
                // Plus aucune ligne à rapprocher : une suppression en attente n'a plus d'objet (relecture GPT).
                pendingDeletion = emptySet()
                empreinteRapprochee = empreinte
                instantRelectureComplete = maintenant
                return@runCatching
            }
            // v1.27.2 (audit Codex du 2026-08-05, P-09) — GARDE-FOU 2, RÉÉCRIT.
            //
            // Il refusait toute suppression sur une lecture vide, parce que `readAllSmsIds()`
            // rendait un tableau vide aussi bien sur un fournisseur vide que sur une requête
            // échouée. La lecture distingue désormais les deux : `null` = on n'a rien pu lire.
            val systemIds = telephonyReader.readAllSmsIds()
            if (systemIds == null) {
                Timber.w("reconcileDeletions: lecture du fournisseur impossible — rien supprime")
                return@runCatching
            }
            // L'empreinte précède la lecture : une suppression faite entre les deux se verra à la passe suivante.
            empreinteRapprochee = empreinte
            instantRelectureComplete = maintenant
            Timber.i("reconcileDeletions: lecture complete (%d SMS au fournisseur)", empreinte.count)
            // v1.27.2 (audit Codex du 2026-08-05, P-09) — GARDE-FOU 5 : PROPORTIONNALITÉ,
            // **CONFIRMÉE PAR UNE SECONDE LECTURE** au lieu d'un refus définitif.
            //
            // Le principe reste : une lecture partielle mais non vide franchit toutes les autres
            // gardes, et tout ce qui manque à la page passe alors pour supprimé côté système. Ce
            // chemin efface définitivement des messages valides ; la conséquence est irréversible.
            //
            // 🔴 Mais la première version se contentait de REFUSER, et ne convergeait donc jamais.
            // Une suppression parfaitement légitime — 80 SMS sur 100 effacés depuis une autre
            // application — produisait le même refus à chaque passe, indéfiniment. Les messages
            // supprimés, potentiellement sensibles, restaient affichés ici et dans les aperçus,
            // jusqu'à ce que de nouveaux SMS diluent assez le ratio. Une garde de sécurité qui
            // fige durablement des données que l'utilisateur a voulu effacer n'est pas une
            // sécurité, c'est une fuite.
            //
            // La règle devient donc : au-delà du seuil — ou sur un fournisseur devenu vide, qui en
            // est le cas extrême — on redemande la liste complète. Deux lectures indépendantes qui
            // rendent EXACTEMENT le même ensemble ne peuvent raisonnablement pas être deux
            // troncatures identiques ; c'est la signature d'un fournisseur qui dit vrai. Si elles
            // divergent, on refuse cette passe et la suivante retentera — l'opération converge
            // dans les deux cas.
            val alive = HashSet<String>(systemIds.size)
            systemIds.forEach { alive += "$SMS_URI_PREFIX$it" }
            if (mirrored.none { it !in alive }) {
                pendingDeletion = emptySet()
                return@runCatching
            }
            // 🔴 v1.27.2 (audit Codex du 2026-08-05, C-03 / C-04) — LE RATIO N'EST PLUS UNE PREUVE.
            //
            // Deux défauts se cachaient derrière lui :
            //
            //  - il ne se déclenchait qu'AU-DESSUS de 50 %. Une lecture partielle rendant 60
            //    identifiants sur 100 donnait `gone = 40`, soit 40 % : aucune confirmation, et
            //    **40 messages parfaitement valides étaient effacés définitivement** ;
            //  - la seconde lecture censée confirmer n'était pas une observation indépendante.
            //    Même fournisseur, même projection, même processus, quelques millisecondes
            //    d'écart : une troncature déterministe se reproduit à l'identique et validait la
            //    suppression du reste.
            //
            // On ne déduit donc plus rien d'une absence dans une liste. Chaque ligne candidate est
            // interrogée par son **URI canonique** — une question fermée, insensible à la
            // pagination — et il faut en plus qu'elle soit vue absente sur **deux passes
            // distinctes** avant d'être effacée. Ne rien supprimer se rattrape toujours ; effacer à
            // tort, jamais.
            // La decision entiere vit dans [DeletionReconciliation], volontairement PURE : ce
            // chemin est le seul de l'application qui efface des messages, et il etait
            // integralement derriere un `ContentResolver`, donc hors de portee de tout test JVM.
            // C'est exactement la ou les deux defauts C-03 et C-04 ont vecu.
            val decision = DeletionReconciliation.decide(
                mirrored = mirrored,
                aliveUris = alive,
                pending = pendingDeletion,
                probe = { uri ->
                    val id = uri.removePrefix(SMS_URI_PREFIX).toLongOrNull()
                    if (id == null) true else telephonyReader.smsExists(id)
                },
            )
            pendingDeletion = decision.nextPending
            if (decision.deferred > 0) {
                Timber.i(
                    "reconcileDeletions: %d candidat(s) reportes a la passe suivante (budget de sondes)",
                    decision.deferred,
                )
            }
            if (decision.unverified > 0) {
                Timber.w(
                    "reconcileDeletions: %d absence(s) NON prouvee(s) ligne a ligne — lecture globale probablement incomplete",
                    decision.unverified,
                )
            }
            val gone = decision.toDelete
            if (gone.isEmpty()) {
                Timber.i(
                    "reconcileDeletions: %d suppression(s) en attente d une seconde passe",
                    decision.nextPending.size,
                )
                return@runCatching
            }
            // v1.27.2 (audit externe 2026-08-04 #6) — suppression ET recalcul des aperçus dans
            // la MÊME transaction. Ce chemin était le troisième jumeau oublié du correctif
            // v1.24.0 de `deleteMessage` (déjà porté à `purgeHistoryNow` en v1.26.1 H9) : il
            // effaçait les lignes sans jamais toucher `conversations.last_message_preview`,
            // qui conservait donc le CORPS EN CLAIR d'un message supprimé côté système — et
            // `last_message_at` faussait le tri. Définitivement, de surcroît :
            // `repairStaleConversationPreviews` est one-shot et déjà consommée sur les
            // installations existantes. La transaction n'est pas du zèle : sans elle, une mort
            // du processus entre le DELETE et le refresh recrée exactement l'état permanent
            // que H9 a fermé — au tour suivant `gone` serait vide et le refresh jamais rejoué.
            val removed = retirerLesLignes(gone)
            Timber.i("reconcileDeletions: %d local row(s) dropped (deleted system-side)", removed)
        }.onFailure { Timber.w(it, "reconcileDeletions failed") }
    }

    /**
     * 2026-12-02 — **un identifiant de SMS redonné à un autre message** ([IdentifiantsRedonnes]). Sous [syncMutex],
     * juste avant l'import incrémental :
     *  1. le curseur redescend sous le plus grand identifiant du fournisseur s'il le dépasse ;
     *  2. les [IdentifiantsRedonnes.FENETRE] identifiants sous lui, et ceux au-dessus, sont relus et comparés à nos
     *     lignes de même adresse ;
     *  3. une ligne qui tient l'adresse d'un AUTRE message est retirée par [retirerLesLignes], qui épargne le Coffre ;
     *     celle du Coffre qui reste n'est que détachée de l'adresse (elle effacerait sinon chez Android le message
     *     d'un autre) ;
     *  4. le nouveau message sous le curseur est importé, à travers la liste noire ; au-dessus, l'import le fera.
     *
     * Un échec n'arrête rien : l'import repart du curseur, comme avant.
     *
     * @return le curseur de départ de l'import incrémental.
     */
    private suspend fun rattraperLesIdentifiantsRedonnes(
        curseur: Long,
        estBloque: (String) -> Boolean,
        fils: suspend () -> Map<Long, List<String>>,
    ): Long = runCatchingCancellable {
        val depart = IdentifiantsRedonnes.curseurRattrape(curseur, telephonyReader.snapshotSmsFingerprint())
        val examines = ArrayList<TelephonyReader.DeltaRow>()
        telephonyReader.readSmsSince(sinceId = maxOf(0L, depart - IdentifiantsRedonnes.FENETRE)) { examines += it }
        val adresses = examines.mapNotNull { it.entity.telephonyUri }
        val locaux = adresses.chunked(SQLITE_HOST_PARAM_LIMIT).flatMap { messageDao.findByTelephonyUris(it) }
        val decision = IdentifiantsRedonnes.decide(examines, locaux, depart)
        if (decision.aRetirer.isNotEmpty()) {
            val nouveaux = decision.aImporter.filterNot { estBloque(it.address) }
            val filsDesSms = if (nouveaux.isEmpty()) emptyMap() else fils()
            var detachees = 0
            // Retrait, détachement et import dans UNE transaction (relecture GPT) : un échec entre le retrait et
            // l'import perdait le nouveau message pour de bon — sous le curseur, et sans plus d'ancienne ligne pour
            // prouver le remplacement à la passe suivante.
            val retirees = retirerLesLignes(decision.aRetirer) {
                val auCoffre = decision.aRetirer.chunked(SQLITE_HOST_PARAM_LIMIT)
                    .flatMap { messageDao.findByTelephonyUris(it) }
                auCoffre.forEach { messageDao.detacherDuSysteme(it.id) }
                detachees = auCoffre.size
                if (nouveaux.isNotEmpty()) mirror.bulkImportFromTelephony(nouveaux, filsDesSms)
            }
            Timber.i(
                "Identifiants SMS redonnes : %d ligne(s) retiree(s), %d detachee(s) au coffre, %d importee(s)",
                retirees,
                detachees,
                nouveaux.size,
            )
        }
        if (depart != curseur) Timber.i("Curseur SMS redescendu sous le fournisseur : %d -> %d", curseur, depart)
        depart
    }.getOrElse {
        Timber.w(it, "Identifiants SMS redonnes : examen impossible, import depuis le curseur")
        curseur
    }

    /**
     * 2026-12-02 (relecture GPT) — **un fournisseur vidé** : le SMS suivant y reprend l'identifiant 1, sous le curseur.
     * Le curseur passe à [IdentifiantsRedonnes.CURSEUR_FOURNISSEUR_VIDE] quand [IdentifiantsRedonnes.fournisseurVide]
     * le prouve. L'empreinte d'abord, qui ne coûte rien : la liste complète n'est lue que sur un fournisseur qui se dit
     * vide. Les adresses comptées sont celles hors du Coffre : [MessageDao.listMirroredTelephonyUris] l'exclut dans sa
     * requête, et une ligne du Coffre garde la sienne sans copie système (relecture GPT).
     */
    private suspend fun noterUnFournisseurVide() {
        runCatchingCancellable {
            val curseur = settings.flow.first().advanced.lastSyncedSmsId
            if (curseur <= 0L || telephonyReader.snapshotSmsFingerprint().count != 0) return@runCatchingCancellable
            val vide = IdentifiantsRedonnes.fournisseurVide(
                idsDuFournisseur = telephonyReader.readAllSmsIds(),
                smsMiroites = messageDao.listMirroredTelephonyUris().count { it.startsWith(SMS_URI_PREFIX) },
            )
            if (!vide) return@runCatchingCancellable
            settings.update { s ->
                if (s.advanced.lastSyncedSmsId <= 0L) {
                    s
                } else {
                    s.copy(advanced = s.advanced.copy(lastSyncedSmsId = IdentifiantsRedonnes.CURSEUR_FOURNISSEUR_VIDE))
                }
            }
            Timber.i("Fournisseur SMS vide : curseur %d -> %d", curseur, IdentifiantsRedonnes.CURSEUR_FOURNISSEUR_VIDE)
        }.onFailure { Timber.w(it, "Fournisseur SMS vide : vérification impossible, curseur inchangé") }
    }

    /**
     * Retire les lignes de ces adresses système, aperçus, compteurs, conversations vidées et notifications compris.
     * Le Coffre est épargné dans la requête même ([MessageDao.deleteByTelephonyUris]). Extrait le 2026-12-02 de
     * [reconcileDeletions], que [rattraperLesIdentifiantsRedonnes] partage.
     *
     * @param ensuite exécuté dans la MÊME transaction, après le retrait : tout ou rien.
     * @return le nombre de lignes retirées.
     */
    private suspend fun retirerLesLignes(gone: List<String>, ensuite: suspend () -> Unit = {}): Int {
        var removed = 0
        var retires: List<com.filestech.sms.data.local.db.dao.MessageRef> = emptyList()
        database.withTransaction {
            // v1.27.2 (relecture Codex 2026-08-04) — recalcul CIBLÉ, et non plus global.
            //
            // La première version appelait `refreshAllConversationPreviewsAfterPurge()`,
            // qui réécrit l'aperçu de TOUTES les conversations à partir de
            // `messages.body`. Or pour un MMS sans légende, `body` est VIDE : le libellé
            // utile (« 🖼️ photo.jpg », sujet…) vit uniquement dans
            // `conversations.last_message_preview`, posé à l'insertion par
            // `ConversationMirror.touchConversation`. Une suppression dans le fil B vidait
            // donc l'aperçu du fil A, parfaitement étranger à l'opération.
            //
            // On relève les conversations concernées AVANT le `DELETE` — après, les lignes
            // n'existent plus — et on ne recalcule que celles-là.
            val affected = gone.chunked(SQLITE_HOST_PARAM_LIMIT)
                .flatMap { batch -> messageDao.findConversationIdsByTelephonyUris(batch) }
                .toSet()
            // v1.28.7 — les messages eux-mêmes, lus pour la même raison que `affected` : après
            // le DELETE ils n'existent plus, et leurs notifications seraient orphelines.
            retires = gone.chunked(SQLITE_HOST_PARAM_LIMIT)
                .flatMap { batch -> messageDao.findRefsByTelephonyUris(batch) }
            gone.chunked(SQLITE_HOST_PARAM_LIMIT).forEach { batch ->
                removed += messageDao.deleteByTelephonyUris(batch)
            }
            if (removed > 0) {
                affected.forEach { convId ->
                    messageDao.refreshConversationPreview(convId)
                    // v1.27.2 (test appareil du 2026-08-05) — l'apercu ne suffisait pas.
                    //
                    // Constate en supprimant une conversation depuis Google Messages sur le
                    // S9 : la ligne `messages` partait bien, mais la conversation restait
                    // affichee avec un badge « 1 » de non-lu et une date au 1er janvier 1970.
                    // Un badge qui annonce un message que l'utilisateur ne peut plus ouvrir,
                    // et une coquille en tete de liste. Aucun test JVM ne pouvait le voir :
                    // il fallait regarder l'ecran.
                    conversationDao.recomputeUnreadCount(convId)
                    val vide = conversationDao.deleteIfEmpty(convId)
                    if (vide > 0) {
                        Timber.i("reconcileDeletions: conversation %d devenue vide, retiree", convId)
                    }
                }
            }
            ensuite()
        }
        // Après la transaction, et au mieux : une annulation de notification qui échoue ne défait rien.
        if (removed > 0) {
            val parConversation = retires.groupBy({ it.conversationId }, { it.id })
            runCatchingCancellable { notifications.cancelForMessages(parConversation) }
                .onFailure { Timber.w(it, "Notifications des messages retires non annulees") }
        }
        return removed
    }

    private fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    private companion object {
        /** v1.26.1 (audit F6) — seules les lignes SMS sont réconciliables, cf. [reconcileDeletions]. */
        const val SMS_URI_PREFIX = "content://sms/"

        /** 2026-11-19 (issue #98) — cf. [debutDeLaCopieDesMmsRecus]. */
        const val MARGE_DEBUT_COPIE_MS = 10L * 60L * 1_000L

        /** 2026-11-19 (issue #98) — cf. [copierMmsRecusSousVerrou]. */
        const val MARGE_VERIFICATION_MS = 30L * 1_000L

        /** 2026-12-02 — la plus longue durée, dans un même processus, sans relecture complète des SMS. */
        const val RELECTURE_COMPLETE_MAX_MS = 24L * 60L * 60L * 1_000L

        /** 2026-11-19 (issue #98) — cf. [curseurDeDepart] ; la même fenêtre que la copie (`CopieMmsRecus.FENETRE_MS`). */
        const val RELECTURE_A_LA_MISE_A_JOUR_MS = CopieMmsRecus.FENETRE_MS
    }
}

/**
 * 2026-11-27 (issue #98) — **la première passe des MMS** d'une installation, ou celle qui suit « Resynchroniser » (qui
 * remet les deux marqueurs à zéro) : les MMS de l'historique y sont importés marqués lus.
 *
 * Le curseur des SMS seul ne suffisait pas : dans un profil sans AUCUN SMS, il reste à zéro, et CHAQUE passe était
 * une première — chaque MMS reçu, recopié par le profil principal, arrivait marqué lu : ni pastille, ni rien à
 * notifier. Mesuré sur un émulateur à deux utilisateurs dont le second n'avait aucun SMS. L'import complet des MMS,
 * une fois fait, prouve qu'une passe a déjà eu lieu.
 *
 * Pour les SMS, la règle reste le seul curseur : si leur premier import échoue après celui des MMS, la passe
 * suivante doit encore marquer lu leur historique.
 */
internal fun estUnePremierePasseMms(curseurSms: Long, importMmsComplet: Boolean): Boolean =
    curseurSms == 0L && !importMmsComplet
