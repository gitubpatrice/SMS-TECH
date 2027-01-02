package com.filestech.sms.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filestech.sms.R
import com.filestech.sms.domain.settings.AutoLockDelay
import com.filestech.sms.system.locale.ouvrirLaLangueDeLApplication
import com.filestech.sms.system.notifications.CANAL_DU_RACCOURCI_D_URGENCE
import com.filestech.sms.system.notifications.canalDesMessages
import com.filestech.sms.system.settings.ouvrirLesNotificationsDeLApplication
import com.filestech.sms.ui.components.BanniereNotificationsCoupees
import com.filestech.sms.ui.components.ChampSecret
import com.filestech.sms.ui.components.copierLeSecret
import com.filestech.sms.ui.components.effacerLeSecret
import com.filestech.sms.ui.components.rememberPermissionAccordee
import com.filestech.sms.ui.components.rememberPermissionLocalisation
import com.filestech.sms.ui.components.showError
import com.filestech.sms.ui.security.ProtectSecretInput
import com.filestech.sms.ui.util.daySeparatorLabel
import com.filestech.sms.ui.util.libelleDeDuree
import com.filestech.sms.ui.util.rememberChatFormatters
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenMigration: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenSafetyCall: () -> Unit,
    onOpenEmergency: () -> Unit,
    onOpenEmergencySetup: () -> Unit,
    // v1.15.1 — Accès à la nouvelle screen "Messages programmés" (infra existait
    // déjà mais aucune UI ne l'exposait — feature dormante).
    onOpenScheduledMessages: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // v1.10.0 perf P2 — recomputé toutes les 60s (ou à chaque changement de
    // state), évite l'appel à System.currentTimeMillis() à chaque recomposition.
    val safetyCallRemainingMs by viewModel.safetyCallRemainingMs.collectAsStateWithLifecycle()
    // v1.10.0 audit SEC-1 — en session PanicDecoy, masquer toutes les sections
    // qui révèlent que l'app dispose de fonctions de sécurité personnelle.
    val isPanicDecoy by viewModel.isPanicDecoy.collectAsStateWithLifecycle()
    var showNuke by remember { mutableStateOf(false) }
    // v1.28.6 — le compte rendu de la purge, lu avant de redemarrer l'application. `null` = pas de
    // dialogue ; sinon il confirme, ou dit ce qui a resiste — cf. [SettingsViewModel.Event.DataWiped].
    // v1.28.9 — le compte rendu entier, et non plus le seul nombre de copies système.
    var nukeResultat by remember { mutableStateOf<SettingsViewModel.Event.DataWiped?>(null) }
    var lockModePickerOpen by remember { mutableStateOf(false) }
    // v1.26.1 (audit F4) — sélecteur du délai de verrouillage automatique.
    var autoLockDelayPickerOpen by remember { mutableStateOf(false) }
    var textScalePickerOpen by remember { mutableStateOf(false) }
    var bubbleColorPickerOpen by remember { mutableStateOf(false) }

    /** v1.25.3 (audit M23) — confirmation avant de supprimer le verrou de l'app. */
    var lockClearConfirmOpen by remember { mutableStateOf(false) }
    var autoDeletePickerOpen by remember { mutableStateOf(false) }
    var autoDeletePurgeConfirmOpen by remember { mutableStateOf(false) }
    var pinSetupOpen by remember { mutableStateOf(false) }
    // v1.26.0 — code panique.
    var panicCodeSetupOpen by remember { mutableStateOf(false) }
    var panicCodeClearConfirmOpen by remember { mutableStateOf(false) }
    val panicCodeSet by viewModel.panicCodeSet.collectAsStateWithLifecycle()
    // L'etat du code panique ne transite pas par le flux des reglages (le secret vit hache dans
    // le magasin securise) : on le relit a l'entree de l'ecran.
    LaunchedEffect(Unit) { viewModel.refreshPanicCodeSet() }
    // v1.8.0 (bug 3 fix) — pickers PreviewMode + NotificationStyle.
    var previewModePickerOpen by remember { mutableStateOf(false) }
    var notifStylePickerOpen by remember { mutableStateOf(false) }
    // v1.8.0 (bug 5 fix) — picker ReactionFormat (3 options).
    var reactionFormatPickerOpen by remember { mutableStateOf(false) }
    // v1.21.0 — picker indicatif pays par défaut (conversion E.164 à l'envoi).
    var defaultRegionPickerOpen by remember { mutableStateOf(false) }
    // 2026-11-10 (v1.30.1) — SIM d'envoi par défaut, proposée à partir de deux SIM actives.
    var defaultSimPickerOpen by remember { mutableStateOf(false) }
    val sims = com.filestech.sms.ui.util.rememberSimsActives()
    // v1.8.0 — 3 nouveaux dialogs de confirmation pour les actions destructives :
    //  - resync depuis le téléphone (réimporte tout)
    //  - reset all settings (defaults)
    //  - purge conversations bloquées
    var showResyncConfirm by remember { mutableStateOf(false) }
    var showResetAllConfirm by remember { mutableStateOf(false) }
    var showPurgeBlockedConfirm by remember { mutableStateOf(false) }
    // v1.13.0 — PIN/pass distinct coffre.
    var vaultPinSetupOpen by remember { mutableStateOf(false) }
    // v1.27.10 (revue externe GitLab !38458) — trois parcours distincts la ou il n'y en avait
    // qu'un : poser/remplacer le PIN, le retirer (exige le PIN en place), et la porte de sortie
    // destructive « PIN oublie ». L'ancien `vaultPinClearConfirmOpen` ne demandait rien.
    var vaultPinDisableOpen by remember { mutableStateOf(false) }
    var vaultPinForgetConfirmOpen by remember { mutableStateOf(false) }
    // v1.28.2 — porte de sortie de la porte de sortie. `null` = fermee ; sinon, le nombre de
    // conversations dont la copie systeme a resiste, qu'il faut annoncer avant de detruire.
    var vaultPinForceConfirm by remember { mutableStateOf<Int?>(null) }
    // v1.14.0 — Comportement boutons 112/17 (DIALER_ONLY vs HOLD_3S_DIRECT_CALL).
    // Retiré v1.14.1 : la page Mode urgence v1.14.1 utilise direct call avec
    // fallback automatique → picker Settings devenait orphelin (dead setting).
    // Clé DataStore préservée pour compat ascendante mais non lue par UI.
    // 2026-11-06 — « direct call » était faux pour les secours : Android ouvre le composeur pour
    // toute app autre que l'app Téléphone. Cf. EmergencyCallHelper.

    val defaultLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { /* no-op */ }

    val snackbarHost = remember { androidx.compose.material3.SnackbarHostState() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val resources = LocalResources.current
    // v1.26.0 — libelles du code panique resolus dans la composition, pas via
    // `Context.getString` depuis le collecteur d'evenements : lint le refuse a juste titre
    // (LocalContextGetResourceValueCall), un changement de langue ne serait pas repercute.
    val panicSavedMsg = stringResource(R.string.settings_panic_code_saved)
    val panicRemovedMsg = stringResource(R.string.settings_panic_code_removed)
    val panicSameAsPinMsg = stringResource(R.string.settings_panic_code_same_as_pin)
    val panicNoPinMsg = stringResource(R.string.settings_panic_code_no_pin)
    // v1.26.1 (audit C3) — hissé dans la composition comme ses voisins : un
    // `ctx.getString` dans le collecteur d'événements déclencherait
    // `LocalContextGetResourceValueCall`.
    val pinSameAsPanicMsg = stringResource(R.string.settings_pin_same_as_panic_code)
    // v1.28.3 (F07) — resolue au niveau COMPOSABLE, comme sa voisine ci-dessus : un `Context`
    // capture dans une lambda non composable ne suit pas les changements de configuration.
    val lockDowngradeRefusedMsg = stringResource(R.string.settings_lock_downgrade_vault_refused)
    val lockDowngradeUnverifiableMsg = stringResource(R.string.settings_lock_downgrade_vault_unverifiable)
    // v1.28.3 — idem : gabarit resolu au niveau composable, formate a l'emission.
    val vaultPurgeLocalFailureFmt = stringResource(R.string.settings_vault_pin_forgot_local_failure)
    // v1.9.0 — scope partagé pour les actions instantanées qui doivent émettre
    // un snack depuis un onClick callback (ex. bouton "Je vais bien" Safety call).
    val rootScope = rememberCoroutineScope()

    // v1.14.0 callPhonePermLauncher retiré v1.14.1 : la permission est
    // désormais demandée directement depuis EmergencyScreen au 1er tap d'un
    // bouton d'appel (pas dans Settings). Le setting `emergencyCallBehavior`
    // n'est plus lu par UI → permission peut être demandée hors picker.
    LaunchedEffect(Unit) {
        viewModel.events.collect { e ->
            when (e) {
                // v1.28.3 (F07) — refus d'abaisser le verrouillage : la biometrie est le seul
                // second facteur du Coffre, qui n'est pas vide. En rouge, parce que c'est un
                // refus et non une confirmation, et nomme, parce qu'un geste sans effet ni
                // explication se repete.
                is SettingsViewModel.Event.LockDowngradeRefusedVault ->
                    snackbarHost.showError(lockDowngradeRefusedMsg)
                is SettingsViewModel.Event.LockDowngradeUnverifiable ->
                    snackbarHost.showError(lockDowngradeUnverifiableMsg)
                is SettingsViewModel.Event.BlockedPurged -> {
                    val msg = if (e.count > 0) {
                        resources.getQuantityString(R.plurals.settings_purge_blocked_result, e.count, e.count)
                    } else {
                        resources.getString(R.string.settings_purge_blocked_none)
                    }
                    snackbarHost.showSnackbar(msg)
                }
                is SettingsViewModel.Event.HistoryPurged -> {
                    snackbarHost.showSnackbar(
                        resources.getQuantityString(R.plurals.settings_auto_delete_purge_done, e.count, e.count),
                    )
                }
                SettingsViewModel.Event.ResyncRequested -> {
                    snackbarHost.showSnackbar(resources.getString(R.string.settings_resync_started))
                }
                SettingsViewModel.Event.PanicCodeSet -> {
                    snackbarHost.showSnackbar(panicSavedMsg)
                }
                SettingsViewModel.Event.PanicCodeCleared -> {
                    snackbarHost.showSnackbar(panicRemovedMsg)
                }
                // v1.26.0 — les deux refus enfermeraient l'utilisateur en mode leurre sans issue,
                // d'ou une erreur explicite plutot qu'un echec muet. Voir
                // [com.filestech.sms.security.AppLockManager.setPanicCode].
                is SettingsViewModel.Event.PanicCodeRejected -> {
                    val msg = when (e.outcome) {
                        com.filestech.sms.security.AppLockManager.PanicCodeOutcome.SameAsPin ->
                            panicSameAsPinMsg
                        com.filestech.sms.security.AppLockManager.PanicCodeOutcome.NoPrimaryPin ->
                            panicNoPinMsg
                        com.filestech.sms.security.AppLockManager.PanicCodeOutcome.Ok ->
                            panicSavedMsg
                    }
                    snackbarHost.showError(msg)
                }
                // v1.26.1 (audit C3) — refus symetrique du precedent : le PIN propose est le
                // code panique. Voir [com.filestech.sms.security.AppLockManager.setPin].
                SettingsViewModel.Event.PinRejectedSameAsPanicCode -> {
                    snackbarHost.showError(pinSameAsPanicMsg)
                }
                // v1.27.10 — porte de sortie « PIN du coffre oublie » : le compte rend le
                // caractere destructif de l'operation constatable, pas seulement annonce.
                is SettingsViewModel.Event.VaultPurged -> {
                    snackbarHost.showSnackbar(
                        resources.getQuantityString(R.plurals.settings_vault_pin_forgot_done, e.count, e.count),
                    )
                }
                // v1.27.11 (revue externe GitLab !38458, constat 2) — la purge a échoué, le PIN
                // reste donc en place. `showError` et non `showSnackbar` : l'utilisateur croit
                // avoir ouvert son coffre, il faut qu'il apprenne le contraire ici et pas
                // devant un dialogue de PIN qu'il n'attendait plus.
                is SettingsViewModel.Event.VaultPurgeIncomplete -> {
                    snackbarHost.showError(
                        resources.getString(
                            R.string.settings_vault_pin_forgot_incomplete,
                            e.deleted,
                            e.left,
                        ),
                    )
                }
                // v1.28.2 — second echec : celui-la ne se levera pas tout seul. On ouvre la
                // sortie assumee plutot que de laisser l'utilisateur enferme dehors de son
                // propre coffre. Un dialogue, et non un message : il doit choisir, pas subir.
                is SettingsViewModel.Event.VaultPurgeStuck -> {
                    vaultPinForceConfirm = e.left
                }
                // v1.28.6 — la purge totale a laisse des messages dans le telephone. Un DIALOGUE
                // et non un message glissant : le processus redemarre juste apres, un snackbar
                // disparaitrait avec lui sans avoir ete lu.
                is SettingsViewModel.Event.DataWiped -> {
                    nukeResultat = e
                }
                // v1.28.3 (audit du 2026-09-09) — echec LOCAL : pas de sortie forcee, et on le
                // dit au lieu de rouvrir un dialogue qui ne mene nulle part.
                is SettingsViewModel.Event.VaultPurgeStuckLocal -> {
                    snackbarHost.showError(vaultPurgeLocalFailureFmt.format(e.deleted, e.left))
                }
                // Le coffre est ouvert, mais des copies systeme restent sur le telephone. C'est
                // la contrepartie acceptee, et elle se dit — `showError` pour qu'elle se voie.
                is SettingsViewModel.Event.VaultPurgedWithResidue -> {
                    snackbarHost.showError(
                        resources.getString(
                            R.string.settings_vault_pin_forgot_residue,
                            e.deleted,
                            e.left,
                        ),
                    )
                }
            }
        }
    }

    // v1.14.5 — Launcher permission ACCESS_FINE_LOCATION pour le ToggleRow
    // "Inclure position GPS" du Mode urgence. Audit SEC-1 fix : si l'user
    // refuse la permission, on REVERT `includeLocation = false` en DataStore
    // pour éviter un état sale (toggle ON mais SMS sans coords). Pattern
    // miroir de `revertCallBehaviorIfPermissionRevoked` (v1.10.0/v1.14.1).
    // v1.28.13 — exacte ET approximative demandées ensemble ; l'une OU l'autre suffit, cf.
    // [rememberPermissionLocalisation]. Un « Approximative » ne remet plus l'option à OFF.
    val localisation = rememberPermissionLocalisation { granted ->
        if (!granted) {
            viewModel.update {
                it.copy(security = it.security.copy(
                    emergency = it.security.emergency.copy(includeLocation = false),
                ))
            }
            rootScope.launch {
                snackbarHost.showError(resources.getString(R.string.settings_emergency_include_location_denied))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { com.filestech.sms.ui.components.SmsTechSnackbarHost(snackbarHost) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.size(4.dp))

            SectionCard(
                title = stringResource(R.string.settings_section_appearance),
                icon = Icons.Outlined.Palette,
            ) {
                ThemeSwatchPicker(
                    current = state.appearance.themeMode,
                    onSelect = { mode -> viewModel.update { it.copy(appearance = it.appearance.copy(themeMode = mode)) } },
                )
                ToggleRow(
                    title = stringResource(R.string.settings_dynamic_colors),
                    value = state.appearance.dynamicColors,
                    onChange = { v -> viewModel.update { it.copy(appearance = it.appearance.copy(dynamicColors = v)) } },
                )
                ToggleRow(
                    title = stringResource(R.string.settings_amoled),
                    value = state.appearance.amoledTrueBlack,
                    onChange = { v -> viewModel.update { it.copy(appearance = it.appearance.copy(amoledTrueBlack = v)) } },
                )
                // 2026-10-29 — taille du texte des messages, cf. [com.filestech.sms.ui.theme.MessageTextSize].
                NavigationRow(
                    title = stringResource(R.string.settings_text_scale),
                    description = stringResource(
                        R.string.settings_text_scale_desc,
                        textScaleLabel(state.appearance.textScale),
                    ),
                    onClick = { textScalePickerOpen = true },
                )
                // 2027-01-02 (demande d'un utilisateur) — la couleur des bulles, cf. [CouleurDesBullesDialog].
                NavigationRow(
                    title = stringResource(R.string.settings_bubble_color),
                    description = nomDeLaCouleur(state.appearance.defaultBubbleColorArgb),
                    onClick = { bubbleColorPickerOpen = true },
                )
                // 2027-01-02 (demande d'un utilisateur) — la date à côté de l'heure, sous les messages.
                ToggleRow(
                    title = stringResource(R.string.settings_message_date),
                    description = stringResource(R.string.settings_message_date_desc),
                    value = state.appearance.showMessageDate,
                    onChange = { v ->
                        viewModel.update { it.copy(appearance = it.appearance.copy(showMessageDate = v)) }
                    },
                )
            }

            // v1.28.12 — LA LANGUE DE L'APPLICATION, enfin atteignable.
            //
            // `settings_section_locale` et `settings_language` existaient dans les trois langues
            // depuis longtemps et n'étaient branchées NULLE PART : des chaînes traduites que
            // personne ne pouvait lire. Le sélecteur de langue par application existe désormais
            // (`res/xml/locales_config.xml`), mais il vit dans les réglages d'Android, où
            // personne ne va le chercher — le déclarer sans y mener, c'est l'offrir à moitié.
            //
            // Réservé à Android 13+ : en dessous, la page n'existe pas et l'intent n'ouvrirait
            // rien. Une entrée qui ne fait rien est pire que pas d'entrée.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                SectionCard(
                    title = stringResource(R.string.settings_section_locale),
                    icon = Icons.Outlined.Language,
                ) {
                    NavigationRow(
                        title = stringResource(R.string.settings_language),
                        description = stringResource(R.string.settings_language_desc),
                        onClick = { ouvrirLaLangueDeLApplication(ctx) },
                    )
                }
            }

            SectionCard(
                title = stringResource(R.string.settings_section_conversations),
                icon = Icons.Outlined.Forum,
            ) {
                ToggleRow(
                    title = stringResource(R.string.settings_show_avatars),
                    value = state.conversations.showAvatars,
                    onChange = { v -> viewModel.update { it.copy(conversations = it.conversations.copy(showAvatars = v)) } },
                )
                // 2026-12-18 (courriel du 2026-12-17) — ce que fait chaque sens du glissement d'une ligne de la liste.
                ReglageDesGlissements(
                    versLaFin = state.conversations.swipeTowardEnd,
                    versLeDebut = state.conversations.swipeTowardStart,
                    onVersLaFin = { a ->
                        viewModel.update { it.copy(conversations = it.conversations.copy(swipeTowardEnd = a)) }
                    },
                    onVersLeDebut = { a ->
                        viewModel.update { it.copy(conversations = it.conversations.copy(swipeTowardStart = a)) }
                    },
                )
                // v1.26.1 (audit F3) — la signature était consommée à chaque SMS sortant sans
                // qu'aucun écran ne permette de la définir. Voir [SignatureRow].
                SignatureRow(
                    current = state.conversations.signature,
                    onChange = { v ->
                        viewModel.update { it.copy(conversations = it.conversations.copy(signature = v)) }
                    },
                )
            }

            SectionCard(
                title = stringResource(R.string.settings_section_sending),
                icon = Icons.AutoMirrored.Outlined.Send,
            ) {
                ToggleRow(
                    title = stringResource(R.string.settings_delivery_reports),
                    value = state.sending.deliveryReports,
                    onChange = { v -> viewModel.update { it.copy(sending = it.sending.copy(deliveryReports = v)) } },
                )
                ToggleRow(
                    title = stringResource(R.string.settings_confirm_broadcast),
                    value = state.sending.confirmBeforeBroadcast,
                    onChange = { v -> viewModel.update { it.copy(sending = it.sending.copy(confirmBeforeBroadcast = v)) } },
                )
                // 2026-12-06 — « Annuler l'envoi », désactivé par défaut (décision de Patrice du 2026-12-06).
                ToggleRow(
                    title = stringResource(R.string.settings_undo_send),
                    value = state.sending.undoSend,
                    onChange = { v ->
                        viewModel.update { it.copy(sending = it.sending.copy(undoSend = v)) }
                    },
                    description = stringResource(R.string.settings_undo_send_hint),
                )
                // 2026-12-06 — les réponses rapides, proposées au composeur et sous « Répondre » des notifications.
                var reponsesRapidesOuvertes by remember { mutableStateOf(false) }
                NavigationRow(
                    title = stringResource(R.string.settings_quick_replies),
                    description = stringResource(R.string.settings_quick_replies_desc),
                    onClick = { reponsesRapidesOuvertes = true },
                )
                if (reponsesRapidesOuvertes) {
                    ReponsesRapidesDialog(
                        actuelles = state.sending.quickReplies,
                        onEnregistrer = { v ->
                            reponsesRapidesOuvertes = false
                            viewModel.update { it.copy(sending = it.sending.copy(quickReplies = v)) }
                        },
                        onFermer = { reponsesRapidesOuvertes = false },
                    )
                }
                // v1.28.4 — MMS de groupe, désactivé par défaut (décision produit du 2026-09-10).
                ToggleRow(
                    title = stringResource(R.string.settings_group_mms),
                    value = state.sending.groupMms,
                    onChange = { v -> viewModel.update { it.copy(sending = it.sending.copy(groupMms = v)) } },
                    description = stringResource(R.string.settings_group_mms_hint),
                )
                // v1.2.6 audit F4 — saisie facultative du MSISDN. Sans cette valeur, les MMS
                // envoyés peuvent afficher "insert-address-token" comme expéditeur dans
                // d'autres apps SMS sur certaines ROM Samsung One UI.
                MyNumberRow(
                    current = state.sending.userMsisdn,
                    onChange = { v ->
                        viewModel.update { it.copy(sending = it.sending.copy(userMsisdn = v?.takeIf { s -> s.isNotBlank() })) }
                    },
                )
                // 2026-11-10 (v1.30.1) — la SIM d'envoi par défaut. `defaultSubId` était lu par chaque voie
                // d'envoi depuis longtemps, mais aucun écran ne l'écrivait. Une SIM retirée depuis est
                // affichée « Comme Android », et c'est bien ce qui part (`SimDEnvoi`).
                if (sims.size >= 2) {
                    val simReglee = sims.firstOrNull { it.subId == state.sending.defaultSubId }
                    NavigationRow(
                        title = stringResource(R.string.settings_default_sim_title),
                        description = simReglee?.let { com.filestech.sms.ui.util.libelleDeSim(it) }
                            ?: stringResource(R.string.settings_default_sim_android),
                        onClick = { defaultSimPickerOpen = true },
                    )
                }
                // v1.21.0 — indicatif pays par défaut pour convertir les numéros nationaux
                // au format international (E.164) avant l'envoi. "Auto" = pays de la SIM.
                // Indispensable pour envoyer des numéros nationaux d'un pays depuis une SIM
                // étrangère (ex. 06… français depuis une SIM luxembourgeoise).
                val defaultRegionLabel = state.sending.defaultRegionIso
                    ?.let { iso -> "${isoToFlagEmoji(iso)} ${regionDisplayName(iso)}" }
                    ?: stringResource(R.string.settings_default_region_auto)
                NavigationRow(
                    title = stringResource(R.string.settings_default_region_title),
                    description = defaultRegionLabel,
                    onClick = { defaultRegionPickerOpen = true },
                )
                // v1.3.1 — envoi des réactions emoji au correspondant. ON par défaut. Quand
                // OFF, les réactions restent strictement locales (badge visible uniquement
                // dans SMS Tech). La description prévient explicitement du coût SMS.
                ToggleRow(
                    title = stringResource(R.string.settings_send_reactions_title),
                    description = stringResource(R.string.settings_send_reactions_desc),
                    value = state.sending.sendReactionsToRecipient,
                    onChange = { v ->
                        viewModel.update { it.copy(sending = it.sending.copy(sendReactionsToRecipient = v)) }
                    },
                )
                // v1.8.0 (bug 5 fix) — format du SMS de réaction. 3 options
                // (anciennement boolean reactionEmojiOnly à 2 valeurs) :
                //  - READABLE_FR (nouveau défaut) : "J'ai réagi par ❤️ à : «…»"
                //    — naturel et lisible pour les destinataires francophones Android
                //  - TAPBACK_EN (ancien défaut v1.7.x) : "Reacted ❤️ to «…»"
                //    — compat iMessage iPhone + Google Messages récent
                //  - EMOJI_ONLY : "❤️" seul — minimal, perd le contexte côté destinataire
                //
                // Affiché uniquement si l'envoi des réactions est activé. La transition
                // AnimatedVisibility v1.3.7 reste, on remplace juste le ToggleRow par
                // un NavigationRow + picker (cohérent avec PreviewMode / NotificationStyle
                // ajoutés en v1.8.0).
                AnimatedVisibility(
                    visible = state.sending.sendReactionsToRecipient,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val reactionFormatLabel = when (state.sending.reactionFormat) {
                        com.filestech.sms.domain.model.ReactionFormat.READABLE_FR ->
                            stringResource(R.string.settings_reaction_format_fr)
                        com.filestech.sms.domain.model.ReactionFormat.TAPBACK_EN ->
                            stringResource(R.string.settings_reaction_format_en)
                        com.filestech.sms.domain.model.ReactionFormat.EMOJI_ONLY ->
                            stringResource(R.string.settings_reaction_format_emoji)
                        com.filestech.sms.domain.model.ReactionFormat.EMOJI_WITH_QUOTE ->
                            stringResource(R.string.settings_reaction_format_emoji_quote)
                    }
                    NavigationRow(
                        title = stringResource(R.string.settings_reaction_format_title),
                        description = reactionFormatLabel,
                        onClick = { reactionFormatPickerOpen = true },
                    )
                }
                // v1.8.1 — nom inclus dans les SMS de réaction sortants au
                // format READABLE_FR. Affiché uniquement si READABLE_FR est
                // sélectionné ET envoi des réactions activé (cohérence UX).
                AnimatedVisibility(
                    visible = state.sending.sendReactionsToRecipient &&
                        state.sending.reactionFormat ==
                            com.filestech.sms.domain.model.ReactionFormat.READABLE_FR,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    SenderNameRow(
                        current = state.sending.senderDisplayName,
                        onChange = { name ->
                            viewModel.update {
                                it.copy(
                                    sending = it.sending.copy(
                                        senderDisplayName = name?.takeIf { s -> s.isNotBlank() },
                                    ),
                                )
                            }
                        },
                    )
                }
            }

            // v1.15.0 — Section extraite vers [NotificationsSection] private @Composable.
            // Comportement identique, lecture facilitée (avant : 68 lignes inline ici).
            NotificationsSection(
                notifications = state.notifications,
                onUpdate = viewModel::update,
                onOpenPreviewPicker = { previewModePickerOpen = true },
                onOpenStylePicker = { notifStylePickerOpen = true },
            )

            // v1.15.0 — Section extraite vers [SecuritySection] private @Composable.
            SecuritySection(
                security = state.security,
                isPanicDecoy = isPanicDecoy,
                onUpdate = viewModel::update,
                onOpenLockModePicker = { lockModePickerOpen = true },
                onOpenAutoLockDelayPicker = { autoLockDelayPickerOpen = true },
                panicCodeSet = panicCodeSet,
                onOpenPanicCodeSetup = { panicCodeSetupOpen = true },
                onOpenPanicCodeClearConfirm = { panicCodeClearConfirmOpen = true },
                onOpenVaultPinSetup = { vaultPinSetupOpen = true },
                onOpenVaultPinDisable = { vaultPinDisableOpen = true },
                onOpenVaultPinForgetConfirm = { vaultPinForgetConfirmOpen = true },
                onOpenPurgeBlockedConfirm = { showPurgeBlockedConfirm = true },
                onOpenAutoDeletePicker = { autoDeletePickerOpen = true },
            )

            // v1.9.0 — Safety call. Section dédiée pour clarté visuelle :
            // c'est une feature de sécurité PERSONNELLE (envoyer SMS à mes
            // proches si je ne donne plus signe de vie), distincte de la
            // sécurité du DEVICE (verrouillage, panic mode).
            // v1.10.0 audit SEC-1 (extension) — masquée en PanicDecoy par
            // cohérence avec Mode urgence : ne pas révéler à l'agresseur
            // l'existence des features de sécurité personnelle.
            if (!isPanicDecoy) {
                SectionCard(
                    title = stringResource(R.string.settings_section_safety_call),
                    icon = Icons.Outlined.Shield,
                ) {
                    val safetyCall = state.security.safetyCall
                    // Hissés au niveau de la composition : les appeler dans le lambda déclencherait
                    // `LocalContextGetResourceValueCall` (lint), et un `ctx.getString` dans un
                    // rappel ne suit pas les changements de langue.
                    val imOkResetMessage = stringResource(R.string.settings_safety_call_im_ok_snack)
                    val imOkStopsRelancesMessage =
                        stringResource(R.string.settings_safety_call_im_ok_stops_relances)
                    // 🔴 v1.27.3 — CETTE CONDITION EST REVENUE À `enabled` SEUL, ET C'EST DÉLIBÉRÉ.
                    //
                    // Une première tentative de fermer SC-1273-05 avait écrit `enabled ||
                    // isTriggered` ici. C'était faux : ce composant s'appelle `SafetyCallArmedRecap`
                    // et sa puce dit « Activé » en couleur primaire. Avec une séquence terminale non
                    // acquittée — `enabled = false`, `triggeredAt` encore posé — les Réglages
                    // annonçaient donc **« Activé » sur une protection éteinte**. Constaté par
                    // Patrice sur son S24 dans les minutes suivant l'installation.
                    //
                    // C'est exactement le défaut que tout ce lot combat, reproduit en voulant le
                    // corriger : faire croire à une protection qui n'existe pas. L'état terminal
                    // s'affiche donc dans la branche « désactivé », où il est vrai.
                    if (safetyCall.enabled) {
                        // Récap visible quand armé : durée, restant, contacts,
                        // template + 2 actions (Modifier / Je vais bien).
                        SafetyCallArmedRecap(
                            config = safetyCall,
                            remainingMs = safetyCallRemainingMs,
                            onModify = onOpenSafetyCall,
                            onImOk = {
                                // v1.27.2 — deux sens, selon qu'une séquence de relances est ouverte
                                // ou non. Décision de Patrice, 2026-08-05.
                                //
                                //  - AVANT déclenchement : « Je vais bien » remet le minuteur à zéro,
                                //    comportement d'origine.
                                //  - APRÈS déclenchement : il **désactive** le Safety Call et arrête
                                //    les relances. Le cycle est clos ; la personne a confirmé aller
                                //    bien, elle réarmera quand elle le voudra. Se contenter de
                                //    remettre le minuteur à zéro laisserait `triggeredAt` posé et les
                                //    relances continueraient de partir.
                                val wasTriggered = safetyCall.isTriggered
                                viewModel.update { s ->
                                    val cfg = s.security.safetyCall
                                    s.copy(
                                        security = s.security.copy(
                                            // v1.27.2 (audit Codex, SC-03) — un seul appel, partagé avec
                                            // le tap sur la notification et l'ouverture de
                                            // l'application. La branche `isTriggered` oubliait de
                                            // remettre les horloges à zéro, et la branche normale
                                            // oubliait de fermer la séquence : chacune faisait la
                                            // moitié du travail de l'autre.
                                            safetyCall = cfg.withActivityReset(
                                                disarmIfTriggered = true,
                                            ),
                                        ),
                                    )
                                }
                                rootScope.launch {
                                    snackbarHost.showSnackbar(
                                        if (wasTriggered) {
                                            imOkStopsRelancesMessage
                                        } else {
                                            imOkResetMessage
                                        },
                                    )
                                }
                            },
                        )
                    } else {
                        NavigationRow(
                            title = stringResource(R.string.settings_safety_call_title),
                            // v1.27.3 (relecture Codex, SC-1273-05) — L'ÉTAT TERMINAL SE DIT ICI.
                            //
                            // Le désarmement de fin de séquence écrit `enabled = false` dans la
                            // transaction du dernier envoi : l'état terminal nominal passe donc
                            // toujours par cette branche. Elle n'affichait qu'un « Désactivé » nu, et
                            // il fallait ouvrir l'écran de configuration puis descendre jusqu'à
                            // l'historique pour comprendre qu'une alerte venait de partir.
                            //
                            // Le dire ici est à la fois vrai et suffisant : la protection **est**
                            // coupée, et on ajoute seulement ce qui manquait — qu'elle l'est parce
                            // qu'une alerte est allée au bout.
                            description = if (safetyCall.isTriggered) {
                                stringResource(R.string.settings_safety_call_disabled_after_alert)
                            } else {
                                stringResource(R.string.settings_safety_call_disabled)
                            } + "\n" + stringResource(R.string.settings_safety_call_desc),
                            onClick = onOpenSafetyCall,
                        )
                    }
                }
            }

            // v1.10.0 — Mode urgence. Section dédiée, distincte du Safety call :
            // ici c'est l'user qui DÉCLENCHE activement (bouton hold 3s) ; le
            // Safety call est passif (timer d'inactivité). Cohérence des
            // contacts garantie par la réutilisation de la même liste.
            // v1.10.0 audit SEC-1 — entièrement masquée en PanicDecoy
            // (l'agresseur ne doit pas savoir que la feature existe).
            // v1.15.0 — Section extraite vers [EmergencySection] private @Composable.
            if (!isPanicDecoy) {
                EmergencySection(
                    security = state.security,
                    onUpdate = viewModel::update,
                    onOpenEmergencySetup = onOpenEmergencySetup,
                    onOpenEmergency = onOpenEmergency,
                    positionAccordee = localisation.accordee,
                    onRequestLocationPermission = localisation.demander,
                )
            }

            SectionCard(
                title = stringResource(R.string.settings_section_blocking),
                icon = Icons.Outlined.Block,
            ) {
                // v1.28.13 (balayage des permissions refusées, MR F-Droid !38458) — sans accès aux
                // contacts, `IncomingBlockPolicy` ne peut savoir qui est inconnu et laisse TOUT
                // passer, à dessein (bloquer sur une ignorance couperait toute réception). Mais
                // l'interrupteur restait sur « activé » sans rien dire : on le dit sous lui.
                val contactsAccordes = rememberPermissionAccordee(android.Manifest.permission.READ_CONTACTS)
                ToggleRow(
                    title = stringResource(R.string.settings_block_unknown),
                    value = state.blocking.blockUnknown,
                    onChange = { v -> viewModel.update { it.copy(blocking = it.blocking.copy(blockUnknown = v)) } },
                    // 2026-10-29 — l'effet est dit AVANT d'activer : `IncomingBlockPolicy` écarte le
                    // message à la réception, sans notification ni copie (pas même le filet de
                    // secours de `SmsDeliverReceiver`), et un expéditeur alphanumérique n'est
                    // jamais un contact. Activé sans accès aux contacts, l'avertissement prime :
                    // rien n'est alors bloqué.
                    description = if (state.blocking.blockUnknown && !contactsAccordes) {
                        stringResource(R.string.settings_block_unknown_no_contacts)
                    } else {
                        stringResource(R.string.settings_block_unknown_desc)
                    },
                )
                NavigationRow(stringResource(R.string.settings_manage_blocked), onClick = onOpenBlocked)
            }

            // v1.15.1 — Section dédiée Messages programmés. Avant : noyée dans "Blocage" →
            // confusion conceptuelle (un message différé n'a rien à voir avec un blocage).
            // Section autonome plus visible et cohérente avec la nature de la feature.
            //
            // v1.28.3 (F02) — cette carte reste VISIBLE en session leurre, et c'est un choix,
            // pas un oubli. Ses quatre voisines gardées (Coffre, Verrouillage, Appel de
            // sécurité, Sauvegarde) le sont parce que leur existence même trahirait qu'il y a
            // quelque chose à cacher. Un message programmé est une commodité ordinaire : la
            // masquer appauvrirait le leurre sans rien protéger.
            //
            // Ce qui devait être corrigé, et l'a été, c'est le CONTENU : `observePending` et
            // `observeFailed` rendaient le corps et les destinataires des messages programmés
            // depuis une conversation du coffre, sans jamais demander le second facteur.
            // `ScheduledMessageRepositoryImpl` applique désormais la même règle de visibilité
            // que les conversations — en leurre comme coffre fermé, la liste est vide.
            SectionCard(
                title = stringResource(R.string.settings_section_scheduled),
                icon = Icons.Outlined.Schedule,
            ) {
                NavigationRow(
                    title = stringResource(R.string.settings_scheduled_messages),
                    description = stringResource(R.string.settings_scheduled_messages_desc),
                    onClick = onOpenScheduledMessages,
                )
            }

            // v1.26.1 (audit C2) — masquée en leurre, comme les sections Safety call et Mode
            // urgence. La sauvegarde exporte les conversations du coffre.
            //
            // ⚠️ v1.28.3 — ce commentaire disait « c'était la SEULE voie de lecture du coffre qui
            // n'était pas gardée ». C'était faux, et la relecture externe (F02) l'a montré :
            // l'écran « Messages programmés » en était une autre, et il rendait le corps et les
            // destinataires en clair. Une affirmation d'exhaustivité vieillit mal — celle-ci a
            // masqué le trou voisin pendant deux versions.
            //
            // Le vrai verrou est côté accès
            // (`BackupService.writeSmsbk` refuse en `PanicDecoy`) ; ceci évite en plus de
            // proposer une action vouée au refus.
            if (!isPanicDecoy) {
                SectionCard(
                    title = stringResource(R.string.settings_section_backup),
                    icon = Icons.Outlined.Backup,
                ) {
                    NavigationRow(stringResource(R.string.settings_backup_now), onClick = onOpenBackup)
                    NavigationRow(stringResource(R.string.settings_restore), onClick = onOpenBackup)
                    NavigationRow(stringResource(R.string.migration_title), onClick = onOpenMigration)
                }
            }

            SectionCard(
                title = stringResource(R.string.settings_section_advanced),
                icon = Icons.Outlined.Tune,
            ) {
                // v1.27.12 — le bouton passe SOUS la description au lieu d'occuper le
                // `trailingContent`. Meme defaut que le bandeau de [ConversationsScreen] et meme
                // cause : le bouton y prenait sa largeur intrinseque et laissait au texte une
                // colonne de quelques caracteres. Visible des qu'on cumule un ecran etroit et une
                // police agrandie — mesure sur un Redmi 9C a 360 dp et `font_scale` 1,33.
                val estParDefaut = viewModel.defaultAppManager.isDefault()
                ListItem(
                    content = { Text(stringResource(R.string.settings_default_sms_app)) },
                    supportingContent = {
                        Column {
                            Text(
                                text = if (estParDefaut) {
                                    stringResource(R.string.settings_is_default)
                                } else {
                                    stringResource(R.string.error_not_default_app)
                                },
                            )
                            if (!estParDefaut) {
                                Spacer(Modifier.size(10.dp))
                                Button(onClick = {
                                    viewModel.defaultAppManager.buildChangeDefaultIntent()
                                        ?.let { defaultLauncher.launch(it) }
                                }) { Text(stringResource(R.string.settings_set_default)) }
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                // Audit U15: label said "Archived" but the row opened the Blocked screen. Removed —
                // archived conversations are reached from the Conversations top bar (icon Inventory2),
                // and the Blocked list has its own dedicated row right above.
                // v1.3.0 — re-sync complète depuis le content provider Android. Utile pour
                // récupérer un historique purgé par erreur (le system provider conserve les SMS
                // indépendamment de l'app). Le re-import dedup via l'index UNIQUE telephony_uri.
                NavigationRow(
                    title = stringResource(R.string.settings_resync_title),
                    description = stringResource(R.string.settings_resync_desc),
                    // v1.8.0 — dialog de confirmation (peut faire ré-apparaître
                    // des conversations précédemment supprimées si toujours
                    // présentes dans le content provider système).
                    onClick = { showResyncConfirm = true },
                )
                // v1.3.10 + v1.4.1 — Mode résistant OPT-IN (KeepAliveService foreground
                // permanent). Toggle exposé pour TOUS les téléphones car la détection ROM
                // est conservatrice : certains utilisateurs sur ROM "propre" pourraient
                // quand même vouloir activer ; certains sur ROM "agressive" pourraient avoir
                // whitelisté SMS Tech à la main et ne pas vouloir la notif persistante. La
                // description liste les ROMs concernées pour aider la décision.
                // **v1.4.1** : retrait du dialog onboarding qui auto-proposait l'activation
                // sur Xiaomi/Redmi — trop pushy, des users tapaient "Activer" sans
                // comprendre la notif persistante.
                ToggleRow(
                    title = stringResource(R.string.settings_keep_alive_title),
                    description = stringResource(R.string.settings_keep_alive_desc),
                    value = state.advanced.keepAliveService,
                    onChange = { v ->
                        // v1.3.10 (C4) — single source of truth: only persist the flag here.
                        // [MainApplication] observes the DataStore via `distinctUntilChanged`
                        // and calls `KeepAliveService.start/stop` within ~50 ms — well under
                        // the threshold of perceptibility. The previous inline `start/stop`
                        // was redundant and caused a double `startForeground` on the same
                        // notification id, which produced a brief notif-flash on MIUI.
                        viewModel.update { it.copy(advanced = it.advanced.copy(keepAliveService = v)) }
                    },
                )
                // v1.8.0 — dialog de confirmation (les préférences reviennent
                // aux defaults, mais les conversations restent intactes).
                //
                // v1.27.11 (revue externe GitLab !38458, constat 1) — cette rangée reste
                // volontairement VISIBLE en session leurre, contrairement aux sections
                // Sauvegarde / Safety call / Mode urgence : une app SMS ordinaire sait
                // réinitialiser ses réglages, et la masquer signalerait qu'il y a quelque chose
                // à cacher. Ce qui la rendait dangereuse ici n'était pas sa visibilité mais son
                // effet — elle remettait `lockMode` et `vaultPinEnabled` à leurs défauts. C'est
                // [SettingsViewModel.resetAll] qui préserve désormais le bloc sécurité, et c'est
                // le bon endroit : un garde d'écran ne dit rien du prochain point d'entrée.
                NavigationRow(
                    stringResource(R.string.settings_reset_all),
                    onClick = { showResetAllConfirm = true },
                )
                NavigationRow(
                    stringResource(R.string.settings_nuke_data),
                    onClick = { showNuke = true },
                    destructive = true,
                )
            }

            Spacer(Modifier.size(8.dp))
            // About lives outside the card stack — it's a meta link, not a settings group.
            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = com.filestech.sms.ui.theme.settingsBlockColor(MaterialTheme.colorScheme),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    NavigationRow(stringResource(R.string.about_title), onClick = onOpenAbout)
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (showNuke) {
        // Audit U16: destructive dialog — Cancel really autofocused (FocusRequester wired below)
        // + confirm action surfaced in errorContainer so accidental taps require visual intent.
        // The "nuke" call is irreversible.
        val cancelFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        AlertDialog(
            onDismissRequest = { showNuke = false },
            title = { Text(stringResource(R.string.settings_nuke_data)) },
            // v1.28.6 — l'avertissement dit desormais que les messages du TELEPHONE partent aussi
            // (c'est ce que la purge fait depuis cette version), et, quand SMS Tech n'est pas
            // l'application SMS par defaut, que le systeme le lui refusera. Deux textes plutot
            // qu'un seul conditionnel : celui qui s'ajoute est un AVERTISSEMENT, il porte la
            // couleur d'erreur, et la promesse principale ne se reecrit pas selon l'etat.
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_nuke_confirm))
                    if (!viewModel.defaultAppManager.isDefault()) {
                        Text(
                            text = stringResource(R.string.settings_nuke_confirm_not_default),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = { viewModel.nukeData(); showNuke = false },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = androidx.compose.ui.graphics.Color(0xFFC62828),
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNuke = false },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.28.6 — L'EFFACEMENT N'A PAS TOUT EMPORTE, ET CELA SE DIT.
    //
    // Le dialogue de confirmation promet « irréversible ». Quand le système refuse la suppression
    // des messages du téléphone — en pratique parce que SMS Tech n'est pas l'application SMS par
    // défaut — la promesse est fausse, et une promesse fausse est pire que pas de promesse. Un
    // seul bouton : il n'y a rien à décider, seulement à savoir. Sa fermeture déclenche le
    // redémarrage que la purge avait mis en attente pour laisser ce message se lire.
    // v1.28.9 (septième note d'Andrew, constat 2) — trois causes possibles, dites séparément par
    // [EffacementIncompletTexte] : l'écran est au seuil de complexité de detekt.
    nukeResultat?.let { resultat ->
        val incomplet = resultat.incomplet
        AlertDialog(
            onDismissRequest = { /* lecture obligatoire : seul le bouton ferme */ },
            icon = {
                Icon(
                    imageVector = if (incomplet) Icons.Outlined.WarningAmber else Icons.Outlined.Check,
                    contentDescription = null,
                    tint = if (incomplet) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            },
            title = {
                Text(
                    text = stringResource(
                        if (incomplet) {
                            R.string.settings_nuke_residue_title
                        } else {
                            R.string.settings_nuke_done_title
                        },
                    ),
                    color = if (incomplet) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            },
            text = {
                if (incomplet) {
                    EffacementIncompletTexte(resultat)
                } else {
                    Text(stringResource(R.string.settings_nuke_done_body))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    nukeResultat = null
                    viewModel.terminerEffacement()
                }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    if (textScalePickerOpen) {
        TextScalePickerDialog(
            current = state.appearance.textScale,
            onPick = { scale ->
                textScalePickerOpen = false
                viewModel.update { it.copy(appearance = it.appearance.copy(textScale = scale)) }
            },
            onDismiss = { textScalePickerOpen = false },
        )
    }

    if (bubbleColorPickerOpen) {
        CouleurDesBullesDialog(
            current = state.appearance.defaultBubbleColorArgb,
            onPick = { argb ->
                bubbleColorPickerOpen = false
                viewModel.update { it.copy(appearance = it.appearance.copy(defaultBubbleColorArgb = argb)) }
            },
            onDismiss = { bubbleColorPickerOpen = false },
        )
    }

    // v1.26.1 (audit F4) — sélecteur du délai de verrouillage automatique.
    if (autoLockDelayPickerOpen) {
        AutoLockDelayPickerDialog(
            current = state.security.autoLockDelay,
            onPick = { delay ->
                autoLockDelayPickerOpen = false
                viewModel.update { it.copy(security = it.security.copy(autoLockDelay = delay)) }
            },
            onDismiss = { autoLockDelayPickerOpen = false },
        )
    }
    if (lockModePickerOpen) {
        val biometricCtx = androidx.compose.ui.platform.LocalContext.current
        // v1.26.0 — libelle resolu ICI, dans la composition, et non via `Context.getString`
        // au fond d'une coroutine : lint le refuse (LocalContextGetResourceValueCall), et il
        // a raison — un changement de langue ne serait pas repercute sur un texte lu hors
        // composition.
        val biometricUnavailableMsg = stringResource(R.string.lock_biometric_unavailable)
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        LockModePickerDialog(
            currentMode = state.security.lockMode,
            onPick = { mode ->
                lockModePickerOpen = false
                when (mode) {
                    // v1.25.3 (audit M23) — un simple tap sur « Aucun » supprimait le PIN et
                    // désarmait le verrouillage, sans retour possible. Le geste est aussi
                    // destructif que le retrait du PIN du coffre : même confirmation. No-op
                    // silencieux si le verrou est déjà désactivé — rien à confirmer.
                    com.filestech.sms.domain.settings.LockMode.OFF ->
                        if (state.security.lockMode != com.filestech.sms.domain.settings.LockMode.OFF) {
                            lockClearConfirmOpen = true
                        }
                    com.filestech.sms.domain.settings.LockMode.PIN -> {
                        // PIN-only: opens the 2-field setup. If already on BIOMETRIC, this also
                        // strips the biometric flag back down.
                        if (state.security.lockMode == com.filestech.sms.domain.settings.LockMode.BIOMETRIC) {
                            viewModel.disableBiometric()
                        } else {
                            pinSetupOpen = true
                        }
                    }
                    com.filestech.sms.domain.settings.LockMode.BIOMETRIC -> {
                        // Biometric requires a PIN as fallback. If none yet → run PIN setup first;
                        // the post-PIN flow will flip to BIOMETRIC. Otherwise just promote in place.
                        if (state.security.lockMode == com.filestech.sms.domain.settings.LockMode.OFF) {
                            pinSetupOpen = true
                            // We rely on the user re-picking BIOMETRIC after setting the PIN —
                            // safer than auto-switching behind a successful PIN setup.
                        } else {
                            scope.launch {
                                // v1.25.3 (audit H2) — vérifier la Classe 3 AVANT d'armer. Sans
                                // ce garde, on laissait activer un déverrouillage biométrique que
                                // LockScreen refuserait ensuite de déclencher : le réglage
                                // affichait « Biométrie » pour quelque chose qui ne se produisait
                                // jamais.
                                val ok = com.filestech.sms.ui.security.StrongBiometrics
                                    .isAvailable(biometricCtx) && viewModel.enableBiometricOverPin()
                                if (!ok) {
                                    android.widget.Toast.makeText(
                                        biometricCtx,
                                        biometricUnavailableMsg,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            },
            onDismiss = { lockModePickerOpen = false },
        )
    }

    if (autoDeletePickerOpen) {
        AutoDeleteDialog(
            current = state.security.autoDeleteOlderThanDays,
            onSelect = { days ->
                // Persist mais on NE ferme PAS le dialog : l'utilisateur peut vouloir
                // enchaîner sur "Effacer maintenant" avec la nouvelle profondeur.
                viewModel.update { it.copy(security = it.security.copy(autoDeleteOlderThanDays = days)) }
            },
            onPurgeNow = { /* delegated to confirm dialog */ },
            onRequestConfirm = { autoDeletePurgeConfirmOpen = true },
            onDismiss = { autoDeletePickerOpen = false },
        )
    }

    if (autoDeletePurgeConfirmOpen) {
        val days = state.security.autoDeleteOlderThanDays ?: 0
        if (days > 0) {
            PurgeNowConfirmDialog(
                days = days,
                countLoader = { viewModel.countHistoryToPurge(days) },
                onConfirm = {
                    viewModel.purgeHistoryNow(days)
                    autoDeletePurgeConfirmOpen = false
                    autoDeletePickerOpen = false
                },
                onDismiss = { autoDeletePurgeConfirmOpen = false },
            )
        } else {
            // Cas sentinelle : `days = 0` ne devrait pas arriver car le bouton est
            // disabled, mais on ferme proprement si on y est tombé via une race.
            autoDeletePurgeConfirmOpen = false
        }
    }

    if (pinSetupOpen) {
        PinSetupDialog(
            onConfirm = { pin ->
                viewModel.setPin(pin)
                pinSetupOpen = false
            },
            onDismiss = { pinSetupOpen = false },
        )
    }

    // v1.26.0 — meme dialogue que le PIN principal, titre different. Le refus d'un code
    // identique au PIN est traite dans [AppLockManager.setPanicCode] et remonte par un evenement.
    if (panicCodeSetupOpen) {
        PinSetupDialog(
            titleRes = R.string.settings_panic_code,
            onConfirm = { code ->
                viewModel.setPanicCode(code)
                panicCodeSetupOpen = false
            },
            onDismiss = { panicCodeSetupOpen = false },
        )
    }

    if (panicCodeClearConfirmOpen) {
        AlertDialog(
            onDismissRequest = { panicCodeClearConfirmOpen = false },
            title = { Text(stringResource(R.string.settings_panic_code_clear_title)) },
            text = { Text(stringResource(R.string.settings_panic_code_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearPanicCode()
                    panicCodeClearConfirmOpen = false
                }) { Text(stringResource(R.string.settings_panic_code_clear_action)) }
            },
            dismissButton = {
                TextButton(onClick = { panicCodeClearConfirmOpen = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (previewModePickerOpen) {
        PreviewModePickerDialog(
            current = state.notifications.previewMode,
            onSelect = { mode ->
                viewModel.update {
                    it.copy(notifications = it.notifications.copy(previewMode = mode))
                }
                previewModePickerOpen = false
            },
            onDismiss = { previewModePickerOpen = false },
        )
    }

    if (notifStylePickerOpen) {
        NotificationStylePickerDialog(
            current = state.notifications.style,
            onSelect = { style ->
                viewModel.update {
                    it.copy(notifications = it.notifications.copy(style = style))
                }
                notifStylePickerOpen = false
            },
            onDismiss = { notifStylePickerOpen = false },
        )
    }

    // v1.8.0 — Dialog de confirmation : Resync depuis le téléphone.
    // Pattern Files Tech : autofocus Cancel + bouton confirm primary action.
    // v1.10.0 — BrandBlue + blanc (demande user 2026-05-21), action non
    // destructive (re-importe depuis content://sms, pas de perte).
    if (showResyncConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        AlertDialog(
            onDismissRequest = { showResyncConfirm = false },
            title = { Text(stringResource(R.string.settings_resync_confirm_title)) },
            text = { Text(stringResource(R.string.settings_resync_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        viewModel.forceResyncFromTelephony()
                        showResyncConfirm = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandBlue,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResyncConfirm = false },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.8.0 — Dialog de confirmation : Réinitialiser tous les réglages.
    // Pattern Files Tech : autofocus Cancel — l'user qui tape rapidement après
    // un précédent dialog ne réinitialise pas par réflexe.
    // v1.10.0 — confirm BrandBlue + blanc (demande user 2026-05-21).
    // Action remet les réglages aux défauts mais NE touche PAS aux messages
    // (donc non-destructive au sens contenu utilisateur), ni — depuis v1.27.11 — aux
    // réglages de sécurité. Le corps du dialogue le dit maintenant explicitement : il
    // annonçait « toutes vos préférences » alors que la portée réelle s'arrête au confort.
    if (showResetAllConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        AlertDialog(
            onDismissRequest = { showResetAllConfirm = false },
            title = { Text(stringResource(R.string.settings_reset_all_confirm_title)) },
            text = { Text(stringResource(R.string.settings_reset_all_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        viewModel.resetAll()
                        showResetAllConfirm = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandBlue,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetAllConfirm = false },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.8.0 — Dialog de confirmation : Purger les conversations bloquées.
    // Action IRRÉVERSIBLE → autofocus Cancel critique + couleur error pour
    // éviter qu'un user clique "OK" par réflexe et perde ses conv.
    if (showPurgeBlockedConfirm) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { cancelFocus.requestFocus() }
        AlertDialog(
            onDismissRequest = { showPurgeBlockedConfirm = false },
            title = { Text(stringResource(R.string.settings_purge_blocked_confirm_title)) },
            text = { Text(stringResource(R.string.settings_purge_blocked_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        viewModel.purgeBlockedConversations()
                        showPurgeBlockedConfirm = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        // v1.9.0 — passe de `errorContainer` (rose pâle Material 3)
                        // à `BrandDanger` (rouge logo) pour cohérence cross-app
                        // avec les autres boutons destructifs.
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPurgeBlockedConfirm = false },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (reactionFormatPickerOpen) {
        ReactionFormatPickerDialog(
            current = state.sending.reactionFormat,
            onSelect = { fmt ->
                viewModel.update {
                    // v1.8.0 (bug 5 fix) — synchronise le legacy `reactionEmojiOnly`
                    // au passage pour qu'un downgrade éventuel vers v1.7.x retrouve
                    // un état cohérent (EMOJI_ONLY → true, autres → false).
                    val legacyEmojiOnly = fmt == com.filestech.sms.domain.model.ReactionFormat.EMOJI_ONLY
                    it.copy(
                        sending = it.sending.copy(
                            reactionFormat = fmt,
                            reactionEmojiOnly = legacyEmojiOnly,
                        ),
                    )
                }
                reactionFormatPickerOpen = false
            },
            onDismiss = { reactionFormatPickerOpen = false },
        )
    }

    if (defaultRegionPickerOpen) {
        DefaultRegionPickerDialog(
            current = state.sending.defaultRegionIso,
            onSelect = { iso ->
                viewModel.update { it.copy(sending = it.sending.copy(defaultRegionIso = iso)) }
                defaultRegionPickerOpen = false
            },
            onDismiss = { defaultRegionPickerOpen = false },
        )
    }

    // 2026-11-10 (v1.30.1) — la SIM d'envoi par défaut : « Comme Android » (`null`, le comportement d'avant),
    // puis chaque SIM active. L'aide, en tête et non sous « Comme Android », décrit le réglage et dit que le
    // fil choisit lui-même. Un réglage pointant une SIM retirée ne coche rien : il vaut « Comme Android ».
    // Écrit ici plutôt qu'en fonction : ce fichier est au plafond de fonctions de detekt.
    if (defaultSimPickerOpen && sims.size >= 2) {
        val reglee = state.sending.defaultSubId?.takeIf { id -> sims.any { it.subId == id } }
        val choisir: (Int?) -> Unit = { subId ->
            viewModel.update { it.copy(sending = it.sending.copy(defaultSubId = subId)) }
            defaultSimPickerOpen = false
        }
        AlertDialog(
            onDismissRequest = { defaultSimPickerOpen = false },
            title = { Text(stringResource(R.string.settings_default_sim_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_default_sim_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    PreviewModeOption(
                        label = stringResource(R.string.settings_default_sim_android),
                        hint = null,
                        selected = reglee == null,
                        onClick = { choisir(null) },
                    )
                    for (sim in sims) {
                        PreviewModeOption(
                            label = com.filestech.sms.ui.util.libelleDeSim(sim),
                            hint = null,
                            selected = reglee == sim.subId,
                            onClick = { choisir(sim.subId) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { defaultSimPickerOpen = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.13.0 — Dialog setup PIN/pass coffre : saisie + confirmation.
    // v1.27.10 — le MEME dialogue sert au remplacement, avec un champ « PIN actuel » en tete
    // des lors qu'un PIN est deja en place. Un seul aller-retour, donc aucune autorisation a
    // faire vivre entre deux dialogues — c'est ce report d'etat qui aurait recree la faille.
    if (vaultPinSetupOpen) {
        VaultPinSetupDialog(
            appPinHint = state.security.lockMode == com.filestech.sms.domain.settings.LockMode.PIN ||
                state.security.lockMode == com.filestech.sms.domain.settings.LockMode.BIOMETRIC,
            requireCurrent = state.security.vaultPinEnabled,
            onSubmit = { current, newPin -> viewModel.submitVaultPin(current, newPin) },
            probeLockout = { viewModel.vaultLockoutRemainingMs() },
            onSaved = {
                vaultPinSetupOpen = false
                rootScope.launch {
                    snackbarHost.showSnackbar(resources.getString(R.string.settings_vault_pin_saved))
                }
            },
            onDismiss = { vaultPinSetupOpen = false },
        )
    }

    // v1.25.3 (audit M23) — Dialog confirmation désactivation du verrou de l'app. Même patron
    // que le retrait du PIN du coffre juste en dessous : confirm BrandDanger, Annuler autofocus.
    if (lockClearConfirmOpen) {
        val cancelFocus = remember { FocusRequester() }
        // `runCatching` comme dans `DestructiveConfirmDialog` : `requestFocus()` jette si le nœud
        // n'est pas encore attaché, et perdre l'autofocus vaut mieux que planter les Réglages.
        LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
        AlertDialog(
            onDismissRequest = { lockClearConfirmOpen = false },
            title = { Text(stringResource(R.string.settings_lock_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_lock_clear_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        viewModel.clearLock()
                        lockClearConfirmOpen = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.settings_lock_clear_confirm_action)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { lockClearConfirmOpen = false },
                    modifier = Modifier.focusRequester(cancelFocus).focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.13.0 — retrait du PIN/pass coffre (l'utilisateur desactive le toggle).
    //
    // v1.27.10 (revue externe GitLab !38458) — c'etait une SIMPLE confirmation. Retirer le
    // second facteur ne demandait donc que le premier, et quiconque connaissait le PIN
    // d'application ouvrait le coffre en deux tapes. Le PIN en place est desormais exige, sous
    // la meme temporisation que l'entree dans le coffre.
    if (vaultPinDisableOpen) {
        com.filestech.sms.ui.components.PinEntryDialog(
            title = stringResource(R.string.settings_vault_pin_clear_confirm_title),
            description = stringResource(R.string.settings_vault_pin_clear_confirm_body),
            confirmLabel = stringResource(R.string.action_disable),
            onVerify = { candidate -> viewModel.disableVaultPin(candidate) },
            probeLockout = { viewModel.vaultLockoutRemainingMs() },
            onVerified = {
                vaultPinDisableOpen = false
                rootScope.launch {
                    snackbarHost.showSnackbar(resources.getString(R.string.settings_vault_pin_cleared))
                }
            },
            onCancel = { vaultPinDisableOpen = false },
        )
    }

    // v1.27.10 — porte de sortie « PIN du coffre oublie ». Elle EXISTE, parce qu'un secret
    // irrecuperable sans issue est un piege ; elle est DESTRUCTIVE, parce qu'une issue gratuite
    // serait le contournement qu'on vient de fermer. Le contenu du coffre part avec le PIN.
    if (vaultPinForgetConfirmOpen) {
        val cancelFocus = remember { FocusRequester() }
        // Même garde que les autres confirmations destructives de l'écran.
        LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
        AlertDialog(
            onDismissRequest = { vaultPinForgetConfirmOpen = false },
            title = { Text(stringResource(R.string.settings_vault_pin_forgot_confirm_title)) },
            text = { Text(stringResource(R.string.settings_vault_pin_forgot_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        viewModel.forgetVaultPinAndPurge()
                        vaultPinForgetConfirmOpen = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.settings_vault_pin_forgot_confirm_action)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { vaultPinForgetConfirmOpen = false },
                    modifier = Modifier.focusRequester(cancelFocus).focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.28.2 — la sortie de secours de la sortie de secours.
    //
    // Elle n'existe que parce que le refus prudent de la v1.28.1 pouvait devenir une IMPASSE :
    // une liaison durablement fausse — un `telephony_uri` restaure d'un autre telephone — fait
    // echouer le garde d'identite a chaque essai, a l'identique, et l'utilisateur qui a oublie
    // son PIN n'avait plus d'issue. Une porte de sortie qui ne s'ouvre jamais n'en est pas une.
    //
    // Elle ne s'affiche qu'au SECOND echec, et elle dit ce qu'elle coute avant d'agir : le
    // consentement doit etre eclaire, sinon ce n'est pas un consentement.
    val resteAuTelephone = vaultPinForceConfirm
    if (resteAuTelephone != null) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
        AlertDialog(
            onDismissRequest = { vaultPinForceConfirm = null },
            title = { Text(stringResource(R.string.settings_vault_pin_force_title)) },
            text = {
                Text(
                    pluralStringResource(R.plurals.settings_vault_pin_force_body, resteAuTelephone, resteAuTelephone),
                )
            },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        viewModel.forgetVaultPinAndPurge(force = true)
                        vaultPinForceConfirm = null
                    },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.settings_vault_pin_force_action)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { vaultPinForceConfirm = null },
                    modifier = Modifier.focusRequester(cancelFocus).focusable(),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    // v1.14.1 — `EmergencyCallBehaviorPickerDialog` retiré (setting orphelin
    // post-redesign EmergencyScreen full-page direct-call).
}

/**
 * v1.8.0 (bug 3 fix HIGH 3a) — picker pour [com.filestech.sms.data.local.datastore
 * .PreviewMode]. Pattern strictement aligné sur [LockModePickerDialog] (radio + label +
 * hint sous-titre pour les options dont l'effet est non-évident).
 *
 * Le hint sous l'option `NEVER` est crucial : c'est exactement le scénario du bug 3
 * remonté par l'utilisateur (son joué, notif invisible). Documenter explicitement
 * "le son est joué mais rien ne s'affiche sur l'écran de verrouillage" élimine la
 * confusion.
 */
@Composable
private fun PreviewModePickerDialog(
    current: com.filestech.sms.domain.settings.PreviewMode,
    onSelect: (com.filestech.sms.domain.settings.PreviewMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_notif_preview)) },
        text = {
            Column {
                PreviewModeOption(
                    label = stringResource(R.string.settings_notif_preview_always),
                    hint = null,
                    selected = current == com.filestech.sms.domain.settings.PreviewMode.ALWAYS,
                    onClick = { onSelect(com.filestech.sms.domain.settings.PreviewMode.ALWAYS) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_notif_preview_unlocked),
                    hint = stringResource(R.string.settings_notif_preview_unlocked_hint),
                    selected = current == com.filestech.sms.domain.settings.PreviewMode.WHEN_UNLOCKED,
                    onClick = { onSelect(com.filestech.sms.domain.settings.PreviewMode.WHEN_UNLOCKED) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_notif_preview_never),
                    hint = stringResource(R.string.settings_notif_preview_never_hint),
                    selected = current == com.filestech.sms.domain.settings.PreviewMode.NEVER,
                    onClick = { onSelect(com.filestech.sms.domain.settings.PreviewMode.NEVER) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
internal fun PreviewModeOption(
    label: String,
    hint: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.size(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label)
            if (hint != null) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * v1.8.0 (bug 3 fix MEDIUM 3b) — picker pour [com.filestech.sms.data.local.datastore
 * .NotificationStyle] (anciennement dead field). Wire l'enum à l'effet réel côté
 * [com.filestech.sms.system.notifications.IncomingMessageNotifier] :
 *  - HEADS_UP → canal IMPORTANCE_HIGH (default Android, heads-up + son)
 *  - SILENT → canal IMPORTANCE_LOW dédié (heads-up et son masqués par l'OS)
 */
/**
 * v1.8.0 (bug 5 fix) — picker pour [com.filestech.sms.domain.model.ReactionFormat].
 * 3 options avec hints expliquant clairement le trade-off (lisibilité francophone vs
 * compat iMessage vs minimalisme).
 */
@Composable
private fun ReactionFormatPickerDialog(
    current: com.filestech.sms.domain.model.ReactionFormat,
    onSelect: (com.filestech.sms.domain.model.ReactionFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_reaction_format_title)) },
        text = {
            Column {
                PreviewModeOption(
                    label = stringResource(R.string.settings_reaction_format_fr),
                    hint = stringResource(R.string.settings_reaction_format_fr_hint),
                    selected = current == com.filestech.sms.domain.model.ReactionFormat.READABLE_FR,
                    onClick = { onSelect(com.filestech.sms.domain.model.ReactionFormat.READABLE_FR) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_reaction_format_en),
                    hint = stringResource(R.string.settings_reaction_format_en_hint),
                    selected = current == com.filestech.sms.domain.model.ReactionFormat.TAPBACK_EN,
                    onClick = { onSelect(com.filestech.sms.domain.model.ReactionFormat.TAPBACK_EN) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_reaction_format_emoji_quote),
                    hint = stringResource(R.string.settings_reaction_format_emoji_quote_hint),
                    selected = current == com.filestech.sms.domain.model.ReactionFormat.EMOJI_WITH_QUOTE,
                    onClick = { onSelect(com.filestech.sms.domain.model.ReactionFormat.EMOJI_WITH_QUOTE) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_reaction_format_emoji),
                    hint = stringResource(R.string.settings_reaction_format_emoji_hint),
                    selected = current == com.filestech.sms.domain.model.ReactionFormat.EMOJI_ONLY,
                    onClick = { onSelect(com.filestech.sms.domain.model.ReactionFormat.EMOJI_ONLY) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * v1.21.0 — picker de l'indicatif pays par défaut utilisé pour convertir les numéros nationaux
 * en E.164 avant l'envoi. Première option = "Auto" (pays de la SIM, `null`) ; suivent quelques
 * pays européens courants. Les noms de pays sont localisés automatiquement par [regionDisplayName]
 * (pas de chaîne à traduire), le drapeau est dérivé de l'ISO via [isoToFlagEmoji].
 */
@Composable
private fun DefaultRegionPickerDialog(
    current: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_default_region_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PreviewModeOption(
                    label = stringResource(R.string.settings_default_region_auto),
                    hint = stringResource(R.string.settings_default_region_auto_hint),
                    selected = current == null,
                    onClick = { onSelect(null) },
                )
                for (opt in DEFAULT_REGION_OPTIONS) {
                    PreviewModeOption(
                        label = "${isoToFlagEmoji(opt.iso)} ${regionDisplayName(opt.iso)}",
                        hint = opt.dialCode,
                        selected = current.equals(opt.iso, ignoreCase = true),
                        onClick = { onSelect(opt.iso) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** ISO 3166-1 alpha-2 + dial code for the default-region picker. */
private data class RegionOption(val iso: String, val dialCode: String)

/** Curated shortlist — France + the countries her circle most often writes to. "Auto" (SIM) is
 *  offered separately as the first, default option. For any other country, storing contacts in
 *  `+CC…` international form already works regardless of this setting. */
private val DEFAULT_REGION_OPTIONS = listOf(
    RegionOption("FR", "+33"),
    RegionOption("BE", "+32"),
    RegionOption("LU", "+352"),
    RegionOption("CH", "+41"),
    RegionOption("DE", "+49"),
    RegionOption("ES", "+34"),
    RegionOption("IT", "+39"),
    RegionOption("PT", "+351"),
    RegionOption("NL", "+31"),
    RegionOption("GB", "+44"),
)

/** Localised country name for an ISO code (e.g. "FR" → "France" / "France"), falling back to the
 *  raw ISO if the platform has no display name. Uses the JVM `Locale` country DB — zero strings.
 *
 *  2026-12-06 — `Locale("", iso)` est déprécié (Java 19) et `Locale.of` n'existe qu'à partir
 *  d'Android 16 : passage par `Locale.Builder`. Lui REFUSE un code mal formé (exception) là où
 *  le constructeur l'acceptait ; or le code vient aussi des réglages enregistrés (une sauvegarde
 *  restaurée, par exemple) : le repli sur le code brut évite que l'écran des réglages plante. */
internal fun regionDisplayName(iso: String): String {
    val pays = try {
        java.util.Locale.Builder().setRegion(iso).build().displayCountry
    } catch (_: java.util.IllformedLocaleException) {
        ""
    }
    return pays.ifBlank { iso }
}

/** Flag emoji from an ISO country code by mapping each letter to its Regional Indicator Symbol. */
private fun isoToFlagEmoji(iso: String): String {
    if (iso.length != 2) return ""
    val cc = iso.uppercase()
    if (cc[0] !in 'A'..'Z' || cc[1] !in 'A'..'Z') return ""
    val base = 0x1F1E6 // Regional Indicator Symbol Letter A
    return buildString {
        appendCodePoint(base + (cc[0] - 'A'))
        appendCodePoint(base + (cc[1] - 'A'))
    }
}

@Composable
private fun NotificationStylePickerDialog(
    current: com.filestech.sms.domain.settings.NotificationStyle,
    onSelect: (com.filestech.sms.domain.settings.NotificationStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_notif_style)) },
        text = {
            Column {
                PreviewModeOption(
                    label = stringResource(R.string.settings_notif_style_heads_up),
                    hint = stringResource(R.string.settings_notif_style_heads_up_hint),
                    selected = current == com.filestech.sms.domain.settings.NotificationStyle.HEADS_UP,
                    onClick = { onSelect(com.filestech.sms.domain.settings.NotificationStyle.HEADS_UP) },
                )
                PreviewModeOption(
                    label = stringResource(R.string.settings_notif_style_silent),
                    hint = stringResource(R.string.settings_notif_style_silent_hint),
                    selected = current == com.filestech.sms.domain.settings.NotificationStyle.SILENT,
                    onClick = { onSelect(com.filestech.sms.domain.settings.NotificationStyle.SILENT) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * v1.26.1 (audit F4) — sélecteur du délai de verrouillage automatique.
 *
 * `SecuritySettings.autoLockDelay` était LU par la production ([AutoLockObserver] s'en sert pour
 * décider quand appeler `forceLock()` et purger les caches en clair) mais AUCUN écran ne
 * permettait de le changer : le délai était donc figé sur son défaut d'une minute pour tout le
 * monde, et les cinq valeurs de l'enum étaient inatteignables. C'est un réglage de sécurité que
 * l'utilisateur ne pouvait ni durcir, ni assouplir — alors que `lockMode`, sa ligne voisine,
 * avait bien son sélecteur.
 */
@Composable
private fun AutoLockDelayPickerDialog(
    current: AutoLockDelay,
    onPick: (AutoLockDelay) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_auto_lock_delay_dialog_title)) },
        text = {
            Column {
                autoLockDelayOptions().forEach { (delay, label) ->
                    LockModeOption(
                        label = label,
                        selected = current == delay,
                        onClick = { onPick(delay) },
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * Libellés des cinq délais, résolus dans la composition (un `getString` dans le corps du dialogue
 * déclencherait `LocalContextGetResourceValueCall`). L'ordre est celui du plus strict au plus
 * permissif, pour que la lecture de haut en bas soit celle d'un curseur de sécurité.
 */
@Composable
private fun autoLockDelayOptions(): List<Pair<AutoLockDelay, String>> = listOf(
    AutoLockDelay.IMMEDIATE to stringResource(R.string.auto_lock_immediate),
    AutoLockDelay.FIFTEEN_SECONDS to stringResource(R.string.auto_lock_15s),
    AutoLockDelay.ONE_MINUTE to stringResource(R.string.auto_lock_1m),
    AutoLockDelay.FIVE_MINUTES to stringResource(R.string.auto_lock_5m),
    AutoLockDelay.NEXT_LAUNCH to stringResource(R.string.auto_lock_next_launch),
)

/**
 * Lock-mode picker — v1.1.x exposes only **None** and **PIN**. Pattern / Biometric ride on the
 * same `LockMode` enum but their UX (system biometric prompt, pattern grid) is reserved for a
 * later iteration.
 *
 * The dialog is purely a selector; actual lock setup happens in [PinSetupDialog] when the user
 * picks "PIN".
 */
@Composable
private fun LockModePickerDialog(
    currentMode: com.filestech.sms.domain.settings.LockMode,
    onPick: (com.filestech.sms.domain.settings.LockMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lock_mode_dialog_title)) },
        text = {
            Column {
                LockModeOption(
                    label = stringResource(R.string.lock_mode_off),
                    selected = currentMode == com.filestech.sms.domain.settings.LockMode.OFF,
                    onClick = { onPick(com.filestech.sms.domain.settings.LockMode.OFF) },
                )
                LockModeOption(
                    label = stringResource(R.string.lock_mode_pin),
                    selected = currentMode == com.filestech.sms.domain.settings.LockMode.PIN,
                    onClick = { onPick(com.filestech.sms.domain.settings.LockMode.PIN) },
                )
                LockModeOption(
                    label = stringResource(R.string.lock_mode_biometric),
                    selected = currentMode == com.filestech.sms.domain.settings.LockMode.BIOMETRIC,
                    onClick = { onPick(com.filestech.sms.domain.settings.LockMode.BIOMETRIC) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun LockModeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.RadioButton(
            selected = selected,
            onClick = onClick,
        )
        Spacer(Modifier.size(8.dp))
        Text(label)
    }
}

/**
 * Two-field PIN-setup dialog. Both fields hold the secret in a [TextFieldState] that is never
 * saved with the activity state ([ChampSecret]). On confirm the PIN is copied into a `CharArray`
 * and both fields are wiped, undo history included; Cancel wipes them too.
 *
 * Validation:
 *  - digits only ([Char.isDigit]),
 *  - length 4–12,
 *  - both fields must match.
 *
 * On confirm, the new PIN is handed to the caller as a fresh `CharArray`. The dialog's own
 * working buffers are wiped synchronously before [onConfirm] returns control to recomposition.
 */
@Composable
private fun PinSetupDialog(
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
    // v1.26.0 — le titre devient paramétrable : le même dialogue sert au PIN principal et au
    // code panique. Deux dialogues jumeaux auraient divergé à la première correction — c'est
    // l'asymétrie qui a produit la moitié des défauts de cette semaine.
    @androidx.annotation.StringRes titleRes: Int = R.string.pin_setup_title,
) {
    val pin = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    // 12 caractères au plus : une frappe qui en sortirait est refusée en entier. Les chiffres
    // ne sont pas filtrés ici : une lettre affiche le message `pin_setup_digits_only`.
    val douzeAuPlus = remember { InputTransformation.maxLengthReject(12) }
    val digitsOnly = pin.text.all { it.isDigit() } && confirm.text.all { it.isDigit() }
    val tooShort = pin.text.length < 4
    val same = pin.text.contentEquals(confirm.text)
    val mismatch = pin.text.isNotEmpty() && confirm.text.isNotEmpty() && !same
    val canSubmit = digitsOnly && !tooShort && same

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            // v1.27.1 (N3) — DANS le contenu du dialogue (PIN principal ET code panique).
            ProtectSecretInput()
            Column {
                ChampSecret(
                    etat = pin,
                    label = stringResource(R.string.pin_setup_field),
                    clavier = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                    filtre = douzeAuPlus,
                )
                Spacer(Modifier.size(8.dp))
                ChampSecret(
                    etat = confirm,
                    label = stringResource(R.string.pin_setup_confirm),
                    clavier = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                    filtre = douzeAuPlus,
                )
                val errorMessage = when {
                    !digitsOnly -> stringResource(R.string.pin_setup_digits_only)
                    pin.text.isNotEmpty() && tooShort -> stringResource(R.string.pin_setup_too_short)
                    mismatch -> stringResource(R.string.pin_setup_mismatch)
                    else -> null
                }
                if (errorMessage != null) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chars = pin.copierLeSecret()
                    pin.effacerLeSecret()
                    confirm.effacerLeSecret()
                    onConfirm(chars)
                },
                enabled = canSubmit,
            ) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = {
                pin.effacerLeSecret()
                confirm.effacerLeSecret()
                onDismiss()
            }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * Single toggle line. Pass [description] to surface a small explanatory line under the title
 * (Material 3 `supportingContent`) — useful for security/privacy toggles whose effect is not
 * obvious from the title alone.
 *
 * The container is forced transparent so the parent [SectionCard]'s tinted surface shows
 * through and the whole section reads as one unified group.
 */
@Composable
private fun ToggleRow(
    title: String,
    value: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
) {
    // v1.2.6 polish : Row compact à la place du `ListItem` (qui forçait min-height 56/72 dp et
    // un Switch pleine taille). On garde un touch target ≥ 48 dp via `heightIn` tout en
    // resserrant les paddings verticaux. Switch légèrement scaled-down (0.85f) pour qu'il
    // pèse moins dans l'œil — purement visuel, le hit-area natif reste intact.
    //
    // v1.3.7 U1 audit — `Modifier.toggleable(role = Role.Switch)` remplace `.clickable {...}` +
    // `Switch.onCheckedChange`. Avant : TalkBack annonçait DEUX éléments interactifs (la Row
    // "double-tap pour activer" + le Switch "interrupteur, activé/désactivé") → confusion
    // utilisateur. Maintenant : un seul nœud sémantique avec `Role.Switch`, le Switch interne
    // a `onCheckedChange = null` (délègue au parent toggleable). Pattern Material 3 officiel
    // recommandé pour les "selectable list items" → toggle entier sans double-tap a11y.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = value,
                role = Role.Switch,
                onValueChange = onChange,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = value,
            // v1.3.7 U1 audit — `null` délègue le clic au `Modifier.toggleable` parent
            // (fusion sémantique, un seul élément interactif côté TalkBack/Switch Access).
            onCheckedChange = null,
            modifier = Modifier.scale(0.85f),
        )
    }
}

@Composable
internal fun NavigationRow(
    title: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
    description: String? = null,
) {
    // Aligné sur ToggleRow ci-dessus pour une densité visuelle homogène dans les SectionCard.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Visual theme picker: a horizontal row of four phone-shaped swatches, each rendering a tiny
 * mock of the conversation list under the corresponding theme (background, accent strip, two
 * message-bubble bars). The active swatch is wrapped in a primary-colored ring; tapping any
 * swatch commits the selection immediately.
 *
 * Beats both the previous radio list and the dropdown attempt: the user sees the actual look
 * of the theme before committing, and the four-up layout makes the choice scannable at a glance
 * (no menu to open, no scrolling).
 */
@Composable
private fun ThemeSwatchPicker(
    current: com.filestech.sms.domain.settings.ThemeMode,
    onSelect: (com.filestech.sms.domain.settings.ThemeMode) -> Unit,
) {
    val items = listOf(
        com.filestech.sms.domain.settings.ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
        com.filestech.sms.domain.settings.ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
        com.filestech.sms.domain.settings.ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
        com.filestech.sms.domain.settings.ThemeMode.DARK_TECH to stringResource(R.string.settings_theme_dark_tech),
    )
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEach { (mode, label) ->
                ThemeSwatch(
                    mode = mode,
                    label = label,
                    selected = current == mode,
                    onClick = { onSelect(mode) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (current == com.filestech.sms.domain.settings.ThemeMode.DARK_TECH) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = stringResource(R.string.settings_theme_dark_tech_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemeSwatch(
    mode: com.filestech.sms.domain.settings.ThemeMode,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = swatchPalette(mode)
    val ringColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.66f)
                .border(width = 2.dp, color = ringColor, shape = RoundedCornerShape(14.dp))
                .padding(3.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(colors.background),
        ) {
            // Tiny mock-UI: header strip (accent), two bars (incoming bubble + outgoing bubble).
            Column(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.accent),
                )
                Spacer(Modifier.size(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.incomingBubble),
                )
                Spacer(Modifier.size(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.incomingBubble.copy(alpha = 0.75f)),
                )
                Spacer(Modifier.size(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.45f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.outgoingBubble),
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(14.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Hand-picked palette used to render each [ThemeSwatch] preview. */
private data class SwatchPalette(
    val background: Color,
    val accent: Color,
    val incomingBubble: Color,
    val outgoingBubble: Color,
)

@Composable
private fun swatchPalette(mode: com.filestech.sms.domain.settings.ThemeMode): SwatchPalette =
    when (mode) {
        com.filestech.sms.domain.settings.ThemeMode.SYSTEM -> SwatchPalette(
            // Split-style: half light, half dark — we use the light side and a contrast accent.
            background = Color(0xFFF2F4F8),
            accent = Color(0xFF1F2937),
            incomingBubble = Color(0xFFD8DEE9),
            outgoingBubble = Color(0xFF1F2937),
        )
        com.filestech.sms.domain.settings.ThemeMode.LIGHT -> SwatchPalette(
            background = Color(0xFFFFFFFF),
            accent = Color(0xFF1565C0),
            incomingBubble = Color(0xFFE7ECF3),
            outgoingBubble = Color(0xFF1565C0),
        )
        com.filestech.sms.domain.settings.ThemeMode.DARK -> SwatchPalette(
            background = Color(0xFF15171C),
            accent = Color(0xFF82B1FF),
            incomingBubble = Color(0xFF2A2E36),
            outgoingBubble = Color(0xFF3D6FE0),
        )
        com.filestech.sms.domain.settings.ThemeMode.DARK_TECH -> SwatchPalette(
            background = Color(0xFF050505),
            accent = Color(0xFF00E5FF),
            incomingBubble = Color(0xFF111418),
            outgoingBubble = Color(0xFFE040FB),
        )
    }

/**
 * Groups related settings inside a soft tinted card with an icon-led header. Visual replacement
 * for the previous flat [SectionHeader] approach — the screen now reads as a stack of clearly
 * separated topical groups, which is what users expect from a top-tier Settings screen on
 * Android 14+ (Samsung One UI 6, Pixel Material 3, etc.).
 */
@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.size(10.dp))
            // v1.2.6 polish : grossi titleMedium + SemiBold pour les en-têtes de section.
            // Anciennement labelLarge ~14sp qui se perdait visuellement dans la page.
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            // v1.25.1 : fond gris/bleu clair + liseré gris discret (outlineVariant), pour que
            // chaque groupe de réglages se détache du fond de page sans surcharge visuelle.
            color = com.filestech.sms.ui.theme.settingsBlockColor(MaterialTheme.colorScheme),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  v1.2.6 audit F4 — "Mon numéro" row + dialog + auto-detection helper
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Result d'une tentative de détection automatique du MSISDN du SIM par défaut.
 *  - [Success] : un numéro a été trouvé.
 *  - [PermissionDenied] : `READ_PHONE_NUMBERS` n'est pas accordée — message dédié à l'UI.
 *  - [Unavailable] : permission OK mais l'OS ne connaît pas le numéro (Free Mobile FR, MVNO).
 */
private sealed interface MsisdnDetection {
    data class Success(val msisdn: String) : MsisdnDetection
    data object PermissionDenied : MsisdnDetection
    data object Unavailable : MsisdnDetection
}

/**
 * Lit le MSISDN via `SubscriptionManager`. Discrimine "permission révoquée" vs "OS ne sait pas"
 * pour pouvoir afficher un message d'aide ciblé. Pas de magie : si la perm n'est pas accordée,
 * on ne fait pas l'appel système (évite `SecurityException` silencieusement attrapée v1.2.6).
 *
 * v1.2.7 audits S4 (checkSelfPermission strict) + Q6 (l'appel doit être fait sur Dispatchers.IO
 * par le caller — `getSystemService` + `activeSubscriptionInfoList` font un binder IPC qui peut
 * geler le main thread sur Samsung).
 */
@android.annotation.SuppressLint("MissingPermission")
private fun detectMsisdn(context: android.content.Context): MsisdnDetection {
    // v1.2.7 audit S4 : check runtime permission AVANT l'appel binder. On rate l'appel propre
    // au lieu de le faire crasher silencieusement dans le catch.
    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.READ_PHONE_NUMBERS,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (!granted) return MsisdnDetection.PermissionDenied

    val sm = context.getSystemService(android.content.Context.TELEPHONY_SUBSCRIPTION_SERVICE)
        as? android.telephony.SubscriptionManager ?: return MsisdnDetection.Unavailable
    val defaultId = android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId()
    if (defaultId == android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
        return MsisdnDetection.Unavailable
    }
    // v1.2.8 : la lecture du MSISDN est notoirement capricieuse sur Samsung One UI 6 /
    // Free Mobile FR / MVNO. On essaie 3 sources dans l'ordre, et la première qui rend une
    // valeur non vide gagne :
    //   1. `SubscriptionManager.getPhoneNumber(subId)` (API 33+) — méthode officielle moderne,
    //      ajoutée précisément pour résoudre ce problème ; agrège SIM / carrier / IMS.
    //   2. `SubscriptionInfo.number` (API 22+, deprecated API 30+) — historique.
    //   3. `TelephonyManager.createForSubscriptionId(subId).line1Number` (API 22+) — fallback
    //      ROM/carrier qui répond parfois quand les deux autres rendent vide.
    val candidates = sequence {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            runCatching { sm.getPhoneNumber(defaultId) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { yield(it) }
        }
        runCatching {
            val info = sm.activeSubscriptionInfoList?.firstOrNull { it.subscriptionId == defaultId }
            @Suppress("DEPRECATION")
            info?.number
        }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { yield(it) }
        runCatching {
            val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
                ?.createForSubscriptionId(defaultId)
            // HardwareIds : voulu, le numero de la SIM preremplit « Mon numero » a la demande de l'utilisateur.
            @Suppress("DEPRECATION", "HardwareIds")
            tm?.line1Number
        }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { yield(it) }
    }
    val number = candidates.firstOrNull()
    return if (number.isNullOrBlank()) {
        timber.log.Timber.w("detectMsisdn: no source returned a number (subId=%d)", defaultId)
        MsisdnDetection.Unavailable
    } else {
        MsisdnDetection.Success(number)
    }
}

/** v1.2.7 audit Q7 : regex de validation MSISDN — autorise +, digits, espaces, tirets, parens. */
private val MSISDN_PATTERN = Regex("^\\+?[0-9 ()\\-]{4,20}$")

/**
 * v1.26.1 (audit F3) — réglage de la signature automatique.
 *
 * C'était le motif du code panique à l'identique : le mécanisme était **complet et branché en
 * production** — [com.filestech.sms.domain.usecase.SendSmsUseCase] ajoute `"\n--\n$signature"` à
 * CHAQUE SMS sortant, et le champ est câblé aux trois points DataStore — mais aucun écran ne
 * permettait de le renseigner. Le champ restait donc `null` à jamais et la fonctionnalité était
 * inerte, tandis que la chaîne `settings_signature` traînait, orpheline, dans les ressources.
 *
 * Champ multi-ligne volontairement borné : une signature longue bascule le SMS en multi-part,
 * donc en facturation multiple. Le compteur le rappelle.
 */
@Composable
private fun SignatureRow(current: String?, onChange: (String?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var dialogOpen by remember { mutableStateOf(false) }
    NavigationRow(
        title = stringResource(R.string.settings_signature),
        description = current?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.settings_signature_none),
        onClick = { dialogOpen = true },
    )
    if (dialogOpen) {
        var value by remember { mutableStateOf(current.orEmpty()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialogOpen = false },
            title = { Text(stringResource(R.string.settings_signature)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.settings_signature_dialog_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(12.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = value,
                        onValueChange = { if (it.length <= SIGNATURE_MAX_CHARS) value = it },
                        placeholder = { Text(stringResource(R.string.settings_signature_placeholder)) },
                        supportingText = {
                            Text("${value.length} / $SIGNATURE_MAX_CHARS")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        dialogOpen = false
                        // Une signature vide vaut « pas de signature » : on repose `null` pour
                        // que `SendSmsUseCase` retombe sur sa branche sans suffixe.
                        onChange(value.trim().takeIf { it.isNotBlank() })
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { dialogOpen = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** v1.26.1 — plafond de la signature : au-delà, le SMS bascule en multi-part (facturation ×N). */
private const val SIGNATURE_MAX_CHARS = 80

@Composable
private fun MyNumberRow(current: String?, onChange: (String?) -> Unit) {
    var dialogOpen by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { dialogOpen = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.settings_my_number), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = current?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.settings_my_number_not_set),
                style = MaterialTheme.typography.bodySmall,
                color = if (current.isNullOrBlank()) cs.onSurfaceVariant else cs.primary,
            )
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
        )
    }
    if (dialogOpen) {
        MyNumberDialog(
            initial = current.orEmpty(),
            onDismiss = { dialogOpen = false },
            onConfirm = { value ->
                dialogOpen = false
                onChange(value)
            },
        )
    }
}

@Composable
private fun MyNumberDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf(initial) }
    // v1.2.7 audit Q16 : le précédent SnackbarHost imbriqué dans `AlertDialog.text` ne
    // s'affichait jamais (le host n'a pas de surface dans le content slot du dialog). On
    // remplace par un message inline placé sous le bouton "Détecter".
    var detectFeedback by remember { mutableStateOf<MsisdnDetection?>(null) }
    val cs = MaterialTheme.colorScheme

    // v1.2.8 : si la permission READ_PHONE_NUMBERS n'est pas accordée au moment de tap
    // "Détecter", on la demande automatiquement au lieu d'afficher juste un message d'erreur.
    // Si l'utilisateur accepte, on relance la détection ; sinon on affiche le feedback.
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            scope.launch {
                val result = withContext(kotlinx.coroutines.Dispatchers.IO) { detectMsisdn(context) }
                when (result) {
                    is MsisdnDetection.Success -> {
                        value = result.msisdn
                        detectFeedback = null
                    }
                    else -> detectFeedback = result
                }
            }
        } else {
            detectFeedback = MsisdnDetection.PermissionDenied
        }
    }

    // v1.2.7 audit Q7 : la valeur est valide si vide (= clear) OU matche le pattern MSISDN.
    val canSubmit = value.isBlank() || MSISDN_PATTERN.matches(value)

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_my_number_dialog_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.settings_my_number_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.trim() },
                    placeholder = { Text(stringResource(R.string.settings_my_number_placeholder)) },
                    singleLine = true,
                    isError = value.isNotBlank() && !MSISDN_PATTERN.matches(value),
                    supportingText = if (value.isNotBlank() && !MSISDN_PATTERN.matches(value)) {
                        { Text(stringResource(R.string.settings_my_number_invalid)) }
                    } else null,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                androidx.compose.material3.TextButton(
                    onClick = {
                        // v1.2.7 audit Q6 : detectMsisdn fait un binder IPC ; on l'exécute
                        // sur Dispatchers.IO pour ne pas geler le main thread.
                        // v1.2.8 : si la permission n'est pas encore accordée, on la demande
                        // d'abord — le callback du launcher relance la détection.
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            android.Manifest.permission.READ_PHONE_NUMBERS,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            permissionLauncher.launch(android.Manifest.permission.READ_PHONE_NUMBERS)
                            return@TextButton
                        }
                        scope.launch {
                            val result = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                detectMsisdn(context)
                            }
                            when (result) {
                                is MsisdnDetection.Success -> {
                                    value = result.msisdn
                                    detectFeedback = null
                                }
                                else -> detectFeedback = result
                            }
                        }
                    },
                ) {
                    Icon(
                        Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.settings_my_number_detect))
                }
                detectFeedback?.let { fb ->
                    val msgRes = when (fb) {
                        MsisdnDetection.PermissionDenied -> R.string.settings_my_number_detect_no_perm
                        MsisdnDetection.Unavailable -> R.string.settings_my_number_detect_failed
                        is MsisdnDetection.Success -> null // jamais ici
                    }
                    if (msgRes != null) {
                        Text(
                            text = stringResource(msgRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.error,
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { onConfirm(value) },
                enabled = canSubmit,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * v1.8.1 — row Settings pour saisir/effacer le nom personnel inclus dans les
 * SMS de réaction sortants au format `READABLE_FR`. `null` = utiliser l'auto-
 * détection via `ContactsContract.Profile` (le "moi" Android).
 */
@Composable
private fun SenderNameRow(current: String?, onChange: (String?) -> Unit) {
    var dialogOpen by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { dialogOpen = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                stringResource(R.string.settings_sender_name_title),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = current?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.settings_sender_name_auto),
                style = MaterialTheme.typography.bodySmall,
                color = if (current.isNullOrBlank()) cs.onSurfaceVariant else cs.primary,
            )
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
        )
    }
    if (dialogOpen) {
        SenderNameDialog(
            initial = current.orEmpty(),
            onDismiss = { dialogOpen = false },
            onConfirm = { value ->
                dialogOpen = false
                onChange(value)
            },
        )
    }
}

@Composable
private fun SenderNameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_sender_name_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.settings_sender_name_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = value,
                    onValueChange = { input ->
                        // Cap à 40 chars au save (cf. SenderNameProviderImpl.MAX_NAME_LENGTH).
                        value = input.take(40)
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_sender_name_label)) },
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onConfirm(value.trim().takeIf { it.isNotBlank() })
            }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  v1.3.0 — Auto-suppression historique (rétention 30/60/180 jours + safety 5 j)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Label statut affiché en sous-titre de la `NavigationRow` Réglages → Sécurité →
 * Nettoyage de l'historique. Wording centré sur ce qui est CONSERVÉ pour lever toute
 * ambiguïté ("On garde les 30 derniers jours" plutôt que "Après 30 jours"). Composable
 * car les libellés sont localisés (FR/EN) via `stringResource`.
 */
@Composable
private fun retentionLabel(days: Int?): String = when (days) {
    null, 0 -> stringResource(R.string.settings_auto_delete_status_off)
    30 -> stringResource(R.string.settings_auto_delete_status_30)
    60 -> stringResource(R.string.settings_auto_delete_status_60)
    180 -> stringResource(R.string.settings_auto_delete_status_180)
    else -> stringResource(R.string.settings_auto_delete_status_n_days, days)
}

/**
 * Dialog "Nettoyage de l'historique". Combine :
 *  - un sélecteur radio 4 options (Désactivé / 30 / 60 / 180 j) qui pilote l'auto mensuel ;
 *  - un bouton "Effacer maintenant" qui applique IMMÉDIATEMENT la même profondeur, après
 *    un sous-dialog de confirmation montrant le nombre de messages concernés (pour éviter
 *    un wipe massif accidentel).
 *
 * v1.3.0 : la sélection est persistée à chaque tap radio via [onSelect] ; le dialog ne
 * ferme pas tant que l'utilisateur ne clique pas Close ou Effacer. Le bouton manuel est
 * désactivé tant que `current` vaut null/0 (rien à effacer sans profondeur choisie).
 */
@Composable
private fun AutoDeleteDialog(
    current: Int?,
    onSelect: (Int?) -> Unit,
    onPurgeNow: () -> Unit,
    onRequestConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val options: List<Pair<Int?, String>> = listOf(
        null to stringResource(R.string.settings_auto_delete_off),
        30 to stringResource(R.string.settings_auto_delete_30),
        60 to stringResource(R.string.settings_auto_delete_60),
        180 to stringResource(R.string.settings_auto_delete_180),
    )
    val purgeEnabled = (current ?: 0) > 0
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_auto_delete_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.settings_auto_delete_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = current == value,
                            onClick = { onSelect(value) },
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.size(8.dp))
                // Bouton manuel : déclenche d'abord [onRequestConfirm] pour afficher
                // le sous-dialog (qui appelle [onPurgeNow] si l'utilisateur confirme).
                androidx.compose.material3.OutlinedButton(
                    onClick = onRequestConfirm,
                    enabled = purgeEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (purgeEnabled) {
                            stringResource(R.string.settings_auto_delete_purge_now)
                        } else {
                            stringResource(R.string.settings_auto_delete_purge_now_disabled)
                        },
                    )
                }
                // `onPurgeNow` est passé au parent pour la composition du sous-dialog ;
                // on l'utilise ici aussi pour empêcher le linter "unused parameter".
                @Suppress("UNUSED_EXPRESSION") onPurgeNow
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/**
 * v1.3.0 — sous-dialog de confirmation du bouton "Effacer maintenant". Affiche le nombre
 * de messages concernés (lu via [countLoader]) avant de laisser l'utilisateur valider.
 * Si zéro message ne correspond, le bouton de confirmation est désactivé et le corps est
 * remplacé par un message neutre.
 */
@Composable
private fun PurgeNowConfirmDialog(
    days: Int,
    countLoader: suspend () -> Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var count by remember { mutableStateOf<Int?>(null) }
    // v1.25.3 (audit L9) — le `FocusRequester` était bien attaché au bouton Annuler mais
    // `requestFocus()` n'était jamais appelé : un Entrée ou un D-pad tombait sur le bouton
    // destructif. Même patron que les deux autres confirmations destructives de cet écran.
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
    LaunchedEffect(days) {
        count = runCatching { countLoader() }.getOrDefault(0)
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_auto_delete_purge_confirm_title)) },
        text = {
            val resolved = count
            val body = when {
                resolved == null -> stringResource(R.string.settings_auto_delete_purge_confirm_body, 0, days)
                resolved == 0 -> stringResource(R.string.settings_auto_delete_purge_confirm_zero)
                else -> stringResource(R.string.settings_auto_delete_purge_confirm_body, resolved, days)
            }
            Text(body, color = cs.onSurfaceVariant)
        },
        confirmButton = {
            androidx.compose.material3.FilledTonalButton(
                onClick = onConfirm,
                enabled = (count ?: 0) > 0,
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    // v1.9.0 — `BrandDanger` (rouge logo) au lieu d'`errorContainer`.
                    containerColor = com.filestech.sms.ui.theme.BrandDanger,
                    contentColor = androidx.compose.ui.graphics.Color.White,
                ),
            ) {
                Text(stringResource(R.string.action_delete_now))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(
                onClick = onDismiss,
                modifier = Modifier.focusRequester(cancelFocus).focusable(),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/**
 * v1.9.0 — Récap visuel d'un Safety call armé, affiché dans Settings →
 * section Safety Call à la place du `NavigationRow` simple quand
 * `enabled=true`. Donne à l'utilisateur la confirmation visuelle que la
 * config a bien été sauvée + tous ses détails clés sans avoir à rouvrir
 * le wizard.
 *
 * Affiche :
 *  - Chip "Activé" coloré (`primaryContainer`)
 *  - v1.27.2 — heure de démarrage du compte à rebours courant (masquée tant qu'aucun reset n'a
 *    eu lieu)
 *  - Durée totale configurée (formatée via [SafetyCallTemplate.formatDuration])
 *  - Temps restant avant déclenchement (heures, ou "Moins de 2h" si imminent)
 *  - Liste des contacts (1 ligne avec noms concaténés + "+N autres" si > 2)
 *  - Modèle de message choisi (libellé localisé)
 *  - 2 boutons d'action : "Modifier" (→ setup) + "Je vais bien" (reset timer)
 *
 * Les noms des contacts utilisent [SafetyCallContact.sanitizedDisplayName]
 * ou le numéro si pas de nom — cohérent avec l'écran setup.
 */
@Composable
private fun SafetyCallArmedRecap(
    config: com.filestech.sms.domain.safetycall.SafetyCallConfig,
    remainingMs: Long,
    onModify: () -> Unit,
    onImOk: () -> Unit,
) {
    // v1.28.12 — le libellé de durée vient des ressources : il était rendu en français en dur
    // (« 24 heures », « 2 jours »), y compris sur un appareil en anglais.
    val durationLabel = com.filestech.sms.system.safety.rememberSafetyMessageTexts()
        .durationLabel(config.timeoutMs)
    // v1.27.2 — moment où le compte à rebours COURANT a démarré. Avec la durée et le restant
    // affichés juste en dessous, le bloc devient vérifiable de tête : départ + durée = échéance.
    //
    // La valeur lue est [SafetyCallConfig.lastActivityAt], c'est-à-dire le dernier reset — pas la
    // date où la fonction a été activée une fois pour toutes. C'est volontaire, et c'est la seule
    // valeur honnête : ouvrir SMS Tech relance le minuteur (cf. `MainActivity.onResume`), tout
    // comme « Je vais bien ». Afficher une date d'activation figée aurait laissé calculer une
    // échéance fausse sur une fonction où l'heure de déclenchement est précisément l'enjeu — d'où
    // le libellé « Minuteur lancé », et non « Activé le ».
    //
    // `0L` = jamais initialisé : on n'affiche alors rien plutôt qu'une date née de l'époque Unix.
    val formatters = rememberChatFormatters()
    val todayLabel = stringResource(R.string.date_today)
    val yesterdayLabel = stringResource(R.string.date_yesterday)
    val startedLabel: String? = config.lastActivityAt.takeIf { it > 0L }?.let { startedAt ->
        stringResource(
            R.string.settings_safety_call_armed_started,
            formatters.daySeparatorLabel(startedAt, todayLabel, yesterdayLabel),
            formatters.time.format(Date(startedAt)),
        )
    }
    // v1.10.0 perf P2 — [remainingMs] vient du ViewModel (StateFlow tick 60s),
    // plus de System.currentTimeMillis() à chaque recomposition.
    val remainingLabel = when {
        remainingMs <= 0L -> stringResource(R.string.settings_safety_call_armed_remaining_imminent)
        remainingMs < 2 * 3_600_000L ->
            stringResource(R.string.settings_safety_call_armed_remaining_imminent)
        else -> {
            // v1.28.12 — le libellé passe par [libelleDeDuree], donc par les pluriels des
            // cinq langues. Il était construit ICI, à la main, en français, puis injecté
            // dans un cadre traduit : un lecteur allemand lisait « Noch 3 jours ». Les
            // pluriels existaient pourtant déjà et étaient bien employés deux fichiers
            // plus loin. Relevé par deux audits indépendants le 2026-09-17.
            val heures = (remainingMs / 3_600_000L).toInt()
            stringResource(
                R.string.settings_safety_call_armed_remaining,
                libelleDeDuree(heures),
            )
        }
    }
    val contactsLabel = run {
        val labels = config.contacts.map { c ->
            c.sanitizedDisplayName() ?: c.phoneNumber
        }
        when {
            labels.isEmpty() -> ""
            labels.size == 1 -> stringResource(
                R.string.settings_safety_call_armed_contacts_one,
                labels[0],
            )
            labels.size <= 2 -> stringResource(
                R.string.settings_safety_call_armed_contacts_one,
                labels.joinToString(", "),
            )
            else -> pluralStringResource(
                R.plurals.settings_safety_call_armed_contacts_many,
                labels.size - 2,
                labels.take(2).joinToString(", "),
                labels.size - 2,
            )
        }
    }
    val templateLabel = stringResource(
        when (config.template) {
            com.filestech.sms.domain.safetycall.SafetyCallTemplate.CHECK_IN ->
                R.string.safety_call_setup_template_check_in
            com.filestech.sms.domain.safetycall.SafetyCallTemplate.URGENT ->
                R.string.safety_call_setup_template_urgent
            com.filestech.sms.domain.safetycall.SafetyCallTemplate.FOLLOW_UP ->
                R.string.safety_call_setup_template_follow_up
            com.filestech.sms.domain.safetycall.SafetyCallTemplate.CUSTOM ->
                R.string.safety_call_setup_template_custom
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Header : titre + chip "Armé"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_safety_call_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = stringResource(R.string.settings_safety_call_armed_chip),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        // v1.27.2 — la séquence de relances passe AVANT tout le reste : l'alerte est déjà
        // partie, la durée et le temps restant n'ont plus de sens à cet instant. Le libellé dit
        // exactement où en est la séquence, pour qu'on ne se demande pas si ça continue.
        if (config.isTriggered) {
            // 🔴 v1.27.3 — CE BLOC ÉTAIT LE JUMEAU ASYMÉTRIQUE DE LA NOTIFICATION.
            //
            // Il lisait `messagesSent`, qui compte les créneaux **réservés**, là où la notification
            // avait été corrigée (P-06) pour lire `messagesDelivered`, les envois **conclus**.
            // Pendant un envoi en vol, les Réglages affirmaient donc qu'un message était parti
            // alors que rien ne l'était — exactement le défaut que P-06 avait relevé, resté ouvert
            // sur ce jumeau-ci.
            //
            // Et la première réservation portant `messagesDelivered` à zéro, afficher le compte
            // brut aurait annoncé « 0 message sur 4 » : un envoi en cours a donc son propre texte,
            // qui n'affirme rien.
            val delivered = config.messagesDelivered
            val total = com.filestech.sms.domain.safetycall.SafetyCallConfig.TOTAL_MESSAGES
            Text(
                text = if (delivered == 0) {
                    stringResource(R.string.settings_safety_call_triggered_state_sending)
                } else {
                    pluralStringResource(
                        R.plurals.settings_safety_call_triggered_state,
                        delivered,
                        delivered,
                        total,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                // La séquence close, « les relances partent toutes les 15 minutes » est faux : il
                // n'en reste aucune, et surtout le Safety call s'est désactivé tout seul. Ne pas le
                // dire laissait croire à une protection encore en veille.
                text = if (delivered >= total) {
                    stringResource(R.string.settings_safety_call_triggered_hint_done)
                } else {
                    stringResource(R.string.settings_safety_call_triggered_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(4.dp))
        }
        // Détails — chaque ligne en bodyMedium / onSurfaceVariant pour
        // hiérarchie visuelle (titre en gros, détails en plus discret).
        if (!config.isTriggered && startedLabel != null) {
            Text(
                text = startedLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.settings_safety_call_armed_duration, durationLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = remainingLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (contactsLabel.isNotEmpty()) {
            Text(
                text = contactsLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.settings_safety_call_armed_template, templateLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        // 2 actions côte à côte. v1.9.0 UX :
        //  - "Modifier" → OutlinedButton (action secondaire, neutre)
        //  - "Je vais bien" → Button filled `primary` (bleu BrandBlue
        //    du logo) car c'est l'action positive principale du récap.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedButton(
                onClick = onModify,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_safety_call_armed_modify))
            }
            Button(
                onClick = onImOk,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_safety_call_armed_im_ok_short))
            }
        }
        // v1.27.2 — ce que font réellement les deux boutons, écrit sous eux.
        //
        // « Je vais bien » remet le minuteur à zéro et n'envoie RIEN. Rien ne le disait, et le
        // libellé laissait imaginer un message adressé aux contacts — c'est ce qu'a compris
        // l'utilisateur. Sur une fonction où l'on doit savoir exactement ce qui part et ce qui
        // ne part pas, l'ambiguïté n'est pas acceptable.
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_safety_call_armed_actions_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * v1.10.0 — Récap visuel d'un Mode urgence armé, affiché dans Settings →
 * section Mode urgence à la place du `NavigationRow` quand `enabled=true`.
 * Pendant exact de [SafetyCallArmedRecap] pour cohérence visuelle.
 *
 * Affiche :
 *  - Chip "Armé" coloré (`primary` brand-blue) avec icône WarningAmber
 *  - Modèle de message choisi (NEED_HELP / DANGER / DISCREET)
 *  - Géoloc incluse oui/non
 *  - Liste des contacts (réutilise la liste Safety Call)
 *  - 2 actions : "Modifier" (→ setup) + "Ouvrir" (→ EmergencyScreen pour
 *    accéder au bouton URGENCE hold 3 s)
 *
 * **Note d'UX** : pas de bouton "trigger" ici car l'écran Settings est
 * la mauvaise surface pour un trigger d'urgence (parcours mental "je
 * configure" vs "j'ai besoin"). Le bouton URGENCE rouge vit uniquement
 * dans [com.filestech.sms.ui.screens.emergency.EmergencyScreen].
 */
@Composable
private fun EmergencyArmedRecap(
    config: com.filestech.sms.domain.emergency.EmergencyConfig,
    contacts: List<com.filestech.sms.domain.safetycall.SafetyCallContact>,
    onModify: () -> Unit,
    onOpen: () -> Unit,
) {
    val templateLabel = stringResource(
        when (config.template) {
            com.filestech.sms.domain.emergency.EmergencyTemplate.NEED_HELP ->
                R.string.emergency_setup_template_need_help
            com.filestech.sms.domain.emergency.EmergencyTemplate.DANGER ->
                R.string.emergency_setup_template_danger
            com.filestech.sms.domain.emergency.EmergencyTemplate.DISCREET ->
                R.string.emergency_setup_template_discreet
        },
    )
    // 2026-10-29 — la permission réelle, pas le seul réglage : cf. [libelleDePositionArmee].
    val localisation = rememberPermissionLocalisation()
    val locationLabel = stringResource(
        libelleDePositionArmee(
            inclure = config.includeLocation,
            accordee = localisation.accordee,
            exacte = localisation.exacte,
        ),
    )
    val contactsLabel = run {
        val labels = contacts.map { c -> c.sanitizedDisplayName() ?: c.phoneNumber }
        when {
            labels.isEmpty() -> stringResource(R.string.settings_emergency_armed_no_contacts)
            labels.size <= 2 -> stringResource(
                R.string.settings_emergency_armed_contacts_one,
                labels.joinToString(", "),
            )
            else -> pluralStringResource(
                R.plurals.settings_emergency_armed_contacts_many,
                labels.size - 2,
                labels.take(2).joinToString(", "),
                labels.size - 2,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Header : titre + chip "Armé" identique à SafetyCallArmedRecap.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.settings_emergency_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = stringResource(R.string.settings_emergency_armed_chip),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_emergency_armed_template, templateLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = locationLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = contactsLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        // 2 actions côte à côte (mêmes types que SafetyCallArmedRecap) :
        //  - "Modifier" → OutlinedButton (secondaire)
        //  - "Ouvrir" → Button filled `primary` (BrandBlue) car c'est
        //    l'action de référence (accéder au bouton URGENCE).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedButton(
                onClick = onModify,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_emergency_armed_modify))
            }
            Button(
                onClick = onOpen,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_emergency_armed_open))
            }
        }
    }
}

/**
 * v1.13.0 — Dialog setup PIN/pass coffre : 2 étapes (saisie + confirmation).
 * Bouton "Sauver" actif uniquement si :
 *  - PIN ≥ 4 caractères
 *  - confirmation == PIN
 *  - v1.27.10 : le champ « PIN actuel » est rempli, quand [requireCurrent] l'exige
 *
 * ## v1.27.10 — pourquoi le remplacement se fait dans CE dialogue, en un seul aller-retour
 *
 * La revue externe GitLab !38458 a montre qu'on remplacait le PIN du coffre sans jamais
 * demander celui en place. La correction evidente — un premier dialogue qui verifie, un second
 * qui saisit — aurait recree le probleme sous une autre forme : entre les deux, il aurait fallu
 * faire vivre une autorisation, et c'est precisement ce report d'etat qui se contourne. Un seul
 * dialogue, un seul appel a [com.filestech.sms.security.VaultPinManager.changeVaultPin], qui
 * verifie et remplace sans rien laisser entre les deux.
 *
 * **Sécurité** :
 *  - 3 [ChampSecret] (jamais en clair, ni à l'écran ni pour l'accessibilité).
 *  - 3 `TextFieldState` locaux au composable, jamais persistés ni sauvegardés avec l'état de
 *    l'activité. Copie en `CharArray` UNIQUEMENT à la validation, immédiatement passée au
 *    manager qui les wipe ; les champs sont vidés avec leur historique « annuler ».
 *  - Pas d'autofill, pas de prédictions (`KeyboardType.Password`).
 *  - [appPinHint] = true si l'user a un PIN d'app configuré → warning UX
 *    visible "choisis un PIN différent" (pas une validation crypto — l'user
 *    DOIT pouvoir choisir le même PIN s'il insiste, c'est sa décision).
 *  - v1.13.0 audit NEW-2 : limitation acceptée — le texte d'un champ est
 *    un objet JVM immutable. Chaque frappe crée une nouvelle String (le
 *    `TextFieldState` aussi, cf. [com.filestech.sms.ui.components.copierLeSecret]),
 *    l'ancienne reste en heap jusqu'au GC.
 *    Acceptable car : (1) durée de vie < temps de saisie (~30 s), (2)
 *    `FLAG_SECURE` actif empêche screen-capture, (3) heap dump nécessite
 *    root (vecteur déjà hors-threat-model). Mitigation max appliquée :
 *    les champs sont vidés AVANT `onSubmit(...)` pour minimiser la fenêtre.
 */
@Composable
private fun VaultPinSetupDialog(
    appPinHint: Boolean,
    requireCurrent: Boolean,
    onSubmit: suspend (current: CharArray?, newPin: CharArray) -> com.filestech.sms.security.PinVerdict,
    probeLockout: suspend () -> Long,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = remember { TextFieldState() }
    val pin = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    // 64 caractères au plus ; un collage plus long est coupé, comme le faisait `take(64)`.
    val longueurMax = remember { InputTransformation.maxLengthTrim(64) }
    var submitting by remember { mutableStateOf(false) }
    var currentWrong by remember { mutableStateOf(false) }
    val lockout = com.filestech.sms.ui.components.rememberLockoutState(
        if (requireCurrent) probeLockout else null,
    )
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val tooShort = pin.text.isNotEmpty() && pin.text.length < 4
    val same = confirm.text.contentEquals(pin.text)
    val mismatch = confirm.text.isNotEmpty() && !same
    val lockedOut = lockout.active
    val lockoutMessage = lockout.message()
    val canConfirm = pin.text.length >= 4 && same && !submitting && !lockedOut &&
        (!requireCurrent || current.text.isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (requireCurrent) {
                        R.string.settings_vault_pin_change
                    } else {
                        R.string.settings_vault_pin_set_title
                    },
                ),
            )
        },
        text = {
            // v1.27.1 (N3) — DANS le contenu du dialogue : PIN du coffre.
            ProtectSecretInput()
            androidx.compose.foundation.layout.Column {
                Text(
                    text = stringResource(R.string.settings_vault_pin_set_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (appPinHint) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_vault_pin_same_as_app),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                // v1.27.10 (revue externe GitLab !38458) — champ « PIN actuel ». Sa presence
                // est TOUTE la correction : sans lui, remplacer le PIN du coffre ne demandait
                // que le PIN d'application, dont on cherche precisement a se proteger.
                if (requireCurrent) {
                    Spacer(Modifier.height(12.dp))
                    ChampSecret(
                        etat = current,
                        label = stringResource(R.string.settings_vault_pin_current_label),
                        clavier = androidx.compose.ui.text.input.KeyboardType.Password,
                        modifier = Modifier.focusRequester(focusRequester),
                        enabled = !submitting && !lockedOut,
                        filtre = longueurMax,
                        onSaisie = { currentWrong = false },
                        imeAction = androidx.compose.ui.text.input.ImeAction.Next,
                        isError = currentWrong || lockedOut,
                        supportingText = if (currentWrong) {
                            { Text(stringResource(R.string.pin_error_invalid)) }
                        } else null,
                    )
                    // v1.27.10 — hors du champ, sinon Material 3 le rend en couleur
                    // « desactive » : cf. [com.filestech.sms.ui.components.LockoutNotice].
                    if (lockedOut) {
                        com.filestech.sms.ui.components.LockoutNotice(lockoutMessage)
                    }
                }
                Spacer(Modifier.height(12.dp))
                ChampSecret(
                    etat = pin,
                    label = stringResource(R.string.settings_vault_pin_new_label),
                    clavier = androidx.compose.ui.text.input.KeyboardType.Password,
                    modifier = if (requireCurrent) Modifier else Modifier.focusRequester(focusRequester),
                    enabled = !submitting && !lockedOut,
                    filtre = longueurMax,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Next,
                    isError = tooShort,
                    supportingText = if (tooShort) {
                        { Text(stringResource(R.string.settings_vault_pin_too_short)) }
                    } else null,
                )
                Spacer(Modifier.height(12.dp))
                ChampSecret(
                    etat = confirm,
                    label = stringResource(R.string.settings_vault_pin_confirm_title),
                    clavier = androidx.compose.ui.text.input.KeyboardType.Password,
                    enabled = !submitting && !lockedOut,
                    filtre = longueurMax,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    isError = mismatch,
                    supportingText = if (mismatch) {
                        { Text(stringResource(R.string.settings_vault_pin_mismatch)) }
                    } else null,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canConfirm,
                onClick = {
                    submitting = true
                    // Meme hygiene qu'en v1.13.0 (audit SEC-1) : les champs sont vides AVANT
                    // le PBKDF2 (~100 ms), les `CharArray` portent le secret pendant l'appel
                    // suspend et sont wipes par le manager.
                    val currentSnapshot = if (requireCurrent) current.copierLeSecret() else null
                    val newSnapshot = pin.copierLeSecret()
                    current.effacerLeSecret()
                    pin.effacerLeSecret()
                    confirm.effacerLeSecret()
                    scope.launch {
                        val verdict = onSubmit(currentSnapshot, newSnapshot)
                        submitting = false
                        when (verdict) {
                            is com.filestech.sms.security.PinVerdict.Ok -> onSaved()
                            is com.filestech.sms.security.PinVerdict.Invalid -> currentWrong = true
                            is com.filestech.sms.security.PinVerdict.LockedOut ->
                                lockout.arm(verdict.untilWall)
                        }
                    }
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

// ============================================================================
// v1.15.0 — Sections extraites de SettingsScreen pour réduire la taille du
// Composable principal (était >1000 lignes). Comportement strictement identique.
// ============================================================================

/**
 * v1.15.0 — Section Notifications. Extraite de [SettingsScreen] (lignes 333-400 v1.14.9).
 *
 * Pourquoi extraire ? La fonction `SettingsScreen` dépassait 1000 lignes avec 10 sections
 * imbriquées + 14 `mutableStateOf` au niveau parent — lisibilité dégradée, previews Compose
 * impossibles section par section. La factorisation conserve les pickers state au parent
 * (multi-callsite via callbacks) tout en isolant le rendu par section.
 */
@Composable
private fun NotificationsSection(
    notifications: com.filestech.sms.domain.settings.NotificationSettings,
    onUpdate: (transform: (com.filestech.sms.domain.settings.AppSettings) -> com.filestech.sms.domain.settings.AppSettings) -> Unit,
    onOpenPreviewPicker: () -> Unit,
    onOpenStylePicker: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    SectionCard(
        title = stringResource(R.string.settings_section_notifications),
        icon = Icons.Outlined.Notifications,
    ) {
        ToggleRow(
            title = stringResource(R.string.settings_notifications_enabled),
            value = notifications.enabled,
            onChange = { v -> onUpdate { it.copy(notifications = it.notifications.copy(enabled = v)) } },
        )
        // v1.28.13 — l'avertissement annoncé en v1.8.0 et jamais branché : notifications coupées
        // par Android (permission, interrupteur de l'application ou canal des messages), alors que
        // l'interrupteur ci-dessus dit « activées ».
        if (notifications.enabled) {
            BanniereNotificationsCoupees(
                message = stringResource(R.string.notifications_off_messages),
                modifier = Modifier.padding(vertical = 8.dp),
                canaux = listOf(canalDesMessages(notifications.style)),
            )
        }
        ToggleRow(
            title = stringResource(R.string.settings_inline_reply),
            value = notifications.inlineReply,
            onChange = { v -> onUpdate { it.copy(notifications = it.notifications.copy(inlineReply = v)) } },
        )
        // 2026-12-18 (courriel du 17-12) — « Supprimer » sur la notification, désactivé par défaut.
        ToggleRow(
            title = stringResource(R.string.settings_notif_delete_action),
            value = notifications.deleteAction,
            onChange = { v -> onUpdate { it.copy(notifications = it.notifications.copy(deleteAction = v)) } },
            description = stringResource(R.string.settings_notif_delete_action_hint),
        )
        // v1.28.3 (audit global D-01) — le toggle « Vibrer » est retiré : aucun code ne le
        // lisait, la vibration appartient au canal et se règle dans les paramètres système.
        // v1.8.0 (bug 3 fix HIGH 3a) — expose PreviewMode dans l'UI.
        // L'option existait en DataStore mais aucun toggle ne l'exposait.
        // Sous-titre = libellé localisé de la valeur actuelle pour que
        // l'utilisateur voit du premier coup d'œil son réglage actif.
        val previewLabel = when (notifications.previewMode) {
            com.filestech.sms.domain.settings.PreviewMode.ALWAYS ->
                stringResource(R.string.settings_notif_preview_always)
            com.filestech.sms.domain.settings.PreviewMode.WHEN_UNLOCKED ->
                stringResource(R.string.settings_notif_preview_unlocked)
            com.filestech.sms.domain.settings.PreviewMode.NEVER ->
                stringResource(R.string.settings_notif_preview_never)
        }
        NavigationRow(
            title = stringResource(R.string.settings_notif_preview),
            description = previewLabel,
            onClick = onOpenPreviewPicker,
        )
        // v1.8.0 (bug 3 fix MEDIUM 3b) — wire NotificationStyle (dead field).
        val styleLabel = when (notifications.style) {
            com.filestech.sms.domain.settings.NotificationStyle.HEADS_UP ->
                stringResource(R.string.settings_notif_style_heads_up)
            com.filestech.sms.domain.settings.NotificationStyle.SILENT ->
                stringResource(R.string.settings_notif_style_silent)
        }
        NavigationRow(
            title = stringResource(R.string.settings_notif_style),
            description = styleLabel,
            onClick = onOpenStylePicker,
        )
        // v1.8.0 (bug 3 fix MEDIUM 3c) — deeplink réglages système app.
        // ACTION_APP_NOTIFICATION_SETTINGS (API 26+) ouvre directement la
        // page Paramètres → Apps → SMS Tech → Notifications, où l'user
        // peut vérifier que ses canaux ne sont pas désactivés.
        NavigationRow(
            title = stringResource(R.string.settings_notif_open_system),
            description = stringResource(R.string.settings_notif_open_system_desc),
            // v1.28.13 — même ouverture que la bannière ci-dessus, avec repli sur la fiche.
            onClick = { ouvrirLesNotificationsDeLApplication(ctx) },
        )
    }
}

/**
 * v1.15.0 — Section Sécurité. Extraite de [SettingsScreen] (lignes 402-491 v1.14.9).
 *
 * Pickers (`lockModePickerOpen`, `vaultPinSetupOpen`, `vaultPinDisableOpen`,
 * `showPurgeBlockedConfirm`, `autoDeletePickerOpen`) restent gérés par le parent —
 * la section ne reçoit que les callbacks d'ouverture. Cohérent avec [NotificationsSection].
 *
 * Comportement vault-PIN masqué en PanicDecoy préservé (audit UX-2 v1.13.0).
 */
@Composable
private fun SecuritySection(
    security: com.filestech.sms.domain.settings.SecuritySettings,
    isPanicDecoy: Boolean,
    onUpdate: (transform: (com.filestech.sms.domain.settings.AppSettings) -> com.filestech.sms.domain.settings.AppSettings) -> Unit,
    onOpenLockModePicker: () -> Unit,
    /** v1.26.1 (audit F4) — ouvre le sélecteur du délai de verrouillage automatique. */
    onOpenAutoLockDelayPicker: () -> Unit,
    // v1.26.0 — code panique. Voir [AppLockManager.setPanicCode] : la mecanique du mode leurre
    // etait complete, mais aucun ecran ne permettait de definir le code, donc il etait
    // inatteignable.
    panicCodeSet: Boolean,
    onOpenPanicCodeSetup: () -> Unit,
    onOpenPanicCodeClearConfirm: () -> Unit,
    onOpenVaultPinSetup: () -> Unit,
    onOpenVaultPinDisable: () -> Unit,
    onOpenVaultPinForgetConfirm: () -> Unit,
    onOpenPurgeBlockedConfirm: () -> Unit,
    onOpenAutoDeletePicker: () -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.settings_section_security),
        icon = Icons.Outlined.Shield,
    ) {
        // App lock entry — opens the lock-mode picker (None / PIN / Biometric). Subtitle
        // reflects the current state so the user sees at a glance whether the lock is armed.
        //
        // v1.25.3 — le `when` ne traitait que `PIN` et renvoyait tout le reste sur « Aucun » via
        // un `else` : avec la biométrie armée, Réglages annonçait **« Aucun »** alors que le
        // verrou fonctionnait. Le commentaire d'origine (« None / PIN ») date d'avant l'ajout du
        // mode biométrique et n'avait jamais suivi. `when` désormais exhaustif et **sans `else`**,
        // pour que le compilateur impose de traiter toute nouvelle valeur de [LockMode] au lieu
        // de la faire silencieusement passer pour un verrou absent.
        val currentLockLabel = when (security.lockMode) {
            com.filestech.sms.domain.settings.LockMode.OFF ->
                stringResource(R.string.lock_mode_off)
            com.filestech.sms.domain.settings.LockMode.PIN ->
                stringResource(R.string.lock_mode_pin)
            com.filestech.sms.domain.settings.LockMode.BIOMETRIC ->
                stringResource(R.string.lock_mode_biometric)
            // `PATTERN` est une valeur historique de l'enum : aucun chemin d'UI ne l'arme
            // (vérifié — aucune référence dans le code). Si un jour on l'implémente, il faudra
            // sa propre ressource ici ; l'absence d'`else` forcera la question.
            com.filestech.sms.domain.settings.LockMode.PATTERN ->
                stringResource(R.string.lock_mode_off)
        }
        // v1.26.1 (audit C1) — ⚠️ **JAMAIS en mode leurre**, et c'est la garde la plus
        // importante de cet écran. Sans elle, l'agresseur ouvrait ce sélecteur, choisissait
        // « Aucun » et une simple confirmation suffisait à appeler `clearPin()` — lequel pose
        // `LockState.Disabled`. Or TOUTES les gardes du leurre testent `is PanicDecoy` : passer
        // en `Disabled` les désarmait d'un seul coup (coffre de nouveau listé et navigable,
        // sections Urgence et Safety call de retour), et `clearPin()` effaçait au passage le
        // code panique lui-même. Le mode leurre se neutralisait donc depuis l'écran qu'il est
        // censé protéger. Même garde que les deux lignes ci-dessous, pour la même raison.
        // Défense en profondeur : `AppLockManager.clearPin()` refuse aussi en `PanicDecoy`.
        if (!isPanicDecoy) {
            NavigationRow(
                title = stringResource(R.string.settings_app_lock),
                description = currentLockLabel,
                onClick = onOpenLockModePicker,
            )
            // v1.26.1 (audit F4) — le délai était lu par [AutoLockObserver] mais figé sur son
            // défaut faute de sélecteur. Masqué en leurre comme la ligne au-dessus : c'est un
            // réglage de verrouillage, il en révélerait l'existence.
            NavigationRow(
                title = stringResource(R.string.settings_auto_lock_delay),
                description = autoLockDelayOptions()
                    .firstOrNull { it.first == security.autoLockDelay }?.second.orEmpty(),
                onClick = onOpenAutoLockDelayPicker,
            )
        }
        // v1.26.0 — deux conditions, pour deux raisons sans rapport entre elles.
        //
        // 1. Un PIN principal doit exister : sans lui, le code panique serait le seul secret
        //    connu et l'application s'ouvrirait en leurre pour toujours.
        //    `AppLockManager.setPanicCode` refuse deja ce cas ; on evite en plus de proposer une
        //    action vouee au refus.
        //
        // 2. ⚠️ **JAMAIS en mode leurre.** La ligne annonce « Configure » quand un code existe :
        //    l'agresseur qui ouvre les Reglages apprendrait ainsi qu'un second code lui est
        //    cache, et que l'ecran qu'il regarde est un decor. Ce serait trahir la fonction au
        //    seul endroit ou elle compte. Meme garde que le toggle du coffre juste en dessous
        //    (audit UX-2, v1.13.0), pour la meme raison — l'existence d'un reglage est deja une
        //    information.
        if (security.lockMode != com.filestech.sms.domain.settings.LockMode.OFF && !isPanicDecoy) {
            NavigationRow(
                title = stringResource(R.string.settings_panic_code),
                description = if (panicCodeSet) {
                    stringResource(R.string.settings_panic_code_set)
                } else {
                    stringResource(R.string.settings_panic_code_desc)
                },
                onClick = if (panicCodeSet) onOpenPanicCodeClearConfirm else onOpenPanicCodeSetup,
            )
        }
        ToggleRow(
            title = stringResource(R.string.settings_flag_secure),
            description = stringResource(R.string.settings_flag_secure_desc),
            value = security.flagSecure,
            onChange = { v -> onUpdate { it.copy(security = it.security.copy(flagSecure = v)) } },
        )
        // v1.26.1 (audit H3) — masqué en leurre comme ses deux voisines. Cette ligne était la
        // seule des trois à ne pas porter la garde, alors qu'elle nomme le coffre dans son
        // titre ET dans sa description (« Verrouille automatiquement le coffre-fort chiffré… ») :
        // elle révélait donc l'existence du coffre à l'agresseur, exactement ce que le toggle
        // du PIN coffre juste en dessous évite depuis la v1.13.0.
        if (!isPanicDecoy) {
            ToggleRow(
                title = stringResource(R.string.settings_lock_vault_on_leave),
                description = stringResource(R.string.settings_lock_vault_on_leave_desc),
                value = security.lockVaultOnLeave,
                onChange = { v -> onUpdate { it.copy(security = it.security.copy(lockVaultOnLeave = v)) } },
            )
            // 2026-12-23 (Santiago) — le point sur le cadenas ; nomme le Coffre, donc masqué en leurre comme sa voisine.
            ToggleRow(
                title = stringResource(R.string.settings_vault_unread_dot),
                description = stringResource(R.string.settings_vault_unread_dot_desc),
                value = security.vaultUnreadDot,
                onChange = { v -> onUpdate { it.copy(security = it.security.copy(vaultUnreadDot = v)) } },
            )
        }
        // v1.11.0 — Sujet 3 anti-smishing.
        ToggleRow(
            title = stringResource(R.string.settings_smishing_detection),
            description = stringResource(R.string.settings_smishing_detection_desc),
            value = security.smishingDetectionEnabled,
            onChange = { v ->
                onUpdate {
                    it.copy(security = it.security.copy(smishingDetectionEnabled = v))
                }
            },
        )
        // v1.13.0 — PIN/pass distinct pour le coffre (second-factor).
        // ToggleRow non-onChange (le toggle déclenche un setup dialog au lieu d'écrire
        // directement la valeur, sinon on activerait le gate sans avoir posé de hash,
        // ce qui dégraderait l'UX au prochain unlock vault). C'est le `vaultPinSetupOpen`
        // qui contrôle la suite.
        // v1.13.0 audit UX-2 — masqué en PanicDecoy : l'existence du toggle révélerait
        // la présence d'un coffre dans Settings, alors que le cadenas TopAppBar et la
        // nav vers Vault sont déjà masqués en décoy. Cohérence cross-écran.
        if (!isPanicDecoy) {
            ToggleRow(
                title = stringResource(R.string.settings_vault_pin_title),
                description = stringResource(R.string.settings_vault_pin_desc),
                value = security.vaultPinEnabled,
                onChange = { v ->
                    if (v) {
                        onOpenVaultPinSetup()
                    } else {
                        onOpenVaultPinDisable()
                    }
                },
            )
            if (security.vaultPinEnabled) {
                NavigationRow(
                    title = stringResource(R.string.settings_vault_pin_change),
                    onClick = onOpenVaultPinSetup,
                )
                // v1.27.10 — la porte de sortie « PIN oublie » a sa propre entree, visible, au
                // lieu d'etre le fonctionnement par defaut de la bascule OFF. Elle annonce ce
                // qu'elle detruit ; la bascule, elle, demande maintenant le PIN.
                NavigationRow(
                    title = stringResource(R.string.settings_vault_pin_forgot_title),
                    description = stringResource(R.string.settings_vault_pin_forgot_desc),
                    onClick = onOpenVaultPinForgetConfirm,
                )
            }
        }
        NavigationRow(
            title = stringResource(R.string.settings_purge_blocked),
            description = stringResource(R.string.settings_purge_blocked_desc),
            // v1.8.0 — dialog de confirmation (action irréversible).
            onClick = onOpenPurgeBlockedConfirm,
        )
        // v1.3.0 — auto-purge historique selon rétention choisie. Description sur
        // 2 lignes : statut courant + rappel du filet de sécurité 5 j + favoris.
        val currentRetentionLabel = retentionLabel(security.autoDeleteOlderThanDays)
        val explainer = stringResource(R.string.settings_auto_delete_explainer)
        NavigationRow(
            title = stringResource(R.string.settings_auto_delete_title),
            description = "$currentRetentionLabel\n$explainer",
            onClick = onOpenAutoDeletePicker,
        )
    }
}

/**
 * v1.15.0 — Section Mode urgence. Extraite de [SettingsScreen] (lignes 540-680 v1.14.9, la
 * section la plus volumineuse — recap + 4 toggles conditionnels).
 *
 * Le bouton "Inclure position GPS" déclenche [onRequestLocationPermission] lors d'un toggle
 * OFF→ON sans permission accordée. La logique de revert sur refus est gérée côté parent via
 * `rememberPermissionLocalisation`, qui appelle [onUpdate] en cas de denied.
 *
 * Toute la section est gated par `if (!isPanicDecoy)` au call-site parent (audit SEC-1 v1.10.0).
 *
 * @param positionAccordee v1.28.13 — position exacte OU approximative accordée.
 */
@Composable
private fun EmergencySection(
    security: com.filestech.sms.domain.settings.SecuritySettings,
    onUpdate: (transform: (com.filestech.sms.domain.settings.AppSettings) -> com.filestech.sms.domain.settings.AppSettings) -> Unit,
    onOpenEmergencySetup: () -> Unit,
    onOpenEmergency: () -> Unit,
    positionAccordee: Boolean,
    onRequestLocationPermission: () -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.settings_section_emergency),
        icon = Icons.Outlined.WarningAmber,
    ) {
        val emergency = security.emergency
        if (emergency.enabled) {
            // v1.10.0 polish — récap visuel quand armé (parallèle exact de SafetyCallArmedRecap
            // pour cohérence UX).
            EmergencyArmedRecap(
                config = emergency,
                contacts = security.safetyCall.contacts,
                onModify = onOpenEmergencySetup,
                onOpen = onOpenEmergency,
            )
        } else {
            NavigationRow(
                title = stringResource(R.string.settings_emergency_title),
                description = stringResource(R.string.settings_emergency_disabled) +
                    "\n" + stringResource(R.string.settings_emergency_desc),
                onClick = onOpenEmergencySetup,
            )
        }
        // v1.12.0 — Toggle raccourci urgence en notification persistante lock-screen.
        // Disponible uniquement si emergency.enabled (un raccourci qui ouvre dans le vide
        // n'a aucun sens).
        if (emergency.enabled) {
            ToggleRow(
                title = stringResource(R.string.settings_emergency_shortcut_title),
                description = stringResource(R.string.settings_emergency_shortcut_desc),
                value = security.emergencyShortcutEnabled,
                onChange = { v ->
                    onUpdate {
                        it.copy(security = it.security.copy(emergencyShortcutEnabled = v))
                    }
                },
            )
            // v1.28.13 — le raccourci EST une notification : sans elles, l'interrupteur reste sur
            // « activé » alors que rien n'apparaît sur l'écran verrouillé.
            if (security.emergencyShortcutEnabled) {
                BanniereNotificationsCoupees(
                    message = stringResource(R.string.notifications_off_emergency_shortcut),
                    modifier = Modifier.padding(vertical = 8.dp),
                    canaux = listOf(CANAL_DU_RACCOURCI_D_URGENCE),
                )
            }
            // v1.12.0 — Toggle de l'action police dans la notification d'urgence.
            // Audit fix S2 : disponible uniquement si le raccourci urgence est lui-même ON.
            // Sans raccourci, il resterait un orphelin qui dupliquerait juste 112.
            // v1.28.12 — le numéro suit le pays du réseau, et la tuile police de l'écran
            // Urgence ne dépend plus de ce réglage : elle s'affiche selon le pays.
            if (security.emergencyShortcutEnabled) {
                ToggleRow(
                    title = stringResource(R.string.settings_emergency_call_police_title),
                    description = stringResource(R.string.settings_emergency_call_police_desc),
                    value = security.emergencyCallPoliceEnabled,
                    onChange = { v ->
                        onUpdate {
                            it.copy(security = it.security.copy(emergencyCallPoliceEnabled = v))
                        }
                    },
                )
            }
            // v1.14.0 — `emergencyCallBehavior` picker retiré v1.14.1 : l'écran Mode urgence
            // v1.14.1 utilise toujours direct call (CALL_PHONE permission) avec fallback
            // automatique au composeur si permission refusée. Le picker UI ici n'aurait
            // plus d'effet → supprimé pour cohérence UX. La clé DataStore reste pour
            // compat ascendante mais devient un dead field.
            // 2026-11-06 — et ce « direct call » n'a jamais joint les secours : pour une app autre que
            // l'app Téléphone, Android ouvre le composeur. Seul l'appel d'un proche est direct.
            //
            // v1.14.0 — opt-in SMS "Je vais bien" sur kill-switch.
            ToggleRow(
                title = stringResource(R.string.settings_send_i_am_ok_sms_title),
                description = stringResource(R.string.settings_send_i_am_ok_sms_desc),
                value = security.sendIAmOkSmsOnReset,
                onChange = { v ->
                    onUpdate {
                        it.copy(security = it.security.copy(sendIAmOkSmsOnReset = v))
                    }
                },
            )
            // v1.14.5 — Toggle "Inclure position GPS dans le SMS" accessible directement
            // depuis Settings (avant : seul EmergencySetupScreen exposait ce toggle, l'user
            // devait y naviguer pour activer la géoloc). Quand l'user passe OFF→ON, on
            // demande la permission ACCESS_FINE_LOCATION runtime immédiatement (avec les
            // mêmes considérations que dans EmergencySetupScreen).
            ToggleRow(
                title = stringResource(R.string.settings_emergency_include_location_title),
                description = stringResource(R.string.settings_emergency_include_location_desc),
                value = emergency.includeLocation,
                onChange = { v ->
                    onUpdate {
                        it.copy(security = it.security.copy(
                            emergency = it.security.emergency.copy(includeLocation = v),
                        ))
                    }
                    // Au passage OFF→ON sans perm déjà accordée → demande runtime.
                    if (v && !positionAccordee) {
                        onRequestLocationPermission()
                    }
                },
            )
        }
    }
}
