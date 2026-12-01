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
 * 2026-12-01 — **le signalement au 33700, câblé dans le fil.** Le texte part au 33700 par la SIM qui a reçu le SMS, et
 * seulement depuis une SIM française, hors du Coffre et de la session leurre ; le fil du 33700 propose ensuite les
 * réponses prêtes (numéro de l'expéditeur, date, heure).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Signalement33700ViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private fun envoyerQuiRend(issue: Outcome<SendReport>): EnvoyerMessageUseCase =
        mockk<EnvoyerMessageUseCase>().also { m -> coEvery { m.invoke(any(), any(), any(), any(), any()) } returns issue }

    private val partie: Outcome<SendReport> =
        Outcome.Success(SendReport(dispatched = listOf(1L), failed = emptyList(), blocked = emptyList()))

    private fun spam(subId: Int?) = Message(
        id = 5L,
        conversationId = 7L,
        address = "+33799999999",
        body = "Votre colis est bloqué : https://bit.ly/x",
        type = Message.Type.SMS,
        direction = Message.Direction.INCOMING,
        date = 1_764_590_000_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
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

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `signalable depuis une SIM francaise seulement`() = runTest(dispatcher) {
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            historique = listOf(spam(22), spam(33)),
            paysDesSims = { if (it == 22) "fr" else "be" },
        )
        assertThat(vm.signalableAu33700(spam(22))).isTrue()
        assertThat(vm.signalableAu33700(spam(33))).isFalse()
    }

    @Test
    fun `le texte part au 33700 par la SIM qui l a recu, puis le fil du 33700 s ouvre`() = runTest(dispatcher) {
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
            )
        }
        assertThat(signalements.enCours.value?.adresse).isEqualTo("+33799999999")
        assertThat(signalements.enCours.value?.dateReception).isEqualTo(1_764_590_000_000L)
        assertThat(evenements).contains(ThreadViewModel.Event.OuvrirConversation(99L))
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
            coVerify(exactly = 0) { envoyer.invoke(any(), any(), any(), any(), any()) }
            assertThat(signalements.enCours.value).isNull()
        }
    }

    @Test
    fun `un envoi refuse ne retient aucun signalement`() = runTest(dispatcher) {
        val signalements = SignalementsAu33700()
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(Outcome.Failure(AppError.NotFound("role SMS"))),
            historique = listOf(spam(22)),
            paysDesSims = { "fr" },
            signalements33700 = signalements,
        )
        vm.signalerAu33700(spam(22))
        assertThat(signalements.enCours.value).isNull()
        assertThat(vm.state.value.signalement33700EnVol).isFalse()
    }

    @Test
    fun `le fil du 33700 propose les reponses pretes, et Termine les retire`() = runTest(dispatcher) {
        val signalements = SignalementsAu33700().apply {
            commencer("+33799999999", dateReception = 1_764_590_000_000L, maintenant = System.currentTimeMillis())
        }
        val vm = threadViewModelDeTest(
            dispatcher,
            envoyerQuiRend(partie),
            adresses = listOf("33700"),
            signalements33700 = signalements,
        )
        val reponses = vm.state.value.reponses33700
        assertThat(reponses?.numero).isEqualTo("0799999999")
        assertThat(reponses?.date).hasLength(4)
        assertThat(reponses?.heure).hasLength(4)

        vm.utiliserReponse33700("0799999999")
        assertThat(vm.state.value.draft).isEqualTo("0799999999")

        vm.terminerSignalement33700()
        assertThat(vm.state.value.reponses33700).isNull()
    }

    @Test
    fun `ailleurs que dans le fil du 33700, aucune reponse proposee`() = runTest(dispatcher) {
        val signalements = SignalementsAu33700().apply {
            commencer("+33799999999", dateReception = 1_764_590_000_000L, maintenant = System.currentTimeMillis())
        }
        val vm = threadViewModelDeTest(dispatcher, envoyerQuiRend(partie), signalements33700 = signalements)
        assertThat(vm.state.value.reponses33700).isNull()
    }
}
