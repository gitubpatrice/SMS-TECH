package com.filestech.sms.ui.screens.thread

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.filestech.sms.R
import com.filestech.sms.core.ext.blockKey
import com.filestech.sms.core.ext.splitGraphemeClusters
import com.filestech.sms.core.ext.stripInvisibleChars
import com.filestech.sms.core.ext.stripMmsAddressSuffix
import com.filestech.sms.core.result.AppError
import com.filestech.sms.data.voice.VoicePlaybackController
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendErrorCode
import com.filestech.sms.ui.components.ActionsPieceJointe
import com.filestech.sms.ui.components.AttachmentPickerSheet
import com.filestech.sms.ui.components.AudioMessageBubble
import com.filestech.sms.ui.components.BurstPosition
import com.filestech.sms.ui.components.ComposerReplyChip
import com.filestech.sms.ui.components.ContactIntents
import com.filestech.sms.ui.components.CurseurDeLecture
import com.filestech.sms.ui.components.FenetresDeSortie
import com.filestech.sms.ui.components.GesteDeSortie
import com.filestech.sms.ui.components.MAX_REACTION_EMOJIS
import com.filestech.sms.ui.components.MessageBubble
import com.filestech.sms.ui.components.ReplyQuotePreview
import com.filestech.sms.ui.components.SmsTechSnackbarHost
import com.filestech.sms.ui.components.SmsTechSnackbarVisuals
import com.filestech.sms.ui.components.VisionneuseDesPiecesJointes
import com.filestech.sms.ui.components.actionDUneBulleAPiece
import com.filestech.sms.ui.components.rememberOuvertureDesPiecesJointes
import com.filestech.sms.ui.components.rememberSortieDesPiecesJointes
import com.filestech.sms.ui.components.showError
import com.filestech.sms.ui.components.toPlaybackUri
import com.filestech.sms.ui.security.copyToClipboardSensitive
import com.filestech.sms.ui.theme.BrandDanger
import com.filestech.sms.ui.theme.MessageTextSize
import com.filestech.sms.ui.util.daySeparatorLabel
import com.filestech.sms.ui.util.rememberChatFormatters
import com.filestech.sms.ui.util.rememberSimLabeler
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.max

// v1.2.3 audit U21: BrandDanger is defined once in `com.filestech.sms.ui.theme.Color`.
// References below resolve via the file-level import.

// v1.28.12 — `formatFileSize` retirée : plus aucun appelant, et son KDoc affirmait encore
// « Used by the attachment dialog ». Elle écrivait ses unités en dur en ANGLAIS, tandis que
// son jumeau de `MediaAttachmentBubble` les écrivait en dur en FRANÇAIS — deux langues et
// deux conventions décimales pour la même taille, sur deux écrans voisins. Les deux passent
// désormais par le formateur de la plateforme, qui suit la langue de l'application.

// 2026-12-01 — longueur et complexité au-delà des seuils depuis longtemps (entrées de la baseline detekt). Le paramètre
// `onOpenConversation` (signalement au 33700) en change la signature : la dérogation est écrite ici plutôt que la
// baseline régénérée.
@Suppress("LongMethod", "CyclomaticComplexMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(
    conversationId: Long,
    onBack: () -> Unit,
    /**
     * v1.3.11 (F5) — navigation hook fired when the user picks an existing target
     * conversation in the forward sheet. The caller (`AppRoot`) typically does
     * `popBackStack(); navigate(Thread(id))` so the user returns to the conversation list
     * after the forwarded message is sent rather than stacking thread on top of thread.
     */
    onForwardToConversation: (Long) -> Unit = {},
    /**
     * v1.3.11 (F5) — navigation hook fired when the user picks "Nouveau destinataire"
     * in the forward sheet. The caller routes to [com.filestech.sms.ui.screens.compose
     * .ComposeScreen] which then funnels back into a thread once a contact is picked.
     */
    onForwardToNewContact: () -> Unit = {},
    /** 2026-12-01 — ouvrir une conversation par-dessus celle-ci, sans la retirer (fil du 33700 après un signalement). */
    onOpenConversation: (Long) -> Unit = {},
    onOpenMedia: () -> Unit = {},
    /** 2026-11-06 (issue #76) — depuis la liste des destinataires : régler « MMS de groupe » et « Mon numéro ». */
    onOpenSettings: () -> Unit = {},
    viewModel: ThreadViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val reponsesRapides by viewModel.reponsesRapides.collectAsStateWithLifecycle()

    // v1.26.1 (audit H1, suite de revue) — le Coffre s'est refermé alors qu'on est dans un de
    // ses fils : on ressort, au lieu de laisser un fil VIDE dont le bouton « Envoyer » ne fait
    // plus rien en silence (tous les chemins d'envoi retournent sur `conversation == null`).
    // Le cas est fréquent : `lockVaultOnLeave` vaut `true` par défaut et le Coffre se referme
    // dès que l'application passe en arrière-plan — bascule d'app, écran éteint, sélecteur de
    // photos, appel entrant.
    //
    // ⚠️ On attend que la destination soit RESUMED. La fermeture du Coffre survient justement
    // pendant `onStop`, donc l'effet se déclenche alors que l'écran n'est PAS au premier plan :
    // dépiler à ce moment-là viserait l'écran voisin, exactement le dépilement parasite corrigé
    // en v1.25.4. `withResumed` diffère la sortie au retour de l'utilisateur.
    //
    // 2026-12-23 — même sortie quand la conversation a DISPARU (son dernier message supprimé, ici ou depuis sa
    // notification ; réconciliation ; fusion) : le fil restait vide, « Envoyer » muet. Une seule clé pour les deux
    // causes : deux effets pourraient dépiler deux fois, et le second retirerait la liste (écran blanc).
    val vaultHidden by viewModel.vaultHidden.collectAsStateWithLifecycle()
    val conversationDisparue = state.conversationVue && state.conversation == null
    val sortir = vaultHidden || conversationDisparue
    val threadNavOwner = LocalLifecycleOwner.current
    LaunchedEffect(sortir) {
        if (sortir) {
            threadNavOwner.lifecycle.withResumed { onBack() }
        }
    }
    // v1.29.1 (issue #60) — « active » pour les notifications seulement quand l'écran est visible :
    // écran éteint, autre application ou autre écran de l'app passent par ON_STOP.
    LifecycleStartEffect(viewModel) {
        viewModel.onVisibilityChanged(true)
        onStopOrDispose { viewModel.onVisibilityChanged(false) }
    }
    // 2026-12-01 — au RETOUR au premier plan (pas à la première apparition, où la recherche vient d'avoir lieu), le
    // contact de l'expéditeur est relu : on revient souvent de « Ajouter aux contacts », et l'avertissement « nouveau
    // numéro » ne doit pas survivre à l'enregistrement du numéro.
    val dejaAffiche = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    LifecycleResumeEffect(viewModel) {
        if (dejaAffiche.getAndSet(true)) viewModel.relireContact()
        onPauseOrDispose { }
    }
    val snackbarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val listState = rememberLazyListState()
    val formatters = rememberChatFormatters()
    val couleurDesReglages = com.filestech.sms.ui.theme.LocalCouleurDesBulles.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // v1.3.11 (F1) — retract the soft keyboard + drop IME focus after every send so the
    // sender can read the just-sent message at the bottom of the thread without manually
    // collapsing the keyboard (Apple Messages / Google Messages convention).
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // v1.3.11 (F3) — single Clipboard channel for all bubble copy actions.
    // v1.27.0 (N4) — passe par [copyToClipboardSensitive] et non plus par `LocalClipboardManager` :
    // ce dernier n'expose pas `ClipDescription.EXTRA_IS_SENSITIVE`, donc Android 13+ affichait en
    // surimpression une vignette du texte copié — y compris pour un message issu du COFFRE, hors
    // de tout ce que le coffre protège. Cf. `THREAT-MODEL.md` I7 / N4.
    val copyMessageBody: (Message) -> Unit = { m ->
        val body = m.body.trim()
        if (body.isNotEmpty()) {
            context.copyToClipboardSensitive(label = "message", text = body)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val label = resources.getString(R.string.toast_copied)
            scope.launch { snackbarHost.showSnackbar(label) }
        }
    }
    // 2026-12-18 — la copie d'un numéro, une seule fois : la fenêtre Détails, les destinataires d'un message, et
    // « Copier le numéro » du menu ⋮. Même canal, marqué sensible (N4).
    val copierUnNumero: (String) -> Unit = { numero ->
        context.copyToClipboardSensitive(label = "phone", text = numero)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // v1.7.1 — Translation feature delegated to the system. After ML Kit was
    // removed in v1.7.0 (FLOSS compliance for F-Droid — MR !38458), we don't
    // ship an in-app translator anymore : the user picks their preferred
    // translation app via ACTION_PROCESS_TEXT (Google Translate, DeepL,
    // Aves Translate, LibreTranslate…). The system shows its standard chooser,
    // so the user stays in control of which app gets the message body.
    //
    // Security : we pass `EXTRA_PROCESS_TEXT_READONLY = true` so the receiving
    // app cannot modify the original text. Empty / blank bodies are filtered
    // out — no point opening a chooser with nothing to translate.
    //
    // No `resolveActivity` check any more: it needed a `<queries>` for
    // PROCESS_TEXT, and that declaration also put every app declaring a text
    // action into the selection toolbar of every field (see the manifest). The
    // chooser runs in the system, sees every app, and says itself when none
    // can take the text.
    val translateMessageExternal: (Message) -> Unit = { m ->
        val body = m.body.trim()
        if (body.isNotEmpty()) {
            val intent = Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, body)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            context.startActivity(Intent.createChooser(intent, null))
        }
    }

    // v1.3.11 (F4) — phone number tapped inside any bubble body / caption opens the
    // [PhoneActionsDialog] hosted below. Single state owned by ThreadScreen so we don't
    // multiply dialog instances across hundreds of bubbles in a busy thread.
    var pickingPhoneNumber by remember { mutableStateOf<String?>(null) }
    val onPhoneClick: (String) -> Unit = { pickingPhoneNumber = it }
    // 2027-01-02 — une adresse postale touchée dans une bulle : l'application de cartes du téléphone.
    val onAddressClick: (String) -> Unit = { adresse ->
        if (!com.filestech.sms.ui.components.ouvrirLaCarte(context, adresse)) {
            scope.launch { snackbarHost.showError(resources.getString(R.string.address_no_map_app)) }
        }
    }
    // 2026-12-01 — garde-fou au toucher d'un lien (`LienTouche`) : le lien qui attend une confirmation, et si son
    // message est signalé. `remember`, comme `pdfPret` plus bas : la rotation ne recrée pas l'activité
    // (`configChanges`), et après la mort du processus la fenêtre ne doit pas revenir seule — avant l'écran de
    // verrouillage, ou par-dessus une conversation du Coffre refermé (relecture du câblage).
    var lienEnAttente by remember { mutableStateOf<String?>(null) }
    var lienSignale by remember { mutableStateOf(false) }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val ouvrirLien: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }
            .onFailure { timber.log.Timber.w(it, "Lien non ouvert : aucun navigateur ?") }
    }
    val onUrlClick: (String, Boolean) -> Unit = { url, signale ->
        // Même réglage que la détection des arnaques : coupée, le lien s'ouvre comme avant.
        val avis = if (state.smishingDetectionEnabled) {
            com.filestech.sms.domain.smishing.LienTouche.avis(url, signale)
        } else {
            null
        }
        if (avis == null) {
            ouvrirLien(url)
        } else {
            lienSignale = signale
            lienEnAttente = url
        }
    }
    // v1.3.11 (F5) — message being forwarded. Non-null = open the picker sheet. The
    // selected destination conversation (or new-recipient flow) consumes the staged
    // payload via [IncomingShareHolder] which the dest [ThreadViewModel] picks up at
    // open through `consumeIncomingShareIfAny`.
    var forwardingMessage by remember { mutableStateOf<Message?>(null) }

    // 2026-12-01 — le message dont le signalement au 33700 attend sa confirmation.
    var signalement33700Cible by remember { mutableStateOf<Message?>(null) }

    var menuOpen by remember { mutableStateOf(false) }
    // 2026-11-06 (issue #76) — la visionneuse des photos est tenue par l'ÉCRAN : une bulle sort de la
    // composition dès que la liste défile, et la visionneuse se serait fermée avec elle.
    val ouverture = rememberOuvertureDesPiecesJointes()
    // 2026-11-30 (courriel d'un utilisateur) — ouvrir, partager ou enregistrer une pièce jointe hors de SMS Tech,
    // par le menu ⋮ de sa bulle ; confirmation dans le coffre. Cf. `SortieDesPiecesJointes`.
    val sortie = rememberSortieDesPiecesJointes(
        dansLeCoffre = state.conversation?.inVault == true,
        onEnregistrer = viewModel::enregistrerPieceJointe,
        onEnregistrementOrphelin = viewModel::abandonnerEnregistrement,
        onFichierAbsent = viewModel::signalerPieceJointeAbsente,
    )
    // Le coffre se referme (en `onStop`, cf. plus haut) : une demande encore à choisir ou à confirmer est annulée.
    // Un enregistrement DÉJÀ confirmé, dont le sélecteur de documents est ouvert, va à son terme : c'est ce
    // sélecteur qui fait passer l'application en arrière-plan, et l'utilisateur a confirmé coffre ouvert.
    LaunchedEffect(vaultHidden) {
        if (vaultHidden) {
            sortie.annuler()
            // 2026-12-01 — une confirmation de signalement au 33700 ne survit pas à la fermeture du Coffre.
            signalement33700Cible = null
            // 2026-12-01 (relecture du câblage) — ni la confirmation d'un lien touché, ni la fenêtre d'un numéro
            // touché : elles montreraient l'adresse ou le numéro d'un message du Coffre refermé.
            lienEnAttente = null
            pickingPhoneNumber = null
        }
    }
    // 2026-12-01 — ni à l'entrée en session leurre, où rien ne sort de l'application, ni au passage de la conversation
    // au Coffre : la confirmation n'aurait plus rien à faire, et « Signaler » ne ferait rien sans le dire.
    val auCoffre = state.conversation?.inVault == true
    LaunchedEffect(state.isPanicDecoy, auCoffre) {
        if (state.isPanicDecoy || auCoffre) signalement33700Cible = null
    }
    var detailsOpen by remember { mutableStateOf(false) }
    // v1.11.0 — Sujet 5 apparence : dialog ouvert depuis l'overflow menu.
    var appearanceOpen by remember { mutableStateOf(false) }
    // v1.28.3 — nommer le groupe (menu du fil).
    var renameOpen by remember { mutableStateOf(false) }
    var sonnerieOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Message?>(null) }
    // v1.28.6 — message dont un extrait est en cours de sélection (appui long ou menu ⋮).
    var textSelectionTarget by remember { mutableStateOf<Message?>(null) }
    var askBlock by remember { mutableStateOf(false) }
    // v1.3.0 — état des dialogs/sheets de réaction emoji.
    //   `pickingReactionFor` non-null = bottom-sheet quick-pick affiché pour ce message.
    //   `customReactionFor` non-null = dialog TextField "Plus" affiché pour ce message.
    var pickingReactionFor by remember { mutableStateOf<Long?>(null) }
    var customReactionFor by remember { mutableStateOf<Long?>(null) }
    // v1.3.1 — premier envoi de réaction par SMS : on garde la demande tant que
    // l'utilisateur n'a pas validé le dialog de confirmation. `null` = pas de dialog ouvert.
    // Le messageId est porté pour permettre au ViewModel de re-vérifier l'état au moment du
    // confirm (anti-race F4 : l'user a pu changer/retirer la réaction entre temps).
    var reactionConfirmRequest by remember { mutableStateOf<ThreadViewModel.Event.RequestReactionConfirm?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var attachmentSheetOpen by remember { mutableStateOf(false) }
    // Audit R3 (v1.14.8) — Retry d'un message FAILED avec errorCode WATCHDOG_TIMEOUT
    // peut produire un doublon (le radio a peut-être livré, on n'a juste pas reçu le
    // broadcast de confirmation). On confirme via dialog avant retry. SYNCHRONOUS reste
    // un retry direct sans dialog (le radio a rejeté l'envoi, pas de risque doublon).
    var pendingRetryWatchdog by remember { mutableStateOf<Message?>(null) }
    // 2026-11-15 (issue #76) — PDF exporté, en attente du choix « Ouvrir » ou « Partager ». `remember`
    // suffit à la rotation : `MainActivity` déclare `configChanges` (orientation, taille…), l'activité n'est
    // pas recréée. Après la mort du processus, la fenêtre ne revient pas, comme la visionneuse de photos :
    // l'export d'une conversation du Coffre ne doit pas se rouvrir tout seul.
    var pdfPret by remember { mutableStateOf<ThreadViewModel.Event.PdfReady?>(null) }
    // v1.15.1 — Flow Programmer un SMS : 2 étapes (DatePicker puis TimePicker).
    // `scheduleStep` null = aucun picker ouvert ; "date" = DatePicker actif ;
    // "time" = TimePicker actif (date déjà choisie, stockée dans scheduledEpochMidnight).
    var scheduleStep by remember { mutableStateOf<String?>(null) }
    var scheduledEpochMidnight by remember { androidx.compose.runtime.mutableLongStateOf(0L) }

    // v1.2.4 audit U12: scroll-to-bottom on new messages only when the user is already at
    // the bottom — preserves their reading position higher up the thread. The first paint
    // is a special case: opening a conversation must land on the most recent message, not
    // the start. We track `initialScrollDone` to discriminate the two.
    var initialScrollDone by remember { mutableStateOf(false) }
    // v1.24.0 — `LazyListItemInfo.index` et l'argument de `scrollToItem` vivent dans l'espace
    // d'index GLOBAL du LazyColumn, où l'item « charger plus ancien » occupe la position 0 quand
    // il est affiché. `state.messages[i]` est donc à l'index global `i + headOffset`. Confondre
    // les deux ciblait l'avant-dernier message au lieu du dernier.
    val headOffset = if (state.hasMoreMessages) 1 else 0
    val bottomItemIndex = state.messages.lastIndex + headOffset
    val isAtBottom by remember {
        androidx.compose.runtime.derivedStateOf {
            val li = listState.layoutInfo.visibleItemsInfo.lastOrNull()
            li == null || li.index >= bottomItemIndex - 1
        }
    }
    // Audit R4 (v1.14.8) — Compteur de messages non-vus apparus pendant que l'user était
    // scrollé vers le haut. Affiche un chip "↓ N nouveau(x)" cliquable en bas-droite.
    // Sans ça, un message arrivait silencieusement et restait invisible.
    //
    // v1.24.0 (finding A) — le suivi se fait par **id**, plus par index. Avec la fenêtre
    // glissante, charger des messages plus anciens les insère EN TÊTE et décale tous les index :
    // une soustraction d'index compterait alors comme "non vus" des messages que l'utilisateur a
    // déjà lus, voire afficherait un nombre absurde. L'id du dernier message vu est stable quoi
    // qu'il arrive à la fenêtre.
    var lastSeenMessageId by remember { androidx.compose.runtime.mutableLongStateOf(-1L) }
    val unseenCount by remember {
        androidx.compose.runtime.derivedStateOf {
            if (lastSeenMessageId < 0L) {
                0
            } else {
                val seenIndex = state.messages.indexOfLast { it.id == lastSeenMessageId }
                // -1 = le message vu est sorti de la fenêtre par le haut (purge, suppression) :
                // tout ce qui reste est postérieur, donc rien à signaler comme non vu.
                if (seenIndex < 0) 0 else state.messages.lastIndex - seenIndex
            }
        }
    }
    val newestMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(isAtBottom, newestMessageId) {
        if (isAtBottom && newestMessageId != null) lastSeenMessageId = newestMessageId
    }
    // v1.24.0 (finding A) — déclenché par l'id du dernier message, PAS par `size`. Charger des
    // messages plus anciens augmente `size` : avec l'ancienne clé, chaque « charger plus ancien »
    // aurait rejeté l'utilisateur en bas du fil, exactement au moment où il remonte l'historique.
    LaunchedEffect(newestMessageId) {
        if (newestMessageId == null) return@LaunchedEffect
        if (!initialScrollDone) {
            // Non-animated for first paint — animateScrollToItem from index 0 with hundreds
            // of items is visibly choppy.
            listState.scrollToItem(bottomItemIndex)
            initialScrollDone = true
            lastSeenMessageId = newestMessageId
        } else if (isAtBottom) {
            listState.animateScrollToItem(bottomItemIndex)
            lastSeenMessageId = newestMessageId
        }
    }
    // 2026-12-01 — un bandeau (arnaque, « nouveau numéro ») calculé APRÈS l'affichage allonge la bulle la plus récente
    // vers le bas, et restait sous le bord de l'écran (mesuré sur l'émulateur : fil plus haut que l'écran, dernier
    // message signalé). En bas du fil, on y reste.
    val bandeauSousLePlusRecent = newestMessageId != null &&
        (newestMessageId in state.nouveauNumero || state.smishingVerdicts.containsKey(newestMessageId))
    LaunchedEffect(bandeauSousLePlusRecent) {
        if (bandeauSousLePlusRecent && initialScrollDone && isAtBottom) listState.animateScrollToItem(bottomItemIndex)
    }

    // v1.24.0 — ré-ancrage explicite au « charger plus ancien ».
    //
    // Compose ne ré-ancre par clé que dans une fenêtre d'environ 130 items autour du premier
    // visible (`NearestRangeKeyIndexMap`). Un prepend de PAGE_SIZE = 200 dépasse cette portée :
    // `findIndexByKey` ne retrouve pas la clé, garde l'index inchangé, et l'utilisateur est
    // téléporté 200 messages en arrière — exactement quand il remonte son historique. On mémorise
    // donc le message en tête d'écran et son décalage, et on restaure la position nous-mêmes.
    var pendingAnchor by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    val oldestMessageId = state.messages.firstOrNull()?.id
    LaunchedEffect(oldestMessageId) {
        val (anchorId, anchorOffset) = pendingAnchor ?: return@LaunchedEffect
        val index = state.messages.indexOfFirst { it.id == anchorId }
        if (index >= 0) {
            listState.scrollToItem(index + headOffset, -anchorOffset)
            pendingAnchor = null
        }
    }

    // v1.28.3 (F21) — gabarits resolus au niveau COMPOSABLE, et non via `LocalContext` dans le
    // collecteur : un `Context` capture dans une lambda non composable ne suit pas les changements
    // de configuration. Meme parti pris que `ScheduledMessagesScreen`, ou le commentaire d'origine
    // de cette regle est ecrit.
    val partialFmt = stringResource(R.string.send_partial)
    val partialBlockedFmt = stringResource(R.string.send_partial_blocked)

    LaunchedEffect(Unit) {
        viewModel.onConversationOpened()
        viewModel.events.collect { e ->
            when (e) {
                // v1.3.7 — branche le `isError` du Event vers le `SnackbarVisuals` custom
                // pour que le `SnackbarHost` ci-dessous puisse colorer rouge vs slate-blue.
                is ThreadViewModel.Event.ShowSnackbar -> snackbarHost.showSnackbar(
                    SmsTechSnackbarVisuals(message = e.message, isError = e.isError),
                )
                // 2026-11-15 (issue #76) — ouvrir OU partager, au choix : cf. [FenetrePdfPret].
                is ThreadViewModel.Event.PdfReady -> pdfPret = e
                // v1.3.7 — un échec d'envoi est par définition une erreur → rouge.
                //
                // v1.28.3 (F21) — le refus pour cause de blocage se dit à part. « Échec de
                // l'envoi » laisserait croire à une panne passagère, alors que rien ne repartira
                // tant que l'utilisateur n'aura pas débloqué le numéro qu'il a lui-même bloqué.
                is ThreadViewModel.Event.SendError -> snackbarHost.showError(
                    resources.getString(
                        when (e.error) {
                            is AppError.RecipientBlocked -> R.string.error_send_recipient_blocked
                            // v1.28.3 (audit global B-1) — la bulle rouge d'un MMS ne se relançait
                            // pas d'ici ; le dire valait mieux qu'un « Échec » qui fait recommencer.
                            // 2026-12-23 — un MMS à un seul destinataire se relance désormais ; ce
                            // refus ne reste que si une pièce jointe a disparu du stockage.
                            is AppError.MmsRetryUnsupported -> R.string.error_retry_mms_unsupported
                            is AppError.GroupEchoRetryUnsupported -> R.string.error_retry_group_echo
                            else -> R.string.error_send_failed
                        },
                    ),
                )
                // v1.28.3 (F21) — envoi partiel. Rouge aussi : quelque chose n'est pas arrivé,
                // et le message est d'autant plus nécessaire que le brouillon, lui, a bien été
                // effacé. Le motif « bloqué » est dit à part, parce qu'il n'appelle pas la même
                // action — attendre le réseau ne débloquera personne.
                is ThreadViewModel.Event.PartialSend -> snackbarHost.showError(
                    if (e.blocked > 0 && e.failed == 0) {
                        partialBlockedFmt.format(e.sent, e.blocked)
                    } else {
                        partialFmt.format(e.sent, e.failed + e.blocked)
                    },
                )
                // 2026-11-14 — le message est parti dans la conversation des membres non bloqués : même geste que
                // le transfert vers une conversation existante, ce fil est remplacé par celle-là.
                is ThreadViewModel.Event.OuvrirConversation -> onForwardToConversation(e.conversationId)
                // 2026-12-01 — le fil du 33700 PAR-DESSUS celui-ci, qui reste derrière (Retour ramène au SMS signalé).
                // Seulement au premier plan : pendant une transition vers un autre écran, la navigation viserait le
                // mauvais écran (même garde que la fermeture du Coffre, plus haut).
                is ThreadViewModel.Event.OuvrirParDessus ->
                    threadNavOwner.lifecycle.withResumed { onOpenConversation(e.conversationId) }
                is ThreadViewModel.Event.OpenAddContact -> {
                    val intent = Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
                        type = ContactsContract.Contacts.CONTENT_ITEM_TYPE
                        putExtra(ContactsContract.Intents.Insert.PHONE, e.rawNumber)
                    }
                    runCatching { context.startActivity(intent) }
                }
                is ThreadViewModel.Event.OpenCreateContact -> {
                    // Fiche vierge pré-remplie (ACTION_INSERT) — évite le sélecteur système
                    // et le défilement jusqu'à "créer un nouveau contact".
                    ContactIntents.createContact(context, e.rawNumber)
                }
                is ThreadViewModel.Event.OpenDialer -> {
                    val intent = Intent(Intent.ACTION_DIAL, "tel:${Uri.encode(e.rawNumber)}".toUri())
                    runCatching { context.startActivity(intent) }
                }
                is ThreadViewModel.Event.RequestReactionConfirm -> {
                    // X5 audit v1.3.1 — si un dialog est déjà ouvert (l'user n'a pas
                    // encore validé/annulé), on ignore silencieusement le 2ᵉ event pour
                    // ne pas écraser silencieusement l'intention en cours (le user verrait
                    // un autre emoji/contact que celui qu'il vient de toucher). Le badge
                    // local de la 2ᵉ réaction est déjà posé (côté repo), donc l'état UI
                    // reste cohérent ; seule la dispatch SMS est ignorée pour cette pose,
                    // ce qui est cohérent avec la sémantique "1 confirm = 1 envoi".
                    if (reactionConfirmRequest == null) {
                        reactionConfirmRequest = e
                    }
                }
            }
        }
    }

    // v1.28.3 — la règle de titre vit sur le modèle (nom choisi > nom résolu > numéros).
    val title = state.conversation?.title.orEmpty()
    // v1.23.x — numéro en sous-titre de l'en-tête pour une conversation 1-to-1 QUI A un nom de
    // contact (sinon le titre EST déjà le numéro, inutile de le répéter). Permet de voir tout de
    // suite quel numéro on a ouvert (ex. distinguer un numéro FR d'un numéro étranger).
    val headerSubtitleNumber = state.conversation
        ?.takeIf { it.displayName != null && it.addresses.size == 1 }
        ?.addresses?.firstOrNull()?.raw
    val canCall = state.conversation?.addresses?.size == 1

    // #8 contextual reply — index messages by id so each bubble can resolve its quoted target
    // in O(1) during recomposition. `remember(state.messages)` cap rebuilds to the actual list
    // identity changes (the Flow emits a fresh list when Room invalidates, but pure UI ticks
    // — playback ticker, draft typing — do not re-run this).
    val youLabel = stringResource(R.string.chat_you)
    val deletedLabel = stringResource(R.string.thread_reply_deleted)
    val contactDisplayName = state.conversation?.displayName
    val messageById = remember(state.messages) {
        state.messages.associateBy { it.id }
    }
    fun previewOf(tgt: Message): ReplyQuotePreview = ReplyQuotePreview(
        senderLabel = if (tgt.isOutgoing) youLabel else (contactDisplayName ?: tgt.address),
        body = tgt.body.take(140),
        isFromSelf = tgt.isOutgoing,
    )
    // v1.24.0 (finding A) — avec la fenêtre glissante, la cible d'une citation peut être hors
    // de la tranche chargée. Sans ce repli, la bulle afficherait « message supprimé » alors que
    // le message existe toujours. Les cibles manquantes sont résolues une fois, à la demande.
    val missingQuoteIds = remember(state.messages, state.quotedOutsideWindow) {
        state.messages.mapNotNull { it.replyToMessageId }
            .filterTo(mutableSetOf()) { it !in messageById && it !in state.quotedOutsideWindow }
    }
    LaunchedEffect(missingQuoteIds) {
        if (missingQuoteIds.isNotEmpty()) viewModel.ensureQuotedResolved(missingQuoteIds)
    }
    fun previewFor(msg: Message): ReplyQuotePreview? {
        val tgtId = msg.replyToMessageId ?: return null
        val tgt = messageById[tgtId] ?: state.quotedOutsideWindow[tgtId]
            ?: return ReplyQuotePreview(senderLabel = "—", body = deletedLabel, isFromSelf = false)
        return previewOf(tgt)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (headerSubtitleNumber != null) {
                        Column {
                            Text(
                                title,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                headerSubtitleNumber,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    } else if (state.conversation?.isGroup == true) {
                        // v1.28.3 — l'icône « groupe » en tête du fil, comme dans la liste.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.Group,
                                contentDescription = stringResource(R.string.group_avatar_cd),
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                title,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(title)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (canCall) {
                        IconButton(onClick = { viewModel.requestCall() }) {
                            Icon(
                                Icons.Outlined.Phone,
                                contentDescription = stringResource(R.string.action_call),
                            )
                        }
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.action_more),
                        )
                    }
                    val programmable = state.envoiDans == null && !state.isSending &&
                        (state.draft.isNotBlank() || state.pendingAttachments.isNotEmpty())
                    ThreadActionsMenu(
                        expanded = menuOpen,
                        hasContact = state.hasContact,
                        exportPossible = state.messages.isNotEmpty() && !state.isExporting,
                        // v1.12.0 — vault overflow item, masqué en PanicDecoy.
                        inVault = state.conversation?.inVault == true,
                        onMoveVault = if (state.isPanicDecoy) null else {
                            {
                                menuOpen = false
                                viewModel.moveCurrentConversationToVault(
                                    intoVault = state.conversation?.inVault != true,
                                )
                            }
                        },
                        onDismiss = { menuOpen = false },
                        onCreateContact = { menuOpen = false; viewModel.requestCreateContact() },
                        onAddContact = { menuOpen = false; viewModel.requestAddContact() },
                        onDetails = { menuOpen = false; detailsOpen = true },
                        // 2026-12-18 (Santiago) — le numéro d'une conversation à deux, sans passer par Détails.
                        onCopyNumber = state.conversation?.addresses?.singleOrNull()?.raw?.let { numero ->
                            {
                                menuOpen = false
                                copierUnNumero(numero)
                                val label = resources.getString(R.string.toast_copied)
                                scope.launch { snackbarHost.showSnackbar(label) }
                            }
                        },
                        onMedia = { menuOpen = false; onOpenMedia() },
                        onExportPdf = { menuOpen = false; viewModel.exportToPdf() },
                        onAppearance = { menuOpen = false; appearanceOpen = true },
                        // 2026-12-24 — absent en session leurre, et au Coffre, qui ne notifie rien.
                        onSonnerie = if (state.isPanicDecoy || state.conversation?.inVault != false) {
                            null
                        } else {
                            { menuOpen = false; sonnerieOpen = true }
                        },
                        onRename = if (state.conversation?.isGroup == true) {
                            { menuOpen = false; renameOpen = true }
                        } else {
                            null
                        },
                        // 2026-12-18 (courriel du 2026-12-17) — absent en session leurre et au Coffre.
                        archivage = state.conversation
                            ?.takeUnless { state.isPanicDecoy || it.inVault }
                            ?.let { conv ->
                                EntreeArchive(archivee = conv.archived) {
                                    menuOpen = false
                                    viewModel.archiverLaConversation(archiver = !conv.archived)
                                }
                            },
                        onBlock = { menuOpen = false; askBlock = true },
                        onDelete = { menuOpen = false; askDelete = true },
                        // v1.15.1 — Programmer le draft pour plus tard. Grisé tant qu'il
                        // n'y a rien à programmer — évite le tunnel date/heure → snackbar
                        // "Tape un message avant" frustrant.
                        // v1.26.0 — une pièce jointe suffit désormais, même sans texte : un MMS
                        // ne portant qu'une image est un envoi normal, et la programmation les
                        // transporte maintenant. Auparavant ce test ne regardait que le texte, si
                        // bien qu'on pouvait programmer un message avec photo et voir partir le
                        // texte seul.
                        // 2026-12-06 — grisé aussi pendant le décompte « Annuler l'envoi » et pendant un envoi :
                        // le brouillon affiché est alors celui qui part (cf. `ThreadViewModel.scheduleSend`).
                        onScheduleSend = if (programmable) {
                            {
                                menuOpen = false
                                scheduleStep = "date"
                            }
                        } else {
                            null
                        },
                    )
                },
            )
        },
        snackbarHost = {
            // v1.3.7 — branchement bi-couleur cohérent avec le système de marque :
            //   - confirmations positives (`isError = false`, défaut) → fond slate-blue
            //     `inverseSurface` (override de marque, cf. `Color.kt:SnackbarBg = BrandBlue`).
            //   - notifications d'échec (`isError = true`, posé par les call sites
            //     d'erreur via `showError` ou `Event.ShowSnackbar(isError = true)`) →
            //     fond [BrandDanger] (`#C62828`), le rouge fort utilisé partout dans
            //     l'app pour les destructives. Volontairement PAS `errorContainer`
            //     Material 3 qui est pâle en light mode. v1.9.0 — extrait dans
            //     `ui.components.SmsTechSnackbarHost` pour partage cross-écrans.
            SmsTechSnackbarHost(snackbarHost)
        },
        bottomBar = {
            Column {
                // #8 contextual reply chip — renders above the composer when a reply is armed.
                // Cancelling drops the target without sending; sending the message clears it
                // automatically through `ThreadViewModel.doSend`.
                state.replyingTo?.let { target ->
                    ComposerReplyChip(
                        preview = previewOf(target),
                        onCancel = viewModel::cancelReply,
                    )
                }
                // v1.3.4 — bande staging des pièces jointes empilées (image / vidéo /
                // fichier). Affichée si non vide. Chaque chip a un X pour retirer la
                // PJ + supprimer son fichier cache. Tap sur Envoyer dans le composer
                // ci-dessous = 1 MMS multipart (texte + toutes les PJ).
                if (state.pendingAttachments.isNotEmpty()) {
                    com.filestech.sms.ui.components.PendingAttachmentsBar(
                        pending = state.pendingAttachments.map { p ->
                            com.filestech.sms.ui.components.PendingAttachmentChipData(
                                id = p.file.absolutePath, // String stable (M4)
                                file = p.file,
                                mimeType = p.mimeType,
                                displayName = p.displayName,
                            )
                        },
                        onRemove = { id -> viewModel.removePendingAttachment(id) },
                    )
                }
                // 2026-12-01 — dans le fil du 33700, les réponses prêtes du signalement en cours (jamais en session
                // leurre : cf. ThreadViewModel).
                state.reponses33700?.let { reponses ->
                    com.filestech.sms.ui.components.ReponsesAu33700(
                        reponses = reponses,
                        onUtiliser = viewModel::utiliserReponse33700,
                        onTerminer = viewModel::terminerSignalement33700,
                    )
                }
                // 2026-11-10 (v1.30.1) — la SIM d'envoi, juste au-dessus du composeur : le texte, les pièces
                // jointes et le vocal partent tous par elle. Rien du tout avec une seule SIM. Placée ici, comme
                // la bande des pièces jointes, elle monte avec le clavier (`imePadding` du composeur).
                ChoixDeSimComposeur(sims = state.sims, simEnvoi = state.simEnvoi, onChoisir = viewModel::choisirSim)
                // 2026-12-06 — « Annuler l'envoi » : le décompte, au-dessus du composeur figé.
                state.envoiDans?.let { secondes ->
                    BandeauAnnulerEnvoi(secondes = secondes, onAnnuler = viewModel::annulerEnvoi)
                }
                ComposerBar(
                    aides = AidesDeSaisie(
                        fige = state.envoiDans != null,
                        reponses = reponsesRapides,
                        onReponse = viewModel::insererReponseRapide,
                    ),
                    voice = state.voice,
                    playback = playbackState,
                    draft = state.draft,
                    segments = state.segments,
                    isSendingVoice = state.isSendingVoice,
                    isSending = state.isSending,
                    hasPendingAttachments = state.pendingAttachments.isNotEmpty(),
                    onDraftChanged = viewModel::updateDraft,
                    onSendText = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.send()
                        // v1.3.11 (F1) — drop focus + hide IME so the freshly-sent
                        // message becomes visible at the bottom of the thread.
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                    onStartRecording = viewModel::startVoiceRecording,
                    onStopRecording = viewModel::stopVoiceRecording,
                    onCancelRecording = viewModel::discardVoiceDraft,
                    onTogglePreview = viewModel::togglePreviewPlayback,
                    onSeekPreview = viewModel::seekPreviewTo,
                    onDiscardDraft = viewModel::discardVoiceDraft,
                    onSendVoice = {
                        viewModel.sendVoiceMms()
                        // v1.3.11 (F1) — symmetrical retract for voice MMS dispatch.
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                    onAttachClick = { attachmentSheetOpen = true },
                    onMicPermissionDenied = {
                        // v1.3.7 — refus de permission = erreur utilisateur visible → rouge.
                        scope.launch {
                            snackbarHost.showError(
                                resources.getString(R.string.voice_permission_denied),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        // Audit P-Q8 (v1.2.0): `formatters` is already declared at function scope (above the
        // Scaffold). Re-declaring it here forced a fresh allocation on every Scaffold-body
        // recomposition — wasted work given the formatters are stateless cached singletons.
        val todayLabel = stringResource(R.string.date_today)
        val yesterdayLabel = stringResource(R.string.date_yesterday)
        // v1.6.1 (audit PERF-04) — pré-calcul des séparateurs de jour HORS du lambda
        // `itemsIndexed`. Avant : `sameDay` + `daySeparatorLabel` allouaient 3 Calendar
        // par message visible (≈ 600 allocations sur thread de 200 msgs au premier rendu)
        // ET re-couraient à chaque recomposition partielle (mise à jour `read` d'un
        // message). Désormais : un seul `remember(state.messages, todayLabel,
        // yesterdayLabel)` recalcule la liste de labels (`null` = pas de séparateur, sinon
        // le label localisé prêt à afficher). Le bloc se reconstruit uniquement quand la
        // liste change OU si la langue change (todayLabel/yesterdayLabel sont keys).
        val daySeparatorLabels: List<String?> = remember(
            state.messages, todayLabel, yesterdayLabel,
        ) {
            state.messages.mapIndexed { index, msg ->
                val prev = state.messages.getOrNull(index - 1)
                if (prev == null || !sameDay(prev.date, msg.date)) {
                    formatters.daySeparatorLabel(
                        timestampMillis = msg.date,
                        todayLabel = todayLabel,
                        yesterdayLabel = yesterdayLabel,
                    )
                } else null
            }
        }
        // v1.18.0 — Bundle de callbacks stable réutilisé par chaque item. Capture les setters
        // `var by remember` (pendingDelete, pickingReactionFor, forwardingMessage,
        // pendingRetryWatchdog) + les références ViewModel + les lambdas locales. Recréé
        // uniquement si viewModel change (singleton scope ViewModel — donc 1 fois par
        // composition de ThreadScreen). Référence stable → Compose peut skipper la
        // recomposition des items dont le `msg` n'a pas changé.
        // 2026-11-12 (issue #87) — les messages dont l'heure et l'état ont été demandés, cf. [HeuresRevelees].
        val heuresRevelees = remember(conversationId) { HeuresRevelees() }
        val itemActions = remember(viewModel) {
            ThreadMessageItemActions(
                onTogglePlayback = { audio -> viewModel.togglePlayback(audio.localUri, audio.toPlaybackUri()) },
                onSeekPlayback = viewModel::seekPlaybackTo,
                onOpenAttachment = ouverture::ouvrir,
                onTapFailed = { msg ->
                    // Audit R3 (v1.14.8) — WATCHDOG_TIMEOUT → confirmation dialog (risque doublon).
                    // SYNCHRONOUS = rejeté radio, retry direct sans risque.
                    if (msg.errorCode == SendErrorCode.WATCHDOG_TIMEOUT) {
                        pendingRetryWatchdog = msg
                    } else {
                        viewModel.retry(msg.id)
                    }
                },
                onDelete = { msg -> pendingDelete = msg },
                onReply = { msg -> viewModel.startReply(msg) },
                onReact = { msgId -> pickingReactionFor = msgId },
                // v1.4.1 — Tap-pour-retirer le badge autorisé uniquement sur incoming (la
                // réaction a été posée localement par l'user). Pour outgoing (Tapback fold du
                // destinataire), ignore (sinon désync : badge local disparaît mais reste chez
                // l'autre — convention iMessage).
                onRemoveReaction = { msg -> if (msg.isIncoming) viewModel.setReaction(msg.id, null) },
                onForward = { msg -> forwardingMessage = msg },
                onSortirPieceJointe = { msg, geste -> sortie.demander(geste, msg.attachments, msg.date) },
                onTranslate = { msg -> translateMessageExternal(msg) },
                onCopy = { msg -> copyMessageBody(msg) },
                onSelectText = { msg -> textSelectionTarget = msg },
                // v1.26.1 (audit F2) — bascule sur l'état courant du message.
                onToggleStar = { msg -> viewModel.toggleMessageStarred(msg.id, !msg.starred) },
                onPhoneClick = onPhoneClick,
                onAddressClick = onAddressClick,
                onUrlClick = onUrlClick,
                onShowRecipients = { msg -> viewModel.ouvrirDestinataires(msg) },
                onSignaler33700 = { msg -> signalement33700Cible = msg },
            )
        }
        // v1.22.0 (double SIM) — résolveur SIM (subId → libellé) calculé une fois pour tout le
        // fil. Retourne `null` en mono-SIM / permission absente / subId inconnu, donc aucun tag
        // n'apparaît dans ces cas. Lambda stable (mémoïsée) : passable aux items sans casser le
        // scoping de recomposition de [ThreadMessageItem].
        val simLabeler = rememberSimLabeler()
        // 2026-12-18 — avec TalkBack, chaque rafale dit qui l'a écrite, même à deux : cf. [etiquetteDExpediteur].
        val talkBack = talkBackActif()
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
        ) {
            // v1.24.0 (finding A) — tête de fenêtre. `key` stable pour que l'insertion des
            // messages plus anciens ne détruise pas la position de scroll.
            if (state.hasMoreMessages) {
                item(key = "load-older", contentType = "load-older") {
                    LoadOlderRow(
                        isLoading = state.isLoadingOlder,
                        remaining = (state.messageCount - state.messages.size).coerceAtLeast(0),
                        onClick = {
                            // Le premier item visible portant une clé Long est un message : c'est
                            // lui que l'utilisateur regarde, et sur lui qu'on se ré-ancrera.
                            pendingAnchor = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key is Long }
                                ?.let { (it.key as Long) to it.offset }
                            viewModel.loadOlder()
                        },
                    )
                }
            }
            itemsIndexed(
                state.messages,
                key = { _, m -> m.id },
                // Audit PERF-M1 (v1.14.8) — `contentType` indique au recycleur Compose que
                // les bulles audio / media / texte sont 3 layouts distincts. Sans ce hint
                // Compose tente de réutiliser des compositions incompatibles → allocations
                // forcées + jank sur scroll. 3 buckets stables = recyclage propre.
                contentType = { _, m ->
                    when {
                        m.audioAttachment != null -> "audio"
                        m.attachments.any { !it.isAudio } -> "media"
                        else -> "text"
                    }
                },
            ) { index, msg ->
                // v1.18.0 — Dispatcher extrait vers [ThreadMessageItem]. Avant : ~140 lignes
                // inline (audio / media / text bubble). Maintenant : 1 appel. Les valeurs
                // dérivées (showTimestamp, burstPosition, senderLabel) sont calculées DANS
                // l'item Composable, plus dans le scope LazyColumn. Recompositions
                // mieux scopées : un item ne re-compose que sur changement de SON msg / prev /
                // next, pas sur changement du state global du parent.
                ThreadMessageItem(
                    msg = msg,
                    prev = state.messages.getOrNull(index - 1),
                    next = state.messages.getOrNull(index + 1),
                    daySeparatorLabel = daySeparatorLabels.getOrNull(index),
                    // v1.28.4 — dans un groupe, la bulle nomme son expéditeur, pas le groupe.
                    conversationDisplayName = if (state.conversation?.isGroup == true) {
                        state.memberNames[msg.address] ?: msg.address
                    } else {
                        state.conversation?.displayName
                    },
                    // 2027-01-02 — la couleur de la conversation, sinon celle des réglages.
                    bubbleColorArgb = state.conversation?.bubbleColorArgb
                        ?.let(com.filestech.sms.ui.theme.BubbleColorPalette::actuelle)
                        ?: couleurDesReglages,
                    smishingReasons = state.smishingVerdicts[msg.id] ?: emptyList(),
                    playbackProvider = { playbackState },
                    repliedToPreview = previewFor(msg),
                    // v1.22.0 (double SIM) — tag SIM sur les messages REÇUS uniquement (la bulle
                    // du contact, cf. demande). Les sortants portent aussi un `sub_id` (SIM
                    // d'envoi par défaut) mais afficher "Vous · SIM 2" sur chaque burst sortant
                    // serait du bruit non sollicité.
                    simLabel = if (msg.isIncoming) simLabeler(msg.subId) else null,
                    nommerLExpediteur = state.conversation?.isGroup == true || talkBack,
                    montrerEnvoiGroupe = state.conversation?.isGroup == false,
                    heuresRevelees = heuresRevelees,
                    signalableAu33700 = viewModel.signalableAu33700(msg, state),
                    nouveauNumero = msg.id in state.nouveauNumero,
                    actions = itemActions,
                )
            }
        }
        // Audit R4 (v1.14.8) — Chip flottant "↓ N nouveau(x) message(s)" affiché en
        // bas-droite quand l'user est scrollé vers le haut ET que de nouveaux messages
        // sont arrivés. Tap → scroll animé + reset du compteur via le LaunchedEffect.
        if (!isAtBottom && unseenCount > 0 && state.messages.isNotEmpty()) {
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        listState.animateScrollToItem(bottomItemIndex)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            ) {
                Text(
                    text = androidx.compose.ui.res.pluralStringResource(
                        id = R.plurals.thread_unseen_messages,
                        count = unseenCount,
                        unseenCount,
                    ),
                )
            }
        }
        }
    }

    // Audit R3 (v1.14.8) — Dialog confirmation retry WATCHDOG_TIMEOUT (risque doublon).
    pendingRetryWatchdog?.let { msg ->
        AlertDialog(
            onDismissRequest = { pendingRetryWatchdog = null },
            title = { Text(stringResource(R.string.thread_retry_watchdog_title)) },
            text = { Text(stringResource(R.string.thread_retry_watchdog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    val id = msg.id
                    pendingRetryWatchdog = null
                    viewModel.retry(id)
                }) { Text(stringResource(R.string.thread_retry_watchdog_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRetryWatchdog = null }) {
                    Text(stringResource(R.string.thread_retry_watchdog_cancel))
                }
            },
        )
    }

    // v1.15.1 — DatePicker pour programmer un message. Date d'aujourd'hui min, pas de cap max.
    if (scheduleStep == "date") {
        val datePickerState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = System.currentTimeMillis(),
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { scheduleStep = null },
            confirmButton = {
                TextButton(onClick = {
                    val selected = datePickerState.selectedDateMillis
                    if (selected != null) {
                        scheduledEpochMidnight = selected
                        scheduleStep = "time"
                    } else {
                        scheduleStep = null
                    }
                }) { Text(stringResource(R.string.action_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { scheduleStep = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            androidx.compose.material3.DatePicker(
                state = datePickerState,
                title = { Text(stringResource(R.string.thread_schedule_date_title), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            )
        }
    }
    // v1.15.1 — TimePicker (étape 2) : compose la date choisie + l'heure pour obtenir l'epoch.
    if (scheduleStep == "time") {
        val timePickerState = androidx.compose.material3.rememberTimePickerState(
            initialHour = 9,
            initialMinute = 0,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { scheduleStep = null },
            title = { Text(stringResource(R.string.thread_schedule_time_title)) },
            text = {
                androidx.compose.material3.TimePicker(state = timePickerState)
            },
            confirmButton = {
                TextButton(onClick = {
                    // Combine date (millis at midnight UTC selon DatePicker) + heure/minute locales.
                    // DatePicker retourne l'epoch UTC à 00:00 — on rajoute le décalage local pour
                    // que l'heure choisie soit interprétée dans le fuseau de l'user.
                    val cal = java.util.Calendar.getInstance()
                    cal.timeInMillis = scheduledEpochMidnight
                    cal.timeZone = java.util.TimeZone.getTimeZone("UTC")
                    val year = cal.get(java.util.Calendar.YEAR)
                    val month = cal.get(java.util.Calendar.MONTH)
                    val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
                    val localCal = java.util.Calendar.getInstance().apply {
                        clear()
                        set(year, month, day, timePickerState.hour, timePickerState.minute, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }
                    val epochMs = localCal.timeInMillis
                    scheduleStep = null
                    viewModel.scheduleSend(epochMs)
                    // v1.25.3 (audit L10) — « Programmer » et non « Continuer » : c'est l'étape
                    // finale du sélecteur, elle valide l'envoi différé. `action_schedule`
                    // existait déjà en FR et EN, simplement jamais référencée.
                }) { Text(stringResource(R.string.action_schedule)) }
            },
            dismissButton = {
                TextButton(onClick = { scheduleStep = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // v1.3.11 (F4) — phone number actions dialog. Triggered from any bubble's
    // [MessageTextWithLinks] (text body or attachment caption) through the
    // [onPhoneClick] lambda built above.
    pickingPhoneNumber?.let { number ->
        com.filestech.sms.ui.components.PhoneActionsDialog(
            number = number,
            onDismiss = { pickingPhoneNumber = null },
            onSnack = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
        )
    }

    // 2026-12-01 — garde-fou au toucher d'un lien : où il mène vraiment, et pourquoi on demande. Annuler a le focus.
    lienEnAttente?.let { url ->
        // `avis` est pure : non nulle ici, puisqu'elle ne l'était pas au toucher (rotation comprise).
        val avis = remember(url, lienSignale) {
            com.filestech.sms.domain.smishing.LienTouche.avis(url, lienSignale)
        } ?: return@let
        // Le nom, sans caractères invisibles ni de sens, isolé de gauche à droite : un historique importé n'est pas
        // nettoyé à la réception (relecture du câblage), et la phrase ne doit pas pouvoir se retourner.
        val hote = android.text.BidiFormatter.getInstance()
            .unicodeWrap(avis.hote.stripInvisibleChars(), android.text.TextDirectionHeuristics.LTR)
        val lignes = listOf(stringResource(R.string.lien_destination, hote)) +
            avis.motifs.map { stringResource(texteDuMotif(it)) }
        DestructiveConfirmDialog(
            title = stringResource(R.string.lien_titre),
            message = lignes.joinToString("\n\n"),
            confirmLabel = stringResource(R.string.lien_ouvrir),
            onConfirm = {
                lienEnAttente = null
                ouvrirLien(url)
            },
            onDismiss = { lienEnAttente = null },
        )
    }

    // v1.28.6 — sélection libre d'un extrait, hors de la liste (cf. MessageTextSelectionDialog).
    textSelectionTarget?.let { msg ->
        com.filestech.sms.ui.components.MessageTextSelectionDialog(
            body = msg.body,
            onDismiss = { textSelectionTarget = null },
        )
    }

    // v1.3.11 (F5) — forward bottom-sheet. The order of operations matters:
    //   1. stageForward() posts the payload to IncomingShareHolder FIRST so it is in
    //      place by the time the destination ThreadViewModel hydrates.
    //   2. forwardingMessage is cleared BEFORE navigation so the sheet dismisses
    //      cleanly even if the user backs out of the dest screen.
    //   3. The caller's onForwardToConversation does pop+navigate so we don't stack a
    //      new thread on top of the source thread (cleaner back behaviour).
    // 2026-11-30 — choisir la pièce jointe d'un message qui en a plusieurs ; confirmer une sortie du coffre.
    FenetresDeSortie(sortie)

    // 2026-12-01 — rien ne part au 33700 sans cette confirmation.
    signalement33700Cible?.let { msg ->
        com.filestech.sms.ui.components.ConfirmationSignalement33700(
            onConfirmer = {
                signalement33700Cible = null
                viewModel.signalerAu33700(msg)
            },
            onAnnuler = { signalement33700Cible = null },
        )
    }

    forwardingMessage?.let { msg ->
        com.filestech.sms.ui.components.ForwardMessageSheet(
            currentConversationId = conversationId,
            onDismiss = { forwardingMessage = null },
            // 2026-11-20 — le dépôt porte sa destination : la conversation choisie, ou celle que « Nouveau message »
            // va créer. Sans elle, AppRoot le prenait pour un partage externe et l'effaçait (garde SEC-03).
            onPickConversation = { destId ->
                viewModel.stageForward(msg, destination = destId)
                forwardingMessage = null
                onForwardToConversation(destId)
            },
            onPickNewContact = {
                viewModel.stageForward(msg, destination = null)
                forwardingMessage = null
                onForwardToNewContact()
            },
        )
    }

    // v1.3.0 / v1.5.0 — Emoji reaction quick-pick sheet (multi-select)
    pickingReactionFor?.let { msgId ->
        // v1.5.0 — pre-load the message's existing reaction so the sheet opens with
        // it already selected. Lets the user add / remove an emoji from a multi
        // reaction without having to re-tap everything from scratch.
        val existingReaction = state.messages.firstOrNull { it.id == msgId }?.reactionEmoji
        com.filestech.sms.ui.components.EmojiReactionPickerSheet(
            onPicked = { emoji ->
                viewModel.setReaction(msgId, emoji)
                pickingReactionFor = null
            },
            onOpenCustom = {
                pickingReactionFor = null
                customReactionFor = msgId
            },
            onDismiss = { pickingReactionFor = null },
            currentReaction = existingReaction,
        )
    }
    // v1.3.0 — Emoji reaction custom dialog (bouton "Plus")
    customReactionFor?.let { msgId ->
        com.filestech.sms.ui.components.EmojiCustomDialog(
            onPicked = { emoji ->
                // v1.5.1 (audit U1) — le clavier système peut produire une chaîne
                // arbitrairement longue (ex. l'utilisateur tape 5+ emojis). On applique
                // ici le même cap que le picker quick-pick (MAX_REACTION_EMOJIS) pour
                // éviter qu'une réaction "custom" déforme le badge ou contourne le
                // contrat UX. Le découpage en clusters de graphèmes garantit qu'on ne
                // coupe pas une ZWJ family / drapeau / skin-tone au milieu.
                val capped = emoji
                    .splitGraphemeClusters()
                    .take(MAX_REACTION_EMOJIS)
                    .joinToString(separator = "")
                if (capped.isNotEmpty()) viewModel.setReaction(msgId, capped)
                customReactionFor = null
            },
            onDismiss = { customReactionFor = null },
        )
    }
    // v1.3.1 — dialog de confirmation du PREMIER envoi de réaction par SMS. Une fois la
    // case "Ne plus demander" cochée et validée, l'envoi sera silencieux les fois suivantes.
    // Le label destinataire pioche dans la conversation chargée ; en garde-fou (audit P5),
    // si la conversation n'est pas (encore) résolue, on rend "ce contact" plutôt que vide
    // pour ne jamais afficher un dialog sans destinataire visible.
    reactionConfirmRequest?.let { (messageId, emoji, nombreDeSms) ->
        val recipientLabel = state.conversation?.title?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.reaction_send_confirm_fallback_recipient)
        com.filestech.sms.ui.components.ReactionSendConfirmDialog(
            emoji = emoji,
            recipientLabel = recipientLabel,
            nombreDeSms = nombreDeSms,
            onConfirm = { neverAskAgain ->
                viewModel.confirmReactionSend(messageId, emoji, neverAskAgain)
                reactionConfirmRequest = null
            },
            onDismiss = { reactionConfirmRequest = null },
        )
    }

    pendingDelete?.let { msg ->
        DestructiveConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = stringResource(R.string.thread_confirm_delete_message),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                viewModel.deleteMessage(msg.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }

    if (attachmentSheetOpen) {
        AttachmentPickerSheet(
            onDismiss = { attachmentSheetOpen = false },
            onAttachmentPicked = { uri, kind ->
                viewModel.onAttachmentPicked(uri, kind)
            },
            onPreparerPriseDeVue = viewModel::preparerPriseDeVue,
            onPriseDeVueTerminee = viewModel::onPriseDeVueTerminee,
            onAppareilPhotoIntrouvable = viewModel::onAppareilPhotoIntrouvable,
        )
    }

    // Attachment confirmation dialog — v1.2.1 UX fix. The picker drops the file into the
    // staging slot, and the user explicitly validates here before any MMS dispatch. Cancel
    // deletes the cached copy.
    // v1.3.4 — le dialog modal `pendingAttachment` (v1.2.1) est SUPPRIMÉ au profit
    // d'une bande staging dans le composer (cf. `PendingAttachmentsBar` ci-dessous,
    // affichée dans `bottomBar` au-dessus du champ texte). L'utilisateur empile autant
    // de PJ qu'il veut, écrit éventuellement du texte, et tape Envoyer une seule fois
    // pour tout dispatcher en 1 MMS multipart.

    if (detailsOpen) {
        ConversationDetailsDialog(
            title = title,
            // v1.22.x — numéro affiché uniquement pour une conversation 1-to-1 (une seule
            // adresse). `singleOrNull` renvoie null pour un groupe → pas de ligne numéro.
            phoneNumber = state.conversation?.addresses?.singleOrNull()?.raw,
            // 2026-11-06 — même canal que la copie d'un message : marqué sensible (N4).
            onCopyNumber = copierUnNumero,
            participants = state.conversation?.addresses?.size ?: 0,
            messages = state.messageCount,
            firstAt = state.firstMessageAt,
            lastAt = state.lastMessageAt,
            formatters = formatters,
            onDismiss = { detailsOpen = false },
            // 2026-11-06 (issue #76) — un groupe liste ses membres ; les noms viennent de `memberNames`.
            membres = state.conversation?.takeIf { it.isGroup }?.addresses
                ?.map { it.raw to state.memberNames[it.raw] }
                .orEmpty(),
        )
    }
    // 2026-11-06 (issue #76) — les destinataires d'un message adressé à plusieurs.
    state.destinataires?.let { ui ->
        DestinatairesMmsDialog(
            ui = ui,
            noms = state.memberNames,
            onCopy = copierUnNumero,
            onOpenSettings = {
                viewModel.fermerDestinataires()
                onOpenSettings()
            },
            onDismiss = viewModel::fermerDestinataires,
        )
    }
    // v1.11.0 — Sujet 5 apparence : dialog couleur bulle + avatar.
    val conversationAPersonnaliser = state.conversation
    if (appearanceOpen && conversationAPersonnaliser != null) {
        com.filestech.sms.ui.components.AppearanceDialog(
            conversation = conversationAPersonnaliser,
            defaultBubbleColorArgb = couleurDesReglages,
            onDismiss = { appearanceOpen = false },
            onConfirm = { color, avatar ->
                viewModel.setAppearance(color, avatar)
                appearanceOpen = false
            },
        )
    }
    // 2026-11-06 (issue #76) — la photo touchée, affichée dans l'app.
    VisionneuseDesPiecesJointes(ouverture)
    // v1.28.3 — nommer le groupe.
    if (renameOpen) {
        com.filestech.sms.ui.components.RenameGroupDialog(
            current = state.conversation?.customName,
            onDismiss = { renameOpen = false },
            onConfirm = { nom ->
                viewModel.renameGroup(nom)
                renameOpen = false
            },
        )
    }
    if (sonnerieOpen) {
        SonnerieDeLaConversation(
            onDismiss = { sonnerieOpen = false },
            onMessage = { texte, echec ->
                scope.launch {
                    val message = resources.getString(texte)
                    if (echec) snackbarHost.showError(message) else snackbarHost.showSnackbar(message)
                }
            },
        )
    }
    if (askBlock) {
        // v1.25.3 (audit M18) — le corps du dialogue reprenait le titre de la conversation (un
        // nom ou un numéro) en guise d'explication : l'utilisateur confirmait un geste
        // irréversible sans jamais lire ce qu'il allait déclencher. Les ressources explicatives
        // existaient déjà et n'étaient utilisées nulle part.
        DestructiveConfirmDialog(
            title = stringResource(R.string.conversation_block_confirm_title),
            message = stringResource(R.string.conversation_block_confirm_body),
            confirmLabel = stringResource(R.string.action_block),
            confirmColor = com.filestech.sms.ui.theme.BrandBlocked,
            onConfirm = {
                askBlock = false
                // v1.2.5: block-from-detail now also removes the conversation so the user is
                // not left staring at the very thread they just blocked. List-level Block
                // (bottom sheet) keeps the block-only behaviour for users wanting to keep
                // the history.
                viewModel.blockSenders { onBack() }
            },
            onDismiss = { askBlock = false },
        )
    }
    if (askDelete) {
        DestructiveConfirmDialog(
            title = stringResource(R.string.conversations_delete_confirm_title),
            message = stringResource(R.string.conversations_delete_confirm_body),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                askDelete = false
                viewModel.deleteThisConversation { onBack() }
            },
            onDismiss = { askDelete = false },
        )
    }
    // v1.2.1: the "Confirm before broadcast" setting (Réglages → Envoi) drives every
    // outgoing path — SMS text, MMS voice, and MMS attachments. Toggle OFF → instant send
    // everywhere. Toggle ON → this dialog (for text), the voice confirm below, and the
    // attachment confirm below it. Three dialogs, one setting, consistent.
    //
    // ⚠️ v1.28.3 (F30) — ce commentaire a ÉTÉ FAUX de la v1.3.4 à la v1.28.2. Il renvoyait à un
    // « attachment confirm at the bottom of the file » qui n'existait plus : la v1.3.4 avait
    // retiré le dialogue de confirmation des pièces jointes au profit de la bande de staging du
    // composeur. Le remplacement était juste pour ce que faisait ce dialogue-là — valider un
    // fichier au moment du choix — mais il a emporté avec lui la confirmation d'ENVOI, sans que
    // personne le remarque, ce commentaire continuant d'affirmer le contraire. Le chemin média
    // est de nouveau couvert, par le dialogue ajouté plus bas.
    pdfPret?.let { pdf -> FenetrePdfPret(uri = pdf.uri, pages = pdf.pages, onFermer = { pdfPret = null }) }
    state.pendingSend?.let { body ->
        // v1.2.3 audit U10: Send is the positive primary action — autofocus + Button (heavier
        // weight) instead of two ambiguous TextButtons. Material 3 confirm-flow guideline.
        val sendFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            runCatching { sendFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingSend() },
            title = { Text(stringResource(R.string.settings_confirm_send_title)) },
            text = { Text(body) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = { viewModel.confirmPendingSend() },
                    modifier = Modifier.focusRequester(sendFocus),
                ) {
                    Text(stringResource(R.string.action_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPendingSend() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // 2026-11-14 (groupe de 56 sur le S24 de Patrice) — un MMS de groupe écarterait des membres bloqués, et partirait
    // dans une autre conversation : on le dit AVANT. Accepter envoie (sans seconde confirmation) ; annuler ne touche à
    // rien. Cf. [ThreadViewModel.EnvoiSansBloques].
    state.envoiSansBloques?.let { attente ->
        AlertDialog(
            onDismissRequest = { viewModel.annulerEnvoiSansBloques() },
            title = { Text(stringResource(R.string.thread_group_blocked_title)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.thread_group_blocked_body,
                        attente.servis,
                        attente.bloques.joinToString(", "),
                        attente.servis,
                    ),
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(onClick = { viewModel.confirmerEnvoiSansBloques() }) {
                    Text(stringResource(R.string.action_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.annulerEnvoiSansBloques() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // 2026-12-01 — le message reprend un code de vérification reçu il y a peu ailleurs : « envoie-moi le code que tu
    // viens de recevoir » est la demande de l'escroc qui prend un compte. Annuler a le focus ; « Envoyer quand même »
    // envoie sans seconde confirmation. Cf. [ThreadViewModel.CodeRepris].
    state.codeRepris?.let { attente ->
        DestructiveConfirmDialog(
            title = stringResource(R.string.thread_code_repris_title),
            message = stringResource(R.string.thread_code_repris_body, attente.expediteur, attente.code),
            confirmLabel = stringResource(R.string.thread_code_repris_send),
            onConfirm = { viewModel.confirmerCodeRepris() },
            onDismiss = { viewModel.annulerCodeRepris() },
        )
    }

    if (state.pendingVoiceConfirm) {
        val sendFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            runCatching { sendFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingVoice() },
            title = { Text(stringResource(R.string.voice_confirm_title)) },
            text = { Text(stringResource(R.string.voice_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = { viewModel.confirmPendingVoice() },
                    modifier = Modifier.focusRequester(sendFocus),
                ) {
                    Text(stringResource(R.string.action_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPendingVoice() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // v1.28.3 (F30) — troisième dialogue, celui que le commentaire du haut promettait déjà.
    // Annuler ne supprime AUCUN fichier : les pièces jointes restent dans la bande de staging,
    // exactement comme après un échec d'envoi, pour que refuser ne coûte pas de les rechoisir.
    if (state.pendingAttachmentSend) {
        val sendFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            runCatching { sendFocus.requestFocus() }
        }
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingAttachmentSend() },
            title = { Text(stringResource(R.string.settings_confirm_send_title)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.thread_confirm_attachments_body,
                        state.pendingAttachments.size,
                        state.pendingAttachments.size,
                    ),
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = { viewModel.confirmPendingAttachmentSend() },
                    modifier = Modifier.focusRequester(sendFocus),
                ) {
                    Text(stringResource(R.string.action_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelPendingAttachmentSend() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** 2026-12-18 — l'entrée « Archiver » du menu ⋮ : [archivee] choisit le libellé (« Désarchiver » si `true`). */
internal class EntreeArchive(val archivee: Boolean, val onClick: () -> Unit)

@Composable
internal fun ThreadActionsMenu(
    expanded: Boolean,
    hasContact: Boolean,
    /** 2026-12-18 — des messages à exporter, et pas d'export en cours (deux paramètres jusque-là). */
    exportPossible: Boolean,
    // v1.12.0 — vault move-in/out via overflow ; `null` = item absent (PanicDecoy).
    inVault: Boolean,
    onMoveVault: (() -> Unit)?,
    onDismiss: () -> Unit,
    onCreateContact: () -> Unit,
    onAddContact: () -> Unit,
    onDetails: () -> Unit,
    /** 2026-12-18 — « Copier le numéro », pour une conversation à deux seulement (`null` ailleurs). */
    onCopyNumber: (() -> Unit)?,
    onMedia: () -> Unit,
    onExportPdf: () -> Unit,
    onAppearance: () -> Unit,
    /** 2026-12-24 — « Sonnerie… » ; `null` = entrée absente (session leurre, Coffre). */
    onSonnerie: (() -> Unit)?,
    /** v1.28.3 — « Renommer le groupe… », présent sur un groupe seulement (`null` ailleurs). */
    onRename: (() -> Unit)?,
    /** 2026-12-18 — « Archiver » ou « Désarchiver » ; `null` = entrée absente (session leurre, Coffre). */
    archivage: EntreeArchive?,
    onBlock: () -> Unit,
    onDelete: () -> Unit,
    /** v1.15.1 — programme l'envoi du brouillon ; `null` = entrée GRISÉE (rien à programmer), et non absente. */
    onScheduleSend: (() -> Unit)?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!hasContact) {
            // Choix clair, sans passer par le sélecteur système + défilement :
            //  - "Créer un contact"       → fiche vierge pré-remplie (ACTION_INSERT)
            //  - "Mettre à jour un contact" → sélecteur pour rattacher à un existant (INSERT_OR_EDIT)
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                text = { Text(stringResource(R.string.thread_create_contact)) },
                onClick = onCreateContact,
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.PersonSearch, contentDescription = null) },
                text = { Text(stringResource(R.string.thread_update_contact)) },
                onClick = onAddContact,
            )
        }
        // v1.15.1 — Programme l'envoi pour plus tard. Place en haut pour visibilité
        // (action constructive, contraste avec les actions destructives en bas).
        // Grisé tant qu'il n'y a rien à programmer (draft vide).
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
            text = { Text(stringResource(R.string.thread_schedule_action)) },
            enabled = onScheduleSend != null,
            onClick = { onScheduleSend?.invoke() },
        )
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
            text = { Text(stringResource(R.string.action_details)) },
            onClick = onDetails,
        )
        // 2026-12-18 (Santiago) — il était dans Détails, à côté du numéro, et n'y avait pas été trouvé.
        if (onCopyNumber != null) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                text = { Text(stringResource(R.string.thread_details_copy_number)) },
                onClick = onCopyNumber,
            )
        }
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
            text = { Text(stringResource(R.string.media_gallery_title)) },
            onClick = onMedia,
        )
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
            text = { Text(stringResource(R.string.action_export_pdf)) },
            enabled = exportPossible,
            onClick = onExportPdf,
        )
        // v1.11.0 — Sujet 5 apparence par contact.
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
            text = { Text(stringResource(R.string.thread_overflow_appearance)) },
            onClick = onAppearance,
        )
        if (onSonnerie != null) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) },
                text = { Text(stringResource(R.string.thread_sound_action)) },
                onClick = onSonnerie,
            )
        }
        if (onRename != null) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                text = { Text(stringResource(R.string.action_rename_group)) },
                onClick = onRename,
            )
        }
        // 2026-12-18 (courriel du 2026-12-17) — archiver la conversation d'ici, sans revenir à la liste.
        if (archivage != null) {
            val libelle = if (archivage.archivee) R.string.action_unarchive else R.string.action_archive
            // Mêmes icônes que le bandeau des actions groupées (`BarreActionsSelection`).
            val icone = if (archivage.archivee) Icons.Outlined.Unarchive else Icons.Outlined.Inventory2
            DropdownMenuItem(
                leadingIcon = { Icon(icone, contentDescription = null) },
                text = { Text(stringResource(libelle)) },
                onClick = archivage.onClick,
            )
        }
        // v1.12.0 — Déplacer vers le coffre / sortir du coffre.
        // Absent en PanicDecoy (onMoveVault == null).
        if (onMoveVault != null) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        if (inVault) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                        contentDescription = null,
                    )
                },
                text = {
                    Text(
                        stringResource(
                            if (inVault) R.string.vault_move_out
                            else R.string.vault_move_in,
                        ),
                    )
                },
                onClick = onMoveVault,
            )
        }
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    Icons.Outlined.Block,
                    contentDescription = null,
                    // v1.25.3 — orange « blocage », distinct du rouge de « Supprimer » juste en
                    // dessous : bloquer se défait, supprimer non.
                    tint = com.filestech.sms.ui.theme.BrandBlocked,
                )
            },
            text = {
                Text(
                    stringResource(R.string.action_block),
                    color = com.filestech.sms.ui.theme.BrandBlocked,
                )
            },
            onClick = onBlock,
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            text = {
                Text(
                    stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            onClick = onDelete,
        )
    }
}

/**
 * 2026-11-06 — le numéro se copie d'un geste : bouton à droite de sa ligne (demande de Patrice). La copie
 * passe par l'appelant ([copyToClipboardSensitive], marqué sensible comme toute copie de l'application,
 * invariant N4) ; l'icône devient une coche, car un snackbar s'afficherait SOUS la fenêtre, et TalkBack
 * l'annonce (région vivante). Cf. [LigneNumeroCopiable].
 *
 * 2026-11-06 (issue #76) — un groupe montre ses [membres], nom et numéro, chacun copiable : le seul
 * nombre de participants ne disait pas qui ils étaient.
 */
@Composable
internal fun ConversationDetailsDialog(
    title: String,
    /**
     * v1.22.x — numéro du correspondant pour une conversation 1-to-1 (`null` pour un groupe, qui
     * passe ses [membres]). Permet de distinguer deux conversations d'un même contact portant des
     * numéros différents (ex. FR vs LU).
     */
    phoneNumber: String?,
    onCopyNumber: (String) -> Unit,
    participants: Int,
    messages: Int,
    firstAt: Long?,
    lastAt: Long?,
    formatters: com.filestech.sms.ui.util.ChatFormatters,
    onDismiss: () -> Unit,
    /** Les membres d'un groupe, numéro brut → nom de contact s'il est connu ; vide pour une conversation à deux. */
    membres: List<Pair<String, String?>> = emptyList(),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_details)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.padding(top = 8.dp))
                if (!phoneNumber.isNullOrBlank()) {
                    LigneNumeroCopiable(
                        principal = stringResource(R.string.thread_details_number, phoneNumber),
                        numero = phoneNumber,
                        descriptionCopie = stringResource(R.string.thread_details_copy_number),
                        onCopy = onCopyNumber,
                    )
                }
                Text(
                    stringResource(R.string.thread_details_participants, participants),
                    style = MaterialTheme.typography.bodyMedium,
                )
                membres.forEach { (numero, nom) ->
                    LigneNumeroCopiable(
                        principal = nom ?: numero,
                        secondaire = numero.takeIf { nom != null },
                        numero = numero,
                        descriptionCopie = stringResource(R.string.thread_details_copy_number_of, numero),
                        onCopy = onCopyNumber,
                    )
                }
                Text(
                    pluralStringResource(R.plurals.thread_details_messages, messages, messages),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (firstAt != null) {
                    Text(
                        stringResource(
                            R.string.thread_details_first,
                            formatters.fullDay.format(Date(firstAt)),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (lastAt != null) {
                    Text(
                        stringResource(
                            R.string.thread_details_last,
                            formatters.fullDay.format(Date(lastAt)),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

/** 2026-12-01 — la ligne qui dit pourquoi le garde-fou au toucher d'un lien demande, motif par motif. */
private fun texteDuMotif(motif: com.filestech.sms.domain.smishing.LienTouche.Motif): Int = when (motif) {
    com.filestech.sms.domain.smishing.LienTouche.Motif.MESSAGE_SIGNALE -> R.string.lien_motif_signale
    com.filestech.sms.domain.smishing.LienTouche.Motif.LIEN_RACCOURCI -> R.string.lien_motif_raccourci
    com.filestech.sms.domain.smishing.LienTouche.Motif.ALPHABETS_MELES -> R.string.lien_motif_alphabets
    com.filestech.sms.domain.smishing.LienTouche.Motif.ADRESSE_NUMERIQUE -> R.string.lien_motif_numerique
    com.filestech.sms.domain.smishing.LienTouche.Motif.AROBASE -> R.string.lien_motif_arobase
}

@Composable
private fun DestructiveConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /**
     * v1.25.3 — teinte du bouton de confirmation. Rouge par défaut (suppression, geste sans
     * retour) ; l'appelant passe [com.filestech.sms.ui.theme.BrandBlocked] pour un blocage, qui
     * se défait d'un tap et ne mérite donc pas le même signal.
     */
    confirmColor: Color = BrandDanger,
) {
    // v1.2.5: revert to the solid BrandDanger fill — the Material 3 `errorContainer` token
    // resolves to a pastel pink in the light scheme, which the user explicitly didn't want
    // for a destructive confirm. Strong red + white text matches the brand identity used by
    // the delete button on conversation rows and the snackbar background.
    val cancelFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { cancelFocus.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            FilledTonalButton(
                onClick = onConfirm,
                // 🔴 v1.27.4 — LE LIBELLÉ SUIT LA TEINTE, il n'est plus blanc par principe.
                //
                // Ce bouton sert DEUX teintes : le rouge [BrandDanger] par défaut, et l'orange
                // [com.filestech.sms.ui.theme.BrandBlocked] pour un blocage. Blanc convenait au
                // rouge (**5,62:1**) et pas à l'orange (**3,79:1**, sous le seuil AA de 4,5:1) —
                // mais forcer le noir aurait fait tomber le rouge à **3,74:1**. Un seul premier plan
                // écrit en dur ne pouvait pas être juste pour les deux : c'est le jumeau
                // asymétrique, et il était ici invisible parce que les deux appelants partagent
                // cette ligne. Voir [com.filestech.sms.ui.theme.onBrandContainer].
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = confirmColor,
                    contentColor = com.filestech.sms.ui.theme.onBrandContainer(confirmColor),
                ),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.focusRequester(cancelFocus),
            ) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  Composer bar — three modes
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
private fun ComposerBar(
    /** 2026-12-06 — composeur figé (décompte « Annuler l'envoi ») et réponses rapides, cf. [AidesDeSaisie]. */
    aides: AidesDeSaisie,
    voice: ThreadViewModel.VoiceState,
    playback: VoicePlaybackController.PlaybackState,
    draft: String,
    segments: com.filestech.sms.data.sms.SmsSegmentCounter.Stats,
    isSendingVoice: Boolean,
    /** v1.26.1 (audit H7) — envoi texte/media en cours : desactive le bouton Envoyer. */
    isSending: Boolean,
    /** v1.3.4 M1 audit fix — flag pour basculer mic → send button quand des PJ sont stagées. */
    hasPendingAttachments: Boolean,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onTogglePreview: () -> Unit,
    onSeekPreview: (Int) -> Unit,
    onDiscardDraft: () -> Unit,
    onSendVoice: () -> Unit,
    onAttachClick: () -> Unit,
    onMicPermissionDenied: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val micPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO) { granted ->
        if (!granted) onMicPermissionDenied()
        // Note: we do NOT auto-start recording here. The user must press-and-hold again — this
        // avoids surprising them with a recording that begins the moment they tap "Allow".
    }
    val permissionGranted = micPermission.status == PermissionStatus.Granted

    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

        when (voice) {
            // Idle and Recording share the same row layout — switching between them must NOT
            // remove the mic button from the composition tree, otherwise its pointer-input
            // would be cancelled mid-gesture and the push-to-talk release event would be lost.
            ThreadViewModel.VoiceState.Idle,
            is ThreadViewModel.VoiceState.Recording -> ComposingRow(
                aides = aides,
                isRecording = voice is ThreadViewModel.VoiceState.Recording,
                elapsedMs = (voice as? ThreadViewModel.VoiceState.Recording)?.elapsedMs ?: 0L,
                amplitude = (voice as? ThreadViewModel.VoiceState.Recording)?.amplitude ?: 0,
                draft = draft,
                segments = segments,
                permissionGranted = permissionGranted,
                hasPendingAttachments = hasPendingAttachments,
                isSending = isSending,
                onDraftChanged = onDraftChanged,
                onSendText = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendText()
                },
                onRequestPermission = { micPermission.launchPermissionRequest() },
                onPressStart = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStartRecording()
                },
                onReleaseStop = onStopRecording,
                onReleaseCancel = onCancelRecording,
                onCancelHintCrossed = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                onAttachClick = onAttachClick,
            )

            is ThreadViewModel.VoiceState.Reviewing -> ReviewingMode(
                durationMs = voice.durationMs,
                playback = playback,
                isSending = isSendingVoice,
                onTogglePlay = onTogglePreview,
                onSeek = onSeekPreview,
                onDiscard = onDiscardDraft,
                onSend = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSendVoice()
                },
            )
        }
    }
}

/**
 * Idle/Recording row. Push-to-talk gesture lives on the mic button: press-down starts the
 * recording, release stops it, dragging left past [CANCEL_THRESHOLD_DP] discards instead. The
 * mic stays in the composition tree across the Idle↔Recording transition so the in-flight
 * pointer gesture is never interrupted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposingRow(
    /**
     * 2026-12-06 — figé (décompte « Annuler l'envoi ») : champ en lecture seule, pièce jointe impossible à ajouter,
     * pas de réponse rapide. Sinon, l'éclair des réponses rapides au bout du champ.
     */
    aides: AidesDeSaisie,
    isRecording: Boolean,
    elapsedMs: Long,
    amplitude: Int,
    draft: String,
    segments: com.filestech.sms.data.sms.SmsSegmentCounter.Stats,
    permissionGranted: Boolean,
    /** v1.3.4 M1 — quand `true`, force l'affichage du bouton Send au lieu du mic même
     *  si `draft.isBlank()` (l'user a juste empilé des PJ et veut les envoyer sans texte). */
    hasPendingAttachments: Boolean,
    /** v1.26.1 (audit H7) — envoi en cours : le bouton Envoyer est désactivé le temps du vol. */
    isSending: Boolean,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onRequestPermission: () -> Unit,
    onPressStart: () -> Unit,
    onReleaseStop: () -> Unit,
    onReleaseCancel: () -> Unit,
    onCancelHintCrossed: () -> Unit,
    onAttachClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    // v1.3.4 M1 — afficher le Mic seulement si pas de PJ stagées ; sinon l'utilisateur
    // doit pouvoir envoyer les PJ via le bouton Send même sans texte.
    val showMic = isRecording || (draft.isBlank() && !hasPendingAttachments)

    // Live cancel hint: true once the finger has dragged past the cancel threshold while pressing.
    var cancelHinted by remember { mutableStateOf(false) }
    // Reset the hint when leaving Recording (release/cancel finished).
    LaunchedEffect(isRecording) { if (!isRecording) cancelHinted = false }

    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Attachment trigger (#2). Hidden while recording so the gesture surface stays minimal —
        // the user can attach a file before recording, or after dropping the recording, but not
        // mid-recording (a file pick would steal focus from the in-flight gesture).
        if (!isRecording) {
            IconButton(onClick = onAttachClick, enabled = !aides.fige) {
                Icon(
                    Icons.Outlined.AttachFile,
                    contentDescription = stringResource(R.string.action_attach),
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            if (isRecording) {
                RecordingStrip(
                    elapsedMs = elapsedMs,
                    amplitude = amplitude,
                    cancelHinted = cancelHinted,
                )
            } else {
                // Le texte saisi suit la taille du texte des messages, comme les bulles.
                MessageTextSize {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = onDraftChanged,
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = aides.fige,
                        placeholder = { Text(stringResource(R.string.thread_compose_placeholder)) },
                        trailingIcon = if (aides.reponses.isNotEmpty() && !aides.fige) {
                            { BoutonReponsesRapides(aides.reponses, aides.onReponse) }
                        } else {
                            null
                        },
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Default,
                        ),
                        supportingText = if (segments.segmentCount > 0) {
                            {
                                Text(
                                    text = stringResource(
                                        R.string.thread_segments_indicator,
                                        segments.length,
                                        segments.length + segments.charsRemainingInCurrentSegment,
                                        segments.segmentCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        } else null,
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        if (showMic) {
            MicButton(
                isRecording = isRecording,
                cancelHinted = cancelHinted,
                permissionGranted = permissionGranted,
                onRequestPermission = onRequestPermission,
                onPressStart = onPressStart,
                onReleaseStop = onReleaseStop,
                onReleaseCancel = onReleaseCancel,
                onCancelHintChanged = { hinted ->
                    if (hinted && !cancelHinted) onCancelHintCrossed()
                    cancelHinted = hinted
                },
            )
        } else {
            // v1.26.1 (audit H7) — désactivé pendant l'envoi, comme le bouton vocal l'est déjà.
            FilledIconButton(onClick = onSendText, enabled = !isSending) {
                Icon(
                    Icons.AutoMirrored.Outlined.Send,
                    contentDescription = stringResource(R.string.action_send),
                )
            }
        }
    }
}

/** Live recording strip: pulse, timer, waveform, and a slide-to-cancel hint. */
@Composable
private fun RecordingStrip(
    elapsedMs: Long,
    amplitude: Int,
    cancelHinted: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val danger = BrandDanger

    val infinite = rememberInfiniteTransition(label = "rec-pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "rec-pulse-alpha",
    )

    val history = remember { mutableStateListOf<Int>() }
    LaunchedEffect(elapsedMs, amplitude) {
        history.add(amplitude)
        if (history.size > WAVE_BARS) history.removeAt(0)
    }

    // v1.2.4 audit U15: animate the cancel-hint background so the swipe-towards-cancel
    // gesture has a continuous color cue instead of the previous abrupt flip.
    val cancelBg by androidx.compose.animation.animateColorAsState(
        targetValue = if (cancelHinted) danger.copy(alpha = 0.12f) else cs.surfaceContainerHigh,
        label = "rec-cancel-bg",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(cancelBg)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(danger.copy(alpha = pulse)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatDuration(elapsedMs),
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurface,
            )
            Spacer(Modifier.width(12.dp))
            if (cancelHinted) {
                Text(
                    text = stringResource(R.string.voice_action_cancel),
                    style = MaterialTheme.typography.labelMedium,
                    color = danger,
                    modifier = Modifier.weight(1f),
                )
            } else {
                WaveformLive(
                    history = history,
                    color = cs.primary,
                    modifier = Modifier.weight(1f).height(28.dp),
                )
            }
        }
    }
}

/**
 * Push-to-talk mic button. Driven by a single pointer gesture:
 *
 *  - DOWN  → [onPressStart] (or [onRequestPermission] if RECORD_AUDIO isn't granted yet)
 *  - DRAG  → emits [onCancelHintChanged] when the finger crosses the cancel threshold
 *  - UP    → [onReleaseCancel] if the user was in the cancel zone, [onReleaseStop] otherwise
 *
 * The button visually grows + reddens while recording so the user can see the active state.
 */
@Composable
private fun MicButton(
    isRecording: Boolean,
    cancelHinted: Boolean,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onPressStart: () -> Unit,
    onReleaseStop: () -> Unit,
    onReleaseCancel: () -> Unit,
    onCancelHintChanged: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val cancelThresholdPx = with(density) { CANCEL_THRESHOLD_DP.toPx() }
    val danger = BrandDanger
    val cs = MaterialTheme.colorScheme

    val containerColor = when {
        cancelHinted -> danger
        isRecording -> danger
        else -> cs.primary
    }
    val contentColor = couleurDuMicro(cs, enregistre = isRecording || cancelHinted)

    val pushToTalk = Modifier.pointerInput(permissionGranted) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!permissionGranted) {
                onRequestPermission()
                down.consume()
                return@awaitEachGesture
            }
            onPressStart()
            down.consume()
            var inCancelZone = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                if (!change.pressed) {
                    if (inCancelZone) onReleaseCancel() else onReleaseStop()
                    return@awaitEachGesture
                }
                val dragX = change.position.x - down.position.x
                val newInCancelZone = dragX < -cancelThresholdPx
                if (newInCancelZone != inCancelZone) {
                    inCancelZone = newInCancelZone
                    onCancelHintChanged(inCancelZone)
                }
                change.consume()
            }
            @Suppress("UNREACHABLE_CODE") Unit
        }
    }

    FilledIconButton(
        onClick = { /* push-to-talk gesture handled by pointerInput above */ },
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        modifier = Modifier
            .size(if (isRecording) 56.dp else 40.dp)
            .then(pushToTalk),
    ) {
        Icon(
            imageVector = Icons.Outlined.Mic,
            contentDescription = stringResource(
                if (isRecording) R.string.voice_action_stop else R.string.voice_action_record,
            ),
            tint = contentColor,
        )
    }
}

/**
 * 2026-12-24 — the microphone's colour goes with the button's. White was hard-coded, but the button takes the theme's
 * `primary`, which Android's dynamic colours make light in dark theme, and plain white with the monochrome palette: a
 * user saw a blank white disc. While recording, the button is red whatever the theme, and the microphone stays white.
 */
internal fun couleurDuMicro(cs: ColorScheme, enregistre: Boolean): Color =
    if (enregistre) Color.White else cs.onPrimary

private val CANCEL_THRESHOLD_DP = 96.dp

/** Preview strip: play/pause, scrubber + duration, discard + send. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewingMode(
    durationMs: Long,
    playback: VoicePlaybackController.PlaybackState,
    isSending: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onDiscard: () -> Unit,
    onSend: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    // Trust the controller's duration when available (the encoded clip's actual duration may
    // differ slightly from the wall-clock recording time we captured in the ViewModel).
    val totalMs = playback.durationMs.takeIf { it > 0 } ?: durationMs.toInt()
    val positionMs = playback.positionMs.coerceAtMost(totalMs)
    val sliderValue by remember(positionMs, totalMs) {
        derivedStateOf { if (totalMs <= 0) 0f else positionMs.toFloat() / totalMs }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDiscard, enabled = !isSending) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = stringResource(R.string.voice_action_discard),
                tint = cs.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(cs.surfaceContainerHigh)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onTogglePlay, enabled = !isSending) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(
                        if (playback.isPlaying) R.string.voice_action_pause
                        else R.string.voice_action_play,
                    ),
                    tint = cs.primary,
                )
            }
            CurseurDeLecture(
                progression = sliderValue.coerceIn(0f, 1f),
                onValueChange = { f ->
                    if (totalMs > 0) onSeek((f * totalMs).toInt())
                },
                modifier = Modifier.weight(1f),
                enabled = !isSending && totalMs > 0,
            )
            Text(
                text = formatDuration(if (positionMs > 0) positionMs.toLong() else totalMs.toLong()),
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        if (isSending) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
        } else {
            FilledIconButton(onClick = onSend) {
                Icon(
                    Icons.AutoMirrored.Outlined.Send,
                    contentDescription = stringResource(R.string.voice_action_send),
                )
            }
        }
    }
}

/**
 * Live waveform: draws [WAVE_BARS] vertical bars whose heights are derived from the rolling
 * amplitude history. Older samples scroll out on the left, newest on the right.
 */
@Composable
private fun WaveformLive(
    history: List<Int>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (history.isEmpty()) return@Canvas
        drawBars(history, color)
    }
}

private fun DrawScope.drawBars(history: List<Int>, color: Color) {
    val n = WAVE_BARS
    val gap = 2f
    val barWidth = (size.width - gap * (n - 1)) / n
    val maxAmp = 32_767f
    // Pad the front so brand-new recordings start aligned to the right.
    val padding = (n - history.size).coerceAtLeast(0)
    for (i in 0 until n) {
        val sample = if (i < padding) 0 else history[i - padding]
        val norm = (sample.toFloat() / maxAmp).coerceIn(0f, 1f)
        val h = max(4f, norm * size.height)
        val x = i * (barWidth + gap)
        val top = (size.height - h) / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(x, top),
            size = Size(barWidth, h),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
        )
    }
}

/** Formats a duration in ms as `m:ss`. */
private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

private const val WAVE_BARS: Int = 28

// ============================================================================================
//  Thread layout helpers — burst grouping + date dividers
// ============================================================================================

/** Max gap (ms) between two messages of the same sender to count as one burst. */
private const val BURST_GAP_MS: Long = 60_000L

/**
 * Decides where a message sits inside its burst (a run of consecutive messages from the same
 * sender, within [BURST_GAP_MS] of one another, not crossing a calendar day).
 *
 *  - Solo: stands alone
 *  - First: joined by the next message
 *  - Middle: joined on both sides
 *  - Last: joined by the previous message only
 *
 * The bubble shape function in [MessageBubble] keys off this so a series of bubbles flattens
 * into a single stack visually.
 *
 * 2026-12-06 (courriel de Nicole, groupes avec des iPhone) — **« same sender » is now checked.** Only the
 * direction was compared: in a group, two members writing within a minute of each other formed one burst,
 * and the second one's bubble lost its name (the label is drawn on Solo/First only) and stuck to the first.
 * Her screenshots: Tina's "Laughed at…" under Twit's message, nameless, while the notification named Tina.
 */
internal fun computeBurstPosition(
    prev: com.filestech.sms.domain.model.Message?,
    current: com.filestech.sms.domain.model.Message,
    next: com.filestech.sms.domain.model.Message?,
): BurstPosition {
    val joinsBefore = prev != null && memeRafale(prev, current)
    val joinsAfter = next != null && memeRafale(current, next)
    return when {
        !joinsBefore && !joinsAfter -> BurstPosition.Solo
        !joinsBefore && joinsAfter -> BurstPosition.First
        joinsBefore && joinsAfter -> BurstPosition.Middle
        else -> BurstPosition.Last
    }
}

/**
 * 2026-12-06 — [earlier] and [later] (consecutive in the thread) belong to one burst: same direction, same calendar
 * day, at most [BURST_GAP_MS] apart, and — for received messages — the same sender. Senders are compared like the
 * block list compares them ([blockKey], after the MMS gateway suffix): `+15551234567` and `5551234567/TYPE=PLMN`
 * are one person, so a run from one member is not split by the way the network wrote the number.
 */
private fun memeRafale(
    earlier: com.filestech.sms.domain.model.Message,
    later: com.filestech.sms.domain.model.Message,
): Boolean = earlier.isOutgoing == later.isOutgoing &&
    (earlier.isOutgoing || memeExpediteur(earlier.address, later.address)) &&
    sameDay(earlier.date, later.date) &&
    later.date - earlier.date <= BURST_GAP_MS

private fun memeExpediteur(a: String, b: String): Boolean =
    a.stripMmsAddressSuffix().blockKey() == b.stripMmsAddressSuffix().blockKey()

/**
 * Centered day pill rendered between bursts on the very first message and on every day boundary.
 * Visual signature for the thread — a soft surfaceVariant tint with a subtle hairline, no
 * dividers above or below (the cleaner separation Google Messages does not bother with).
 */
@Composable
private fun DateSeparator(label: String) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(cs.surfaceVariant.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = cs.onSurfaceVariant,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Snackbar variant — extracted to shared `ui.components.SmsTechSnackbar` in
//  v1.9.0 for re-use by all screens (Settings, Backup, SafetyCallSetup…).
//  Local copies removed ; this file now imports from there.
// ─────────────────────────────────────────────────────────────────────────────

// ============================================================================
// v1.18.0 — Refactor ThreadScreen : extraction du dispatcher LazyColumn item en
// `ThreadMessageItem` private @Composable. Avant : 140 lignes inline avec ~15
// captures locales (state setters + lambdas + VM refs), fonction principale
// `ThreadScreen` atteignait ~850 lignes. Bénéfice : lisibilité + recompositions
// Compose mieux scopées (chaque item ne re-compose que sur changement de SON
// state, pas sur recomposition globale du parent).
// ============================================================================

/**
 * Bundle des callbacks transmis à [ThreadMessageItem]. Annoté `@Stable` : Compose peut
 * skipper la recomposition de l'item quand la référence d'instance ne change pas. Le parent
 * (`ThreadScreen`) crée l'instance UNE SEULE FOIS via `remember(viewModel, snackbarHost, ...)`
 * — donc référence stable sur toute la vie de la composition. Les setters de state Compose
 * (`pendingDelete = msg`, `pickingReactionFor = msg.id`, …) sont capturés au moment de la
 * création des lambdas et restent fonctionnels via le delegate `var by remember`.
 *
 * Pas de `data class` (ByteArray-equivalent : les lambdas n'ont pas d'`equals` content-based,
 * data class générerait un `equals` par référence — fragile). Class simple suffisante.
 */
@androidx.compose.runtime.Stable
private class ThreadMessageItemActions(
    val onTogglePlayback: (com.filestech.sms.domain.model.Attachment) -> Unit,
    // Position en millisecondes ; aligné sur la signature [ThreadViewModel.seekPlaybackTo].
    val onSeekPlayback: (Int) -> Unit,
    /** 2026-11-06 (issue #76) — une photo dans la visionneuse de l'écran, le reste dans l'app du système. */
    val onOpenAttachment: (com.filestech.sms.domain.model.Attachment) -> Unit,
    /** Tap sur bulle FAILED — l'action interne distingue WATCHDOG_TIMEOUT vs SYNCHRONOUS. */
    val onTapFailed: (Message) -> Unit,
    val onDelete: (Message) -> Unit,
    val onReply: (Message) -> Unit,
    val onReact: (Long) -> Unit,
    val onRemoveReaction: (Message) -> Unit,
    val onForward: (Message) -> Unit,
    /** 2026-11-30 — ouvrir, partager ou enregistrer les pièces jointes d'un message hors de SMS Tech. */
    val onSortirPieceJointe: (Message, GesteDeSortie) -> Unit,
    val onTranslate: (Message) -> Unit,
    val onCopy: (Message) -> Unit,
    /** v1.28.6 — sélection libre d'un extrait (appui long sur la bulle, ou menu ⋮). */
    val onSelectText: (Message) -> Unit,
    /** v1.26.1 (audit F2) — bascule « favori » ; le drapeau protège déjà de la purge auto. */
    val onToggleStar: (Message) -> Unit,
    val onPhoneClick: (String) -> Unit,
    /** 2027-01-02 — montrer une adresse postale du message sur la carte. */
    val onAddressClick: (String) -> Unit,
    /**
     * 2026-12-01 — le toucher d'un lien dans un message REÇU, et si ce message porte le bandeau d'arnaque : ouvrir
     * aussitôt, ou demander d'abord (garde-fou `LienTouche`).
     */
    val onUrlClick: (url: String, messageSignale: Boolean) -> Unit,
    /** 2026-11-06 (issue #76) — la liste des destinataires d'un message adressé à plusieurs. */
    val onShowRecipients: (Message) -> Unit,
    /** 2026-12-01 — demander la confirmation du signalement au 33700. */
    val onSignaler33700: (Message) -> Unit,
)

/**
 * Item renderer de la LazyColumn thread. Dispatch sur 3 sous-Composables selon le type :
 * audio → [AudioMessageBubble], image/video/file → [MediaAttachmentBubble], sinon
 * [MessageBubble] texte. Calcule les valeurs dérivées (showTimestamp, burstPosition,
 * senderLabel) localement pour minimiser la surface d'API.
 *
 * **Compose recomposition** : grâce à `@Stable ThreadMessageItemActions`, l'item ne recompose
 * que si :
 *   - le `msg` change (nouvelle instance Message via Room Flow)
 *   - les voisins `prev`/`next` changent (insert/delete devant)
 *   - `playbackProvider` re-évalué (mais c'est une `() -> PlaybackState` lambda stable,
 *     délibérément lambda et pas value pour qu'AudioMessageBubble re-lise via derivedStateOf
 *     uniquement quand SA propre bulle joue — pas toutes les bulles à chaque tick 5 Hz)
 *   - le `daySeparatorLabel` change (rare, dépend du jour de la date du message)
 *
 * Reads localisés à l'instance : `conversationDisplayName`, `bubbleColorArgb`,
 * `smishingReasons`, `simLabel` sont passés comme valeurs ; pas de capture du `state` global au
 * parent. `simLabel` (String `@Stable`) est dérivé de `msg.subId` côté parent — déjà couvert par
 * le trigger `msg`.
 */
@Composable
private fun ThreadMessageItem(
    msg: Message,
    prev: Message?,
    next: Message?,
    daySeparatorLabel: String?,
    conversationDisplayName: String?,
    bubbleColorArgb: Int?,
    smishingReasons: List<com.filestech.sms.domain.smishing.SmishingReason>,
    playbackProvider: () -> com.filestech.sms.data.voice.VoicePlaybackController.PlaybackState,
    repliedToPreview: ReplyQuotePreview?,
    /**
     * v1.22.0 (double SIM) — libellé court de la SIM d'arrivée de ce message (ex. "SIM 2",
     * "POST", nom donné par l'user). `null` sur mono-SIM / permission absente / message sans
     * `sub_id` : aucun tag n'est alors ajouté. Résolu par le parent via [rememberSimLabeler].
     */
    simLabel: String? = null,
    /**
     * 2026-12-18 (courriel du 2026-12-17) — la première bulle d'une rafale dit qui l'a écrite : dans un groupe, et
     * partout avec TalkBack. Cf. [etiquetteDExpediteur].
     */
    nommerLExpediteur: Boolean = true,
    /**
     * 2026-11-06 (issue #76) — `true` hors conversation de groupe : un message adressé à plusieurs y porte la
     * ligne qui ouvre ses destinataires. Dans un groupe, la conversation les montre déjà.
     */
    montrerEnvoiGroupe: Boolean = false,
    /** 2026-11-12 (issue #87) — l'heure et l'état demandés, tenus au niveau de l'écran, cf. [HeuresRevelees]. */
    heuresRevelees: HeuresRevelees,
    /** 2026-12-01 — le message peut-il être signalé au 33700 (cf. `ThreadViewModel.signalableAu33700`) ? */
    signalableAu33700: Boolean = false,
    /** 2026-12-01 — avertir de l'arnaque « j'ai changé de numéro » sous ce message (`UiState.nouveauNumero`). */
    nouveauNumero: Boolean = false,
    actions: ThreadMessageItemActions,
) {
    // Taille du texte des messages : tout l'élément (séparateur, bulle, citation, horodatage).
    MessageTextSize {
        // Date separator (calendar day boundary) — affiché au-dessus du 1er msg du jour.
        daySeparatorLabel?.let { label ->
            DateSeparator(label = label)
        }

        // 2026-11-12 (issue #87) — la ligne « heure • état » : d'office en tête de rafale, sous le dernier message
        // envoyé d'une série et sur un échec ; sinon à la demande (toucher, menu ⋮), cf. [ligneHeureDOffice]. L'action
        // n'est recréée que si ce qu'elle dit change (relecture GPT) : sinon les bulles ne pourraient jamais être sautées.
        val heureRevelee = heuresRevelees.estRevelee(msg.id)
        val heureDOffice = ligneHeureDOffice(msg, prev, next)
        val showTimestamp = heureDOffice || heureRevelee
        val actionHeure = remember(msg.id, heureDOffice, heureRevelee, heuresRevelees) {
            actionHeure(heureDOffice, heureRevelee) { heuresRevelees.basculer(msg.id) }
        }
        // 2026-12-23 (courriel de Santiago) — une photo ou un vocal en échec se relance par sa ligne d'état et son menu :
        // le toucher de la bulle ouvre la pièce ou lance la lecture. Cf. [actionDUneBulleAPiece].
        val actionPiece = remember(msg, actionHeure, actions) {
            actionDUneBulleAPiece(msg, actionHeure) { actions.onTapFailed(msg) }
        }
        val burstPosition = computeBurstPosition(prev, msg, next)
        val audio = msg.audioAttachment
        // v1.3.3 bug #2 — pour les pièces jointes NON-audio (image/video/file), on délègue à
        // MediaAttachmentBubble qui ajoute le tap-to-view (ACTION_VIEW via FileProvider).
        // v1.28.3 (audit global, X-04 — mesuré sur le S9) — TOUTES, pas la première : F16 gardait
        // toutes les parties d'un MMS, l'écran n'en montrait qu'une.
        val mediaAttachments = msg.attachments.filter { !it.isAudio }
        val mediaAttachment = mediaAttachments.firstOrNull()
        // 2026-11-30 — le menu ⋮ d'une bulle à pièce jointe : ouvrir avec, partager, enregistrer. Gardé tant que le
        // message ne change pas, pour ne pas recomposer le menu à chaque passage.
        val actionsPieceJointe = remember(msg, actions) {
            if (msg.attachments.isEmpty()) {
                null
            } else {
                ActionsPieceJointe(
                    onOuvrirAvec = { actions.onSortirPieceJointe(msg, GesteDeSortie.OUVRIR_AVEC) },
                    onPartager = { actions.onSortirPieceJointe(msg, GesteDeSortie.PARTAGER) },
                    onEnregistrer = { actions.onSortirPieceJointe(msg, GesteDeSortie.ENREGISTRER) },
                )
            }
        }
        // v1.3.3 #7 — étiquette d'expéditeur uniquement sur la 1ʳᵉ bulle d'un burst (Solo ou First)
        // pour ne pas surcharger visuellement les suites consécutives du même expéditeur.
        // 2026-12-18 (courriel du 2026-12-17) — et plus dans une conversation à deux, sauf avec TalkBack : cf.
        // [etiquetteDExpediteur], qui garde aussi la SIM d'arrivée (« Marie · SIM 2 », v1.22.0).
        val nom: String? = when {
            !nommerLExpediteur -> null
            msg.isOutgoing -> stringResource(R.string.bubble_sender_self)
            else -> conversationDisplayName?.takeIf { it.isNotBlank() } ?: msg.address
        }
        val senderLabel = etiquetteDExpediteur(
            enTeteDeRafale = burstPosition == BurstPosition.Solo || burstPosition == BurstPosition.First,
            nom = nom,
            sim = simLabel,
        )

        when {
            audio != null -> {
                AudioMessageBubble(
                    message = msg,
                    audio = audio,
                    playbackProvider = playbackProvider,
                    onTogglePlay = { actions.onTogglePlayback(audio) },
                    onSeekTo = actions.onSeekPlayback,
                    onDelete = { actions.onDelete(msg) },
                    onReply = { actions.onReply(msg) },
                    // v1.3.1 — "Réagir" exposé uniquement sur les messages reçus.
                    onReact = if (msg.isIncoming) { { actions.onReact(msg.id) } } else null,
                    onForward = { actions.onForward(msg) },
                    // v1.26.1 (audit F2) — « Favori » sur les trois types de bulle.
                    onToggleStar = { actions.onToggleStar(msg) },
                    onRemoveReaction = { actions.onRemoveReaction(msg) },
                    repliedToPreview = repliedToPreview,
                    showTimestamp = showTimestamp,
                    senderLabel = senderLabel,
                    actionHeure = actionPiece,
                    actionsPieceJointe = actionsPieceJointe,
                    customBubbleColorArgb = bubbleColorArgb,
                )
            }
            mediaAttachment != null -> {
                com.filestech.sms.ui.components.MediaAttachmentBubble(
                    message = msg,
                    attachment = mediaAttachment,
                    autres = mediaAttachments.drop(1),
                    onOuvrirPieceJointe = actions.onOpenAttachment,
                    showTimestamp = showTimestamp,
                    onDelete = { actions.onDelete(msg) },
                    onReply = { actions.onReply(msg) },
                    onReact = if (msg.isIncoming) { { actions.onReact(msg.id) } } else null,
                    // v1.3.11 (F3) — copy exposed only when the bubble carries a user-typed caption.
                    onCopy = if (msg.body.isNotBlank()) { { actions.onCopy(msg) } } else null,
                    onSelectText = if (msg.body.isNotBlank()) { { actions.onSelectText(msg) } } else null,
                    onForward = { actions.onForward(msg) },
                    // v1.26.1 (audit F2) — « Favori » sur les trois types de bulle.
                    onToggleStar = { actions.onToggleStar(msg) },
                    onPhoneClick = actions.onPhoneClick,
                    onAddressClick = actions.onAddressClick,
                    // 2026-12-01 — garde-fou au toucher d'un lien, pour un message reçu seulement.
                    onUrlClick = if (msg.isIncoming) {
                        { url -> actions.onUrlClick(url, smishingReasons.isNotEmpty()) }
                    } else {
                        null
                    },
                    onRemoveReaction = { actions.onRemoveReaction(msg) },
                    repliedToPreview = repliedToPreview,
                    senderLabel = senderLabel,
                    actionHeure = actionPiece,
                    actionsPieceJointe = actionsPieceJointe,
                    customBubbleColorArgb = bubbleColorArgb,
                )
            }
            else -> {
                MessageBubble(
                    message = msg,
                    showTimestamp = showTimestamp,
                    burstPosition = burstPosition,
                    // 2026-11-12 (issue #87) — un échec garde la relance ; sinon le toucher bascule l'heure.
                    onTap = { surToucherBulle(msg, actionHeure) { actions.onTapFailed(msg) } },
                    onDelete = { actions.onDelete(msg) },
                    onReply = { actions.onReply(msg) },
                    // v1.7.1 — Translate via ACTION_PROCESS_TEXT system intent. Only wired when
                    // the body is non-blank (nothing to translate on attachment-only messages).
                    onTranslate = if (msg.body.isNotBlank()) { { actions.onTranslate(msg) } } else null,
                    onReact = if (msg.isIncoming) { { actions.onReact(msg.id) } } else null,
                    onCopy = if (msg.body.isNotBlank()) { { actions.onCopy(msg) } } else null,
                    onSelectText = if (msg.body.isNotBlank()) { { actions.onSelectText(msg) } } else null,
                    onForward = { actions.onForward(msg) },
                    // v1.26.1 (audit F2) — « Favori » sur les trois types de bulle.
                    onToggleStar = { actions.onToggleStar(msg) },
                    onPhoneClick = actions.onPhoneClick,
                    onAddressClick = actions.onAddressClick,
                    // 2026-12-01 — garde-fou au toucher d'un lien, pour un message reçu seulement.
                    onUrlClick = if (msg.isIncoming) {
                        { url -> actions.onUrlClick(url, smishingReasons.isNotEmpty()) }
                    } else {
                        null
                    },
                    onRemoveReaction = { actions.onRemoveReaction(msg) },
                    repliedToPreview = repliedToPreview,
                    senderLabel = senderLabel,
                    customBubbleColorArgb = bubbleColorArgb,
                    smishingReasons = smishingReasons,
                    actionHeure = actionHeure,
                    onSignaler33700 = if (signalableAu33700) { { actions.onSignaler33700(msg) } } else null,
                    nouveauNumero = nouveauNumero,
                )
            }
        }
        if (montrerEnvoiGroupe && msg.mmsRecipients.size >= 2) {
            LigneMessageDeGroupe(
                nombre = msg.mmsRecipients.size,
                isOutgoing = msg.isOutgoing,
                onClick = { actions.onShowRecipients(msg) },
            )
        }
    }
}

/**
 * Head-of-thread control that widens the loaded window (v1.24.0, finding A).
 *
 * Sits above the oldest loaded message and states how many older ones remain, so the boundary of
 * the window is explicit rather than looking like the start of the conversation.
 */
@Composable
private fun LoadOlderRow(
    isLoading: Boolean,
    remaining: Int,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            TextButton(onClick = onClick) {
                Text(
                    text = if (remaining > 0) {
                        stringResource(R.string.thread_load_older_remaining, remaining)
                    } else {
                        stringResource(R.string.thread_load_older)
                    },
                )
            }
        }
    }
}
