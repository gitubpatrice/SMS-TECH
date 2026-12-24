package com.filestech.sms.ui.components

import com.filestech.sms.R
import com.filestech.sms.domain.model.Attachment
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendErrorCode
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-10-29 (issue #53) — ce que dit la ligne sous une bulle. Un MMS refusé par l'opérateur montre le code, et le
 * libellé d'un SMS ne change pas.
 *
 * 2026-12-23 (courriel de Santiago) — un MMS en échec adressé à une seule personne se relance désormais : il promet donc,
 * comme un SMS, « appuyer pour réessayer », et sa bulle à pièce jointe porte la relance. Un MMS de groupe, que la relance
 * refuse, garde « Non envoyé » et l'action d'heure.
 */
class MessageStatusLineTest {

    private fun message(
        type: Message.Type,
        status: Message.Status,
        errorCode: Int? = null,
        address: String = "+33600000000",
        direction: Message.Direction = Message.Direction.OUTGOING,
        /** Une photo d'ici par défaut, pour un MMS : seul un MMS dont les fichiers sont à nous se relance. */
        pieces: List<Attachment> = if (type == Message.Type.MMS) listOf(piece("/photo.jpg")) else emptyList(),
    ) = Message(
        id = 1L,
        conversationId = 1L,
        address = address,
        body = "",
        type = type,
        direction = direction,
        date = 0L,
        dateSent = null,
        read = true,
        starred = false,
        status = status,
        errorCode = errorCode,
        attachmentsCount = pieces.size,
        attachments = pieces,
        subId = null,
        scheduledAt = null,
    )

    private fun piece(localUri: String) = Attachment(
        id = 1L,
        messageId = 1L,
        mimeType = "image/jpeg",
        fileName = null,
        sizeBytes = 10L,
        localUri = localUri,
        width = null,
        height = null,
        durationMs = null,
    )

    /** 2026-12-24 — restauré sans ses pièces, ou importé d'Android : la relance le refuse, rien ne doit la promettre. */
    @Test
    fun `MMS en echec dont les fichiers ne sont pas ici - non envoye, sans promesse de relance`() {
        for (pieces in listOf(emptyList(), listOf(piece("content://mms/part/12")))) {
            val m = message(Message.Type.MMS, Message.Status.FAILED, errorCode = 1, pieces = pieces)
            assertThat(libelleDeStatut(m)).isEqualTo(LibelleDeStatut(R.string.thread_status_failed_mms))
            assertThat(actionDUneBulleAPiece(m, heure) { error("pas de relance") }).isSameInstanceAs(heure)
        }
    }

    @Test
    fun `MMS refuse par l'operateur - le code s'affiche`() {
        val refus = message(Message.Type.MMS, Message.Status.FAILED, SendErrorCode.mmscRefused(0x87))
        assertThat(libelleDeStatut(refus))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_refused_by_carrier, "0x87"))
    }

    @Test
    fun `MMS en echec a une personne - il promet la relance, comme un SMS`() {
        assertThat(libelleDeStatut(message(Message.Type.MMS, Message.Status.FAILED, errorCode = 1)))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_failed))
    }

    @Test
    fun `MMS de groupe en echec - non envoye, sans promesse de relance`() {
        val groupe = message(
            Message.Type.MMS,
            Message.Status.FAILED,
            errorCode = 1,
            address = "+33600000001;+33600000002",
        )
        assertThat(libelleDeStatut(groupe)).isEqualTo(LibelleDeStatut(R.string.thread_status_failed_mms))
    }

    @Test
    fun `SMS en echec - libelle inchange`() {
        assertThat(libelleDeStatut(message(Message.Type.SMS, Message.Status.FAILED, errorCode = 1)))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_failed))
    }

    @Test
    fun `statuts ordinaires - libelles inchanges`() {
        assertThat(libelleDeStatut(message(Message.Type.MMS, Message.Status.SENT)))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_sent))
        assertThat(libelleDeStatut(message(Message.Type.SMS, Message.Status.DELIVERED)))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_delivered))
        assertThat(libelleDeStatut(message(Message.Type.SMS, Message.Status.PENDING)))
            .isEqualTo(LibelleDeStatut(R.string.thread_status_pending))
        assertThat(libelleDeStatut(message(Message.Type.SMS, Message.Status.RECEIVED))).isNull()
    }

    // ── 2026-12-23 — l'action d'une bulle à pièce jointe ─────────────────────────────────────────────────────────

    private val heure = ActionHeure(R.string.action_show_time) {}

    @Test
    fun `photo en echec a une personne - la bulle porte la relance`() {
        var relances = 0
        val action = actionDUneBulleAPiece(message(Message.Type.MMS, Message.Status.FAILED, errorCode = 1), heure) {
            relances++
        }
        assertThat(action?.libelle).isEqualTo(R.string.action_retry)
        action?.basculer?.invoke()
        assertThat(relances).isEqualTo(1)
    }

    /** Contrôles négatifs : rien d'autre ne prend la place de l'action d'heure. */
    @Test
    fun `envoye, de groupe, recu ou SMS - l'action d'heure reste`() {
        val pasRelancables = listOf(
            message(Message.Type.MMS, Message.Status.SENT),
            message(Message.Type.MMS, Message.Status.PENDING),
            message(Message.Type.MMS, Message.Status.FAILED, errorCode = 1, address = "+33600000001;+33600000002"),
            message(Message.Type.MMS, Message.Status.FAILED, errorCode = 1, direction = Message.Direction.INCOMING),
            message(Message.Type.SMS, Message.Status.FAILED, errorCode = 1),
        )
        for (m in pasRelancables) {
            assertThat(actionDUneBulleAPiece(m, heure) { error("pas de relance") }).isSameInstanceAs(heure)
        }
    }
}
