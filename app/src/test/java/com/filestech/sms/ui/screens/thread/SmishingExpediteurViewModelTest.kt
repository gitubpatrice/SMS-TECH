package com.filestech.sms.ui.screens.thread

import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **l'expéditeur dans le fil.** Le bandeau d'arnaque d'un message dépend désormais de qui l'envoie
 * (`Expediteur`) : un nom ou un numéro court, un numéro ordinaire, un contact. Le fil doit le savoir, et RECALCULER
 * quand il l'apprend (contact trouvé après coup, numéro enregistré pendant la visite, noms d'un groupe).
 *
 * Relecture du câblage du 2026-12-01 : en production, les contacts se lisent sur IO et arrivent APRÈS les messages ;
 * les tests du bas le reproduisent (recherche suspendue, conversation tardive), sans quoi un recalcul oublié passerait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SmishingExpediteurViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private val promotion = "Seus pontos expiram em 31/12. Troque por produtos ou milhas: https://bit.ly/MeusPontos"
    private val menace = "Sua conta foi bloqueada. Regularize em https://bit.ly/3xYz"

    private fun recu(id: Long, adresse: String, corps: String) = Message(
        id = id,
        conversationId = 7L,
        address = adresse,
        body = corps,
        type = Message.Type.SMS,
        direction = Message.Direction.INCOMING,
        date = 1_764_590_000_000L + id,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    /** Les contacts : seules les adresses de [connus] sont trouvées. */
    private fun contacts(vararg connus: String): ContactRepository = mockk(relaxed = true) {
        coEvery { lookupByPhone(any()) } answers {
            val adresse = firstArg<String>()
            if (adresse in connus) Contact(id = 1L, displayName = "Léa", phones = emptyList()) else null
        }
    }

    private fun vm(adresses: List<String>, messages: List<Message>, contacts: ContactRepository) =
        threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = mockk(relaxed = true),
            adresses = adresses,
            historique = messages,
            contacts = contacts,
        )

    @Test fun `une promotion d un nom d expediteur n affiche pas le bandeau`() = runTest(dispatcher) {
        val etat = vm(listOf("LIVELO"), listOf(recu(1L, "LIVELO", promotion)), contacts()).state.value
        assertThat(etat.smishingVerdicts).isEmpty()
    }

    @Test fun `la meme promotion d un numero ordinaire l affiche`() = runTest(dispatcher) {
        val etat = vm(listOf("+33712345678"), listOf(recu(1L, "+33712345678", promotion)), contacts()).state.value
        assertThat(etat.smishingVerdicts.keys).containsExactly(1L)
    }

    @Test fun `une menace d un nom d expediteur l affiche toujours`() = runTest(dispatcher) {
        val etat = vm(listOf("LIVELO"), listOf(recu(1L, "LIVELO", menace)), contacts()).state.value
        assertThat(etat.smishingVerdicts.keys).containsExactly(1L)
    }

    @Test fun `une promotion d un contact n affiche pas le bandeau, une menace si`() = runTest(dispatcher) {
        val connu = "+33712345678"
        val etat = vm(
            listOf(connu),
            listOf(recu(1L, connu, promotion), recu(2L, connu, menace)),
            contacts(connu),
        ).state.value
        assertThat(etat.smishingVerdicts.keys).containsExactly(2L)
    }

    @Test fun `numero enregistre PENDANT la visite - au retour, le verdict est recalcule`() = runTest(dispatcher) {
        val numero = "+33712345678"
        var enregistre = false
        val contacts: ContactRepository = mockk(relaxed = true) {
            coEvery { lookupByPhone(any()) } answers {
                if (enregistre) Contact(id = 1L, displayName = "Léa", phones = emptyList()) else null
            }
        }
        val modele = vm(listOf(numero), listOf(recu(1L, numero, promotion)), contacts)
        assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L)
        enregistre = true
        modele.relireContact()
        assertThat(modele.state.value.smishingVerdicts).isEmpty()
    }

    @Test fun `detection coupee puis remise pendant la visite - le bandeau revient`() = runTest(dispatcher) {
        val numero = "+33712345678"
        val reglages = kotlinx.coroutines.flow.MutableStateFlow(
            com.filestech.sms.domain.settings.AppSettings(
                sending = com.filestech.sms.domain.settings.SendingSettings(confirmBeforeBroadcast = false),
            ),
        )
        val modele = threadViewModelDeTest(
            dispatcher = dispatcher,
            envoyer = mockk(relaxed = true),
            adresses = listOf(numero),
            historique = listOf(recu(1L, numero, promotion)),
            contacts = contacts(),
            reglages = reglages,
        )
        assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L)
        val actif = reglages.value
        reglages.value = actif.copy(security = actif.security.copy(smishingDetectionEnabled = false))
        assertThat(modele.state.value.smishingVerdicts).isEmpty()
        reglages.value = actif
        assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L)
    }

    @Test fun `dans un groupe, le membre reconnu comme contact ne compte pas ses promotions`() = runTest(dispatcher) {
        val ami = "+33611111111"
        val inconnu = "+33622222222"
        val etat = vm(
            listOf(ami, inconnu),
            listOf(recu(1L, ami, promotion), recu(2L, inconnu, promotion)),
            contacts(ami),
        ).state.value
        assertThat(etat.smishingVerdicts.keys).containsExactly(2L)
    }

    private val lea = Contact(id = 1L, displayName = "Léa", phones = emptyList())

    @Test fun `noms trouves APRES les messages - le verdict suit`() = runTest(dispatcher) {
        val ami = "+33611111111"
        val inconnu = "+33622222222"
        val porte = CompletableDeferred<Unit>()
        val contacts: ContactRepository = mockk(relaxed = true) {
            coEvery { lookupByPhone(any()) } coAnswers {
                porte.await()
                if (firstArg<String>() == ami) lea else null
            }
        }
        val modele = vm(listOf(ami, inconnu), listOf(recu(1L, ami, promotion), recu(2L, inconnu, promotion)), contacts)
        // Les contacts ne sont pas encore lus : personne n'est un contact, le sens prudent.
        assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L, 2L)
        porte.complete(Unit)
        assertThat(modele.state.value.memberNames).containsExactly(ami, "Léa")
        assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(2L)
    }

    @Test fun `membre de groupe enregistre puis supprime pendant la visite - au retour, le verdict suit`() =
        runTest(dispatcher) {
            val premier = "+33611111111"
            val membre = "+33622222222"
            val connus = mutableSetOf<String>()
            val contacts: ContactRepository = mockk(relaxed = true) {
                coEvery { lookupByPhone(any()) } answers { if (firstArg<String>() in connus) lea else null }
            }
            // Le membre n'est pas la première adresse du groupe : sa relecture ne passe pas par `hasContact`.
            val modele = vm(listOf(premier, membre), listOf(recu(1L, membre, promotion)), contacts)
            assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L)
            connus += membre
            modele.relireContact()
            assertThat(modele.state.value.smishingVerdicts).isEmpty()
            connus -= membre
            modele.relireContact()
            assertThat(modele.state.value.memberNames).doesNotContainKey(membre)
            assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(1L)
        }

    @Test fun `contact supprime pendant que le fil etait ferme - a l ouverture, il est relu`() = runTest(dispatcher) {
        val numero = "+33712345678"
        // Le cache des contacts vit autant que le processus (`ContactsReader`) : la liste des conversations l'a rempli
        // quand le numéro était encore un contact, puis l'utilisateur l'a supprimé dans l'application Contacts.
        val fournisseur = mutableSetOf(numero)
        val cache = HashMap<String, Boolean>()
        val contacts: ContactRepository = mockk(relaxed = true) {
            coEvery { lookupByPhone(any()) } answers {
                val adresse = firstArg<String>()
                if (cache.getOrPut(adresse) { adresse in fournisseur }) lea else null
            }
            coEvery { oublier(any()) } answers { cache.remove(firstArg<String>()) }
        }
        assertThat(contacts.lookupByPhone(numero)).isNotNull()
        fournisseur -= numero
        val etat = vm(listOf(numero), listOf(recu(1L, numero, promotion)), contacts).state.value
        assertThat(etat.hasContact).isFalse()
        assertThat(etat.smishingVerdicts.keys).containsExactly(1L)
    }

    @Test fun `membre de groupe supprime pendant que le fil etait ferme - a l ouverture, il est relu`() =
        runTest(dispatcher) {
            val premier = "+33611111111"
            val membre = "+33622222222"
            val fournisseur = mutableSetOf(premier, membre)
            val cache = HashMap<String, Boolean>()
            val contacts: ContactRepository = mockk(relaxed = true) {
                coEvery { lookupByPhone(any()) } answers {
                    val adresse = firstArg<String>()
                    if (cache.getOrPut(adresse) { adresse in fournisseur }) lea else null
                }
                coEvery { oublier(any()) } answers { cache.remove(firstArg<String>()) }
            }
            // Le membre n'est pas la première adresse : seule la recherche des noms le relit (pas `hasContact`).
            assertThat(contacts.lookupByPhone(membre)).isNotNull()
            fournisseur -= membre
            val etat = vm(listOf(premier, membre), listOf(recu(1L, membre, promotion)), contacts).state.value
            assertThat(etat.memberNames).doesNotContainKey(membre)
            assertThat(etat.smishingVerdicts.keys).containsExactly(1L)
        }

    @Test fun `conversation chargee apres ses messages - un membre ne prend pas le contact d un autre`() =
        runTest(dispatcher) {
            // La conversation est observée deux fois (état, recherche du premier contact) : l'ordre des deux réponses
            // n'est pas garanti. Ici la recherche du premier membre, un contact, aboutit avant que l'état sache que la
            // conversation est un groupe.
            val ami = "+33611111111"
            val inconnu = "+33622222222"
            val conversation = Conversation(
                id = 7L,
                threadId = null,
                addresses = listOf(ami, inconnu).map { PhoneAddress.of(it) },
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
            val porte = CompletableDeferred<Unit>()
            var abonnements = 0
            val modele = threadViewModelDeTest(
                dispatcher = dispatcher,
                envoyer = mockk(relaxed = true),
                adresses = listOf(ami, inconnu),
                historique = listOf(recu(1L, ami, promotion), recu(2L, inconnu, promotion)),
                contacts = contacts(ami),
                repo = {
                    every { observeOne(any()) } returns flow {
                        if (abonnements++ == 0) porte.await()
                        emit(conversation)
                    }
                },
            )
            assertThat(modele.state.value.conversation).isNull()
            assertThat(modele.state.value.hasContact).isTrue()
            assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(2L)
            porte.complete(Unit)
            assertThat(modele.state.value.conversation).isNotNull()
            assertThat(modele.state.value.smishingVerdicts.keys).containsExactly(2L)
        }
}
