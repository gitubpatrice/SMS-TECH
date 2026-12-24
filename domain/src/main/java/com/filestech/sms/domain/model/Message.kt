package com.filestech.sms.domain.model

data class Message(
    val id: Long,
    val conversationId: Long,
    val address: String,
    val body: String,
    val type: Type,
    val direction: Direction,
    val date: Long,
    val dateSent: Long?,
    val read: Boolean,
    val starred: Boolean,
    val status: Status,
    val errorCode: Int?,
    val attachmentsCount: Int,
    val subId: Int?,
    val scheduledAt: Long?,
    val attachments: List<Attachment> = emptyList(),
    /**
     * Local id of the message this one is replying to (#8 contextual reply). NULL for regular
     * messages. The UI resolves the preview by looking up [id] in the same conversation's
     * loaded list — a dangling reference (quoted message deleted) renders a fallback placeholder.
     */
    val replyToMessageId: Long? = null,
    /**
     * v1.3.0 — réaction de l'AUTRE partie que l'auteur : la mienne sur un message reçu, celle
     * du correspondant sur un message envoyé. `null` = pas de réaction. Lire plutôt
     * [myReaction] / [theirReaction], qui choisissent la bonne colonne.
     */
    val reactionEmoji: String? = null,
    /**
     * Réaction de l'AUTEUR sur son propre message : le correspondant sur un message reçu.
     * `null` = aucune ; toujours `null` sur un message envoyé (F1 : l'utilisateur ne réagit pas
     * à son propre message).
     */
    val authorReactionEmoji: String? = null,
    /**
     * 2026-11-06 (issue #76) — les destinataires d'un MMS adressé à plusieurs, l'utilisateur compris, tels
     * que l'en-tête les portait ; vide pour un message à un seul destinataire. Cf.
     * [com.filestech.sms.domain.mms.DestinatairesMms].
     */
    val mmsRecipients: List<String> = emptyList(),
) {
    enum class Type { SMS, MMS }
    enum class Direction { INCOMING, OUTGOING }
    enum class Status { PENDING, SENT, DELIVERED, FAILED, RECEIVED, SCHEDULED }

    val isIncoming: Boolean get() = direction == Direction.INCOMING
    val isOutgoing: Boolean get() = direction == Direction.OUTGOING

    /** Réaction de l'utilisateur sur ce message, quel que soit son sens. */
    val myReaction: String? get() = if (isIncoming) reactionEmoji else authorReactionEmoji

    /** Réaction du correspondant sur ce message, quel que soit son sens. */
    val theirReaction: String? get() = if (isIncoming) authorReactionEmoji else reactionEmoji

    /** Les deux réactions, la sienne puis la mienne, pour un seul badge ; `null` si aucune. */
    val combinedReactions: String?
        get() = listOfNotNull(theirReaction, myReaction).joinToString("").ifEmpty { null }

    /** First audio attachment, if the message carries one. Convenience for the UI dispatch. */
    val audioAttachment: Attachment? get() = attachments.firstOrNull { it.isAudio }
}
