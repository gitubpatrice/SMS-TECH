package com.filestech.sms.ui.screens.thread

import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 — **les réponses rapides au composeur** : les phrases des réglages sont proposées, et la phrase choisie
 * entre dans le brouillon — elle remplit un champ vide, s'ajoute au texte commencé, ne part jamais d'elle-même, et
 * ne touche pas au texte figé d'un envoi en décompte.
 */
class ReponsesRapidesViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val envoyer: EnvoyerMessageUseCase = mockk<EnvoyerMessageUseCase>().also { m ->
        coEvery { m.invoke(any(), any(), any(), any(), any(), any()) } returns Outcome.Success(
            SendReport(dispatched = listOf(1L), failed = emptyList(), blocked = emptyList()),
        )
    }

    private val reglages = MutableStateFlow(
        AppSettings(sending = SendingSettings(confirmBeforeBroadcast = false, quickReplies = listOf("J'arrive", "OK"))),
    )

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = threadViewModelDeTest(dispatcher = dispatcher, envoyer = envoyer, reglages = reglages)

    @Test
    fun `les phrases des reglages sont proposees, et suivent leur modification`() = runTest(dispatcher) {
        val vm = vm()
        backgroundScope.launch { vm.reponsesRapides.collect {} }

        assertThat(vm.reponsesRapides.value).containsExactly("J'arrive", "OK").inOrder()

        reglages.value = reglages.value.copy(sending = reglages.value.sending.copy(quickReplies = listOf("Merci")))
        assertThat(vm.reponsesRapides.value).containsExactly("Merci")
    }

    @Test
    fun `dans un champ vide, la phrase devient le brouillon, sans partir`() = runTest(dispatcher) {
        val vm = vm()

        vm.insererReponseRapide("J'arrive")

        assertThat(vm.state.value.draft).isEqualTo("J'arrive")
        coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `apres un texte commence, la phrase s'ajoute apres une espace`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateDraft("Bien reçu.  ")

        vm.insererReponseRapide("J'arrive")

        assertThat(vm.state.value.draft).isEqualTo("Bien reçu. J'arrive")
    }

    @Test
    fun `pendant le decompte d'Annuler l'envoi, le texte fige n'est pas touche`() = runTest(dispatcher) {
        reglages.value = reglages.value.copy(sending = reglages.value.sending.copy(undoSend = true))
        val vm = vm()
        vm.updateDraft("Bonjour")
        vm.send()
        assertThat(vm.state.value.envoiDans).isNotNull()

        vm.insererReponseRapide("OK")

        assertThat(vm.state.value.draft).isEqualTo("Bonjour")
        vm.annulerEnvoi()
    }
}
