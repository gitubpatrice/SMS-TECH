package com.filestech.sms.ui.screens.compose

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.ContactPhone
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.security.AppLockManager
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
 * 2027-01-01 — « Créer un contact », dans « Nouveau message », ouvre l'éditeur du téléphone ; au retour, le contact créé
 * n'était pas dans la liste. Elle est relue au retour au premier plan si le carnet a changé, et seulement alors.
 */
class ComposeRelectureDuCarnetTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private class Carnet(vararg noms: String) : ContactRepository {
        val noms = noms.toMutableList()
        var etat: Long? = 1L
        var lectures = 0
        val gestes = mutableListOf<String>()
        var enPanne = false
        var attente: CompletableDeferred<Unit>? = null

        override suspend fun lookupByPhone(rawPhone: String): Contact? = null
        override suspend fun etatDesContacts(): Long? = etat
        override suspend fun toutOublier() {
            gestes += "oublier"
        }

        override suspend fun listAll(): List<Contact> {
            lectures++
            gestes += "lire"
            if (enPanne) error("fournisseur indisponible")
            attente?.await()
            return noms.mapIndexed { i, nom ->
                Contact(i.toLong(), nom, listOf(ContactPhone(PhoneAddress.of("061000000$i"))))
            }
        }
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    private fun composeur(carnet: ContactRepository) = ComposeViewModel(
        savedStateHandle = SavedStateHandle(),
        contactRepo = carnet,
        conversationRepo = mockk(relaxed = true),
        io = dispatcher,
        blockedRepo = mockk(relaxed = true),
        incomingShare = com.filestech.sms.system.share.IncomingShareHolder(),
        appLock = mockk<AppLockManager> {
            every { state } returns MutableStateFlow(AppLockManager.LockState.Unlocked)
        },
    )

    private fun ComposeViewModel.noms() = state.value.results.map { it.displayName }

    @Test
    fun `un contact cree parait au retour`() = runTest(dispatcher) {
        val carnet = Carnet("Alice")
        val vm = composeur(carnet)
        assertThat(vm.noms()).containsExactly("Alice")

        carnet.noms += "Bruno"
        carnet.etat = 2L
        vm.relireSiLeCarnetAChange()

        assertThat(vm.noms()).containsExactly("Alice", "Bruno").inOrder()
    }

    @Test
    fun `un carnet inchange ou muet n'est pas relu`() = runTest(dispatcher) {
        val carnet = Carnet("Alice")
        val vm = composeur(carnet)

        vm.relireSiLeCarnetAChange()
        assertThat(carnet.lectures).isEqualTo(1)

        carnet.etat = 2L
        vm.relireSiLeCarnetAChange()
        vm.relireSiLeCarnetAChange()
        assertThat(carnet.lectures).isEqualTo(2)
    }

    /** Une petite photo garde son adresse en changeant : sans oubli, l'ancienne image resterait à l'écran. */
    @Test
    fun `un carnet change est oublie avant d'etre relu, et seulement alors`() = runTest(dispatcher) {
        val carnet = Carnet("Alice")
        val vm = composeur(carnet)
        vm.relireSiLeCarnetAChange()
        assertThat(carnet.gestes).containsExactly("lire")

        carnet.etat = 2L
        vm.relireSiLeCarnetAChange()

        assertThat(carnet.gestes).containsExactly("lire", "oublier", "lire").inOrder()
    }

    @Test
    fun `une relecture en panne garde la liste, et se retente`() = runTest(dispatcher) {
        val carnet = Carnet("Alice")
        val vm = composeur(carnet)

        carnet.noms += "Bruno"
        carnet.etat = 2L
        carnet.enPanne = true
        vm.relireSiLeCarnetAChange()
        assertThat(vm.noms()).containsExactly("Alice")

        carnet.enPanne = false
        vm.relireSiLeCarnetAChange()
        assertThat(vm.noms()).containsExactly("Alice", "Bruno").inOrder()
    }

    /** L'écran reçoit « premier plan » dès son ouverture : la première lecture, en cours, suffit. */
    @Test
    fun `a l'ouverture, une seule lecture`() = runTest(dispatcher) {
        val carnet = Carnet("Alice").apply { attente = CompletableDeferred() }
        val vm = composeur(carnet)

        vm.relireSiLeCarnetAChange()
        carnet.attente?.complete(Unit)

        assertThat(carnet.lectures).isEqualTo(1)
        assertThat(vm.noms()).containsExactly("Alice")
    }

    @Test
    fun `l'ecran vide le champ apres un choix`() = runTest(dispatcher) {
        val vm = composeur(Carnet("Alice"))
        vm.setQuery("ali")
        assertThat(vm.recherche.text.toString()).isEqualTo("ali")

        vm.setQuery("")

        assertThat(vm.searchInput).isEmpty()
        assertThat(vm.recherche.text.toString()).isEmpty()
    }
}
