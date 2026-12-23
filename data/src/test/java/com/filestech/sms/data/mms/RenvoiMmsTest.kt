package com.filestech.sms.data.mms

import com.filestech.sms.data.local.db.entity.AttachmentEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.repository.ApercuVocal
import com.filestech.sms.data.sms.smsTrackingRequestCode
import com.filestech.sms.domain.mms.MmsAttachment
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * 2026-12-23 (courriel de Santiago) — **le renvoi d'un MMS refait le message tel qu'il était parti**, ou ne le refait
 * pas : ses pièces relues de la base, dans leur ordre, chacune encore sur le téléphone ; la légende, sauf pour un vocal,
 * dont le corps n'est que l'aperçu « 🎤 0:12 » ; et un accusé d'envoi distinct pour chaque tentative.
 */
class RenvoiMmsTest {

    @TempDir
    lateinit var dossier: File

    private fun ligne(corps: String, pieces: Int, type: MessageType = MessageType.MMS) = MessageEntity(
        id = 42L,
        conversationId = 1L,
        telephonyUri = null,
        address = "+33611111111",
        body = corps,
        type = type,
        direction = MessageDirection.OUTGOING,
        date = 1_766_000_000_000L,
        dateSent = null,
        status = MessageStatus.FAILED,
        attachmentsCount = pieces,
    )

    private fun piece(id: Long, nom: String, mime: String, octets: Int = 64): AttachmentEntity {
        val f = File(dossier, nom).apply { writeBytes(ByteArray(octets) { 1 }) }
        return AttachmentEntity(
            id = id,
            messageId = 42L,
            mimeType = mime,
            fileName = nom,
            sizeBytes = f.length(),
            localUri = f.absolutePath,
        )
    }

    /** La légende repart telle qu'elle est partie : le premier envoi ne la rogne pas (relecture GPT). */
    @Test
    fun `une photo avec sa legende repart avec les deux, a l'identique`() {
        val photo = piece(7, "out-1-aaaaaaaa.jpg", "image/jpeg")

        val mms = mmsARenvoyer(ligne(" Joyeux Noël ", 1), listOf(photo))

        assertThat(mms?.legende).isEqualTo(" Joyeux Noël ")
        assertThat(mms?.pieces).containsExactly(
            MmsAttachment(File(photo.localUri), "image/jpeg", MmsAttachment.Kind.IMAGE),
        )
    }

    @Test
    fun `une legende faite de blancs ne repart pas`() {
        val photo = piece(7, "out-1-aaaaaaaa.jpg", "image/jpeg")

        assertThat(mmsARenvoyer(ligne("  ", 1), listOf(photo))?.legende).isNull()
    }

    /**
     * Relecture data-room du 2026-12-23 — un MMS RESTAURÉ : la restauration remet `attachments_count` à 0 et ne rend
     * aucune pièce. Le compte « juste » ne doit pas faire repartir la légende seule, ni l'aperçu d'un vocal en texte.
     */
    @Test
    fun `un MMS restaure sans ses pieces - rien ne repart`() {
        assertThat(mmsARenvoyer(ligne("Joyeux Noël", 0), emptyList())).isNull()
        assertThat(mmsARenvoyer(ligne(ApercuVocal.de(12_000L), 0), emptyList())).isNull()
    }

    @Test
    fun `plusieurs pieces gardent l'ordre du premier envoi`() {
        val b = piece(9, "out-2-bbbbbbbb.mp4", "video/mp4")
        val a = piece(8, "out-1-aaaaaaaa.jpg", "image/png")

        val mms = mmsARenvoyer(ligne("", 2), listOf(b, a))

        assertThat(mms?.pieces?.map { it.kind })
            .containsExactly(MmsAttachment.Kind.IMAGE, MmsAttachment.Kind.VIDEO).inOrder()
        assertThat(mms?.legende).isNull()
    }

    @Test
    fun `un vocal repart sans legende - son corps n'est que l'apercu`() {
        val audio = piece(5, "voice-1-cccccccc.m4a", "audio/mp4")

        val mms = mmsARenvoyer(ligne(ApercuVocal.de(12_000L), 1), listOf(audio))

        assertThat(mms?.legende).isNull()
        assertThat(mms?.pieces?.single()?.kind).isEqualTo(MmsAttachment.Kind.AUDIO)
    }

    /** Contrôle négatif du précédent : un fichier audio joint avec un vrai texte garde son texte. */
    @Test
    fun `un fichier audio avec un vrai texte garde son texte`() {
        val audio = piece(5, "out-1-dddddddd.mp3", "audio/mpeg")

        assertThat(mmsARenvoyer(ligne("écoute ça", 1), listOf(audio))?.legende).isEqualTo("écoute ça")
    }

    @Test
    fun `une piece dont le fichier a disparu - rien ne repart`() {
        val photo = piece(7, "out-1-aaaaaaaa.jpg", "image/jpeg")
        File(photo.localUri).delete()

        assertThat(mmsARenvoyer(ligne("", 1), listOf(photo))).isNull()
    }

    @Test
    fun `un fichier vide - rien ne repart`() {
        val photo = piece(7, "out-1-aaaaaaaa.jpg", "image/jpeg", octets = 0)

        assertThat(mmsARenvoyer(ligne("", 1), listOf(photo))).isNull()
    }

    /** Une pièce manque à la base (message restauré d'une sauvegarde, qui ne porte pas les pièces). */
    @Test
    fun `une piece absente de la base - rien ne repart`() {
        val photo = piece(7, "out-1-aaaaaaaa.jpg", "image/jpeg")

        assertThat(mmsARenvoyer(ligne("légende", 2), listOf(photo))).isNull()
        assertThat(mmsARenvoyer(ligne("légende", 1), emptyList())).isNull()
    }

    @Test
    fun `un SMS n'est pas un MMS a renvoyer`() {
        assertThat(mmsARenvoyer(ligne("bonjour", 0, type = MessageType.SMS), emptyList())).isNull()
    }

    // ── L'aperçu d'un vocal ──────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `l'apercu vocal se reconnait, et lui seul`() {
        assertThat(ApercuVocal.de(12_000L)).isEqualTo("🎤 0:12")
        assertThat(ApercuVocal.de(754_999L)).isEqualTo("🎤 12:34")
        assertThat(ApercuVocal.est(ApercuVocal.de(65_000L))).isTrue()
        // Chiffres d'une autre écriture (`String.format` suit la langue du téléphone).
        assertThat(ApercuVocal.est("🎤 ٠:١٢")).isTrue()
        listOf("🎤", "🎤 ", "🎤 salut", "🎤 0:1", "🎤 0:12 !", "x 0:12", "0:12").forEach {
            assertThat(ApercuVocal.est(it)).isFalse()
        }
    }

    // ── L'accusé d'envoi de chaque tentative ─────────────────────────────────────────────────────────────────────

    @Test
    fun `chaque tentative a son propre accuse d'envoi`() {
        val codes = (0..5).map { mmsSentRequestCode(42L, it) }
        assertThat(codes.toSet()).hasSize(codes.size)
        assertThat(mmsSentRequestCode(42L, 1)).isEqualTo(mmsSentRequestCode(42L, 1))
    }

    @Test
    fun `deux messages, ou un MMS et un SMS, ne partagent pas leur accuse`() {
        assertThat(mmsSentRequestCode(42L, 0)).isNotEqualTo(mmsSentRequestCode(43L, 0))
        assertThat(mmsSentRequestCode(42L, 0))
            .isNotEqualTo(smsTrackingRequestCode(com.filestech.sms.data.sms.SmsSenderImpl.ACTION_SMS_SENT, 42L, 0, 0))
        assertThat(mmsSentRequestCode(Long.MAX_VALUE, 3)).isAtLeast(0)
    }
}
