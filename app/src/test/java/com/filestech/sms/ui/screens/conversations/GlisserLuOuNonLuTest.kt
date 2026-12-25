package com.filestech.sms.ui.screens.conversations

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.IncomingShareHolder
import com.filestech.sms.ui.screens.conversations.ConversationsViewModel.Event
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** 2026-12-25 — le glissement « Marquer comme lu ou non lu » : le sens dépend de la pastille, et rien en session leurre. */
@OptIn(ExperimentalCoroutinesApi::class)
class GlisserLuOuNonLuTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val verrou = MutableStateFlow<AppLockManager.LockState>(AppLockManager.LockState.Unlocked)
    private val repo = mockk<ConversationRepository>(relaxed = true) {
        every { observeAllNonVault() } returns flowOf(emptyList())
        coEvery { markUnread(any()) } returns true
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun conv(nonLus: Int) = Conversation(
        id = 7L,
        threadId = 7L,
        addresses = emptyList(),
        displayName = "c7",
        lastMessageAt = 7L,
        lastMessagePreview = null,
        unreadCount = nonLus,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
        blocked = false,
    )

    private fun ecran() = ConversationsViewModel(
        savedStateHandle = SavedStateHandle(mapOf("archived" to false)),
        repo = repo,
        settings = mockk { every { flow } returns flowOf(AppSettings()) },
        toggle = mockk(),
        mirror = mockk(relaxed = true),
        syncManager = mockk { every { state } returns MutableStateFlow(TelephonySyncManager.State.Idle) },
        appLock = mockk { every { state } returns verrou },
        blockNumber = mockk(relaxed = true),
        unblockNumber = mockk(relaxed = true),
        iAmOk = mockk(relaxed = true),
        defaultAppManager = mockk { every { isDefault() } returns true },
        io = dispatcher,
        incomingShare = IncomingShareHolder(),
        nonLusDuCoffre = mockk(relaxed = true),
    )

    private fun TestScope.evenements(vm: ConversationsViewModel): List<Event> {
        val recus = mutableListOf<Event>()
        backgroundScope.launch { vm.events.collect { recus += it } }
        return recus
    }

    @Test
    fun `une conversation avec des non-lus devient lue, notifications retirees`() = runTest(dispatcher) {
        val vm = ecran()
        val recus = evenements(vm)

        vm.basculerLu(conv(nonLus = 3))

        coVerify(exactly = 1) { repo.markRead(7L, retirerNotifications = true) }
        coVerify(exactly = 0) { repo.markUnread(any()) }
        assertThat(recus).isEmpty()
    }

    @Test
    fun `une conversation lue redevient non lue`() = runTest(dispatcher) {
        val vm = ecran()
        val recus = evenements(vm)

        vm.basculerLu(conv(nonLus = 0))

        coVerify(exactly = 1) { repo.markUnread(7L) }
        coVerify(exactly = 0) { repo.markRead(any(), any()) }
        assertThat(recus).isEmpty()
    }

    @Test
    fun `sans aucun message recu, le geste le dit`() = runTest(dispatcher) {
        coEvery { repo.markUnread(7L) } returns false
        val vm = ecran()
        val recus = evenements(vm)

        vm.basculerLu(conv(nonLus = 0))

        assertThat(recus).containsExactly(Event.AucunRecuAMarquer)
    }

    @Test
    fun `en session leurre, rien ne change`() = runTest(dispatcher) {
        val vm = ecran()
        verrou.value = AppLockManager.LockState.PanicDecoy

        vm.basculerLu(conv(nonLus = 3))
        vm.basculerLu(conv(nonLus = 0))

        coVerify(exactly = 0) { repo.markRead(any(), any()) }
        coVerify(exactly = 0) { repo.markUnread(any()) }
    }
}
