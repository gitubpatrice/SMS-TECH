package com.filestech.sms.ui.screens.thread

import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.usecase.MarkConversationReadUseCase
import com.filestech.sms.security.AppLockManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-09 (courriel d'un utilisateur, Galaxy S26 sous Android 17 : « même après avoir répondu, le message reste
 * marqué non lu ») — le câblage de [LectureALEcran] dans [ThreadViewModel].
 *
 * Avant ce correctif, le fil ne marquait lu qu'à sa création : les tests « message arrivé fil affiché » et « retour
 * sous les yeux » échouent sur ce code (contrôle négatif fait le 2026-12-09).
 */
class LectureALEcranViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val markRead: MarkConversationReadUseCase = mockk(relaxed = true)

    private val conversation = Conversation(
        id = ID,
        threadId = null,
        addresses = listOf(PhoneAddress.of("+33612345678")),
        displayName = null,
        lastMessageAt = 0L,
        lastMessagePreview = null,
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
    )

    /** La ligne de la conversation telle que Room l'émet ; le compteur de non-lus y change. */
    private val conversations = MutableStateFlow<Conversation?>(conversation)

    private val verrou = MutableStateFlow<AppLockManager.LockState>(AppLockManager.LockState.Unlocked)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `l'ouverture marque lu et retire les notifications`() = runTest(dispatcher) {
        threadViewModel()

        coVerify(exactly = 1) { markRead.invoke(ID, true) }
        coVerify(exactly = 0) { markRead.invoke(ID, false) }
    }

    @Test
    fun `un message arrive fil affiche est marque lu, sans retirer sa notification`() = runTest(dispatcher) {
        threadViewModel()

        nonLus(1)

        coVerify(exactly = 1) { markRead.invoke(ID, false) }
        // Seule l'ouverture a retiré les notifications : celle du message garde sa fin courte, le son joue.
        coVerify(exactly = 1) { markRead.invoke(ID, true) }
    }

    @Test
    fun `ecran cache, le message reste non lu, et il est lu au retour sous les yeux`() = runTest(dispatcher) {
        val vm = threadViewModel()

        vm.onVisibilityChanged(false)
        nonLus(1)
        coVerify(exactly = 0) { markRead.invoke(ID, false) }

        vm.onVisibilityChanged(true)
        coVerify(exactly = 2) { markRead.invoke(ID, true) }
    }

    @Test
    fun `application verrouillee rien n'est lu, deverrouillee fil affiche tout l'est`() = runTest(dispatcher) {
        verrou.value = AppLockManager.LockState.Locked
        threadViewModel()

        nonLus(2)
        coVerify(exactly = 0) { markRead.invoke(any(), any()) }

        verrou.value = AppLockManager.LockState.Unlocked
        coVerify(exactly = 1) { markRead.invoke(ID, true) }
    }

    @Test
    fun `un marquage qui echoue n'arrete pas la lecture a l'ecran`() = runTest(dispatcher) {
        coEvery { markRead.invoke(ID, true) } throws IllegalStateException("base indisponible")
        threadViewModel()

        nonLus(1)

        coVerify(exactly = 1) { markRead.invoke(ID, false) }
    }

    private fun nonLus(n: Int) {
        conversations.value = conversation.copy(unreadCount = n)
    }

    private fun threadViewModel(): ThreadViewModel = threadViewModelDeTest(
        dispatcher = dispatcher,
        envoyer = mockk(relaxed = true),
        etatDuVerrou = verrou,
        markRead = markRead,
    ) {
        every { observeOne(any()) } returns conversations
    }

    private companion object {
        const val ID = 7L
    }
}
