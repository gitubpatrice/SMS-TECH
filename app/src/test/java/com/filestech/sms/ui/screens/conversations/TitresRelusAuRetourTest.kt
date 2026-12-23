package com.filestech.sms.ui.screens.conversations

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.security.AppLockManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 (courriel de Nicole) — **au retour sur la liste, le titre des groupes est refait.**
 *
 * On revient souvent de l'application Contacts, où l'on vient d'enregistrer un membre : son nom doit entrer dans le
 * titre sans attendre le prochain démarrage. Le premier retour suit l'ouverture, que le bloc `init` couvre déjà, et un
 * passage en cours n'est pas doublé.
 */
class TitresRelusAuRetourTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repo = mockk<ConversationRepository>(relaxed = true) {
        every { observeAllNonVault() } returns flowOf(emptyList())
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun liste() = ConversationsViewModel(
        savedStateHandle = SavedStateHandle(mapOf("archived" to false)),
        repo = repo,
        settings = mockk { every { flow } returns flowOf(AppSettings()) },
        toggle = mockk(relaxed = true),
        mirror = mockk(relaxed = true),
        syncManager = mockk { every { state } returns MutableStateFlow(TelephonySyncManager.State.Idle) },
        appLock = mockk {
            every { state } returns MutableStateFlow<AppLockManager.LockState>(AppLockManager.LockState.Unlocked)
        },
        blockNumber = mockk(relaxed = true),
        unblockNumber = mockk(relaxed = true),
        iAmOk = mockk(relaxed = true),
        defaultAppManager = mockk { every { isDefault() } returns true },
        io = dispatcher,
        incomingShare = com.filestech.sms.system.share.IncomingShareHolder(),
        nonLusDuCoffre = mockk(relaxed = true),
    )

    @Test
    fun `le premier retour suit l'ouverture - pas de second passage`() = runTest(dispatcher) {
        val vm = liste()

        vm.relireLesTitres()

        coVerify(exactly = 1) { repo.rafraichirTitresDeGroupe(null) }
    }

    @Test
    fun `chaque retour suivant refait les titres`() = runTest(dispatcher) {
        val vm = liste()

        vm.relireLesTitres()
        vm.relireLesTitres()
        vm.relireLesTitres()

        coVerify(exactly = 3) { repo.rafraichirTitresDeGroupe(null) }
    }

    /** 2026-12-12 (courriel de Jovanna) — le nom d'un contact renommé, relu avant les titres qui en profitent. */
    @Test
    fun `les contacts renommes sont relus avant les titres, a chaque passage`() = runTest(dispatcher) {
        val vm = liste()

        vm.relireLesTitres() // premier retour, laissé au bloc init
        vm.relireLesTitres()

        coVerify(exactly = 2) { repo.rafraichirNomsDesContacts() }
        coVerifyOrder {
            repo.rafraichirNomsDesContacts()
            repo.rafraichirTitresDeGroupe(null)
            repo.rafraichirNomsDesContacts()
            repo.rafraichirTitresDeGroupe(null)
        }
    }

    @Test
    fun `un passage en cours n'est pas double`() = runTest(dispatcher) {
        val porte = CompletableDeferred<Unit>()
        coEvery { repo.rafraichirTitresDeGroupe(any()) } coAnswers { porte.await() }
        val vm = liste()

        vm.relireLesTitres() // premier retour, laissé au bloc init
        vm.relireLesTitres() // le passage de init n'est pas fini
        coVerify(exactly = 1) { repo.rafraichirTitresDeGroupe(null) }

        porte.complete(Unit)
        vm.relireLesTitres()
        coVerify(exactly = 2) { repo.rafraichirTitresDeGroupe(null) }
    }
}
