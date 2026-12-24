package com.filestech.sms.ui.screens.compose

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.ContactPhone
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.security.AppLockManager
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-11-27 (issue #109) — « If a contact has multiple phone numbers, only the last one can be selected. »
 *
 * « Nouveau message » montrait une ligne par contact, avec un seul de ses numéros : les autres ne pouvaient pas
 * être choisis, et chercher l'un d'eux affichait la ligne avec un AUTRE numéro, celui qui recevait le message. Ces
 * tests tiennent la liste à une ligne par numéro, la recherche par chiffres au numéro cherché, et le choix d'un
 * second numéro jusqu'à la conversation créée.
 */
class ComposePlusieursNumerosTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val verrouOuvert: AppLockManager = mockk {
        every { state } returns MutableStateFlow(AppLockManager.LockState.Unlocked)
    }

    private val alice = Contact(
        id = 1L,
        displayName = "Alice",
        phones = listOf(
            ContactPhone(PhoneAddress.of("06 11 11 11 11"), type = 2),
            ContactPhone(PhoneAddress.of("01 22 22 22 22"), type = 3),
            ContactPhone(PhoneAddress.of("+44 7700 900123"), label = "Londres"),
        ),
    )
    private val bruno = Contact(
        id = 2L,
        displayName = "Bruno",
        phones = listOf(ContactPhone(PhoneAddress.of("0633333333"))),
    )

    /** Les adresses de chaque conversation créée, dans l'ordre. */
    private val creees = mutableListOf<List<String>>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun composeur(groupe: Boolean = false, contacts: List<Contact> = listOf(alice, bruno)): ComposeViewModel {
        val depot = mockk<ContactRepository> { coEvery { listAll() } returns contacts }
        val conversations = mockk<ConversationRepository> {
            coEvery { findOrCreate(any()) } answers {
                val adresses = firstArg<List<PhoneAddress>>()
                creees += adresses.map { it.raw }
                Outcome.Success(conversation(adresses))
            }
        }
        return ComposeViewModel(
            savedStateHandle = SavedStateHandle(mapOf("groupe" to groupe)),
            contactRepo = depot,
            conversationRepo = conversations,
            io = dispatcher,
            blockedRepo = mockk(relaxed = true),
            incomingShare = com.filestech.sms.system.share.IncomingShareHolder(),
            appLock = verrouOuvert,
        )
    }

    /** Abonne la liste filtrée (elle ne calcule que suivie) et rend sa dernière valeur après [requete]. */
    private fun TestScope.lignesPour(vm: ComposeViewModel, requete: String): List<ComposeViewModel.LigneContact> {
        backgroundScope.launch { vm.filtered.collect {} }
        vm.setQuery(requete)
        // Hors composition, un état Compose modifié n'est signalé à `snapshotFlow` que sur demande.
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
        return vm.filtered.value
    }

    @Test
    fun `chaque numero a sa ligne, avec le nom du contact`() = runTest(dispatcher) {
        val lignes = lignesPour(composeur(), "")

        assertThat(lignes.map { it.contact.displayName to it.numero.address.raw }).containsExactly(
            "Alice" to "06 11 11 11 11",
            "Alice" to "01 22 22 22 22",
            "Alice" to "+44 7700 900123",
            "Bruno" to "0633333333",
        ).inOrder()
    }

    @Test
    fun `un nom cherche donne tous les numeros du contact`() = runTest(dispatcher) {
        val lignes = lignesPour(composeur(), "alice")

        assertThat(lignes.map { it.numero.address.raw })
            .containsExactly("06 11 11 11 11", "01 22 22 22 22", "+44 7700 900123").inOrder()
    }

    /**
     * 2026-12-19 (courriel de Jovanna) — un nom tapé autrement qu'enregistré : le contact trouvé exactement d'abord,
     * puis les proches dans l'ordre de la liste, et rien de ce qui ne ressemble pas.
     */
    @Test
    fun `un nom tape autrement donne les exacts puis les proches`() = runTest(dispatcher) {
        val contacts = listOf("Anna", "Bruno", "Anna Karlsson", "Annika").mapIndexed { i, nom ->
            Contact(id = 10L + i, displayName = nom, phones = listOf(ContactPhone(PhoneAddress.of("061000000$i"))))
        }

        val lignes = lignesPour(composeur(contacts = contacts), "karlsson anna")

        assertThat(lignes.map { it.contact.displayName }).containsExactly("Anna Karlsson", "Anna").inOrder()
    }

    /** « Łukasz » est trouvé EXACTEMENT, devant « Lukas », proche : sans le dépliage de « ł », les deux seraient proches. */
    @Test
    fun `une lettre polonaise se tape sans son signe`() = runTest(dispatcher) {
        val contacts = listOf("Lukas", "Łukasz").mapIndexed { i, nom ->
            Contact(id = 20L + i, displayName = nom, phones = listOf(ContactPhone(PhoneAddress.of("063333333$i"))))
        }

        val lignes = lignesPour(composeur(contacts = listOf(alice) + contacts), "lukasz")

        assertThat(lignes.map { it.contact.displayName }).containsExactly("Łukasz", "Lukas").inOrder()
    }

    /** Le défaut caché derrière #109 : taper le second numéro montrait la ligne du premier. */
    @Test
    fun `des chiffres cherches ne donnent que le numero qui les contient`() = runTest(dispatcher) {
        val lignes = lignesPour(composeur(), "0122")

        assertThat(lignes.map { it.contact.displayName to it.numero.address.raw })
            .containsExactly("Alice" to "01 22 22 22 22")
    }

    /**
     * Relecture Claude du 2026-11-27 : le numéro enregistré `06 11…` et répété `+33 6 11…` par un compte lié n'est
     * affiché qu'une fois ; il doit se trouver sous les deux écritures, comme avant.
     */
    @Test
    fun `un numero se trouve sous chacune de ses ecritures`() = runTest(dispatcher) {
        val chloe = Contact(
            id = 3L,
            displayName = "Chloé",
            phones = listOf(
                ContactPhone(PhoneAddress.of("06 44 44 44 44"), ecritures = setOf("0644444444", "+33644444444")),
            ),
        )
        val vm = composeur(contacts = listOf(chloe))

        assertThat(lignesPour(vm, "+33 6 44").map { it.numero.address.raw }).containsExactly("06 44 44 44 44")
    }

    /**
     * La liste paresseuse plante sur une clé en double. `regrouperParContact` ne répète jamais un numéro, mais la liste
     * ne s'y fie pas : un contact venu d'ailleurs avec deux fois le même numéro n'en donne qu'une ligne.
     */
    @Test
    fun `un numero repete dans un contact ne donne qu'une ligne`() = runTest(dispatcher) {
        val repete = Contact(
            id = 4L,
            displayName = "Denis",
            phones = listOf(
                ContactPhone(PhoneAddress.of("0655555555")),
                ContactPhone(PhoneAddress.of("06 55 55 55 55")),
            ),
        )
        val lignes = lignesPour(composeur(contacts = listOf(repete)), "")

        assertThat(lignes).hasSize(1)
        assertThat(lignes.map { it.cle }.toSet()).hasSize(lignes.size)
    }

    @Test
    fun `choisir le second numero ouvre la conversation avec lui`() = runTest(dispatcher) {
        val vm = composeur()
        val second = lignesPour(vm, "")[1]

        vm.pickRecipient(second.numero.address.raw, second.contact.displayName)
        advanceUntilIdle()

        assertThat(creees).containsExactly(listOf("01 22 22 22 22"))
    }

    @Test
    fun `en groupe, deux numeros du meme contact font deux destinataires`() = runTest(dispatcher) {
        val vm = composeur(groupe = true)
        val lignes = lignesPour(vm, "alice")

        lignes.take(2).forEach { vm.pickRecipient(it.numero.address.raw, it.contact.displayName) }

        assertThat(vm.state.value.recipients.map { it.raw })
            .containsExactly("06 11 11 11 11", "01 22 22 22 22").inOrder()
        assertThat(creees).isEmpty()
    }

    private fun conversation(adresses: List<PhoneAddress>) = Conversation(
        id = 7L,
        threadId = null,
        addresses = adresses,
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
}
