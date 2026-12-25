package com.filestech.sms.ui.screens.conversations

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filestech.sms.R
import com.filestech.sms.domain.settings.SwipeAction
import com.filestech.sms.system.settings.modeAvionActif
import com.filestech.sms.ui.components.ContactIntents
import com.filestech.sms.ui.components.ConversationRow
import com.filestech.sms.ui.components.SmsTechSnackbarHost
import com.filestech.sms.ui.components.rememberFeuilleDepliee
import com.filestech.sms.ui.components.showError
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    archived: Boolean = false,
    blocked: Boolean = false,
    onOpenThread: (Long) -> Unit,
    onCompose: () -> Unit,
    onComposeGroup: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenArchived: () -> Unit,
    onOpenBlockedConversations: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    viewModel: ConversationsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // v1.26.1 (audit H18) — l'etat leurre vient du VERROU, pas du flux agrege : ce dernier
    // resservait sa valeur en cache (`isPanicDecoy = false`) le temps de redemarrer, ce qui
    // faisait apparaitre l'icone du Coffre en session leurre.
    val isPanicDecoy by viewModel.isPanicDecoy.collectAsStateWithLifecycle()
    val pointSurLeCoffre by viewModel.pointSurLeCoffre.collectAsStateWithLifecycle()
    val messageHits by viewModel.messageHits.collectAsStateWithLifecycle()
    val partageAChoisir by viewModel.partageAChoisir.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    // 2026-11-06 — Archives et dossier des bloquées : une sous-page, sans logo ni icônes de la barre.
    val sousDossier = archived || blocked

    val defaultAppLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.refreshDefaultStatus() }

    // Android still treats SMS perms as runtime even for the default app. Request the bundle
    // once we become default; the running TelephonySyncManager picks up new permissions on its
    // next observer fire (or via the periodic worker, whichever comes first).
    val context = androidx.compose.ui.platform.LocalContext.current
    val smsPermsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { viewModel.requestSyncNow() }
    androidx.compose.runtime.LaunchedEffect(state.isDefaultSmsApp) {
        if (state.isDefaultSmsApp) {
            val needed = listOf(
                android.Manifest.permission.READ_SMS,
                android.Manifest.permission.RECEIVE_SMS,
                android.Manifest.permission.SEND_SMS,
                android.Manifest.permission.RECEIVE_MMS,
                android.Manifest.permission.READ_CONTACTS,
            ).filter {
                androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (needed.isNotEmpty()) {
                smsPermsLauncher.launch(needed.toTypedArray())
            } else {
                // v1.8.0 (fix bug S9 fresh install) — permissions déjà toutes
                // accordées (cas du `GRANTED_BY_ROLE` automatique Android qui
                // marche sur Pixel mais aussi sur Samsung One UI quand le rôle
                // SMS-default vient juste d'être accordé). Sans ce `else`, le
                // `smsPermsLauncher` n'était jamais déclenché et donc
                // `requestSyncNow()` n'était JAMAIS appelé → l'utilisateur
                // devait fermer/rouvrir l'app manuellement (au prochain cold-
                // start, `MainApplication.onCreate` re-tentait `start()` avec
                // `READ_SMS` désormais granted, et l'import démarrait enfin).
                //
                // En appelant `requestSyncNow()` directement ici, l'import
                // démarre dans la foulée du grant, sans nécessiter un 2ème
                // lancement de l'app. Mirror blocklist + filter inclus via
                // `TelephonySyncManager.runSync` (cf. v1.8.0 fix).
                viewModel.requestSyncNow()
            }
        }
    }

    // Re-evaluate the default-SMS-app banner whenever the screen comes back to foreground.
    // Covers the case where the user sets the default from Android Settings outside our app.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDefaultStatus()
                // 2026-12-06 — un membre de groupe enregistré entre-temps dans les contacts entre dans le titre.
                viewModel.relireLesTitres()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var overflowOpen by remember { mutableStateOf(false) }
    // v1.8.0 — dialog de confirmation pour "Tout marquer comme lu".
    var showMarkAllReadConfirm by remember { mutableStateOf(false) }

    // v1.25.3 — état des deux actions propres aux conversations bloquées, qui restent
    // désormais dans la liste : suppression définitive et feuille Débloquer/Supprimer.
    var pendingDeleteBlocked by remember {
        mutableStateOf<com.filestech.sms.domain.model.Conversation?>(null)
    }
    var blockedActionsFor by remember {
        mutableStateOf<com.filestech.sms.domain.model.Conversation?>(null)
    }
    // v1.11.0 — Snackbar feedback pour les déplacements Vault. Utilise
    // SmsTechSnackbarHost (bleu marque succès / rouge erreur).
    val snackbarHost = remember { androidx.compose.material3.SnackbarHostState() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // v1.25.3 (audit H16) — résolue ici plutôt que via `ctx.getString` dans le collecteur :
    // `LocalContextGetResourceValueCall` rate les changements de configuration (langue, thème)
    // parce que le `Context` capturé n'est pas relu à la recomposition.
    // v1.28.9 — même règle pour les deux messages de suppression conservée ; le choix du texte vit
    // dans [MessagesDErreur], l'écran étant au seuil de complexité de detekt.
    val messagesDErreur = MessagesDErreur(
        blocageEchoue = stringResource(R.string.snack_block_failed),
        suppressionCopieSysteme = stringResource(R.string.conversations_delete_vault_kept_system),
        suppressionLocale = stringResource(R.string.conversations_delete_kept_local),
        aucunRecu = stringResource(R.string.conversations_mark_unread_none),
    )

    // Le message partiel porte des arguments connus seulement à l'exécution : on hisse le
    // *format* ici (même raison que ci-dessus) et on l'applique dans le collecteur.
    val blockPartialFormat = stringResource(R.string.snack_block_partial)

    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ConversationsViewModel.Event.MovedToVault -> {
                    val msg = if (event.count <= 1) {
                        resources.getString(R.string.vault_move_in_done)
                    } else {
                        resources.getQuantityString(R.plurals.vault_bulk_move_in_done, event.count, event.count)
                    }
                    snackbarHost.showSnackbar(msg)
                }
                is ConversationsViewModel.Event.MoveToVaultFailed ->
                    snackbarHost.showError(resources.getString(R.string.vault_move_in_failed))
                is ConversationsViewModel.Event.Erreur ->
                    snackbarHost.showError(messagesDErreur.pour(event))
                is ConversationsViewModel.Event.BlockPartial ->
                    snackbarHost.showError(
                        String.format(
                            java.util.Locale.getDefault(),
                            blockPartialFormat,
                            event.blocked,
                            event.total,
                        ),
                    )
                is ConversationsViewModel.Event.IAmOkDoneWithSms -> {
                    // v1.14.0 audit SEC-2 — différencier succès partiel vs
                    // échec total. Si sent=0 mais failed>0, le reset a eu
                    // lieu mais aucun contact n'a reçu le SMS → l'user doit
                    // savoir pour relancer manuellement.
                    if (event.sent > 0) {
                        snackbarHost.showSnackbar(resources.getString(R.string.emergency_i_am_ok_done))
                    } else {
                        snackbarHost.showError(texteJeVaisBienSansEnvoi(resources, modeAvionActif(ctx)))
                    }
                }
                is ConversationsViewModel.Event.IAmOkDoneNoSms ->
                    snackbarHost.showSnackbar(resources.getString(R.string.emergency_i_am_ok_reset_only))
                // 2026-11-16 (v1.31.0) — bilan d'une action groupée ; le texte est choisi par [texteDuBilan].
                is ConversationsViewModel.Event.Groupe -> snackbarHost.afficherBilan(resources, event)
            }
        }
    }

    // v1.13.0 — système back en mode sélection ⇒ sortir du mode sélection,
    // pas quitter l'écran. Pattern Gmail / Google Messages : préserve l'écran.
    androidx.activity.compose.BackHandler(enabled = state.selectionMode) {
        viewModel.clearSelection()
    }

    Scaffold(
        snackbarHost = { SmsTechSnackbarHost(snackbarHost) },
        topBar = topBar@{
            if (state.selectionMode && !isPanicDecoy) {
                // v1.13.0 — TopAppBar contextuelle en mode sélection : count + croix annule.
                // Masquée en PanicDecoy (re-entry via le `combine` purge la sélection ; on
                // dé-render aussi côté UI pour ne pas laisser un état zombie pendant la transition).
                // 2026-11-16 (v1.31.0) — les actions sont en bas, avec leur libellé
                // ([BarreActionsSelection]) : le cadenas seul, ici, n'était pas trouvé.
                TopAppBar(
                    title = {
                        Text(
                            text = androidx.compose.ui.res.pluralStringResource(
                                id = R.plurals.conversations_selection_count,
                                count = state.selectedIds.size,
                                state.selectedIds.size,
                            ),
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                            )
                        }
                    },
                    actions = {
                        BoutonToutSelectionner(
                            toutCoche = state.toutCoche,
                            onToutSelectionner = viewModel::selectAll,
                            onToutDeselectionner = viewModel::clearSelection,
                        )
                    },
                )
                return@topBar
            }
            TopAppBar(
                title = { TitreDeLaListe(archived = archived, blocked = blocked) },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    }
                },
                actions = {
                    if (!sousDossier) {
                        IconesDeLaListe(
                            isPanicDecoy = isPanicDecoy,
                            pointSurLeCoffre = pointSurLeCoffre,
                            hasBlocked = state.hasBlocked,
                            onOpenVault = onOpenVault,
                            onOpenBlockedConversations = onOpenBlockedConversations,
                            onOpenArchived = onOpenArchived,
                        )
                        // v1.2.6 polish : icône Numéros bloqués retirée du topbar (redondante).
                        // L'accès se fait via Réglages → Numéros bloqués (NavigationRow déjà câblée).
                    }
                    IconButton(onClick = { overflowOpen = true }) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.action_more),
                        )
                    }
                    DropdownMenu(
                        expanded = overflowOpen,
                        onDismissRequest = { overflowOpen = false },
                    ) {
                        // v1.8.0 — action "Tout marquer comme lu". Utile quand l'user a
                        // lu ses messages dans une autre app SMS et que les badges SMS
                        // Tech persistent (cache `messages.read` désynchronisé du système).
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_mark_all_read)) },
                            onClick = {
                                overflowOpen = false
                                showMarkAllReadConfirm = true
                            },
                        )
                        // Ouvre l'éditeur de contacts du système sur un formulaire vierge
                        // (aucun numéro de contexte à ce niveau). Feedback snackbar si aucune
                        // app Contacts n'est installée. Partage le helper ContactIntents avec
                        // l'écran de composition.
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_create_contact)) },
                            onClick = {
                                overflowOpen = false
                                if (!ContactIntents.createContact(ctx)) {
                                    scope.launch {
                                        snackbarHost.showError(resources.getString(R.string.phone_action_no_contacts))
                                    }
                                }
                            },
                        )
                        // v1.28.3 — créer un groupe ouvre le composeur en mode groupe : toucher
                        // un contact y ajoute une puce au lieu d'ouvrir le fil.
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Group, contentDescription = null) },
                            text = { Text(stringResource(R.string.action_new_group)) },
                            onClick = { overflowOpen = false; onComposeGroup() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                            text = { Text(stringResource(R.string.settings_title)) },
                            onClick = { overflowOpen = false; onOpenSettings() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                            text = { Text(stringResource(R.string.about_title)) },
                            onClick = { overflowOpen = false; onOpenAbout() },
                        )
                        // Sort section. Header is a non-interactive label rendered with
                        // `enabled = false` so the user can read it without it looking like
                        // an action item. The 3 sort options follow with a trailing check on
                        // the active mode.
                        androidx.compose.material3.HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.sort_section),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            onClick = { },
                            enabled = false,
                        )
                        SortMenuItem(
                            label = stringResource(R.string.sort_date),
                            selected = state.settings.conversations.sortMode == com.filestech.sms.domain.settings.SortMode.DATE,
                            onClick = {
                                overflowOpen = false
                                viewModel.setSortMode(com.filestech.sms.domain.settings.SortMode.DATE)
                            },
                        )
                        SortMenuItem(
                            label = stringResource(R.string.sort_unread),
                            selected = state.settings.conversations.sortMode == com.filestech.sms.domain.settings.SortMode.UNREAD_FIRST,
                            onClick = {
                                overflowOpen = false
                                viewModel.setSortMode(com.filestech.sms.domain.settings.SortMode.UNREAD_FIRST)
                            },
                        )
                    }
                },
            )
        },
        bottomBar = {
            // 2026-11-16 (v1.31.0) — les actions d'une sélection, avec leur libellé ; rien hors sélection ni en
            // session leurre (les conditions sont dans [BasDeSelection], cet écran est au seuil de detekt).
            BasDeSelection(
                selectionnees = state.selectedIds,
                leurre = isPanicDecoy,
                archives = archived,
                onArchiver = viewModel::bulkArchiveSelected,
                onCoffre = viewModel::bulkMoveSelectedToVault,
                onSupprimer = viewModel::bulkDeleteSelected,
            )
        },
        floatingActionButton = {
            BoutonNouveauMessage(dossierBloquees = blocked, selection = state.selectionMode, onClick = onCompose)
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // 2026-12-11 — un partage attend sa conversation : cf. [BandeauPartage].
            BandeauPartage(visible = partageAChoisir, onAnnuler = viewModel::annulerPartage)
            SearchField(
                // v1.27.9 — état Compose lu directement : la frappe doit revenir au champ dans
                // la MÊME recomposition (cf. [ConversationsViewModel.searchInput]). `state.query`
                // arrivait après le debounce de 200 ms et réécrivait le champ avec du périmé.
                query = viewModel.searchInput,
                onQueryChange = viewModel::setQuery,
                onClear = viewModel::clearQuery,
            )
            if (!state.isDefaultSmsApp && !sousDossier) {
                DefaultAppBanner(onSetDefault = {
                    viewModel.buildChangeDefaultIntent()?.let { intent ->
                        defaultAppLauncher.launch(intent)
                    }
                })
                HorizontalDivider()
            }
            // v1.14.0 — Chip "Je vais bien" si déclenchement urgence < 30 min.
            //
            // ⚠️ v1.28.12 — le `&& !isPanicDecoy` n'est PAS redondant, et son absence était le
            // défaut le plus grave de cet écran.
            //
            // `state.showIAmOkChip` porte bien `!isPanic`, mais il vient du flux AGRÉGÉ, servi
            // par `stateIn(WhileSubscribed(5 s))`. Quand l'écran de verrouillage se dépile,
            // cette valeur EN CACHE — calculée avant le verrouillage, donc avec
            // `isPanicDecoy = false` — est resservie le temps que le `combine` (requête
            // SQLCipher + appel Binder, `flowOn(io)`) réémette.
            //
            // C'est EXACTEMENT le mécanisme que l'audit H18 (v1.26.1) a corrigé pour l'icône du
            // Coffre, en dérivant [ConversationsViewModel.isPanicDecoy] directement du verrou,
            // `Eagerly` — son KDoc le décrit mot pour mot. Le correctif a été posé sur ce seul
            // champ ; le bandeau est resté sur le flux agrégé. Six autres endroits de cet écran
            // gardent déjà sur la valeur fraîche (lignes 247, 321, 551, 559, 576) : celui-ci
            // était le septième, et le seul oublié.
            //
            // Ce qu'il coûtait : une victime déclenche l'urgence, les SMS partent, on lui prend
            // le téléphone et on la force à saisir le code panique. Le bandeau « Je vais bien »
            // s'affiche — et l'agresseur apprend qu'un appel à l'aide vient d'être envoyé.
            // L'icône du Coffre révélait qu'un coffre existe ; celui-ci révèle l'alerte.
            BandeauJeVaisBien(
                visible = state.showIAmOkChip && !isPanicDecoy,
                onConfirmer = viewModel::triggerIAmOk,
            )
            // v1.23.x — noms de contact partagés par ≥2 conversations : le numéro n'est affiché
            // sous le nom que pour celles-là. v1.28.3 (audit global C-03) — calculé dans le
            // ViewModel, sur IO, avec le filtre et le tri.
            val duplicateDisplayNames = state.duplicateDisplayNames
            when {
                state.isImporting -> ImportingPlaceholder(count = state.importedCount)
                // 2026-11-11 (issue #90) — une attente qui dure se voit : cf. [ChargementDeLaListe].
                state.isLoading -> ChargementDeLaListe()
                state.sansAucunResultat(messageHits) -> EmptyState(
                    archived = archived,
                    blocked = blocked,
                    filtered = state.filtered,
                    onCompose = onCompose,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    // Audit PERF-L4 (v1.14.8) — Couleur divider extraite hors loop pour éviter
                    // l'allocation `Color.copy(alpha=...)` à chaque recomposition d'item. Sur une
                    // liste de 200 conv qui se met à jour à chaque SMS entrant, on évite ~200
                    // allocations Color/frame → moindre pression GC sur low-end.
                    val dividerColor = cs.outlineVariant.copy(alpha = 0.4f)

                    // v1.25.3 — les conversations dont tous les numéros sont bloqués ne sont plus
                    // ni supprimées ni masquées. 2026-11-06 — elles ont quitté le bas de cette liste
                    // pour leur propre dossier (cf. [VueConversations]) : le ViewModel n'envoie ici
                    // que celles de la vue, et le dossier les rend avec leurs actions propres, plus bas.
                    val lignesActives = if (blocked) emptyList() else state.conversations

                    items(
                        lignesActives,
                        key = { it.id },
                        // Audit PERF-M2 (v1.14.8) — `contentType` stable indique au recycleur
                        // que toutes les rows partagent le même layout. Sans ce hint, Compose
                        // ne peut pas optimiser le recyclage entre rows sélectionnés / non-sél.
                        contentType = { "row" },
                    ) { conv ->
                        val isSelected = state.selectedIds.contains(conv.id)
                        // v1.23.x — numéro affiché sous le nom seulement si ce nom est ambigu
                        // (partagé par ≥2 conversations) et que la conversation est 1-to-1.
                        val rowSubtitleNumber = conv.displayName
                            ?.takeIf { it in duplicateDisplayNames && conv.addresses.size == 1 }
                            ?.let { conv.addresses.firstOrNull()?.raw }
                        SwipeableConversationRow(
                            conversation = conv,
                            subtitleNumber = rowSubtitleNumber,
                            showAvatars = state.settings.conversations.showAvatars,
                            previewLines = state.settings.conversations.previewLines.coerceIn(1, 2),
                            swipeTowardEnd = state.settings.conversations.swipeTowardEnd,
                            swipeTowardStart = state.settings.conversations.swipeTowardStart,
                            // v1.13.0 — en mode sélection, tap = toggle de l'item, pas
                            // ouverture du thread. Hors mode sélection, comportement
                            // normal. Le swipe est désactivé en mode sélection pour
                            // éviter les conflits de gestes.
                            onOpenThread = {
                                if (state.selectionMode) viewModel.toggleSelection(conv.id)
                                else onOpenThread(conv.id)
                            },
                            onDelete = { viewModel.delete(conv.id) },
                            onBlock = { viewModel.block(conv) },
                            // v1.11.0 — Trou #2 Vault polish : callback passé
                            // UNIQUEMENT hors PanicDecoy. L'item de menu n'apparaît
                            // donc pas en session decoy (cohérent avec masquage
                            // de l'icône cadenas top-bar). Désactivé aussi en mode
                            // sélection (l'action passe par la TopAppBar bulk).
                            onMoveToVault = if (isPanicDecoy || state.selectionMode) null else {
                                { viewModel.moveConversationToVault(conv.id) }
                            },
                            // v1.26.1 (audit F1) — mêmes conditions que le coffre : masqués en
                            // mode leurre et en mode sélection. Les trois gestes sont portés par
                            // UN SEUL objet nullable plutôt que par trois `if` séparés : une
                            // seule décision au lieu de trois identiques, et la complexité
                            // cyclomatique de cet écran reste sous le seuil du projet.
                            rowActions = if (isPanicDecoy || state.selectionMode) {
                                null
                            } else {
                                ConversationRowActions(
                                    onTogglePin = { viewModel.togglePinned(conv) },
                                    onToggleArchive = { viewModel.archiverUne(conv) },
                                    onToggleMute = { viewModel.toggleMuted(conv) },
                                    onRename = { nom -> viewModel.rename(conv, nom) },
                                    onToggleRead = { viewModel.basculerLu(conv) },
                                )
                            },
                            // v1.13.1 — restaure ActionsSheet legacy en long-press
                            // (quick actions Block/Delete/Move to vault). Ajoute en
                            // plus l'option "Sélectionner plusieurs" qui entre en
                            // mode sélection multi. Hors mode sélection seulement
                            // (en mode sélection le long-press toggle, comportement
                            // Gmail). PanicDecoy : pas de selection toggle non plus,
                            // l'ActionsSheet legacy sans item Vault est rendu.
                            onSelectMultiple = if (isPanicDecoy) null else {
                                { viewModel.toggleSelection(conv.id) }
                            },
                            selected = isSelected,
                            selectionMode = state.selectionMode,
                        )
                        HorizontalDivider(color = dividerColor)
                    }

                    if (blocked) {
                        blockedConversationsSection(
                            conversations = state.conversations,
                            showAvatars = state.settings.conversations.showAvatars,
                            previewLines = state.settings.conversations.previewLines.coerceIn(1, 2),
                            dividerColor = dividerColor,
                            onOpenThread = onOpenThread,
                            onLongClick = { conv -> blockedActionsFor = conv },
                            onDelete = { conv -> pendingDeleteBlocked = conv },
                        )
                    }

                    // v1.28.8 (issue #17) — les messages dont le TEXTE correspond, sous les
                    // conversations.
                    messageHitsSection(
                        hits = messageHits,
                        showAvatars = state.settings.conversations.showAvatars,
                        selectionMode = state.selectionMode,
                        dividerColor = dividerColor,
                        onOpenThread = onOpenThread,
                    )
                }
            }
        }
    }

    // v1.25.3 — dialogues propres aux conversations bloquées, extraits pour garder
    // [ConversationsScreen] sous le seuil de complexité cyclomatique de detekt.
    BlockedConversationDialogs(
        pendingDelete = pendingDeleteBlocked,
        actionsFor = blockedActionsFor,
        onDismissDelete = { pendingDeleteBlocked = null },
        onDismissActions = { blockedActionsFor = null },
        onConfirmDelete = { id -> pendingDeleteBlocked = null; viewModel.delete(id) },
        onUnblock = { conv -> blockedActionsFor = null; viewModel.unblock(conv) },
        onRequestDelete = { conv -> blockedActionsFor = null; pendingDeleteBlocked = conv },
    )

    // v1.8.0 — Dialog de confirmation pour "Tout marquer comme lu".
    // Action non destructive, dialog simple (pas d'autofocus complexe — c'est
    // de l'UX, pas une action irreversible).
    if (showMarkAllReadConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showMarkAllReadConfirm = false },
            title = { Text(stringResource(R.string.action_mark_all_read)) },
            text = { Text(stringResource(R.string.mark_all_read_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        viewModel.markAllAsRead()
                        showMarkAllReadConfirm = false
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showMarkAllReadConfirm = false },
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/**
 * Le bouton « nouveau message ». 2026-11-16 (v1.31.0) — sorti de [ConversationsScreen], au seuil de complexité de
 * detekt, quand il a dû s'effacer aussi pendant une sélection.
 */
@Composable
private fun BoutonNouveauMessage(dossierBloquees: Boolean, selection: Boolean, onClick: () -> Unit) {
    // v1.2.3 audit U6: use the theme's primary (which auto-adapts to Dark Tech /
    // Material You / Light) rather than a hardcoded blue that desaturated wrong on
    // the deep-slate Dark Tech palette.
    // 2026-11-06 — pas dans le dossier des bloquées : on n'y écrit pas.
    // 2026-11-16 (v1.31.0) — ni pendant une sélection : la barre de ses actions occupe le bas.
    if (dossierBloquees || selection) return
    FloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Icon(
            Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.action_new_message),
        )
    }
}

/**
 * 2026-12-18 (courriel du 2026-12-17) — **un champ de recherche compact** : 48 dp de haut au lieu de 56, moins de
 * marge autour, des bords arrondis, et « Rechercher… » au lieu de la longue liste de ce qu'on peut chercher. Les 48 dp
 * sont la taille minimale des icônes tactiles : le champ ne descend pas en dessous, même avec un grand texte.
 * Seule la version à état de l'`OutlinedTextField` règle ses marges intérieures ; `heightIn` lève son minimum de 56 dp.
 *
 * Le champ tient son texte et le pousse au ViewModel, jamais l'inverse : le relire depuis le ViewModel rendrait une
 * frappe périmée, le défaut corrigé en v1.27.9 (cf. [ConversationsViewModel.searchInput]). Seul ce champ écrit la
 * recherche de la liste ; son bouton l'efface des deux côtés. [query] n'est lu qu'à la création du champ (retour
 * sur l'écran, rotation : le ViewModel a gardé la recherche).
 */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    val etat = remember { TextFieldState(query) }
    val pousser by rememberUpdatedState(onQueryChange)
    LaunchedEffect(etat) { snapshotFlow { etat.text.toString() }.collect { pousser(it) } }
    OutlinedTextField(
        state = etat,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).heightIn(min = 48.dp),
        placeholder = { Text(stringResource(R.string.conversations_search_hint)) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            BoutonEffacerLaRecherche(visible = etat.text.isNotEmpty()) {
                etat.clearText()
                onClear()
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun BoutonEffacerLaRecherche(visible: Boolean, onClear: () -> Unit) {
    if (!visible) return
    IconButton(onClick = onClear) {
        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
    }
}

/**
 * 2026-12-04 — le texte d'un « Je vais bien » dont AUCUN SMS n'est parti. En mode avion, il le dit, comme l'échec de
 * l'alerte (`texteAlerteSansEnvoi`) : « Réessayez » n'aidait pas tant que le mode avion restait activé, et le bandeau,
 * marqueur remis à zéro, ne revient pas ; reste à prévenir les proches soi-même, mode avion coupé.
 *
 * @param avion le réglage d'Android, lu par l'appelant au moment de l'échec ([modeAvionActif]).
 */
internal fun texteJeVaisBienSansEnvoi(resources: android.content.res.Resources, avion: Boolean): String =
    resources.getString(
        if (avion) R.string.emergency_i_am_ok_send_failed_airplane else R.string.emergency_i_am_ok_send_failed,
    )

/**
 * v1.14.0 — bandeau "Vous avez déclenché une alerte récemment / Je vais bien".
 * Affiché sur [ConversationsScreen] pendant 30 min post-trigger (visibilité
 * gérée côté ViewModel via `showIAmOkChip`). Tap → confirm dialog → reset
 * cooldown + (optionnel) SMS "Je vais bien" aux contacts SafetyCall.
 *
 * Style aligné sur [DefaultAppBanner] : `surfaceContainer` neutre, icône
 * Warning amber (rappel visuel : "tu as appuyé sur urgence"), bouton
 * primary "Je vais bien" pour confirmer reset.
 */
@Composable
private fun IAmOkBanner(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Audit A11Y-M4 (v1.14.8) — `mergeDescendants` + `contentDescription` sur le conteneur :
    // TalkBack annonce une SEULE entité sémantique cohérente ("Alerte urgence déclenchée
    // récemment, Je vais bien") au lieu d'enchaîner icône (silencieuse) + texte + bouton.
    // Critique sur un flow d'urgence : l'user en situation de stress doit comprendre la zone
    // au premier coup d'audition TalkBack.
    val a11yTitle = stringResource(R.string.emergency_i_am_ok_chip_title)
    val a11yAction = stringResource(R.string.emergency_i_am_ok_chip_action)
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$a11yTitle. $a11yAction"
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = com.filestech.sms.ui.theme.BrandDanger,
                modifier = Modifier.size(22.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.emergency_i_am_ok_chip_title),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            androidx.compose.material3.FilledTonalButton(
                onClick = onClick,
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                ),
            ) { Text(stringResource(R.string.emergency_i_am_ok_chip_action)) }
        }
    }
}

/**
 * Soft "set me as default" banner rendered above the list when the app is not yet the system
 * default SMS handler. Information nudge — not a failure — so we paint it in the brand-blue
 * family (`primaryContainer` + `primary`) instead of error red. The lighter container alpha
 * keeps the line visible without competing with the conversation list below.
 */
/**
 * v1.28.12 — extrait de [ConversationsScreen], qui atteignait le plafond de complexite du
 * projet. L'extraction n'est pas cosmetique : elle place la garde [visible] a UN seul endroit,
 * la ou l'ancienne forme la laissait au milieu de quarante branches.
 *
 * ⚠️ [visible] doit porter la garde du mode leurre, et pas seulement `state.showIAmOkChip`.
 * Ce champ vient du flux AGREGE, servi par `stateIn(WhileSubscribed(5 s))` : au depilement de
 * l'ecran de verrouillage, sa valeur EN CACHE — calculee avant, donc avec `isPanicDecoy = false`
 * — est resservie le temps que le `combine` reemette.
 *
 * C'est le mecanisme que l'audit H18 (v1.26.1) a corrige pour l'icone du Coffre, en derivant
 * `isPanicDecoy` directement du verrou, `Eagerly`. Le correctif n'avait ete pose que sur ce
 * champ ; ce bandeau etait reste sur le flux agrege, et il est le plus grave des deux : l'icone
 * revele qu'un coffre existe, celui-ci revele qu'un appel a l'aide vient de partir — a
 * quelqu'un qui tient le telephone par la contrainte. Releve le 2026-09-17.
 */
@Composable
private fun BandeauJeVaisBien(visible: Boolean, onConfirmer: () -> Unit) {
    if (!visible) return
    var confirmationOuverte by remember { mutableStateOf(false) }
    IAmOkBanner(onClick = { confirmationOuverte = true })
    HorizontalDivider()
    if (!confirmationOuverte) return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmationOuverte = false },
        title = { Text(stringResource(R.string.emergency_i_am_ok_confirm_title)) },
        text = { Text(stringResource(R.string.emergency_i_am_ok_confirm_body)) },
        confirmButton = {
            Button(onClick = {
                confirmationOuverte = false
                onConfirmer()
            }) { Text(stringResource(R.string.emergency_i_am_ok_chip_action)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(
                onClick = { confirmationOuverte = false },
            ) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun DefaultAppBanner(onSetDefault: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // v1.2.3 audit U13: dropping the 0.55 alpha — composited over the dark surface of Dark
    // Tech it could fall below 4.5:1 contrast for the body text. Material 3 `surfaceContainer`
    // is the native "subtle tint" surface and stays consistent across schemes.
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // v1.27.12 — le bouton est passe SOUS le texte, au lieu d'etre a cote.
        //
        // Il etait dans un `Row` a cote d'un `Text` en `weight(1f)`. Or Compose mesure les
        // enfants SANS poids en premier : le bouton prenait toute sa largeur intrinseque et le
        // texte heritait de ce qui restait. Constate sur un Redmi 9C (720x1600 en densite 320,
        // soit 360 dp de large) avec `font_scale` a 1,33 — un reglage d'accessibilite courant :
        // le message s'affichait sur une colonne de sept caracteres, coupant « l'applica / tion »
        // au milieu d'un mot. Reproduit a l'identique sur un S9 force aux memes dimensions.
        //
        // L'empilement vaut a toutes les tailles de police et toutes les largeurs, sans seuil a
        // deviner. C'est aussi ce que prescrit Material pour un bandeau dont le texte depasse une
        // ligne — et celui-ci la depasse deja en francais sur un ecran ordinaire.
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(22.dp),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                Text(
                    text = stringResource(R.string.error_not_default_app),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            androidx.compose.material3.FilledTonalButton(
                onClick = onSetDefault,
                modifier = Modifier.align(Alignment.End),
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                ),
            ) { Text(stringResource(R.string.settings_set_default)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableConversationRow(
    conversation: com.filestech.sms.domain.model.Conversation,
    subtitleNumber: String? = null,
    showAvatars: Boolean,
    previewLines: Int,
    onOpenThread: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit,
    onMoveToVault: (() -> Unit)? = null,
    /**
     * v1.13.1 — callback "entrer en mode sélection multiple" exposé comme item
     * dans l'ActionsSheet legacy long-press. Non-null hors PanicDecoy. Restaure
     * le pattern "appui long → menu" attendu en v1.12, sans perdre le multi.
     */
    onSelectMultiple: (() -> Unit)? = null,
    /**
     * v1.26.1 (audit F1) — épingler / archiver / sourdine. `null` en mode leurre : l'agresseur
     * ne doit pas pouvoir réorganiser ni faire taire les conversations de la victime.
     */
    rowActions: ConversationRowActions? = null,
    /** v1.13.0 — visuel sélectionné : fond teinté ; case ronde cochée dans la ligne depuis le 2026-12-18. */
    selected: Boolean = false,
    /** v1.13.0 — désactive le swipe et le menu legacy en mode sélection. */
    selectionMode: Boolean = false,
    /** 2026-12-18 (courriel du 2026-12-17) — ce que fait chaque sens du glissement, d'après les Réglages. */
    swipeTowardEnd: SwipeAction = SwipeAction.DELETE,
    swipeTowardStart: SwipeAction = SwipeAction.REPLY,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var pendingDelete by remember { mutableStateOf(false) }
    var pendingBlock by remember { mutableStateOf(false) }
    var actionsSheetOpen by remember { mutableStateOf(false) }
    // v1.28.3 — nommer le groupe depuis l'appui long.
    var renameOpen by remember { mutableStateOf(false) }
    // Chaque sens fait ce que les Réglages disent (2026-12-18, courriel du 2026-12-17) ; par défaut, à droite la
    // demande de suppression (confirmée par la boîte de dialogue), à gauche l'ouverture du fil (= répondre). Une
    // seule fois par geste, la ligne revenue en place avant : voir [LigneGlissable], qui porte aussi le verrou contre
    // le bug de la v1.23.2. « Archiver » et « Marquer comme lu ou non lu » passent par [rowActions] : absents en
    // session leurre, ils y laissent la ligne immobile dans ce sens ([actionEffective]).
    val versLaFin = actionEffective(swipeTowardEnd, modifiable = rowActions != null)
    val versLeDebut = actionEffective(swipeTowardStart, modifiable = rowActions != null)
    val demanderLaSuppression = { pendingDelete = true }
    val archiver = rowActions?.onToggleArchive
    val basculerLu = rowActions?.onToggleRead
    val archivee = conversation.archived
    val nonLue = conversation.unreadCount > 0
    val geste = { action: SwipeAction ->
        rappelDuGlissement(action, onOpenThread, demanderLaSuppression, archiver, basculerLu)
    }
    LigneGlissable(
        // v1.13.0 — swipe désactivé en mode sélection (cohérent avec absence
        // d'ActionsSheet sur long-press et avec le pattern Gmail / Messages).
        actif = !selectionMode,
        onGlisseVersLaFin = geste(versLaFin),
        onGlisseVersLeDebut = geste(versLeDebut),
        fond = { dir ->
            when (dir) {
                SwipeToDismissBoxValue.StartToEnd ->
                    FondDeGlissement(versLaFin, archivee, nonLue, Alignment.CenterStart)
                SwipeToDismissBoxValue.EndToStart ->
                    FondDeGlissement(versLeDebut, archivee, nonLue, Alignment.CenterEnd)
                SwipeToDismissBoxValue.Settled ->
                    FondDeGlissement(SwipeAction.NONE, archivee, nonLue, Alignment.Center)
            }
        },
    ) {
        // v1.13.0 — background `primaryContainer.copy(alpha=.35f)` quand
        // sélectionné. Subtil mais lisible WCAG AA face au `onSurface` du
        // texte (le `primaryContainer` est déjà un ton clair sur thème clair
        // et un ton sombre sur thème sombre ; α=0.35 préserve la lisibilité).
        val rowBg = if (selected) cs.primaryContainer.copy(alpha = 0.35f) else cs.surface
        androidx.compose.foundation.layout.Box(modifier = Modifier.background(rowBg)) {
            ConversationRow(
                conversation = conversation,
                subtitleNumber = subtitleNumber,
                onClick = onOpenThread,
                showAvatars = showAvatars,
                previewLines = previewLines,
                // v1.13.1 — long-press routing :
                //  - en mode sélection multiple → toggle de l'item (pattern Gmail).
                //  - sinon → ActionsSheet legacy (Block/Delete/Move to vault +
                //    "Sélectionner plusieurs" si onSelectMultiple non-null).
                // Haptic pulse dans les deux cas (Material guideline).
                onLongClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    if (selectionMode && onSelectMultiple != null) onSelectMultiple()
                    else actionsSheetOpen = true
                },
                // 2026-12-18 — une case ronde sur CHAQUE ligne en mode sélection, cochée ou vide, à la
                // place de la coche que la v1.13.0 posait sur la date de la seule ligne sélectionnée.
                coche = if (selectionMode) selected else null,
            )
        }
    }

    if (actionsSheetOpen) {
        ConversationActionsSheet(
            onDismiss = { actionsSheetOpen = false },
            onBlockRequested = {
                actionsSheetOpen = false
                pendingBlock = true
            },
            onDeleteRequested = {
                actionsSheetOpen = false
                pendingDelete = true
            },
            // v1.11.0 — null en PanicDecoy (le parent ne passe pas le callback)
            // → l'item de menu "Déplacer vers le coffre" n'apparaît pas.
            onMoveToVaultRequested = onMoveToVault?.let { handler ->
                {
                    actionsSheetOpen = false
                    handler()
                }
            },
            // v1.13.1 — item "Sélectionner plusieurs" qui entre en mode sélection
            // multi. null en PanicDecoy (le sélection-mode TopAppBar est aussi
            // masquée en decoy, cohérence cross-écran).
            onSelectMultipleRequested = onSelectMultiple?.let { handler ->
                {
                    actionsSheetOpen = false
                    handler()
                }
            },
            // v1.28.3 — renommer, sur un groupe seulement, et hors mode leurre comme les autres.
            onRenameRequested = rowActions?.takeIf { conversation.isGroup }?.let {
                {
                    actionsSheetOpen = false
                    renameOpen = true
                }
            },
            // v1.26.1 (audit F1) — état courant + gestes. `null` en mode leurre, via le parent.
            pinned = conversation.pinned,
            archived = conversation.archived,
            muted = conversation.muted,
            onTogglePinRequested = rowActions?.let { a ->
                {
                    actionsSheetOpen = false
                    a.onTogglePin()
                }
            },
            onToggleArchiveRequested = rowActions?.let { a ->
                {
                    actionsSheetOpen = false
                    a.onToggleArchive()
                }
            },
            onToggleMuteRequested = rowActions?.let { a ->
                {
                    actionsSheetOpen = false
                    a.onToggleMute()
                }
            },
        )
    }

    if (renameOpen) {
        com.filestech.sms.ui.components.RenameGroupDialog(
            current = conversation.customName,
            onDismiss = { renameOpen = false },
            onConfirm = { nom ->
                rowActions?.onRename?.invoke(nom)
                renameOpen = false
            },
        )
    }

    if (pendingDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text(stringResource(R.string.conversations_delete_confirm_title)) },
            text = { Text(stringResource(R.string.conversations_delete_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        pendingDelete = false
                        onDelete()
                    },
                    // v1.2.5: solid BrandDanger fill + white text — `errorContainer` is pastel
                    // pink in light theme and didn't read as a destructive action.
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingDelete = false },
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (pendingBlock) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingBlock = false },
            title = { Text(stringResource(R.string.conversation_block_confirm_title)) },
            text = { Text(stringResource(R.string.conversation_block_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = {
                        pendingBlock = false
                        onBlock()
                    },
                    // v1.25.3 — orange « blocage ». Volontairement PAS le rouge destructif : ce
                    // geste se défait, contrairement à la suppression.
                    //
                    // 🔴 v1.27.4 — LE LIBELLÉ N'EST PLUS ÉCRIT EN DUR, IL EST CALCULÉ.
                    //
                    // Il était `Color.White`, « parce que le KDoc de BrandBlocked affirmait
                    // 4,87:1 ». Ce chiffre était FAUX : blanc sur #E65100 donne **3,79:1**, sous le
                    // seuil AA de 4,5:1 — et un libellé de bouton en 14sp medium est bien du texte
                    // normal. Le noir donne **5,54:1**. Voir [onBrandContainer], qui explique
                    // pourquoi passer au noir *en dur* aurait cassé le jumeau rouge.
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandBlocked,
                        contentColor = com.filestech.sms.ui.theme.onBrandContainer(
                            com.filestech.sms.ui.theme.BrandBlocked,
                        ),
                    ),
                ) { Text(stringResource(R.string.action_block)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingBlock = false },
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    // La ligne glissée revient en place d'elle-même, avant la boîte de dialogue : [LigneGlissable].
}

/**
 * v1.26.1 (audit F1) — les trois gestes d'organisation d'une conversation, portés ensemble.
 *
 * Regroupés dans un seul objet nullable plutôt qu'en trois paramètres nullables indépendants :
 * ils partagent exactement la même condition d'existence (ni mode leurre, ni mode sélection),
 * donc trois `if` séparés auraient répété la même décision — et fait franchir à l'écran le seuil
 * de complexité cyclomatique du projet.
 */
@androidx.compose.runtime.Stable
class ConversationRowActions(
    val onTogglePin: () -> Unit,
    val onToggleArchive: () -> Unit,
    val onToggleMute: () -> Unit,
    /** v1.28.3 — nom choisi (brut) d'un groupe ; normalisé plus bas. */
    val onRename: (String?) -> Unit,
    /** 2026-12-25 — marque lue ou non lue ; par le glissement seulement, s'il est réglé ainsi. */
    val onToggleRead: () -> Unit,
)

/**
 * Bottom-sheet menu shown on long-press of a conversation row. Surfaces the actions that were
 * previously buried in nested dialogs (Block) alongside the destructive one (Delete). Each
 * choice routes back through the parent's confirm flow so destructive intents still go through
 * a 2-step confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationActionsSheet(
    onDismiss: () -> Unit,
    onBlockRequested: () -> Unit,
    onDeleteRequested: () -> Unit,
    onMoveToVaultRequested: (() -> Unit)? = null,
    onSelectMultipleRequested: (() -> Unit)? = null,
    /** v1.28.3 — « Renommer le groupe », `null` hors groupe ou en mode leurre. */
    onRenameRequested: (() -> Unit)? = null,
    // v1.26.1 (audit F1) — état courant pour choisir le libellé, et gestes correspondants.
    // Les six chaînes existaient déjà, traduites FR+EN, sans aucun référent.
    pinned: Boolean = false,
    archived: Boolean = false,
    muted: Boolean = false,
    onTogglePinRequested: (() -> Unit)? = null,
    onToggleArchiveRequested: (() -> Unit)? = null,
    onToggleMuteRequested: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberFeuilleDepliee()
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.conversation_actions_title),
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            // v1.11.0 — Trou #2 Vault polish : action "Déplacer vers le coffre"
            // exposée dans le menu long-press. Visible UNIQUEMENT hors PanicDecoy
            // (le caller passe `null` en decoy pour ne pas révéler l'existence du
            // coffre à un agresseur — défense en profondeur sur le guard VaultManager
            // qui refuse aussi côté domain).
            if (onMoveToVaultRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    content = { Text(stringResource(R.string.vault_move_in)) },
                    modifier = Modifier.clickable(onClick = onMoveToVaultRequested),
                )
            }
            if (onRenameRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    content = { Text(stringResource(R.string.action_rename_group)) },
                    modifier = Modifier.clickable(onClick = onRenameRequested),
                )
            }
            // v1.26.1 (audit F1) — épingler / archiver / sourdine. Placés avant les gestes
            // marquants (bloquer, supprimer) : ce sont des actions réversibles et fréquentes.
            // Les callbacks sont nullables sur le même modèle que le coffre : `null` en mode
            // leurre, pour ne pas offrir de prise sur l'organisation des conversations.
            if (onTogglePinRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = {
                        Icon(Icons.Outlined.PushPin, contentDescription = null)
                    },
                    content = {
                        Text(
                            stringResource(
                                if (pinned) R.string.action_unpin else R.string.action_pin,
                            ),
                        )
                    },
                    modifier = Modifier.clickable(onClick = onTogglePinRequested),
                )
            }
            if (onToggleArchiveRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = {
                        Icon(Icons.Outlined.Inventory2, contentDescription = null)
                    },
                    content = {
                        Text(
                            stringResource(
                                if (archived) R.string.action_unarchive else R.string.action_archive,
                            ),
                        )
                    },
                    modifier = Modifier.clickable(onClick = onToggleArchiveRequested),
                )
            }
            if (onToggleMuteRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = {
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = null)
                    },
                    content = {
                        Text(
                            stringResource(
                                if (muted) R.string.action_unmute else R.string.action_mute,
                            ),
                        )
                    },
                    modifier = Modifier.clickable(onClick = onToggleMuteRequested),
                )
            }
            // v1.13.1 — entrée mode sélection multiple via long-press menu.
            if (onSelectMultipleRequested != null) {
                androidx.compose.material3.ListItem(
                    leadingContent = { Icon(Icons.Outlined.Check, contentDescription = null) },
                    content = { Text(stringResource(R.string.bulk_select_multiple)) },
                    modifier = Modifier.clickable(onClick = onSelectMultipleRequested),
                )
            }
            // v1.25.3 — « Bloquer » en rouge, comme « Supprimer » juste en dessous et comme le
            // dialogue de confirmation du fil. Le blocage ne détruit plus rien, mais il reste un
            // geste marquant : il coupe la réception et sort la conversation du flux courant.
            androidx.compose.material3.ListItem(
                leadingContent = {
                    Icon(
                        Icons.Outlined.Block,
                        contentDescription = null,
                        tint = com.filestech.sms.ui.theme.BrandBlocked,
                    )
                },
                content = {
                    Text(
                        text = stringResource(R.string.action_block),
                        color = com.filestech.sms.ui.theme.BrandBlocked,
                    )
                },
                modifier = Modifier.clickable(onClick = onBlockRequested),
            )
            androidx.compose.material3.ListItem(
                leadingContent = {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = cs.error,
                    )
                },
                content = {
                    Text(stringResource(R.string.action_delete), color = cs.error)
                },
                modifier = Modifier.clickable(onClick = onDeleteRequested),
            )
        }
    }
}

@Composable
private fun ImportingPlaceholder(count: Int) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            color = cs.primary,
            strokeWidth = 3.dp,
        )
        Text(
            text = stringResource(R.string.conversations_importing_title),
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            text = if (count > 0) {
                pluralStringResource(R.plurals.conversations_importing_count, count, count)
            } else {
                stringResource(R.string.conversations_importing_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * Empty-state hero: a halo (soft 6 % primary disc) wrapping a primaryContainer-tinted emblem
 * with an outlined icon picked from the user's context (search, archive, chat). Centered title
 * + supportive body underneath. Replaces the previous two-line text dump.
 */
/**
 * Le titre de la liste : le logo et le nom de l'application, ou le nom de la sous-page. 2026-11-06 — sorti
 * de [ConversationsScreen], avec [IconesDeLaListe], pour la garder sous le seuil de complexité de detekt
 * quand le dossier des bloquées y est entré.
 */
@Composable
private fun TitreDeLaListe(archived: Boolean, blocked: Boolean) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        // The app's icon in front of the title (the checkered Files Tech mark until 1.34.0). Hidden on the
        // archived and blocked sub-pages so the crumb stays unambiguous (logo = home). A 168 px image in
        // `nodpi`, not the 772 px one: Compose shrinks without mipmaps, and the large one comes out jagged.
        if (!archived && !blocked) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_app_logo),
                contentDescription = null,
                // The margin first: after `size`, it was taken out of the size and left an 18 dp logo. 24 dp, the size
                // of the bar's other icons: 28 dp looked too large on the S24 (Patrice, 2026-12-18).
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(24.dp),
            )
        }
        Text(
            text = when {
                blocked -> stringResource(R.string.conversations_blocked_title)
                archived -> stringResource(R.string.tab_archived)
                else -> stringResource(R.string.app_name)
            },
        )
    }
}

/** Les icônes de la barre, sur la liste principale seulement. */
@Composable
private fun IconesDeLaListe(
    pointSurLeCoffre: Boolean,
    isPanicDecoy: Boolean,
    hasBlocked: Boolean,
    onOpenVault: () -> Unit,
    onOpenBlockedConversations: () -> Unit,
    onOpenArchived: () -> Unit,
) {
    // Audit S-P0-1: the panic-decoy session must not expose any vault entry point. We hide the icon
    // entirely (rather than disable it) so the feature looks like it doesn't exist to a coerced
    // observer — matches the decoy illusion. Defense in depth: the AppRoot navigation guard and the
    // repository-level filter back-stop this UI gate.
    if (!isPanicDecoy) {
        IconButton(onClick = onOpenVault) {
            // 2026-12-23 (Santiago) — un point, sans chiffre, quand une conversation du Coffre attend (réglage demandé).
            if (pointSurLeCoffre) {
                BadgedBox(badge = { Badge() }) {
                    Icon(Icons.Outlined.Lock, contentDescription = stringResource(R.string.vault_unread_icon))
                }
            } else {
                Icon(Icons.Outlined.Lock, contentDescription = stringResource(R.string.tab_vault))
            }
        }
    }
    // 2026-11-06 — le dossier des conversations bloquées, à côté du coffre (idée de Patrice). Seulement
    // s'il en existe une : sinon l'icône prendrait de la place dans la barre de tout le monde pour un
    // dossier vide.
    if (hasBlocked) {
        IconButton(onClick = onOpenBlockedConversations) {
            Icon(Icons.Outlined.Block, contentDescription = stringResource(R.string.conversations_blocked_title))
        }
    }
    IconButton(onClick = onOpenArchived) {
        Icon(Icons.Outlined.Inventory2, contentDescription = stringResource(R.string.tab_archived))
    }
}

@Composable
private fun EmptyState(archived: Boolean, blocked: Boolean, filtered: Boolean, onCompose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val emblemIcon = when {
        filtered -> Icons.Outlined.SearchOff
        blocked -> Icons.Outlined.Block
        archived -> Icons.Outlined.Inventory2
        else -> Icons.Outlined.ChatBubbleOutline
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Outer halo — soft glow ring.
            Box(
                modifier = Modifier
                    .size(128.dp)
                    .clip(CircleShape)
                    .background(cs.primary.copy(alpha = 0.06f)),
            )
            // Inner emblem — primary container disc holding the icon.
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = emblemIcon,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.size(24.dp))
        Text(
            text = when {
                filtered -> stringResource(R.string.conversations_no_match)
                blocked -> stringResource(R.string.conversations_blocked_empty)
                archived -> stringResource(R.string.conversations_archived_empty)
                else -> stringResource(R.string.conversations_empty_title)
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            textAlign = TextAlign.Center,
        )
        if (!archived && !blocked && !filtered) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.conversations_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            // v1.2.3 audit U7: empty state previously had no action button, leaving a fresh
            // user with nothing to click. The bottom-right FAB exists but is easy to miss on a
            // mostly-empty screen. Inline CTA mirrors what Notes Tech v1.0.9 shipped (U9).
            Spacer(Modifier.size(20.dp))
            androidx.compose.material3.FilledTonalButton(onClick = onCompose) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.action_new_message))
            }
        }
    }
}

/**
 * Sort-picker entry inside the overflow menu. Renders a leading check mark on the currently
 * active mode so the user sees the current state at a glance — no separate dialog, no extra tap.
 */
@Composable
private fun SortMenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // v1.2.3 audit U22: Semantics expose the radio-button role + selected state so TalkBack
    // reads "Date, sélectionné" instead of just "Date". U14: short haptic when the user
    // changes the sort mode (Material guideline for state-change feedback).
    DropdownMenuItem(
        leadingIcon = {
            if (selected) {
                Icon(Icons.Outlined.Check, contentDescription = null)
            } else {
                Spacer(Modifier.size(24.dp))
            }
        },
        text = { Text(label) },
        onClick = {
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = Modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
            contentDescription = label
        },
    )
}

/**
 * v1.25.3 — les deux dialogues qui n'existent que pour une conversation bloquée : suppression
 * définitive (corbeille rouge de la ligne) et choix Débloquer / Supprimer (appui long).
 *
 * Extraits de [ConversationsScreen] : leur ajout y faisait franchir le seuil de complexité
 * cyclomatique, et ils forment de toute façon une unité cohérente.
 */
@Composable
private fun BlockedConversationDialogs(
    pendingDelete: com.filestech.sms.domain.model.Conversation?,
    actionsFor: com.filestech.sms.domain.model.Conversation?,
    onDismissDelete: () -> Unit,
    onDismissActions: () -> Unit,
    onConfirmDelete: (Long) -> Unit,
    onUnblock: (com.filestech.sms.domain.model.Conversation) -> Unit,
    onRequestDelete: (com.filestech.sms.domain.model.Conversation) -> Unit,
) {
    // Confirmation obligatoire : c'est le seul geste de cet écran qui efface réellement des
    // messages, de Room ET du fournisseur système.
    pendingDelete?.let { conv ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(R.string.conversations_delete_confirm_title)) },
            text = { Text(stringResource(R.string.conversations_delete_confirm_body)) },
            confirmButton = {
                androidx.compose.material3.FilledTonalButton(
                    onClick = { onConfirmDelete(conv.id) },
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = com.filestech.sms.ui.theme.BrandDanger,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = onDismissDelete) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // « Bloquer » n'aurait aucun sens ici, la conversation l'est déjà : on propose le geste
    // réparateur (débloquer) et le geste assumé (supprimer).
    actionsFor?.let { conv ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissActions,
            title = { Text(stringResource(R.string.conversation_actions_title)) },
            text = { Text(stringResource(R.string.conversation_blocked_label)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { onUnblock(conv) }) {
                    Text(stringResource(R.string.action_unblock))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { onRequestDelete(conv) }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
        )
    }
}
