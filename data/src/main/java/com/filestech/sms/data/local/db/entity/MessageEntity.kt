package com.filestech.sms.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversation_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["conversation_id", "date"]),
        Index(value = ["telephony_uri"], unique = true),
        Index(value = ["status"]),
        Index(value = ["read"]),
        Index(value = ["starred"]),
        // Schema v2 (#8 contextual reply). Index the FK so loading a thread and resolving
        // "this message replied to which one?" stays an O(log n) lookup even on long threads.
        Index(value = ["reply_to_message_id"]),
        // Schema v3 (v1.2.6 audit F2 idempotence retry). Indexed because the retry path looks
        // up the previous system-provider row id by Room message id, and (future) the watchdog
        // may reconcile Room ↔ content://mms via mmsSystemId.
        Index(value = ["mms_system_id"]),
        // Schema v4 (v1.3.0 audit P1). Auto-purge filtre par `date < cutoff` sur l'ensemble
        // de la table ; sans index dédié, SQLCipher fait un full scan + déchiffrement page par
        // page (~1 s pour 50 k rows). L'index composite (conversation_id, date) est inopérant
        // ici puisque la purge est inter-conversations. Coût ~8 B / row, négligeable.
        Index(value = ["date"]),
        // Schema v14 (v1.28.9, F17). UNIQUE : receveur et reprise ne peuvent pas écrire deux fois le
        // même MMS entrant. SQLite admet plusieurs NULL sous un index unique — seuls les MMS entrants
        // portent une clé.
        Index(value = ["mms_transaction_key"], unique = true),
    ],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "telephony_uri") val telephonyUri: String?,
    @ColumnInfo(name = "address") val address: String,
    @ColumnInfo(name = "body") val body: String,
    /**
     * v1.16.0 — type devient `MessageType` enum (était Int). Stockage SQL inchangé via
     * [com.filestech.sms.data.local.db.MessageEnumConverters] : 0=SMS, 1=MMS en base.
     */
    @ColumnInfo(name = "type") val type: MessageType,
    /**
     * v1.16.0 — direction devient `MessageDirection` enum (était Int). 0=INCOMING, 1=OUTGOING.
     */
    @ColumnInfo(name = "direction") val direction: MessageDirection,
    @ColumnInfo(name = "date") val date: Long,
    @ColumnInfo(name = "date_sent") val dateSent: Long?,
    @ColumnInfo(name = "read") val read: Boolean = false,
    @ColumnInfo(name = "starred") val starred: Boolean = false,
    /**
     * v1.16.0 — status devient `MessageStatus` enum (était Int). Stockage SQL inchangé via
     * [com.filestech.sms.data.local.db.MessageEnumConverters] : 0=PENDING ... 5=SCHEDULED.
     */
    @ColumnInfo(name = "status") val status: MessageStatus = MessageStatus.PENDING,
    @ColumnInfo(name = "error_code") val errorCode: Int? = null,
    @ColumnInfo(name = "sub_id") val subId: Int? = null,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Long? = null,
    @ColumnInfo(name = "attachments_count") val attachmentsCount: Int = 0,
    /**
     * Schema v2 — contextual reply target (#8). Stores the local Room id of the message the
     * sender chose to quote when composing. NULL for regular messages and for legacy rows
     * imported before v1.2.
     *
     * Deliberately **not** a `ForeignKey`: a quoted message can be deleted (locally or via the
     * system provider) while the reply lives on; we tolerate the dangling reference and the UI
     * falls back to a "Message supprimé" placeholder rather than cascading the delete.
     */
    @ColumnInfo(name = "reply_to_message_id") val replyToMessageId: Long? = null,
    /**
     * Schema v3 — `_id` of the row we inserted into `content://mms` for this outgoing MMS
     * (v1.2.6 audit F2 idempotence retry). NULL for SMS rows, for incoming MMS, and for
     * outgoing MMS where the system writeback never succeeded (e.g. we were not default SMS
     * app at the time of dispatch).
     *
     * Used by [com.filestech.sms.data.mms.MmsSender] to delete the previous OUTBOX/FAILED
     * row before re-inserting a fresh one on retry, so we never leave two system-provider
     * rows for the same Room message even briefly.
     */
    @ColumnInfo(name = "mms_system_id") val mmsSystemId: Long? = null,
    /**
     * Schema v4 — réaction de l'AUTRE partie que l'auteur : la mienne sur un message reçu,
     * celle du correspondant sur un message envoyé. `null` = pas de réaction. Peut contenir
     * plusieurs emojis. La réaction de l'auteur sur son propre message est dans
     * [authorReactionEmoji] (schema v17).
     */
    @ColumnInfo(name = "reaction_emoji") val reactionEmoji: String? = null,
    /**
     * Schema v11 (v1.28.3, F23) — numéro de la **tentative d'envoi** en cours pour ce message.
     *
     * `0` à la création, incrémenté par chaque relance explicite
     * ([com.filestech.sms.domain.repository.OutgoingMessageMirror.resetOutgoingForRetry]).
     *
     * # Ce que ce compteur répare
     *
     * Les `PendingIntent` de suivi ne portaient que l'id Room. Une relance réutilisant le même
     * id, l'accusé **tardif** de la tentative précédente était indiscernable de celui de la
     * tentative courante — et la relance venant de rétrograder la ligne en `PENDING`, la règle
     * monotone ne le filtrait plus. Un `FAILED` en retard d'une minute écrivait donc `3`, sommet
     * de l'échelle, que le succès réel de la nouvelle tentative ne pouvait **plus jamais**
     * promouvoir : bulle rouge définitive sur un message bel et bien reçu.
     *
     * Un accusé porte désormais le numéro de sa tentative, et n'est appliqué que si la ligne en
     * est toujours là. Les `PendingIntent` sont distincts d'une tentative à l'autre (le numéro
     * entre dans leur `requestCode`), donc `FLAG_UPDATE_CURRENT` ne les fait plus se confondre.
     */
    @ColumnInfo(name = "send_attempt", defaultValue = "0") val sendAttempt: Int = 0,
    /**
     * v1.28.4 — **ligne de service, jamais affichée** : la trace locale d'une réaction (Tapback)
     * envoyée ou reçue, dont seul le badge est exposé.
     *
     * Avant, six requêtes la reconnaissaient à sa FORME — `body = ''`, aucune pièce jointe,
     * aucune réaction. Or un MMS sans légende restauré d'une sauvegarde, qui ne transporte pas
     * les pièces jointes, prenait exactement cette forme : importé, compté comme importé, et
     * montré nulle part (trouvé en écrivant les tests de F25). L'intention est désormais écrite
     * par le seul producteur de sentinelles, pas devinée par les lecteurs ; et le garde
     * d'identité (F14) sait qu'un corps n'est pas comparable parce que la ligne le DIT.
     */
    @ColumnInfo(name = "hidden", defaultValue = "0") val hidden: Boolean = false,
    /**
     * Schema v14 (v1.28.9, F17 — septième note d'Andrew sur la MR !38458) — **clé de transaction d'un
     * MMS entrant** : empreinte de ce que la notification WAP-Push a donné pour ce message
     * (`transactionId`, adresse de téléchargement, SIM), cf. [com.filestech.sms.data.mms.PdusEnAttente].
     * `null` pour tout le reste.
     *
     * Elle permet à la reprise d'un PDU gardé de reconnaître un message déjà écrit : le compléter plutôt
     * que le dupliquer, et ne pas ressusciter un message supprimé. Index UNIQUE.
     *
     * `@Transient` pour la sauvegarde : la clé ne vaut que pour les PDU de CE téléphone, et les
     * sauvegardes sérialisent cette entité avec un parseur strict qui refuse les clés inconnues — une
     * version antérieure ne relirait plus un fichier qui la porterait. Le format reste identique.
     */
    @kotlinx.serialization.Transient
    @ColumnInfo(name = "mms_transaction_key") val mmsTransactionKey: String? = null,
    /**
     * Schema v15 (2026-11-06, issue #76) — **les destinataires d'un MMS adressé à plusieurs**, `To` puis
     * `Cc`, l'utilisateur compris, séparés par `;` ([com.filestech.sms.domain.mms.DestinatairesMms]).
     * `null` pour un seul destinataire, pour tout SMS, et pour les MMS écrits avant la v15 ; `""`
     * ([com.filestech.sms.domain.mms.DestinatairesMms.VERIFIE_SANS_GROUPE]) pour un MMS que le rattrapage a
     * regardé sans y trouver d'envoi groupé — `NULL` y veut dire « pas encore regardé ».
     *
     * Rangé dans la conversation de son expéditeur (mode groupe coupé, ou « Mon numéro » absent), un MMS de
     * groupe perdait sinon ses autres destinataires : le PDU, seul à les porter, est effacé après traitement.
     *
     * `@Transient` pour la sauvegarde, comme [mmsTransactionKey] : le parseur strict d'une version
     * antérieure refuserait la clé, et le format doit rester lisible par elles. Une restauration rend donc
     * ces messages sans leur liste, comme elle les rend déjà sans leurs pièces jointes.
     */
    @kotlinx.serialization.Transient
    @ColumnInfo(name = "mms_recipients") val mmsRecipients: String? = null,
    /**
     * Schema v16 (2026-12-23, courriel de Santiago) — **l'heure d'ouverture de la tentative en cours**, posée par chaque
     * relance ([com.filestech.sms.domain.repository.OutgoingMessageMirror.resetOutgoingForRetry]). `null` tant que le
     * message n'a pas été relancé : sa seule tentative date alors de [date].
     *
     * Le chien de garde général (`MessageDao.timeoutStalePending`) jugeait l'âge d'un envoi en attente à [date], qui est
     * celle de la CRÉATION du message et qu'une relance garde. Relancer un message de la veille le rendait donc aussitôt
     * « trop vieux » : le passage suivant (ouverture de l'appli, démarrage) le disait « non confirmé » pendant qu'il
     * partait encore — un MMS peut attendre son réseau plusieurs minutes —, et invitait à le renvoyer une deuxième fois.
     * Il lit désormais l'heure de la tentative.
     *
     * Elle date aussi la copie système d'un MMS renvoyé, que `TelephonySystemCopyEraser` reconnaît par elle.
     *
     * `@Transient` pour la sauvegarde, comme [mmsRecipients] : le parseur strict d'une version antérieure refuserait la
     * clé. Une restauration n'y perd rien : un message restauré n'est jamais en attente.
     */
    @kotlinx.serialization.Transient
    @ColumnInfo(name = "send_attempt_at") val sendAttemptAt: Long? = null,
    /**
     * Schema v17 — réaction posée par l'AUTEUR du message sur son propre message : le correspondant sur un message reçu.
     * `null` = aucune ; toujours `null` sur un message envoyé (l'utilisateur ne réagit pas à son propre message).
     * [reactionEmoji] garde la réaction de l'autre partie ; les deux s'affichent ensemble.
     *
     * `@Transient` pour la sauvegarde, comme [sendAttemptAt] : le parseur strict d'une version antérieure refuserait la
     * clé, donc la sauvegarde ENTIÈRE. Une restauration y perd ces réactions-là, pas les messages.
     */
    @kotlinx.serialization.Transient
    @ColumnInfo(name = "author_reaction_emoji") val authorReactionEmoji: String? = null,
)
