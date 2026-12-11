package com.filestech.sms.ui.screens.compose

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.IncomingShareHolder
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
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
 * 2026-12-11 (Patrice, après l'audit avant release) — **un partage reçu pendant « Nouveau message » n'efface plus les
 * destinataires déjà choisis.** L'écran reste ouvert (`AiguillagePartage`), et son bandeau dit où ira le partage : ces
 * cas tiennent ce bandeau, son Annuler, et la session leurre où il ne paraît jamais.
 */
class ComposePartageTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val verrou = MutableStateFlow<AppLockManager.LockState>(AppLockManager.LockState.Unlocked)
    private val relais = IncomingShareHolder()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun composeur() = ComposeViewModel(
        savedStateHandle = SavedStateHandle(mapOf("initialAddress" to "+33600000001")),
        contactRepo = mockk<ContactRepository> { coEvery { listAll() } returns emptyList() },
        conversationRepo = mockk(relaxed = true),
        io = dispatcher,
        blockedRepo = mockk(relaxed = true),
        incomingShare = relais,
        appLock = mockk { every { state } returns verrou },
    )

    private fun partage(cible: IncomingShareHolder.Cible = IncomingShareHolder.Cible.AChoisir) =
        IncomingShareHolder.Pending(uris = emptyList(), mimeType = null, text = "Wordle 1234 4/6", cible = cible)

    @Test
    fun `partage pendant Nouveau message - bandeau affiche, destinataires gardes`() = runTest(dispatcher) {
        val vm = composeur()
        assertThat(vm.partageAChoisir.value).isFalse()

        relais.set(partage())

        assertThat(vm.partageAChoisir.value).isTrue()
        assertThat(vm.state.value.recipients).containsExactly(PhoneAddress.of("+33600000001"))
    }

    @Test
    fun `Annuler efface le partage, et lui seul`() = runTest(dispatcher) {
        val vm = composeur()
        relais.set(partage())

        vm.annulerPartage()

        assertThat(relais.pending.value).isNull()
        assertThat(vm.partageAChoisir.value).isFalse()
        assertThat(vm.state.value.recipients).containsExactly(PhoneAddress.of("+33600000001"))
    }

    /** Un transfert vers un nouveau contact attend aussi cet écran, mais il n'est pas « à choisir » : pas de bandeau. */
    @Test
    fun `un transfert en attente n'affiche pas le bandeau et Annuler ne l'efface pas`() = runTest(dispatcher) {
        val vm = composeur()
        val transfert = partage(IncomingShareHolder.Cible.EnAttente)
        relais.set(transfert)

        assertThat(vm.partageAChoisir.value).isFalse()
        vm.annulerPartage()
        assertThat(relais.pending.value).isEqualTo(transfert)
    }

    @Test
    fun `en session leurre le bandeau ne parait pas`() = runTest(dispatcher) {
        val vm = composeur()
        relais.set(partage())
        assertThat(vm.partageAChoisir.value).isTrue()

        verrou.value = AppLockManager.LockState.PanicDecoy

        assertThat(vm.partageAChoisir.value).isFalse()
    }
}
