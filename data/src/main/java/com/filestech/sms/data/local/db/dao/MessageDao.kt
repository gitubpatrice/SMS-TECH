package com.filestech.sms.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.model.MessageSearchHit
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    /**
     * v1.4.1 — excludes the **reaction sentinel rows** so the thread doesn't paint
     * an empty bubble for every Tapback-folded reaction. Two flavors of sentinel
     * exist :
     *
     *   - **Incoming sentinel** — inserted by [com.filestech.sms.data.repository
     *     .ConversationMirror.upsertReactionSentinel] after we fold an incoming
     *     Tapback SMS into a reaction badge. Carries the `telephony_uri` of the
     *     system inbox row so the UNIQUE index blocks
     *     [com.filestech.sms.data.sync.TelephonySyncManager] from re-importing
     *     the `Reacted ❤️ to «…»` body as a phantom text bubble.
     *   - **Outgoing sentinel** — inserted by [com.filestech.sms.data.repository
     *     .ConversationMirror.upsertOutgoingSms] when [SendReactionUseCase]
     *     passes `localMirrorBody = ""`. The Tapback SMS is still on the wire +
     *     in the system inbox (read by other SMS apps / the correspondent), but
     *     the reactor doesn't see a redundant outgoing text bubble in their own
     *     thread — they already have the local badge on the message they
     *     reacted to.
     *
     * Both sentinels used to be recognised by their SHAPE — `body = ''` + no attachment + no
     * reaction emoji — on the assumption that a legitimate empty body always carries an
     * attachment. **That assumption was false**: a captionless MMS restored from a backup
     * comes back without its attachments (the backup does not carry them) and took exactly
     * that shape — imported, counted, shown nowhere.
     *
     * v1.28.4 — the sentinel now DECLARES itself (`hidden = 1`, set by its only two producers)
     * and every reader filters on that column, never on the shape.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND hidden = 0
        ORDER BY date ASC, id ASC
        """
    )
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    /**
     * Bounded window: the [limit] most recent messages, returned oldest-first for the UI.
     *
     * v1.24.0 (finding A) — [observeForConversation] has no `LIMIT`, so every incoming SMS and
     * every draft keystroke re-read, re-mapped and re-diffed the whole thread. On a 5 000-message
     * conversation that is 5 000 rows of work per emission. The thread UI uses this window
     * instead; [observeForConversation] stays unbounded because the PDF export
     * (`ExportConversationPdfUseCase`) must see the entire history — bounding it would silently
     * export a truncated document.
     *
     * The `id` tie-breaker is **not optional**. `date` alone is not unique — a multipart MMS lands
     * with identical timestamps — and without a total order the window boundary is
     * non-deterministic, so a row can be dropped or duplicated between two emissions.
     *
     * The `(conversation_id, date)` index covers this ordering; no new index is needed.
     *
     * The exclusion predicate is kept verbatim from [observeForConversation] — it hides the
     * reaction sentinels documented there.
     */
    @Query(
        """
        SELECT * FROM (
            SELECT * FROM messages
            WHERE conversation_id = :conversationId
              AND hidden = 0
            ORDER BY date DESC, id DESC
            LIMIT :limit
        ) ORDER BY date ASC, id ASC
        """
    )
    fun observeWindowForConversation(conversationId: Long, limit: Int): Flow<List<MessageEntity>>

    /**
     * Whole-thread statistics, computed in SQL over **every** message — never over the loaded
     * window.
     *
     * The conversation info panel shows "N messages, from … to …". Deriving those from the window
     * would quietly report the window's own bounds as the conversation's, so a 5 000-message
     * thread would claim to hold 200 and to start last Tuesday. `COUNT`/`MIN`/`MAX` over the
     * indexed `(conversation_id, date)` pair is cheap enough to observe continuously.
     *
     * Same exclusion predicate as [observeWindowForConversation].
     */
    @Query(
        """
        SELECT COUNT(*) AS total, MIN(date) AS firstAt, MAX(date) AS lastAt FROM messages
        WHERE conversation_id = :conversationId
          AND hidden = 0
        """
    )
    fun observeStatsForConversation(conversationId: Long): Flow<ThreadStats>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun findById(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE telephony_uri = :uri LIMIT 1")
    suspend fun findByTelephonyUri(uri: String): MessageEntity?

    /**
     * 2026-12-02 — nos lignes qui portent ces adresses système, Coffre compris (cf.
     * `IdentifiantsRedonnes`). L'appelant découpe au-delà de 999 paramètres.
     */
    @Query("SELECT * FROM messages WHERE telephony_uri IN (:uris)")
    suspend fun findByTelephonyUris(uris: List<String>): List<MessageEntity>

    /**
     * 2026-11-10 (issue #87) — retire à une ligne son lien vers la base SMS d'Android, quand ce lien désigne
     * une ligne système qui n'existe plus (cf. `ConversationMirror.insererApresEcritureSysteme`). Le message
     * reste ; seule disparaît une adresse qui, sinon, ferait effacer chez Android le message d'un autre.
     */
    @Query("UPDATE messages SET telephony_uri = NULL WHERE id = :id")
    suspend fun detacherDuSysteme(id: Long): Int

    /** One-shot suspend snapshot used by deletion paths that need each row's telephony URI. */
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId")
    suspend fun findByConversation(conversationId: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(messages: List<MessageEntity>): List<Long>

    @Update
    suspend fun update(message: MessageEntity)

    @Query("UPDATE messages SET read = 1 WHERE conversation_id = :conversationId AND read = 0")
    suspend fun markConversationRead(conversationId: Long)

    /**
     * v1.8.0 (post-audit fix unread badges) — marque TOUS les messages INCOMING
     * comme lus en masse. Utilisé pour la migration one-shot vers v1.8.0 qui
     * purge l'état legacy v1.7.1 (compteurs inflated + flags `read=0`
     * désynchronisés du système Android). Aligne le cache Room sur la réalité
     * usuelle de l'utilisateur (les messages anciens sont déjà lus, dans
     * SMS Tech ou ailleurs).
     *
     * Direction INCOMING = `0`. Idempotent — re-exécuter ne change rien.
     * Aussi exposé via Settings → Avancé "Tout marquer comme lu" pour permettre
     * à l'utilisateur de re-aligner à tout moment si Room se désynchronise
     * à nouveau (lecture dans une autre app SMS).
     */
    /*
     * v1.27.2 (relecture Gemini du 2026-08-05) — le Coffre est désormais EXCLU.
     *
     * La requête écrivait sur toute la base. « Tout marquer comme lu », depuis les Réglages ou
     * depuis la migration de démarrage, marquait donc lus les messages du Coffre **alors qu'il est
     * verrouillé** : une écriture dans une zone censée être inaccessible, et la perte de l'état
     * « non lu » que l'utilisateur retrouverait en l'ouvrant.
     *
     * Sous-requête plutôt que `JOIN` : SQLite n'accepte pas de jointure dans un `UPDATE`. L'index
     * sur `in_vault` (cf. [ConversationEntity]) la rend négligeable.
     */
    @Query(
        """
        UPDATE messages SET read = 1
        WHERE direction = 0 AND read = 0
          AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun markAllIncomingAsRead(): Int

    /**
     * 2026-12-25 — le dernier message REÇU de la conversation, celui que « marquer comme non lu » vise ; `null` si elle
     * n'en a aucun. Jamais une sentinelle de réaction (`hidden = 1`) : invisible, elle ne compte pas dans les non-lus
     * ([ConversationDao.recomputeUnreadCount]). `direction = 0` = reçu (`MessageEnumConverters`).
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE conversation_id = :conversationId AND direction = 0 AND hidden = 0
         ORDER BY date DESC, id DESC
         LIMIT 1
        """,
    )
    suspend fun dernierRecu(conversationId: Long): MessageEntity?

    @Query("UPDATE messages SET read = :read WHERE id = :id")
    suspend fun setRead(id: Long, read: Boolean)

    @Query("UPDATE messages SET starred = :starred WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean)

    // v1.16.0 — Paramètre `status` typé MessageStatus (était Int). Le TypeConverter
    // [com.filestech.sms.data.local.db.MessageEnumConverters] convertit en Int pour
    // le binding SQL. Type safety au call-site, schéma DB inchangé.
    /**
     * v1.26.1 (audit M6) — détecte un doublon lors d'une RESTAURATION, pour les lignes qui n'ont
     * pas de `telephony_uri`.
     *
     * La déduplication de la restauration repose sur l'index `UNIQUE(telephony_uri)` combiné à
     * `OnConflictStrategy.IGNORE`. Or la colonne est NULLABLE, et SQLite considère deux NULL
     * comme distincts : l'index ne dédoublonne donc RIEN pour les lignes sans URI — tous les MMS
     * sortants, et les SMS dont l'écriture dans la base système avait échoué. Restaurer deux fois
     * la même sauvegarde les dupliquait sans limite, alors que la chaîne affichée à l'utilisateur
     * affirme « les messages existants sont conservés (pas de doublons) ».
     *
     * Clé de repli : même conversation, même horodatage, même sens, même corps.
     *
     * # v1.28.3 (F25) — quatre criteres ne suffisaient pas, et l'erreur etait SILENCIEUSE
     *
     * La sauvegarde ne transporte ni la table `attachments` ni les fichiers : un MMS restaure est
     * une ligne au corps souvent VIDE. La cle se reduisait alors a « meme conversation, meme
     * milliseconde, meme sens » — et deux photos distinctes envoyees dans la meme seconde y
     * repondaient de la meme facon. La seconde etait comptee « ignoree » et PERDUE, sans trace,
     * alors que l'utilisateur venait de restaurer pour la retrouver.
     *
     * Trois criteres de plus, tous deja presents dans la sauvegarde et tous NULL-safe la ou il le
     * faut (`IS` et non `=`, sans quoi une colonne nulle ne s'egale jamais elle-meme) :
     *
     *  - **`type`** — un SMS et un MMS ne se confondent plus ;
     *  - **`date_sent`** — pose par le reseau, il separe deux envois que `date` rapproche ;
     *  - **`sub_id`** — deux SIM, deux lignes distinctes.
     *
     * Le resserrement ne peut RIEN dupliquer de ce qui etait dedoublonne : restaurer deux fois la
     * meme sauvegarde produit des lignes identiques sur les sept criteres, qui se rencontrent
     * donc toujours. Il ne fait qu'ecarter des rapprochements que rien ne prouvait — et entre
     * perdre un message en silence et en montrer un en double, seul le second se voit et se
     * corrige.
     */
    @Query(
        """
        SELECT id FROM messages
        WHERE conversation_id = :conversationId AND date = :date
          AND direction = :direction AND body = :body
          AND type = :type
          AND date_sent IS :dateSent
          AND sub_id IS :subId
        LIMIT 1
        """,
    )
    suspend fun findRestoreDuplicate(
        conversationId: Long,
        date: Long,
        direction: com.filestech.sms.domain.model.MessageDirection,
        body: String,
        type: com.filestech.sms.domain.model.MessageType,
        dateSent: Long?,
        subId: Int?,
    ): Long?

    @Query("UPDATE messages SET status = :status, error_code = :errorCode WHERE id = :id")
    suspend fun updateStatus(id: Long, status: com.filestech.sms.domain.model.MessageStatus, errorCode: Int? = null)

    /**
     * v1.26.1 (audit M8) — promotion de statut qui NE PEUT PAS écraser un échec.
     *
     * Un SMS long part en plusieurs parties, et `SmsSenderImpl` construit un `PendingIntent` par
     * partie. Chaque accusé écrivait le statut sans agrégation : sur un message de trois
     * segments, un échec de la partie 0 posait `FAILED`, puis les accusés positifs des parties 1
     * et 2 le repassaient à `SENT`. Le destinataire recevait un message TRONQUÉ, l'expéditeur le
     * croyait envoyé — et comme la bulle n'était pas en échec, la relance n'était même pas
     * proposée.
     *
     * Les accusés n'arrivent pas dans l'ordre : plutôt que de parier sur l'index de la dernière
     * partie, la promotion est MONOTONE — un statut ne peut que progresser. L'échelle du chemin
     * sortant est `PENDING(0) < SENT(1) < DELIVERED(2) < FAILED(3)`, si bien que la règle donne
     * gratuitement les trois garanties voulues :
     *  - un échec de partie ne peut plus être écrasé par l'accusé positif d'une autre partie ;
     *  - un accusé de réception ne peut plus être rétrogradé en « envoyé » par un accusé
     *    d'envoi arrivé après lui ;
     *  - un échec tardif marque toujours le message, même déjà passé « envoyé ».
     *
     * [statusRaw] double [status] parce que SQLite compare la colonne à un entier ; les deux
     * doivent décrire le MÊME statut.
     *
     * # v1.28.3 (F23) — la monotonie ne suffisait pas après une RELANCE
     *
     * La règle ci-dessus protège les parties d'un même envoi les unes des autres. Elle ne
     * protégeait rien entre deux TENTATIVES, parce que la relance rétrograde délibérément la
     * ligne en `PENDING` ([com.filestech.sms.domain.repository.OutgoingMessageMirror
     * .resetOutgoingForRetry]) : l'accusé tardif de la tentative précédente retrouvait alors une
     * ligne au bas de l'échelle et s'y appliquait comme s'il était le sien. Un `FAILED` en
     * retard d'une minute écrivait `3`, sommet de l'échelle, que le succès réel de la nouvelle
     * tentative ne pouvait **plus jamais** promouvoir : bulle rouge définitive sur un message
     * bel et bien reçu.
     *
     * [attempt] identifie la tentative dont provient l'accusé. `NULL` signifie « quelle que soit
     * la tentative en cours » et reste le bon choix pour ce qui n'est pas un accusé : l'échec
     * synchrone écrit juste après la remise, la sentinelle du chien de garde, le suivi MMS.
     *
     * # 2026-11-15 (v1.30.1) — l'échec du CHIEN DE GARDE n'est pas un sommet
     *
     * [timeoutStalePending] passe en `FAILED` (code [com.filestech.sms.domain.model.SendErrorCode
     * .WATCHDOG_TIMEOUT]) tout envoi resté `PENDING` un quart d'heure. Ce n'est pas un accusé, c'est
     * une SUPPOSITION : sa propre documentation dit que le message a peut-être atteint son
     * destinataire. Or ce `FAILED` occupait le sommet de l'échelle, et le vrai accusé arrivé ensuite —
     * `SENT` d'Android, accusé de remise — ne pouvait plus jamais l'écrire. Un MMS envoyé en Wi-Fi,
     * qu'Android peut retenir jusqu'à trente minutes en attendant le réseau mobile, restait ainsi
     * « Non envoyé » sous la réponse de son destinataire (courriel d'une utilisatrice, 2026-11-15,
     * message programmé de 6 h).
     *
     * Un accusé, quel qu'il soit, remplace donc la supposition : `status = 3` avec ce code-là est
     * traité comme le bas de l'échelle — sauf pour un retour à `PENDING`, qui n'est pas un accusé
     * (la relance passe par [openNextSendAttempt]). Un second passage du chien de garde (même code)
     * n'écrit rien.
     * Le filtre de tentative s'applique toujours : l'accusé d'une tentative périmée ne remplace pas
     * plus la supposition qu'il ne remplaçait l'attente.
     */
    @Query(
        """
        UPDATE messages
           SET status = :status, error_code = :errorCode
         WHERE id = :id
           AND (
                 status < :statusRaw
              OR (status = 3 AND error_code = -2 AND :statusRaw > 0
                  AND (:errorCode IS NULL OR :errorCode != -2))
           )
           AND (:attempt IS NULL OR send_attempt = :attempt)
        """,
    )
    suspend fun promoteStatusMonotonic(
        id: Long,
        status: com.filestech.sms.domain.model.MessageStatus,
        statusRaw: Int,
        errorCode: Int? = null,
        attempt: Int? = null,
    ): Int

    /**
     * v1.28.3 (F23) — ouvre une NOUVELLE tentative d'envoi : statut ramené à `PENDING`, erreur
     * effacée, compteur incrémenté.
     *
     * Les trois écritures dans le même UPDATE, et c'est la raison d'être de cette requête : si
     * l'incrément était séparé de la rétrogradation, il existerait un instant où la ligne est
     * `PENDING` sous l'ancien numéro de tentative — exactement la fenêtre dans laquelle un
     * accusé tardif s'appliquerait à tort.
     *
     * 2026-11-15 (v1.30.1) — **seulement sur une ligne encore en ÉCHEC** (`status = 3`), dans la même
     * requête. Depuis qu'un vrai accusé remplace l'échec supposé du chien de garde (cf.
     * [promoteStatusMonotonic]), la ligne peut passer `SENT` pendant que l'avertissement de doublon est
     * ouvert : confirmer renvoyait alors un message confirmé envoyé (relecture Claude du 2026-11-15).
     *
     * 2026-12-23 (courriel de Santiago) — et l'heure de cette tentative, [now], dans la même écriture : le chien de garde
     * général juge l'âge d'un envoi à elle ([timeoutStalePending]), plus à la création du message.
     *
     * @return le nombre de lignes rouvertes : 0 si la ligne n'existe plus ou n'est plus en échec.
     */
    @Query(
        "UPDATE messages SET status = 0, error_code = NULL, send_attempt = send_attempt + 1, " +
            "send_attempt_at = :now WHERE id = :id AND status = 3",
    )
    suspend fun openNextSendAttempt(id: Long, now: Long): Int

    /** v1.28.3 (F23) — numéro de la tentative en cours, ou `null` si la ligne n'existe plus. */
    @Query("SELECT send_attempt FROM messages WHERE id = :id")
    suspend fun sendAttemptOf(id: Long): Int?

    /**
     * v1.15.2 — Remapping post-restore du `reply_to_message_id`. Utilisé par
     * [com.filestech.sms.data.backup.BackupService.importPayload] passe 2 pour réécrire les
     * citations contextuelles : l'id Room du message cité change entre source et cible, donc
     * la 1ʳᵉ passe d'insert pose `reply_to_message_id = NULL` et celle-ci remet la cible
     * via le mapping <oldId → newId> construit pendant la passe 1.
     */
    @Query("UPDATE messages SET reply_to_message_id = :replyTargetId WHERE id = :id")
    suspend fun setReplyTarget(id: Long, replyTargetId: Long)

    /**
     * v1.2.6 audit F2 : stocke l'`_id` `content://mms` que `MmsSystemWriteback.insertOutbox`
     * a renvoyé pour ce message Room. Permet à la prochaine tentative (retry après échec) de
     * détecter et supprimer la row OUTBOX/FAILED précédente avant d'en insérer une nouvelle.
     */
    @Query("UPDATE messages SET mms_system_id = :mmsSystemId WHERE id = :id")
    suspend fun setMmsSystemId(id: Long, mmsSystemId: Long?)

    /**
     * v1.22.x — déplace tous les messages d'une conversation source vers une conversation cible
     * (fusion des doublons du même numéro, cf. [com.filestech.sms.data.repository.ConversationMirror
     * .dedupeSameNumberConversations]). **Doit être appelé AVANT** la suppression de la conversation
     * source : la FK `messages.conversation_id` est `onDelete = CASCADE`, donc supprimer la
     * conversation d'abord effacerait ses messages. Aucun conflit d'unicité — l'index unique porte
     * sur `telephony_uri` seul, pas sur `conversation_id`.
     */
    @Query("UPDATE messages SET conversation_id = :toConversationId WHERE conversation_id = :fromConversationId")
    suspend fun reparentMessages(fromConversationId: Long, toConversationId: Long)

    /**
     * 2026-11-06 — déplace des messages vers la conversation de leur groupe (regroupement des fils de groupe
     * importés avant la 1.30.0). Le Coffre est exclu DANS LE SQL, évalué avec l'écriture : un fil mis au Coffre
     * entre la lecture des lignes et ce déplacement n'en sort rien.
     *
     * @return le nombre de messages déplacés.
     */
    @Query(
        """
        UPDATE messages SET conversation_id = :versConversationId
        WHERE id IN (:ids)
          AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun deplacerHorsCoffre(ids: List<Long>, versConversationId: Long): Int

    /** Inverse de [setMmsSystemId] — utilisé par le retry pour récupérer la row à purger. */
    @Query("SELECT mms_system_id FROM messages WHERE id = :id")
    suspend fun findMmsSystemId(id: Long): Long?

    /**
     * v1.28.3 (F18) — **journal de propriété** : tous les identifiants de lignes
     * `content://mms` que SMS Tech a écrites lui-même.
     *
     * Sert au chien de garde de l'OUTBOX système
     * ([com.filestech.sms.data.mms.MmsSystemWriteback.purgeStaleOutbox]), qui supprimait
     * jusqu'ici **toute** ligne du fournisseur en `msg_box = OUTBOX` plus vieille que quinze
     * minutes, sans se demander qui l'avait créée. Une application tierce ayant laissé un MMS
     * en échec — une application constructeur cohabitante, ou celle utilisée avant SMS Tech —
     * voyait sa ligne détruite par un chien de garde qui n'avait rien à y faire.
     *
     * La colonne existait déjà et servait déjà de preuve de propriété ailleurs :
     * `MmsSentReceiver` s'en sert précisément pour refuser d'agir sur une ligne qui n'est pas
     * la sienne. La purge était le seul chemin destructeur du dépôt à ne pas faire ce contrôle,
     * alors qu'elle est de loin le plus large.
     *
     * Conséquence assumée : une ligne dont SMS Tech a perdu la trace en Room — message
     * supprimé localement, base réinitialisée — n'est plus purgée. C'est le bon sens de
     * l'échec : mieux vaut laisser une ligne orpheline qu'en détruire une qui ne nous
     * appartient pas.
     */
    @Query("SELECT mms_system_id FROM messages WHERE mms_system_id IS NOT NULL")
    suspend fun ownedMmsSystemIds(): List<Long>

    /**
     * v1.3.0 — set / clear la réaction emoji posée par l'utilisateur sur un message. `null`
     * = retire la réaction. Aucun écho côté SMS/MMS (réactions non standardisées en SMS).
     */
    @Query("UPDATE messages SET reaction_emoji = :emoji WHERE id = :id")
    suspend fun setReaction(id: Long, emoji: String?)

    /**
     * Schema v17 — set / clear la réaction de l'AUTEUR du message sur son propre message
     * (`author_reaction_emoji`) : un correspondant qui réagit à son message. `null` = retire.
     */
    @Query("UPDATE messages SET author_reaction_emoji = :emoji WHERE id = :id")
    suspend fun setAuthorReaction(id: Long, emoji: String?)

    /**
     * v1.4.1 — finds the most recent OUTGOING message in [conversationId] whose body
     * starts with [bodyPrefix] (used by the incoming Tapback parser to match a remote
     * "Reacted ❤️ to «hello…»" SMS back to the original outgoing message it was reacting
     * to). The lookup is scoped to outgoing messages because a reaction-back can only
     * target something WE sent.
     *
     * The `bodyPrefix` is fed as the LHS of a SQL `LIKE :bodyPrefix || '%'` so the
     * caller must escape any `%` / `_` / `\` it contains beforehand.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND direction = 1
          AND hidden = 0
          AND body LIKE :bodyPrefix || '%' ESCAPE '\'
        ORDER BY date DESC
        LIMIT 1
        """
    )
    suspend fun findMostRecentOutgoingByBodyPrefix(
        conversationId: Long,
        bodyPrefix: String,
    ): MessageEntity?

    /**
     * v1.4.1 — finds the most recent OUTGOING message in [conversationId] regardless of
     * its body. Used when the incoming Tapback has no `to «…»` segment (the reacting
     * party reacted to a message with no text body, e.g. voice MMS or image-only).
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND direction = 1
          AND hidden = 0
        ORDER BY date DESC
        LIMIT 1
        """
    )
    suspend fun findMostRecentOutgoing(conversationId: Long): MessageEntity?

    /**
     * v1.6.2 (Tapback fold bugfix) — returns the [limit] most recent OUTGOING messages of
     * [conversationId]. Used as a fallback by [com.filestech.sms.data.repository
     * .ConversationMirror.applyIncomingReaction] when the SQL `LIKE prefix%` match fails
     * because the encoder normalizes whitespace (newlines, tabs → single space) in the
     * Tapback preview while the stored OUTGOING body keeps the original separators.
     * The caller fetches a bounded window then matches in Kotlin after collapsing
     * whitespace on BOTH sides — bulletproof and < 1 ms on real conversations.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND direction = 1
          AND hidden = 0
        ORDER BY date DESC
        LIMIT :limit
        """
    )
    suspend fun findRecentOutgoingForConversation(
        conversationId: Long,
        limit: Int,
    ): List<MessageEntity>

    /**
     * Les [limit] messages REÇUS les plus récents de [conversationId], hors lignes masquées
     * (sentinelles de réaction). Second temps du matcher de réaction citée
     * ([com.filestech.sms.data.repository.ConversationMirror.applyIncomingReaction]), après nos
     * envois : un correspondant iPhone ou Google Messages peut réagir à son propre message.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND direction = 0
          AND hidden = 0
        ORDER BY date DESC
        LIMIT :limit
        """
    )
    suspend fun findRecentIncomingForConversation(conversationId: Long, limit: Int): List<MessageEntity>

    /**
     * v1.4.1 — finds the most recent OUTGOING message in [conversationId] whose `date`
     * is strictly greater than [sinceMs] (epoch ms). Used by the emoji-only reaction
     * decode path : a bare emoji SMS is only folded onto an outgoing message if that
     * message was sent within the last ~5 minutes, so a standalone "❤️" sent days
     * later cannot be silently glued onto an unrelated past message.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId
          AND direction = 1
          AND hidden = 0
          AND date > :sinceMs
        ORDER BY date DESC
        LIMIT 1
        """
    )
    suspend fun findMostRecentOutgoingAfter(
        conversationId: Long,
        sinceMs: Long,
    ): MessageEntity?

    /**
     * Audit M-5 + M-1: stalls-watchdog. Bulk-promotes outgoing messages stuck in `PENDING`
     * (status 0) past [olderThanMs] to `FAILED` (status 3) **and tags them with the
     * dedicated `error_code = -2` (WATCHDOG_TIMEOUT) sentinel** to distinguish them from
     * synchronously-failed sends (which use `-1`).
     *
     * The discrimination matters for idempotence: a watchdog-promoted row may have been
     * accepted by the radio (we just never received the sent-broadcast), so a retry could
     * produce a duplicate SMS at the recipient. Synchronously-failed rows are guaranteed
     * never to have reached the radio (SmsManager threw before dispatch) and can be retried
     * freely. The UI consumes `errorCode` to show the appropriate warning on retry.
     *
     * Direction filter: only `OUTGOING` rows (direction=1) — incoming RECEIVED-status
     * messages never sit in PENDING.
     *
     * 2026-11-15 (v1.30.1) — this is a guess, not an acknowledgment: when the real result comes in
     * later (an MMS on Wi-Fi can wait up to 30 min for the mobile network), [promoteStatusMonotonic]
     * lets it replace the `-2` row. Before, `FAILED` was the top of the ladder and the late `SENT`
     * was dropped, leaving "Not sent" under the recipient's reply.
     *
     * 2026-12-23 (courriel de Santiago) — l'âge est celui de la TENTATIVE en cours : `send_attempt_at`, posée par une
     * relance ([openNextSendAttempt]), sinon `date`. Lire `date` seule, heure de création que la relance garde, faisait
     * passer en « non confirmé » le renvoi d'un vieux message pendant qu'il partait encore.
     *
     * 2026-12-23 (Patrice : « ok pour 30 minutes ») — un MMS (`type = 1`) a son propre seuil, [mmsOlderThanMs] : le
     * service MMS d'Android peut attendre le réseau mobile une demi-heure avant de rendre son verdict, et le chien de
     * garde d'un MMS (`ChienDeGardeMmsWorker`) attend autant. Au seuil d'un SMS ([olderThanMs]), ouvrir l'appli un quart
     * d'heure après l'envoi d'une photo la disait « non confirmée » pendant qu'Android la gardait encore.
     */
    @Query(
        """
        UPDATE messages
           SET status = 3, error_code = -2
         WHERE status = 0
           AND direction = 1
           AND COALESCE(send_attempt_at, date) < CASE WHEN type = 1 THEN :mmsOlderThanMs ELSE :olderThanMs END
        """,
    )
    suspend fun timeoutStalePending(olderThanMs: Long, mmsOlderThanMs: Long): Int

    /**
     * 2026-12-23 (courriel de Santiago) — le jumeau de [timeoutStalePending] pour UN envoi : celui que le chien de garde
     * d'un MMS (`ChienDeGardeMmsWorker`) surveille. Même échec supposé (`error_code = -2`, qu'un vrai accusé remplace
     * ensuite, cf. [promoteStatusMonotonic]), mais sur la seule ligne [id], encore en attente, et pour la tentative
     * [attempt] seulement — la minuterie d'une tentative périmée ne touche pas la suivante. L'âge n'est pas lu : `date`
     * est celle de la création du message, pas de l'envoi, et un renvoi la garde.
     *
     * [createdAt] — cette `date` justement, que rien ne réécrit — fait de [id] l'identité de CE message (relecture
     * data-room du 2026-12-23) : l'effacement d'urgence détruit la base, et sa numérotation repart de 1 ; une minuterie
     * d'avant pourrait sinon frapper le message neuf qui a reçu le même identifiant. Ni l'une ni l'autre ne sont
     * facultatives : une minuterie sans identité n'est pas armée (`MmsSender`).
     *
     * @return 1 si la ligne vient de passer en échec, 0 sinon (accusé arrivé, ligne supprimée ou remplacée, autre
     *   tentative).
     */
    @Query(
        """
        UPDATE messages
           SET status = 3, error_code = -2
         WHERE id = :id
           AND status = 0
           AND direction = 1
           AND send_attempt = :attempt
           AND date = :createdAt
        """,
    )
    suspend fun timeoutPendingSend(id: Long, attempt: Int, createdAt: Long): Int

    /**
     * 2026-12-06 (courriel de Nicole) — les envois que [timeoutStalePending] s'apprête à passer en échec, pour les
     * NOTIFIER : même sélection, lue avant, et chaque ligne relue après (seul un échec `-2` relu est annoncé — un accusé
     * arrivé entre-temps l'emporte). Les lignes de service (`hidden`, trace d'une réaction) n'en sont pas : la
     * conversation ne les montre pas, l'avis renverrait vers un message introuvable. Les plus récentes
     * d'abord, [limit] au plus : un retard de plusieurs jours ne doit pas inonder le volet. Même âge que
     * [timeoutStalePending] : celui de la tentative en cours, et les mêmes seuils (celui d'un MMS à part).
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE status = 0
           AND direction = 1
           AND COALESCE(send_attempt_at, date) < CASE WHEN type = 1 THEN :mmsOlderThanMs ELSE :olderThanMs END
           AND hidden = 0
         ORDER BY date DESC
         LIMIT :limit
        """,
    )
    suspend fun findStalePending(olderThanMs: Long, mmsOlderThanMs: Long, limit: Int): List<MessageEntity>

    /**
     * Snapshot read for backup pipeline.
     *
     * v1.6.0 (audit S2) — exclut les rows sentinels (`hidden = 1` depuis la v1.28.4 ; avant,
     * reconnues à leur forme) qui sont des artefacts internes Tapback :
     *   - `upsertReactionSentinel` (incoming Tapback déjà folded sur le message d'origine) ;
     *   - `upsertOutgoingSms(localMirrorBody = "")` (la propre réaction sortante du user,
     *     dont seul le badge est exposé en UI).
     *
     * Ces lignes sont strictement internes au mécanisme anti-réimport TelephonySync — les
     * inclure dans un backup produirait des bulles vides à la restauration.
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE hidden = 0
        ORDER BY conversation_id ASC, date ASC
        """
    )
    suspend fun listAll(): List<MessageEntity>

    /**
     * v1.2.3 audit P4: rewritten as `EXISTS` so SQLite stops at the first hit instead of
     * scanning every row of `messages` (no index on `type`). The sync manager only cares about
     * "zero vs. non-zero" — first-run import trigger vs. fresh DB after package switch — so a
     * 1-bit answer is enough. Cuts the recurring per-sync cost from ~10-30 ms on a 50k-message
     * DB down to ~1 ms.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE type = 1 LIMIT 1)")
    suspend fun hasAnyMms(): Boolean

    /**
     * 2026-11-06 (issue #76) — les MMS dont les destinataires n'ont pas encore été regardés (`mms_recipients`
     * NULL) et qui ont une copie dans le fournisseur du système : `RattrapageDestinatairesMms` les relit dans
     * `addr`. Par tranches de [limite], pour qu'un gros historique ne retienne pas une synchronisation.
     */
    @Query(
        """
        SELECT id, telephony_uri, direction FROM messages
        WHERE type = 1 AND mms_recipients IS NULL AND telephony_uri LIKE 'content://mms/%'
        ORDER BY id
        LIMIT :limite
        """,
    )
    suspend fun mmsSansDestinatairesVerifies(limite: Int): List<MmsAVerifier>

    /** 2026-11-06 (issue #76) — cf. [mmsSansDestinatairesVerifies]. */
    @Query("UPDATE messages SET mms_recipients = :valeur WHERE id = :id")
    suspend fun setMmsRecipients(id: Long, valeur: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * 2026-12-23 (relecture de la PR de Santiago) — les sentinelles de réaction (`hidden = 1`) d'une conversation qui
     * n'aura plus aucun message visible une fois [saufMessageId] supprimé. Liste vide tant qu'un message visible reste.
     *
     * Une réaction ne porte aucun lien vers le message auquel elle répond, mais elle ne répond qu'à un message de SA
     * conversation : quand plus aucun ne reste, toutes répondent à des messages supprimés. Leur copie système cite en
     * outre le début du message (« Reacted ❤️ to «…» »).
     */
    @Query(
        """
        SELECT * FROM messages
        WHERE conversation_id = :conversationId AND hidden = 1 AND id != :saufMessageId
          AND NOT EXISTS (
              SELECT 1 FROM messages
              WHERE conversation_id = :conversationId AND hidden = 0 AND id != :saufMessageId
          )
        """,
    )
    suspend fun reactionsOrphelinesSansLui(conversationId: Long, saufMessageId: Long): List<MessageEntity>

    @Query("DELETE FROM messages WHERE conversation_id = :conversationId")
    suspend fun deleteAllForConversation(conversationId: Long)

    /**
     * Returns every non-vault `telephony_uri` we have mirrored. Used by [TelephonySyncManager]
     * to detect rows that have been deleted from the system content provider (by any actor)
     * so we can drop them locally and stay convergent with the OS. Vault rows are filtered out
     * here because they exist only in our SQLCipher DB — they have no telephony_uri to compare.
     */
    @Query(
        """
        SELECT m.telephony_uri FROM messages m
        JOIN conversations c ON c.id = m.conversation_id
        WHERE m.telephony_uri IS NOT NULL AND c.in_vault = 0
        ORDER BY m.telephony_uri
        """,
    )
    suspend fun listMirroredTelephonyUris(): List<String>

    /**
     * Bulk-deletes Room rows whose [MessageEntity.telephonyUri] is in [uris]. Used by the sync
     * manager's deletion-reconciliation pass. SQLite caps `IN (…)` at 999 host parameters; the
     * caller chunks larger inputs.
     */
    /**
     * 🔴 v1.27.2 (audit Codex du 2026-08-05, LP-03) — LE PREDICAT COFFRE EST DANS LA REQUETE.
     *
     * `listMirroredTelephonyUris` excluait bien `in_vault = 1`, mais cette lecture a lieu AVANT les
     * sondes provider. Entre-temps, `moveToVault` peut poser `in_vault = 1` dans une autre
     * transaction : la suppression effacait alors du contenu que l utilisateur venait tout juste de
     * mettre a l abri, irreversiblement.
     *
     * Un `findById` avant le DELETE recreerait la meme course. La condition doit etre SQL, donc
     * evaluee atomiquement avec l ecriture.
     */
    @Query(
        """
        DELETE FROM messages
        WHERE telephony_uri IN (:uris)
          AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun deleteByTelephonyUris(uris: List<String>): Int

    /**
     * v1.27.2 (relecture Codex 2026-08-04) — conversations touchées par un lot de suppressions,
     * À LIRE AVANT le `DELETE` (après, les lignes n'existent plus).
     *
     * Sert à `TelephonySyncManager.reconcileDeletions` pour ne recalculer QUE les aperçus des
     * fils réellement concernés. Le recalcul global qui l'a précédée réécrivait l'aperçu de
     * TOUTES les conversations, y compris celles qu'aucune suppression ne touchait — voir le
     * commentaire de cette passe pour ce que ça coûtait.
     */
    /** v1.27.2 (audit Codex, LP-03) — meme exclusion du Coffre que la suppression qui suit. */
    @Query(
        """
        SELECT DISTINCT conversation_id FROM messages
        WHERE telephony_uri IN (:uris)
          AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun findConversationIdsByTelephonyUris(uris: List<String>): List<Long>

    /**
     * v1.28.7 — les messages que [deleteByTelephonyUris] va effacer, avec leur conversation, À
     * LIRE AVANT le `DELETE`. Même clause, coffre exclu compris.
     */
    @Query(
        """
        SELECT id, conversation_id FROM messages
        WHERE telephony_uri IN (:uris)
          AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun findRefsByTelephonyUris(uris: List<String>): List<MessageRef>

    /**
     * v1.28.8 (issue #17) — recherche plein texte, enfin branchée à l'écran.
     *
     * Elle existait sans aucun appelant, alors que le champ de recherche promet « un message » :
     * seul l'aperçu du DERNIER message de chaque conversation était cherché.
     *
     * - `messages_fts.body MATCH` : le TEXTE seulement. L'index porte aussi `address` ; sans ce
     *   ciblage, taper `06` remontait tous les messages des numéros en 06 (relecture GPT 5.2). La
     *   recherche par numéro reste celle du filtre des conversations.
     * - `c.in_vault = 0` (v1.11.0 audit SEC-V1) : jamais un message du coffre, ni en session normale
     *   ni en session leurre, qui voit la même liste hors coffre. L'index, lui, couvre tout.
     * - `m.hidden = 0` : les lignes de service (traces de réaction) ne sont jamais affichées.
     * - `:archivedOnly` : l'écran des archives ne cherche que dans les conversations archivées.
     * - `snippet(…, 0, …)` : extrait de la colonne `body` (la 0ᵉ de `messages_fts`), passages
     *   trouvés encadrés par les marqueurs de [MessageSearchHit]. C'est l'index qui dit ce qui a
     *   correspondu, accents compris (`unicode61`) : l'écran n'a rien à redeviner.
     *
     * **En deux temps**, mesuré avant d'être écrit. En une seule requête, `snippet()` était
     * calculé pour TOUTES les correspondances avant le tri et le `LIMIT` : sur un Galaxy S9 avec
     * 100 000 messages, 83 à 269 ms par recherche large, contre 18 à 60 ms sans extrait. La
     * sous-requête choisit d'abord les [SEARCH_LIMIT] plus récents ; l'extrait n'est calculé que
     * pour eux : 32 à 91 ms, mêmes messages dans le même ordre sur les six requêtes mesurées.
     * Tous les filtres vivent dans la sous-requête : c'est elle qui décide de ce qui est montré.
     *
     * `m.id DESC` départage deux dates égales (parties d'un MMS) : sans ordre total, la frontière
     * des [SEARCH_LIMIT] ne serait pas déterministe.
     *
     * `Flow` : Room relance la requête quand `messages` ou `conversations` changent.
     */
    @Query(
        """
        SELECT m.id AS id, m.conversation_id AS conversation_id, m.date AS date,
            snippet(messages_fts, '${MessageSearchHit.MARK_START}', '${MessageSearchHit.MARK_END}', '…', 0, $SEARCH_EXCERPT_TOKENS) AS excerpt
        FROM messages_fts
        JOIN messages m ON m.id = messages_fts.rowid
        WHERE messages_fts.body MATCH :query
          AND m.id IN (
            SELECT m.id FROM messages_fts
            JOIN messages m ON m.id = messages_fts.rowid
            JOIN conversations c ON c.id = m.conversation_id
            WHERE messages_fts.body MATCH :query
              AND m.hidden = 0
              AND c.in_vault = 0
              AND (:archivedOnly = 0 OR c.archived = 1)
            ORDER BY m.date DESC, m.id DESC
            LIMIT $SEARCH_LIMIT
          )
        ORDER BY m.date DESC, m.id DESC
        """,
    )
    fun observeSearch(query: String, archivedOnly: Boolean): Flow<List<MessageSearchRow>>

    @Query(
        """
        SELECT COUNT(*) FROM messages
        WHERE conversation_id = :conversationId AND date >= :since
        """,
    )
    suspend fun countSince(conversationId: Long, since: Long): Int

    /**
     * Purge les messages dont la date est antérieure à [olderThan] et qui ne sont pas starred.
     *
     * v1.3.0 audit Q2/Q3 : le caller doit pré-calculer `olderThan` en intégrant le safety net
     * (`min(now - retentionDays·DAY, now - SAFETY_NET_DAYS·DAY)`). On ne fait pas ce calcul ici
     * pour éviter une 2ᵉ surcharge SQL dont la condition `date < safetyNet` est impliquée par
     * `date < olderThan` dès que `retentionDays >= SAFETY_NET_DAYS` — c'était un faux filet de
     * sécurité côté DB. La logique reste centralisée côté worker, observable et testable.
     */
    /*
     * v1.28.3 (F11) — le Coffre est EXCLU, comme il l'est deja de `markAllIncomingAsRead`, de
     * `search`, de `listMirroredTelephonyUris` et de trois autres requetes de ce fichier. La
     * retention etait la seule ecriture destructrice a ne pas le faire.
     *
     * Ce que cela produisait, et qui est pire que la suppression elle-meme : la ligne locale
     * partait `quoi qu'il arrive` (contrat assume de `ConversationEraser.purgeHistory`), y compris
     * quand sa copie systeme avait resiste. Le lien disparaissait donc avec elle, et la
     * resynchronisation suivante reimportait le message HORS du coffre, dans une conversation
     * ordinaire. Un contenu protege ressuscitait en clair, sans que personne ne l'ait demande —
     * l'utilisateur n'ayant regle qu'une duree de conservation pour son historique courant.
     *
     * Le coffre a sa propre purge, explicite et authentifiee (`purgeVault`), dont le contrat est
     * l'inverse : la ligne locale ne part que si la preuve de suppression systeme est faite.
     */
    @Query(
        """
        DELETE FROM messages
         WHERE date < :olderThan AND starred = 0
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun purgeOlderThan(olderThan: Long): Int

    /**
     * v1.28.7 — ce que [purgeOlderThan] va effacer, désigné sans contenu, à lire DANS la même
     * transaction et AVANT elle. La clause est celle du `DELETE`, mot pour mot : deux critères
     * qui divergeraient annuleraient la notification d'un message conservé, ou oublieraient celle
     * d'un message effacé.
     */
    @Query(
        """
        SELECT id, conversation_id FROM messages
         WHERE date < :olderThan AND starred = 0
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun findRefsOlderThan(olderThan: Long): List<MessageRef>

    /**
     * v1.28.9 (septième note d'Andrew, constat 3) — les chemins des pièces jointes que
     * [purgeOlderThan] emporte en cascade.
     *
     * La rétention supprimait les lignes `attachments` avec leurs messages, sans jamais lire leurs
     * `local_uri` : les fichiers de `filesDir/mms_attachments` restaient sur le téléphone, sans
     * plus aucune ligne pour y mener. À lire DANS la transaction du `DELETE` et avant lui ; la
     * clause est celle du `DELETE`, mot pour mot, pour la même raison que [findRefsOlderThan].
     */
    @Query(
        """
        SELECT a.local_uri FROM attachments a
          JOIN messages m ON m.id = a.message_id
         WHERE m.date < :olderThan AND m.starred = 0
           AND m.conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun findAttachmentUrisOlderThan(olderThan: Long): List<String>

    /**
     * v1.28.9 (F17) — le message qui porte cette clé de transaction, s'il existe. Lue DANS la
     * transaction d'écriture de [com.filestech.sms.data.repository.ConversationMirror.inscrireMmsRecu] :
     * le receveur et la reprise d'un PDU gardé ne peuvent pas écrire deux fois le même MMS.
     */
    @Query("SELECT id FROM messages WHERE mms_transaction_key = :cle LIMIT 1")
    suspend fun findIdByTransactionKey(cle: String): Long?

    /** v1.28.9 (F17) — les clés des MMS entrants d'une conversation, pour effacer avec elle leurs PDU gardés. */
    @Query(
        """
        SELECT mms_transaction_key FROM messages
         WHERE conversation_id = :conversationId AND mms_transaction_key IS NOT NULL
        """,
    )
    suspend fun findTransactionKeysForConversation(conversationId: Long): List<String>

    /**
     * v1.28.9 (F17) — les clés des messages que [purgeOlderThan] va effacer, pour que leurs PDU gardés
     * partent avec eux. Même clause que le `DELETE`, mot pour mot.
     */
    @Query(
        """
        SELECT mms_transaction_key FROM messages
         WHERE date < :olderThan AND starred = 0
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
           AND mms_transaction_key IS NOT NULL
        """,
    )
    suspend fun findTransactionKeysOlderThan(olderThan: Long): List<String>

    /**
     * 2026-11-19 (issue #98) — parmi [ids] (des `_id` de `content://mms`), ceux qu'un MMS ENVOYÉ d'ici porte en
     * `mms_system_id`. L'import les écarte : un MMS sortant n'a jamais de `telephony_uri` (cf.
     * `SystemCopyEraser.lienSysteme`), l'index unique ne pouvait donc pas le reconnaître, et « Resynchroniser »
     * en faisait un second exemplaire.
     */
    @Query("SELECT mms_system_id FROM messages WHERE mms_system_id IN (:ids)")
    suspend fun mmsSystemIdsParmi(ids: List<Long>): List<Long>

    /**
     * 2026-11-19 (issue #98) — les MMS REÇUS ici qui n'ont pas encore de copie dans `content://mms`, les plus récents
     * d'abord (un message qui ne se copie pas — pièce perdue — ne bloque pas les suivants) : écrits par le receveur
     * (clé de transaction), sans lien système, hors Coffre, arrivés depuis [depuis]. Cf.
     * [com.filestech.sms.data.sync.CopieMmsRecus].
     *
     * `type = 1` = MMS, `direction = 0` = reçu (`MessageEnumConverters`).
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE type = 1 AND direction = 0
           AND telephony_uri IS NULL AND mms_transaction_key IS NOT NULL
           AND date >= :depuis
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
         ORDER BY date DESC, id DESC
         LIMIT :limite
        """,
    )
    suspend fun mmsRecusSansCopieSysteme(depuis: Long, limite: Int): List<MessageEntity>

    /**
     * 2026-11-19 (issue #98) — relie un message à sa copie système, s'il existe encore et n'en a pas déjà une. `0` :
     * le message a été supprimé entre-temps (ou relié par un autre passage) — l'appelant efface alors la copie
     * qu'il vient d'écrire, qui ressusciterait sinon un message supprimé.
     */
    @Query("UPDATE messages SET telephony_uri = :uri WHERE id = :id AND telephony_uri IS NULL")
    suspend fun lierCopieSysteme(id: Long, uri: String): Int

    /** 2026-11-27 (issue #98) — le plus grand identifiant de message, `0` sans message. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM messages")
    suspend fun plusGrandId(): Long

    /**
     * 2026-11-27 (issue #98, profil secondaire) — les messages REÇUS NON LUS d'identifiant dans `]apres, jusqua]`,
     * datés depuis [depuis], les [limite] plus récents : ce qu'un import vient d'apporter et qui appelle une
     * notification. `direction = 0` = reçu (`MessageEnumConverters`).
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE id > :apres AND id <= :jusqua AND direction = 0 AND read = 0 AND date >= :depuis
         ORDER BY id DESC
         LIMIT :limite
        """,
    )
    suspend fun recusNonLusEntre(apres: Long, jusqua: Long, depuis: Long, limite: Int): List<MessageEntity>

    /**
     * 2026-12-01 — les messages REÇUS depuis [depuis] ailleurs que dans la conversation [sauf], les [limite] plus
     * récents : là où chercher un code de vérification qu'un envoi reprendrait (garde-fou « code reçu ailleurs »).
     * Jamais le Coffre, en session normale comme en session leurre (même règle que [observeSearch]) : un
     * avertissement ne doit rien révéler de ce qu'il contient. Ni les sentinelles de réaction (`hidden = 1`).
     * `direction = 0` = reçu (`MessageEnumConverters`).
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE direction = 0 AND hidden = 0 AND date >= :depuis AND conversation_id != :sauf
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
         ORDER BY date DESC, id DESC
         LIMIT :limite
        """,
    )
    suspend fun recusAilleursDepuis(depuis: Long, sauf: Long, limite: Int): List<MessageEntity>

    /** 2026-11-19 (issue #98) — parmi [uris], celles qu'un message d'ici porte déjà en `telephony_uri`. */
    @Query("SELECT telephony_uri FROM messages WHERE telephony_uri IN (:uris)")
    suspend fun telephonyUrisParmi(uris: List<String>): List<String>

    /**
     * 2026-11-19 (issue #98) — les MMS REÇUS ici (clé de transaction) dont la conversation est au Coffre et qui ont
     * encore une copie dans `content://mms` : recopiés avant que leur conversation n'y entre. Leur copie doit partir
     * du stockage partagé (relectures Claude, GPT et Gemini). Cf. [com.filestech.sms.data.sync.CopieMmsRecus].
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE type = 1 AND direction = 0
           AND mms_transaction_key IS NOT NULL AND telephony_uri LIKE 'content://mms/%'
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 1)
         ORDER BY date DESC, id DESC
         LIMIT :limite
        """,
    )
    suspend fun mmsRecusCopiesAuCoffre(limite: Int): List<MessageEntity>

    /** 2026-11-19 (issue #98) — retire à un message le lien vers sa copie système, s'il porte toujours [uri]. */
    @Query("UPDATE messages SET telephony_uri = NULL WHERE id = :id AND telephony_uri = :uri")
    suspend fun delierCopieSysteme(id: Long, uri: String): Int

    /** v1.28.9 (F17) — le nombre de pièces d'un message, réécrit quand la reprise complète un MMS reçu. */
    @Query("UPDATE messages SET attachments_count = :nombre WHERE id = :id")
    suspend fun setAttachmentsCount(id: Long, nombre: Int)

    /**
     * v1.28.1 — les messages que [purgeOlderThan] va effacer **et qui ont une copie dans le
     * fournisseur du systeme**, page par page.
     *
     * # Pourquoi cette requete existe
     *
     * La purge de retention n'effacait qu'en local : les messages que l'utilisateur croyait
     * supprimes restaient dans `content://sms`, lisibles par toute application ayant `READ_SMS`,
     * et une resynchronisation complete — le bouton qui remet le curseur a zero — les ramenait.
     * `delete`, `deleteMessage` et `deleteAllInVault` propageaient depuis longtemps ; la
     * retention, non, sans que rien ne le documente.
     *
     * # Pourquoi paginer, et pourquoi filtrer sur `telephony_uri`
     *
     * La premiere purge d'un historique ancien peut porter sur des dizaines de milliers de
     * lignes. Les charger d'un bloc mettrait leurs corps entiers en memoire ; la pagination par
     * cle (`id > :apresId`, jamais `OFFSET`) garde une empreinte constante. Le filtre
     * `telephony_uri IS NOT NULL` ecarte d'emblee les lignes qui n'ont rien a propager — brouillons,
     * messages jamais miroites — au lieu de les charger pour ne rien en faire.
     *
     * v1.28.3 (F10) — `OR mms_system_id IS NOT NULL`. Ce filtre-la EXCLUAIT tous les MMS
     * SORTANTS : `ConversationMirror` les ecrit avec `telephonyUri = null`, leur seul lien vers le
     * fournisseur etant `mms_system_id`. La retention ne propageait donc jamais leur suppression,
     * et ils restaient indefiniment dans `content://mms`.
     *
     * v1.28.3 (F11) — et le Coffre en est desormais exclu, comme il l'est de la suppression qui
     * suit ; voir le KDoc de [purgeOlderThan] pour ce que l'absence de ce filtre produisait.
     *
     * Le critere de selection est **exactement** celui de [purgeOlderThan], au filtre de liaison
     * pres : deux criteres qui divergeraient feraient propager la suppression de lignes qui
     * resteraient en base, ou l'inverse.
     */
    @Query(
        """
        SELECT * FROM messages
         WHERE date < :olderThan AND starred = 0 AND id > :apresId
           AND (telephony_uri IS NOT NULL OR mms_system_id IS NOT NULL)
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
         ORDER BY id
         LIMIT :limite
        """,
    )
    suspend fun findMirroredOlderThan(olderThan: Long, apresId: Long, limite: Int): List<MessageEntity>

    /**
     * v1.3.3 G1 audit fix — après une purge, refresh `last_message_at` +
     * `last_message_preview` de TOUTES les conversations (post-purge sur 1 transaction).
     * Sans ça, les conv dont tous les messages ont été purgés gardent l'ancien preview en
     * clair (leak privacy : le contenu purgé reste visible sur l'écran de liste).
     *
     * Logique :
     *  - Si une conv n'a plus aucun message : `last_message_at = 0`, `preview = NULL`.
     *  - Sinon : recalcul depuis le message le plus récent restant.
     *
     * O(N) sur le nombre de conversations (typiquement <500), exécuté UNIQUEMENT après une
     * purge effective. Pas d'impact perf en steady state.
     */
    /**
     * v1.26.1 (audit B4) — le prédicat d'exclusion des SENTINELLES DE RÉACTION a été ajouté, et
     * le départage `id DESC` avec.
     *
     * Ses deux requêtes sœurs — `refreshConversationPreview` et `repairStaleConversationPreviews`
     * — portent toutes deux `NOT (body = '' AND attachments_count = 0 AND reaction_emoji IS
     * NULL)` ; celle-ci ne l'avait pas. Après une purge, une conversation dont la ligne restante
     * la plus récente était une sentinelle Tapback — invisible dans le fil — recevait donc un
     * aperçu VIDE et un `last_message_at` calé sur cette ligne fantôme, ce qui faussait aussi
     * l'ordre de tri de la liste.
     */
    @Query(
        """
        UPDATE conversations
        SET
          last_message_at = COALESCE(
              (SELECT MAX(date) FROM messages
               WHERE conversation_id = conversations.id
                 AND hidden = 0),
              0
          ),
          last_message_preview = (
              SELECT body FROM messages
              WHERE conversation_id = conversations.id
                AND hidden = 0
              ORDER BY date DESC, id DESC LIMIT 1
          )
        """,
    )
    suspend fun refreshAllConversationPreviewsAfterPurge(): Int

    /**
     * v1.24.0 (bug suppression) — recalcule `last_message_at` + `last_message_preview` pour UNE
     * conversation, à partir de son message le plus récent restant.
     *
     * Sans ça, supprimer le dernier message d'un fil laissait la liste afficher indéfiniment le
     * message supprimé (`deleteMessage` effaçait la ligne `messages` mais ne touchait jamais la
     * ligne `conversations`). Bug confirmé sur une vraie sauvegarde le 2026-07-23.
     *
     * Exclut les sentinelles de réaction (même prédicat que `observeForConversation`) pour ne pas
     * exposer un `body` vide. Départage `date DESC, id DESC` — cohérent avec la fenêtre du fil.
     * Si le fil n'a plus aucun message affichable, `last_message_at = 0` et `preview = NULL`.
     */
    @Query(
        """
        UPDATE conversations
        SET
          last_message_at = COALESCE(
              (SELECT MAX(date) FROM messages
               WHERE conversation_id = :conversationId
                 AND hidden = 0),
              0
          ),
          last_message_preview = (
              SELECT body FROM messages
              WHERE conversation_id = :conversationId
                AND hidden = 0
              ORDER BY date DESC, id DESC LIMIT 1
          )
        WHERE id = :conversationId
        """,
    )
    suspend fun refreshConversationPreview(conversationId: Long)

    /**
     * v1.24.0 (bug suppression, réparation one-shot) — corrige les aperçus déjà périmés par des
     * suppressions passées, sur les versions ≤ 1.23.4 qui ne recalculaient pas la conversation.
     *
     * **Ciblage strict** : seules les conversations dont le `last_message_at` stocké est SUPÉRIEUR
     * au `date` du message le plus récent réellement présent (= le dernier message a été supprimé)
     * sont recalculées. Une conversation saine (`last_message_at == MAX(date)`) n'est jamais
     * touchée — pas de réordonnancement ni de perte de libellé sur les autres. La détection de
     * péremption compte TOUS les messages ; l'aperçu se reconstruit hors sentinelles.
     */
    @Query(
        """
        UPDATE conversations
        SET
          last_message_at = COALESCE(
              (SELECT MAX(date) FROM messages
               WHERE conversation_id = conversations.id
                 AND hidden = 0),
              0
          ),
          last_message_preview = (
              SELECT body FROM messages
              WHERE conversation_id = conversations.id
                AND hidden = 0
              ORDER BY date DESC, id DESC LIMIT 1
          )
        WHERE last_message_at > COALESCE(
            (SELECT MAX(date) FROM messages WHERE conversation_id = conversations.id),
            0
        )
        """,
    )
    suspend fun repairStaleConversationPreviews(): Int

    /**
     * v1.3.0 — compte combien de messages seraient effacés par [purgeOlderThan] avec ce
     * même `olderThan`. Sert au bouton "Effacer maintenant" du dialog réglages : on
     * affiche d'abord à l'utilisateur "X messages vont être effacés, continuer ?" pour
     * éviter un wipe massif accidentel. Utilise le même filtre `starred = 0` pour la
     * cohérence parfaite avec la purge réelle.
     *
     * v1.28.3 (F11) — et la MEME exclusion du Coffre. Ce nombre est montré à l'utilisateur juste
     * avant qu'il confirme : le laisser diverger du `DELETE` qu'il annonce ferait promettre
     * l'effacement de messages que la purge ne touche plus. « Le même filtre pour la cohérence
     * parfaite » était déjà l'intention écrite ici ; elle vaut aussi pour ce filtre-ci.
     */
    @Query(
        """
        SELECT COUNT(*) FROM messages
         WHERE date < :olderThan AND starred = 0
           AND conversation_id IN (SELECT id FROM conversations WHERE in_vault = 0)
        """,
    )
    suspend fun countOlderThan(olderThan: Long): Int
}

/** 2026-11-06 (issue #76) — une ligne de [MessageDao.mmsSansDestinatairesVerifies]. */
data class MmsAVerifier(
    val id: Long,
    @androidx.room.ColumnInfo(name = "telephony_uri") val telephonyUri: String,
    val direction: com.filestech.sms.domain.model.MessageDirection,
)
