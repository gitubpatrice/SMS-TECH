package com.filestech.sms.data.repository

import androidx.room.withTransaction
import com.filestech.sms.core.ext.blockKey
import com.filestech.sms.core.ext.stripMmsAddressSuffix
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.SQLITE_HOST_PARAM_LIMIT
import com.filestech.sms.data.local.db.dao.AttachmentDao
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.dao.ScheduledMessageDao
import com.filestech.sms.data.local.db.entity.AttachmentEntity
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.mms.LecteurRetrieveConf
import com.filestech.sms.data.sms.PhoneIdentity
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.mms.DestinatairesMms
import com.filestech.sms.domain.mms.MediaAttachmentSpec
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.model.PhoneAddress.Companion.toCsv
import com.filestech.sms.domain.reaction.IncomingReactionDecoder
import com.filestech.sms.domain.reaction.IncomingReactionDecoder.DecodedReaction.Kind
import com.filestech.sms.domain.reaction.isTapbackImage
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.repository.OutgoingMessageMirror
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single point of truth for inserting an incoming/outgoing message into Room.
 * Keeps the conversation row consistent (lastMessageAt, preview, unreadCount).
 */
@Singleton
class ConversationMirror @Inject constructor(
    private val database: AppDatabase,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val scheduledMessageDao: ScheduledMessageDao,
    private val attachmentDao: AttachmentDao,
    private val contacts: ContactRepository,
    // v1.27.2 (audit Codex, C-07) — le rapprochement de conversation exige la region : neuf
    // chiffres ne portent aucune information de pays.
    private val phoneIdentity: PhoneIdentity,
    // v1.28.7 — la fusion de doublons supprime la conversation victime : ses notifications
    // pointaient ensuite vers une conversation qui n'existe plus.
    private val notifications: com.filestech.sms.domain.notification.ConversationNotificationCanceller,
    @IoDispatcher private val io: CoroutineDispatcher,
) : OutgoingMessageMirror {

    /**
     * Process-wide cache of `address → displayName` lookups. Avoids re-querying the contacts
     * provider for the same phone number across multiple receive/send paths.
     *
     * **v1.3.7 (F5 audit)** — passé de `ConcurrentHashMap` non borné à [android.util.LruCache]
     * borné à [DISPLAY_NAME_CACHE_MAX] (1000) entries. Sur les comptes très anciens (10 ans+ de
     * SMS = 50 000+ messages tous opérateurs, banque, livraisons, 2FA, démarchage), la map
     * pouvait croître jusqu'à plusieurs milliers d'entrées et conserver ces strings ad vitam,
     * sans plafond. 1000 entrées couvre largement le nombre de correspondants distincts d'un
     * utilisateur normal (les expéditeurs alphanumériques type "Free", "INFO", "ORANGE" sont
     * partagés). L'éviction LRU drop les expéditeurs les plus anciens d'abord — donc les
     * conversations actives gardent toujours leur nom résolu en cache chaud.
     *
     * **Thread-safety.** Ce `@Singleton` est invoqué concurremment depuis des threads
     * broadcast-receiver (`SmsDeliverReceiver`, `MmsDownloadedReceiver`), des workers
     * WorkManager (`TelephonySyncWorker.runSync → bulkImportFromTelephony`), et des coroutines
     * Hilt-scoped (`SendSmsUseCase → upsertOutgoingSms`). [android.util.LruCache] est
     * thread-safe (synchronized interne sur `get` / `put` / `evictAll`) — équivalent au
     * `ConcurrentHashMap` précédent côté garantie atomicity.
     *
     * `LruCache` rejette les valeurs `null`, donc on encode "no name found" comme chaîne vide
     * et on retraduit en `null` dans [resolveDisplayName] — le cache négatif reste tout aussi
     * précieux (skip de la requête contacts au second tour).
     */
    private val displayNameCache = android.util.LruCache<String, String>(DISPLAY_NAME_CACHE_MAX)

    private suspend fun resolveDisplayName(rawAddress: String): String? {
        displayNameCache.get(rawAddress)?.let { return if (it.isEmpty()) null else it }
        // v1.28.5 — une annulation ne doit pas EMPOISONNER le cache negatif d'un singleton : le
        // correspondant s'affichait par son numero jusqu'au prochain `refreshContactNames()`.
        val name = com.filestech.sms.core.result
            .runCatchingCancellable { contacts.lookupByPhone(rawAddress)?.displayName }
            .getOrNull()
        // Empty string is our sentinel for "looked up, no match" — keeps `LruCache`
        // happy (it rejects nulls) without losing the negative-cache behaviour.
        displayNameCache.put(rawAddress, name.orEmpty())
        return name
    }

    /**
     * v1.28.3 (audit global, X-08 — mesuré sur le S9) — **le titre d'un GROUPE est la liste des
     * noms de ses membres**, pas de ses numéros. `findOrCreate` laissait `displayName` à `null`
     * pour un groupe en affirmant que « le rendu UI joint les noms côté présentation » ; il
     * joignait les numéros bruts. Ici comme là, un membre inconnu garde son numéro ; `null` si
     * aucun membre n'est un contact — l'écran retombe alors sur les numéros, comme avant.
     */
    private suspend fun nomDeGroupe(addresses: List<PhoneAddress>): String? =
        com.filestech.sms.domain.model.GroupTitle.of(addresses.map { a -> a.raw to resolveDisplayName(a.raw) })

    /**
     * 2026-11-11 (issue #89) — [date] est l'heure d'ARRIVÉE, [dateSent] celle du réseau : les mêmes valeurs que la
     * copie système écrite juste avant (`TelephonyReader.insertInboxSms`), que l'import relit à l'identique.
     */
    suspend fun upsertIncomingSms(
        address: String,
        body: String,
        date: Long,
        dateSent: Long?,
        telephonyUri: String?,
        subId: Int? = null,
    ): Long = withContext(io) {
        database.withTransaction {
            val convId = ensureConversation(listOf(PhoneAddress.of(address)))
            val msg = MessageEntity(
                conversationId = convId,
                telephonyUri = telephonyUri,
                address = address,
                body = body,
                type = MessageType.SMS,
                direction = MessageDirection.INCOMING,
                date = date,
                dateSent = dateSent,
                read = false,
                starred = false,
                status = MessageStatus.RECEIVED,
                errorCode = null,
                subId = subId,
                scheduledAt = null,
                attachmentsCount = 0,
            )
            // v1.26.1 (audit M11) — on distingue une INSERTION RÉELLE d'un conflit ignoré.
            //
            // L'insert est en `IGNORE` sur l'index `UNIQUE(telephony_uri)` et rend `-1` quand la
            // ligne existe déjà — typiquement quand une synchronisation a miroité le même SMS
            // depuis `content://sms` entre l'écriture système du receveur et cet appel. Le retour
            // était ignoré, avec deux effets : le compteur de non-lus était incrémenté une
            // SECONDE fois pour un seul message, et le receveur, ne retrouvant pas `-1` en base,
            // abandonnait la notification — le SMS arrivait sans être signalé.
            //
            // Le chemin en MASSE avait été corrigé pour ce motif exact en v1.8.0 ; le chemin
            // unitaire ne l'avait pas été.
            //
            // 2026-11-10 (issue #87) — le conflit n'est plus supposé être CE message : une ligne périmée
            // qui porte encore l'adresse rendait son id, et le SMS reçu n'était écrit nulle part chez
            // nous. Cf. [insererApresEcritureSysteme].
            val inscription = insererApresEcritureSysteme(msg, corpsSysteme = body)
            // Déjà là (miroité par une synchronisation) : on ne touche pas au compteur.
            if (inscription.nouveau) touchConversation(convId, date, body, deltaUnread = +1)
            // 2026-12-18 (courriel du 2026-12-17) — la conversation revient des Archives, même quand une
            // synchronisation avait miroité ce SMS juste avant : c'est bien un message qui vient d'arriver.
            if (inscription.id > 0L) conversationDao.ressortirDesArchives(convId)
            inscription.id
        }
    }

    /** 2026-11-10 (issue #87) — la ligne qui porte un message après [insererApresEcritureSysteme]. */
    private data class Inscription(val id: Long, val nouveau: Boolean)

    /**
     * 2026-11-10 (issue #87) — insère la ligne d'un message dont la copie système vient d'être CRÉÉE, et
     * dont [MessageEntity.telephonyUri] est l'adresse que le fournisseur a rendue (ou `null`).
     *
     * L'insertion est en `IGNORE` sur `UNIQUE(telephony_uri)` : un conflit rend `-1`, et l'envoi l'ignorait.
     * L'aperçu de la conversation annonçait alors un message absent du fil, et l'envoi partait avec l'id
     * `-1`, si bien que son accusé et son échec se perdaient (issue #87, symptôme 3).
     *
     * Le fournisseur vient de créer une ligne sous cette adresse : une ligne de chez nous qui la porte déjà
     * est donc l'un de deux cas, distingués par le sens, l'heure et le texte, que la copie système reprend
     * à l'identique (`DATE` et `BODY` = ceux qu'on a écrits, [corpsSysteme]) :
     *  - **le même message**, miroité par une synchronisation entre l'écriture système et cet appel : on
     *    rend sa ligne, `nouveau = false` ;
     *  - **un lien périmé** : la ligne système qu'elle désignait n'existe plus, puisque son identifiant
     *    vient d'être rendu pour une autre. La table `sms` d'Android est créée avec `_id INTEGER PRIMARY
     *    KEY` SANS `AUTOINCREMENT` (AOSP `MmsSmsDatabaseHelper.CREATE_SMS_TABLE_STRING`, lu le 2026-11-10 ;
     *    les tables MMS, elles, en ont un) : supprimer le SMS le plus récent rend son identifiant au
     *    suivant. On retire à l'ancienne ligne ce lien, qui ferait effacer chez Android le message neuf
     *    quand on supprimerait l'ancien, et l'on écrit le nouveau. Cette ligne n'a plus de copie système :
     *    la réconciliation ne la touche plus, la suppression ne touche qu'elle (relectures du 2026-11-10).
     *
     * **Dans le doute, on écrit.** Si un fournisseur réécrivait la date d'une ligne, le même message serait
     * pris pour un lien périmé : un doublon visible, qui s'efface. Le choix inverse — rendre une ligne
     * trop vite tenue pour la même — perdrait le message neuf, ce que faisait l'ancien code. C'est le
     * compromis déjà écrit dans `SmsDeliverReceiver` : un doublon se voit, une perte est définitive.
     *
     * À appeler DANS la transaction de l'appelant : la recherche et la réécriture ne doivent pas pouvoir être
     * séparées par une synchronisation.
     *
     * @param corpsSysteme le texte écrit dans la copie système. Pour une réaction sortante, la ligne de chez
     *   nous porte un corps vide ([upsertOutgoingSms], `localMirrorBody`), la copie système le vrai texte.
     */
    private suspend fun insererApresEcritureSysteme(msg: MessageEntity, corpsSysteme: String): Inscription {
        val id = messageDao.insert(msg)
        if (id > 0L) return Inscription(id, nouveau = true)
        // Aucune exception ici (relecture Claude du 2026-11-10) : lever annulerait la transaction de l'envoi, et
        // le SMS — d'urgence compris — ne partirait pas. Un état impossible rend `-1` : l'appelant n'écrit
        // alors aucun aperçu, et l'envoi part sans suivi, comme avant ce correctif.
        // Sans adresse, aucun index unique ne peut refuser la ligne (deux NULL sont distincts) ; `IGNORE`
        // couvre aussi NOT NULL et CHECK, que les types Kotlin rendent inatteignables.
        val existant = msg.telephonyUri?.let { messageDao.findByTelephonyUri(it) }
            ?: return impossible("conflit sans ligne qui porte l'adresse système")
        if (estLeMemeMessage(existant, msg, corpsSysteme)) return Inscription(existant.id, nouveau = false)
        Timber.w("Lien système périmé retiré du message %d : son adresse vient d'être rendue à un autre", existant.id)
        messageDao.detacherDuSysteme(existant.id)
        val reessai = messageDao.insert(msg)
        return if (reessai > 0L) Inscription(reessai, nouveau = true) else impossible("refusé après retrait du lien")
    }

    /** 2026-11-10 — un conflit qu'aucun index connu ne peut produire : journalisé, et sans ligne (`-1`). */
    private fun impossible(raison: String): Inscription {
        Timber.e("ConversationMirror : %s", raison)
        return Inscription(-1L, nouveau = false)
    }

    /**
     * v1.4.1 (SEC-01) — drops a "poison-pill" Room row carrying the system [telephonyUri]
     * of an incoming SMS that was already folded into a reaction badge by
     * [applyIncomingReaction]. Without this sentinel, [TelephonySyncManager] would later
     * re-import the very same `Reacted ❤️ to «…»` body from `content://sms` as a regular
     * incoming bubble — duplicating the user-visible event (one badge + one phantom text
     * bubble).
     *
     * The sentinel is intentionally invisible :
     *   - `body = ""`        → renders no text in the thread list / bubble
     *   - `read = true`      → never bumps the unread count
     *   - `reaction_emoji = null` → does not paint an extra badge anywhere
     *   - same `telephonyUri` as the system row → unique index in [MessageEntity] makes
     *     the future [TelephonySyncManager] insert a no-op (`OnConflictStrategy.IGNORE`).
     *
     * Idempotent : a second call with the same `telephonyUri` is silently ignored at the
     * DAO level. Safe to call after a successful [applyIncomingReaction] even if the user
     * resends the same reaction (rare carrier replay).
     */
    suspend fun upsertReactionSentinel(
        address: String,
        telephonyUri: String?,
        date: Long,
        // 2026-11-11 (issue #89, relecture GPT) — les deux heures de la copie système, comme `upsertIncomingSms`.
        dateSent: Long?,
    ) = withContext(io) {
        if (telephonyUri.isNullOrBlank()) return@withContext
        database.withTransaction {
            val convId = ensureConversation(listOf(PhoneAddress.of(address)))
            val sentinel = MessageEntity(
                conversationId = convId,
                telephonyUri = telephonyUri,
                address = address,
                body = "",
                type = MessageType.SMS,
                direction = MessageDirection.INCOMING,
                date = date,
                dateSent = dateSent,
                read = true,
                starred = false,
                status = MessageStatus.RECEIVED,
                errorCode = null,
                subId = null,
                scheduledAt = null,
                attachmentsCount = 0,
                // v1.28.4 — la sentinelle se DÉCLARE, elle n'est plus devinée à sa forme.
                hidden = true,
            )
            // `OnConflictStrategy.IGNORE` on the insert means a second call with the same
            // telephonyUri is a no-op — idempotent.
            messageDao.insert(sentinel)
            // NB: we do NOT call `touchConversation` here — the user never sent or
            // received a new message, just a metadata reaction. Bumping
            // `lastMessageAt` / `lastMessagePreview` would surface the empty body in
            // the conversation list, which is exactly what we want to avoid.
        }
    }

    /**
     * v1.4.1 — tries to apply an incoming reaction back to a message of the conversation
     * with [address]. Returns the applied reaction when a target was found ; `null` when no
     * match exists (caller then falls back to inserting the body as a plain incoming SMS).
     *
     * A quoted reaction may target OUR message (its `reaction_emoji` is set) or THEIR own
     * message — iPhones and Google Messages let a sender react to what they wrote — in which
     * case `author_reaction_emoji` is set on the incoming row. The other shapes (no quote,
     * `an image`, bare emoji) still target our sent messages only.
     *
     * Lookup strategy depends on [kind] :
     *   - [com.filestech.sms.domain.reaction.IncomingReactionDecoder.DecodedReaction
     *     .Kind.Tapback] — verbose `Reacted <emoji> [to «…»]` shape. Always safe to
     *     bind to ANY recent message in the conversation. Match by quote (when
     *     [bodyPrefix] is non-null), ours before theirs at equal match (cf. [cibleDeCitation]),
     *     or by "most recent outgoing"
     *     (when the remote reacted to a message with no text body, voice / image).
     *   - [com.filestech.sms.domain.reaction.IncomingReactionDecoder.DecodedReaction
     *     .Kind.EmojiOnly] — bare emoji SMS, ambiguous with a real one-emoji message.
     *     The match requires an outgoing message strictly younger than
     *     [IncomingReactionDecoder.EMOJI_ONLY_REACT_WINDOW_MS]. If none exists, we
     *     give up and the caller stores the body as a regular incoming SMS.
     *
     * The conversation is resolved via exact-CSV match, then suffix-8 fallback (covers
     * the `+33` vs `06` representation drift between provider and SMS Tech). We do NOT
     * call [ensureConversation] here — a reaction targets an existing message, so a
     * missing conv is a fast-fail.
     *
     * No side-effect on `conversations.lastMessagePreview` / `unreadCount` : a reaction
     * is a metadata update on an existing row, not a new message.
     */
    /**
     * v1.4.1 — outcome of [applyIncomingReaction]. `null` = no matching outgoing
     * message was found (caller falls back to inserting the body as a plain incoming
     * SMS). Non-null carries the `conversationId`, the `targetMessageId` (Room id of
     * the outgoing message the reaction was glued onto) and the body of that message
     * — all three are consumed by the receiver to post a "<sender> a réagi ❤️ : …"
     * system notification (v1.6.1).
     *
     * `targetMessageId` is required by
     * [com.filestech.sms.system.notifications.IncomingMessageNotifier.notifyIncoming]
     * to derive a stable, non-colliding notification id (one notif per reacted
     * message) and to deep-link the user back to the precise message on tap.
     */
    data class ReactionApplied(
        val conversationId: Long,
        val targetMessageId: Long,
        val targetBody: String,
        /** `true` quand le correspondant a réagi à son PROPRE message, et non à l'un des nôtres. */
        val aSonPropreMessage: Boolean = false,
    )

    suspend fun applyIncomingReaction(
        address: String,
        emoji: String,
        bodyPrefix: String?,
        kind: Kind,
        /**
         * v1.6.2 — `true` quand le wire Tapback contenait le marker `…` (encoder a
         * tronqué). Détermine la stratégie de match :
         *   - `false` (body court non tronqué) → match EXACT après normalisation des
         *     whitespace. Résout l'ambiguïté "Hello" vs "Hello world" : avant on
         *     prenait toujours le plus récent (FAUX si l'utilisateur a réagi à un
         *     ancien message court), maintenant on prend celui dont le body normalisé
         *     EQUALS le prefix.
         *   - `true` (body long, prefix seul connu) → match `STARTS WITH` (l'unique
         *     stratégie possible quand on n'a que les 47 premiers chars). Ambiguïté
         *     résiduelle inhérente au protocole SMS-based Tapback.
         */
        wasTruncated: Boolean = false,
        /**
         * `true` pour une réaction d'iPhone à une pièce jointe (`Loved an image`,
         * `Loved an attachment`) : cible = dernier sortant AVEC pièce jointe du même genre
         * ([toImage]) parmi les [TAPBACK_FALLBACK_LOOKUP_LIMIT] derniers ; aucun → `null`, et
         * le SMS est enregistré comme texte.
         */
        toAttachment: Boolean = false,
        /**
         * Avec [toAttachment] : `true` pour `an image` (le message visé n'a que des images
         * fixes), `false` pour `an attachment` (tout le reste), cf. [isTapbackImage].
         */
        toImage: Boolean = false,
    ): ReactionApplied? = withContext(io) {
        val addr = PhoneAddress.of(address)
        if (addr.normalized.isEmpty()) return@withContext null
        // Avoid creating an empty conversation just to lookup against it — only
        // proceed if a conversation for this address already exists.
        val csv = addr.raw
        // v1.26.1 (audit H13, par cohérence) — même clé que les deux replis d'import : à 8
        // chiffres, une réaction reçue de `0612345678` pouvait se poser sur la conversation de
        // `0712345678`. Laisser ce site sur l'ancienne clé aurait recréé l'asymétrie même que
        // l'audit condamne.
        // v1.27.2 (audit Codex du 2026-08-05, P-11) — même règle qu'aux trois autres replis :
        // `blockKey` seul ferait poser une réaction reçue de `+1 561 234 5678` sur la conversation
        // de `+33 6 12 34 56 78`.
        val ident = phoneIdentity.snapshot()
        val existing = conversationDao.findByAddressesCsv(csv)
            ?: conversationDao.snapshotOneToOneConversations().firstOrNull { conv ->
                val convRaw = PhoneAddress.list(conv.addressesCsv).firstOrNull()?.raw
                convRaw != null && ident.matches(convRaw, addr.raw)
            }
            ?: return@withContext null
        val target = when (kind) {
            Kind.Tapback -> {
                if (toAttachment) {
                    messageDao.findRecentOutgoingForConversation(
                        conversationId = existing.id,
                        limit = TAPBACK_FALLBACK_LOOKUP_LIMIT,
                    ).firstOrNull { entity ->
                        entity.attachmentsCount > 0 &&
                            isTapbackImage(attachmentDao.findForMessage(entity.id).map { it.mimeType }) == toImage
                    }
                } else if (bodyPrefix != null) {
                    messageDao.cibleDeCitation(existing.id, bodyPrefix, wasTruncated, TAPBACK_FALLBACK_LOOKUP_LIMIT)
                } else {
                    messageDao.findMostRecentOutgoing(existing.id)
                }
            }
            Kind.EmojiOnly -> {
                val sinceMs = System.currentTimeMillis() -
                    IncomingReactionDecoder.EMOJI_ONLY_REACT_WINDOW_MS
                messageDao.findMostRecentOutgoingAfter(existing.id, sinceMs)
            }
        } ?: return@withContext null
        // Leur réaction : `reaction_emoji` sur notre message, `author_reaction_emoji` sur le leur.
        if (target.direction == MessageDirection.INCOMING) {
            messageDao.setAuthorReaction(target.id, emoji)
        } else {
            messageDao.setReaction(target.id, emoji)
        }
        ReactionApplied(
            conversationId = existing.id,
            targetMessageId = target.id,
            targetBody = target.body,
            aSonPropreMessage = target.direction == MessageDirection.INCOMING,
        )
    }

    // v1.6.2 — la constante TAPBACK_FALLBACK_LOOKUP_LIMIT vit dans le companion
    // principal en bas du fichier (Kotlin n'accepte qu'un seul companion par classe).

    override suspend fun upsertOutgoingSms(
        address: String,
        body: String,
        date: Long,
        telephonyUri: String?,
        subId: Int?,
        // v1.16.0 — Type sécurisé (était Int). Default PENDING vit sur le port OutgoingMessageMirror.
        initialStatus: MessageStatus,
        replyToMessageId: Long?,
        /**
         * v1.4.1 — when non-null, overrides what gets stored in the Room row's `body`
         * column (the on-wire SMS body sent via `SmsManager` and mirrored to the
         * system inbox remains [body], unchanged). Used by [com.filestech.sms.domain
         * .usecase.SendReactionUseCase] to silently send a Tapback to the
         * correspondent while keeping its own thread free of a redundant outgoing
         * bubble — the empty `localMirrorBody = ""` row is filtered out at the DAO
         * query level (`observeForConversation` excludes body=''+0 attach+0 reaction).
         * Default `null` = mirror the wire body as-is (regular text SMS).
         */
        localMirrorBody: String?,
    ): Long = withContext(io) {
        val mirrorBody = localMirrorBody ?: body
        database.withTransaction {
            val convId = ensureConversation(listOf(PhoneAddress.of(address)))
            val msg = MessageEntity(
                conversationId = convId,
                telephonyUri = telephonyUri,
                address = address,
                body = mirrorBody,
                type = MessageType.SMS,
                direction = MessageDirection.OUTGOING,
                date = date,
                dateSent = null,
                read = true,
                starred = false,
                status = initialStatus,
                errorCode = null,
                subId = subId,
                scheduledAt = null,
                attachmentsCount = 0,
                replyToMessageId = replyToMessageId,
                // v1.28.4 — la sentinelle de réaction sortante se DÉCLARE, elle n'est plus devinée.
                hidden = localMirrorBody != null && localMirrorBody.isEmpty(),
            )
            // 2026-11-10 (issue #87) — le `-1` d'un conflit n'est plus rendu comme un id : l'aperçu
            // annonçait un message absent du fil, et l'envoi suivait sous l'id `-1`.
            val msgId = insererApresEcritureSysteme(msg, corpsSysteme = body).id
            // v1.4.1 — when the row is a hidden reaction sentinel (mirrorBody=""),
            // we don't bump `lastMessageAt` / `lastMessagePreview` either, otherwise
            // the conversation list would show a blank preview line and the wrong
            // sort order (sentinel timestamp masking the real last message). For
            // regular SMS, [touchConversation] behaviour is unchanged.
            // 2026-11-10 (issue #87) — et jamais sans ligne : c'est l'aperçu d'un message absent du fil.
            if (msgId > 0L && mirrorBody.isNotEmpty()) {
                touchConversation(convId, date, mirrorBody, deltaUnread = 0)
            }
            msgId
        }
    }

    // v1.16.0 — Paramètre `status` typé MessageStatus (était Int) — propagation depuis le DAO.
    override suspend fun updateOutgoingStatus(
        localId: Long,
        status: MessageStatus,
        errorCode: Int?,
        attempt: Int?,
    ): Boolean = withContext(io) {
        // v1.26.1 (audit M8) — promotion monotone : le statut d'un envoi ne peut que progresser.
        // Voir [MessageDao.promoteStatusMonotonic] : c'est ce qui empêche l'accusé positif d'une
        // partie d'écraser l'échec d'une autre sur un SMS multi-parties.
        //
        // v1.28.3 (F23) — et `attempt` empêche l'accusé d'une tentative PRÉCÉDENTE de s'appliquer
        // à la ligne relancée, que la rétrogradation vient de ramener au bas de cette échelle.
        messageDao.promoteStatusMonotonic(localId, status, status.rawValue, errorCode, attempt) > 0
    }

    /** v1.28.3 (F05) — voir [OutgoingMessageMirror.outgoingStatus]. */
    override suspend fun outgoingStatus(localId: Long): MessageStatus? = withContext(io) {
        messageDao.findById(localId)?.status
    }

    /** v1.26.1 (audit M8), v1.28.3 (F23) — voir [OutgoingMessageMirror.resetOutgoingForRetry]. */
    override suspend fun resetOutgoingForRetry(localId: Long): Int? = withContext(io) {
        // 2026-11-15 (v1.30.1) — rien n'est rouvert sur une ligne qui n'est plus en échec.
        // 2026-12-23 — l'heure de la tentative part avec elle : c'est d'elle que le chien de garde général juge l'âge.
        if (messageDao.openNextSendAttempt(localId, System.currentTimeMillis()) == 0) return@withContext null
        messageDao.sendAttemptOf(localId)
    }

    /**
     * Inserts an outgoing MMS row + its single audio attachment in one transaction. Returns the
     * message id so the caller (MmsSender) can correlate the dispatch result.
     *
     * The audio file is referenced by its absolute path (recorded into the app's private cache
     * by [com.filestech.sms.data.voice.VoiceRecorder]); ownership transfers to the row so the
     * file persists for the lifetime of the message (cascade-deleted with it).
     *
     * Preview/body: emoji + duration label so the conversation list shows something meaningful
     * without having to fetch the attachment table.
     */
    override suspend fun upsertOutgoingMms(
        address: String,
        audioFile: File,
        mimeType: String,
        durationMs: Long,
        date: Long,
        subId: Int?,
    ): Long = withContext(io) {
        val preview = ApercuVocal.de(durationMs)
        database.withTransaction {
            val convId = ensureConversation(listOf(PhoneAddress.of(address)))
            val msg = MessageEntity(
                conversationId = convId,
                telephonyUri = null,
                address = address,
                body = preview,
                type = MessageType.MMS,
                direction = MessageDirection.OUTGOING,
                date = date,
                dateSent = null,
                read = true,
                starred = false,
                status = MessageStatus.PENDING,
                errorCode = null,
                subId = subId,
                scheduledAt = null,
                attachmentsCount = 1,
            )
            val msgId = messageDao.insert(msg)
            attachmentDao.insert(
                AttachmentEntity(
                    messageId = msgId,
                    mimeType = mimeType,
                    fileName = audioFile.name,
                    sizeBytes = audioFile.length(),
                    localUri = audioFile.absolutePath,
                    width = null,
                    height = null,
                    durationMs = durationMs,
                ),
            )
            touchConversation(convId, date, preview, deltaUnread = 0)
            msgId
        }
    }

    /**
     * Generic outgoing-MMS mirror for **non-voice** attachments (photo, video, PDF, contact card,
     * arbitrary file). Same transaction guarantees as [upsertOutgoingMms] but accepts a list of
     * [MediaAttachmentSpec] so a single multipart MMS surfaces as **one** message row in the UI
     * with N attachments — matching what `bulkImportMmsFromTelephony` does on the import side.
     *
     * The preview line is the user's text body if any, otherwise the emoji of the first attachment
     * ([mediaPreviewLabel]) so the conversation list still shows something meaningful.
     */
    override suspend fun upsertOutgoingMediaMms(
        address: String,
        attachments: List<MediaAttachmentSpec>,
        textBody: String,
        date: Long,
        subId: Int?,
    ): Long = withContext(io) {
        require(attachments.isNotEmpty()) { "upsertOutgoingMediaMms requires at least one attachment" }
        // v1.3.10 — `messages.body` stores the **user caption verbatim** (possibly empty), so
        // MediaAttachmentBubble can decide whether to render a caption line below the icon.
        // `preview` is only used to keep the conversation list informative ("📎" when the
        // user sent a file without a caption).
        val storedBody = textBody.trim()
        val preview = storedBody.ifBlank { mediaPreviewLabel(attachments.first()) }
        database.withTransaction {
            val convId = ensureConversation(listOf(PhoneAddress.of(address)))
            val msg = MessageEntity(
                conversationId = convId,
                telephonyUri = null,
                address = address,
                body = storedBody,
                type = MessageType.MMS,
                direction = MessageDirection.OUTGOING,
                date = date,
                dateSent = null,
                read = true,
                starred = false,
                status = MessageStatus.PENDING,
                errorCode = null,
                subId = subId,
                scheduledAt = null,
                attachmentsCount = attachments.size,
            )
            val msgId = messageDao.insert(msg)
            for (a in attachments) {
                attachmentDao.insert(
                    AttachmentEntity(
                        messageId = msgId,
                        mimeType = a.mimeType,
                        fileName = a.file.name,
                        sizeBytes = a.file.length(),
                        localUri = a.file.absolutePath,
                        width = a.width,
                        height = a.height,
                        durationMs = a.durationMs,
                    ),
                )
            }
            touchConversation(convId, date, preview, deltaUnread = 0)
            msgId
        }
    }

    /** v1.28.3 (groupes) — voir [OutgoingMessageMirror.upsertGroupEcho]. */
    override suspend fun upsertOutgoingGroupMms(
        addresses: List<PhoneAddress>,
        attachments: List<MediaAttachmentSpec>,
        textBody: String,
        date: Long,
        subId: Int?,
    ): Long = withContext(io) {
        val corps = textBody.trim()
        require(attachments.isNotEmpty() || corps.isNotEmpty()) { "un MMS de groupe sans contenu" }
        val preview = corps.ifBlank { mediaPreviewLabel(attachments.first()) }
        database.withTransaction {
            val convId = ensureConversation(addresses)
            val msgId = messageDao.insert(
                MessageEntity(
                    conversationId = convId,
                    telephonyUri = null,
                    address = addresses.joinToString(";") { it.raw },
                    body = corps,
                    type = MessageType.MMS,
                    direction = MessageDirection.OUTGOING,
                    date = date,
                    dateSent = null,
                    read = true,
                    starred = false,
                    status = MessageStatus.PENDING,
                    errorCode = null,
                    subId = subId,
                    scheduledAt = null,
                    attachmentsCount = attachments.size,
                ),
            )
            for (a in attachments) {
                attachmentDao.insert(
                    AttachmentEntity(
                        messageId = msgId,
                        mimeType = a.mimeType,
                        fileName = a.file.name,
                        sizeBytes = a.file.length(),
                        localUri = a.file.absolutePath,
                        width = a.width,
                        height = a.height,
                        durationMs = a.durationMs,
                    ),
                )
            }
            touchConversation(convId, date, preview, deltaUnread = 0)
            msgId
        }
    }

    override suspend fun upsertGroupEcho(
        addresses: List<PhoneAddress>,
        body: String,
        date: Long,
        subId: Int?,
        status: MessageStatus,
        replyToMessageId: Long?,
        attachments: List<MediaAttachmentSpec>,
    ): Long = withContext(io) {
        val corps = body.trim()
        val preview = corps.ifBlank { attachments.firstOrNull()?.let { mediaPreviewLabel(it) }.orEmpty() }
        database.withTransaction {
            val convId = ensureConversation(addresses)
            val msgId = messageDao.insert(
                MessageEntity(
                    conversationId = convId,
                    telephonyUri = null,
                    address = addresses.joinToString(";") { it.raw },
                    body = corps,
                    type = if (attachments.isEmpty()) MessageType.SMS else MessageType.MMS,
                    direction = MessageDirection.OUTGOING,
                    date = date,
                    dateSent = null,
                    read = true,
                    starred = false,
                    status = status,
                    errorCode = null,
                    subId = subId,
                    scheduledAt = null,
                    attachmentsCount = attachments.size,
                    replyToMessageId = replyToMessageId,
                ),
            )
            for (a in attachments) {
                attachmentDao.insert(
                    AttachmentEntity(
                        messageId = msgId,
                        mimeType = a.mimeType,
                        fileName = a.file.name,
                        sizeBytes = a.file.length(),
                        localUri = a.file.absolutePath,
                        width = a.width,
                        height = a.height,
                        durationMs = a.durationMs,
                    ),
                )
            }
            if (preview.isNotEmpty()) touchConversation(convId, date, preview, deltaUnread = 0)
            msgId
        }
    }

    /**
     * L'aperçu d'un MMS envoyé sans texte : le libellé seul, celui d'un MMS reçu.
     *
     * 2026-12-19 (Santiago, Galaxy S25, 1.34.0) — il y ajoutait le nom du fichier, qui est celui que l'appli lui donne
     * en le rangeant (`OutgoingAttachmentStoreImpl.promoteToDurable`) : la liste affichait
     * « 🖼️ out-1797647140292-1941ab2c.jpg ». Les aperçus déjà écrits sont rattrapés au démarrage, cf. [ApercuDeMedia].
     */
    private fun mediaPreviewLabel(a: MediaAttachmentSpec): String = LecteurRetrieveConf.libelleParDefaut(a.mimeType)

    /** v1.28.9 (F17) — ce qu'a produit l'inscription d'un MMS entrant : la ligne, et si elle est nouvelle. */
    data class InscriptionMmsRecu(val messageId: Long, val nouveau: Boolean)

    /**
     * Mirrors an incoming MMS retrieved through [com.filestech.sms.pdu.PduParser]. The caller is
     * responsible for having already written the attachment bytes to disk and passed the absolute
     * file path here.
     *
     * **v1.3.10** : `caption` is the raw user text (e.g. the text/plain part of the multipart),
     * stored verbatim in `messages.body` (empty when absent). `previewLabel` is the conversation-
     * list line — derived by the caller from caption / Subject / mime placeholder. Decoupling
     * the two avoids rendering a placeholder emoji as a fake text caption under the attachment
     * bubble.
     *
     * **v1.28.3 (F16)** — accepte **plusieurs** pieces jointes. Le parametre etait un unique
     * `attachmentFile`, et le selecteur du receveur s'appelait `extractFirstMediaPart` : d'un MMS a trois
     * photos, une seule etait conservee, et le PDU — seule copie, aucun MMS entrant n'etant ecrit cote
     * fournisseur systeme — etait ensuite supprime. La table `attachments` savait deja porter plusieurs
     * lignes par message : c'est le chemin SORTANT qui en profitait (`upsertOutgoingMediaMms`), le chemin
     * entrant non. Encore un jumeau asymetrique.
     *
     * **v1.28.4** — [groupMembers] : les membres du groupe reconstitués depuis l'en-tête du PDU
     * (`GroupMmsMembers`), ou `null` pour une conversation ordinaire. La ligne garde [address] =
     * l'expéditeur : c'est lui que la bulle nomme.
     *
     * **v1.28.9 (F17, septième note d'Andrew sur la MR !38458) — idempotente par clé de transaction.**
     *
     * Le PDU d'un MMS dont le traitement a échoué est gardé, puis repris plus tard. La reprise doit
     * reconnaître un message déjà écrit — traitement mort après le commit, ou média perdu —, sinon elle
     * le dupliquerait. La clé ([com.filestech.sms.data.mms.PdusEnAttente.cle]) est cherchée DANS la
     * transaction d'écriture, avant tout : Room ouvre ses transactions en `BEGIN IMMEDIATE`, un seul
     * écrivain à la fois, donc le receveur et la reprise ne peuvent pas insérer tous deux. L'index
     * UNIQUE sur la colonne tient la même règle en défense en profondeur : `insert` est en `IGNORE`, un
     * conflit rend `-1`, et l'on relit alors l'existant.
     *
     * La clé est cherchée AVANT `ensureConversation` : sinon un message déjà rangé dans un groupe
     * créerait, à la reprise, une conversation vide à son expéditeur.
     *
     * **La porte [encoreVoulu]** est lue dans la même transaction, juste après la clé : `false` abandonne
     * l'écriture et rend `null`. L'effaceur supprime le PDU gardé AVANT son message ([ConversationEraser]) ;
     * une reprise qui avait lu le PDU juste avant ne trouve plus la ligne et, sans cette porte, écrirait à
     * nouveau le message que l'utilisateur venait de supprimer. La transaction est sérialisée avec celle de
     * l'effaceur : ou bien le message est encore là et la clé le trouve, ou bien il est parti, et son PDU
     * avec lui.
     *
     * Remplace `upsertIncomingMms`, dont le receveur était le seul appelant : deux entrées pour la même
     * écriture, l'une sans clé ni porte, auraient fini par diverger.
     */
    @Suppress("LongParameterList")
    suspend fun inscrireMmsRecu(
        address: String,
        pieces: List<IncomingAttachment>,
        caption: String?,
        previewLabel: String,
        date: Long,
        telephonyUri: String? = null,
        subId: Int? = null,
        groupMembers: List<PhoneAddress>? = null,
        transactionKey: String? = null,
        encoreVoulu: () -> Boolean = { true },
        // 2026-11-06 (issue #76) — les destinataires d'un envoi groupé, gardés même hors conversation de groupe.
        recipients: List<String>? = null,
    ): InscriptionMmsRecu? = withContext(io) {
        val storedBody = caption?.trim().orEmpty()
        database.withTransaction {
            val deja = transactionKey?.let { messageDao.findIdByTransactionKey(it) }
            if (deja != null) return@withTransaction InscriptionMmsRecu(deja, nouveau = false)
            if (!encoreVoulu()) return@withTransaction null
            val convId = ensureConversation(groupMembers ?: listOf(PhoneAddress.of(address)))
            val msg = MessageEntity(
                conversationId = convId,
                telephonyUri = telephonyUri,
                address = address,
                body = storedBody,
                type = MessageType.MMS,
                direction = MessageDirection.INCOMING,
                date = date,
                dateSent = date,
                read = false,
                starred = false,
                status = MessageStatus.RECEIVED,
                errorCode = null,
                subId = subId,
                scheduledAt = null,
                attachmentsCount = pieces.size,
                mmsTransactionKey = transactionKey,
                mmsRecipients = DestinatairesMms.encoder(recipients),
            )
            val msgId = messageDao.insert(msg)
            if (msgId == -1L) {
                // `IGNORE` : un index unique a refusé la ligne. Pour la clé, c'est le message déjà là ;
                // pour tout autre conflit, rien ne permet de rendre un id honnête — on lève, et le
                // receveur garde le PDU.
                val existant = transactionKey?.let { messageDao.findIdByTransactionKey(it) }
                    ?: error("MMS entrant refuse par un index unique")
                return@withTransaction InscriptionMmsRecu(existant, nouveau = false)
            }
            if (pieces.isNotEmpty()) {
                attachmentDao.insertAll(
                    pieces.map { piece ->
                        AttachmentEntity(
                            messageId = msgId,
                            mimeType = piece.mimeType,
                            fileName = piece.file.name,
                            sizeBytes = piece.file.length(),
                            localUri = piece.file.absolutePath,
                            width = null,
                            height = null,
                            durationMs = piece.durationMs,
                        )
                    },
                )
            }
            touchConversation(convId, date, previewLabel, deltaUnread = +1)
            // 2026-12-18 (courriel du 2026-12-17) — comme un SMS reçu. Seulement à la première écriture : la reprise
            // d'un PDU gardé retrouve un message dont la transaction l'a déjà fait revenir.
            conversationDao.ressortirDesArchives(convId)
            InscriptionMmsRecu(msgId, nouveau = true)
        }
    }

    /**
     * v1.28.9 (F17) — **remplace les pièces jointes d'un MMS reçu** par [pieces], dans une transaction,
     * et rend les `local_uri` des lignes remplacées.
     *
     * C'est la complétion d'un message écrit sans toutes ses pièces (disque plein, renommage refusé) : la
     * reprise du PDU gardé réécrit TOUTES les parties, puis les substitue d'un bloc. Tout remplacer
     * plutôt qu'ajouter la pièce manquante : rien ne dit laquelle a manqué, et l'ordre du PDU est gardé.
     * L'appelant efface ensuite les anciens fichiers par
     * [FichiersDePiecesJointes.effacerSiPlusCites] — jamais par un `delete()` direct : un fichier peut être
     * cité ailleurs.
     *
     * Rend `null`, sans rien écrire, si le message n'existe plus : supprimé entre-temps, il ne doit pas
     * reprendre de pièces.
     */
    suspend fun remplacerPiecesMmsRecu(messageId: Long, pieces: List<IncomingAttachment>): List<String>? =
        withContext(io) {
            database.withTransaction {
                if (messageDao.findById(messageId) == null) return@withTransaction null
                val anciennes = attachmentDao.findForMessage(messageId).map { it.localUri }
                attachmentDao.deleteForMessage(messageId)
                attachmentDao.insertAll(
                    pieces.map { piece ->
                        AttachmentEntity(
                            messageId = messageId,
                            mimeType = piece.mimeType,
                            fileName = piece.file.name,
                            sizeBytes = piece.file.length(),
                            localUri = piece.file.absolutePath,
                            width = null,
                            height = null,
                            durationMs = piece.durationMs,
                        )
                    },
                )
                messageDao.setAttachmentsCount(messageId, pieces.size)
                anciennes
            }
        }

    /**
     * One-shot pass that walks every conversation with a missing display name and resolves it via
     * the contacts provider. Called from [ConversationsViewModel] at screen init so newly granted
     * READ_CONTACTS permission immediately updates the list — no reinstall needed.
     *
     * 2026-11-11 (issue #90) — **les recherches se font HORS de la transaction.** Elles s'y faisaient,
     * une par conversation sans nom, chacune un appel au fournisseur de contacts. Or un nouvel
     * observateur Room pose ses déclencheurs par la connexion d'écriture (room-runtime 2.8.5,
     * `syncTriggers` → `useConnection(isReadOnly = false)`) : la liste de l'écran qui venait de lancer
     * ce passage attendait la fin de toutes les recherches avant sa première émission, et restait
     * blanche. Les numéros inconnus ne trouvant jamais de nom, le coût revenait à chaque ouverture,
     * surtout sur un processus froid. Mesuré par `NomsDeContactsSansBloquerLaListeTest`.
     *
     * La transaction ne porte plus que les écritures, et chacune relit d'abord la ligne : un nom donné
     * pendant les recherches (renommage d'un groupe) n'est pas écrasé par celui du contact, et un nom
     * calculé pour d'autres membres n'est pas posé sur un groupe qui a changé entre-temps.
     *
     * 2026-11-11 (relecture GPT) — un GROUPE reçoit le titre de ses membres ([nomDeGroupe]), la règle de sa
     * création (`ensureConversation`) : ce passage lui donnait le nom de son seul premier membre.
     */
    suspend fun refreshContactNames() = withContext(io) {
        displayNameCache.evictAll()
        val missing = conversationDao.findMissingDisplayName()
        if (missing.isEmpty()) return@withContext
        val trouves = missing.mapNotNull { conv ->
            val addresses = PhoneAddress.list(conv.addressesCsv)
            val resolved = if (addresses.size == 1) {
                resolveDisplayName(addresses.first().raw)
            } else {
                nomDeGroupe(addresses)
            }
            resolved?.let { name -> NomTrouve(conv.id, conv.addressesCsv, name) }
        }
        if (trouves.isEmpty()) return@withContext
        database.withTransaction {
            for (trouve in trouves) {
                // Supprimée pendant les recherches : rien à nommer (relecture Gemini du 2026-11-11 — un
                // `?.displayName.isNullOrEmpty()` aurait valu `true` sur une ligne absente).
                val conv = conversationDao.findById(trouve.id) ?: continue
                // Même critère que `findMissingDisplayName` (nul ou vide), et les mêmes membres qu'à la recherche.
                if (conv.displayName.isNullOrEmpty() && conv.addressesCsv == trouve.addressesCsv) {
                    conversationDao.setDisplayName(trouve.id, trouve.name)
                }
            }
        }
    }

    /** 2026-11-11 (issue #90) — un nom trouvé par [refreshContactNames], avec les membres pour qui il l'a été. */
    private data class NomTrouve(val id: Long, val addressesCsv: String, val name: String)

    /**
     * Mirror every row returned by [com.filestech.sms.data.sms.TelephonyReader.readMmsBatched]
     * into Room. MMS rows live in `content://mms` (separate from `content://sms`), and without
     * this method they vanish from the UI after a re-install — system rows survive, but our
     * SQLCipher mirror is wiped and the SMS-only sync never picks them up.
     *
     * Idempotency: each row's `telephonyUri` is `content://mms/{id}`, indexed UNIQUE in Room,
     * so the `OnConflictStrategy.IGNORE` on `messageDao.insert` short-circuits duplicates.
     * Attachments are inserted only on a fresh row (the `insertedId == -1L` path means the row
     * was a duplicate, so the existing attachments already exist).
     */
    suspend fun bulkImportMmsFromTelephony(
        rows: List<com.filestech.sms.data.sms.TelephonyReader.MmsImportRow>,
        // 2026-11-06 — fils de groupe du fournisseur (`thread_id` → membres), cf. [adressesDuFil].
        filsDeGroupe: Map<Long, List<String>> = emptyMap(),
    ) = withContext(io) {
        if (rows.isEmpty()) return@withContext
        database.withTransaction {
            // 2026-11-19 (issue #98) — 🔴 NOS PROPRES ENVOIS ÉTAIENT RÉIMPORTÉS. Un MMS envoyé d'ici est relié à sa
            // copie système par `mms_system_id` seul, son `telephony_uri` restant vide (cf.
            // `SystemCopyEraser.lienSysteme`) : l'index unique ci-dessous ne pouvait pas le reconnaître, et chaque
            // « Resynchroniser » en faisait un second exemplaire. Lus dans la transaction, comme l'insertion.
            val nosEnvois = rows.map { it.telephonyId }.chunked(SQLITE_HOST_PARAM_LIMIT)
                .flatMap { messageDao.mmsSystemIdsParmi(it) }
                .toHashSet()
            val aImporter = if (nosEnvois.isEmpty()) rows else rows.filterNot { it.telephonyId in nosEnvois }
            // v1.2.4 audit P2: group by AOSP `thread_id` so each conversation gets exactly one
            // `findById + update` (= one `touchConversation`) per chunk instead of one per row.
            // For 500 MMS across 20 threads that's 20 SQLCipher updates instead of 500. Mirrors
            // the per-thread aggregation already used by `bulkImportFromTelephony` (SMS path).
            val byThread = aImporter.groupBy { it.threadId }
            // v1.2.7 audit P4 — buffer les AttachmentEntity de tout le group, puis 1 seul
            // `insertAll` à la fin pour économiser N-1 IPC SQLCipher. Sur un import 500 MMS
            // × ~1.5 attachments moyens, gain mesuré 400-600 ms cumulés. Le buffer est
            // réutilisé via `.clear()` au début de chaque itération de group.
            val attachmentsBuf = ArrayList<AttachmentEntity>(32)
            for ((_, group) in byThread) {
                val first = group.first()
                val convId = ensureConversationByThread(
                    systemThreadId = first.threadId,
                    addresses = adressesDuFil(first.threadId, first.address, filsDeGroupe),
                )
                var maxDate = 0L
                var lastPreview = ""
                var unreadDelta = 0
                attachmentsBuf.clear()
                for (row in group) {
                    val msg = MessageEntity(
                        conversationId = convId,
                        telephonyUri = "content://mms/${row.telephonyId}",
                        address = row.address,
                        body = row.textBody,
                        type = MessageType.MMS,
                        direction = row.direction,
                        date = row.dateMs,
                        dateSent = row.dateMs,
                        read = row.read,
                        starred = false,
                        status = row.status,
                        errorCode = null,
                        subId = row.subId,
                        scheduledAt = null,
                        attachmentsCount = row.attachments.size,
                        mmsRecipients = DestinatairesMms.encoder(row.recipients),
                    )
                    val insertedId = messageDao.insert(msg)
                    // Insert id < 0 → conflict, row already mirrored; skip part insertion.
                    if (insertedId <= 0L) continue
                    for (part in row.attachments) {
                        attachmentsBuf += AttachmentEntity(
                            messageId = insertedId,
                            mimeType = part.contentType,
                            fileName = part.filename ?: "part_${part.partId}",
                            sizeBytes = 0L,
                            // The system keeps the binary payload on disk and serves it through
                            // this URI — no need to copy bytes into our cache. Coil / MediaPlayer
                            // both accept `content://mms/part/…` directly.
                            localUri = "content://mms/part/${part.partId}",
                            width = null,
                            height = null,
                            durationMs = null,
                        )
                    }
                    if (row.dateMs > maxDate) {
                        maxDate = row.dateMs
                        lastPreview = row.textBody.ifBlank { firstAttachmentPreviewLabel(row.attachments) }
                    }
                    if (row.direction == MessageDirection.INCOMING && !row.read) unreadDelta++
                }
                if (attachmentsBuf.isNotEmpty()) {
                    // v1.2.7 audit P4 — batch insert des parts pour ce group avant de passer
                    // au suivant. Buffer réutilisé via `.clear()` en début de boucle group.
                    attachmentDao.insertAll(attachmentsBuf)
                }
                if (maxDate > 0L) {
                    touchConversation(convId, maxDate, lastPreview, deltaUnread = unreadDelta)
                }
            }
        }
    }

    /**
     * The conversation preview of an imported MMS without text: the label alone, as for a received or sent one
     * ([mediaPreviewLabel]). 2026-12-19 — it used to add the part's file name, or a word in French ("Vidéo") when
     * there was none.
     */
    private fun firstAttachmentPreviewLabel(parts: List<com.filestech.sms.data.sms.TelephonyReader.MmsPartImport>): String {
        val first = parts.firstOrNull() ?: return ""
        return LecteurRetrieveConf.libelleParDefaut(first.contentType)
    }

    /**
     * Bulk import: groups inserts + conversation touches into a SINGLE Room transaction so the
     * `messages` / `conversations` tables only invalidate once at commit time. Without this the
     * UI recomposes thousands of times during a 5000-SMS import = the "single row scrolling at
     * full speed" symptom users reported on Samsung One UI 6 / 7.
     *
     * `messages.telephony_uri` has a UNIQUE index + `OnConflictStrategy.IGNORE`, so re-running
     * the import is idempotent: existing rows stay put, only fresh URIs add new rows.
     */
    suspend fun bulkImportFromTelephony(
        messages: List<MessageEntity>,
        // 2026-11-06 — le jumeau du paramètre de [bulkImportMmsFromTelephony].
        filsDeGroupe: Map<Long, List<String>> = emptyMap(),
    ) = withContext(io) {
        if (messages.isEmpty()) return@withContext
        // Audit P-P0-1 bis: the cache is no longer cleared at the start of a bulk import.
        // (1) Now that the underlying store is a `ConcurrentHashMap`, the clear / put race that
        // motivated the previous wipe is gone. (2) Entries are immutable `(number → name)`
        // pairs; if a contact name actually changes, the [com.filestech.sms.data.contacts.ContactsReader]
        // observer will invalidate downstream. (3) Keeping the cache hot across imports means a
        // live SMS arriving mid-sync reuses the resolutions the sync already paid for instead
        // of re-querying the contacts provider for every common correspondent.
        database.withTransaction {
            // Group by system thread_id — that's the source of truth for "which conversation".
            // `MessageEntity.conversationId` here actually carries the system Telephony.Sms.THREAD_ID
            // (set by TelephonyReader.toSms before we know our local convId).
            val byThread = HashMap<Long, MutableList<MessageEntity>>(messages.size / 8 + 1)
            for (m in messages) {
                byThread.getOrPut(m.conversationId) { ArrayList() } += m
            }
            for ((systemThreadId, group) in byThread) {
                val first = group.first()
                val convId = ensureConversationByThread(
                    systemThreadId = systemThreadId,
                    addresses = adressesDuFil(systemThreadId, first.address, filsDeGroupe),
                )
                val withConv = group.map { it.copy(conversationId = convId) }
                // v1.8.0 (bug 2 fix) — Room's @Insert(OnConflictStrategy.IGNORE) returns
                // -1L for each row that conflicted with the UNIQUE (telephony_uri) index
                // (i.e. already mirrored), and the new row id for fresh inserts. Before
                // this fix the unread delta was calculated over the WHOLE group — every
                // re-sync (12h worker or manual pull-to-refresh) re-bumped the badge by
                // the count of incoming-unread rows even when the user had already opened
                // the thread and Room had cleared its unread counter. Now we count ONLY
                // rows that actually inserted, so the badge reflects truly new arrivals.
                //
                // The MMS path above (`bulkImportMmsFromTelephony`, line ~620) is not
                // affected by the same regression because it iterates row-by-row with a
                // `if (insertedId <= 0L) continue` that already skips the delta increment
                // for conflicting rows. Keep both branches symmetric in spirit even if
                // the syntactic shape differs.
                val insertedIds = messageDao.insertAll(withConv)
                val last = group.maxBy { it.date }
                val unreadDelta = withConv.withIndex().count { (idx, m) ->
                    insertedIds.getOrElse(idx) { -1L } > 0L &&
                        m.direction == MessageDirection.INCOMING &&
                        !m.read
                }
                touchConversation(convId, last.date, last.body, deltaUnread = unreadDelta)
            }
        }
    }

    /**
     * Ensures a conversation row exists for the given system thread_id and returns our local id.
     * Required for the bulk import path — without it, all conversations collide on `thread_id=0`
     * (the UNIQUE index across the column makes them REPLACE each other).
     */
    private suspend fun ensureConversationByThread(
        systemThreadId: Long,
        addresses: List<PhoneAddress>,
    ): Long {
        val resolved = if (addresses.size == 1) resolveDisplayName(addresses.first().raw) else nomDeGroupe(addresses)
        val parFil = if (systemThreadId > 0L) conversationDao.findByThreadId(systemThreadId) else null
        if (parFil != null) {
            val unAUnQuiTientUnGroupe = addresses.size > 1 && PhoneAddress.list(parFil.addressesCsv).size < 2
            if (unAUnQuiTientUnGroupe && !parFil.inVault) {
                // 2026-11-06 — un fil de GROUPE tenu par une 1-à-1 : l'import d'avant la 1.30.0 le lui avait
                // donné. Elle le rend, et le groupe le prend plus bas, sous l'index UNIQUE de `thread_id`.
                conversationDao.clearThreadId(parFil.id)
            } else {
                // Au Coffre, la 1-à-1 GARDE le fil (relecture Claude du 2026-11-06) : le lui reprendre créait une
                // conversation de groupe hors du Coffre, où l'import SMS recopiait l'aperçu d'un message du Coffre.
                // Elle ne prend pas non plus le nom du groupe.
                if (!unAUnQuiTientUnGroupe && parFil.displayName == null && resolved != null) {
                    conversationDao.update(parFil.copy(displayName = resolved))
                }
                return parFil.id
            }
        }
        val csv = addresses.sortedBy { it.normalized }.toCsv()

        // v1.3.10 — exact-CSV fallback BEFORE the suffix-8 lookup. Catches the case where
        // [MmsDownloadedReceiver] just created the conversation without a system thread id
        // (we never query content://mms-sms/threadID from the receiver) and the subsequent
        // [TelephonySyncManager.bulkImportMmsFromTelephony] is now importing the same MMS
        // with its real system thread id. Without this, we'd insert a second conversation
        // for the same correspondent — user-visible as a duplicate thread.
        (conversationDao.findByAddressesCsv(csv) ?: rapprocherGroupe(addresses))?.let { existing ->
            if (systemThreadId > 0L && existing.threadId != systemThreadId) {
                conversationDao.update(existing.copy(
                    threadId = systemThreadId,
                    displayName = existing.displayName ?: resolved,
                ))
            } else if (existing.displayName == null && resolved != null) {
                conversationDao.update(existing.copy(displayName = resolved))
            }
            return existing.id
        }

        // v1.3.10 — suffix-8 fallback : if the existing conversation was created from a raw
        // PDU address (e.g. "+33617332729") and we're now importing from `content://mms` with
        // the gateway-decorated form (e.g. "+33617332729/TYPE=PLMN"), the exact-CSV match
        // misses but the last 8 digits do agree. Same rationale as [ensureConversation].
        if (addresses.size == 1) {
            // v1.26.1 (audit H13) — rapprochement sur `blockKey()` (9 chiffres
            // significatifs) et non plus `phoneSuffix8()`.
            //
            // Huit chiffres amputaient le chiffre qui distingue un `06…` d'un `07…` :
            // `0612345678` et `0712345678` — DEUX PERSONNES DIFFÉRENTES — partageaient
            // leur clé. À l'import, les messages de l'une étaient rattachés à la
            // conversation de l'autre, sous son nom ; répondre dans ce fil envoyait au
            // mauvais destinataire. Le fichier `StringExt` documente déjà cette raison
            // pour la liste noire, et la passe de déduplication se disait elle-même
            // « PLUS stricte que le suffix-8 de la réception ».
            //
            // ⚠️ `stripMmsAddressSuffix` d'abord : l'en-tête `From:` d'un PDU porte
            // `/TYPE=PLMN`, or `blockKey()` bascule en mode alphanumérique dès qu'il voit
            // une lettre — sans ce nettoyage il rendrait la chaîne entière et casserait
            // précisément le cas que ce repli existe pour couvrir.
            val incomingKey = addresses.first().raw.stripMmsAddressSuffix().blockKey()
            if (incomingKey.length >= CONV_MATCH_MIN_DIGITS && incomingKey.all { it.isDigit() }) {
                val ident = phoneIdentity.snapshot()
                val oneToOne = conversationDao.snapshotOneToOneConversations()
                // v1.27.2 (audit Codex du 2026-08-05, P-11) — le seau `blockKey` ne suffit
                // pas : `+33 6 12 34 56 78` et `+1 561 234 5678` rendent la meme cle de neuf
                // chiffres. [phoneAddressesMatch] ajoute la desambiguisation par indicatif pays.
                val match = oneToOne.firstOrNull { conv ->
                    val convRaw = PhoneAddress.list(conv.addressesCsv).firstOrNull()?.raw
                    convRaw != null && ident.matches(convRaw, addresses.first().raw)
                }
                if (match != null) {
                    if (systemThreadId > 0L && match.threadId != systemThreadId) {
                        conversationDao.update(match.copy(
                            threadId = systemThreadId,
                            displayName = match.displayName ?: resolved,
                        ))
                    } else if (match.displayName == null && resolved != null) {
                        conversationDao.update(match.copy(displayName = resolved))
                    }
                    return match.id
                }
            }
        }

        return conversationDao.insert(
            ConversationEntity(
                // v1.28.3 — un `thread_id` AOSP est toujours ≥ 1 ; tout le reste vaut « inconnu ».
                // Les appelants d'import passent la valeur lue du fournisseur, qui a déjà été
                // filtrée plus haut, mais l'invariant de la colonne se tient ICI, au seul endroit
                // qui écrit — pas dans la promesse de six appelants.
                threadId = systemThreadId.takeIf { it > 0L },
                addressesCsv = csv,
                displayName = resolved,
                // Sentinel 0L — the **next** [touchConversation] call (which always follows an
                // ensure*) sets `lastMessageAt = maxOf(date, 0)` = the real message date. The
                // previous `System.currentTimeMillis()` default was a bug: importing 6-month-old
                // MMS would silently set lastMessageAt = now via the `maxOf(now, oldDate) = now`
                // clamp, scrambling the conversation list order during bulk import.
                lastMessageAt = 0L,
                lastMessagePreview = null,
                unreadCount = 0,
            ),
        )
    }

    /**
     * 2026-11-06 (courriel d'un utilisateur Visible/Verizon) — **les adresses d'une conversation importée.** Un
     * fil de groupe du fournisseur ([filsDeGroupe], déjà filtré par `FilsDeGroupe.lire`) devient la conversation
     * de ses membres ; tout autre fil, celle de l'adresse de sa première ligne, comme avant. L'import ouvrait
     * jusqu'ici chaque groupe sur cette seule adresse : il devenait la conversation d'un de ses membres, mêlée à
     * ses échanges privés, et une réponse n'allait qu'à lui.
     */
    private fun adressesDuFil(
        systemThreadId: Long,
        premiere: String,
        filsDeGroupe: Map<Long, List<String>>,
    ): List<PhoneAddress> =
        filsDeGroupe[systemThreadId]?.map(PhoneAddress::of) ?: listOf(PhoneAddress.of(premiere))

    /**
     * 2026-11-06 — **range dans la conversation de son groupe un fil de groupe que l'import d'avant la 1.30.0
     * avait versé dans une 1-à-1.** [telephonyUris] sont les messages du fil côté fournisseur ; seuls ceux que
     * l'application a importés, hors Coffre, bougent. La conversation du groupe n'est créée que s'il y a quelque
     * chose à y ranger : sinon une coquille vide resterait dans la liste.
     *
     * Les conversations quittées sont recalculées (aperçu, non-lus) et supprimées si plus rien ne les justifie
     * ([ConversationDao.deleteIfEmpty] garde brouillon, envoi programmé et Coffre). Une seule transaction :
     * déplacement et recalculs ensemble, ou rien.
     *
     * **Aucun message n'entre au Coffre ni n'en sort** : ceux du Coffre ne sont pas relevés (SQL de
     * [MessageDao.findRefsByTelephonyUris] et de [MessageDao.deplacerHorsCoffre]), et un groupe au Coffre ne reçoit pas
     * ceux restés dehors. Les liens de `thread_id`, eux, suivent la règle de l'import ([ensureConversationByThread]) :
     * un groupe au Coffre retrouvé par ses membres prend le fil, comme le prendrait le prochain import. Une 1-à-1 au
     * Coffre qui tient le fil le garde : les nouvelles lignes de ce fil y entrent, comme avant la 1.30.0.
     *
     * Relecture Claude du 2026-11-06 : quand une 1-à-1 n'avait reçu QUE des messages du groupe, c'était le groupe aux
     * yeux de l'utilisateur. Supprimée, elle lègue au groupe qu'on vient d'ouvrir ce qu'il y avait réglé (épinglée,
     * en sourdine, archivée, nom, couleur, avatar) — sinon un groupe mis en sourdine se remettait à sonner — et,
     * après la validation, ses notifications sont retirées (un tap ouvrait un fil supprimé, cf.
     * [dedupeSameNumberConversations]). Les aperçus que [MessageDao.refreshConversationPreview] vide (photo sans
     * légende) sont rétablis : [retablirLesApercus].
     *
     * @return le nombre de messages déplacés.
     */
    suspend fun regrouperFil(
        systemThreadId: Long,
        membres: List<String>,
        telephonyUris: List<String>,
    ): Int = withContext(io) {
        val supprimees = ArrayList<Long>()
        val deplaces = database.withTransaction {
            val lignes = telephonyUris.chunked(LOT_SQL).flatMap { messageDao.findRefsByTelephonyUris(it) }
            if (lignes.isEmpty()) return@withTransaction 0
            val groupe = ensureConversationByThread(systemThreadId, membres.map(PhoneAddress::of))
            val cible = conversationDao.findById(groupe)
            if (cible == null || cible.inVault) return@withTransaction 0
            val aDeplacer = lignes.filter { it.conversationId != groupe }
            if (aDeplacer.isEmpty()) return@withTransaction 0
            val groupeEtaitVide = messageDao.countSince(groupe, Long.MIN_VALUE) == 0
            val quittees = aDeplacer.map { it.conversationId }.toSet()
            val avant = (quittees + groupe).mapNotNull { conversationDao.findById(it) }
            val deplaces = aDeplacer.chunked(LOT_SQL).sumOf { lot ->
                messageDao.deplacerHorsCoffre(lot.map { it.id }, groupe)
            }
            for (conversation in quittees + groupe) {
                messageDao.refreshConversationPreview(conversation)
                conversationDao.recomputeUnreadCount(conversation)
            }
            quittees.filterTo(supprimees) { conversationDao.deleteIfEmpty(it) > 0 }
            retablirLesApercus(groupe, avant)
            // Seulement vers un groupe qui n'avait encore rien : un groupe déjà en usage garde SES réglages, `false`
            // compris — lui léguer « en sourdine » ou « archivée » le ferait taire ou disparaître (2e relecture).
            val legue = avant.singleOrNull { it.id != groupe }?.takeIf { groupeEtaitVide && it.id in supprimees }
            if (legue != null) leguerLesReglages(groupe, legue)
            deplaces
        }
        // Après la validation ; une notification qui résiste ne fait pas compter le fil, déjà rangé, comme en échec.
        for (id in supprimees) {
            runCatching { notifications.cancelAllForConversation(id) }
                .onFailure { Timber.w(it, "regrouperFil : notifications non retirees") }
        }
        deplaces
    }

    /**
     * [regrouperFil] — `refreshConversationPreview` écrit `messages.body`, vide pour une photo sans légende : son
     * libellé (« 🖼️ … ») ne vivait que dans l'aperçu de la conversation. Pour chaque conversation restante dont
     * l'aperçu est devenu vide : son dernier message n'a pas changé → son aperçu d'avant ; le groupe, dont le dernier
     * message vient d'une conversation quittée → l'aperçu qu'avait celle-ci, si c'est bien son dernier message qui est
     * parti (2e relecture : une date égale seule pourrait désigner un message privé resté sur place).
     */
    private suspend fun retablirLesApercus(groupe: Long, avant: List<ConversationEntity>) {
        val apres = avant.associate { it.id to conversationDao.findById(it.id) }
        for (ancienne in avant) {
            val actuelle = apres[ancienne.id] ?: continue
            if (!actuelle.lastMessagePreview.isNullOrBlank()) continue
            val apercu = when {
                actuelle.lastMessageAt == ancienne.lastMessageAt -> ancienne.lastMessagePreview
                actuelle.id == groupe -> avant.firstOrNull { source ->
                    source.id != groupe &&
                        source.lastMessageAt == actuelle.lastMessageAt &&
                        apres[source.id]?.lastMessageAt != source.lastMessageAt
                }?.lastMessagePreview
                else -> null
            }
            if (!apercu.isNullOrBlank()) conversationDao.update(actuelle.copy(lastMessagePreview = apercu))
        }
    }

    /** [regrouperFil] — ce que la conversation [legue] avait réglé ; champ par champ, le groupe garde le sien. */
    private suspend fun leguerLesReglages(groupe: Long, legue: ConversationEntity) {
        val apres = conversationDao.findById(groupe) ?: return
        val complete = apres.copy(
            pinned = apres.pinned || legue.pinned,
            archived = apres.archived || legue.archived,
            muted = apres.muted || legue.muted,
            customName = apres.customName ?: legue.customName,
            bubbleColorArgb = apres.bubbleColorArgb ?: legue.bubbleColorArgb,
            avatarUri = apres.avatarUri ?: legue.avatarUri,
        )
        if (complete != apres) conversationDao.update(complete)
    }

    /**
     * v1.28.4 — **un groupe se reconnaît à ses membres, pas à l'écriture de leurs numéros.** Mesuré
     * sur le S24 : le groupe composé en national (`0617…;0698…`) et le même groupe reconstitué
     * depuis un PDU en international (`+33617…;+33698…`) faisaient deux fils. Le jumeau du repli
     * 1-à-1, en second choix après la CSV exacte, aux deux points de rapprochement — cf.
     * [ConversationRepositoryImpl.matchGroupByIdentity].
     */
    private suspend fun rapprocherGroupe(addresses: List<PhoneAddress>): ConversationEntity? =
        if (addresses.size > 1) {
            ConversationRepositoryImpl.matchGroupByIdentity(
                conversationDao.snapshotGroupConversations(),
                addresses,
                phoneIdentity.snapshot()::matches,
            )
        } else {
            null
        }

    private suspend fun ensureConversation(addresses: List<PhoneAddress>): Long {
        val csv = addresses.sortedBy { it.normalized }.toCsv()
        val resolved = if (addresses.size == 1) resolveDisplayName(addresses.first().raw) else nomDeGroupe(addresses)

        // 1) Exact-CSV match — chemin rapide, couvre la majorité des cas (même format
        //    d'adresse stocké et présenté).
        (conversationDao.findByAddressesCsv(csv) ?: rapprocherGroupe(addresses))?.let { existing ->
            if (existing.displayName == null && resolved != null) {
                conversationDao.update(existing.copy(displayName = resolved))
            }
            return existing.id
        }

        // 2) v1.3.3 — FALLBACK matching par suffix 8 chiffres pour les conversations
        //    1-to-1. Sans ce fallback, un SMS reçu en format national `0612345678` créerait
        //    une 2ᵉ conversation alors qu'une conv existe déjà en format international
        //    `+33612345678` (importée du système). Bug user-visible : liste des
        //    conversations qui se remplit de doublons VIDES à chaque SMS reçu (les
        //    messages tombent dans la conv "broadcast" pendant que la conv "import"
        //    historique reste figée).
        //
        //    Restreint aux conv 1-to-1 (`snapshotOneToOneConversations` filtre déjà les
        //    groupes). Pour les groupes, le matching CSV strict reste la bonne approche :
        //    deux participants partiels ne doivent PAS être confondus avec un autre
        //    groupe via suffix.
        if (addresses.size == 1) {
            // v1.26.1 (audit H13) — rapprochement sur `blockKey()` (9 chiffres
            // significatifs) et non plus `phoneSuffix8()`.
            //
            // Huit chiffres amputaient le chiffre qui distingue un `06…` d'un `07…` :
            // `0612345678` et `0712345678` — DEUX PERSONNES DIFFÉRENTES — partageaient
            // leur clé. À l'import, les messages de l'une étaient rattachés à la
            // conversation de l'autre, sous son nom ; répondre dans ce fil envoyait au
            // mauvais destinataire. Le fichier `StringExt` documente déjà cette raison
            // pour la liste noire, et la passe de déduplication se disait elle-même
            // « PLUS stricte que le suffix-8 de la réception ».
            //
            // ⚠️ `stripMmsAddressSuffix` d'abord : l'en-tête `From:` d'un PDU porte
            // `/TYPE=PLMN`, or `blockKey()` bascule en mode alphanumérique dès qu'il voit
            // une lettre — sans ce nettoyage il rendrait la chaîne entière et casserait
            // précisément le cas que ce repli existe pour couvrir.
            val incomingKey = addresses.first().raw.stripMmsAddressSuffix().blockKey()
            if (incomingKey.length >= CONV_MATCH_MIN_DIGITS && incomingKey.all { it.isDigit() }) {
                val ident = phoneIdentity.snapshot()
                val oneToOne = conversationDao.snapshotOneToOneConversations()
                // v1.27.2 (audit Codex du 2026-08-05, P-11) — le seau `blockKey` ne suffit
                // pas : `+33 6 12 34 56 78` et `+1 561 234 5678` rendent la meme cle de neuf
                // chiffres. [phoneAddressesMatch] ajoute la desambiguisation par indicatif pays.
                val match = oneToOne.firstOrNull { conv ->
                    val convRaw = PhoneAddress.list(conv.addressesCsv).firstOrNull()?.raw
                    convRaw != null && ident.matches(convRaw, addresses.first().raw)
                }
                if (match != null) {
                    if (match.displayName == null && resolved != null) {
                        conversationDao.update(match.copy(displayName = resolved))
                    }
                    return match.id
                }
            }
        }

        // 3) Vraiment nouvelle conversation — création.
        //
        // v1.28.3 (F01) — `threadId = null` et non plus `0L`. La réception ne consulte jamais
        // `content://mms-sms/threadID`, donc toute conversation créée ici est sans fil système
        // jusqu'à la resynchro suivante. Avec la sentinelle `0L` sous un index UNIQUE, deux
        // correspondants inconnus reçus dans le même intervalle se chassaient l'un l'autre :
        // le second insert supprimait la conversation du premier, messages compris.
        return conversationDao.insert(
            ConversationEntity(
                threadId = null,
                addressesCsv = csv,
                displayName = resolved,
                // Same sentinel as `ensureConversationByThread` — see comment there.
                lastMessageAt = 0L,
                lastMessagePreview = null,
                unreadCount = 0,
            ),
        )
    }

    /**
     * v1.22.x — dédup « one-heal » des conversations 1-to-1 du MÊME numéro laissées en double par
     * les versions antérieures aux correctifs de threading (fallback suffix-8 à la réception v1.3.3
     * + `findOrCreate` au composer v1.21.1). Ces correctifs empêchent les NOUVEAUX doublons mais ne
     * fusionnent pas ceux déjà en base — cette passe les réunit.
     *
     * Appelée au cold-start ([com.filestech.sms.MainApplication]), en tâche de fond ; idempotente
     * (une 2ᵉ passe ne trouve plus aucun groupe ≥ 2 → no-op).
     *
     * Sûreté (« ne jamais fusionner deux personnes différentes ») :
     *   - clé de fusion = **E.164** (région SIM/réglage résolue une seule fois), PLUS stricte que
     *     le suffix-8 de la réception : deux numéros distincts partageant leurs 8 derniers chiffres
     *     (ex. `06…12345678` vs `07…12345678`) obtiennent des clés différentes → non fusionnés. Un
     *     numéro non normalisable (short code, expéditeur alphanumérique, région inconnue) n'a pas
     *     de clé `+…` → jamais fusionné.
     *   - coffre-fort EXCLU (`in_vault` filtré) : contexte sensible jamais touché.
     *   - reparent des messages AVANT suppression de la conversation source (FK `onDelete = CASCADE`
     *     sur `messages.conversation_id` — supprimer d'abord effacerait les messages).
     *   - fusion dans une transaction unique ; `unread_count` recalculé depuis les messages réels.
     *   - `scheduled_messages.conversation_id` est reparenté vers le survivant (cohérence des
     *     données, même si l'envoi programmé résout aujourd'hui ses destinataires via `addressesCsv`).
     *   - le `threadId` système AOSP d'une victime est repris par le survivant s'il n'en avait pas,
     *     pour ne pas dégrader la propagation `markRead` vers `content://sms|mms`.
     *
     * Retourne `true` si au moins un groupe de doublons a été fusionné, `false` si la base était
     * déjà propre — l'appelant s'en sert pour ne mémoriser la complétion qu'une fois propre.
     */
    suspend fun dedupeSameNumberConversations(): Boolean = withContext(io) {
        val oneToOne = conversationDao.snapshotOneToOneConversations().filterNot { it.inVault }
        if (oneToOne.size < 2) return@withContext false
        // 🔴 v1.27.2 (audit Codex final, F-01 — le JUMEAU) — region HYDRATEE.
        //
        // Cette passe lisait `defaultRegionIso()`, donc `settings.state.value`, dont la valeur
        // initiale est la configuration par defaut. Sur un demarrage a froid, l'override
        // « Indicatif pays par defaut » etait ignore : la dedup ne trouvait alors aucun groupe a
        // fusionner, rendait `false`... et `StartupMigrations` posait DEFINITIVEMENT son drapeau
        // `dedupSameNumberV1230`. Les doublons devenaient permanents, sans rejeu possible.
        //
        // On passe par le meme instantane que le reste de l'identite.
        val ident = phoneIdentity.snapshot()
        val candidates = oneToOne.mapNotNull { conv ->
            val raw = PhoneAddress.list(conv.addressesCsv).singleOrNull()?.raw ?: return@mapNotNull null
            DedupCandidate(id = conv.id, rawAddress = raw, lastMessageAt = conv.lastMessageAt)
        }
        val plans = planSameNumberMerges(candidates) { raw -> ident.canonical(raw) }
        // ⚠️ Sans region fiable, aucune forme nationale ne se canonicalise : ne rien trouver ne
        // prouve alors RIEN. On rend `true` pour que la migration one-shot ne se croie pas
        // terminee et rejoue au prochain demarrage, region hydratee.
        if (plans.isEmpty()) return@withContext !ident.regionKnown
        // v1.28.7 (relecture GPT 5.2) — les victimes REELLEMENT supprimees, relevees dans la
        // transaction. Un plan dont le survivant manque est saute (`continue` ci-dessous) sans rien
        // supprimer : annuler ses notifications apres coup les couperait sur des conversations
        // toujours presentes. Le cas est juge inatteignable, mais la garde doit rester vraie le
        // jour ou l'invariant casserait.
        val victimesSupprimees = mutableListOf<Long>()
        database.withTransaction {
            for (plan in plans) {
                // 1) reparent AVANT toute suppression (FK CASCADE sur messages.conversation_id).
                //    scheduled_messages est aussi reparenté (pas de FK, mais cohérence des données).
                for (victimId in plan.victimIds) {
                    messageDao.reparentMessages(
                        fromConversationId = victimId,
                        toConversationId = plan.survivorId,
                    )
                    scheduledMessageDao.reparentConversationId(
                        fromConversationId = victimId,
                        toConversationId = plan.survivorId,
                    )
                }
                // 2) fusion des métadonnées sur le survivant. Épinglage/muet = OR (on ne perd pas
                //    un flag posé sur l'une des deux) ; nom/apparence/brouillon = 1ʳᵉ valeur non
                //    nulle ; aperçu + date pris sur la conversation la plus récente du groupe.
                val survivor = conversationDao.findById(plan.survivorId)
                if (survivor == null) {
                    // Groupes disjoints + reparent-avant-delete rendent ce cas non atteignable ;
                    // on loggue au cas où une régression future casserait cet invariant.
                    Timber.e("dedupe: survivant %d introuvable, groupe ignoré", plan.survivorId)
                    continue
                }
                val victims = plan.victimIds.mapNotNull { conversationDao.findById(it) }
                val newest = (victims + survivor).maxByOrNull { it.lastMessageAt } ?: survivor
                conversationDao.update(
                    survivor.copy(
                        lastMessageAt = newest.lastMessageAt,
                        lastMessagePreview = newest.lastMessagePreview,
                        pinned = survivor.pinned || victims.any { it.pinned },
                        muted = survivor.muted || victims.any { it.muted },
                        // D1 (audit) — ne reste archivée QUE si TOUTES l'étaient : sinon une conv
                        // active fusionnée pourrait disparaître de la liste principale selon quel
                        // doublon a la date la plus récente (survivant élu).
                        archived = survivor.archived && victims.all { it.archived },
                        displayName = survivor.displayName ?: victims.firstNotNullOfOrNull { it.displayName },
                        avatarUri = survivor.avatarUri ?: victims.firstNotNullOfOrNull { it.avatarUri },
                        bubbleColorArgb = survivor.bubbleColorArgb ?: victims.firstNotNullOfOrNull { it.bubbleColorArgb },
                        // 2026-12-24 — et la sonnerie : la même personne garde la sienne après la fusion.
                        notificationChannelId = survivor.notificationChannelId
                            ?: victims.firstNotNullOfOrNull { it.notificationChannelId },
                        // D2 (audit) — concatène les brouillons non-vides (survivant + victimes) au
                        // lieu d'écraser : un texte non envoyé tapé dans un doublon ne doit pas être
                        // perdu silencieusement à la fusion.
                        draft = (listOfNotNull(survivor.draft?.takeIf { it.isNotBlank() }) +
                            victims.mapNotNull { v -> v.draft?.takeIf { it.isNotBlank() } })
                            .distinct()
                            .joinToString("\n\n")
                            .takeIf { it.isNotBlank() },
                    ),
                )
                // 3) suppression des conversations sources (désormais vidées de leurs messages).
                for (victimId in plan.victimIds) {
                    conversationDao.delete(victimId)
                    victimesSupprimees += victimId
                }
                // 3bis) D3 (audit) — reprise du threadId système AOSP. Si le survivant n'en a pas
                //   (créé via ensureConversation → threadId=null) mais qu'une victime en portait un
                //   (créée via ensureConversationByThread à l'import système), on le récupère pour
                //   que markRead continue de propager READ=1 vers content://sms|mms. FAIT APRÈS le
                //   delete des victimes : l'index `conversations.thread_id` est UNIQUE, la victime
                //   détenait encore ce threadId jusqu'à sa suppression.
                if (survivor.threadId == null) {
                    val recovered = victims.firstNotNullOfOrNull { it.threadId?.takeIf { t -> t > 0L } }
                    if (recovered != null) {
                        conversationDao.setThreadId(plan.survivorId, recovered)
                    }
                }
            }
            // 4) recalcule conversations.unread_count depuis les messages réellement non lus.
            conversationDao.recomputeAllUnreadCounts()
        }
        // v1.28.7 — APRÈS la validation, et pour les seules victimes réellement supprimées. Leurs
        // messages vivent désormais sous le survivant, mais leurs notifications portaient le tag de
        // la conversation supprimée : un tap ouvrait un fil qui n'existe plus (`AppRoot` navigue
        // vers l'identifiant sans vérifier qu'il existe). On les retire plutôt que de les laisser
        // mentir ; le compteur de non-lus du survivant, recalculé plus haut, porte toujours ces
        // messages.
        for (victimId in victimesSupprimees) notifications.cancelAllForConversation(victimId)
        Timber.i("dedupeSameNumberConversations: %d groupe(s) de doublons fusionné(s)", plans.size)
        true
    }

    private suspend fun touchConversation(convId: Long, date: Long, preview: String, deltaUnread: Int) {
        val current = conversationDao.findById(convId) ?: return
        // v1.27.2 (relecture Gemini du 2026-08-05) — 🔴 L'APERÇU ÉTAIT LE JUMEAU OUBLIÉ DE LA DATE.
        //
        // `lastMessageAt` était protégé par `maxOf` contre un recul dans le temps — un import par
        // lots, ou un message retardé par le réseau, ne devait pas faire remonter une vieille date.
        // La ligne suivante écrasait pourtant `lastMessagePreview` **sans la même garde**.
        //
        // Résultat : la conversation gardait sa date récente, restait donc en haut de la liste,
        // mais affichait le texte d'un message parfois vieux de plusieurs années. Deux champs qui
        // décrivent le MÊME message et qui pouvaient se contredire.
        //
        // On n'écrit désormais l'aperçu que si ce message est bien le plus récent. Le `>=` couvre
        // l'égalité stricte : deux messages à la même milliseconde, le dernier arrivé gagne, ce
        // qui reste le comportement d'avant.
        val isNewest = date >= current.lastMessageAt
        conversationDao.update(
            current.copy(
                lastMessageAt = maxOf(date, current.lastMessageAt),
                lastMessagePreview =
                if (isNewest) preview.take(MAX_PREVIEW) else current.lastMessagePreview,
                unreadCount = (current.unreadCount + deltaUnread).coerceAtLeast(0),
            ),
        )
    }

    private companion object {
        const val MAX_PREVIEW = 240

        /** 2026-11-06 — lignes par requête de [regrouperFil], sous la limite de 999 paramètres de SQLite. */
        const val LOT_SQL = 500

        /**
         * v1.3.7 (F5 audit) — borne LRU du cache `displayNameCache`. 1000 entrées couvre largement
         * un compte normal (correspondants distincts + senders alphanumériques opérateurs/banques).
         * Au-delà, l'éviction LRU drop les expéditeurs anciens d'abord — les conversations actives
         * restent toujours résolues en cache chaud sans coût ContentProvider.
         */
        const val DISPLAY_NAME_CACHE_MAX = 1000

        /**
         * v1.6.2 (Tapback fold bugfix) — borne du fallback fuzzy de fold Tapback.
         * 50 messages OUTGOING couvrent largement le scénario réel (l'utilisateur
         * réagit dans la fenêtre courte qui suit un envoi, pas 3 semaines plus tard).
         * Coût mémoire négligeable (~50 × 200 B = 10 KB), une seule query Room
         * supplémentaire grâce au LIMIT côté DAO — déclenchée UNIQUEMENT quand la
         * LIKE rapide a échoué (cas body OUTGOING multi-ligne).
         */
        const val TAPBACK_FALLBACK_LOOKUP_LIMIT = 50
    }
}

/**
 * v1.6.2 — collapse de tout whitespace (espaces multiples, tabs, newlines `\n` `\r`,
 * U+2028, U+2029, etc.) en un espace simple + trim. Utilisé pour le fallback de fold
 * Tapback : l'encoder normalise déjà côté envoyeur, on doit le faire aussi côté
 * receveur pour comparer le previewPrefix au body OUTGOING d'origine.
 */
private fun String.collapseWhitespace(): String =
    // NBSP et espace fine insécable comptent comme espaces, des deux côtés : un iPhone en met
    // parfois entre les mots, un corps français les garde souvent (« Ça va ? »). Le décodeur
    // laisse la citation telle quelle ; c'est ici, à la comparaison, qu'elles s'équivalent.
    this.replace(WHITESPACE_RUNS, " ").trim()

/** Suites d'espaces, NBSP et espace fine insécable comprises : cf. [collapseWhitespace]. Compilée une fois. */
private val WHITESPACE_RUNS = Regex("[\\s\\u00A0\\u202F]+")

/**
 * Texte comparable entre une citation reçue et un corps sortant stocké :
 * [collapseWhitespace], sans les marques de direction LRM, RLM et ALM (U+200E, U+200F,
 * U+061C). L'arabe, l'hébreu et le persan les emploient dans un texte ordinaire ; la
 * réception (`stripInvisibleChars`) les retire de la citation qu'un iPhone renvoie, alors
 * que notre corps sortant les garde. Les autres invisibles ne sont pas traités : aucune
 * langue ne les emploie dans un message ordinaire.
 */
private fun String.forQuoteMatch(): String =
    this.replace(DIRECTION_MARKS, "").collapseWhitespace()

/** LRM, RLM, ALM : cf. [forQuoteMatch]. */
private val DIRECTION_MARKS = Regex("[\\u200E\\u200F\\u061C]")

/**
 * Le message visé par une réaction citée ([bodyPrefix], `…` final retiré par le décodeur si [wasTruncated]), dans la
 * conversation [conversationId]. Fenêtre des [limite] derniers messages de chaque sens, le plus récent d'abord. Dans
 * l'ordre :
 *
 *  1. **notre message, mot pour mot** : on réagit d'ordinaire à ce qu'on a reçu, donc le correspondant à NOS messages.
 *     Mot pour mot aussi quand la citation finit par `…` : un iPhone cite le message entier, et « On verra… » ne doit
 *     pas aller à un « On verra demain » plus récent ;
 *  2. **le sien, mot pour mot** : un iPhone ou Google Messages laisse réagir à son propre message. Avant tout préfixe :
 *     une égalité sur le sien vaut mieux qu'une ressemblance sur le nôtre ;
 *  3. citation coupée seulement, **le début** du nôtre (plus anciens compris, par le LIKE SQL), puis du sien.
 *
 * Sous [CITATION_COUPEE_MIN] caractères, une citation coupée ne désigne personne : « I… » irait au premier message
 * commençant par « I », et le SMS disparaîtrait du fil. Il reste alors un texte.
 */
private suspend fun MessageDao.cibleDeCitation(
    conversationId: Long,
    bodyPrefix: String,
    wasTruncated: Boolean,
    limite: Int,
): MessageEntity? {
    val prefixe = bodyPrefix.forQuoteMatch()
    val citation = if (wasTruncated) "$prefixe…" else prefixe
    fun List<MessageEntity>.egal() = firstOrNull { it.body.forQuoteMatch() == citation }
    fun List<MessageEntity>.commencant() = firstOrNull { it.body.forQuoteMatch().startsWith(prefixe) }

    val nosEnvois = findRecentOutgoingForConversation(conversationId, limite)
    nosEnvois.egal()?.let { return it }
    val lesSiens = findRecentIncomingForConversation(conversationId, limite)
    lesSiens.egal()?.let { return it }
    if (!wasTruncated || prefixe.length < CITATION_COUPEE_MIN) return null
    return nosEnvois.commencant()
        ?: findMostRecentOutgoingByBodyPrefix(conversationId, escapeForSqlLike(bodyPrefix))
        ?: lesSiens.commencant()
}

/**
 * Longueur minimale d'une citation coupée. SMS Tech ne coupe jamais sous huit caractères (`coerceAtLeast(8)` dans
 * `SendReactionUseCase`), moins l'espace ou le demi-emoji retirés en bout ; les anciens iPhone coupaient à cinquante.
 */
private const val CITATION_COUPEE_MIN = 6

/**
 * Escapes the three SQL LIKE wildcards (`%`, `_`, `\`) so a body containing them
 * is matched literally. Mirrors the `ESCAPE '\'` clause in the DAO query.
 */
private fun escapeForSqlLike(input: String): String =
    input
        .replace("""\""", """\\""")
        .replace("""%""", """\%""")
        .replace("""_""", """\_""")

/**
 * v1.26.1 (audit H13) — nombre minimal de chiffres exigé pour rapprocher deux écritures
 * d'un même correspondant.
 *
 * ⚠️ HUIT, et non neuf. Une première version exigeait 9, par symétrie avec
 * `BLOCK_KEY_SIGNIFICANT_DIGITS`. La revue a montré que c'était une RÉGRESSION : comme
 * `blockKey()` PLAFONNE déjà à 9 chiffres, exiger `length >= 9` revenait à exiger
 * exactement 9 — donc à ne plus jamais rapprocher un numéro national à 8 chiffres
 * significatifs (Singapour, Hong Kong…), qui matchait pourtant très bien avant.
 *
 * Le seuil ne sert qu'à écarter les codes courts, qu'on ne doit jamais rapprocher par
 * suffixe. C'est `blockKey()` — et non ce seuil — qui apporte la discrimination : deux
 * numéros français produisent deux clés de 9 chiffres DIFFÉRENTES, donc le défaut
 * `0612345678` / `0712345678` reste corrigé, la comparaison étant une égalité stricte
 * entre chaînes de même longueur.
 *
 * v1.27.2 (audit externe 2026-08-04 #1) — sorti du companion PRIVÉ de [ConversationMirror]
 * en top-level `internal` : le même seuil garde désormais le jumeau composition
 * [ConversationRepositoryImpl.matchOneToOneByBlockKey]. Une valeur dupliquée aurait pu
 * dériver et rouvrir l'asymétrie réception/composition que ce correctif ferme.
 */
internal const val CONV_MATCH_MIN_DIGITS = 8

/**
 * 2026-11-10 (issue #87) — [existant], qui porte l'adresse système de [msg], est-il ce même message, miroité par
 * une synchronisation ? Le sens, l'heure, l'adresse et le texte : deux SMS différents peuvent partager la date
 * (relectures du 2026-11-10) — celle du centre SMS, à la seconde, pour un SMS reçu avant la 1.30.1 ; son heure
 * d'arrivée depuis, identique dans sa copie système (issue #89). Le moindre écart fait
 * écrire le message : cf. « Dans le doute, on écrit » dans `ConversationMirror.insererApresEcritureSysteme`.
 * Hors de la classe, qui est au plafond de fonctions de detekt ; elle n'en utilise rien.
 */
private fun estLeMemeMessage(existant: MessageEntity, msg: MessageEntity, corpsSysteme: String): Boolean =
    existant.direction == msg.direction &&
        existant.date == msg.date &&
        existant.address == msg.address &&
        (existant.body == corpsSysteme || existant.body == msg.body)
