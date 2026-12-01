package com.filestech.sms.ui.screens.thread

import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SecuritySettings
import com.filestech.sms.domain.settings.SendingSettings
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
 * 2026-12-01 — **l'avertissement « j'ai changé de numéro », câblé dans le fil.** Il ne vise que le message qui
 * l'annonce, d'un numéro ABSENT des contacts lus, dans une conversation à deux, détection des arnaques active.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NouveauNumeroViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach fun tearDown() = Dispatchers.resetMain()

    private fun recu(id: Long, corps: String) = Message(
        id = id,
        conversationId = 7L,
        address = "+33712345678",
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

    private val historique = listOf(
        recu(1L, "Coucou maman, c'est moi, j'ai changé de numéro, enregistre celui-ci"),
        recu(2L, "Tu peux me rendre un service ?"),
    )

    /** `relaxUnitFun` : le fil oublie le cache avant chaque lecture (`oublier`, sans valeur rendue). */
    private fun contacts(trouve: Contact?): ContactRepository = mockk(relaxUnitFun = true) {
        coEvery { lookupByPhone(any()) } returns trouve
    }

    private fun reglages(detection: Boolean) = MutableStateFlow(
        AppSettings(
            sending = SendingSettings(confirmBeforeBroadcast = false),
            security = SecuritySettings(smishingDetectionEnabled = detection),
        ),
    )

    private fun vm(
        contacts: ContactRepository = contacts(trouve = null),
        adresses: List<String> = listOf("+33712345678"),
        reglages: MutableStateFlow<AppSettings> = reglages(detection = true),
        messages: List<Message> = historique,
        debutDuFil: Long? = null,
    ) = threadViewModelDeTest(
        dispatcher = dispatcher,
        envoyer = mockk(relaxed = true),
        adresses = adresses,
        historique = messages,
        contacts = contacts,
        reglages = reglages,
        debutDuFil = debutDuFil,
    )

    @Test fun `numero inconnu - seul le message qui annonce le nouveau numero est signale`() = runTest(dispatcher) {
        val etat = vm().state.value
        assertThat(etat.expediteurHorsContacts).isTrue()
        assertThat(etat.nouveauNumero).containsExactly(1L)
    }

    @Test fun `l expediteur est un contact - rien`() = runTest(dispatcher) {
        val connu = Contact(id = 3L, displayName = "Léa", phones = emptyList())
        val etat = vm(contacts = contacts(trouve = connu)).state.value
        assertThat(etat.hasContact).isTrue()
        assertThat(etat.expediteurHorsContacts).isFalse()
        assertThat(etat.nouveauNumero).isEmpty()
    }

    @Test fun `contacts illisibles - on ne sait pas, donc rien`() = runTest(dispatcher) {
        val refuse: ContactRepository = mockk(relaxUnitFun = true) {
            coEvery { lookupByPhone(any()) } throws SecurityException("READ_CONTACTS")
        }
        val etat = vm(contacts = refuse).state.value
        assertThat(etat.hasContact).isFalse()
        assertThat(etat.expediteurHorsContacts).isFalse()
        assertThat(etat.nouveauNumero).isEmpty()
        coVerify { refuse.lookupByPhone(any()) }
    }

    @Test fun `contacts lus APRES les messages - l avertissement suit`() = runTest(dispatcher) {
        val reponse = CompletableDeferred<Contact?>()
        val lents: ContactRepository = mockk(relaxUnitFun = true) {
            coEvery { lookupByPhone(any()) } coAnswers { reponse.await() }
        }
        val modele = vm(contacts = lents)
        assertThat(modele.state.value.nouveauNumero).isEmpty()
        reponse.complete(null)
        assertThat(modele.state.value.nouveauNumero).containsExactly(1L)
    }

    @Test fun `conversation de groupe - rien`() = runTest(dispatcher) {
        val etat = vm(adresses = listOf("+33712345678", "+33698765432")).state.value
        assertThat(etat.nouveauNumero).isEmpty()
    }

    @Test fun `detection des arnaques coupee - rien`() = runTest(dispatcher) {
        val etat = vm(reglages = reglages(detection = false)).state.value
        assertThat(etat.expediteurHorsContacts).isTrue()
        assertThat(etat.nouveauNumero).isEmpty()
    }

    @Test fun `detection coupee PENDANT la visite - le bandeau s en va, et revient`() = runTest(dispatcher) {
        val reglages = reglages(detection = true)
        val modele = vm(reglages = reglages)
        assertThat(modele.state.value.nouveauNumero).containsExactly(1L)
        reglages.value = reglages(detection = false).value
        assertThat(modele.state.value.nouveauNumero).isEmpty()
        reglages.value = reglages(detection = true).value
        assertThat(modele.state.value.nouveauNumero).containsExactly(1L)
    }

    @Test fun `le debut du fil vient de TOUTE la conversation - au-dela de 7 jours, rien`() = runTest(dispatcher) {
        val premier = historique.first().date
        val semaine = com.filestech.sms.domain.smishing.NouveauNumero.FENETRE_DU_NOUVEAU_FIL_MS
        assertThat(vm(debutDuFil = premier - semaine).state.value.nouveauNumero).containsExactly(1L)
        assertThat(vm(debutDuFil = premier - semaine - 1).state.value.nouveauNumero).isEmpty()
    }

    @Test fun `conversation ouverte par l utilisateur - rien`() = runTest(dispatcher) {
        // L'utilisateur a écrit le premier (une petite annonce, un artisan) : ce n'est pas l'arnaque, qui commence
        // toujours par un message de l'escroc.
        val envoye = recu(0L, "Bonjour, le vélo est-il toujours disponible ?").copy(
            direction = Message.Direction.OUTGOING,
            status = Message.Status.SENT,
        )
        assertThat(vm(messages = listOf(envoye) + historique).state.value.nouveauNumero).isEmpty()
    }

    @Test fun `numero enregistre PENDANT la visite - au retour, le bandeau s en va`() = runTest(dispatcher) {
        var enregistre: Contact? = null
        val contacts: ContactRepository = mockk(relaxed = true) {
            coEvery { lookupByPhone(any()) } answers { enregistre }
        }
        val modele = vm(contacts = contacts)
        assertThat(modele.state.value.nouveauNumero).containsExactly(1L)
        // « Ajouter aux contacts » ouvre l'application Contacts ; l'écran revient au premier plan.
        enregistre = Contact(id = 3L, displayName = "Léa", phones = emptyList())
        modele.relireContact()
        assertThat(modele.state.value.hasContact).isTrue()
        assertThat(modele.state.value.nouveauNumero).isEmpty()
        coVerify { contacts.oublier("+33712345678") }
    }
}
