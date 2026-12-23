package com.filestech.sms.domain.usecase

import com.filestech.sms.core.result.AppError
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.mms.LecteurDeMmsARenvoyer
import com.filestech.sms.domain.mms.MmsARenvoyer
import com.filestech.sms.domain.mms.MmsAttachment
import com.filestech.sms.domain.mms.MmsDispatcher
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.SendErrorCode
import com.filestech.sms.domain.repository.BlockedNumberRepository
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.OutgoingMessageMirror
import com.filestech.sms.domain.sender.SmsSender
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.AppSettingsSource
import com.filestech.sms.domain.settings.SendingSettings
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.io.File

/**
 * **Le renvoi d'un MMS en échec.**
 *
 * v1.28.3 (audit global B-1) — `RetrySendUseCase` ne connaissait que [SmsSender] : un MMS en échec repartait en SMS
 * texte, sans sa pièce jointe, et la ligne pouvait passer « envoyé » sous une vignette jamais partie. Il avait donc été
 * refusé, AVANT toute écriture.
 *
 * 2026-12-23 (courriel de Santiago, promis le 19-12) — il repart désormais par la voie MMS ([MmsDispatcher]), avec ses
 * pièces relues ([LecteurDeMmsARenvoyer]) et le numéro de sa nouvelle tentative. Ce fichier prouve ce renvoi, et que
 * chaque refus (groupe, destinataire bloqué, pièce disparue) tombe toujours avant d'écrire : rien n'est rouvert, rien ne
 * part.
 *
 * Dans `:app` parce que `:domain` n'a pas mockk et que [ConversationRepository] est trop large pour une doublure à la main.
 */
class RetrySendMmsGuardTest {

    private val repo = mockk<ConversationRepository>()
    private val sender = mockk<SmsSender>()
    private val mirror = mockk<OutgoingMessageMirror>()
    private val blocked = mockk<BlockedNumberRepository>()
    private val lecteur = mockk<LecteurDeMmsARenvoyer>()
    private val mms = mockk<MmsDispatcher>()
    private val settings = mockk<AppSettingsSource>()

    // 2026-11-10 (v1.30.1) — liste des SIM inconnue (doublure détendue) : la SIM du message passe telle quelle.
    private fun useCase() = RetrySendUseCase(
        conversationRepo = repo,
        sender = sender,
        mirror = mirror,
        blockedRepo = blocked,
        simDEnvoi = SimDEnvoi(mockk(relaxed = true), kotlinx.coroutines.Dispatchers.Unconfined),
        lecteurMms = lecteur,
        mmsDispatcher = mms,
        settings = settings,
    )

    private fun ligne(type: Message.Type, address: String = ADRESSE, errorCode: Int = SendErrorCode.SYNCHRONOUS) =
        Message(
            id = ID,
            conversationId = 1L,
            address = address,
            body = "légende",
            type = type,
            direction = Message.Direction.OUTGOING,
            date = 0L,
            dateSent = null,
            read = true,
            starred = false,
            status = Message.Status.FAILED,
            errorCode = errorCode,
            attachmentsCount = if (type == Message.Type.MMS) 1 else 0,
            subId = SIM,
            scheduledAt = null,
        )

    private val photo = MmsARenvoyer(
        pieces = listOf(MmsAttachment(File("out-1-abcdef12.jpg"), "image/jpeg", MmsAttachment.Kind.IMAGE)),
        legende = "légende",
    )

    private fun unMmsRelancable(accuseDeRemise: Boolean = false) {
        coEvery { repo.findMessageForResend(ID) } returns ligne(Message.Type.MMS)
        coEvery { blocked.isBlocked(any()) } returns false
        coEvery { lecteur.lire(ID) } returns photo
        coEvery { settings.hydratedOrNull() } returns
            AppSettings(sending = SendingSettings(deliveryReports = accuseDeRemise))
        coEvery { mirror.resetOutgoingForRetry(ID) } returns TENTATIVE
    }

    @Test
    fun `un MMS en echec repart par la voie MMS, avec ses pieces et sa nouvelle tentative`() = runTest {
        unMmsRelancable(accuseDeRemise = true)
        coEvery { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) } returns Outcome.Success(Unit)

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Success(Unit))
        coVerifyOrder {
            lecteur.lire(ID)
            mirror.resetOutgoingForRetry(ID)
            mms.sendMediaMms(ID, listOf(ADRESSE), photo.pieces, "légende", SIM, true, TENTATIVE)
        }
        coVerify(exactly = 0) { sender.send(any(), any(), any(), any(), any(), any()) }
    }

    /** Sans réglages hydratés : ceux par défaut, comme un premier envoi (`SendMediaMmsUseCase`). */
    @Test
    fun `reglages illisibles - l'accuse de remise suit le defaut`() = runTest {
        unMmsRelancable()
        coEvery { settings.hydratedOrNull() } returns null
        coEvery { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) } returns Outcome.Success(Unit)

        useCase().invoke(ID)

        coVerify(exactly = 1) {
            mms.sendMediaMms(
                ID,
                listOf(ADRESSE),
                photo.pieces,
                "légende",
                SIM,
                AppSettings().sending.deliveryReports,
                2,
            )
        }
    }

    @Test
    fun `un echec immediat repasse la ligne en echec, pour SA tentative`() = runTest {
        unMmsRelancable()
        val refus = Outcome.Failure(AppError.Telephony("sendMultimediaMessage failed"))
        coEvery { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) } returns refus
        coEvery { mirror.updateOutgoingStatus(ID, MessageStatus.FAILED, SendErrorCode.SYNCHRONOUS, TENTATIVE) } returns
            true

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(refus)
        coVerify(exactly = 1) {
            mirror.updateOutgoingStatus(ID, MessageStatus.FAILED, SendErrorCode.SYNCHRONOUS, TENTATIVE)
        }
    }

    @Test
    fun `une piece disparue - refus type, rien n'est rouvert ni envoye`() = runTest {
        coEvery { repo.findMessageForResend(ID) } returns ligne(Message.Type.MMS)
        coEvery { blocked.isBlocked(any()) } returns false
        coEvery { lecteur.lire(ID) } returns null

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Failure(AppError.MmsRetryUnsupported))
        coVerify(exactly = 0) { mirror.resetOutgoingForRetry(any()) }
        coVerify(exactly = 0) { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `un MMS de groupe reste refuse, avant meme de relire ses pieces`() = runTest {
        coEvery { repo.findMessageForResend(ID) } returns ligne(Message.Type.MMS, address = "+33611111111;+33622222222")

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Failure(AppError.GroupEchoRetryUnsupported))
        coVerify(exactly = 0) { lecteur.lire(any()) }
        coVerify(exactly = 0) { mirror.resetOutgoingForRetry(any()) }
    }

    @Test
    fun `un destinataire bloque depuis - refus, rien n'est relu ni envoye`() = runTest {
        coEvery { repo.findMessageForResend(ID) } returns ligne(Message.Type.MMS)
        coEvery { blocked.isBlocked(ADRESSE) } returns true

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Failure(AppError.RecipientBlocked))
        coVerify(exactly = 0) { lecteur.lire(any()) }
        coVerify(exactly = 0) { mirror.resetOutgoingForRetry(any()) }
    }

    /** Le vrai accusé est arrivé pendant l'avertissement de doublon : la ligne n'est plus en échec, rien ne repart. */
    @Test
    fun `un MMS devenu envoye entre-temps ne repart pas`() = runTest {
        unMmsRelancable()
        coEvery { mirror.resetOutgoingForRetry(ID) } returns null
        coEvery { mirror.outgoingStatus(ID) } returns MessageStatus.SENT

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Success(Unit))
        coVerify(exactly = 0) { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) }
    }

    /**
     * Contrôle POSITIF : un SMS en échec repart par son propre chemin, et jamais par la voie MMS. Une garde qui
     * enverrait tout par la voie MMS passerait les tests ci-dessus.
     */
    @Test
    fun `un SMS en echec repart par le chemin SMS`() = runTest {
        coEvery { repo.findMessageForResend(ID) } returns ligne(Message.Type.SMS)
        coEvery { blocked.isBlocked(any()) } returns false
        coEvery { mirror.resetOutgoingForRetry(ID) } returns TENTATIVE
        every { sender.send(ID, ADRESSE, "légende", SIM, any(), attempt = TENTATIVE) } returns Outcome.Success(Unit)

        val issue = useCase().invoke(ID)

        assertThat(issue).isEqualTo(Outcome.Success(Unit))
        coVerify(exactly = 0) { lecteur.lire(any()) }
        coVerify(exactly = 0) { mms.sendMediaMms(any(), any(), any(), any(), any(), any(), any()) }
    }

    private companion object {
        const val ID = 42L
        const val ADRESSE = "+33611111111"
        const val SIM = 3
        const val TENTATIVE = 2
    }
}
