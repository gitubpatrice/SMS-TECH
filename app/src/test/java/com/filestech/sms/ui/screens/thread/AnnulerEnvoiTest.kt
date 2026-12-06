package com.filestech.sms.ui.screens.thread

import com.filestech.sms.core.result.Outcome
import com.filestech.sms.data.voice.VoiceRecorder
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.filestech.sms.domain.usecase.ScheduleMessageUseCase
import com.filestech.sms.domain.usecase.SendVoiceMmsUseCase
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * 2026-12-06 — **« Annuler l'envoi »** (réglage désactivé par défaut) : après « Envoyer », le message attend cinq
 * secondes, décomptées, avec un bouton pour renoncer.
 *
 * Ce que ces tests tiennent : sans le réglage rien ne change ; avec lui, rien ne part avant l'échéance ; « Annuler »
 * ne laisse rien partir et rend le brouillon (ou l'enregistrement) intact ; quitter l'écran fait partir l'envoi
 * aussitôt, puisque plus personne ne peut l'annuler ; un second appui pendant le décompte n'envoie pas deux fois.
 */
class AnnulerEnvoiTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val parti = Outcome.Success(
        SendReport(dispatched = listOf(1L), failed = emptyList(), blocked = emptyList()),
    )

    private val envoyer: EnvoyerMessageUseCase = mockk<EnvoyerMessageUseCase>().also { m ->
        coEvery { m.invoke(any(), any(), any(), any(), any(), any()) } returns parti
    }

    private val envoyerVocal: SendVoiceMmsUseCase = mockk<SendVoiceMmsUseCase>().also { m ->
        coEvery { m.invoke(any(), any(), any(), any(), any(), any(), any()) } returns parti
    }

    /** Un enregistrement terminé, prêt à être réécouté puis envoyé. */
    private val enregistreur: VoiceRecorder = mockk<VoiceRecorder>(relaxed = true).also { m ->
        every { m.record() } returns flowOf(
            VoiceRecorder.Event.Completed(
                VoiceRecorder.Result(File("vocal.3gp"), durationMs = 2_000L, sizeBytes = 10L, mimeType = "audio/3gpp"),
                cappedByLimit = false,
            ),
        )
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private val programmer: ScheduleMessageUseCase = mockk<ScheduleMessageUseCase>().also { m ->
        coEvery { m.invoke(any(), any(), any(), any(), any(), any()) } returns Outcome.Success(1L)
    }

    private fun vm(annulerLEnvoi: Boolean) = threadViewModelDeTest(
        dispatcher = dispatcher,
        envoyer = envoyer,
        reglages = MutableStateFlow(
            AppSettings(sending = SendingSettings(confirmBeforeBroadcast = false, undoSend = annulerLEnvoi)),
        ),
        sendVoiceMms = envoyerVocal,
        voiceRecorder = enregistreur,
        scheduleMessage = programmer,
    )

    private fun programmations(nombre: Int) = coVerify(exactly = nombre) {
        programmer.invoke(any(), any(), "Bonjour", any(), any(), any())
    }

    private fun envoisDeTexte(nombre: Int) = coVerify(exactly = nombre) {
        envoyer.invoke(any(), "Bonjour", any(), any(), any(), any())
    }

    private fun TestScope.evenements(vm: ThreadViewModel): List<ThreadViewModel.Event> {
        val recus = mutableListOf<ThreadViewModel.Event>()
        backgroundScope.launch { vm.events.collect { recus += it } }
        return recus
    }

    @Test
    fun `sans le reglage, l'envoi part tout de suite, sans decompte`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = false)

        vm.updateDraft("Bonjour")
        vm.send()

        envoisDeTexte(1)
        assertThat(vm.state.value.envoiDans).isNull()
    }

    @Test
    fun `avec le reglage, rien ne part avant cinq secondes, decomptees`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)

        vm.updateDraft("Bonjour")
        vm.send()
        assertThat(vm.state.value.envoiDans).isEqualTo(5)

        advanceTimeBy(1_000L)
        runCurrent()
        assertThat(vm.state.value.envoiDans).isEqualTo(4)

        advanceTimeBy(3_000L)
        runCurrent()
        assertThat(vm.state.value.envoiDans).isEqualTo(1)
        envoisDeTexte(0)

        advanceTimeBy(1_000L)
        runCurrent()
        envoisDeTexte(1)
        assertThat(vm.state.value.envoiDans).isNull()
        assertThat(vm.state.value.draft).isEmpty()
        assertThat(vm.state.value.isSending).isFalse()
    }

    @Test
    fun `Annuler - rien ne part, le brouillon reste, et l'on peut renvoyer`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)
        val recus = evenements(vm)

        vm.updateDraft("Bonjour")
        vm.send()
        advanceTimeBy(2_000L)
        runCurrent()
        vm.annulerEnvoi()
        runCurrent()
        advanceTimeBy(10_000L)
        runCurrent()

        envoisDeTexte(0)
        assertThat(vm.state.value.draft).isEqualTo("Bonjour")
        assertThat(vm.state.value.envoiDans).isNull()
        assertThat(vm.state.value.isSending).isFalse()
        assertThat(recus.filterIsInstance<ThreadViewModel.Event.ShowSnackbar>()).hasSize(1)

        // Le garde d'envoi est rendu : un nouvel « Envoyer » repart pour un décompte.
        vm.send()
        assertThat(vm.state.value.envoiDans).isEqualTo(5)
    }

    @Test
    fun `quitter l'ecran pendant le decompte - l'envoi part aussitot`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)

        vm.updateDraft("Bonjour")
        vm.send()
        advanceTimeBy(1_000L)
        runCurrent()
        envoisDeTexte(0)

        vm.onVisibilityChanged(false)
        runCurrent()

        envoisDeTexte(1)
        assertThat(vm.state.value.envoiDans).isNull()
    }

    /**
     * Relecture GPT du 2026-12-06 — l'écran caché AVANT que le décompte ne commence (entre l'appui et la fin des
     * lectures qui le précèdent) : aucun décompte à lâcher, il aurait tourné sans personne pour l'annuler. Revenu à
     * l'écran, le décompte reprend ses droits.
     */
    @Test
    fun `ecran deja cache quand le decompte commencerait - l'envoi part aussitot`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)

        vm.onVisibilityChanged(false)
        vm.updateDraft("Bonjour")
        vm.send()
        runCurrent()

        envoisDeTexte(1)
        assertThat(vm.state.value.envoiDans).isNull()

        vm.onVisibilityChanged(true)
        vm.updateDraft("Encore")
        vm.send()
        runCurrent()

        assertThat(vm.state.value.envoiDans).isEqualTo(5)
        envoisDeTexte(1)
        vm.annulerEnvoi()
    }

    @Test
    fun `un second appui pendant le decompte n'envoie pas deux fois`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)

        vm.updateDraft("Bonjour")
        vm.send()
        vm.send()
        advanceTimeBy(6_000L)
        runCurrent()

        envoisDeTexte(1)
    }

    /**
     * Audit avant la 1.34.0 : « Programmer » restait actif pendant le décompte. Le brouillon, encore là, était programmé
     * en plus de partir : le destinataire l'aurait reçu deux fois.
     */
    @Test
    fun `Programmer pendant le decompte ne programme pas le message qui part`() = runTest(dispatcher) {
        coEvery { envoyer.membresEcartesDuGroupe(any()) } returns emptyList()
        val vm = vm(annulerLEnvoi = true)

        vm.updateDraft("Bonjour")
        vm.send()
        advanceTimeBy(1_000L)
        assertThat(vm.state.value.envoiDans).isNotNull()
        vm.scheduleSend(System.currentTimeMillis() + 3_600_000L)
        advanceTimeBy(5_000L)
        runCurrent()

        envoisDeTexte(1)
        programmations(0)
    }

    /** La garde ne dure que le décompte : après « Annuler », le brouillon resté se programme normalement. */
    @Test
    fun `apres Annuler, Programmer programme le brouillon`() = runTest(dispatcher) {
        coEvery { envoyer.membresEcartesDuGroupe(any()) } returns emptyList()
        val vm = vm(annulerLEnvoi = true)

        vm.updateDraft("Bonjour")
        vm.send()
        advanceTimeBy(1_000L)
        vm.annulerEnvoi()
        runCurrent()
        assertThat(vm.state.value.envoiDans).isNull()
        vm.scheduleSend(System.currentTimeMillis() + 3_600_000L)
        runCurrent()

        envoisDeTexte(0)
        programmations(1)
    }

    @Test
    fun `le vocal attend aussi, et Annuler le garde a reecouter`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)
        vm.startVoiceRecording()
        assertThat(vm.state.value.voice).isInstanceOf(ThreadViewModel.VoiceState.Reviewing::class.java)

        vm.sendVoiceMms()
        assertThat(vm.state.value.envoiDans).isEqualTo(5)
        vm.annulerEnvoi()
        runCurrent()
        advanceTimeBy(10_000L)
        runCurrent()

        coVerify(exactly = 0) { envoyerVocal.invoke(any(), any(), any(), any(), any(), any(), any()) }
        assertThat(vm.state.value.voice).isInstanceOf(ThreadViewModel.VoiceState.Reviewing::class.java)
        assertThat(vm.state.value.isSendingVoice).isFalse()
    }

    @Test
    fun `le vocal part a l'echeance`() = runTest(dispatcher) {
        val vm = vm(annulerLEnvoi = true)
        vm.startVoiceRecording()

        vm.sendVoiceMms()
        advanceTimeBy(4_000L)
        runCurrent()
        coVerify(exactly = 0) { envoyerVocal.invoke(any(), any(), any(), any(), any(), any(), any()) }

        advanceTimeBy(1_000L)
        runCurrent()
        coVerify(exactly = 1) { envoyerVocal.invoke(any(), any(), any(), any(), any(), any(), any()) }
        assertThat(vm.state.value.voice).isEqualTo(ThreadViewModel.VoiceState.Idle)
    }
}
