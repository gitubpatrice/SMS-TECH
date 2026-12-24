package com.filestech.sms.ui.screens.thread

import app.cash.turbine.test
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.data.sms.SmsSegmentCounter
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.repository.SetReactionResult
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.usecase.SendReactionUseCase
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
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
 * 2026-12-24 (PR #164) — **« Ne plus demander » vaut pour une réaction d'UN SMS.** Le format Tapback cite le message
 * entier : une réaction à un long message part sur plusieurs SMS, payés chacun. Elle demande toujours, avec leur nombre.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReactionPlusieursSmsTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val sendReaction = mockk<SendReactionUseCase> {
        coEvery { texte(any(), any(), any()) } returns "Reacted"
        coEvery { this@mockk.invoke(any(), any(), any(), any()) } returns
            Outcome.Success(SendReport(dispatched = listOf(1L), failed = emptyList(), blocked = emptyList()))
    }

    @BeforeEach fun avant() = Dispatchers.setMain(dispatcher)

    @AfterEach fun apres() = Dispatchers.resetMain()

    @Test
    fun `un seul SMS deja accepte part sans demander`() = runTest(dispatcher) {
        val vm = viewModel(nombreDeSms = 1, dejaAccepte = true, pose = SetReactionResult.First(5L, "❤️"))
        vm.events.test {
            vm.setReaction(5L, "❤️")
            expectNoEvents()
        }
        coVerify(exactly = 1) { sendReaction.invoke(5L, "❤️", any(), any()) }
    }

    @Test
    fun `plusieurs SMS demandent toujours, meme deja acceptes`() = runTest(dispatcher) {
        val vm = viewModel(nombreDeSms = 5, dejaAccepte = true, pose = SetReactionResult.First(5L, "❤️"))
        vm.events.test {
            vm.setReaction(5L, "❤️")
            assertThat(awaitItem()).isEqualTo(ThreadViewModel.Event.RequestReactionConfirm(5L, "❤️", 5))
        }
        coVerify(exactly = 0) { sendReaction.invoke(any(), any(), any(), any()) }
    }

    @Test
    fun `changer une reaction sur plusieurs SMS demande aussi`() = runTest(dispatcher) {
        val vm = viewModel(nombreDeSms = 2, dejaAccepte = false, pose = SetReactionResult.Changed("👍", "❤️"))
        vm.events.test {
            vm.setReaction(5L, "❤️")
            assertThat(awaitItem()).isEqualTo(ThreadViewModel.Event.RequestReactionConfirm(5L, "❤️", 2))
        }
        coVerify(exactly = 0) { sendReaction.invoke(any(), any(), any(), any()) }
    }

    private fun viewModel(nombreDeSms: Int, dejaAccepte: Boolean, pose: SetReactionResult): ThreadViewModel {
        val recu = mockk<Message>(relaxed = true) { every { isOutgoing } returns false }
        val compteur = mockk<SmsSegmentCounter> {
            every { count(any()) } returns SmsSegmentCounter.Stats(0, nombreDeSms, 0, true)
        }
        val reglages = MutableStateFlow(
            AppSettings(
                sending = SendingSettings(sendReactionsToRecipient = true, reactionConfirmDismissed = dejaAccepte),
            ),
        )
        return threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = mockk(),
            reglages = reglages,
            sendReaction = sendReaction,
            segCounter = compteur,
        ) {
            coEvery { setReaction(any(), any()) } returns pose
            coEvery { findMessageById(5L) } returns recu
        }
    }
}
