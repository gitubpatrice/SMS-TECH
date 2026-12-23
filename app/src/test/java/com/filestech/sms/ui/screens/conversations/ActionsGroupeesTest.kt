package com.filestech.sms.ui.screens.conversations

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.usecase.ToggleConversationStateUseCase
import com.filestech.sms.domain.usecase.ToggleConversationStateUseCase.BilanSuppression
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.IncomingShareHolder
import com.filestech.sms.ui.screens.conversations.ConversationsViewModel.Event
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-11-16 (v1.31.0, courriel du 2026-11-11) — **les actions sur une sélection de conversations.**
 *
 * Une action groupée n'agit que sur ce que l'écran montre coché ([ConversationsViewModel.selectionVisible]) :
 * la sélection brute peut garder une conversation sortie de la liste (supprimée ailleurs, masquée par la
 * recherche). Le Coffre, seule action groupée jusqu'ici, lisait la sélection brute : le test qui le couvre est
 * celui de ce correctif. Archiver depuis la liste, désarchiver depuis les Archives ; chaque bilan se dit ; rien en
 * session leurre.
 */
class ActionsGroupeesTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val toggle = mockk<ToggleConversationStateUseCase>()
    private val verrou = MutableStateFlow<AppLockManager.LockState>(AppLockManager.LockState.Unlocked)
    private val relais = IncomingShareHolder()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun conv(id: Long, archived: Boolean = false) = Conversation(
        id = id,
        threadId = id,
        addresses = emptyList(),
        displayName = "c$id",
        lastMessageAt = id,
        lastMessagePreview = null,
        unreadCount = 0,
        pinned = false,
        archived = archived,
        muted = false,
        inVault = false,
        draft = null,
        blocked = false,
    )

    private fun liste(conversations: List<Conversation>, archives: Boolean = false) = ConversationsViewModel(
        savedStateHandle = SavedStateHandle(mapOf("archived" to archives)),
        repo = mockk(relaxed = true) { every { observeAllNonVault() } returns flowOf(conversations) },
        settings = mockk { every { flow } returns flowOf(AppSettings()) },
        toggle = toggle,
        mirror = mockk(relaxed = true),
        syncManager = mockk { every { state } returns MutableStateFlow(TelephonySyncManager.State.Idle) },
        appLock = mockk { every { state } returns verrou },
        blockNumber = mockk(relaxed = true),
        unblockNumber = mockk(relaxed = true),
        iAmOk = mockk(relaxed = true),
        defaultAppManager = mockk { every { isDefault() } returns true },
        io = dispatcher,
        incomingShare = relais,
        nonLusDuCoffre = mockk(relaxed = true),
    )

    /** L'écran observe l'état (sans quoi la sélection visible n'est pas calculée) et les événements. */
    private fun TestScope.observer(vm: ConversationsViewModel): List<Event> {
        val evenements = mutableListOf<Event>()
        backgroundScope.launch { vm.state.collect {} }
        backgroundScope.launch { vm.events.collect { evenements += it } }
        return evenements
    }

    @Test
    fun `la suppression groupee n'efface que les conversations cochees encore affichees`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } returns BilanSuppression(supprimees = 1, conservees = 0)
        val vm = liste(listOf(conv(1), conv(2)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        vm.toggleSelection(99) // cochée, puis sortie de la liste
        vm.bulkDeleteSelected(confirmees = listOf(1L, 99L))

        coVerify(exactly = 1) { toggle.deleteAll(listOf(1L)) }
        assertThat(evenements).containsExactly(Event.Groupe.Supprimees(nombre = 1))
        assertThat(vm.state.value.selectedIds).isEmpty()
    }

    @Test
    fun `le Coffre ne recoit plus une conversation cochee qui n'est plus affichee`() = runTest(dispatcher) {
        coEvery { toggle.requestBulkMoveToVault(any(), any()) } returns Outcome.Success(1)
        val vm = liste(listOf(conv(1), conv(2)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        vm.toggleSelection(99)
        vm.bulkMoveSelectedToVault()

        coVerify(exactly = 1) { toggle.requestBulkMoveToVault(listOf(1L), true) }
        assertThat(evenements).containsExactly(Event.MovedToVault(count = 1))
    }

    @Test
    fun `depuis la liste, la selection est archivee en une ecriture`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } returns 2
        val vm = liste(listOf(conv(1), conv(2), conv(3)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        vm.toggleSelection(3)
        vm.bulkArchiveSelected()

        coVerify(exactly = 1) { toggle.setArchivedAll(match { it.toSet() == setOf(1L, 3L) }, true) }
        assertThat(evenements).containsExactly(Event.Groupe.Archivees(nombre = 2, archivees = true))
        assertThat(vm.state.value.selectedIds).isEmpty()
    }

    /** 2026-12-18 (courriel du 2026-12-17) — « Tout sélectionner » coche ce que l'écran montre, rien d'autre. */
    @Test
    fun `tout selectionner coche les conversations de la liste, pas celles des Archives`() = runTest(dispatcher) {
        val vm = liste(listOf(conv(1), conv(2), conv(3, archived = true)))
        observer(vm)

        vm.selectAll()

        assertThat(vm.state.value.selectedIds).containsExactly(1L, 2L)
    }

    @Test
    fun `dans les Archives, tout selectionner coche les archivees`() = runTest(dispatcher) {
        val vm = liste(listOf(conv(1), conv(3, archived = true), conv(4, archived = true)), archives = true)
        observer(vm)

        vm.selectAll()

        assertThat(vm.state.value.selectedIds).containsExactly(3L, 4L)
    }

    /** 2026-12-18 (Patrice) — tout coché, le bouton devient « Tout décocher », qui vide la sélection et la ferme. */
    @Test
    fun `tout coche propose tout decocher, qui vide la selection`() = runTest(dispatcher) {
        val vm = liste(listOf(conv(1), conv(2), conv(3)))
        observer(vm)

        vm.toggleSelection(1L)
        assertThat(vm.state.value.toutCoche).isFalse()
        vm.selectAll()
        assertThat(vm.state.value.toutCoche).isTrue()
        vm.toggleSelection(2L)
        assertThat(vm.state.value.toutCoche).isFalse()
        vm.selectAll()
        vm.clearSelection()

        assertThat(vm.state.value.selectedIds).isEmpty()
        assertThat(vm.state.value.selectionMode).isFalse()
        assertThat(vm.state.value.toutCoche).isFalse()
    }

    @Test
    fun `en session leurre, tout selectionner ne coche rien`() = runTest(dispatcher) {
        val vm = liste(listOf(conv(1), conv(2)))
        observer(vm)
        verrou.value = AppLockManager.LockState.PanicDecoy

        vm.selectAll()
        verrou.value = AppLockManager.LockState.Unlocked

        assertThat(vm.state.value.selectedIds).isEmpty()
    }

    @Test
    fun `depuis les Archives, la selection est rendue a la liste`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        val vm = liste(listOf(conv(4, archived = true)), archives = true)
        val evenements = observer(vm)

        vm.toggleSelection(4)
        vm.bulkArchiveSelected()

        coVerify(exactly = 1) { toggle.setArchivedAll(listOf(4L), false) }
        assertThat(evenements).containsExactly(Event.Groupe.Archivees(nombre = 1, archivees = false))
    }

    /** 2026-12-18 (courriel du 2026-12-17, point 7) — le glissement réglé sur « Archiver ». */
    @Test
    fun `glisser une conversation de la liste l'archive et le dit`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        val vm = liste(listOf(conv(1), conv(2)))
        val evenements = observer(vm)

        vm.archiverUne(conv(2))

        coVerify(exactly = 1) { toggle.setArchivedAll(listOf(2L), true) }
        assertThat(evenements).containsExactly(Event.Groupe.Archivees(nombre = 1, archivees = true))
    }

    @Test
    fun `glisser une conversation archivee la rend a la liste`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        val vm = liste(listOf(conv(4, archived = true)), archives = true)
        val evenements = observer(vm)

        vm.archiverUne(conv(4, archived = true))

        coVerify(exactly = 1) { toggle.setArchivedAll(listOf(4L), false) }
        assertThat(evenements).containsExactly(Event.Groupe.Archivees(nombre = 1, archivees = false))
    }

    @Test
    fun `en session leurre, glisser n'archive rien`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        val vm = liste(listOf(conv(1)))
        val evenements = observer(vm)
        verrou.value = AppLockManager.LockState.PanicDecoy

        vm.archiverUne(conv(1))

        coVerify(exactly = 0) { toggle.setArchivedAll(any(), any()) }
        assertThat(evenements).isEmpty()
    }

    @Test
    fun `un archivage qui echoue le dit`() = runTest(dispatcher) {
        coEvery { toggle.setArchivedAll(any(), any()) } throws IllegalStateException("base indisponible")
        val vm = liste(listOf(conv(1)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        vm.bulkArchiveSelected()

        assertThat(evenements).containsExactly(Event.Groupe.ArchivageEchoue(archivees = true))
    }

    @Test
    fun `une suppression dont une partie reste annonce les conservees`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } returns BilanSuppression(supprimees = 2, conservees = 1)
        val vm = liste(listOf(conv(1), conv(2), conv(3)))
        val evenements = observer(vm)

        listOf(1L, 2L, 3L).forEach(vm::toggleSelection)
        vm.bulkDeleteSelected(confirmees = listOf(1L, 2L, 3L))

        assertThat(evenements).containsExactly(Event.Groupe.SuppressionsConservees(nombre = 1))
    }

    @Test
    fun `en session leurre, aucune action groupee n'agit`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } returns BilanSuppression(supprimees = 1, conservees = 0)
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        val vm = liste(listOf(conv(1)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        verrou.value = AppLockManager.LockState.PanicDecoy
        vm.bulkDeleteSelected(confirmees = listOf(1L))
        vm.bulkArchiveSelected()

        coVerify(exactly = 0) { toggle.deleteAll(any()) }
        coVerify(exactly = 0) { toggle.setArchivedAll(any(), any()) }
        assertThat(evenements).isEmpty()
    }

    /**
     * Relectures GPT, Gemini et Claude du 2026-11-16 : l'état se recalcule de façon asynchrone, et un second appui
     * rapide relisait la même sélection. Le Coffre ne la vidait même qu'APRÈS sa transaction.
     */
    @Test
    fun `un second appui ne relance pas l'action sur la meme selection`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } returns BilanSuppression(supprimees = 1, conservees = 0)
        coEvery { toggle.requestBulkMoveToVault(any(), any()) } returns Outcome.Success(1)
        val vm = liste(listOf(conv(1), conv(2)))
        observer(vm)

        vm.toggleSelection(1)
        vm.bulkDeleteSelected(confirmees = listOf(1L))
        vm.bulkDeleteSelected(confirmees = listOf(1L))
        vm.toggleSelection(2)
        vm.bulkMoveSelectedToVault()
        vm.bulkMoveSelectedToVault()

        coVerify(exactly = 1) { toggle.deleteAll(any()) }
        coVerify(exactly = 1) { toggle.requestBulkMoveToVault(any(), any()) }
    }

    /**
     * 2026-11-27 (relecture Claude du Coffre, jumeau) — une suppression groupée est longue, ses lignes restent
     * affichées : les resélectionner pendant qu'elle tourne ne relance pas leur suppression.
     */
    @Test
    fun `une seconde suppression pendant la premiere ne reprend pas ses conversations`() = runTest(dispatcher) {
        val fin = kotlinx.coroutines.CompletableDeferred<BilanSuppression>()
        coEvery { toggle.deleteAll(any()) } coAnswers { fin.await() }
        val vm = liste(listOf(conv(1), conv(2)))
        val evenements = observer(vm)
        listOf(1L, 2L).forEach(vm::toggleSelection)
        vm.bulkDeleteSelected(confirmees = listOf(1L, 2L))
        listOf(1L, 2L).forEach(vm::toggleSelection)

        vm.bulkDeleteSelected(confirmees = listOf(1L, 2L))
        fin.complete(BilanSuppression(supprimees = 2, conservees = 0))

        coVerify(exactly = 1) { toggle.deleteAll(any()) }
        assertThat(evenements).containsExactly(Event.Groupe.Supprimees(nombre = 2))
    }

    /** 2026-11-27 (audit pré-release) — ni archivée ni mise au Coffre pendant sa suppression. */
    @Test
    fun `une conversation en cours de suppression n'est reprise par aucune autre action`() = runTest(dispatcher) {
        val fin = kotlinx.coroutines.CompletableDeferred<BilanSuppression>()
        coEvery { toggle.deleteAll(any()) } coAnswers { fin.await() }
        coEvery { toggle.setArchivedAll(any(), any()) } returns 1
        coEvery { toggle.requestBulkMoveToVault(any(), any()) } returns Outcome.Success(1)
        val vm = liste(listOf(conv(1), conv(2), conv(3)))
        observer(vm)
        vm.toggleSelection(1)
        vm.bulkDeleteSelected(confirmees = listOf(1L))

        listOf(1L, 2L).forEach(vm::toggleSelection)
        vm.bulkArchiveSelected()
        listOf(1L, 3L).forEach(vm::toggleSelection)
        vm.bulkMoveSelectedToVault()
        fin.complete(BilanSuppression(supprimees = 1, conservees = 0))

        coVerify(exactly = 1) { toggle.setArchivedAll(listOf(2L), archived = true) }
        coVerify(exactly = 1) { toggle.requestBulkMoveToVault(listOf(3L), intoVault = true) }
    }

    /** Relecture Claude du 2026-11-16 : la fenêtre annonçait 2, la suppression en prenait 3. */
    @Test
    fun `la suppression ne depasse jamais ce que la confirmation a compte`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } returns BilanSuppression(supprimees = 2, conservees = 0)
        val vm = liste(listOf(conv(1), conv(2), conv(3)))
        observer(vm)

        listOf(1L, 2L, 3L).forEach(vm::toggleSelection)
        vm.bulkDeleteSelected(confirmees = listOf(1L, 2L))

        coVerify(exactly = 1) { toggle.deleteAll(match { it.toSet() == setOf(1L, 2L) }) }
    }

    /** Relecture Claude du 2026-11-16 : une session leurre ouverte pendant l'opération n'en voit pas le bilan. */
    @Test
    fun `aucun bilan si une session leurre commence pendant l'operation`() = runTest(dispatcher) {
        coEvery { toggle.deleteAll(any()) } coAnswers {
            verrou.value = AppLockManager.LockState.PanicDecoy
            BilanSuppression(supprimees = 1, conservees = 0)
        }
        val vm = liste(listOf(conv(1)))
        val evenements = observer(vm)

        vm.toggleSelection(1)
        vm.bulkDeleteSelected(confirmees = listOf(1L))

        coVerify(exactly = 1) { toggle.deleteAll(listOf(1L)) }
        assertThat(evenements).isEmpty()
    }

    /**
     * 2026-12-11 — le bandeau du partage (choisir la conversation, Annuler) : affiché pour un partage venu d'une autre
     * application, pas pour un transfert, jamais en session leurre ; Annuler l'efface. Contrôle négatif : sans la
     * garde du leurre, le partage se proposerait aux conversations du leurre.
     */
    @Test
    fun `le bandeau du partage suit le relais et se cache en session leurre`() = runTest(dispatcher) {
        val vm = liste(listOf(conv(1)))
        assertThat(vm.partageAChoisir.value).isFalse()

        relais.deposerTexte("Bonjour", IncomingShareHolder.Cible.Conversation(1L))
        assertThat(vm.partageAChoisir.value).isFalse()

        val partage = IncomingShareHolder.Pending(uris = emptyList(), mimeType = "text/plain", text = "Wordle")
        relais.set(partage)
        assertThat(vm.partageAChoisir.value).isTrue()

        verrou.value = AppLockManager.LockState.PanicDecoy
        assertThat(vm.partageAChoisir.value).isFalse()
        verrou.value = AppLockManager.LockState.Unlocked
        assertThat(vm.partageAChoisir.value).isTrue()

        vm.annulerPartage()
        assertThat(relais.pending.value).isNull()
        assertThat(vm.partageAChoisir.value).isFalse()
    }
}
