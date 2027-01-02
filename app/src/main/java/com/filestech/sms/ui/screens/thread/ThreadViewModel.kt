package com.filestech.sms.ui.screens.thread

import android.net.Uri
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filestech.sms.R
import com.filestech.sms.core.ext.asEvents
import com.filestech.sms.core.ext.oneShotEvents
import com.filestech.sms.core.ext.stripInvisibleChars
import com.filestech.sms.core.result.AppError
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.sms.SmsSegmentCounter
import com.filestech.sms.data.voice.VoicePlaybackController
import com.filestech.sms.data.voice.VoiceRecorder
import com.filestech.sms.domain.model.Attachment
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendReport
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.SetReactionResult
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.usecase.EnvoyerMessageUseCase
import com.filestech.sms.domain.usecase.ExportConversationPdfUseCase
import com.filestech.sms.domain.usecase.MarkConversationReadUseCase
import com.filestech.sms.domain.usecase.RetrySendUseCase
import com.filestech.sms.domain.usecase.SendMediaMmsUseCase
import com.filestech.sms.domain.usecase.SendReactionUseCase
import com.filestech.sms.domain.usecase.SendVoiceMmsUseCase
import com.filestech.sms.system.media.OrientationExif
import com.filestech.sms.system.notifications.ActiveConversationTracker
import com.filestech.sms.system.settings.phrasesDeReponse
import com.filestech.sms.ui.components.copierPieceJointe
import com.filestech.sms.ui.components.effacerDocument
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject

// 2026-12-01 — le constructeur dépasse le seuil depuis longtemps (entrée de la baseline detekt). Le registre du
// signalement au 33700 en change la signature : la dérogation est écrite ici plutôt que la baseline régénérée.
@Suppress("LongParameterList")
@HiltViewModel
class ThreadViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ConversationRepository,
    private val envoyer: EnvoyerMessageUseCase,
    private val sendVoiceMms: SendVoiceMmsUseCase,
    private val retrySend: RetrySendUseCase,
    private val markRead: MarkConversationReadUseCase,
    private val segCounter: SmsSegmentCounter,
    private val exportPdf: ExportConversationPdfUseCase,
    private val voiceRecorder: VoiceRecorder,
    private val playbackController: VoicePlaybackController,
    private val settings: SettingsRepository,
    private val blockNumber: com.filestech.sms.domain.usecase.BlockNumberUseCase,
    private val toggleConvState: com.filestech.sms.domain.usecase.ToggleConversationStateUseCase,
    private val contactRepo: com.filestech.sms.domain.repository.ContactRepository,
    private val sendReaction: SendReactionUseCase,
    // v1.15.1 — Schedule a SMS for later via WorkManager (infra existait avant, UI nouvelle).
    private val scheduleMessage: com.filestech.sms.domain.usecase.ScheduleMessageUseCase,
    private val incomingShare: com.filestech.sms.system.share.IncomingShareHolder,
    private val activeConversationTracker: ActiveConversationTracker,
    @ApplicationContext private val context: android.content.Context,
    @com.filestech.sms.di.IoDispatcher private val io: kotlinx.coroutines.CoroutineDispatcher,
    // v1.12.0 — overflow "Déplacer vers le coffre" : on a besoin du flag
    // PanicDecoy pour gater l'item (cohérence avec masquage liste +
    // Settings + filtre nav AppRoot). En decoy, l'item NE DOIT PAS
    // apparaître (l'agresseur ne doit pas savoir qu'un coffre existe).
    private val appLock: com.filestech.sms.security.AppLockManager,
    // 2026-11-06 (issue #76) — reconnaître « Mon numéro » parmi les destinataires d'un message.
    private val phoneIdentity: com.filestech.sms.data.sms.PhoneIdentity,
    // 2026-11-10 (v1.30.1) — les SIM du téléphone, pour le choix de la SIM d'envoi.
    private val simsActives: com.filestech.sms.domain.sender.SimsActives,
    // 2026-12-01 — le signalement au 33700 en cours, partagé entre le fil signalé et celui du 33700.
    private val signalements33700: com.filestech.sms.system.signalement.SignalementsAu33700,
    // 2026-12-01 — les messages reçus il y a peu, pour le garde-fou « code reçu ailleurs ».
    private val messagesRecus: com.filestech.sms.domain.repository.MessagesRecusRepository,
) : ViewModel() {

    /** Live playback state, surfaced for the composer's preview UI. */
    val playbackState: StateFlow<VoicePlaybackController.PlaybackState> get() = playbackController.state

    private val conversationId: Long = checkNotNull(savedStateHandle["conversationId"])

    /**
     * v1.26.1 (audit H1, suite de revue) — `true` quand le Coffre s'est refermé alors que ce fil
     * lui appartient. L'écran ressort du fil plutôt que d'afficher un écran vide dont l'envoi
     * échoue en silence. Voir [ConversationRepository.observeVaultHidden].
     *
     * Valeur initiale `false` : ici, le repli signifie « ne pas naviguer », ce qui ne dévoile
     * rien — le masquage du contenu, lui, est assuré par les flux de données eux-mêmes. C'est
     * le sens sûr pour ce drapeau-ci.
     */
    val vaultHidden: StateFlow<Boolean> = repo.observeVaultHidden(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    /**
     * Size of the loaded window. Raising it widens the query in place and the repository
     * re-subscribes via `flatMapLatest`.
     *
     * The scroll position is **not** preserved by Compose alone: its key-based re-anchoring only
     * covers roughly 130 items around the first visible one, and [PAGE_SIZE] is 200. `ThreadScreen`
     * therefore captures the anchor message and its offset before growing the window, and restores
     * the position itself once the wider window lands.
     */
    private val windowLimit = MutableStateFlow(PAGE_SIZE)

    /** Loads one more page of older messages. No-op when everything is already loaded. */
    fun loadOlder() {
        if (!_state.value.hasMoreMessages || _state.value.isLoadingOlder) return
        _state.update { it.copy(isLoadingOlder = true) }
        windowLimit.update { it + PAGE_SIZE }
    }

    /**
     * Resolves reply targets that are not in the loaded window, so their quote renders properly.
     *
     * Idempotent and additive: ids already resolved — or already visible in the window — are
     * skipped, so the caller can hand over the full set of missing ids on every recomposition
     * without causing a query storm. Targets that genuinely no longer exist are recorded as
     * absent by [unresolvableQuoteIds] so they are not retried forever.
     */
    fun ensureQuotedResolved(ids: Set<Long>) {
        val pending = ids - _state.value.quotedOutsideWindow.keys - unresolvableQuoteIds
        if (pending.isEmpty()) return
        viewModelScope.launch {
            val resolved = mutableMapOf<Long, Message>()
            pending.forEach { id ->
                val message = runCatching { repo.findMessageById(id) }.getOrNull()
                if (message != null) resolved[id] = message else unresolvableQuoteIds += id
            }
            if (resolved.isNotEmpty()) {
                _state.update { it.copy(quotedOutsideWindow = it.quotedOutsideWindow + resolved) }
            }
        }
    }

    /** Reply targets confirmed missing — deleted or purged. Prevents endless re-lookups. */
    private val unresolvableQuoteIds = mutableSetOf<Long>()

    /**
     * Voice composer state machine:
     *   Idle      → no recording, normal text composer
     *   Recording → microphone is live, [elapsedMs]/[amplitude] update every 100 ms
     *   Reviewing → recording finished, user can play it back and Send or Discard
     */
    sealed interface VoiceState {
        data object Idle : VoiceState
        data class Recording(val elapsedMs: Long, val amplitude: Int) : VoiceState
        data class Reviewing(
            val file: File,
            val durationMs: Long,
            val sizeBytes: Long,
            val mimeType: String,
        ) : VoiceState
    }

    /**
     * v1.6.1 (audit QUAL-17) — `@Stable` indique au compilateur Compose que les écritures
     * sur les propriétés `val` de la data class sont observables via le moteur de runtime
     * (StateFlow chez nous). Sans cette annotation, Compose marque la classe `unstable` et
     * recompose tout sous-arbre qui la lit dès qu'un parent change. Avec 14 champs ici,
     * le gain est significatif sur l'animation/scroll des bulles.
     */
    @androidx.compose.runtime.Stable
    data class UiState(
        val isLoading: Boolean = true,
        val conversation: Conversation? = null,
        val messages: List<Message> = emptyList(),
        val draft: String = "",
        val segments: SmsSegmentCounter.Stats = SmsSegmentCounter.Stats(0, 0, 0, false),
        val isExporting: Boolean = false,
        /**
         * v1.28.4 — noms de contact des expéditeurs, par adresse brute de message : c'est le nom
         * que chaque bulle reçue d'un GROUPE affiche.
         *
         * 2026-11-06 (issue #76) — aussi les membres d'un groupe (fenêtre des détails) et les
         * destinataires d'un message adressé à plusieurs (fenêtre des destinataires).
         *
         * 2026-12-01 — ses clés sont aussi les expéditeurs qui sont des contacts, à deux comme en groupe : le bandeau
         * d'arnaque en dépend (`Expediteur`). Relu à l'ouverture et au retour au premier plan.
         */
        val memberNames: Map<String, String> = emptyMap(),
        /** 2026-11-06 (issue #76) — la fenêtre des destinataires ouverte, cf. [ouvrirDestinataires]. */
        val destinataires: DestinatairesUi? = null,
        val draftSeeded: Boolean = false,
        /**
         * 2026-12-23 — la conversation a été lue au moins une fois, hors Coffre. `conversation == null` APRÈS ça : elle a
         * disparu (son dernier message supprimé ici ou depuis la notification, réconciliation, fusion), et l'écran se
         * referme. [draftSeeded] ne convient pas : une saisie le pose avant la première lecture.
         */
        val conversationVue: Boolean = false,
        val hasContact: Boolean = false,
        val messageCount: Int = 0,
        /** Older messages exist beyond the loaded window. */
        val hasMoreMessages: Boolean = false,
        /** A "load older" request is in flight. */
        val isLoadingOlder: Boolean = false,
        /**
         * Reply targets that live OUTSIDE the loaded window, resolved on demand.
         *
         * Without this a reply quoting an old message would render as "message supprimé" as soon
         * as its target scrolled out of the window — telling the user their message is gone when
         * it is merely not loaded.
         */
        val quotedOutsideWindow: Map<Long, Message> = emptyMap(),
        val firstMessageAt: Long? = null,
        val lastMessageAt: Long? = null,
        val voice: VoiceState = VoiceState.Idle,
        val isSendingVoice: Boolean = false,
        /**
         * v1.26.1 (audit H7) — un envoi texte ou média est en cours.
         *
         * Le chemin VOCAL avait déjà son garde (`isSendingVoice`) et son bouton remplacé par un
         * indicateur de progression ; les chemins texte et média n'en avaient AUCUN, et le bouton
         * Envoyer n'avait pas de `enabled`. Or `sendSms.invoke` suspend plusieurs dizaines de
         * millisecondes (lecture de la liste noire, insertion dans `content://sms`, transaction
         * Room) et le brouillon n'est vidé qu'APRÈS le retour : un second appui dans cette
         * fenêtre partait avec le même corps et envoyait — et facturait — un deuxième SMS.
         */
        val isSending: Boolean = false,
        /**
         * 2026-12-06 — « Annuler l'envoi » : les secondes qui restent avant que l'envoi demandé ne parte, `null` hors
         * décompte. L'écran affiche alors le bandeau « Envoi dans N s · Annuler » et fige le composeur.
         */
        val envoiDans: Int? = null,
        /**
         * Non-null when the user tapped Send while [SendingSettings.confirmBeforeBroadcast] is on.
         * UI displays a confirm dialog with this body; [confirmPendingSend] / [cancelPendingSend]
         * resolves it.
         */
        val pendingSend: String? = null,
        /**
         * v1.28.3 (F30) — vrai quand l'utilisateur a tapé Envoyer avec des pièces jointes en
         * attente et que [SendingSettings.confirmBeforeBroadcast] est actif.
         *
         * Le réglage promettait de couvrir « tous les chemins d'envoi », et le commentaire de
         * `ThreadScreen` l'affirmait encore — mais le dialogue de confirmation des pièces
         * jointes avait été retiré en v1.3.4 au profit de la bande de staging. Or la bande
         * MONTRE ce qui est joint, elle ne demande pas s'il faut l'envoyer : l'envoi le plus
         * coûteux était devenu le seul à partir sans confirmation.
         */
        val pendingAttachmentSend: Boolean = false,
        /**
         * Active contextual-reply target (#8). Set by [startReply] when the user picks
         * "Répondre" from a bubble's overflow menu; the composer paints a cartouche with the
         * quoted excerpt and the next [send] call tags the outgoing row with this message's id.
         * Cleared by [cancelReply], by a successful send, or when the user switches threads.
         */
        val replyingTo: Message? = null,
        /**
         * v1.3.4 — pièces jointes stagées dans le composer (passé du dialog modal singleton
         * v1.2.1 à une liste affichée comme une bande horizontale au-dessus du champ texte).
         * L'utilisateur empile autant de PJ qu'il veut (cap par taille totale 280 KB,
         * pas par nombre), peut en retirer une via le X sur le chip, écrit éventuellement
         * du texte, puis tap Envoyer = un seul MMS multipart (texte + N PJ).
         *
         * État vide = `emptyList()`. Le composer reste fonctionnel pour les SMS texte purs.
         */
        val pendingAttachments: List<PendingAttachment> = emptyList(),
        /** Voice MMS staged for confirmation (toggle "Confirmer avant envoi" ON). */
        val pendingVoiceConfirm: Boolean = false,
        /**
         * v1.11.0 — Sujet 3 anti-smishing : toggle Settings exposé dans le state
         * pour gater l'application de [com.filestech.sms.domain.smishing.SmishingDetector]
         * sur les bulles entrantes côté [com.filestech.sms.ui.screens.thread.ThreadScreen].
         */
        val smishingDetectionEnabled: Boolean = true,
        /**
         * v1.11.0 audit P1 — verdicts smishing calculés côté ViewModel sur IO
         * dispatcher (ne plus bloquer le main thread dans `remember` côté
         * ThreadScreen). Clef = message.id, valeur = liste des raisons
         * détectées (vide si non-suspect ou sortant). Mis à jour quand
         * `messages` change ou que le toggle bascule.
         */
        val smishingVerdicts: Map<Long, List<com.filestech.sms.domain.smishing.SmishingReason>> = emptyMap(),
        /**
         * v1.12.0 — flag PanicDecoy pour gater l'overflow item "Déplacer
         * vers le coffre" / "Sortir du coffre". En decoy, l'option ne doit
         * pas apparaître (preserve l'illusion app SMS ordinaire).
         */
        val isPanicDecoy: Boolean = false,
        /**
         * 2026-11-10 (v1.30.1) — les SIM actives, par emplacement. Le choix de SIM ne s'affiche qu'à partir
         * de deux ; vide tant qu'elles ne sont pas lues, ou si la permission Téléphone est refusée.
         */
        val sims: List<com.filestech.sms.domain.model.SimActive> = emptyList(),
        /**
         * 2026-11-10 (v1.30.1) — la SIM par laquelle partira le prochain envoi de ce fil : celle qu'affiche le
         * composeur, et celle que reçoivent les cinq envois (texte, pièces jointes, vocal, programmé,
         * réaction). `null` avec moins de deux SIM : Android choisit, comme avant. Cf. [recalculerSim].
         */
        val simEnvoi: Int? = null,
        /**
         * 2026-11-14 — un envoi en MMS de groupe attend que l'utilisateur accepte d'écarter les membres bloqués,
         * cf. [EnvoiSansBloques]. Accepter VAUT confirmation : la confirmation d'envoi habituelle ne suit pas.
         */
        val envoiSansBloques: EnvoiSansBloques? = null,
        /**
         * 2026-12-01 — l'envoi en suspens reprend un code de vérification reçu il y a peu dans une autre conversation,
         * cf. [CodeRepris]. Accepter VAUT confirmation : la confirmation d'envoi habituelle ne suit pas.
         */
        val codeRepris: CodeRepris? = null,
        /**
         * 2026-12-01 — pour chaque SIM qui a reçu un message de ce fil (`null` = celle des SMS d'Android), est-elle
         * française ? Seule une SIM française joint le 33700 (cf. `Signalement33700`). Absente = pas encore lue.
         */
        val simFrancaise: Map<Int?, Boolean> = emptyMap(),
        /** 2026-12-01 — un signalement au 33700 part : le menu ne le relance pas une seconde fois. */
        val signalement33700EnVol: Boolean = false,
        /**
         * 2026-12-01 — dans le fil du 33700, les réponses prêtes du dernier signalement (numéro de l'expéditeur, date,
         * heure), `null` ailleurs, sans signalement, ou passé [Signalement33700.DUREE_DES_REPONSES_MS].
         */
        val reponses33700: com.filestech.sms.domain.smishing.Signalement33700.Reponses? = null,
        /**
         * 2026-12-01 — l'expéditeur est ABSENT des contacts, lus avec succès. Différent de `!hasContact` : contacts
         * illisibles (permission refusée), on ne sait pas, et l'avertissement « nouveau numéro » se tait.
         */
        val expediteurHorsContacts: Boolean = false,
        /**
         * 2026-12-01 — les messages reçus sous lesquels avertir de l'arnaque « j'ai changé de numéro », cf.
         * [com.filestech.sms.domain.smishing.NouveauNumero]. Vide quand la détection des arnaques est coupée.
         */
        val nouveauNumero: Set<Long> = emptySet(),
    )

    /** 2026-11-14 — le chemin d'envoi qu'une confirmation [EnvoiSansBloques] tient en suspens. */
    enum class SuiteEnvoi { TEXTE, PIECES_JOINTES, VOCAL, PROGRAMMATION }

    /**
     * 2026-11-14 (groupe de 56 sur le S24 de Patrice) — **prévenir avant qu'un MMS de groupe n'écarte un membre
     * bloqué.** Le message part alors aux seuls [servis], et dans la conversation de ces membres, pas dans celle-ci
     * (`EnvoiParDestinataire.enGroupe`) : Patrice a vu son groupe rester vide et un second apparaître, sans savoir
     * qu'un de ses contacts figurait dans la liste de blocage importée d'Android. Après l'envoi, l'écran ouvre la
     * conversation où le message est parti ([Event.OuvrirConversation]).
     *
     * @property bloques les membres écartés, par leur nom de contact ou, à défaut, leur numéro.
     * @property programmeA l'échéance d'un envoi programmé ([SuiteEnvoi.PROGRAMMATION]) : la règle s'y applique à
     *   l'heure dite, l'avertissement vient donc à la programmation (relecture Claude).
     */
    data class EnvoiSansBloques(
        val bloques: List<String>,
        val servis: Int,
        val suite: SuiteEnvoi,
        val programmeA: Long? = null,
    )

    /**
     * 2026-12-01 — **prévenir avant d'envoyer un code de vérification reçu ailleurs** (cf.
     * `system.notifications.CodeRecuAilleurs`) : « envoie-moi le code que tu viens de recevoir » est la demande de
     * l'escroc qui prend un compte. Le message ne part qu'après « Envoyer quand même ».
     *
     * @property expediteur qui a envoyé le code, tel que le dialogue le nomme : nom du contact, ou adresse (« WhatsApp »).
     * @property programmeA l'échéance d'un envoi programmé ([SuiteEnvoi.PROGRAMMATION]).
     */
    data class CodeRepris(
        val code: String,
        val expediteur: String,
        val suite: SuiteEnvoi,
        val programmeA: Long? = null,
    )

    /** Staged attachment awaiting user confirmation in the composer. */
    data class PendingAttachment(
        val file: java.io.File,
        val mimeType: String,
        val displayName: String,
        val sizeBytes: Long,
    )

    sealed interface Event {
        /**
         * v1.3.7 — `isError` distingue les confirmations positives (succès → snackbar slate-blue,
         * couleur de marque) des notifications d'échec (erreur → snackbar rouge `errorContainer`).
         * Default `false` pour ne casser aucun call site existant ; les sites _FAILED le passent
         * explicitement à `true`. Cf. [com.filestech.sms.ui.screens.thread.ThreadScreen] qui
         * traduit ce flag en `containerColor` via [androidx.compose.material3.SnackbarVisuals].
         */
        data class ShowSnackbar(val message: String, val isError: Boolean = false) : Event
        data class PdfReady(val uri: android.net.Uri, val pages: Int) : Event
        data class SendError(val error: AppError) : Event

        /**
         * v1.28.3 (F21) — l'envoi a abouti pour une partie seulement des destinataires.
         *
         * Distinct de [SendError], qui dit « rien n'est parti ». Ici quelque chose est parti, le
         * brouillon a donc été effacé à juste titre, et c'est précisément ce qui rendait le
         * silence trompeur : l'écran se comportait exactement comme après un envoi complet.
         *
         * [blocked] est compté à part de [failed] parce que ce n'est pas une panne : l'envoi a
         * été refusé par une règle que l'utilisateur a lui-même posée, et attendre « que ça
         * repasse » ne servirait à rien.
         */
        data class PartialSend(val sent: Int, val failed: Int, val blocked: Int) : Event

        /**
         * "Mettre à jour un contact" — ouvre l'éditeur système en mode `ACTION_INSERT_OR_EDIT`
         * (sélecteur : rattacher le numéro à un contact existant, ou en créer un).
         */
        data class OpenAddContact(val rawNumber: String) : Event

        /**
         * "Créer un contact" — ouvre l'éditeur système sur une fiche vierge pré-remplie
         * (`ACTION_INSERT`), sans passer par le sélecteur de contacts existants.
         */
        data class OpenCreateContact(val rawNumber: String) : Event

        /** Launch the system dialer pre-filled with the conversation's phone number. */
        data class OpenDialer(val rawNumber: String) : Event

        /**
         * v1.3.1 — premier envoi de réaction par SMS : la préférence est activée mais
         * l'utilisateur n'a pas encore validé le dialog de confirmation. [messageId] est
         * porté pour qu'au moment du confirm le caller puisse re-vérifier que la réaction
         * n'a pas été changée/retirée entre temps (anti-race F4 : sans messageId on
         * pourrait envoyer un emoji obsolète).
         *
         * 2026-12-24 (PR #164) — demandé aussi, « Ne plus demander » coché ou non, pour toute réaction qui prend plus
         * d'un SMS : [nombreDeSms] est ce qui partira.
         */
        data class RequestReactionConfirm(val messageId: Long, val emoji: String, val nombreDeSms: Int) : Event

        /**
         * 2026-11-14 — le message vient de partir dans une AUTRE conversation : celle des membres non bloqués d'un
         * groupe, cf. [EnvoiSansBloques]. L'écran la remplace par elle.
         */
        data class OuvrirConversation(val conversationId: Long) : Event

        /**
         * 2026-12-01 — ouvrir une autre conversation PAR-DESSUS celle-ci, qui reste derrière : le fil du 33700 après
         * un signalement. Retour ramène au SMS signalé, qu'on peut alors supprimer ou bloquer, comme le 33700 le
         * conseille.
         */
        data class OuvrirParDessus(val conversationId: Long) : Event
    }

    private val _state = MutableStateFlow(UiState())

    /**
     * Les adresses déjà passées par [resoudreNoms], trouvées ou non. Lue et écrite sur le fil principal.
     * Déclarée AVANT `init` : les collectes qu'il lance peuvent y écrire dès la construction.
     */
    private val nomsCherches = HashSet<String>()
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = oneShotEvents<Event>()
    val events: SharedFlow<Event> = _events.asEvents()

    private var recorderJob: Job? = null

    /**
     * 2026-11-14 — la vérification des membres bloqués d'un envoi est en cours (elle suspend). Posé et lu sur le fil
     * principal, de façon synchrone, par les gardes contre le double appui de [send] et [sendVoiceMms].
     */
    private var verificationAvantEnvoi = false

    /** 2026-11-14 — une programmation est en cours, cf. [scheduleSend]. Fil principal seulement. */
    private var programmationEnCours = false

    /**
     * v1.6.1 PERF-01 / v1.6.2 BUGFIX — snapshot chaud des AppSettings.
     *
     * **Bug v1.6.1** : la version précédente utilisait `stateIn(viewModelScope,
     * WhileSubscribed(5_000))` mais aucun consommateur ne collectait jamais la
     * StateFlow (lecture uniquement via `.value`). Sans collecteur actif, le flux
     * sous-jacent n'était jamais souscrit et `.value` retournait toujours la valeur
     * initiale `AppSettings()` — donc TOUS les réglages utilisateur étaient ignorés :
     * `confirmBeforeBroadcast`, `reactionConfirmDismissed`, `reactionEmojiOnly`,
     * `sendReactionsToRecipient`, etc. resteraient figés sur leurs valeurs DEFAULT.
     *
     * **Fix v1.6.2** : on lit directement `settings.state` (StateFlow `Eagerly`
     * hydratée par `appScope` côté [SettingsRepository]) — garantie d'être à jour
     * tout au long de la vie du processus, zero-I/O, sans race.
     */
    private val cachedSettings: StateFlow<AppSettings> get() = settings.state

    /**
     * 2026-11-10 (v1.30.1) — l'état sauvegardé de l'écran. La SIM choisie au composeur y vit : un ViewModel
     * survit à la rotation, pas à la mort du processus en arrière-plan, fréquente sur un téléphone d'entrée
     * de gamme. Sans lui, la SIM choisie redevenait en silence celle de l'historique au retour dans le fil
     * (relecture Gemini du 2026-11-10).
     */
    private val etatSauve: SavedStateHandle = savedStateHandle

    /** 2026-11-10 (v1.30.1) — la SIM choisie au composeur pendant cette visite ; `null` = pas de choix. */
    private var simChoisie: Int?
        get() = etatSauve[CLE_SIM_CHOISIE]
        set(valeur) {
            etatSauve[CLE_SIM_CHOISIE] = valeur
        }

    /** 2026-11-10 (v1.30.1) — la SIM SMS d'Android, lue avec la liste des SIM. */
    private var simAndroid: Int? = null

    /**
     * 2026-11-10 (v1.30.1) — recalcule [UiState.simEnvoi] : le choix fait au composeur s'il désigne encore une
     * SIM active, sinon la règle de [com.filestech.sms.domain.usecase.ChoixDeSim] (SIM du dernier message,
     * réglage, SIM d'Android, première SIM). Synchrone, sur le fil principal, comme toute écriture de
     * l'état : deux recalculs ne peuvent pas se croiser.
     */
    private fun recalculerSim() {
        _state.update { s ->
            val choisie = simChoisie?.takeIf { id -> s.sims.any { it.subId == id } }
            val sim = choisie ?: com.filestech.sms.domain.usecase.ChoixDeSim.pourConversation(
                actives = s.sims,
                historique = com.filestech.sms.domain.usecase.ChoixDeSim.historique(s.messages),
                reglage = cachedSettings.value.sending.defaultSubId,
                simAndroid = simAndroid,
            )
            if (sim == s.simEnvoi) s else s.copy(simEnvoi = sim)
        }
    }

    /** 2026-11-10 (v1.30.1) — la lecture des SIM lancée à l'ouverture du fil, cf. [simPourEnvoi]. */
    private var lectureSims: Job? = null

    /**
     * 2026-11-10 (v1.30.1) — la SIM du prochain envoi, une fois la liste des SIM lue. Un envoi fait dans les
     * millisecondes qui suivent l'ouverture du fil (depuis un partage, par exemple) partait sinon par le réglage
     * ou par Android, puis la pastille affichait une autre SIM (relecture Claude du 2026-11-10). L'attente est
     * bornée : une lecture qui gèle ne bloque pas l'envoi.
     */
    private suspend fun simPourEnvoi(): Int? {
        withTimeoutOrNull(ATTENTE_LECTURE_SIMS_MS) { lectureSims?.join() }
        return _state.value.simEnvoi
    }

    /** 2026-11-10 (v1.30.1) — l'utilisateur choisit la SIM d'envoi au composeur, pour cette visite du fil. */
    fun choisirSim(subId: Int) {
        if (_state.value.sims.none { it.subId == subId }) return
        simChoisie = subId
        recalculerSim()
    }

    /**
     * 2026-12-01 — le pays des SIM qui ont reçu les messages de ce fil, lu une fois par SIM et hors du fil principal.
     * Un message sans SIM connue ([simDuMessage] nulle) compte pour la SIM des SMS d'Android.
     */
    private fun lirePaysDesSims(messages: List<Message>) {
        val connues = _state.value.simFrancaise.keys
        val aLire = messages.asSequence().filter { it.isIncoming }.map(::simDuMessage).distinct()
            .filter { it !in connues }.toList()
        if (aLire.isEmpty()) return
        viewModelScope.launch {
            val lus = withContext(io) {
                aLire.associateWith { subId ->
                    val pays = com.filestech.sms.core.result.runCatchingCancellable { simsActives.paysDeLaSim(subId) }
                        .getOrNull()
                    com.filestech.sms.domain.smishing.Signalement33700.simFrancaise(pays)
                }
            }
            _state.update { it.copy(simFrancaise = it.simFrancaise + lus) }
        }
    }

    /**
     * 2026-12-01 — ce message peut-il être signalé au 33700 ? Cf. `Signalement33700.proposable`. Pas pendant qu'un
     * signalement part : le menu ne le propose pas une seconde fois.
     */
    fun signalableAu33700(message: Message, etat: UiState = _state.value): Boolean =
        !etat.signalement33700EnVol &&
            com.filestech.sms.domain.smishing.Signalement33700.proposable(
                message = message,
                simFrancaise = etat.simFrancaise[simDuMessage(message)] == true,
                // Conversation pas encore chargée : comptée au Coffre, donc rien n'est proposé (refus par défaut).
                auCoffre = etat.conversation?.inVault != false,
                sessionLeurre = etat.isPanicDecoy,
            )

    /**
     * 2026-12-01 — **signaler [message] au 33700**, après la confirmation de l'écran : son texte part au 33700 par la
     * SIM qui l'a reçu, le signalement en cours est retenu ([SignalementsAu33700]) et le fil du 33700 s'ouvre, avec
     * les réponses prêtes que le robot demandera. Rien ne part si le message n'est plus signalable (session leurre
     * engagée, conversation passée au Coffre entre-temps).
     */
    fun signalerAu33700(message: Message) {
        val etat = _state.value
        if (!signalableAu33700(message, etat)) return
        _state.update { it.copy(signalement33700EnVol = true) }
        viewModelScope.launch {
            try {
                // Non annulable, comme `doSend` (audit H8) : quitter l'écran pendant l'envoi ne doit pas laisser une
                // ligne « envoyée » chez le système et aucun SMS parti.
                val ouvrir = withContext(NonCancellable) { envoyerLeSignalement(message) }
                if (ouvrir == null) {
                    val texte = context.getString(com.filestech.sms.R.string.report_33700_failed)
                    _events.tryEmit(Event.ShowSnackbar(texte, isError = true))
                } else if (ouvrir != conversationId) {
                    _events.tryEmit(Event.OuvrirParDessus(ouvrir))
                }
            } finally {
                _state.update { it.copy(signalement33700EnVol = false) }
            }
        }
    }

    /**
     * Le SMS au 33700, puis le signalement retenu. @return la conversation du 33700 à ouvrir, `null` si rien n'est parti.
     *
     * - **Sans signature** : le robot attend le SMS signalé tel quel.
     * - **Par la SIM vérifiée** : celle qui a reçu le SMS ; sans SIM connue, celle des SMS d'Android — la même que
     *   lit `paysDeLaSim(null)`. Le réglage « SIM par défaut » de l'application n'y entre pas : il aurait pu désigner une
     *   SIM étrangère, que le signalement n'a pas vérifiée.
     */
    private suspend fun envoyerLeSignalement(message: Message): Long? {
        val numero = com.filestech.sms.domain.model.PhoneAddress.of(
            com.filestech.sms.domain.smishing.Signalement33700.NUMERO,
        )
        val sim = simDuMessage(message) ?: withContext(io) {
            com.filestech.sms.core.result.runCatchingCancellable { simsActives.simSmsDAndroid() }.getOrNull()
        }
        val issue = envoyer(recipients = listOf(numero), body = message.body, subId = sim, appendSignature = false)
        val envoi = (issue as? Outcome.Success)?.value?.dispatched?.firstOrNull() ?: return null
        signalements33700.commencer(message.address, message.date, System.currentTimeMillis(), envoi)
        return (repo.findOrCreate(listOf(numero)) as? Outcome.Success)?.value?.id
    }

    /**
     * 2026-12-05 (audit avant la 1.33.0) — la SIM qui a reçu [message], `null` si elle est inconnue, -1
     * (`INVALID_SUBSCRIPTION_ID`, surtout après une restauration) compris, comme `IncomingSubId` et `FamilleVerizon`.
     * Le pays vérifié et la SIM qui envoie le signalement en viennent tous deux : lu tel quel, -1 faisait juger le pays
     * sur la SIM par défaut d'Android en voix ou en données, alors que l'envoi partait par la SIM des SMS.
     */
    private fun simDuMessage(message: Message): Int? =
        message.subId?.takeIf { it != android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID }

    /** 2026-12-01 — la conversation est-elle celle du 33700 (une seule adresse, le numéro court) ? */
    private fun estLeFilDu33700(conversation: com.filestech.sms.domain.model.Conversation?): Boolean =
        conversation?.addresses?.singleOrNull()
            ?.let { com.filestech.sms.domain.smishing.Signalement33700.estLe33700(it.raw) } == true

    /** 2026-12-01 — une réponse prête au 33700 va dans le champ de saisie ; l'utilisateur l'envoie lui-même. */
    fun utiliserReponse33700(texte: String) = updateDraft(texte)

    /** 2026-12-01 — « Terminé » : les réponses prêtes ne sont plus proposées. */
    fun terminerSignalement33700() = signalements33700.terminer()

    /**
     * v1.11.0 audit P1 — recompute smishing verdicts sur IO dispatcher. Le
     * calcul des regex + Levenshtein peut prendre 3-15 ms par message sur
     * low-end ; sur thread 200 messages cela bloquerait le main thread
     * pendant 600 ms à 3 s en première composition. Ici on calcule sur IO,
     * on émet une seule fois le Map résultant — la recomposition Compose
     * sur changement de StateFlow ne fait que lire un Map (O(1) par bulle).
     *
     * Optimisation cache : les verdicts déjà calculés sont gardés par message
     * et par type d'expéditeur, négatifs compris (`cacheDesVerdicts`) ; seuls
     * les nouveaux messages, ou un expéditeur devenu contact, sont recalculés :
     * le coût reste O(delta).
     */
    // v1.11.0 audit SEC-V6 — job courant annulé avant re-lancement pour
    // éviter qu'un toggle rapide ON→OFF→ON ne produise deux compute IO
    // concurrents avec un snapshot stale → Map smishingVerdicts incohérent.
    private var smishingJob: Job? = null

    /**
     * 2026-12-01 — ce dont dépendent les verdicts : les messages, et ceux de leurs expéditeurs qui sont des contacts.
     * Depuis que l'expéditeur entre dans la décision (`Expediteur`), un verdict change quand le nom d'un expéditeur
     * arrive, ou quand il devient contact ou cesse de l'être ([relireContact]).
     */
    private data class EntreesVerdicts(
        val messages: List<Message>,
        /** Les adresses trouvées dans les contacts ([UiState.memberNames]), à deux comme en groupe. */
        val contacts: Set<String>,
    )

    private fun UiState.entreesVerdicts() = EntreesVerdicts(messages = messages, contacts = memberNames.keys)

    /** Les entrées du dernier calcul lancé ; fil principal seulement (tous les appelants y sont). */
    private var entreesVerdictsLancees: EntreesVerdicts? = null

    /**
     * Les verdicts déjà calculés, par message ET par type d'expéditeur : le texte d'un SMS ne change pas, ce que l'on
     * sait de son expéditeur si. Garde le coût O(delta) de l'audit P1, négatifs compris.
     */
    private val cacheDesVerdicts = java.util.concurrent.ConcurrentHashMap<
        Pair<Long, com.filestech.sms.domain.smishing.Expediteur>,
        List<com.filestech.sms.domain.smishing.SmishingReason>,
        >()

    /**
     * Qui envoie [msg]. Il est un contact quand SON adresse a été trouvée dans les contacts : la recherche qui nomme sa
     * bulle ([UiState.memberNames], par adresse brute de message, relue à l'ouverture et au retour au premier plan),
     * dans une conversation à deux comme dans un groupe. Le type de la conversation n'y entre pas : l'ordre d'arrivée
     * de la conversation, des messages et des contacts ne peut donc pas prêter à un membre le contact d'un autre.
     */
    private fun expediteurDe(msg: Message, entrees: EntreesVerdicts) =
        com.filestech.sms.domain.smishing.Expediteur.de(msg.address, estUnContact = msg.address in entrees.contacts)

    /**
     * Relance le calcul des verdicts si l'une de ses entrées a changé (la désactivation du réglage oublie les dernières
     * entrées : sa réactivation recalcule donc toujours). Le résultat n'est écrit que si les entrées n'ont pas changé
     * pendant le calcul et que la détection est toujours active (même garde que [recalculerNouveauNumero]). Un calcul
     * annulé s'arrête au message suivant (`ensureActive`) : sans point de suspension, il irait au bout malgré `cancel()`.
     */
    private fun recomputeSmishingVerdicts() {
        val etat = _state.value
        if (!etat.smishingDetectionEnabled) return
        val entrees = etat.entreesVerdicts()
        if (entrees == entreesVerdictsLancees) return
        entreesVerdictsLancees = entrees
        smishingJob?.cancel()
        smishingJob = viewModelScope.launch(io) {
            val verdicts = entrees.messages.asSequence()
                .filter { it.isIncoming && it.body.isNotBlank() }
                .associate { msg ->
                    ensureActive()
                    val expediteur = expediteurDe(msg, entrees)
                    msg.id to cacheDesVerdicts.getOrPut(msg.id to expediteur) {
                        com.filestech.sms.domain.smishing.SmishingDetector
                            .analyze(msg.body, expediteur = expediteur)
                            .takeIf { it.shouldWarn }
                            ?.reasons
                            ?: emptyList()
                    }
                }
                .filterValues { it.isNotEmpty() } // ne stocke que les positifs
            _state.update {
                if (it.smishingDetectionEnabled && it.entreesVerdicts() == entrees) it.copy(smishingVerdicts = verdicts) else it
            }
        }
    }

    /** 2026-12-01 — ce dont dépend [UiState.nouveauNumero], et rien d'autre : une frappe dans le brouillon n'y change rien. */
    private data class EntreesNouveauNumero(
        val actif: Boolean,
        val messages: List<Message>,
        /** Conversation pas encore chargée : traitée en groupe, donc muette. */
        val groupe: Boolean,
        val horsContacts: Boolean,
        val debutDuFil: Long?,
        /** Le plus ancien message est reçu ET c'est le premier du fil (toute la conversation tient dans la fenêtre). */
        val ouverteParLExpediteur: Boolean,
    )

    private fun UiState.entreesNouveauNumero() = EntreesNouveauNumero(
        actif = smishingDetectionEnabled,
        messages = messages,
        groupe = conversation?.isGroup != false,
        horsContacts = expediteurHorsContacts,
        debutDuFil = firstMessageAt,
        ouverteParLExpediteur = !hasMoreMessages && messages.minByOrNull { it.date }?.isIncoming == true,
    )

    private var nouveauNumeroJob: Job? = null

    /** Les entrées du dernier calcul lancé ; lues et écrites sur le fil principal seulement (tous les appelants y sont). */
    private var entreesCalculees: EntreesNouveauNumero? = null

    /**
     * 2026-12-01 — recalcule [UiState.nouveauNumero] quand une de ses entrées change : messages, début du fil,
     * conversation (groupe ou non), contact de l'expéditeur, réglage. Sur IO, comme [recomputeSmishingVerdicts]. Les
     * conditions bon marché passent avant les expressions régulières : dans la conversation d'un contact, aucune n'est
     * évaluée.
     *
     * Le résultat n'est écrit que si les entrées n'ont pas changé pendant le calcul (relecture du 2026-12-01) : un
     * calcul sans point de suspension va au bout malgré `cancel()`, et son résultat périmé écraserait celui du suivant.
     */
    private fun recalculerNouveauNumero() {
        val entrees = _state.value.entreesNouveauNumero()
        if (entrees == entreesCalculees) return
        entreesCalculees = entrees
        nouveauNumeroJob?.cancel()
        nouveauNumeroJob = viewModelScope.launch(io) {
            val ids = if (!entrees.actif) {
                emptySet()
            } else {
                entrees.messages.asSequence()
                    .filter { msg ->
                        com.filestech.sms.domain.smishing.NouveauNumero.avertir(
                            message = msg,
                            groupe = entrees.groupe,
                            expediteurHorsContacts = entrees.horsContacts,
                            debutDuFil = entrees.debutDuFil,
                            ouverteParLExpediteur = entrees.ouverteParLExpediteur,
                        )
                    }
                    .map { it.id }
                    .toSet()
            }
            _state.update { if (it.entreesNouveauNumero() == entrees) it.copy(nouveauNumero = ids) else it }
        }
    }

    /**
     * 2026-12-01 — relit le contact de l'expéditeur au retour au premier plan (`ThreadScreen`, `ON_RESUME`). Le conseil
     * du bandeau « nouveau numéro » mène à l'application Contacts (« Ajouter aux contacts ») ; sans cette relecture, le
     * numéro enregistré restait « absent des contacts », et la réponse « introuvable » en cache le gardait ainsi jusqu'à
     * la mort du processus.
     *
     * Relit aussi le nom de chaque expéditeur et de chaque membre ([relireNoms]) : qu'il soit un contact décide de ce
     * que comptent ses promotions (`Expediteur`), dans un groupe comme à deux.
     */
    fun relireContact() {
        if (contactLu) relecturesDuContact.update { it + 1 }
        relireNoms()
        rafraichirTitre()
    }

    /**
     * 2026-12-06 (courriel de Nicole) — le titre d'un groupe (les noms de ses membres) suit les contacts enregistrés
     * depuis sa création : à l'ouverture, et au retour au premier plan, comme les noms des bulles ([relireNoms]).
     * Avant, les bulles nommaient les membres ajoutés aux contacts et le titre gardait leurs numéros.
     */
    private fun rafraichirTitre() {
        viewModelScope.launch {
            com.filestech.sms.core.result.runCatchingCancellable { repo.rafraichirTitresDeGroupe(conversationId) }
            // 2026-12-12 (courriel de Jovanna) — le nom d'un contact renommé, pour qui revient de l'application Contacts
            // directement dans la conversation ; une seule lecture si aucun contact n'a changé. APRÈS le titre du groupe
            // ouvert (relecture du 2026-12-12) : celui-ci oublie déjà ses membres, et n'attend pas un passage sur toutes
            // les conversations.
            com.filestech.sms.core.result.runCatchingCancellable { repo.rafraichirNomsDesContacts() }
        }
    }

    private val relecturesDuContact = MutableStateFlow(0)

    /**
     * 2026-12-06 — l'écran de la conversation est sous les yeux de l'utilisateur (cf. [onVisibilityChanged]).
     * 2026-12-09 — un flux, déclaré avant `init` : la lecture à l'écran ([LectureALEcran]) le suit.
     */
    private val ecranVisible = MutableStateFlow(true)

    /** Une première recherche a abouti : avant, relire ne servirait à rien. */
    private var contactLu = false

    init {
        rafraichirTitre()
        // v1.12.0 — propage `isPanicDecoy` dans le state pour gater
        // l'overflow item "Déplacer vers le coffre" côté UI.
        viewModelScope.launch {
            appLock.state.collect { lockState ->
                val inDecoy = lockState is com.filestech.sms.security.AppLockManager.LockState.PanicDecoy
                if (_state.value.isPanicDecoy != inDecoy) {
                    _state.update { it.copy(isPanicDecoy = inDecoy) }
                }
            }
        }

        // v1.11.0 — Sujet 3 anti-smishing : propage le toggle Settings + RE-
        // CALCULE les verdicts pour les messages quand toggle bascule. Une
        // seule collect sur `settings.state` (hot StateFlow Eagerly), zéro
        // coût supplémentaire en lecture.
        viewModelScope.launch {
            settings.state.collect { snapshot ->
                val enabled = snapshot.security.smishingDetectionEnabled
                _state.update { it.copy(smishingDetectionEnabled = enabled) }
                // 2026-11-10 (v1.30.1) — la « SIM d'envoi par défaut » peut avoir changé.
                recalculerSim()
                // Audit P1 : recompute sur IO lorsque le toggle change.
                if (enabled) {
                    recomputeSmishingVerdicts()
                } else {
                    entreesVerdictsLancees = null
                    smishingJob?.cancel()
                    _state.update { it.copy(smishingVerdicts = emptyMap()) }
                }
                recalculerNouveauNumero()
            }
        }


        // Audit Q3: ONE observation of the conversation row (seeds the draft on first emission
        // only — subsequent emissions don't overwrite what the user is typing).
        // v1.6.1 (audit PERF-02) — la lookup contact est séparée et déclenchée UNIQUEMENT
        // quand le numéro du destinataire change. Avant : chaque frappe clavier mettait à
        // jour le champ `draft` de la conversation → l'`onEach` se redéclenchait → query
        // ContentProvider Contacts sur chaque frappe (jusqu'à 30 ms par lookup en cache miss).
        val convFlow = repo.observeOne(conversationId)
        convFlow.onEach { conv ->
            _state.update { st ->
                // v1.6.1 (audit QUAL-06) — `conv?.draft.orEmpty()` au lieu de
                // `conv!!.draft.orEmpty()`. Si `seededDraft = true` alors `conv.draft`
                // est non-vide donc `conv != null` ; mais le compilateur ne capture pas
                // l'invariante à travers deux variables séparées. `?.` produit le même
                // résultat ("" si null) sans risque NPE si un refactor casse l'invariante.
                val seededDraft = !st.draftSeeded && !conv?.draft.isNullOrEmpty()
                val draft = if (seededDraft) conv?.draft.orEmpty() else st.draft
                st.copy(
                    conversation = conv,
                    draft = draft,
                    segments = if (seededDraft) segCounter.count(draft) else st.segments,
                    draftSeeded = st.draftSeeded || conv != null,
                    // Hors Coffre seulement : une conversation du Coffre devient `null` quand il se referme (chemin de
                    // `vaultHidden`) ou en session leurre, où rien ne doit naviguer (cf. `observeVaultHidden`).
                    conversationVue = st.conversationVue || (conv != null && !conv.inVault),
                )
            }
            // 2026-11-06 (issue #76) — la fenêtre des détails d'un groupe nomme ses membres.
            if (conv?.isGroup == true) resoudreNoms(conv.addresses.map { it.raw })
            // 2026-12-01 — un fil à deux devenu groupe (ou chargé après ses messages) change l'avertissement. Une
            // frappe dans le brouillon, qui fait aussi émettre la conversation, ne relance rien (entrées identiques).
            recalculerNouveauNumero()
        }.launchIn(viewModelScope)
        convFlow
            .map { conv -> conv?.addresses?.firstOrNull()?.raw }
            .distinctUntilChanged()
            // 2026-12-01 — et à chaque retour au premier plan, cf. [relireContact].
            .combine(relecturesDuContact) { numero, relecture -> numero to relecture }
            .onEach { (firstNumber, _) ->
                // v1.28.13 (MR F-Droid !38458) — sans `READ_CONTACTS`, la recherche lève
                // `SecurityException` ; non rattrapée dans `viewModelScope`, ouvrir n'importe quelle
                // conversation faisait planter l'app (jumeau de `ComposeViewModel.chargerContacts`).
                // « Contact introuvable » est le bon repli ICI : il ne fait que proposer « Ajouter
                // aux contacts », que l'appli Contacts du système traite sans notre permission.
                //
                // 2026-12-01 — une seule recherche pour les deux usages : « Ajouter aux contacts » (`hasContact`) et
                // l'avertissement « nouveau numéro », qui exige d'avoir LU les contacts (`expediteurHorsContacts`).
                // Relue dans le fournisseur à l'ouverture comme au retour : le cache des contacts vit autant que le
                // processus et rien ne l'invalide (un contact supprimé fil fermé y restait « contact »).
                val recherche = firstNumber?.let { numero ->
                    com.filestech.sms.core.result.runCatchingCancellable {
                        contactRepo.oublier(numero)
                        contactRepo.lookupByPhone(numero)
                    }
                }
                val has = recherche?.getOrNull() != null
                val horsContacts = recherche?.isSuccess == true && recherche.getOrNull() == null
                _state.update { it.copy(hasContact = has, expediteurHorsContacts = horsContacts) }
                contactLu = contactLu || recherche != null
                recalculerNouveauNumero()
            }
            .launchIn(viewModelScope)

        // 2026-12-09 — ce que l'écran montre est lu : à l'ouverture, à chaque retour sous les yeux, et pour chaque message
        // arrivé pendant que le fil est affiché (cf. [LectureALEcran]). Remplace les deux marquages de l'ouverture
        // (première émission des messages, `onConversationOpened`), qui laissaient non lu tout ce qui arrivait ensuite.
        val lectureALEcran = LectureALEcran()
        combine(
            ecranVisible,
            appLock.state.map { appLock.isOpenForUi(it) }.distinctUntilChanged(),
            _state.map { it.conversation?.unreadCount ?: 0 }.distinctUntilChanged(),
        ) { visible, appOuverte, nonLus -> lectureALEcran.decider(visible, appOuverte, nonLus) }
            .onEach { marquage ->
                if (marquage == null) return@onEach
                runCatchingCancellable {
                    markRead.invoke(
                        conversationId,
                        retirerNotifications = marquage == LectureALEcran.Marquage.AVEC_NOTIFICATIONS,
                    )
                }.onFailure { timber.log.Timber.w(it, "Lecture a l'ecran : conversation non marquee lue") }
            }
            .launchIn(viewModelScope)

        // v1.24.0 (finding A) — fenêtre bornée au lieu du fil entier. Les statistiques
        // (`messageCount`, `firstMessageAt`, `lastMessageAt`) viennent d'un agrégat SQL sur TOUT
        // le fil, jamais de la fenêtre : le panneau d'infos décrit la conversation, pas la tranche
        // chargée en mémoire.
        repo.observeMessagesWindow(conversationId, windowLimit).onEach { window ->
            val msgs = window.messages
            resoudreNomsDesExpediteurs(msgs)
            _state.update {
                it.copy(
                    isLoading = false,
                    messages = msgs,
                    hasMoreMessages = window.hasMore,
                    // Seule l'émission qui porte la fenêtre élargie clôt le chargement : un SMS
                    // arrivant entre le tap et cette émission rouvrirait sinon la garde de
                    // `loadOlder`, et un second tap sauterait deux pages d'un coup.
                    isLoadingOlder = window.hasMore && msgs.size < windowLimit.value,
                    messageCount = window.totalCount,
                    firstMessageAt = window.firstMessageAt,
                    lastMessageAt = window.lastMessageAt,
                )
            }
            // 2026-11-10 (v1.30.1) — un message reçu sur l'autre SIM change la SIM de réponse, sauf si une SIM a
            // été choisie au composeur pendant la visite : ce choix l'emporte.
            recalculerSim()
            // 2026-12-01 — le pays des SIM qui ont reçu ces messages, pour le signalement au 33700.
            lirePaysDesSims(msgs)
            // v1.11.0 audit P1 — recompute les verdicts smishing sur IO
            // dispatcher quand la liste de messages change (ajout, suppression,
            // edit). Seuls les messages reçus sans verdict en cache pour leur
            // type d'expéditeur sont analysés → coût O(delta) en pratique.
            recomputeSmishingVerdicts()
            recalculerNouveauNumero()
        }.launchIn(viewModelScope)

        // 2026-11-10 (v1.30.1) — les SIM, lues une fois par visite et hors du fil principal (appel binder).
        // Une SIM retirée pendant la visite est rattrapée à l'envoi (`SimDEnvoi`).
        lectureSims = viewModelScope.launch {
            val (sims, android) = withContext(io) {
                com.filestech.sms.core.result
                    .runCatchingCancellable { simsActives.lister() to simsActives.simSmsDAndroid() }
                    .getOrDefault(emptyList<com.filestech.sms.domain.model.SimActive>() to null)
            }
            simAndroid = android
            _state.update { it.copy(sims = sims) }
            recalculerSim()
        }

        // 2026-12-01 — dans le fil du 33700, les réponses prêtes du signalement en cours.
        // Jamais en session leurre : l'expéditeur signalé n'a pas à y apparaître. Plus du tout si le SMS de signalement
        // a échoué (refus du réseau, arrivé après l'envoi : une bulle rouge dans ce fil) — les réponses n'auraient
        // aucune question à suivre ; un nouvel essai réussi les fait revenir.
        kotlinx.coroutines.flow.combine(
            convFlow,
            signalements33700.enCours,
            appLock.state,
            _state.map { it.messages }.distinctUntilChanged(),
        ) { conv, enCours, verrou, messages ->
            val leurre = verrou is com.filestech.sms.security.AppLockManager.LockState.PanicDecoy
            val echoue = enCours?.idDuSignalement
                ?.let { id -> messages.firstOrNull { it.id == id }?.status == Message.Status.FAILED } == true
            enCours?.takeIf {
                estLeFilDu33700(conv) && !leurre && !echoue && System.currentTimeMillis() - it.signaleA <
                    com.filestech.sms.domain.smishing.Signalement33700.DUREE_DES_REPONSES_MS
            }?.let {
                com.filestech.sms.domain.smishing.Signalement33700.reponses(
                    it.adresse,
                    it.dateReception,
                    java.util.TimeZone.getDefault(),
                )
            }
        }.onEach { reponses -> _state.update { it.copy(reponses33700 = reponses) } }
            .launchIn(viewModelScope)

        // Best-effort: drop yesterday's orphan recordings from the cache on screen open.
        voiceRecorder.pruneOld()
    }

    /**
     * v1.28.3 (F22) — numéro de révision du brouillon, incrémenté à chaque frappe.
     *
     * Un envoi n'est pas instantané : `SendSmsUseCase` écrit côté système, miroite en Room puis
     * appelle `SmsManager`, et le champ de saisie reste actif pendant tout ce temps (seul le
     * bouton d'envoi est gardé par `isSending`). L'utilisateur peut donc commencer un NOUVEAU
     * message avant que le précédent ne se conclue — d'autant plus sur le chemin MMS, où le
     * commentaire M2 ci-dessous chiffre lui-même la fenêtre à 1-5 s.
     *
     * On efface donc le brouillon seulement si personne n'y a touché depuis le dispatch. Cf.
     * [effacerBrouillonSiIntact]. Une révision plutôt qu'une comparaison de texte : ce qu'on
     * veut savoir est « l'utilisateur a-t-il repris la main ? », pas « le texte se trouve-t-il
     * être le même ? ».
     */
    private var draftRevision = 0L

    fun updateDraft(text: String) {
        draftRevision++
        _state.update { it.copy(draft = text, segments = segCounter.count(text), draftSeeded = true) }
        viewModelScope.launch { repo.setDraft(conversationId, text.ifBlank { null }) }
    }

    /**
     * v1.28.3 (F22) — efface le brouillon UNIQUEMENT s'il est encore celui qui a été envoyé.
     *
     * Le chemin des pièces jointes prenait déjà cette précaution pour elles (« filter, not
     * wipe », audit M2 v1.3.4) — mais la même mise à jour écrivait `draft = ""` sans condition,
     * juste à côté. Le texte n'avait pas eu le traitement que la pièce jointe avait reçu, et un
     * message commencé pendant l'envoi précédent disparaissait, de l'écran ET de la base.
     */
    private suspend fun effacerBrouillonSiIntact(revisionEnvoyee: Long) {
        if (draftRevision != revisionEnvoyee) return
        _state.update { it.copy(draft = "", segments = segCounter.count("")) }
        repo.setDraft(conversationId, null)
    }

    /**
     * 2026-12-06 — le décompte « Annuler l'envoi » en cours, `null` hors décompte. [annulerEnvoi] le termine par
     * `false` (rien ne part), [envoyerSansAttendre] par `true` (l'envoi part tout de suite).
     */
    private var finDuDecompte: CompletableDeferred<Boolean>? = null

    /**
     * 2026-12-06 — les pièces jointes d'un envoi commencé (décompte compris) : ni [onCleared] ni la croix de leur
     * puce ne suppriment leur fichier avant la fin de l'envoi, qui le lit. Quitter la conversation juste après
     * « Envoyer » effaçait ainsi les fichiers d'un MMS en partance ; le décompte aurait rendu ce cas ordinaire.
     */
    private var piecesEnVol: Set<PendingAttachment> = emptySet()

    /**
     * 2026-12-06 — avec le réglage « Annuler l'envoi », laisse [DELAI_ANNULATION_S] secondes pour renoncer ; `true` si
     * l'envoi doit partir. Sans le réglage, `true` tout de suite.
     *
     * Appelée DANS le bloc `NonCancellable` de chaque envoi, juste avant lui : la fermeture de l'écran n'annule
     * jamais un envoi demandé (audit H8), elle le fait partir tout de suite ([envoyerSansAttendre]). Seul « Annuler »
     * le retient, et rien n'est alors encore écrit : ni message, ni brouillon effacé, ni pièce jointe consommée. Les
     * alertes d'urgence, l'appel de sécurité, les réponses depuis la notification et les envois programmés ne passent
     * pas par cet écran : ils ne sont jamais retardés.
     */
    private suspend fun laisserLeTempsDAnnuler(): Boolean {
        // 2026-12-06 (relecture GPT) — l'écran caché entre l'appui et ce point (lectures de la liste de blocage, des
        // réglages…) : [envoyerSansAttendre] n'a trouvé aucun décompte à lâcher, et celui-ci tournerait sans personne.
        if (!cachedSettings.value.sending.undoSend || !ecranVisible.value) return true
        val fin = CompletableDeferred<Boolean>()
        finDuDecompte = fin
        try {
            for (reste in DELAI_ANNULATION_S downTo 1) {
                _state.update { it.copy(envoiDans = reste) }
                when (withTimeoutOrNull(SECONDE_MS) { fin.await() }) {
                    false -> {
                        val texte = context.getString(com.filestech.sms.R.string.thread_undo_send_cancelled)
                        _events.tryEmit(Event.ShowSnackbar(texte))
                        return false
                    }
                    true -> return true
                    null -> Unit
                }
            }
            return true
        } finally {
            finDuDecompte = null
            _state.update { it.copy(envoiDans = null) }
        }
    }

    /** 2026-12-06 — « Annuler » du bandeau d'envoi : l'envoi en attente ne part pas. Sans effet hors décompte. */
    fun annulerEnvoi() {
        finDuDecompte?.complete(false)
    }

    /**
     * 2026-12-06 — l'écran n'est plus sous les yeux de l'utilisateur (conversation quittée, application en
     * arrière-plan, écran éteint) : « Annuler » n'est plus atteignable, l'envoi en décompte part tout de suite. Attendre
     * ne servirait à rien, et exposerait ses pièces jointes à la purge des brouillons qui suit le passage en
     * arrière-plan quand un verrou est armé (`AutoLockObserver`). Sans effet hors décompte.
     */
    fun envoyerSansAttendre() {
        finDuDecompte?.complete(true)
    }

    /** 2026-12-06 — les réponses rapides proposées au composeur : celles de l'utilisateur, ou celles de l'application. */
    val reponsesRapides: StateFlow<List<String>> = settings.state
        .map { phrasesDeReponse(context, it.sending.quickReplies) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /**
     * 2026-12-06 — une réponse rapide choisie au composeur : elle remplit un champ vide, ou s'ajoute au texte
     * commencé ; elle ne part pas d'elle-même. Rien pendant le décompte « Annuler l'envoi » : le composeur est figé.
     */
    fun insererReponseRapide(phrase: String) {
        if (_state.value.envoiDans != null) return
        val actuel = _state.value.draft
        updateDraft(if (actuel.isBlank()) phrase else actuel.trimEnd() + " " + phrase)
    }

    fun send() {
        val body = _state.value.draft.trim()
        val hasAttachments = _state.value.pendingAttachments.isNotEmpty()
        // v1.3.4 — 3 chemins :
        //   (a) PJ stagées + texte optionnel → 1 MMS multipart via dispatchPendingAttachments
        //   (b) texte seul → flow SMS classique (avec confirm dialog si broadcast multi-dest)
        //   (c) rien → no-op
        if (!hasAttachments && body.isEmpty()) return
        // v1.26.1 (audit H7) — garde en vol, calqué sur celui du chemin vocal. Sans lui, un
        // double appui rapide produisait deux SMS (ou deux MMS) réellement envoyés et facturés.
        // 2026-11-14 (relecture Claude) — et pendant la vérification des membres bloqués, qui SUSPEND (réglages, liste
        // de blocage) avant que `isSending` ne soit posé : sans ce second verrou, posé ici même, de façon synchrone, un
        // double appui dans un groupe envoyait deux MMS.
        // 2026-12-06 — ni pendant le décompte d'un autre envoi (le vocal a son propre `isSendingVoice`).
        if (_state.value.isSending || verificationAvantEnvoi || _state.value.envoiDans != null) return
        verificationAvantEnvoi = true
        viewModelScope.launch {
            // 2026-11-14 — un membre bloqué serait écarté du MMS de groupe : prévenir d'abord.
            // 2026-12-01 — et avant lui, un code de vérification reçu ailleurs que le texte reprendrait.
            val suite = if (hasAttachments) SuiteEnvoi.PIECES_JOINTES else SuiteEnvoi.TEXTE
            val attendre = try {
                demanderSiCodeRepris(body, suite) || demanderSiBloques(suite)
            } finally {
                verificationAvantEnvoi = false
            }
            if (attendre) return@launch
            // v1.28.3 (F30) — la confirmation se lit AVANT de router, pour les deux chemins.
            //
            // Le réglage s'appelle `confirmBeforeBroadcast` en interne mais s'affiche
            // « Confirmer avant l'envoi » (`settings_confirm_broadcast`), il vaut `true` par
            // défaut, et le texte comme le vocal le respectent. Le média, lui, sortait de la
            // fonction avant même que le réglage soit lu : l'envoi le plus coûteux et le plus
            // difficile à rattraper était le seul à partir sans être confirmé.
            val confirm = cachedSettings.value.sending.confirmBeforeBroadcast
            if (hasAttachments) {
                if (confirm) {
                    _state.update { it.copy(pendingAttachmentSend = true) }
                } else {
                    dispatchPendingAttachments()
                }
                return@launch
            }
            if (confirm) {
                _state.update { it.copy(pendingSend = body) }
            } else {
                doSend(body)
            }
        }
    }

    /**
     * v1.28.3 (F30) — l'utilisateur accepte l'envoi des pièces jointes en attente.
     *
     * Jumeau de [confirmPendingSend] pour le chemin média. L'instantané confirmé est la liste
     * `pendingAttachments` telle qu'elle est au moment du dispatch, que
     * [dispatchPendingAttachments] capture déjà (audit M2 v1.3.4).
     */
    fun confirmPendingAttachmentSend() {
        _state.update { it.copy(pendingAttachmentSend = false) }
        if (_state.value.isSending) return
        viewModelScope.launch { dispatchPendingAttachments() }
    }

    /** v1.28.3 (F30) — l'utilisateur refuse : rien ne part, les pièces jointes restent stagées. */
    fun cancelPendingAttachmentSend() {
        _state.update { it.copy(pendingAttachmentSend = false) }
    }

    /** Called from the UI when the user accepts the "Send this message?" confirmation. */
    fun confirmPendingSend() {
        val body = _state.value.pendingSend ?: return
        _state.update { it.copy(pendingSend = null) }
        viewModelScope.launch { doSend(body) }
    }

    /** Dismisses the pending-send confirmation without sending. */
    fun cancelPendingSend() {
        _state.update { it.copy(pendingSend = null) }
    }

    /**
     * 2026-11-14 — ouvre la confirmation [EnvoiSansBloques] si le prochain envoi, en MMS de groupe, écarterait des
     * membres bloqués ; `true` si l'envoi doit attendre la réponse. Une lecture impossible de la liste de blocage ne
     * retient pas l'envoi : celui-ci appliquera lui-même la règle, comme avant.
     */
    private suspend fun demanderSiBloques(suite: SuiteEnvoi, programmeA: Long? = null): Boolean {
        val conv = _state.value.conversation ?: return false
        val ecartes = runCatchingCancellable { envoyer.membresEcartesDuGroupe(conv.addresses) }
            .onFailure { timber.log.Timber.w(it, "membres bloques du groupe illisibles") }
            .getOrNull()
            .orEmpty()
        if (ecartes.isEmpty()) return false
        val noms = ecartes.map { a -> _state.value.memberNames[a.raw] ?: a.raw }
        _state.update {
            it.copy(envoiSansBloques = EnvoiSansBloques(noms, conv.addresses.size - ecartes.size, suite, programmeA))
        }
        return true
    }

    /**
     * 2026-11-14 — l'utilisateur accepte d'envoyer sans les membres bloqués : l'envoi suspendu part, et lui seul pourra
     * suivre son message dans une autre conversation (`apresAvertissement`, cf. [suivreSiAilleurs]).
     */
    fun confirmerEnvoiSansBloques() {
        val attente = _state.value.envoiSansBloques ?: return
        _state.update { it.copy(envoiSansBloques = null) }
        viewModelScope.launch {
            when (attente.suite) {
                SuiteEnvoi.TEXTE -> {
                    val body = _state.value.draft.trim()
                    if (body.isNotEmpty() && !_state.value.isSending) doSend(body, apresAvertissement = true)
                }
                SuiteEnvoi.PIECES_JOINTES ->
                    if (!_state.value.isSending) dispatchPendingAttachments(apresAvertissement = true)
                SuiteEnvoi.VOCAL -> if (!_state.value.isSendingVoice) doSendVoice(apresAvertissement = true)
                // Un envoi programmé part plus tard, d'un autre écran : rien à suivre ici.
                SuiteEnvoi.PROGRAMMATION -> attente.programmeA?.let { programmer(it) }
            }
        }
    }

    /** 2026-11-14 — l'utilisateur renonce : rien ne part, brouillon, pièces jointes et enregistrement restent. */
    fun annulerEnvoiSansBloques() {
        _state.update { it.copy(envoiSansBloques = null) }
    }

    /**
     * 2026-12-01 — ouvre l'avertissement [CodeRepris] si [texte] reprend un code de vérification reçu il y a peu dans
     * une autre conversation ; `true` si l'envoi doit attendre la réponse. Même réglage que la détection des arnaques.
     * Une lecture impossible ne retient pas l'envoi : le garde-fou n'empêche jamais d'écrire.
     */
    private suspend fun demanderSiCodeRepris(texte: String, suite: SuiteEnvoi, programmeA: Long? = null): Boolean {
        if (!_state.value.smishingDetectionEnabled || texte.isBlank()) return false
        val repris = runCatchingCancellable {
            com.filestech.sms.system.notifications.CodeRecuAilleurs
                .chercher(messagesRecus, texte, conversationId, System.currentTimeMillis(), calcul = io)
        }
            .onFailure { timber.log.Timber.w(it, "codes recus illisibles") }
            .getOrNull()
            ?: return false
        _state.update {
            it.copy(codeRepris = CodeRepris(repris.code, nomAAfficher(repris.expediteur), suite, programmeA))
        }
        return true
    }

    /**
     * 2026-12-01 — qui a envoyé le code, tel que le dialogue le nomme : le nom du contact pour un numéro ordinaire,
     * sinon l'adresse (« WhatsApp », « 38000 »). Sans caractères invisibles ni de sens (relecture sécurité : un
     * expéditeur forgé à l'U+202E retournerait la phrase du dialogue).
     */
    private suspend fun nomAAfficher(adresse: String): String {
        val nom = if (com.filestech.sms.domain.smishing.NouveauNumero.estUnNumeroDeTelephone(adresse)) {
            runCatchingCancellable { contactRepo.lookupByPhone(adresse)?.displayName }.getOrNull()
        } else {
            null
        }
        return (nom?.takeIf { it.isNotBlank() } ?: adresse).stripInvisibleChars()
    }

    /**
     * 2026-12-01 — « Envoyer quand même » : l'envoi suspendu reprend où il en était. Les membres bloqués d'un MMS de
     * groupe se disent encore (une autre question) ; la confirmation d'envoi habituelle, elle, ne suit pas.
     */
    fun confirmerCodeRepris() {
        val attente = _state.value.codeRepris ?: return
        _state.update { it.copy(codeRepris = null) }
        viewModelScope.launch {
            if (demanderSiBloques(attente.suite, attente.programmeA)) return@launch
            when (attente.suite) {
                SuiteEnvoi.TEXTE -> {
                    val body = _state.value.draft.trim()
                    if (body.isNotEmpty() && !_state.value.isSending) doSend(body)
                }
                SuiteEnvoi.PIECES_JOINTES -> if (!_state.value.isSending) dispatchPendingAttachments()
                // Un vocal ne porte pas de texte : il n'est jamais suspendu ici.
                SuiteEnvoi.VOCAL -> Unit
                SuiteEnvoi.PROGRAMMATION -> attente.programmeA?.let { programmer(it) }
            }
        }
    }

    /** 2026-12-01 — « Annuler » (le focus du dialogue) : rien ne part, le brouillon et les pièces jointes restent. */
    fun annulerCodeRepris() {
        _state.update { it.copy(codeRepris = null) }
    }

    /**
     * 2026-11-14 — un MMS de groupe dont des membres bloqués ont été écartés est rangé dans la conversation des
     * autres : si ce n'est pas celle-ci, l'écran l'ouvre. `true` si c'est le cas — le bandeau d'envoi partiel est
     * alors inutile, la confirmation [EnvoiSansBloques] ayant déjà tout dit.
     *
     * Seulement [apresAvertissement] (relecture Claude) : sans fenêtre acceptée, rien n'a été dit. En SMS par
     * destinataire, par exemple, le message rendu est celui d'un destinataire, rangé dans SA conversation
     * individuelle : l'écran y serait parti à tort, en taisant le bandeau. Sans avertissement, le bandeau parle.
     */
    private suspend fun suivreSiAilleurs(rapport: SendReport, apresAvertissement: Boolean): Boolean {
        if (!apresAvertissement || rapport.blocked.isEmpty()) return false
        val id = rapport.dispatched.singleOrNull() ?: return false
        val ailleurs = runCatchingCancellable { repo.findMessageById(id)?.conversationId }.getOrNull()
        if (ailleurs == null || ailleurs == conversationId) return false
        _events.tryEmit(Event.OuvrirConversation(ailleurs))
        return true
    }

    /**
     * v1.15.1 — Programme l'envoi du draft courant pour une date/heure future. Le draft est
     * vidé après scheduling réussi (cohérent avec le comportement `send()` standard) ; l'user
     * peut consulter / annuler depuis Settings → Messages programmés.
     *
     * Le draft est validé non-vide ET la date est validée future côté Use Case. En cas d'échec,
     * un Event.ShowSnackbar(isError=true) est émis vers la View.
     */
    fun scheduleSend(epochMillis: Long) {
        // 2026-12-06 (audit avant la 1.34.0) — pendant le décompte « Annuler l'envoi » ou un envoi en cours, le
        // brouillon est encore là : il n'est effacé qu'une fois parti. Le programmer aussi le ferait recevoir deux
        // fois, et `programmer` retirerait du composeur les pièces jointes que l'envoi lit encore. Même garde que
        // `send()` ; l'écran grise déjà « Programmer » dans ces deux cas.
        if (_state.value.envoiDans != null || _state.value.isSending) return
        val body = _state.value.draft.trim()
        // v1.28.3 (F29) — un MMS programmé sans légende est LÉGITIME, et trois couches sur
        // quatre le savaient déjà.
        //
        // L'écran active « Programmer » dès qu'il y a du texte OU une pièce jointe
        // (`onScheduleSend` dans `ThreadScreen`), `ScheduledMessageRepositoryImpl` applique exactement la
        // même règle, et `ScheduleMessageUseCase` ne contrôle pas le corps du tout. Seul ce
        // garde-ci exigeait encore du texte — vestige d'un planificateur qui ne savait envoyer
        // que du texte, comme le dit le commentaire du repository. L'utilisateur qui joignait une
        // photo sans légende parcourait donc le sélecteur de date PUIS celui d'heure avant de se
        // voir refuser « Écrivez un message avant de programmer ».
        if (body.isEmpty() && _state.value.pendingAttachments.isEmpty()) {
            _events.tryEmit(Event.ShowSnackbar(
                context.getString(com.filestech.sms.R.string.thread_schedule_empty_body),
                isError = true,
            ))
            return
        }
        if (epochMillis <= System.currentTimeMillis()) {
            _events.tryEmit(Event.ShowSnackbar(
                context.getString(com.filestech.sms.R.string.thread_schedule_invalid_past),
                isError = true,
            ))
            return
        }
        // 2026-11-14 (seconde relecture GPT) — un double appui programmait deux fois le même message. Le verrou est
        // posé ici, de façon synchrone, et tenu jusqu'à la fin de la programmation.
        if (programmationEnCours) return
        programmationEnCours = true
        viewModelScope.launch {
            try {
                // 2026-11-14 (relecture Claude) — à l'heure dite, un MMS de groupe écartera les membres bloqués et
                // partira dans une autre conversation, sans personne devant l'écran : on le dit maintenant.
                // 2026-12-01 — de même pour un code de vérification reçu ailleurs : à l'heure dite, personne ne lira.
                if (demanderSiCodeRepris(body, SuiteEnvoi.PROGRAMMATION, programmeA = epochMillis)) return@launch
                if (demanderSiBloques(SuiteEnvoi.PROGRAMMATION, programmeA = epochMillis)) return@launch
                programmer(epochMillis)
            } finally {
                programmationEnCours = false
            }
        }
    }

    /** La programmation elle-même, après les vérifications de [scheduleSend] (et, s'il y a lieu, l'avertissement). */
    private suspend fun programmer(epochMillis: Long) {
        // 2026-11-14 (seconde relecture Claude) — l'échéance a pu passer pendant que l'avertissement restait ouvert :
        // même refus qu'à la saisie, plutôt qu'un envoi immédiat que personne n'a confirmé comme tel.
        if (epochMillis <= System.currentTimeMillis()) {
            _events.tryEmit(Event.ShowSnackbar(
                context.getString(com.filestech.sms.R.string.thread_schedule_invalid_past),
                isError = true,
            ))
            return
        }
        val body = _state.value.draft.trim()
        val conv = _state.value.conversation
        // Les destinataires sont ceux de la conversation courante (cohérent avec sendSms).
        // `conv.addresses` est la liste normalisée. Si conv est null (cas extrême : avant
        // hydratation), on bail proprement.
        val recipients = conv?.addresses ?: emptyList()
        if (recipients.isEmpty()) {
            _events.tryEmit(Event.ShowSnackbar(
                context.getString(com.filestech.sms.R.string.thread_schedule_failed),
                isError = true,
            ))
            return
        }
        // 2026-11-10 (v1.30.1) — la SIM qu'affiche le composeur ; `null` (une seule SIM) laisse l'envoi
        // programmé retomber, à l'heure dite, sur le réglage puis sur Android (`SimDEnvoi`).
        val effectiveSubId = simPourEnvoi()
        // v1.26.0 — les pieces jointes en attente partent AVEC l'envoi programme.
        //
        // Elles etaient purement ignorees : on pouvait joindre une photo, programmer, et
        // seul le texte partait a l'heure dite — la photo restant dans le composeur, ce qui
        // laissait croire qu'elle suivrait. `ScheduleMessageUseCase` les rend durables avant
        // d'enregistrer, sans quoi le fichier aurait disparu bien avant l'echeance.
        val pending = _state.value.pendingAttachments
        val payloads = pending.map { p ->
            SendMediaMmsUseCase.AttachmentPayload(file = p.file, mimeType = p.mimeType)
        }
        val revisionEnvoyee = draftRevision
        val r = scheduleMessage(
            conversationId = conversationId,
            addresses = recipients,
            body = body,
            whenEpochMillis = epochMillis,
            subId = effectiveSubId,
            attachments = payloads,
        )
        when (r) {
            is com.filestech.sms.core.result.Outcome.Success -> {
                // Vide le draft ET les pieces jointes retenues : elles appartiennent
                // desormais a l'envoi programme. Les laisser dans le composeur ferait croire
                // qu'elles sont encore a envoyer, et un envoi immediat les expedierait une
                // seconde fois.
                _state.update { it.copy(pendingAttachments = it.pendingAttachments - pending.toSet()) }
                // v1.28.3 (F22) — même garde que sur les deux chemins d'envoi : la fenêtre
                // est plus étroite ici (aucune attente radio), mais le motif est le même et
                // il ne doit pas rester un chemin qui efface sans regarder.
                effacerBrouillonSiIntact(revisionEnvoyee)
                _events.tryEmit(Event.ShowSnackbar(
                    context.getString(com.filestech.sms.R.string.thread_schedule_success),
                ))
            }
            is com.filestech.sms.core.result.Outcome.Failure -> {
                _events.tryEmit(Event.ShowSnackbar(
                    context.getString(com.filestech.sms.R.string.thread_schedule_failed),
                    isError = true,
                ))
            }
        }
    }

    private suspend fun doSend(body: String, apresAvertissement: Boolean = false) {
        val conv = _state.value.conversation ?: return
        val replyTargetId = _state.value.replyingTo?.id
        // v1.28.3 (F22) — capturée AVANT l'envoi : c'est elle qui dira, au retour, si le
        // brouillon affiché est encore celui qu'on vient d'expédier.
        val revisionEnvoyee = draftRevision
        _state.update { it.copy(isSending = true) }
        try {
            // v1.26.1 (audit H8) — l'envoi ne doit PLUS pouvoir être annulé à mi-parcours.
            //
            // `SendSmsUseCase` enchaîne, par destinataire : insertion dans `content://sms`
            // (suspend), miroir Room (`withContext(io)` + transaction, suspend), puis l'appel
            // NON suspend à `SmsManager`. `withContext` est un point d'annulation à l'entrée ET
            // à la sortie : si l'utilisateur tapait « Envoyer » puis revenait en arrière — geste
            // que l'écran encourage, il masque le clavier juste après — `onCleared()` annulait
            // `viewModelScope` et la troisième étape n'était JAMAIS exécutée. Résultat : une
            // ligne « envoyée » visible dans les autres applications SMS, une ligne `PENDING`
            // chez nous, et AUCUN SMS parti — que le chien de garde basculait en échec quinze
            // minutes plus tard, sans cause visible.
            val res = withContext(NonCancellable) {
                // 2026-12-06 — le décompte « Annuler l'envoi » vit ici, avec l'envoi qu'il précède.
                if (!laisserLeTempsDAnnuler()) return@withContext null
                // v1.28.4 — le routeur decide : MMS de groupe si le reglage est actif et que
                // la conversation est un groupe, SMS sinon (cf. [EnvoyerMessageUseCase]).
                // 2026-11-10 (v1.30.1) — par la SIM qu'affiche le composeur.
                // 2026-12-01 — sans signature dans le fil du 33700 : son robot attend un numéro, une date ou une
                // heure seuls (cf. `Signalement33700`).
                envoyer.invoke(
                    conv.addresses,
                    body,
                    subId = simPourEnvoi(),
                    replyToMessageId = replyTargetId,
                    appendSignature = !estLeFilDu33700(conv),
                ).also { r ->
                    // 2026-12-06 — le brouillon s'efface ici, à l'abri de la fermeture de l'écran : à la sortie de ce
                    // bloc, une conversation quittée entre-temps lève l'annulation, et le texte déjà envoyé restait
                    // enregistré comme brouillon, prêt à repartir à la prochaine ouverture.
                    if (r is Outcome.Success) effacerBrouillonSiIntact(revisionEnvoyee)
                }
            } ?: return
            when (res) {
                is Outcome.Success -> {
                    // La cible de réponse, elle, se referme toujours : elle appartient au
                    // message qui vient de partir, pas à celui que l'utilisateur commence.
                    _state.update { it.copy(replyingTo = null) }
                    // v1.28.3 (F21) — un envoi PARTIEL ne peut plus passer pour un envoi réussi.
                    //
                    // `Outcome.Success` était rendu dès qu'UN destinataire avait été remis à la
                    // pile. Sur un envoi à plusieurs, le brouillon s'effaçait et l'écran ne
                    // disait rien — alors que les bulles en échec, SMS n'ayant pas de vrai
                    // groupe, vivent chacune dans la conversation individuelle de son
                    // destinataire, c'est-à-dire là où l'expéditeur n'allait pas regarder.
                    val rapport = res.value
                    // 2026-11-14 — `servis` : des personnes ; et un message parti ailleurs y est suivi.
                    if (!suivreSiAilleurs(rapport, apresAvertissement) && !rapport.isComplete) {
                        _events.tryEmit(
                            Event.PartialSend(
                                sent = rapport.servis,
                                failed = rapport.failed.size,
                                blocked = rapport.blocked.size,
                            ),
                        )
                    }
                }
                is Outcome.Failure -> _events.tryEmit(Event.SendError(res.error))
            }
        } finally {
            _state.update { it.copy(isSending = false) }
        }
    }

    /**
     * Arms a contextual reply (#8). The picked message stays visible above the composer until
     * the user sends or cancels. Calling twice with different targets overwrites the previous
     * target — there is no "stack of replies", at most one is pending at any time.
     */
    fun startReply(message: Message) {
        _state.update { it.copy(replyingTo = message) }
    }

    /** Drops the pending reply target without sending. Idempotent. */
    fun cancelReply() {
        if (_state.value.replyingTo == null) return
        _state.update { it.copy(replyingTo = null) }
    }

    /**
     * v1.3.0 — pose / change / retire la réaction emoji locale d'un message. Le badge sur la
     * bulle se met à jour automatiquement via le Flow d'observation de la conversation.
     *
     * v1.3.1 — si la préférence [com.filestech.sms.domain.settings.SendingSettings
     * .sendReactionsToRecipient] est activée, une réaction posée ([SetReactionResult.First]) ou
     * changée ([SetReactionResult.Changed]) part au correspondant par SMS, au format choisi.
     * Au tout premier envoi (jamais validé), un dialog de confirmation s'affiche via
     * [Event.RequestReactionConfirm] ; l'envoi réel a lieu seulement après [confirmReactionSend].
     * Une fois la case "Ne plus demander" cochée, les envois d'UN SMS partent sans demander ; ceux
     * qui en prennent plusieurs (le format Tapback cite le message entier) demandent toujours.
     *
     * Retirer une réaction ([SetReactionResult.Removed]) n'envoie rien.
     */
    fun setReaction(messageId: Long, emoji: String?) {
        viewModelScope.launch {
            val result = runCatching { repo.setReaction(messageId, emoji) }
                .onFailure { timber.log.Timber.w(it, "setReaction(%d, %s) failed", messageId, emoji) }
                .getOrNull() ?: return@launch

            // v1.4.1 — dispatch SMS on BOTH First (null → emoji) AND Changed (A → B)
            // transitions. The v1.3.1 silence-on-Changed rule was too defensive : users
            // legitimately switch their mind ("oh wait, 👍 fits better than ❤️") and
            // expect the correspondent to see the update too. Removed (emoji → null)
            // stays local-only — Apple/Google Tapback has no "remove" wire format we
            // could encode in a one-segment UCS-2 SMS.
            //
            // [SetReactionResult.Changed] does not carry the messageId (the sealed type
            // is shared across the repo layer), so we close over the [messageId] /
            // [emoji] parameters from the enclosing call — both are still in scope and
            // describe the exact state the repo just committed.
            val targetMessageId: Long
            val targetEmoji: String
            // v1.6.0 (audit Q3) — `when` exhaustif sur sealed : pas de branche `else`
            // pour qu'une future variante du sealed interface fasse échouer la compilation
            // ici plutôt que d'être avalée silencieusement.
            when (result) {
                is SetReactionResult.First -> {
                    targetMessageId = result.messageId
                    targetEmoji = result.emoji
                }
                is SetReactionResult.Changed -> {
                    targetMessageId = messageId
                    targetEmoji = result.to
                }
                SetReactionResult.Removed -> return@launch
                SetReactionResult.Noop -> return@launch
            }

            // v1.3.1 audit P1 — tout le bloc post-dispatch est wrappé : un crash DataStore
            // (CorruptionException, IOException disque plein) ne doit pas remonter au
            // ViewModelScope (= crash process). Log + return safe.
            runCatching {
                // v1.3.1 audit F1/F2 — defense-in-depth : le UseCase refuse déjà les
                // messages outgoing et cible le sender unique, mais on garde un guard ici
                // pour ne MÊME PAS afficher le dialog confirm sur un cas invalide. Le repo
                // a déjà mis à jour la colonne reaction_emoji ; on ne touche pas au badge
                // local (cohérent avec la sémantique "réaction locale toujours possible").
                val targetMessage = repo.findMessageById(targetMessageId)
                if (targetMessage == null || targetMessage.isOutgoing) return@runCatching

                // v1.6.2 — lecture FRAÎCHE via `settings.flow.first()` au lieu de
                // `cachedSettings.value`. Le hot StateFlow Eagerly de v1.6.1 (PERF-11)
                // a un délai de propagation : si l'utilisateur réagit deux fois en
                // < 100 ms, la seconde lecture du flag `reactionConfirmDismissed` peut
                // encore retourner l'ancienne valeur `false` (le write async du
                // settings.update dans confirmReactionSend n'a pas encore atteint
                // le StateFlow), ce qui rouvre le dialog malgré la case "Ne plus
                // demander" cochée. Coût : ~5-10 ms par tap réaction (action humaine
                // lente, négligeable). Les 4 autres sites PERF-01 (envoi SMS/MMS hot
                // path) restent en `cachedSettings.value` car ils n'ont pas de write
                // précédent à attendre.
                val sending = settings.flow.first().sending
                if (!sending.sendReactionsToRecipient) return@runCatching

                // v1.4.1 — the confirmation dialog is only triggered on First (so the
                // user gets to opt-in to "send my reactions" the very first time). For
                // Changed, we assume the user has already validated the wire pattern
                // and dispatch silently.
                val isFirstEver = result is SetReactionResult.First
                // 2026-12-24 (PR #164) — l'accord donné une fois vaut pour UN SMS. Au-delà, on redemande, chiffre à l'appui.
                val nombreDeSms = sendReaction.texte(targetMessageId, targetEmoji, sending.reactionFormat)
                    ?.let { segCounter.count(it).segmentCount } ?: 1
                if (nombreDeSms <= 1 && (sending.reactionConfirmDismissed || !isFirstEver)) {
                    dispatchReactionSms(targetMessageId, targetEmoji, sending.reactionFormat)
                } else {
                    _events.tryEmit(Event.RequestReactionConfirm(targetMessageId, targetEmoji, nombreDeSms))
                }
            }.onFailure {
                timber.log.Timber.w(it, "setReaction post-emit failed for %d", targetMessageId)
            }
        }
    }

    /**
     * v1.3.1 — appelé par le dialog de confirmation du premier envoi. Re-vérifie que
     * l'état du message correspond toujours à l'emoji proposé (anti-race F4 : entre
     * l'ouverture du dialog et le confirm, l'utilisateur a pu changer/retirer la
     * réaction) avant de déclencher l'envoi SMS.
     *
     * Sémantique :
     *   - Si l'emoji actuel du message n'est plus [emoji] → abort silencieux (le badge
     *     local reflète déjà la nouvelle valeur, l'envoi n'aurait plus de sens).
     *   - Si [neverAskAgain] est `true` → on persiste la préférence AVANT l'envoi pour
     *     qu'elle prenne effet même si l'envoi échoue (retry ultérieur silencieux).
     *   - L'envoi est délégué à [dispatchReactionSms].
     */
    fun confirmReactionSend(messageId: Long, emoji: String, neverAskAgain: Boolean) {
        viewModelScope.launch {
            runCatching {
                // Anti-race F4 : si le user a changé/retiré la réaction depuis l'ouverture
                // du dialog, on n'envoie rien (et on ne persiste pas non plus la pref).
                val current = repo.findMessageById(messageId)
                if (current == null || current.reactionEmoji != emoji) {
                    timber.log.Timber.d("confirmReactionSend: state drifted, abort send")
                    return@runCatching
                }
                // X3 audit v1.3.1 — on persiste `reactionConfirmDismissed = true` UNIQUEMENT
                // après une dispatch SENT effective. Persister avant l'envoi (comportement
                // initial) avait un bug subtil : si `dispatchReactionSms` échouait toujours
                // (par exemple : NotDefaultSmsApp, blocklist, sender alphanumérique), la
                // préférence était persistée → tous les envois futurs étaient silencieusement
                // skip sans que l'utilisateur ait jamais validé qu'un SMS partait. Idem si
                // dédup-skippé : l'utilisateur n'a pas vu l'envoi réel, donc on garde le
                // dialog pour la prochaine fois. Seul un Sent confirme le contrat user.
                //
                // v1.3.6 audit P1 — lit le snapshot sending une seule fois et passe
                // au dispatcher (au lieu d'un second `cachedSettings.value` dans le
                // dispatcher lui-même → 2 lectures DataStore par envoi).
                // v1.6.1 audit PERF-01 — lecture synchrone zéro-I/O via cachedSettings.
                // v1.8.0 (bug 5 fix) — passe désormais le `ReactionFormat` (3 options)
                // au lieu du boolean `reactionEmojiOnly` (legacy 2 options).
                val reactionFormat = cachedSettings.value.sending.reactionFormat
                val outcome = dispatchReactionSms(messageId, emoji, reactionFormat)
                if (outcome == DispatchOutcome.Sent && neverAskAgain) {
                    settings.update {
                        it.copy(sending = it.sending.copy(reactionConfirmDismissed = true))
                    }
                }
            }.onFailure { timber.log.Timber.w(it, "confirmReactionSend failed for %d", messageId) }
        }
    }

    /**
     * v1.3.1 — chemin commun d'envoi SMS d'une réaction. Centralisé pour éviter la
     * duplication entre le chemin "silencieux" (case cochée) et le chemin "post-confirm".
     * Propage les erreurs via [Event.SendError] (snack utilisateur), comme tout autre
     * envoi. La cible (sender unique du message) est résolue dans [SendReactionUseCase].
     *
     * **Dedup X2 (audit v1.3.1)** : un utilisateur qui hésite peut générer la séquence
     * `null → ❤️ → null → ❤️ → …`, chaque pose étant un `SetReactionResult.First` (donc
     * éligible à l'envoi). Sans garde, c'est 1 SMS facturé par cycle. On stocke en RAM
     * (session, pas DataStore — c'est une protection contre les rafales, pas un cache
     * d'état long terme) la dernière dispatch par messageId et on skip si < 60 secondes.
     *
     * Retourne :
     *   - [DispatchOutcome.DedupSkipped] : dans la fenêtre, rien tenté
     *   - [DispatchOutcome.Sent] : le use case a renvoyé [Outcome.Success]
     *   - [DispatchOutcome.Failed] : tentative effectuée mais échouée (snack émis)
     *
     * @param format v1.8.0 (bug 5 fix) — passé par le caller qui a déjà lu le snapshot
     *   `sending` une fois ; évite une 2e lecture DataStore par envoi de réaction.
     *   Voir [com.filestech.sms.domain.model.ReactionFormat] pour les 3 options
     *   (READABLE_FR par défaut, TAPBACK_EN pour compat iPhone, EMOJI_ONLY minimal).
     */
    private suspend fun dispatchReactionSms(
        messageId: Long,
        emoji: String,
        format: com.filestech.sms.domain.model.ReactionFormat,
    ): DispatchOutcome {
        val now = System.currentTimeMillis()
        // v1.3.5 G7 audit fix — purge opportuniste des entries expirées AVANT lecture
        // (la map croîtrait sinon linéairement avec le nb de messages réagis pendant
        // la vie du ViewModel). Coût O(N) acceptable car N est borné par la fenêtre
        // de dedup et l'activité utilisateur (typiquement < 50 entries).
        recentlySentReactionFor.entries.removeAll { now - it.value.timestamp > REACTION_DEDUP_WINDOW_MS }
        // v1.4.1 — dedup ne s'applique QU'AU MÊME emoji. Si l'utilisateur change
        // (❤️ → 👍), la réaction part même si on est dans la fenêtre 60s — sinon le
        // destinataire reste bloqué sur la 1ʳᵉ réaction et ne voit jamais le changement.
        val last = recentlySentReactionFor[messageId]
        if (last != null && last.emoji == emoji && now - last.timestamp < REACTION_DEDUP_WINDOW_MS) {
            timber.log.Timber.d("dispatchReactionSms: dedup re-send on %d within %ds", messageId, REACTION_DEDUP_WINDOW_MS / 1000)
            return DispatchOutcome.DedupSkipped
        }
        recentlySentReactionFor[messageId] = ReactionDispatch(emoji = emoji, timestamp = now)
        // 2026-11-10 (v1.30.1) — la réaction part par la SIM du fil, comme une réponse : depuis l'autre SIM, elle
        // viendrait d'un numéro que le correspondant ne relie pas à cette conversation.
        return when (val res = sendReaction(messageId, emoji, format, subId = simPourEnvoi())) {
            is Outcome.Success -> DispatchOutcome.Sent
            is Outcome.Failure -> {
                _events.tryEmit(Event.SendError(res.error))
                DispatchOutcome.Failed
            }
        }
    }

    /** v1.3.1 — résultat triadique de [dispatchReactionSms] (audit X2 + X3). */
    private enum class DispatchOutcome { Sent, Failed, DedupSkipped }

    /**
     * v1.4.1 — `(emoji, timestamp)` tuple. Track emoji in addition to time so the dedup
     * only fires on **same emoji + within 60s** — a legitimate change of heart
     * (❤️ → 👍) bypasses the window and reaches the correspondent.
     */
    private data class ReactionDispatch(val emoji: String, val timestamp: Long)

    /**
     * X2 — dedup en mémoire des envois récents de réactions. Clé = messageId, valeur =
     * dernier `(emoji, epoch ms)` dispatché. RAM seulement (perdu au kill process) —
     * voulu : c'est une protection courte fenêtre contre les rafales de taps sur
     * **le même emoji**, pas un journal pérenne.
     */
    private val recentlySentReactionFor = mutableMapOf<Long, ReactionDispatch>()

    /**
     * Receives an attachment URI from [com.filestech.sms.ui.components.AttachmentPickerSheet]
     * (#2) and dispatches it as a multipart MMS via [SendMediaMmsUseCase].
     *
     * v1.2.1 — the URI is read through `ContentResolver`, copied into a private cache file
     * (`cache/media_outgoing/`) so the system content URI is no longer needed past the call,
     * then handed to the use case. The use case caps payload at 300 KB total (Free MMSC is
     * the tightest French carrier).
     *
     * Photo / Video / Contact card / arbitrary file are all routed through the same path; the
     * MIME type is detected from the content resolver, with a fallback per [kind] for cases
     * where the system doesn't expose it.
     */
    fun onAttachmentPicked(
        uri: android.net.Uri,
        kind: com.filestech.sms.ui.components.AttachmentKind,
    ) = joindre(uri, kind, fichierDePriseDeVue = null)

    /**
     * 2026-12-09 (1.34.0, courriel de Jim) — **prendre une photo depuis l'application.**
     *
     * C'est l'application appareil photo d'Android qui prend la photo (`ACTION_IMAGE_CAPTURE`) : SMS Tech ne déclare
     * pas la permission `CAMERA` et ne touche jamais à la caméra. L'appareil photo écrit dans un fichier que nous lui
     * confions par le FileProvider, dans `cache/media_outgoing/`, là où attendent déjà les pièces choisies : la photo
     * suit donc leurs règles (purgée en bloc quand un verrou mord, par âge sinon, cf. `AutoLockObserver`), et elle
     * n'entre pas dans la galerie du téléphone.
     *
     * Le fichier est retenu ICI, et non relu depuis l'URI au retour : seule cette prise de vue peut être supprimée par
     * [onPriseDeVueTerminee], jamais un fichier venu d'un sélecteur. Si le processus meurt pendant la prise de vue, ce
     * souvenir disparaît avec lui, le résultat est ignoré et le fichier part avec la purge.
     *
     * @return l'URI à donner à l'appareil photo, ou `null` si le fichier n'a pas pu être préparé.
     */
    fun preparerPriseDeVue(): android.net.Uri? = runCatching {
        priseDeVue?.delete()
        val dossier = java.io.File(context.cacheDir, "media_outgoing").apply { mkdirs() }
        val horodatage = java.time.LocalDateTime.now()
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", java.util.Locale.ROOT))
        val fichier = java.io.File(dossier, "IMG_$horodatage.jpg")
        priseDeVue = fichier
        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fichier)
    }.onFailure {
        timber.log.Timber.w(it, "Camera capture file could not be prepared")
        priseDeVue = null
        _events.tryEmit(Event.ShowSnackbar(snackAttachCopyFailed(), isError = true))
    }.getOrNull()

    /**
     * 2026-12-09 — retour de l'appareil photo : la photo rejoint le message comme une photo choisie (réduite au
     * plafond MMS, redressée), puis le fichier de la prise de vue est supprimé. Abandonnée, elle est supprimée tout
     * de suite.
     */
    fun onPriseDeVueTerminee(reussie: Boolean) {
        val fichier = priseDeVue ?: return
        priseDeVue = null
        if (!reussie) {
            viewModelScope.launch(io) { runCatching { fichier.delete() } }
            return
        }
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fichier)
        }.getOrNull()
        if (uri == null) {
            viewModelScope.launch(io) { runCatching { fichier.delete() } }
            _events.tryEmit(Event.ShowSnackbar(snackAttachCopyFailed(), isError = true))
            return
        }
        joindre(uri, com.filestech.sms.ui.components.AttachmentKind.CAMERA, fichier)
    }

    /** 2026-12-09 — aucune application ne sait prendre une photo (rare : profil restreint, caméra désactivée). */
    fun onAppareilPhotoIntrouvable() {
        onPriseDeVueTerminee(reussie = false)
        _events.tryEmit(Event.ShowSnackbar(context.getString(com.filestech.sms.R.string.snack_thread_no_camera)))
    }

    /** 2026-12-09 — le fichier que l'appareil photo est en train d'écrire, cf. [preparerPriseDeVue]. */
    private var priseDeVue: java.io.File? = null

    /**
     * @param fichierDePriseDeVue le fichier écrit par l'appareil photo, supprimé une fois copié ; `null` pour une
     *   pièce venue d'un sélecteur, qui n'est jamais supprimée.
     */
    private fun joindre(
        uri: android.net.Uri,
        kind: com.filestech.sms.ui.components.AttachmentKind,
        fichierDePriseDeVue: java.io.File?,
    ) {
        if (_state.value.conversation == null) {
            fichierDePriseDeVue?.let { p -> viewModelScope.launch(io) { runCatching { p.delete() } } }
            return
        }
        viewModelScope.launch {
            val cr = context.contentResolver
            // v1.28.3 (audit global, X-02 — mesure sur le S9) — un CONTACT n'est pas un fichier.
            //
            // Le selecteur rend l'URI d'une fiche, dont `openInputStream` ne lit rien et dont
            // `getType` repond `vnd.android.cursor.item/contact` : la copie echouait a tous les
            // coups, et joindre un contact n'a jamais fonctionne. La carte de visite se lit a
            // une autre adresse — cf. [ContactCardSource]. Une fiche illisible garde le message
            // d'echec, qui devient vrai.
            val carte = if (kind == com.filestech.sms.ui.components.AttachmentKind.CONTACT) {
                val resolue = kotlinx.coroutines.withContext(io) { ContactCardSource(cr).resoudre(uri) }
                if (resolue == null) {
                    _events.tryEmit(Event.ShowSnackbar(snackEchecPieceJointe(kind), isError = true))
                    return@launch
                }
                resolue
            } else {
                null
            }
            val source = carte?.uri ?: uri
            val mime = carte?.mime ?: cr.getType(uri) ?: when (kind) {
                com.filestech.sms.ui.components.AttachmentKind.PHOTO,
                com.filestech.sms.ui.components.AttachmentKind.CAMERA,
                -> "image/jpeg"
                com.filestech.sms.ui.components.AttachmentKind.VIDEO -> "video/mp4"
                else -> "application/octet-stream"
            }
            // Resolve the user-facing name via OpenableColumns when possible — Android's
            // PickVisualMedia / OpenDocument both expose it. Falls back to the cached filename
            // (auto-generated, so always visually ugly, hence the lookup).
            // v1.28.12 — le nom de repli passe par `strings.xml`. Il était écrit en dur, en
            // français : « Pièce jointe » s'affichait en légende du chip ET comme
            // `contentDescription`, donc lu par TalkBack, quelle que soit la langue de
            // l'application. Le `context` est celui de l'application, et la langue par
            // application s'applique au processus : il rend bien la langue choisie.
            val displayName = carte?.nomDeFichier
                ?: resolveDisplayName(uri)
                ?: context.getString(com.filestech.sms.R.string.attachment_generic_name)
            val file = copyAttachmentToCache(source, mime)
            // 2026-12-09 — copiée ou non, la prise de vue n'a plus d'usage : la copie est la pièce du message.
            if (fichierDePriseDeVue != null) {
                kotlinx.coroutines.withContext(io) { runCatching { fichierDePriseDeVue.delete() } }
            }
            if (file == null) {
                _events.tryEmit(Event.ShowSnackbar(snackEchecPieceJointe(kind), isError = true))
                return@launch
            }
            // v1.28.3 (audit global, X-03 — mesure sur le S9) — le plafond se PARTAGE entre
            // les images.
            //
            // Chaque image etait compressee pour tenir SEULE sous les 280 Ko, puis l'ajout de la
            // seconde faisait depasser le total : « Limite MMS atteinte » des la deuxieme photo,
            // quelle qu'elle soit. Envoyer deux photos etait impossible. Le plafond est desormais
            // divise entre les images du message, texte et pieces non compressibles deduits
            // d'abord ; celles deja en attente sont recompressees a leur nouvelle part, et le
            // refus ne vient que lorsque la part de chacune tomberait sous le seuil de
            // lisibilite — cf. [MmsAttachmentBudget].
            //
            // v1.3.4 — la PJ est AJOUTEE a la liste `pendingAttachments` ; l'utilisateur
            // visualise tout dans la bande du composeur et touche Envoyer quand il a fini.
            val estImage = mime.startsWith("image/")
            val enAttente = _state.value.pendingAttachments
            // 2026-12-06 — le prochain message : sans les pièces d'un envoi commencé (décompte compris), qui partent
            // dans le leur. Elles ne comptent pas dans le plafond et ne sont jamais recompressées.
            val prochain = enAttente - piecesEnVol
            val draftLen = _state.value.draft.length.toLong()
            val autres = prochain.filterNot { it.mimeType.startsWith("image/") }.sumOf { it.sizeBytes } +
                (if (estImage) 0L else file.length())
            val nombreImages = prochain.count { it.mimeType.startsWith("image/") } + (if (estImage) 1 else 0)
            val part = if (nombreImages == 0) {
                CARRIER_PAYLOAD_CAP_BYTES
            } else {
                MmsAttachmentBudget.partParImage(CARRIER_PAYLOAD_CAP_BYTES, draftLen, autres, nombreImages)
            }
            if (part == null) {
                runCatching { file.delete() }
                _events.tryEmit(Event.ShowSnackbar(snackAttachCapReached()))
                return@launch
            }
            // 2026-12-09 (courriel de Jim) — une image que ce téléphone ne sait pas lire (format non pris en charge,
            // fichier abîmé) ne peut pas être réduite. Elle partait vers la projection avec ses quelques Mo, et
            // l'utilisateur lisait « Limite MMS atteinte. Retirez une pièce jointe », un conseil qui ne pouvait rien
            // changer. Elle a désormais son propre message ; une image lisible qui ne tient pas garde celui du
            // plafond, qui est alors le vrai.
            val aReduire = estImage && file.length() > part
            val reduite = if (aReduire) compressImage(file, part) else null
            if (aReduire && reduite == null && !kotlinx.coroutines.withContext(io) { enTeteDImageLisible(file) }) {
                runCatching { file.delete() }
                _events.tryEmit(Event.ShowSnackbar(snackPhotoIllisible(), isError = true))
                return@launch
            }
            val finalFile = reduite ?: file
            // Les images deja en attente prennent leur nouvelle part. Une recompression qui
            // echoue laisse le fichier tel quel : la projection ci-dessous tranchera.
            val remplacees = reequilibrerLesImages(enAttente, piecesEnVol, part, ::compressImage)
            val projected = prochain.sumOf { (remplacees[it] ?: it).sizeBytes } + finalFile.length() + draftLen
            // 2026-12-06 — appliqué à la liste DU MOMENT, pas à celle lue avant les compressions : un envoi réussi
            // entre-temps a retiré ses pièces, que l'ancienne liste remettait dans la bande, prêtes à repartir.
            val avecLesReduites = { liste: List<PendingAttachment> -> liste.map { remplacees[it] ?: it } }
            if (projected > CARRIER_PAYLOAD_CAP_BYTES) {
                runCatching { finalFile.delete() }
                // Les images reequilibrees, elles, restent : leurs nouveaux fichiers sont valables
                // et les anciens ont ete supprimes par la compression.
                _state.update { it.copy(pendingAttachments = avecLesReduites(it.pendingAttachments)) }
                _events.tryEmit(Event.ShowSnackbar(snackAttachCapReached()))
                return@launch
            }
            _state.update {
                it.copy(
                    pendingAttachments = avecLesReduites(it.pendingAttachments) + PendingAttachment(
                        file = finalFile,
                        mimeType = mime,
                        displayName = displayName,
                        sizeBytes = finalFile.length(),
                    ),
                )
            }
        }
    }

    /**
     * v1.3.4 — envoie en UN SEUL MMS multipart le texte du draft + toutes les PJ
     * actuellement stagées. Vide le draft et la liste pendingAttachments en cas de
     * succès. En cas d'échec : on garde les PJ stagées pour permettre un retry sans
     * re-pick (les fichiers ne sont PAS supprimés).
     *
     * Si `pendingAttachments` est vide ET draft non vide : route vers le SMS texte
     * standard (pas via cette méthode — `doSend` est l'autre chemin pour texte pur).
     */
    private suspend fun dispatchPendingAttachments(apresAvertissement: Boolean = false) {
        // v1.3.4 M2 — snapshot des PJ au moment du send. Si l'user ajoute une N+1ᵉ PJ
        // pendant que le dispatch est in-flight (1-5 s), elle ne sera PAS wipée par
        // le clear post-Success — on filtre uniquement les PJ effectivement envoyées.
        val pending = _state.value.pendingAttachments
        if (pending.isEmpty()) return
        val conv = _state.value.conversation ?: return
        val textBody = _state.value.draft
        // v1.28.3 (F22) — cf. [effacerBrouillonSiIntact]. La fenêtre est ici la plus large du
        // fichier : le commentaire M2 juste au-dessus la chiffre lui-même à 1-5 s.
        val revisionEnvoyee = draftRevision

        // v1.3.4 M3 audit fix — re-check cap au moment du send (le check à
        // `onAttachmentPicked` ne couvre PAS le cas où l'user ajoute du texte APRÈS
        // les PJ et fait dépasser le total).
        val totalBytes = pending.sumOf { it.sizeBytes } + textBody.length.toLong()
        if (totalBytes > CARRIER_PAYLOAD_CAP_BYTES) {
            _events.tryEmit(Event.ShowSnackbar(snackAttachCapReached()))
            return
        }

        val payloads = pending.map { p ->
            SendMediaMmsUseCase.AttachmentPayload(file = p.file, mimeType = p.mimeType)
        }
        // v1.26.1 (audit H7 + H8) — même traitement que [doSend] : garde en vol contre le
        // double appui, et envoi non annulable pour qu'un retour arrière ne laisse pas un MMS
        // à moitié parti.
        _state.update { it.copy(isSending = true) }
        piecesEnVol = pending.toSet()
        val res = try {
            withContext(NonCancellable) {
                // 2026-12-06 — le décompte « Annuler l'envoi », comme pour le texte (cf. [doSend]).
                if (!laisserLeTempsDAnnuler()) return@withContext null
                // 2026-11-10 (v1.30.1) — par la SIM qu'affiche le composeur.
                envoyer.invoke(conv.addresses, textBody, attachments = payloads, subId = simPourEnvoi()).also { r ->
                    // v1.28.3 (F22) — le texte reçoit le même traitement que les pièces jointes, qui l'avaient
                    // depuis la v1.3.4. 2026-12-06 — dans ce bloc, pour la raison dite dans [doSend].
                    if (r is Outcome.Success) effacerBrouillonSiIntact(revisionEnvoyee)
                }
            }
        } finally {
            piecesEnVol = emptySet()
            _state.update { it.copy(isSending = false) }
        }
        when (res) {
            // 2026-12-06 — « Annuler » pendant le décompte : rien n'est parti, les pièces jointes restent.
            null -> Unit
            is Outcome.Success -> {
                // M2 audit fix — filter, not wipe, pour préserver les PJ ajoutées
                // pendant le dispatch async.
                val dispatchedSet = pending.toSet()
                _state.update {
                    it.copy(pendingAttachments = it.pendingAttachments.filterNot { p -> p in dispatchedSet })
                }
                // v1.28.3 (F21) — l'envoi partiel se dit ici AUSSI. Le succes annonce et le
                // brouillon efface pendant qu'un destinataire n'a rien recu, c'est le meme
                // silence que sur la voie SMS ; le corriger d'un seul cote serait reproduire le
                // motif que cette relecture entiere combat.
                // 2026-11-14 — même suite que le texte : `servis`, et suivre un message parti ailleurs.
                when {
                    suivreSiAilleurs(res.value, apresAvertissement) -> Unit
                    res.value.isComplete -> _events.tryEmit(Event.ShowSnackbar(snackAttachSent()))
                    else -> _events.tryEmit(
                        Event.PartialSend(
                            sent = res.value.servis,
                            failed = res.value.failed.size,
                            blocked = res.value.blocked.size,
                        ),
                    )
                }
            }
            is Outcome.Failure -> {
                // Garde les PJ stagées pour retry, ne supprime pas les fichiers cache.
                _events.tryEmit(Event.SendError(res.error))
            }
        }
    }

    /**
     * v1.3.4 — retire UNE PJ de la bande staging (clic sur le X du chip) + supprime
     * son fichier cache. M4 audit fix : matching par **path absolu du fichier**
     * (id stable) au lieu d'index numérique → résistant aux races add/remove qui
     * pourraient sinon viser la mauvaise PJ après un shift d'index.
     */
    fun removePendingAttachment(fileAbsolutePath: String) {
        val current = _state.value.pendingAttachments
        val removed = current.firstOrNull { it.file.absolutePath == fileAbsolutePath } ?: return
        // 2026-12-06 — pas une pièce jointe en partance : l'envoi lit encore son fichier (cf. [piecesEnVol]).
        if (removed in piecesEnVol) return
        _state.update { it.copy(pendingAttachments = current - removed) }
        runCatching { removed.file.delete() }
    }

    // v1.28.12 (audit B2) — `clearAllPendingAttachments()` a été SUPPRIMÉE. Son KDoc la disait
    // « appelée sur quitter de la conversation » : c'est faux, [onCleared] supprime les fichiers
    // lui-même, et le bouton « Tout supprimer » n'a jamais été exposé. Deux façons de vider la
    // même bande, dont une seule branchée, sur un chemin qui EFFACE des fichiers.

    /**
     * v1.28.3 (F27) — facteur de sous-echantillonnage a appliquer au decodage.
     *
     * Puissance de deux, seule valeur que `BitmapFactory` honore reellement. On s'arrete des que
     * la dimension decodee passe sous [maxDim] : le redimensionnement fin qui suit fait le reste,
     * mais sur un bitmap deja petit. `1` quand les bornes sont inconnues (`outWidth <= 0`), ce
     * qui reproduit le comportement d'avant plutot que de deviner.
     */
    @androidx.annotation.VisibleForTesting
    internal fun echantillonnagePour(largeur: Int, hauteur: Int, maxDim: Int): Int {
        if (largeur <= 0 || hauteur <= 0 || maxDim <= 0) return 1
        var echantillon = 1
        while (maxOf(largeur, hauteur) / (echantillon * 2) >= maxDim) {
            echantillon *= 2
        }
        return echantillon
    }

    /** Resolves OpenableColumns.DISPLAY_NAME for a content URI. */
    private suspend fun resolveDisplayName(uri: android.net.Uri): String? =
        kotlinx.coroutines.withContext(io) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
        }

    /**
     * Ré-encode l'image en JPEG jusqu'à tenir sous [budget] : quatre qualités décroissantes à
     * 1600 px, puis à 1024 px, puis à 800 px. Rend le fichier ré-encodé (même dossier) ou `null`
     * si rien n'y fait ; la source n'est supprimée que sur succès.
     *
     * v1.28.3 (audit global, X-03) — le budget est un PARAMÈTRE : la part de cette image dans le
     * plafond du message, et non plus le plafond entier. Les deux paliers de réduction
     * supplémentaires existent pour les petites parts — trois photos se partagent 280 Ko.
     *
     * 2026-11-22 (courriel de Caroline) — l'image est REDRESSÉE selon son étiquette EXIF avant d'être réencodée :
     * le JPEG produit ne la porte plus, une photo prise en portrait partait couchée. Cf. [OrientationExif].
     */
    private suspend fun compressImage(src: java.io.File, budget: Long): java.io.File? =
        kotlinx.coroutines.withContext(io) {
            val out = java.io.File(src.parentFile, src.nameWithoutExtension + "-compressed.jpg")
            val redressement = OrientationExif.redressementPour(OrientationExif.lire(src))
            for (maxDim in intArrayOf(1600, 1024, 800)) {
                val reduite = decoderReduite(src, maxDim) ?: continue
                val scaled = redressement?.let { OrientationExif.redresser(reduite, it) } ?: reduite
                try {
                    for (quality in intArrayOf(75, 60, 45, 30)) {
                        try {
                            out.outputStream().use { os ->
                                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, os)
                            }
                            if (out.length() in 1..budget) {
                                // Drop the source — we only keep the compressed copy from here on.
                                runCatching { src.delete() }
                                return@withContext out
                            }
                        } catch (t: Throwable) {
                            timber.log.Timber.w(t, "JPEG compress dim=%d quality=%d failed", maxDim, quality)
                        }
                    }
                } finally {
                    scaled.recycle()
                }
            }
            runCatching { out.delete() }
            // Last-resort: hand the original back, the use-case will fail the size check and
            // the user sees an explicit "trop volumineux" snackbar instead of a silent black hole.
            null
        }

    /**
     * Décode [src] réduite à [maxDim] au plus.
     *
     * v1.28.3 (F27) — en DEUX PASSES : `decodeFile` en `ARGB_8888` alloue largeur × hauteur × 4
     * octets AVANT tout redimensionnement — ~48 Mo pour 12 Mpx, sur le tas d'une application qui
     * en a rarement autant. La première passe ne lit que l'en-tête, la seconde décode près de la
     * taille voulue.
     *
     * v1.28.3 (audit du 2026-09-09) — CHAQUE allocation est sous `runCatching`, qui attrape
     * `Throwable` donc aussi `OutOfMemoryError`. `createScaledBitmap` ne l'était pas, alors
     * qu'elle alloue un second bitmap pendant que le premier occupe déjà la mémoire — au pire
     * moment ; elle remontait jusqu'à `viewModelScope.launch`, sans gestionnaire : plantage
     * précisément quand la mémoire est sous tension.
     */
    private fun decoderReduite(src: java.io.File, maxDim: Int): android.graphics.Bitmap? {
        val bornes = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { android.graphics.BitmapFactory.decodeFile(src.absolutePath, bornes) }
        val opts = android.graphics.BitmapFactory.Options()
        opts.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        opts.inSampleSize = echantillonnagePour(bornes.outWidth, bornes.outHeight, maxDim)
        val bitmap = runCatching { android.graphics.BitmapFactory.decodeFile(src.absolutePath, opts) }
            .getOrNull() ?: return null
        if (bitmap.width <= maxDim && bitmap.height <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height)
        return runCatching {
            bitmap.scale(
                (bitmap.width * ratio).toInt(),
                (bitmap.height * ratio).toInt(),
                filter = true,
            )
        }.getOrElse {
            bitmap.recycle()
            return null
        }.also { if (it !== bitmap) bitmap.recycle() }
    }

    /**
     * Copies the content-URI handed back by the system picker into our private cache so the
     * MMS dispatch path can read it as a regular file (the system URI can revoke its grant
     * the moment the picker activity finishes). Returns `null` on IO error or empty content.
     */
    private suspend fun copyAttachmentToCache(uri: android.net.Uri, mime: String): java.io.File? =
        kotlinx.coroutines.withContext(io) {
            val ext = mime.substringAfter('/', "bin").take(8).replace(Regex("[^A-Za-z0-9]"), "")
            val dir = java.io.File(context.cacheDir, "media_outgoing").apply { mkdirs() }
            val target = java.io.File(
                dir,
                "${System.currentTimeMillis()}-${java.util.UUID.randomUUID().toString().take(8)}.${ext.ifBlank { "bin" }}",
            )
            // v1.28.3 (F27) — la copie est BORNEE, et le refus precede l'ecriture quand il peut.
            //
            // `input.copyTo(it)` recopiait l'integralite de ce que le selecteur rendait, sans
            // aucune limite, AVANT tout controle de taille — celui-ci n'arrive qu'apres la
            // compression, plusieurs dizaines de lignes plus loin. Choisir une video de deux
            // gigaoctets remplissait donc le cache de l'application, et potentiellement
            // l'appareil, pour un fichier qu'on allait refuser de toute facon.
            //
            // Deux gardes plutot qu'un : la taille DECLAREE par le fournisseur evite la copie
            // dans le cas courant, et la borne au fil de l'eau rattrape les fournisseurs qui ne
            // la declarent pas — ou qui mentent.
            val tailleDeclaree = tailleDeclareeDe(uri)
            if (tailleDeclaree != null && tailleDeclaree > PLAFOND_COPIE_BYTES) return@withContext null
            // v1.28.4 (F27) — la borne vit dans `LectureBornee`, testée à l'octet ; ici on ne
            // fait que l'appliquer.
            runCatching {
                val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
                val tenue = com.filestech.sms.core.io.LectureBornee.recopier(
                    input,
                    target,
                    PLAFOND_COPIE_BYTES,
                    COPIE_TAMPON_BYTES,
                )
                if (tenue) target else null
            }.getOrNull()
        }

    /** v1.28.3 (F27) — taille annoncee par le fournisseur, ou `null` s'il ne la donne pas. */
    private suspend fun tailleDeclareeDe(uri: android.net.Uri): Long? =
        kotlinx.coroutines.withContext(io) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
                    }
            }.getOrNull()
        }

    /**
     * v1.27.2 (audit de cohérence 2026-08-04) — mêmes deux gardes que [doSend] et
     * [dispatchPendingAttachments], qui les portent depuis les audits H7 et H8. Ce troisième
     * chemin d'envoi avait été nommé par l'audit du 2026-08-03 puis oublié du lot de correctifs.
     *
     * - `isSending` : un renvoi part d'un simple appui sur une bulle en échec, et rien à l'écran
     *   ne change pendant la lecture Room. Deux appuis rapprochés lançaient donc deux renvois
     *   concurrents — deux SMS réels, facturés, pour un seul message.
     * - `NonCancellable` : sans lui, un retour arrière pendant le renvoi annulait
     *   `viewModelScope` au milieu de la séquence (insertion système, miroir Room, appel
     *   `SmsManager`) et laissait le message ni envoyé ni marqué en échec.
     *
     * Le garde s'appuie sur le MÊME drapeau `isSending` que les deux jumeaux : un renvoi et un
     * envoi ne peuvent donc pas non plus se chevaucher entre eux.
     */
    fun retry(messageId: Long) {
        if (_state.value.isSending) return
        viewModelScope.launch {
            _state.update { it.copy(isSending = true) }
            try {
                // v1.28.3 (F21) — l'issue de la relance remonte enfin a l'ecran. Elle etait
                // avalee : toucher la bulle rouge d'un destinataire bloque ne produisait
                // strictement RIEN, ni envoi ni message, et l'utilisateur recommencait.
                val res = withContext(NonCancellable) { retrySend.invoke(messageId) }
                if (res is Outcome.Failure) _events.tryEmit(Event.SendError(res.error))
            } finally {
                _state.update { it.copy(isSending = false) }
            }
        }
    }

    fun deleteMessage(messageId: Long) {
        viewModelScope.launch { repo.deleteMessage(messageId) }
    }

    /**
     * v1.26.1 (audit F2) — bascule « favori ». Le drapeau est déjà respecté par la purge
     * automatique (`DELETE … AND starred = 0`) : c'est le geste qui manquait.
     */
    fun toggleMessageStarred(messageId: Long, starred: Boolean) {
        viewModelScope.launch { repo.setMessageStarred(messageId, starred) }
    }

    /**
     * 2026-11-30 — « Enregistrer » une pièce jointe : la copie dans le document que l'utilisateur vient de créer
     * avec le sélecteur d'Android. `NonCancellable` : quitter la conversation pendant la copie ne doit laisser ni
     * fichier coupé ni fichier vide dans le dossier choisi ([copierPieceJointe] efface le document s'il échoue).
     */
    fun enregistrerPieceJointe(piece: Attachment, destination: Uri) {
        viewModelScope.launch {
            val enregistree = withContext(io + NonCancellable) { copierPieceJointe(context, piece, destination) }
            _events.tryEmit(
                Event.ShowSnackbar(
                    context.getString(
                        if (enregistree) {
                            com.filestech.sms.R.string.attachment_saved
                        } else {
                            com.filestech.sms.R.string.attachment_save_failed
                        },
                    ),
                    isError = !enregistree,
                ),
            )
        }
    }

    /**
     * 2026-11-30 — un document créé par le sélecteur alors que la pièce jointe visée a été perdue (processus
     * tué pendant le choix du dossier) : il est vide, on l'efface et on le dit.
     */
    fun abandonnerEnregistrement(destination: Uri) {
        viewModelScope.launch {
            withContext(io + NonCancellable) { effacerDocument(context, destination) }
            _events.tryEmit(
                Event.ShowSnackbar(
                    context.getString(com.filestech.sms.R.string.attachment_save_failed),
                    isError = true,
                ),
            )
        }
    }

    /** 2026-11-30 — la pièce jointe à ouvrir, partager ou enregistrer n'est plus sur le téléphone. */
    fun signalerPieceJointeAbsente() {
        _events.tryEmit(
            Event.ShowSnackbar(context.getString(com.filestech.sms.R.string.attachment_missing), isError = true),
        )
    }

    /**
     * v1.12.0 — Déplace la conversation courante DANS le coffre ou L'EN
     * SORT depuis l'overflow ThreadScreen. Délègue à
     * [ToggleConversationStateUseCase.requestMoveToVault] qui check
     * `AppLockState` (refuse PanicDecoy + Locked).
     * Émet un snackbar `ShowSnackbar` de confirmation succès / échec.
     *
     * v1.27.2 (audit externe 2026-08-04 #3) — le déplacement n'arme PLUS la
     * session coffre, et la SORTIE du coffre exige une session coffre déjà
     * déverrouillée (AppError.Locked sinon — le `when` ci-dessous affiche déjà
     * le message « session verrouillée » pour ce cas).
     *
     * En PanicDecoy, l'overflow item est masqué côté UI (cf. `state.isPanicDecoy`)
     * — defense in depth : le UseCase refuse aussi en domain.
     */
    fun moveCurrentConversationToVault(intoVault: Boolean) {
        viewModelScope.launch {
            val outcome = toggleConvState.requestMoveToVault(conversationId, intoVault)
            // v1.12.0 audit B3 — différencier l'échec "session verrouillée"
            // (AppError.Locked, retourné par requestMoveToVault si lockState
            // = Locked ou PanicDecoy) du failure générique : message UX clair
            // au lieu d'un "Déplacement échoué" ambigu.
            val msgRes = when (outcome) {
                is com.filestech.sms.core.result.Outcome.Success ->
                    if (intoVault) com.filestech.sms.R.string.vault_move_in_done
                    else com.filestech.sms.R.string.vault_move_out_done
                is com.filestech.sms.core.result.Outcome.Failure -> when (outcome.error) {
                    is com.filestech.sms.core.result.AppError.Locked ->
                        com.filestech.sms.R.string.error_session_locked
                    else ->
                        if (intoVault) com.filestech.sms.R.string.vault_move_in_failed
                        else com.filestech.sms.R.string.vault_move_out_failed
                }
            }
            _events.tryEmit(
                Event.ShowSnackbar(
                    message = context.getString(msgRes),
                    isError = outcome is com.filestech.sms.core.result.Outcome.Failure,
                ),
            )
        }
    }

    /**
     * v1.11.0 — Sujet 5 apparence : couleur bulle sortante + avatar custom
     * (URI `content://` persistée par l'appelant via
     * `takePersistableUriPermission`). `null` sur un argument = reset à la
     * valeur par défaut.
     */
    /**
     * 2026-12-18 (courriel du 2026-12-17) — archive la conversation ouverte, ou la rend à la liste, depuis le menu ⋮.
     * Le fil reste ouvert, comme pour le Coffre ; le message en bas de l'écran dit ce qui a été fait. Un message reçu
     * la fera revenir dans la liste, sauf si elle est en sourdine.
     */
    fun archiverLaConversation(archiver: Boolean) {
        viewModelScope.launch {
            val reussi = runCatchingCancellable { toggleConvState.setArchived(conversationId, archiver) }
                .onFailure { timber.log.Timber.w(it, "archivage depuis le fil en echec") }
                .isSuccess
            val fait = if (archiver) R.plurals.conversations_bulk_archived else R.plurals.conversations_bulk_unarchived
            val echec = if (archiver) R.string.thread_archive_failed else R.string.thread_unarchive_failed
            val message = if (reussi) context.resources.getQuantityString(fait, 1, 1) else context.getString(echec)
            _events.tryEmit(Event.ShowSnackbar(message = message, isError = !reussi))
        }
    }

    /** v1.28.3 — nommer le groupe ; la normalisation est dans le use case. */
    fun renameGroup(raw: String?) {
        viewModelScope.launch {
            toggleConvState.rename(conversationId, raw)
            _events.tryEmit(Event.ShowSnackbar(context.getString(com.filestech.sms.R.string.group_renamed)))
        }
    }

    /**
     * v1.28.4 — dans un groupe, chaque bulle reçue nomme SON expéditeur, pas le groupe. Les noms
     * sont résolus par adresse BRUTE de message, une fois par adresse : c'est la clé que l'écran
     * possède, et `lookupByPhone` applique déjà la règle de rapprochement des numéros.
     */
    private fun resoudreNomsDesExpediteurs(msgs: List<Message>) {
        // 2026-11-06 (issue #76) — avec les destinataires des messages adressés à plusieurs.
        resoudreNoms(
            msgs.filter { it.isIncoming }.map { it.address } + msgs.flatMap { it.mmsRecipients },
        )
    }

    /**
     * Nomme, une fois chacune, les adresses brutes encore inconnues. Sans `READ_CONTACTS`, la recherche lève :
     * l'adresse reste alors sans nom, l'écran montre le numéro.
     */
    private fun resoudreNoms(adresses: List<String>) {
        // Une adresse sans contact n'est cherchée qu'une fois : sinon chaque émission de la fenêtre de
        // messages la relancerait, pour chaque destinataire de chaque message de groupe.
        val inconnus = adresses.filter { it.isNotBlank() && nomsCherches.add(it) }
        if (inconnus.isEmpty()) return
        viewModelScope.launch {
            val noms = nomsDeContact(inconnus)
            if (noms.isNotEmpty()) {
                _state.update { it.copy(memberNames = it.memberNames + noms) }
                // 2026-12-01 — un expéditeur reconnu comme contact change ce que comptent ses promotions.
                recomputeSmishingVerdicts()
            }
        }
    }

    /**
     * 2026-12-01 — relit le nom de chaque adresse déjà cherchée, au retour au premier plan ([relireContact]) : un
     * expéditeur enregistré pendant la visite est nommé, un contact supprimé redevient un numéro. Les adresses relues
     * REMPLACENT leurs entrées, sans quoi un contact supprimé garderait son nom. Une relecture chasse la précédente.
     */
    private fun relireNoms() {
        val adresses = nomsCherches.toList()
        if (adresses.isEmpty()) return
        relectureDesNoms?.cancel()
        relectureDesNoms = viewModelScope.launch {
            val noms = nomsDeContact(adresses)
            _state.update { it.copy(memberNames = it.memberNames - adresses.toSet() + noms) }
            recomputeSmishingVerdicts()
        }
    }

    private var relectureDesNoms: Job? = null

    /**
     * 2026-12-01 — le nom de contact de chaque adresse trouvée, relu dans le fournisseur : le cache des contacts vit
     * autant que le processus et rien ne l'invalide (`ContactsReader`), or ce nom décide aussi du bandeau d'arnaque
     * (`Expediteur`). Une adresse sans nom, ou dont la recherche lève (sans `READ_CONTACTS`), est hors contacts : le
     * sens prudent.
     */
    private suspend fun nomsDeContact(adresses: List<String>): Map<String, String> = adresses.mapNotNull { a ->
        com.filestech.sms.core.result
            .runCatchingCancellable {
                contactRepo.oublier(a)
                contactRepo.lookupByPhone(a)?.displayName
            }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { a to it }
    }.toMap()

    /**
     * 2026-11-06 (issue #76) — prépare la fenêtre des destinataires de [message] : l'utilisateur y est marqué
     * quand « Mon numéro » est renseigné (même règle d'identité que `GroupMmsMembers`), et l'aide dit ce
     * qu'il faut régler pour que les prochains messages de groupe ouvrent une conversation avec tous.
     */
    fun ouvrirDestinataires(message: Message) {
        if (message.mmsRecipients.size < 2) return
        viewModelScope.launch {
            val envoi = cachedSettings.value.sending
            val identite = com.filestech.sms.core.result
                .runCatchingCancellable { phoneIdentity.snapshot() }
                .getOrNull()
            val ui = preparerDestinataires(
                destinataires = message.mmsRecipients,
                envoye = message.isOutgoing,
                monNumero = envoi.userMsisdn,
                mmsDeGroupe = envoi.groupMms,
                cle = identite?.let { it::key },
            )
            _state.update { it.copy(destinataires = ui) }
        }
    }

    fun fermerDestinataires() {
        _state.update { it.copy(destinataires = null) }
    }

    fun setAppearance(bubbleColorArgb: Int?, avatarUri: String?) {
        viewModelScope.launch {
            // 2027-01-02 — l'accès durable à l'image remplacée est rendu, sauf si une autre conversation la montre.
            toggleConvState.setAppearance(conversationId, bubbleColorArgb, avatarUri)?.let { remplacee ->
                runCatching {
                    context.contentResolver.releasePersistableUriPermission(
                        remplacee.toUri(),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            _events.tryEmit(
                Event.ShowSnackbar(context.getString(com.filestech.sms.R.string.appearance_saved)),
            )
        }
    }

    // ──────────────────────────── Voice MMS composer ────────────────────────────

    /**
     * Starts a new recording. Caller must have already obtained [android.Manifest.permission.RECORD_AUDIO]
     * — the underlying [MediaRecorder] would otherwise emit a SecurityException and the use case
     * surfaces it as [AppError.Permission].
     *
     * If the user happens to be Reviewing a previous recording, that recording is discarded
     * (file deleted, playback stopped) before the new one starts.
     */
    fun startVoiceRecording() {
        if (_state.value.voice is VoiceState.Recording) return
        discardVoiceDraft()
        _state.update { it.copy(voice = VoiceState.Recording(elapsedMs = 0, amplitude = 0)) }
        recorderJob = viewModelScope.launch {
            voiceRecorder.record().collect { event ->
                when (event) {
                    is VoiceRecorder.Event.Tick -> _state.update { st ->
                        if (st.voice is VoiceState.Recording) {
                            st.copy(voice = VoiceState.Recording(event.elapsedMs, event.amplitude))
                        } else st
                    }
                    is VoiceRecorder.Event.Completed -> {
                        _state.update {
                            it.copy(
                                voice = VoiceState.Reviewing(
                                    file = event.result.file,
                                    durationMs = event.result.durationMs,
                                    sizeBytes = event.result.sizeBytes,
                                    mimeType = event.result.mimeType,
                                ),
                            )
                        }
                        if (event.cappedByLimit) {
                            _events.tryEmit(Event.ShowSnackbar(snackMaxDuration()))
                        }
                    }
                    is VoiceRecorder.Event.Failed -> {
                        _state.update { it.copy(voice = VoiceState.Idle) }
                        _events.tryEmit(Event.SendError(event.error))
                    }
                }
            }
        }
    }

    /** Asks the recorder to stop. Result will appear as [VoiceState.Reviewing] via the Flow. */
    fun stopVoiceRecording() {
        if (_state.value.voice !is VoiceState.Recording) return
        voiceRecorder.stop()
    }

    /**
     * Discards the active recording (Recording or Reviewing). Deletes the audio file and stops
     * any in-progress playback. Idempotent.
     */
    fun discardVoiceDraft() {
        playbackController.stop()
        when (val v = _state.value.voice) {
            is VoiceState.Recording -> voiceRecorder.cancel()
            is VoiceState.Reviewing -> v.file.delete()
            VoiceState.Idle -> Unit
        }
        recorderJob?.cancel()
        recorderJob = null
        _state.update { it.copy(voice = VoiceState.Idle) }
    }

    /** Toggles playback of any audio source, keyed for the controller's single-clip-at-a-time guarantee. */
    fun togglePlayback(key: String, uri: Uri) {
        playbackController.toggle(key, uri)
    }

    /** Seeks within whichever clip is currently active in the playback controller. */
    fun seekPlaybackTo(positionMs: Int) {
        playbackController.seekTo(positionMs)
    }

    /** Convenience for the composer preview — keyed on the recording's absolute path. */
    fun togglePreviewPlayback() {
        val r = _state.value.voice as? VoiceState.Reviewing ?: return
        playbackController.toggle(r.file.absolutePath, Uri.fromFile(r.file))
    }

    fun seekPreviewTo(positionMs: Int) {
        if (_state.value.voice !is VoiceState.Reviewing) return
        playbackController.seekTo(positionMs)
    }

    /**
     * Sends the reviewed audio clip as an MMS to the conversation's recipients. On failure the
     * draft is preserved so the user can retry; on success the audio file's ownership transfers
     * to the AttachmentEntity and the composer returns to Idle.
     */
    fun sendVoiceMms() {
        if (_state.value.conversation == null) return
        if (_state.value.voice !is VoiceState.Reviewing) return
        // 2026-11-14 — même verrou synchrone que [send] pendant la vérification des membres bloqués.
        if (_state.value.isSendingVoice || verificationAvantEnvoi || _state.value.envoiDans != null) return
        verificationAvantEnvoi = true
        viewModelScope.launch {
            // 2026-11-14 — même prévention que le texte et les pièces jointes.
            val attendre = try {
                demanderSiBloques(SuiteEnvoi.VOCAL)
            } finally {
                verificationAvantEnvoi = false
            }
            if (attendre) return@launch
            val confirm = cachedSettings.value.sending.confirmBeforeBroadcast
            if (confirm) {
                _state.update { it.copy(pendingVoiceConfirm = true) }
            } else {
                doSendVoice()
            }
        }
    }

    /** Confirms and actually dispatches the staged voice recording. */
    fun confirmPendingVoice() {
        if (!_state.value.pendingVoiceConfirm) return
        _state.update { it.copy(pendingVoiceConfirm = false) }
        viewModelScope.launch { doSendVoice() }
    }

    /** Dismisses the voice confirm dialog without sending — the recording stays in Reviewing. */
    fun cancelPendingVoice() {
        _state.update { it.copy(pendingVoiceConfirm = false) }
    }

    private suspend fun doSendVoice(apresAvertissement: Boolean = false) {
        val conv = _state.value.conversation ?: return
        val reviewing = _state.value.voice as? VoiceState.Reviewing ?: return
        _state.update { it.copy(isSendingVoice = true) }
        playbackController.stop()
        // 2026-12-06 — `NonCancellable`, comme le texte et les pièces jointes (audit H8) : le vocal était le seul envoi
        // qu'un retour arrière pouvait interrompre en chemin, et le décompte « Annuler l'envoi » doit pouvoir finir
        // sans l'écran.
        val res = withContext(NonCancellable) {
            if (!laisserLeTempsDAnnuler()) return@withContext null
            sendVoiceMms.invoke(
                recipients = conv.addresses,
                echoInGroup = conv.isGroup,
                groupMms = cachedSettings.value.sending.groupMms,
                audioFile = reviewing.file,
                mimeType = reviewing.mimeType,
                durationMs = reviewing.durationMs,
                // 2026-11-10 (v1.30.1) — par la SIM qu'affiche le composeur.
                subId = simPourEnvoi(),
            )
        }
        when (res) {
            // « Annuler » pendant le décompte : rien n'est parti, l'enregistrement reste à réécouter.
            null -> _state.update { it.copy(isSendingVoice = false) }
            is Outcome.Success -> {
                _state.update { it.copy(voice = VoiceState.Idle, isSendingVoice = false) }
                // v1.28.3 (F21) — idem sur la voie vocale, troisieme chemin d'envoi.
                // 2026-11-14 — et, comme les deux autres, `servis` et le suivi d'un message parti ailleurs.
                when {
                    suivreSiAilleurs(res.value, apresAvertissement) -> Unit
                    res.value.isComplete -> _events.tryEmit(Event.ShowSnackbar(snackVoiceSent()))
                    else -> _events.tryEmit(
                        Event.PartialSend(
                            sent = res.value.servis,
                            failed = res.value.failed.size,
                            blocked = res.value.blocked.size,
                        ),
                    )
                }
            }
            is Outcome.Failure -> {
                _state.update { it.copy(isSendingVoice = false) }
                _events.tryEmit(Event.SendError(res.error))
            }
        }
    }

    // ──────────────────────────── Misc ────────────────────────────

    fun exportToPdf() {
        if (_state.value.isExporting) return
        _state.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            when (val r = exportPdf.invoke(conversationId)) {
                is Outcome.Success -> _events.tryEmit(Event.PdfReady(r.value.shareUri.toUri(), r.value.pages))
                // v1.6.1 (audit QUAL-07) — string localisée (avant : "PDF export failed"
                // affiché en anglais même sur device FR — regression i18n).
                is Outcome.Failure -> _events.tryEmit(
                    Event.ShowSnackbar(
                        context.getString(com.filestech.sms.R.string.snack_pdf_export_failed),
                        isError = true,
                    ),
                )
            }
            _state.update { it.copy(isExporting = false) }
        }
    }

    fun requestAddContact() {
        val addr = _state.value.conversation?.addresses?.firstOrNull()?.raw ?: return
        _events.tryEmit(Event.OpenAddContact(addr))
    }

    fun requestCreateContact() {
        val addr = _state.value.conversation?.addresses?.firstOrNull()?.raw ?: return
        _events.tryEmit(Event.OpenCreateContact(addr))
    }

    fun requestCall() {
        val addr = _state.value.conversation?.addresses?.firstOrNull()?.raw ?: return
        _events.tryEmit(Event.OpenDialer(addr))
    }

    /**
     * Blocks every address of the current conversation. **The conversation is KEPT**, grouped
     * under « Bloqués » in the list.
     *
     * ⚠️ v1.28.12 (relecture externe du 2026-09-17) — cette première ligne disait
     * « AND deletes the conversation locally », ce qui n'est plus vrai depuis la v1.25.3 : la
     * suppression a été retirée trois paragraphes plus bas, et la phrase d'ouverture est
     * restée. Elle avait été recopiée dans l'aide de l'application
     * (`about_help_block_step1`), qui promettait donc à l'utilisateur que son historique
     * était effacé alors qu'il ne l'était pas — sur une application qui porte un coffre et
     * une session leurre, c'est une promesse qu'on ne fait pas à tort.
     *
     * Le KDoc d'origine (v1.2.5) décrivait le comportement inverse, et il est conservé en
     * dessous parce qu'il explique l'aller-retour.
     *
     * v1.25.3 (audit H15) — l'`Outcome` de [BlockNumberUseCase] était purement ignoré et la
     * boucle n'isolait pas ses erreurs. Deux conséquences : une `SecurityException` du
     * `BlockedNumberContract` système sur le premier destinataire faisait sauter le blocage des
     * suivants **et** la suppression de la conversation ; et dans tous les cas l'utilisateur
     * voyait « Numéro(s) bloqué(s) » alors que rien n'avait été bloqué. On isole chaque adresse,
     * et on ne supprime la conversation — geste irréversible — que si au moins un blocage a
     * réellement abouti.
     */
    fun blockSenders(onDone: () -> Unit = {}) {
        val addresses = _state.value.conversation?.addresses ?: return
        viewModelScope.launch {
            val blocked = addresses.count { addr ->
                runCatching { blockNumber.invoke(addr.raw) }
                    .onFailure { timber.log.Timber.w(it, "blockSenders: block threw for one address") }
                    .getOrNull() is Outcome.Success
            }
            // v1.25.3 — bloquer ne SUPPRIME plus la conversation. Le `delete()` datait de la
            // v1.2.5, quand un blocage laissait le fil visible dans la liste ; il avait ensuite
            // doublonné avec un masquage, puis survécu à son retrait. Il était donc redondant —
            // et irréversible, alors que le marquage se défait d'un simple déblocage.
            // v1.25.4 — `ConversationRepositoryImpl.observeAll` ne masque plus rien : il pose
            // `Conversation.blocked` et la liste regroupe ces fils sous « Bloqués ».
            when {
                blocked == addresses.size -> {
                    _events.tryEmit(Event.ShowSnackbar(snackNumbersBlocked()))
                    onDone()
                }
                // Blocage partiel : le fil reste visible (le filtre exige que TOUTES les adresses
                // soient bloquées), ce qui est cohérent — un participant peut encore écrire.
                blocked > 0 -> _events.tryEmit(
                    Event.ShowSnackbar(snackBlockPartial(blocked, addresses.size)),
                )
                else -> _events.tryEmit(Event.ShowSnackbar(snackBlockFailed()))
            }
        }
    }

    fun deleteThisConversation(onDeleted: () -> Unit) {
        viewModelScope.launch {
            // v1.28.9 (septième note d'Andrew, point 5) — une conversation du coffre peut être
            // CONSERVÉE : on reste alors dans le fil, et on dit pourquoi. Revenir à la liste aurait
            // fait croire à une suppression qui n'a pas eu lieu.
            val message = when (toggleConvState.delete(conversationId)) {
                com.filestech.sms.domain.repository.ConversationDeleteResult.DELETED -> null
                com.filestech.sms.domain.repository.ConversationDeleteResult.KEPT_SYSTEM_COPY ->
                    com.filestech.sms.R.string.conversations_delete_vault_kept_system
                com.filestech.sms.domain.repository.ConversationDeleteResult.KEPT_LOCAL_FAILURE ->
                    com.filestech.sms.R.string.conversations_delete_kept_local
            }
            if (message == null) {
                onDeleted()
            } else {
                _events.tryEmit(Event.ShowSnackbar(context.getString(message), isError = true))
            }
        }
    }

    /**
     * v1.29.1 (issue #60) — la conversation n'est « active » (cf. [ActiveConversationTracker]) que
     * tant que son écran est VISIBLE, de ON_START à ON_STOP : `IncomingMessageNotifier` donne alors à
     * la notification d'un message de CETTE conversation un `setTimeoutAfter` court — le son joue,
     * puis la notification s'efface, le message étant déjà sous les yeux.
     *
     * Jusqu'à la 1.29.0, elle était déclarée active dans `init` et ne l'était plus qu'à `onCleared`.
     * Or le ViewModel survit à l'écran éteint et à une autre application au premier plan : la
     * notification d'un message que personne ne voyait disparaissait en 1,5 s.
     *
     * 2026-11-15 (v1.30.1, issue #60) — l'état est posé AU NOM de ce ViewModel : deux écrans de la
     * même conversation se chevauchent pendant une transition, et l'arrêt du sortant effaçait l'état
     * de l'entrant (cf. [ActiveConversationTracker]).
     *
     * 2026-12-09 — la même visibilité décide de la lecture : redevenue visible, la conversation est marquée lue
     * (cf. [LectureALEcran]).
     */
    fun onVisibilityChanged(visible: Boolean) {
        ecranVisible.value = visible
        if (visible) {
            activeConversationTracker.setActive(conversationId, owner = this)
        } else {
            activeConversationTracker.clearActive(owner = this)
            // 2026-12-06 — écran éteint, autre application ou autre écran : un envoi en décompte part maintenant.
            envoyerSansAttendre()
        }
    }

    fun onConversationOpened() {
        // 2026-12-09 — le marquage « lu » de l'ouverture est fait par la lecture à l'écran (cf. [LectureALEcran]).
        // v1.3.3 bug #4 — auto-consume du partage entrant. Z3 audit fix : on ATTEND
        // que la conversation soit hydratée (state.conversation != null) avant
        // d'appeler onAttachmentPicked, qui sinon retourne early sans rien attacher
        // et le holder serait vidé pour rien.
        consumeIncomingShareIfAny()
    }

    /**
     * v1.4.0 (F5 forward feature) — stages the given [message] into [com.filestech.sms.system.share
     * .IncomingShareHolder] for the conversation the user picked in [com.filestech.sms.ui.components
     * .ForwardMessageSheet], which pulls it through [consumeIncomingShareIfAny] and pre-fills its draft / staged
     * attachment.
     *
     * The payload mirrors what the share-target flow produces for [android.content.Intent.ACTION_SEND]:
     *   - `text` = the message body (trimmed, `null` if blank);
     *   - `uris` = the first attachment's URI if any (image / file / audio / video). The URI is built from the stored
     *     `localUri` — either a `content://` (system MMS parts) used as-is, or a `file://` for our own cache
     *     (intra-process consume, no FileUriExposedException because no [Intent] crosses);
     *   - `mimeType` = the attachment's MIME (drives the `AttachmentKind` selection in [onAttachmentPicked]).
     *
     * 2026-11-20 — [destination] is the conversation picked in the sheet, `null` for a new contact (the payload then
     * waits for the conversation "New message" creates, cf. `IncomingShareHolder.cibler`). The forward used to be
     * posted as a plain share, which AppRoot's SEC-03 guard cleared at once: the text never arrived.
     */
    fun stageForward(message: com.filestech.sms.domain.model.Message, destination: Long?) {
        val text = message.body.trim().takeIf { it.isNotBlank() }
        val attachment = message.attachments.firstOrNull()
        val uris = buildList {
            if (attachment != null && attachment.localUri.isNotBlank()) {
                // v1.4.0 (S1) — local file paths are wrapped via FileProvider so the
                // resulting `content://` URI stays safe even if a future caller stuffs it
                // into an outgoing Intent. Using `Uri.fromFile` here was technically OK
                // (the consumer is intra-process via `ContentResolver.openInputStream`),
                // but the `file://` pattern is a known FileUriExposedException landmine
                // and we standardise on FileProvider throughout the app already (cf.
                // [MediaAttachmentBubble.toShareableUri]).
                val uri = if (attachment.localUri.startsWith("content://")) {
                    attachment.localUri.toUri()
                } else {
                    val file = java.io.File(attachment.localUri)
                    if (file.exists()) {
                        runCatching {
                            androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file,
                            )
                        }.getOrNull()
                    } else null
                }
                if (uri != null) add(uri)
            }
        }
        val pending = com.filestech.sms.system.share.IncomingShareHolder.Pending(
            uris = uris,
            mimeType = attachment?.mimeType,
            text = text,
            cible = destination
                ?.let { com.filestech.sms.system.share.IncomingShareHolder.Cible.Conversation(it) }
                ?: com.filestech.sms.system.share.IncomingShareHolder.Cible.EnAttente,
        )
        if (!pending.isEmpty) {
            incomingShare.set(pending)
        }
    }

    /**
     * v1.3.3 bug #4 — auto-attach d'un partage entrant. Pas de routing dédié pour
     * v1.3.3 ; l'user choisit lui-même la conversation cible parmi sa liste après
     * tap sur SMS Tech dans le chooser système. Le 1ᵉʳ URI du partage est attaché ;
     * les éventuels suivants (ACTION_SEND_MULTIPLE) sont ignorés cette release (v1.3.4
     * gérera le multi-attach). Le texte EXTRA_TEXT est préchargé dans le draft.
     *
     * Z3 audit fix : on suspend jusqu'à hydration de `state.conversation`. Sans ça
     * la course `onConversationOpened` ⇆ flow Room peut faire échouer silencieusement
     * `onAttachmentPicked` qui guarde `if (_state.value.conversation == null) return`.
     *
     * 2026-11-20 — seul un dépôt destiné à CETTE conversation est repris (`IncomingShareHolder.consumePour`) : un
     * transfert, un partage dont « Nouveau message » a choisi la conversation, le texte d'un lien `sms:`. Toujours à
     * l'ouverture, et à elle seule : un écran plus ancien de la même conversation, resté dans la pile, ne le prend pas
     * au nouveau (relectures Claude et GPT d'une première version qui écoutait le relais en continu).
     */
    private fun consumeIncomingShareIfAny() {
        viewModelScope.launch {
            // Attente bornée : si la conv n'arrive pas en 5 s (cas extrême purge
            // concurrente), on abandonne pour ne pas leaker le holder en RAM.
            val hydrated = withTimeoutOrNull(5_000L) {
                _state.first { it.conversation != null }
            }
            if (hydrated == null) {
                timber.log.Timber.w("consumeIncomingShareIfAny: conversation never hydrated, share ignored")
                return@launch
            }
            incomingShare.consumePour(conversationId)?.let { appliquerDepot(it) }
        }
    }

    /** 2026-11-20 — un dépôt repris : son texte dans la saisie, sa première pièce par le chemin ordinaire. */
    private fun appliquerDepot(pending: com.filestech.sms.system.share.IncomingShareHolder.Pending) {
        // 1) Texte → saisie : seul si elle est vide, à la suite sinon (il était perdu en silence).
        if (!pending.text.isNullOrBlank()) {
            updateDraft(com.filestech.sms.system.share.IncomingShareHolder.saisieAvec(_state.value.draft, pending.text))
        }
        // 2) Premier URI → attachement via le pipeline standard.
        val firstUri = pending.uris.firstOrNull() ?: return
        val kind = when {
            pending.mimeType?.startsWith("image/") == true ->
                com.filestech.sms.ui.components.AttachmentKind.PHOTO
            pending.mimeType?.startsWith("video/") == true ->
                com.filestech.sms.ui.components.AttachmentKind.VIDEO
            pending.mimeType == "text/x-vcard" || pending.mimeType == "text/vcard" ->
                com.filestech.sms.ui.components.AttachmentKind.CONTACT
            else -> com.filestech.sms.ui.components.AttachmentKind.FILE
        }
        onAttachmentPicked(firstUri, kind)
    }

    override fun onCleared() {
        // v1.3.9 — libère le slot "conversation active" pour que les notifs futures
        // (l'app étant désormais en background ou sur une autre conv) repassent en
        // persistance normale. Le tracker n'efface que l'état posé par CE ViewModel : celui
        // d'un autre écran, de la même conversation ou d'une autre, n'est pas touché.
        activeConversationTracker.clearActive(owner = this)
        // 2026-12-06 — un envoi en décompte part maintenant : plus personne ne peut l'annuler.
        envoyerSansAttendre()
        recorderJob?.cancel()
        voiceRecorder.cancel()
        playbackController.stop()
        // v1.2.3 audit F13: an attachment staged in `media_outgoing/` but never confirmed or
        // cancelled (Activity recreated, user backed out) leaks until the TelephonySyncWorker's
        // 24 h prune sweeps it. Clean up the in-memory staged file synchronously here so the
        // common path (rotate, back-out) never leaves a trail.
        // v1.3.4 — cleanup TOUS les fichiers cache des PJ stagées non-envoyées.
        // 2026-12-06 — sauf celles d'un envoi commencé, qui se poursuit sans l'écran et lit encore leurs fichiers
        // (cf. [piecesEnVol]) ; s'il échoue, le nettoyage des 24 h du TelephonySyncWorker les reprend.
        (_state.value.pendingAttachments - piecesEnVol).forEach { p -> runCatching { p.file.delete() } }
    }

    // Audit ARCH-M2 (v1.14.8) — Snackbars i18n : strings extraites en R.string FR+EN. Les
    // anciennes constantes `SNACK_*` (FR hardcodé) sont remplacées par ces helpers instance
    // qui résolvent via `context.getString`. Cohérent avec le reste de l'app (zéro hardcoded
    // hors comments / debug).
    private fun snackMaxDuration(): String = context.getString(
        com.filestech.sms.R.string.snack_thread_max_duration,
        (VoiceRecorder.MAX_DURATION_MS / 1000).toInt(),
    )
    private fun snackAttachSent(): String = context.getString(com.filestech.sms.R.string.snack_thread_attach_sent)
    private fun snackAttachCopyFailed(): String = context.getString(com.filestech.sms.R.string.snack_thread_attach_copy_failed)

    /**
     * v1.28.13 (balayage des permissions refusées, MR F-Droid !38458) — l'échec d'une carte de
     * visite SANS `READ_CONTACTS` se dit comme tel. Le sélecteur accorde un accès temporaire à la
     * fiche choisie, mais la carte se lit à une autre adresse (`CONTENT_VCARD_URI`), que cet accès
     * ne couvre probablement pas. On n'interdit rien d'avance : on tente, et seul le message
     * d'échec change, pour que « Impossible de lire la pièce jointe » ne cache pas sa vraie cause.
     */
    private fun snackEchecPieceJointe(kind: com.filestech.sms.ui.components.AttachmentKind): String {
        val contactSansPermission = kind == com.filestech.sms.ui.components.AttachmentKind.CONTACT &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_CONTACTS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        return if (contactSansPermission) {
            context.getString(com.filestech.sms.R.string.attach_contact_needs_permission)
        } else {
            snackAttachCopyFailed()
        }
    }
    private fun snackAttachCapReached(): String = context.getString(com.filestech.sms.R.string.snack_thread_attach_cap_reached)
    private fun snackPhotoIllisible(): String =
        context.getString(com.filestech.sms.R.string.snack_thread_photo_unreadable)
    private fun snackVoiceSent(): String = context.getString(com.filestech.sms.R.string.snack_thread_voice_sent)
    private fun snackNumbersBlocked(): String = context.getString(com.filestech.sms.R.string.snack_thread_numbers_blocked)

    private fun snackBlockFailed(): String = context.getString(com.filestech.sms.R.string.snack_block_failed)

    private fun snackBlockPartial(blocked: Int, total: Int): String =
        context.getString(com.filestech.sms.R.string.snack_block_partial, blocked, total)

    private companion object {
        /** 2026-11-10 (v1.30.1) — la clé de [simChoisie] dans l'état sauvegardé. */
        const val CLE_SIM_CHOISIE: String = "simChoisie"

        /** 2026-11-10 (v1.30.1) — l'attente maximale de la lecture des SIM avant un envoi. */
        const val ATTENTE_LECTURE_SIMS_MS: Long = 2_000L

        /**
         * 2026-12-06 — « Annuler l'envoi » : le délai laissé pour renoncer, en secondes (demande de Patrice : ~5 s).
         * ⚠️ Le texte `settings_undo_send_hint` l'écrit en toutes lettres dans les 7 langues : les changer avec lui.
         */
        const val DELAI_ANNULATION_S: Int = 5

        /** 2026-12-06 — le pas du décompte affiché. */
        const val SECONDE_MS: Long = 1_000L

        /**
         * Messages loaded per page. 200 comfortably fills any screen, so the first paint looks
         * complete, while keeping the per-emission cost flat on very long threads: before v1.24.0
         * every incoming SMS re-read and re-mapped the entire conversation.
         */
        const val PAGE_SIZE: Int = 200

        // Audit C3 (v1.14.8) — Alias local pointant vers la SOURCE UNIQUE [MmsConstants].
        // Avant : `280L * 1024L` dupliqué ici ET dans `VoiceRecorder.MAX_SIZE_BYTES`.
        const val CARRIER_PAYLOAD_CAP_BYTES: Long = com.filestech.sms.core.mms.MmsConstants.CARRIER_PAYLOAD_CAP_BYTES

        /**
         * v1.28.3 (F27) — plafond de ce qu'on accepte de RECOPIER depuis le selecteur.
         *
         * Tres au-dessus du plafond operateur de 280 Ko, et c'est voulu : une photo de 4 Mo est
         * une entree parfaitement legitime, que la compression ramenera sous le plafond reel.
         * Ce qu'on refuse ici, c'est ce qui n'a aucune chance d'etre un MMS — une video de
         * plusieurs gigaoctets — et qu'on recopiait integralement avant de le refuser.
         */
        const val PLAFOND_COPIE_BYTES: Long = 25L * 1024 * 1024

        private const val COPIE_TAMPON_BYTES = 64 * 1024

        /**
         * X2 audit v1.3.1 — fenêtre de dédup pour les envois SMS de réaction. Un user qui
         * tape/retire/re-tape rapidement le même emoji ne paie qu'un SMS dans cette fenêtre.
         * 60 secondes est large : couvre la rafale émotionnelle typique sans bloquer un
         * envoi légitime "j'ai re-réfléchi 2 min plus tard".
         */
        const val REACTION_DEDUP_WINDOW_MS: Long = 60_000L
    }
}
