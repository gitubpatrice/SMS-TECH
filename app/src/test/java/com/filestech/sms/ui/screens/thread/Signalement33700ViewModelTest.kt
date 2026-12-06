package com.filestech.sms.ui.screens.thread

import com.filestech.sms.core.result.AppError
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.signalement.SignalementsAu33700
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **le signalement au 33700, câblé dans le fil.** Le texte part au 33700, sans signature, par la SIM qui
 * a reçu le SMS (celle qui a été vérifiée), et seulement depuis une SIM française, hors du Coffre et de la session
 * leurre ; le fil du 33700 s'ouvre par-dessus, et y propose les réponses prêtes (numéro de l'expéditeur, date, heure),
 * envoyées elles aussi sans signature.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Signalement33700ViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private fun envoyerQuiRend(issue: Outcome<SendReport>): EnvoyerMessageUseCase =
        mockk<EnvoyerMessageUseCase>().also { m ->
            coEvery { m.invoke(any(), any(), any(), any(), any(), any()) } returns issue
        }

    private val partie: Outcome<SendReport> =
        Outcome.Success(SendReport(dispatched = listOf(321L), failed = emptyList(), blocked = emptyList()))

    private fun spam(subId: Int?) = message(id = 5L, adresse = "+33799999999", subId = subId)

    private fun message(
        id: Long,
        adresse: String,
        subId: Int?,
        direction: Message.Direction = Message.Direction.INCOMING,
        statut: Message.Status = Message.Status.RECEIVED,
    ) = Message(
        id = id,
        conversationId = 7L,
        address = adresse,
        body = "Votre colis est bloqué : https://bit.ly/x",
        type = Message.Type.SMS,
        direction = direction,
        date = 1_764_590_000_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = statut,
        errorCode = null,
        attachmentsCount = 0,
        subId = subId,
        scheduledAt = null,
    )

    private val fil33700 = Conversation(
        id = 99L,
        threadId = null,
        addresses = listOf(PhoneAddress.of("33700")),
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

    private fun enCoursDepuis(ilYA: Long = 0L, idDuSignalement: Long? = 321L) = SignalementsAu33700().apply {
        commencer(
            "+33799999999",
            dateReception = 1_764_590_000_000L,
            maintenant = System.currentTimeMillis() - ilYA,
            idDuSignalement = idDuSignalement,
        )
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `signalable depuis une SIM francaise seulement, outre-mer compris`() = runTest(dispatcher) {
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            historique = listOf(spam(22), spam(33), spam(44)),
            paysDesSims = {
                when (it) {
                    22 -> "fr"
                    44 -> "re"
                    else -> "be"
                }
            },
        )
        assertThat(vm.signalableAu33700(spam(22))).isTrue()
        assertThat(vm.signalableAu33700(spam(44))).isTrue()
        assertThat(vm.signalableAu33700(spam(33))).isFalse()
    }

    @Test
    fun `conversation pas encore chargee - rien n est propose`() = runTest(dispatcher) {
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            historique = listOf(spam(22)),
            paysDesSims = { "fr" },
        )
        assertThat(vm.signalableAu33700(spam(22), vm.state.value.copy(conversation = null))).isFalse()
    }

    @Test
    fun `le texte part au 33700 sans signature, par la SIM qui l a recu, puis le fil du 33700 s ouvre par-dessus`() =
        runTest(dispatcher) {
            val envoyer = envoyerQuiRend(partie)
            val signalements = SignalementsAu33700()
            val vm = threadViewModelDeTest(
                dispatcher,
                envoyer,
                historique = listOf(spam(22)),
                paysDesSims = { "fr" },
                signalements33700 = signalements,
            ) { coEvery { findOrCreate(any()) } returns Outcome.Success(fil33700) }
            val evenements = mutableListOf<ThreadViewModel.Event>()
            backgroundScope.launch { vm.events.toList(evenements) }

            vm.signalerAu33700(spam(22))

            coVerify(exactly = 1) {
                envoyer.invoke(
                    listOf(PhoneAddress.of("33700")),
                    "Votre colis est bloqué : https://bit.ly/x",
                    any(),
                    22,
                    any(),
                    false,
                )
            }
            val enCours = signalements.enCours.value
            assertThat(enCours?.adresse).isEqualTo("+33799999999")
            assertThat(enCours?.dateReception).isEqualTo(1_764_590_000_000L)
            assertThat(enCours?.idDuSignalement).isEqualTo(321L)
            assertThat(evenements).contains(ThreadViewModel.Event.OuvrirParDessus(99L))
        }

    @Test
    fun `SMS sans SIM connue - verifie et envoye par la SIM des SMS d Android`() = runTest(dispatcher) {
        val envoyer = envoyerQuiRend(partie)
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyer,
            historique = listOf(spam(null)),
            // `null` = la SIM des SMS d'Android, qui vaut 11 dans le montage de test.
            paysDesSims = { if (it == null) "fr" else "be" },
        )
        vm.signalerAu33700(spam(null))
        coVerify(exactly = 1) { envoyer.invoke(any(), any(), any(), 11, any(), false) }
    }

    /**
     * 2026-12-05 (audit avant la 1.33.0) — un SMS rangé avec une SIM INVALIDE (`sub_id` = -1, surtout après une
     * restauration) est un SMS sans SIM connue. Lu tel quel, -1 faisait juger le pays sur la SIM par défaut
     * d'Android en voix ou en données, et l'envoi partait par la SIM des SMS : avec une SIM française et une SIM
     * étrangère, le signalement pouvait partir par la SIM étrangère, qui n'avait pas été vérifiée.
     */
    @Test
    fun `SMS a SIM invalide (-1) - verifie et envoye comme sans SIM, par la SIM des SMS d Android`() =
        runTest(dispatcher) {
            val envoyer = envoyerQuiRend(partie)
            val vm = threadViewModelDeTest(
                dispatcher,
                envoyer,
                historique = listOf(spam(-1)),
                // Ce que rendrait Android pour -1 (sa SIM par défaut en voix) : étrangère ; celle des SMS : française.
                paysDesSims = { if (it == null) "fr" else "be" },
            )
            assertThat(vm.signalableAu33700(spam(-1))).isTrue()
            vm.signalerAu33700(spam(-1))
            coVerify(exactly = 1) { envoyer.invoke(any(), any(), any(), 11, any(), false) }
        }

    @Test
    fun `SMS a SIM invalide (-1) et SIM des SMS etrangere - rien n est propose ni envoye`() = runTest(dispatcher) {
        val envoyer = envoyerQuiRend(partie)
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyer,
            historique = listOf(spam(-1)),
            // -1 lu tel quel tomberait sur une SIM française ; la SIM des SMS, celle qui enverrait, est étrangère.
            paysDesSims = { if (it == null) "be" else "fr" },
        )
        assertThat(vm.signalableAu33700(spam(-1))).isFalse()
        vm.signalerAu33700(spam(-1))
        coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `rien ne part en session leurre, au Coffre, ni depuis une SIM etrangere`() = runTest(dispatcher) {
        for ((verrou, auCoffre, pays) in listOf(
            Triple(AppLockManager.LockState.PanicDecoy, false, "fr"),
            Triple(AppLockManager.LockState.Unlocked, true, "fr"),
            Triple(AppLockManager.LockState.Unlocked, false, "be"),
        )) {
            val envoyer = envoyerQuiRend(partie)
            val signalements = SignalementsAu33700()
            val vm = threadViewModelDeTest(
                dispatcher,
                envoyer,
                historique = listOf(spam(22)),
                paysDesSims = { pays },
                signalements33700 = signalements,
                verrou = verrou,
                auCoffre = auCoffre,
            )
            vm.signalerAu33700(spam(22))
            coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any(), any()) }
            assertThat(signalements.enCours.value).isNull()
        }
    }

    @Test
    fun `un envoi refuse ou sans SMS remis ne retient rien et le dit`() = runTest(dispatcher) {
        for (issue in listOf(
            Outcome.Failure(AppError.NotFound("role SMS")),
            Outcome.Success(SendReport(dispatched = emptyList(), failed = emptyList(), blocked = emptyList())),
        )) {
            val signalements = SignalementsAu33700()
            val vm = threadViewModelDeTest(
                dispatcher,
                envoyerQuiRend(issue),
                historique = listOf(spam(22)),
                paysDesSims = { "fr" },
                signalements33700 = signalements,
            )
            val evenements = mutableListOf<ThreadViewModel.Event>()
            backgroundScope.launch { vm.events.toList(evenements) }
            vm.signalerAu33700(spam(22))
            assertThat(signalements.enCours.value).isNull()
            assertThat(vm.state.value.signalement33700EnVol).isFalse()
            assertThat(evenements.filterIsInstance<ThreadViewModel.Event.ShowSnackbar>().single().isError).isTrue()
            assertThat(evenements.filterIsInstance<ThreadViewModel.Event.OuvrirParDessus>()).isEmpty()
        }
    }

    @Test
    fun `un signalement en cours d envoi ne repart pas une seconde fois`() = runTest(dispatcher) {
        val fin = CompletableDeferred<Outcome<SendReport>>()
        val envoyer = mockk<EnvoyerMessageUseCase>().also { m ->
            coEvery { m.invoke(any(), any(), any(), any(), any(), any()) } coAnswers { fin.await() }
        }
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyer,
            historique = listOf(spam(22)),
            paysDesSims = { "fr" },
        )
        vm.signalerAu33700(spam(22))
        // L'envoi est en cours : le menu ne propose plus le signalement, et un second geste n'envoie rien.
        assertThat(vm.signalableAu33700(spam(22))).isFalse()
        vm.signalerAu33700(spam(22))
        fin.complete(partie)
        coVerify(exactly = 1) { envoyer.invoke(any(), any(), any(), any(), any(), any()) }
        assertThat(vm.signalableAu33700(spam(22))).isTrue()
    }

    @Test
    fun `le fil du 33700 propose les reponses, envoyees sans signature, et Termine les retire`() =
        runTest(dispatcher) {
            val envoyer = envoyerQuiRend(partie)
            val vm = threadViewModelDeTest(
                dispatcher,
                envoyer,
                adresses = listOf("33700"),
                signalements33700 = enCoursDepuis(),
            )
            val reponses = vm.state.value.reponses33700
            assertThat(reponses?.numero).isEqualTo("0799999999")
            assertThat(reponses?.date).hasLength(4)
            assertThat(reponses?.heure).hasLength(4)

            vm.utiliserReponse33700("0799999999")
            assertThat(vm.state.value.draft).isEqualTo("0799999999")
            vm.send()
            coVerify(exactly = 1) { envoyer.invoke(any(), "0799999999", any(), any(), any(), false) }

            vm.terminerSignalement33700()
            assertThat(vm.state.value.reponses33700).isNull()
        }

    @Test
    fun `ailleurs que dans le fil du 33700, la signature reste`() = runTest(dispatcher) {
        val envoyer = envoyerQuiRend(partie)
        val vm = threadViewModelDeTest(dispatcher, envoyer)
        vm.updateDraft("Bonjour")
        vm.send()
        coVerify(exactly = 1) { envoyer.invoke(any(), "Bonjour", any(), any(), any(), true) }
    }

    @Test
    fun `plus de reponses si le SMS de signalement a echoue, ni apres 24 heures`() = runTest(dispatcher) {
        val signalementEchoue = message(
            id = 321L,
            adresse = "33700",
            subId = 22,
            direction = Message.Direction.OUTGOING,
            statut = Message.Status.FAILED,
        )
        val echoue = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            adresses = listOf("33700"),
            historique = listOf(signalementEchoue),
            signalements33700 = enCoursDepuis(),
        )
        assertThat(echoue.state.value.reponses33700).isNull()

        val ancien = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            adresses = listOf("33700"),
            signalements33700 = enCoursDepuis(ilYA = 25L * 60 * 60 * 1000),
        )
        assertThat(ancien.state.value.reponses33700).isNull()
    }

    @Test
    fun `en session leurre, le fil du 33700 ne montre pas les reponses`() = runTest(dispatcher) {
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            adresses = listOf("33700"),
            signalements33700 = enCoursDepuis(),
            verrou = AppLockManager.LockState.PanicDecoy,
        )
        assertThat(vm.state.value.reponses33700).isNull()
    }

    @Test
    fun `ailleurs que dans le fil du 33700, aucune reponse proposee`() = runTest(dispatcher) {
        val vm = threadViewModelDeTest(dispatcher, envoyerQuiRend(partie), signalements33700 = enCoursDepuis())
        assertThat(vm.state.value.reponses33700).isNull()
    }
}
