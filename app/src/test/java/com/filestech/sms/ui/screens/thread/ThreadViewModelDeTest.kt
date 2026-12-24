package com.filestech.sms.ui.screens.thread

import androidx.lifecycle.SavedStateHandle
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.MessageWindow
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.model.SimActive
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.sender.SimsActives
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.filestech.sms.domain.usecase.ScheduleMessageUseCase
import com.filestech.sms.security.AppLockManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * 2026-11-14 — un [ThreadViewModel] de test, monté une fois pour les tests du fil (sorti de `ThreadSimEnvoiTest`
 * quand un second test en a eu besoin). Sans confirmation d'envoi : `send()` envoie tout de suite.
 *
 * @param repo les comportements propres au test s'ajoutent sur le dépôt déjà câblé (conversation, fenêtre).
 */
@Suppress("LongParameterList")
internal fun threadViewModelDeTest(
    dispatcher: CoroutineDispatcher,
    envoyer: EnvoyerMessageUseCase,
    adresses: List<String> = listOf("+33612345678"),
    historique: List<Message> = emptyList(),
    sims: List<SimActive> = emptyList(),
    etat: SavedStateHandle = SavedStateHandle(mapOf("conversationId" to 7L)),
    scheduleMessage: ScheduleMessageUseCase = mockk(relaxed = true),
    /** 2026-12-01 — le pays de chaque SIM (`null` = celle des SMS d'Android), pour le signalement au 33700. */
    paysDesSims: (Int?) -> String? = { null },
    signalements33700: com.filestech.sms.system.signalement.SignalementsAu33700 =
        com.filestech.sms.system.signalement.SignalementsAu33700(),
    verrou: AppLockManager.LockState = AppLockManager.LockState.Unlocked,
    /** 2026-12-09 — l'état du verrou, modifiable pendant la visite (cf. `LectureALEcranViewModelTest`). */
    etatDuVerrou: MutableStateFlow<AppLockManager.LockState> = MutableStateFlow(verrou),
    /** 2026-12-09 — le marquage « lu », pour les tests de la lecture à l'écran (relâché sinon). */
    markRead: com.filestech.sms.domain.usecase.MarkConversationReadUseCase = mockk(relaxed = true),
    auCoffre: Boolean = false,
    /** 2026-12-01 — les contacts, pour l'avertissement « nouveau numéro » (relâché : l'expéditeur y est trouvé). */
    contacts: ContactRepository = mockk(relaxed = true),
    /**
     * 2026-12-01 — les réglages, modifiables pendant la visite (détection des arnaques active par défaut, comme dans
     * l'application ; confirmation d'envoi coupée, cf. plus haut).
     */
    reglages: MutableStateFlow<AppSettings> = MutableStateFlow(
        AppSettings(sending = SendingSettings(confirmBeforeBroadcast = false)),
    ),
    /** 2026-12-01 — la date du premier message de TOUTE la conversation, que la fenêtre chargée ne montre pas. */
    debutDuFil: Long? = null,
    /** 2026-12-01 — les messages reçus ailleurs il y a peu, pour le garde-fou « code reçu ailleurs » (aucun). */
    recusAilleurs: com.filestech.sms.domain.repository.MessagesRecusRepository = mockk {
        coEvery { recusAilleursDepuis(any(), any(), any()) } returns emptyList()
    },
    /** 2026-12-06 — l'envoi d'un vocal et l'enregistreur, pour les tests du chemin vocal (relâchés sinon). */
    sendVoiceMms: com.filestech.sms.domain.usecase.SendVoiceMmsUseCase = mockk(relaxed = true),
    voiceRecorder: com.filestech.sms.data.voice.VoiceRecorder = mockk(relaxed = true),
    /** 2026-12-09 — le contexte, pour les tests des pièces jointes (cache, fournisseur de contenu, textes). */
    context: android.content.Context = mockk(relaxed = true),
    /** 2026-12-24 — l'envoi d'une réaction et le compte des SMS, pour `ReactionPlusieursSmsTest` (relâchés sinon). */
    sendReaction: com.filestech.sms.domain.usecase.SendReactionUseCase = mockk(relaxed = true),
    segCounter: com.filestech.sms.data.sms.SmsSegmentCounter = mockk(relaxed = true),
    repo: ConversationRepository.() -> Unit = {},
): ThreadViewModel {
    val conversation = Conversation(
        id = 7L,
        threadId = null,
        addresses = adresses.map { PhoneAddress.of(it) },
        displayName = null,
        lastMessageAt = 0L,
        lastMessagePreview = null,
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = auCoffre,
        draft = null,
    )
    val depot: ConversationRepository = mockk(relaxed = true) {
        every { observeOne(any()) } returns flowOf(conversation)
        every { observeVaultHidden(any()) } returns flowOf(false)
        every { observeMessagesWindow(any(), any()) } returns
            flowOf(MessageWindow(messages = historique, firstMessageAt = debutDuFil))
        repo()
    }
    val settings: SettingsRepository = mockk(relaxed = true) {
        every { state } returns reglages
        every { flow } returns reglages
    }
    val appLock: AppLockManager = mockk(relaxed = true) {
        every { state } returns etatDuVerrou
        // 2026-12-09 — la vraie règle (« ouverte » = déverrouillée, leurre, ou verrou désactivé), pas un `false` relâché.
        every { isOpenForUi(any()) } answers { callOriginal() }
    }
    val simsActives: SimsActives = mockk {
        every { lister() } returns sims
        // Android enverrait par la SIM 1 (subId 11), cf. `ThreadSimEnvoiTest`.
        every { simSmsDAndroid() } returns 11
        every { paysDeLaSim(any()) } answers { paysDesSims(firstArg()) }
    }
    return ThreadViewModel(
        savedStateHandle = etat,
        repo = depot,
        envoyer = envoyer,
        sendVoiceMms = sendVoiceMms,
        retrySend = mockk(relaxed = true),
        markRead = markRead,
        segCounter = segCounter,
        exportPdf = mockk(relaxed = true),
        voiceRecorder = voiceRecorder,
        playbackController = mockk(relaxed = true),
        settings = settings,
        blockNumber = mockk(relaxed = true),
        toggleConvState = mockk(relaxed = true),
        contactRepo = contacts,
        sendReaction = sendReaction,
        scheduleMessage = scheduleMessage,
        incomingShare = mockk(relaxed = true),
        activeConversationTracker = mockk(relaxed = true),
        context = context,
        io = dispatcher,
        appLock = appLock,
        phoneIdentity = mockk(relaxed = true),
        simsActives = simsActives,
        signalements33700 = signalements33700,
        messagesRecus = recusAilleurs,
    )
}
