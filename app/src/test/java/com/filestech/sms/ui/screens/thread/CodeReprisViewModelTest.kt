package com.filestech.sms.ui.screens.thread

import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.filestech.sms.domain.usecase.ScheduleMessageUseCase
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **le garde-fou « code reçu ailleurs » dans le fil** (`ThreadViewModel.CodeRepris`) : un message qui
 * reprend un code de vérification reçu il y a peu dans une autre conversation ne part qu'après « Envoyer quand même ».
 * Le fil de test est la conversation 7 ; le code est arrivé dans la conversation 2, de « WhatsApp ».
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CodeReprisViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private val envoyer: EnvoyerMessageUseCase = mockk<EnvoyerMessageUseCase>().also { m ->
        coEvery { m.invoke(any(), any(), any(), any(), any()) } returns
            Outcome.Success(SendReport(dispatched = listOf(1L), failed = emptyList(), blocked = emptyList()))
    }

    private val codeWhatsApp = Message(
        id = 50L,
        conversationId = 2L,
        address = "WhatsApp",
        body = "Your WhatsApp code: 482-913. Don't share this code with others",
        type = Message.Type.SMS,
        direction = Message.Direction.INCOMING,
        date = System.currentTimeMillis() - 60_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private fun reglages(detection: Boolean = true, confirmer: Boolean = false): MutableStateFlow<AppSettings> {
        val base = AppSettings(sending = SendingSettings(confirmBeforeBroadcast = confirmer))
        return MutableStateFlow(base.copy(security = base.security.copy(smishingDetectionEnabled = detection)))
    }

    private fun vm(
        reglages: MutableStateFlow<AppSettings> = reglages(),
        programmer: ScheduleMessageUseCase = mockk(relaxed = true),
        recus: List<Message> = listOf(codeWhatsApp),
    ) = threadViewModelDeTest(
        dispatcher = dispatcher,
        envoyer = envoyer,
        reglages = reglages,
        scheduleMessage = programmer,
        recusAilleurs = mockk { coEvery { recusAilleursDepuis(any(), any(), any()) } returns recus },
    )

    @Test fun `un code recu ailleurs suspend l envoi, et Envoyer quand meme le fait partir`() = runTest(dispatcher) {
        val modele = vm()
        modele.updateDraft("Le code c'est 482 913")
        modele.send()

        val attente = modele.state.value.codeRepris
        assertThat(attente?.code).isEqualTo("482913")
        assertThat(attente?.expediteur).isEqualTo("WhatsApp")
        coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any()) }

        modele.confirmerCodeRepris()
        assertThat(modele.state.value.codeRepris).isNull()
        coVerify(exactly = 1) { envoyer.invoke(any(), "Le code c'est 482 913", any(), any(), any()) }
    }

    @Test fun `Ne pas envoyer - rien ne part, le brouillon reste`() = runTest(dispatcher) {
        val modele = vm()
        modele.updateDraft("482913")
        modele.send()
        modele.annulerCodeRepris()

        assertThat(modele.state.value.codeRepris).isNull()
        assertThat(modele.state.value.draft).isEqualTo("482913")
        coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any()) }
    }

    @Test fun `un message sans le code part sans avertissement`() = runTest(dispatcher) {
        val modele = vm()
        modele.updateDraft("On arrive vers 19 h, code de l'immeuble 2468")
        modele.send()

        assertThat(modele.state.value.codeRepris).isNull()
        coVerify(exactly = 1) { envoyer.invoke(any(), any(), any(), any(), any()) }
    }

    @Test fun `la recherche ecarte la conversation ou l on ecrit`() = runTest(dispatcher) {
        val depot: com.filestech.sms.domain.repository.MessagesRecusRepository = mockk {
            coEvery { recusAilleursDepuis(any(), any(), any()) } returns emptyList()
        }
        val modele = threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = envoyer,
            reglages = reglages(),
            recusAilleurs = depot,
        )
        modele.updateDraft("482913")
        modele.send()

        coVerify(exactly = 1) { depot.recusAilleursDepuis(any(), 7L, any()) }
        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `detection des arnaques coupee - pas de garde-fou`() = runTest(dispatcher) {
        val modele = vm(reglages = reglages(detection = false))
        modele.updateDraft("482913")
        modele.send()

        assertThat(modele.state.value.codeRepris).isNull()
        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `avec la confirmation d envoi, accepter le code ne la redemande pas`() = runTest(dispatcher) {
        val modele = vm(reglages = reglages(confirmer = true))
        modele.updateDraft("482913")
        modele.send()
        assertThat(modele.state.value.pendingSend).isNull()

        modele.confirmerCodeRepris()
        assertThat(modele.state.value.pendingSend).isNull()
        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `envoi programme - prevenu a la programmation, programme apres accord`() = runTest(dispatcher) {
        val programmer = mockk<ScheduleMessageUseCase>()
        coEvery { programmer.invoke(any(), any(), any(), any(), any(), any()) } returns Outcome.Success(1L)
        val modele = vm(programmer = programmer)
        val echeance = System.currentTimeMillis() + 3_600_000L
        modele.updateDraft("482913")
        modele.scheduleSend(echeance)

        assertThat(modele.state.value.codeRepris?.suite).isEqualTo(ThreadViewModel.SuiteEnvoi.PROGRAMMATION)
        coVerify(exactly = 0) { programmer.invoke(any(), any(), any(), any(), any(), any()) }

        modele.confirmerCodeRepris()
        coVerify(exactly = 1) { programmer.invoke(any(), any(), "482913", echeance, any(), any()) }
    }

    @Test fun `codes illisibles - le message part quand meme`() = runTest(dispatcher) {
        val modele = threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = envoyer,
            reglages = reglages(),
            recusAilleurs = mockk {
                coEvery { recusAilleursDepuis(any(), any(), any()) } throws IllegalStateException("base")
            },
        )
        modele.updateDraft("482913")
        modele.send()

        assertThat(modele.state.value.codeRepris).isNull()
        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `Envoyer quand meme touche deux fois - un seul envoi`() = runTest(dispatcher) {
        val modele = vm()
        modele.updateDraft("482913")
        modele.send()
        modele.confirmerCodeRepris()
        modele.confirmerCodeRepris()

        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `dans un groupe avec un membre bloque - le code, puis les bloques, puis l envoi`() = runTest(dispatcher) {
        val bloque = com.filestech.sms.domain.model.PhoneAddress.of("+33699999999")
        coEvery { envoyer.membresEcartesDuGroupe(any()) } returns listOf(bloque)
        val modele = threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = envoyer,
            adresses = listOf("+33611111111", "+33622222222", "+33699999999"),
            reglages = reglages(),
            recusAilleurs = mockk { coEvery { recusAilleursDepuis(any(), any(), any()) } returns listOf(codeWhatsApp) },
        )
        modele.updateDraft("482913")
        modele.send()
        assertThat(modele.state.value.codeRepris).isNotNull()
        assertThat(modele.state.value.envoiSansBloques).isNull()

        modele.confirmerCodeRepris()
        assertThat(modele.state.value.envoiSansBloques?.suite).isEqualTo(ThreadViewModel.SuiteEnvoi.TEXTE)
        coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any()) }

        modele.confirmerEnvoiSansBloques()
        coVerify(exactly = 1) { envoyer.invoke(any(), "482913", any(), any(), any()) }
    }

    @Test fun `le dialogue nomme le contact, et jamais avec un caractere de sens`() = runTest(dispatcher) {
        val depuisUnNumero = codeWhatsApp.copy(
            address = "+33612345678",
            body = "G-517204 is your Google verification code.",
        )
        val forge = codeWhatsApp.copy(id = 51L, address = "\u202EWhatsApp")
        val contacts: com.filestech.sms.domain.repository.ContactRepository = mockk(relaxed = true) {
            coEvery { lookupByPhone("+33612345678") } returns
                com.filestech.sms.domain.model.Contact(id = 1L, displayName = "Banque", phones = emptyList())
        }
        val modele = threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = envoyer,
            reglages = reglages(),
            contacts = contacts,
            recusAilleurs = mockk {
                coEvery { recusAilleursDepuis(any(), any(), any()) } returns listOf(depuisUnNumero, forge)
            },
        )
        modele.updateDraft("517204")
        modele.send()
        assertThat(modele.state.value.codeRepris?.expediteur).isEqualTo("Banque")
        modele.annulerCodeRepris()

        modele.updateDraft("482913")
        modele.send()
        assertThat(modele.state.value.codeRepris?.expediteur).isEqualTo("WhatsApp")
    }
}
