package com.filestech.sms.ui.screens.conversations

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.NonLusDuCoffreRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.security.AppLockManager
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-23 (Santiago, décision de Patrice) — **le point sur le cadenas ne paraît que si l'utilisateur l'a demandé.**
 *
 * Le Coffre ne notifie rien : un point visible par quiconque regarde l'écran est un choix, pas un défaut. Réglage
 * coupé (par défaut), la base n'est même pas lue. La session leurre est gardée dans le dépôt
 * (`NonLusDuCoffreRepositoryImplTest`), pas ici.
 */
class PointSurLeCoffreTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repo = mockk<ConversationRepository>(relaxed = true) {
        every { observeAllNonVault() } returns flowOf(emptyList())
    }
    private val nonLus = mockk<NonLusDuCoffreRepository> {
        every { observe() } returns flowOf(true)
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `reglage coupe - pas de point, et le Coffre n'est pas lu`() = runTest(dispatcher) {
        val vm = liste(pointDemande = false)
        val abonnement = launch { vm.pointSurLeCoffre.collect {} }

        assertThat(vm.pointSurLeCoffre.value).isFalse()
        verify(exactly = 0) { nonLus.observe() }
        abonnement.cancel()
    }

    @Test
    fun `reglage demande - le point suit les non-lus du Coffre`() = runTest(dispatcher) {
        val vm = liste(pointDemande = true)
        val abonnement = launch { vm.pointSurLeCoffre.collect {} }

        assertThat(vm.pointSurLeCoffre.value).isTrue()
        abonnement.cancel()
    }

    private fun liste(pointDemande: Boolean): ConversationsViewModel {
        val reglages = AppSettings().let { it.copy(security = it.security.copy(vaultUnreadDot = pointDemande)) }
        return ConversationsViewModel(
            savedStateHandle = SavedStateHandle(mapOf("archived" to false)),
            repo = repo,
            settings = mockk { every { flow } returns flowOf(reglages) },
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
            nonLusDuCoffre = nonLus,
        )
    }
}
