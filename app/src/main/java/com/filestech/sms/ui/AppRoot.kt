package com.filestech.sms.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.filestech.sms.R
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.notifications.SafetyCallAckHolder
import com.filestech.sms.ui.components.SmsTechSnackbarHost
import com.filestech.sms.ui.navigation.About
import com.filestech.sms.ui.navigation.Backup
import com.filestech.sms.ui.navigation.Blocked
import com.filestech.sms.ui.navigation.Compose
import com.filestech.sms.ui.navigation.Conversations
import com.filestech.sms.ui.navigation.Emergency
import com.filestech.sms.ui.navigation.EmergencySetup
import com.filestech.sms.ui.navigation.Lock
import com.filestech.sms.ui.navigation.MediaGallery
import com.filestech.sms.ui.navigation.Migration
import com.filestech.sms.ui.navigation.SafetyCallSetup
import com.filestech.sms.ui.navigation.ScheduledMessages
import com.filestech.sms.ui.navigation.Settings
import com.filestech.sms.ui.navigation.Thread
import com.filestech.sms.ui.navigation.Vault
import com.filestech.sms.ui.screens.about.AboutScreen
import com.filestech.sms.ui.screens.backup.BackupScreen
import com.filestech.sms.ui.screens.blocked.BlockedNumbersScreen
import com.filestech.sms.ui.screens.compose.ComposeScreen
import com.filestech.sms.ui.screens.conversations.ConversationsScreen
import com.filestech.sms.ui.screens.lock.LockScreen
import com.filestech.sms.ui.screens.media.MediaGalleryScreen
import com.filestech.sms.ui.screens.migration.MigrationScreen
import com.filestech.sms.ui.screens.settings.SettingsScreen
import com.filestech.sms.ui.screens.splash.SplashScreen
import com.filestech.sms.ui.screens.thread.ThreadScreen
import com.filestech.sms.ui.screens.vault.VaultScreen

@androidx.compose.runtime.Composable
fun AppRoot() {
    val rootViewModel: AppRootViewModel = hiltViewModel()

    // v1.24.0 SEC-CRIT — rien ne se compose tant que la base n'est pas prête. `installSplashScreen`
    // ne retarde que le DESSIN, pas la composition : sans cette garde, `ConversationsViewModel` et
    // consorts seraient instanciés sur le main thread et y provisionneraient `AppDatabase`, donc la
    // réparation zéro-clé. Le splash système reste affiché pendant ce temps (même condition).
    val databaseReady by rootViewModel.databaseReady.collectAsStateWithLifecycle()
    val databaseFailure by rootViewModel.databaseFailure.collectAsStateWithLifecycle()
    if (!databaseReady) return
    databaseFailure?.let { cause ->
        // La base est inouvrable : composer le graphe de navigation ferait instancier des
        // ViewModels qui la redemanderaient, donc relèveraient — boucle de crash sans explication.
        com.filestech.sms.ui.screens.recovery.DatabaseRecoveryScreen(cause)
        return
    }

    val appLock: AppLockManager = rootViewModel.appLock
    val incomingShare = rootViewModel.incomingShare
    val pendingNav = rootViewModel.pendingNav
    val nav = rememberNavController()
    val lockState by appLock.state.collectAsStateWithLifecycle()
    // Fail-closed: anything that is NOT an explicit "open" state requires the lock screen.
    // This fixes F1 (cold-start bypass) and the panic-decoy edge case (F28 mitigation: decoy is
    // an explicit unlock state, treated as "open" until we ship a second decoy DB in v1.1).
    val showLock = !appLock.isOpenForUi(lockState)
    // Audit S-P0-1: the panic-decoy session must never reach the Vault route. Combined with the
    // data-layer gate in ConversationRepositoryImpl.observeVault, this gives two independent
    // backstops — navigation refuses to land on the screen, and even if a saved nav state forces
    // it, the screen renders empty.
    val isPanicDecoy = lockState is AppLockManager.LockState.PanicDecoy

    LaunchedEffect(showLock) {
        val isOnLock = nav.currentDestination?.route?.contains("Lock") == true
        // R2 fix: pop the Lock screen when the state flips back to an "open" state — e.g. on a
        // fresh install where _state starts Locked (fail-closed) and resolveInitialState()
        // immediately downgrades to Disabled. Without this branch the user is stranded on
        // LockScreen with no PIN configured.
        if (!showLock && isOnLock) {
            nav.popBackStack(route = Lock, inclusive = true)
        } else if (showLock && !isOnLock) {
            nav.navigate(Lock) {
                popUpTo(Conversations()) { inclusive = false }
            }
        }
    }

    // Panic-decoy nav guard: if we land on the Vault route while in decoy state (saved nav,
    // share-target shortcut, app-link, future deep-link), pop it immediately back to the list.
    // v1.10.0 audit SEC-1 — étendu aux routes Emergency / EmergencySetup : un agresseur
    // en session decoy ne doit même pas SAVOIR que l'app dispose d'un Mode urgence (l'illusion
    // "app SMS ordinaire" doit tenir). Le UseCase a déjà une garde PanicDecoy pour le trigger,
    // mais ce guard navigation empêche d'arriver sur l'écran et de voir le bouton URGENCE.
    LaunchedEffect(isPanicDecoy, nav.currentDestination?.route) {
        if (!isPanicDecoy) return@LaunchedEffect
        val route = nav.currentDestination?.route ?: return@LaunchedEffect
        when {
            route.contains("Vault") ->
                nav.popBackStack(route = Vault, inclusive = true)
            // v1.26.1 (audit M4) — Safety call manquait, alors que les Réglages masquent sa
            // section avec EXACTEMENT la même garde que celle du Mode urgence (même motif :
            // ne pas révéler à un agresseur l'existence des fonctions de sécurité
            // personnelle). Seule l'urgence avait ce second filet ; l'argument qui le
            // justifie — état de navigation restauré, raccourci, lien — vaut à l'identique
            // pour l'écran Safety call, qui affiche les contacts de confiance et le délai.
            route.contains("SafetyCallSetup") ->
                nav.popBackStack(route = SafetyCallSetup, inclusive = true)
            route.contains("EmergencySetup") ->
                nav.popBackStack(route = EmergencySetup, inclusive = true)
            route.contains("Emergency") ->
                nav.popBackStack(route = Emergency, inclusive = true)
        }
    }

    // v1.4.1 — auto-route share-target arrivals to the contact picker. Without this,
    // a `Pending` posted by [MainActivity.handleSharedIntent] silently sat in
    // [IncomingShareHolder] until the user happened to open a thread, which felt
    // like the share had been dropped (especially when the app was already in the
    // foreground on an existing thread — the user just saw their previous
    // conversation and assumed nothing happened).
    //
    // Flow now matches iMessage / Google Messages :
    //   ACTION_SEND → Pending posted → AppRoot navigates to ComposeScreen → user
    //   picks a contact → conversation created → ThreadScreen opens →
    //   `consumeIncomingShareIfAny` stages the attachment into the composer.
    //
    // Guard rails :
    //   - skip if the lock screen is up (user must unlock first; the Pending TTL
    //     of 60 s covers a quick unlock),
    //   - skip if we're already on Compose / Thread (the user is mid-flow),
    //   - skip in panic-decoy state (sharing into the decoy session is forbidden
    //     by design — the user's real conversations are not available there).
    //
    // v1.4.1 (SEC-03) — privacy fix : when a share arrives while the user is already inside a Thread (or in
    // Compose), the Pending is cleared, so it cannot land in a conversation the user did not pick.
    //
    // 2026-11-20 — ONLY a share from another app (`Cible.AChoisir`) is routed here. SEC-03 also cleared forwards,
    // which start from a Thread by definition: the forwarded text never reached the chosen conversation (reported
    // by e-mail, "same problem on 1.30.1"). The decision lives in [AiguillagePartage], tested on its own.
    //
    // 2026-12-11 — a share now leads to the CONVERSATION LIST, not to the contact picker: the list shows a banner
    // (choose a conversation, or Cancel) and tapping a row hands the share to that conversation (`choisir`, below).
    // The picker offered contacts only, so sharing into an existing group was impossible, and SEC-03 silently
    // dropped a share that arrived while a thread was open (both reported by e-mail on 2026-12-11). The share now
    // lives 10 minutes and is cleared when it expires, so the banner never outlives it. "New message" stays open
    // when a share arrives, with the same banner: going back would drop the recipients already chosen, which
    // nothing saves; the conversation it creates gets the share (`onConversationCreated`, below).
    val pendingShare by incomingShare.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingShare, showLock, isPanicDecoy) {
        com.filestech.sms.system.share.AiguillagePartage.suivre(
            relais = incomingShare,
            route = { nav.currentDestination?.route },
            verrouille = showLock,
            leurre = isPanicDecoy,
            revenirALaListe = { nav.popBackStack(Conversations(), inclusive = false) },
            ouvrirLaListe = { nav.navigate(Conversations()) },
        )
    }
    // 2026-11-20 (relecture GPT) — un transfert en route vers une conversation ne survit pas au verrouillage, et rien
    // du relais ne survit à l'entrée en session leurre. Un partage venu d'une autre application attend le
    // déverrouillage, comme avant.
    LaunchedEffect(showLock, isPanicDecoy) { incomingShare.surVerrouOuLeurre(showLock, isPanicDecoy) }

    // v1.8.0 (bug 4 fix) — auto-navigate to Thread on notification tap.
    //
    // `PendingNavHolder` is posted by `MainActivity.handleSharedIntent` whenever
    // the activity is launched/resumed with an `OPEN_CONVERSATION` intent. Before
    // v1.8.0, the action fell into the `else` branch of `handleSharedIntent` and
    // no handler navigated anywhere — the user tapped a notification, the app
    // opened on the conversations list, and the tap felt broken.
    //
    // Guard rails — strictly mirror the `incomingShare` flow above :
    //   - skip if the lock screen is up (user must unlock first; the 30 s TTL
    //     on `PendingNavHolder.Pending` covers a quick biometric unlock),
    //   - skip in panic-decoy state (sharing/navigating into the decoy session
    //     is forbidden by design — the user's real conversations are not
    //     available there, navigating to a real conv id would crash or leak),
    //   - skip if already on the target Thread (avoid double-push that would
    //     create a redundant backstack entry).
    val pendingNavValue by pendingNav.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNavValue, showLock, isPanicDecoy) {
        val current = pendingNavValue ?: return@LaunchedEffect
        if (showLock || isPanicDecoy) return@LaunchedEffect
        if (current.isExpired()) {
            // Holder oublié (user a déverrouillé après >30 s) — on nettoie.
            pendingNav.clear()
            return@LaunchedEffect
        }
        // v1.14.1 — branche openEmergency : tap sur le corps de la notif
        // persistante raccourci urgence → nav vers Emergency. Si on est
        // déjà sur Emergency, consomme sans push.
        if (current.openEmergency) {
            val currentRoute = nav.currentDestination?.route
            if (currentRoute?.contains("Emergency") == true) {
                pendingNav.clear()
                return@LaunchedEffect
            }
            // v1.26.1 (audit SEC-A1) — meme authentification que la branche conversation.
            if (!rootViewModel.isNotificationIntentAuthentic(current.navToken)) {
                pendingNav.clear()
                return@LaunchedEffect
            }
            pendingNav.consume() ?: return@LaunchedEffect
            nav.navigate(Emergency)
            return@LaunchedEffect
        }
        // v1.14.8 (bug fix "Message" depuis Phone app) — branche sendToAddress :
        // un deep-link `sms:`/`smsto:`/`mms:`/`mmsto:` a été reçu, MainActivity a
        // posé l'adresse. On résout (find or create conv) en coroutine via
        // [AppRootViewModel.resolveSendToAddress] puis on navigue directement vers
        // le thread cible. Le body éventuel est staged dans incomingShare et sera
        // consommé par ThreadViewModel.consumeIncomingShareIfAny pour pré-remplir
        // le composer.
        val sendToAddress = current.sendToAddress
        if (!sendToAddress.isNullOrBlank()) {
            // Consomme avant le résolveur async pour éviter un double-tap qui
            // re-déclencherait le même pending pendant la coroutine.
            val consumed = pendingNav.consume() ?: return@LaunchedEffect
            rootViewModel.resolveSendToAddress(consumed.sendToAddress.orEmpty()) { resolvedId ->
                // 2026-11-20 — le texte du lien est déposé ICI, au moment d'ouvrir sa conversation : ciblé sur elle, ou
                // en attente de celle que « Nouveau message » va créer. Cf. `PendingNavHolder.Pending.smsBody`.
                if (resolvedId == null || resolvedId <= 0L) {
                    // Fallback : on bascule sur ComposeScreen avec l'adresse pré-remplie.
                    // L'user peut alors valider manuellement (ou ajouter d'autres
                    // destinataires pour un groupe MMS).
                    incomingShare.deposerTexte(
                        consumed.smsBody,
                        com.filestech.sms.system.share.IncomingShareHolder.Cible.EnAttente,
                    )
                    nav.navigate(Compose(initialAddress = consumed.sendToAddress))
                } else {
                    // Pas de `launchSingleTop` ici non plus : un deep-link `sms:` peut
                    // arriver alors qu'un autre thread est déjà ouvert (cf. note plus
                    // bas sur la comparaison par identité de destination). Ce callback
                    // est single-fire de toute façon — `pendingNav.consume()` a vidé
                    // l'état avant l'appel async, donc aucun double-push possible.
                    incomingShare.deposerTexte(
                        consumed.smsBody,
                        com.filestech.sms.system.share.IncomingShareHolder.Cible.Conversation(resolvedId),
                    )
                    nav.navigate(Thread(conversationId = resolvedId))
                }
            }
            return@LaunchedEffect
        }
        // Si on est déjà sur ce thread précis, on consomme sans push (évite
        // doublon backstack). Le check est best-effort : `currentDestination
        // .arguments` peut être null pendant une transition de nav.
        //
        // v1.23.2 — NE PAS remplacer ce check par `launchSingleTop = true`, malgré
        // la ressemblance avec les sites Conversations/Vault. Vérifié dans le bytecode
        // de navigation-runtime 2.9.8, puis de nouveau en 2.10.2 le 2026-11-16
        // (`NavControllerImpl.launchSingleTopInternal`, `if_acmpne` sur la destination) :
        // la recherche est un `indexOfLast { it.destination === node }` sur TOUT le
        // backQueue, avec comparaison d'IDENTITÉ sur la `NavDestination` — les
        // ARGUMENTS sont ignorés. Or avec les routes type-safe, `Thread(A)` et
        // `Thread(B)` partagent la même et unique `NavDestination` (un seul
        // `composable<Thread>`). `launchSingleTop` ici écraserait donc le thread
        // courant au lieu d'en empiler un nouveau : depuis une notif pour B alors
        // qu'on lit A, le retour ramènerait à la liste au lieu de A.
        // Règle : `launchSingleTop` sur Thread n'est valide QUE depuis une source
        // dont on sait qu'aucun Thread n'est dans le backstack (liste, Coffre) ;
        // les chemins thread → thread exigent ce check précis sur l'argument.
        val currentRoute = nav.currentDestination?.route
        if (currentRoute?.contains("Thread") == true) {
            val args = nav.currentBackStackEntry?.arguments
            val currentId = args?.getLong("conversationId", -1L) ?: -1L
            if (currentId == current.conversationId) {
                pendingNav.clear()
                return@LaunchedEffect
            }
        }
        // v1.26.1 (audit H2) — AUTHENTIFICATION de l'intent avant toute navigation.
        //
        // `MainActivity` est `exported="true"` (rôle SMS), donc n'importe quelle application peut
        // l'atteindre par un Intent EXPLICITE portant `ACTION_OPEN_CONVERSATION` — action et
        // extras sont des constantes publiques, et les identifiants Room sont séquentiels, donc
        // triviaux à énumérer. Sans ce contrôle, un tiers forçait l'affichage d'une conversation
        // arbitraire, y compris via un pending qui survit 30 s au verrouillage.
        //
        // La vérification est ici et non dans `MainActivity` parce que la lecture du secret est
        // suspendue : l'attendre dans `onCreate` bloquerait le démarrage à froid, c'est-à-dire
        // exactement le cas d'un tap sur notification quand le processus est mort.
        if (!rootViewModel.isNotificationIntentAuthentic(current.navToken)) {
            pendingNav.clear()
            return@LaunchedEffect
        }
        // Consomme via `.consume()` qui re-vérifie expiration + clear atomique.
        val consumed = pendingNav.consume() ?: return@LaunchedEffect
        nav.navigate(Thread(conversationId = consumed.conversationId))
    }

    // v1.25.2 — startDestination = Conversations (et non Splash). Garder Conversations comme
    // destination de départ du NavHost garantit que le back stack ne peut JAMAIS être vidé : le
    // NavController ne dépile jamais sa destination de départ, donc un Retour à la racine termine
    // proprement l'activité (retour à l'accueil) au lieu de laisser un NavHost vide → page blanche
    // suivie d'une relance en cold-start. C'est la cause racine du bug « Coffre → mot de passe →
    // Retour rapides → page blanche » : la cascade de Retour dépilait Conversations (racine
    // dépilable car Splash était retiré via popUpTo inclusive), l'activité se terminait et le
    // process était tué (« remove task ») puis relancé. Le splash de 1ʳᵉ ouverture est désormais un
    // OVERLAY rendu APRÈS le NavHost (voir plus bas), plus une destination de navigation.
    // v1.27.12 (rapport d'un testeur, 2026-09-07) — TRANSITIONS EXPLICITES ET COURTES.
    //
    // Le `NavHost` n'en declarait aucune, il heritait donc du fondu par defaut de
    // navigation-compose. Or l'ecran qui REVIENT ne recoit pas les gestes tant que la
    // transition court : en sortant d'une conversation, la liste s'affichait mais ignorait le
    // premier glissement. Le testeur l'a decrit precisement — le defaut ne touche que le
    // `popEnter`, l'ouverture d'une conversation restant interactive pendant son animation.
    // Reproduit ici : un glissement envoye juste apres le retour ne deplace pas la liste,
    // le meme glissement une seconde plus tard la deplace.
    //
    // Ce que ce correctif fait, et ce qu'il ne fait pas : il ne rend pas l'ecran entrant
    // interactif pendant l'animation — `NavHost` n'expose rien pour cela, le blocage est dans
    // la bibliotheque. Il RACCOURCIT la fenetre, de plusieurs centaines de millisecondes a
    // moins de cent, ce qui la fait passer sous le seuil du perceptible. C'est une attenuation
    // assumee, pas une correction de la cause.
    //
    // Un fondu tres bref plutot que `EnterTransition.None` : la continuite visuelle entre les
    // deux ecrans se perd completement sans animation, et 80 ms suffisent a la preserver.
    val fonduEntrant = fadeIn(animationSpec = tween(NAV_TRANSITION_MS))
    val fonduSortant = fadeOut(animationSpec = tween(NAV_TRANSITION_MS))
    NavHost(
        navController = nav,
        startDestination = Conversations(),
        enterTransition = { fonduEntrant },
        exitTransition = { fonduSortant },
        popEnterTransition = { fonduEntrant },
        popExitTransition = { fonduSortant },
    ) {
        composable<Conversations> { entry ->
            val args = entry.toRoute<Conversations>()
            ConversationsScreen(
                archived = args.archived,
                blocked = args.blocked,
                // v1.23.2 — `launchSingleTop` : filet de sécurité contre l'empilement de
                // destinations Thread(id) identiques. La liste peut émettre plusieurs fois
                // l'ouverture pour un seul geste (swipe gauche = « répondre »), et chaque
                // doublon en backstack forçait un appui « retour » supplémentaire pour
                // revenir à la liste. Le verrou côté row corrige la racine ; ceci garantit
                // qu'aucune autre source d'événement ne puisse re-produire le symptôme.
                // Sans risque de collision d'arguments : Conversations est forcément au
                // sommet quand ce callback est invoqué, donc le 1er appel pousse toujours.
                // 2026-12-11 — un partage qui attend sa conversation (bandeau de la liste) revient à celle-ci,
                // et seulement un partage : cf. `IncomingShareHolder.choisir`.
                onOpenThread = { id ->
                    incomingShare.choisir(id)
                    nav.navigate(Thread(id)) { launchSingleTop = true }
                },
                onCompose = { nav.navigate(Compose()) },
                onComposeGroup = { nav.navigate(Compose(groupe = true)) },
                onOpenSettings = { nav.navigate(Settings) },
                onOpenVault = { nav.navigate(Vault) },
                onOpenArchived = { nav.navigate(Conversations(archived = true)) },
                // 2026-11-06 — le dossier des conversations bloquées (icône à côté du coffre).
                onOpenBlockedConversations = { nav.navigate(Conversations(blocked = true)) },
                onOpenAbout = { nav.navigate(About) },
                onBack = if (args.archived || args.blocked) ({ nav.popBackStack() }) else null,
            )
        }
        composable<Vault> {
            VaultScreen(
                onBack = { nav.popBackStack() },
                // v1.23.2 — aligné sur la liste principale : le Coffre partage le même
                // composant `ConversationRow` (`combinedClickable`, qui ne débounce pas
                // un double-tap rapide avant que la destination ne soit committée). Pas
                // de swipe ici, donc risque plus faible, mais la garde doit être la même
                // des deux côtés — un doublon `Thread(id)` en backstack coûte à l'user un
                // appui « retour » supplémentaire.
                onOpenThread = { id -> nav.navigate(Thread(id)) { launchSingleTop = true } },
            )
        }
        composable<Blocked> { BlockedNumbersScreen(onBack = { nav.popBackStack() }) }
        composable<Settings> {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenAbout = { nav.navigate(About) },
                onOpenBackup = { nav.navigate(Backup) },
                onOpenMigration = { nav.navigate(Migration) },
                onOpenBlocked = { nav.navigate(Blocked) },
                onOpenSafetyCall = { nav.navigate(SafetyCallSetup) },
                onOpenEmergency = { nav.navigate(Emergency) },
                onOpenEmergencySetup = { nav.navigate(EmergencySetup) },
                // v1.15.1 — accès à la nouvelle screen Messages programmés.
                onOpenScheduledMessages = { nav.navigate(ScheduledMessages) },
            )
        }
        // v1.15.1 — Liste + annulation des messages programmés.
        composable<ScheduledMessages> {
            com.filestech.sms.ui.screens.scheduled.ScheduledMessagesScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable<SafetyCallSetup> {
            // 🔴 v1.27.3 (relecture Codex du 2026-08-06, SC-1273-03) — GARDE SYNCHRONE, EN PLUS DU
            // DÉPILAGE.
            //
            // Le dépilage ci-dessus vit dans un `LaunchedEffect` : c'est une réaction
            // **post-composition**, pas une interdiction d'accès. Quand le mode leurre s'engage alors
            // que cet écran est déjà ouvert — ou qu'il est restauré sous l'écran de verrouillage —
            // le ViewModel est créé et l'écran composé AVANT que la route soit retirée. Depuis
            // v1.27.3 cet écran affiche l'historique des déclenchements : sous contrainte, les dates
            // et les noms du réseau de soutien pouvaient donc être révélés le temps d'une frame.
            //
            // Ne rien composer est la seule garde qui porte sur l'ACCÈS. Le dépilage reste, pour
            // ramener l'utilisateur à la liste des conversations.
            if (!isPanicDecoy) {
                com.filestech.sms.ui.screens.safetycall.SafetyCallSetupScreen(
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable<Emergency> {
            com.filestech.sms.ui.screens.emergency.EmergencyScreen(
                onBack = { nav.popBackStack() },
                onOpenSetup = { nav.navigate(EmergencySetup) },
            )
        }
        composable<EmergencySetup> {
            com.filestech.sms.ui.screens.emergency.EmergencySetupScreen(
                onBack = { nav.popBackStack() },
                onOpenSafetyCallSetup = { nav.navigate(SafetyCallSetup) },
            )
        }
        composable<Backup> { BackupScreen(onBack = { nav.popBackStack() }) }
        composable<Migration> { MigrationScreen(onBack = { nav.popBackStack() }) }
        // v1.26.1 (audit C4) — `isPanicDecoy` est passé sans valeur par défaut, volontairement :
        // un défaut `false` serait un repli permissif (l'écran nommerait le coffre et le mode
        // panique tant que l'état n'est pas transmis). Le compilateur exige donc que tout futur
        // point d'entrée tranche explicitement.
        composable<About> {
            AboutScreen(onBack = { nav.popBackStack() }, isPanicDecoy = isPanicDecoy)
        }
        composable<Lock> {
            LockScreen(
                onUnlocked = { nav.popBackStack(route = Lock, inclusive = true) },
            )
        }
        composable<Thread> { backStackEntry ->
            val args = backStackEntry.toRoute<Thread>()
            // 2026-12-23 — un geste de ce fil n'agit que s'il est encore en haut de la pile (comparé PAR ID, comme
            // Agenda #99). Le fil se referme aussi seul quand sa conversation disparaît : un second retrait pendant la
            // transition retirerait la liste. Un transfert venu d'un fil déjà remplacé est ignoré, pas seulement privé
            // de son retrait : il empilerait sa destination une seconde fois (relectures GPT et Claude).
            val enHaut: () -> Boolean = { nav.currentBackStackEntry?.id == backStackEntry.id }
            ThreadScreen(
                conversationId = args.conversationId,
                onBack = { if (enHaut()) nav.popBackStack() },
                // v1.4.0 (F5 forward feature) — forward to existing conversation. Pop the source thread
                // so the back stack reads [Conversations -> Thread(dest)] instead of
                // [Conversations -> Thread(source) -> Thread(dest)] which would surprise
                // the user on back press. 2026-11-14 — also used when a group MMS lands in the
                // conversation of its non-blocked members (`ThreadViewModel.Event.OuvrirConversation`).
                onForwardToConversation = { destId ->
                    if (enHaut()) {
                        nav.popBackStack()
                        nav.navigate(Thread(destId))
                    }
                },
                // v1.4.0 (F5 forward feature) — forward to a new recipient: route to ComposeScreen.
                // The IncomingShareHolder payload posted by `stageForward` is still
                // present when ComposeScreen's `onConversationCreated` navigates to
                // the newly-created thread, where `consumeIncomingShareIfAny` picks it
                // up at hydration.
                onForwardToNewContact = {
                    if (enHaut()) {
                        nav.popBackStack()
                        nav.navigate(Compose())
                    }
                },
                // 2026-12-01 — le fil du 33700 après un signalement, par-dessus le fil signalé : Retour y ramène.
                onOpenConversation = { destId -> nav.navigate(Thread(destId)) },
                onOpenMedia = { nav.navigate(MediaGallery(args.conversationId)) },
                onOpenSettings = { nav.navigate(Settings) },
            )
        }
        composable<MediaGallery> { MediaGalleryScreen(onBack = { nav.popBackStack() }) }
        composable<Compose> { backStackEntry ->
            val args = backStackEntry.toRoute<Compose>()
            ComposeScreen(
                initialAddress = args.initialAddress,
                groupe = args.groupe,
                onBack = { nav.popBackStack() },
                onConversationCreated = { id ->
                    // 2026-11-20 — un partage ou un transfert attendait cette conversation : il lui revient,
                    // et à elle seule (`IncomingShareHolder.consumePour`).
                    incomingShare.cibler(id)
                    nav.popBackStack()
                    nav.navigate(Thread(id))
                },
            )
        }
    }

    // v1.27.4 — CONFIRMATION D'UN GESTE SAFETY CALL VENU D'UNE NOTIFICATION.
    //
    // # Pourquoi ici, au niveau du graphe, et pas dans un écran
    //
    // Le geste est fait dans le volet de notifications ; l'application s'ouvre ensuite sur la
    // destination courante, qui n'est pas connue d'avance. Brancher la confirmation sur
    // `ConversationsScreen` — la destination observée par Patrice le 2026-08-06 — aurait produit
    // exactement le défaut que ce dépôt rencontre le plus : une garde correcte sur LE chemin
    // testé, muette sur les autres. Quelqu'un qui tape la notification alors que l'application est
    // déjà ouverte sur les Réglages n'aurait rien vu.
    //
    // Rendu en overlay APRÈS le `NavHost`, sur le pattern déjà documenté pour `SplashScreen` :
    // le `Surface` parent empile ses enfants. Aucun des vingt écrans n'est modifié.
    //
    // # Les deux gardes
    //
    // ⚠️ `isPanicDecoy` n'est pas une précaution de forme. Une confirmation « Safety call
    // désactivé » affichée en session leurre révélerait à qui tient le téléphone qu'une fonction
    // d'alerte existe — c'est la raison d'être de `SafetyCallNotice` et de la garde de navigation
    // ci-dessus. On **efface** alors le porteur au lieu de le laisser en attente : le garder
    // ferait surgir la phrase à la sortie du leurre.
    //
    // `showLock` fait l'inverse : on ne consomme pas, on attend. La confirmation est vraie et le
    // TTL de 2 min de [SafetyCallAckHolder] couvre un déverrouillage lent, précisément pour que
    // l'attente aboutisse au lieu d'avaler le message.
    SafetyCallAckOverlay(
        holder = rootViewModel.safetyCallAck,
        showLock = showLock,
        isPanicDecoy = isPanicDecoy,
    )

    // 2026-11-06 — la fenêtre « MMS non reçu », ouverte par le tap de sa notification. Mêmes deux
    // gardes, mêmes raisons : effacée en session leurre, en attente tant que l'application est
    // verrouillée. Nom complet plutôt qu'un import : la liste d'imports de ce fichier est une clé de
    // `app/detekt-baseline.xml`.
    com.filestech.sms.ui.components.MmsFailureExplanationOverlay(
        holder = rootViewModel.mmsFailureExplanation,
        showLock = showLock,
        isPanicDecoy = isPanicDecoy,
    )

    // Splash de première ouverture, rendu EN OVERLAY au-dessus du graphe (le Surface parent empile
    // ses enfants). N'apparaît qu'à la 1ʳᵉ ouverture (SplashViewModel.shouldShow) ; pour toutes les
    // suivantes, SplashScreen ne rend rien. Il n'est plus une destination du NavHost afin que
    // Conversations reste la racine non-dépilable (cf. startDestination ci-dessus).
    SplashScreen(onFinished = {})
}

/**
 * v1.27.4 — affiche la confirmation posée par
 * [com.filestech.sms.MainActivity] après un geste Safety call fait depuis une notification.
 *
 * Composant séparé pour une raison précise : il porte son propre `SnackbarHostState`, aligné en bas
 * de l'écran par-dessus le graphe. L'application n'a pas d'hôte de snackbar global — chaque écran
 * `remember` le sien — et en introduire un aurait demandé de toucher les vingt écrans.
 *
 * Les libellés sont **ceux des Réglages** pour deux des trois cas, volontairement : le même geste
 * doit se lire de la même façon selon qu'il est fait dans l'application ou depuis le volet. C'est
 * la moitié « visible » du jumeau asymétrique que ce lot referme.
 */
@Composable
private fun SafetyCallAckOverlay(
    holder: SafetyCallAckHolder,
    showLock: Boolean,
    isPanicDecoy: Boolean,
) {
    val pendingAck by holder.pending.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }

    // Hissés hors du `LaunchedEffect` : un `stringResource` ne s'appelle pas depuis une coroutine,
    // et une chaîne résolue au moment du geste ne suivrait pas un changement de langue.
    val timerResetMessage = stringResource(R.string.settings_safety_call_im_ok_snack)
    val disarmedMessage = stringResource(R.string.settings_safety_call_im_ok_stops_relances)
    val rearmedMessage = stringResource(R.string.safety_call_ack_rearmed)

    // ⚠️ L'ORDRE EST TOUT : ON AFFICHE, PUIS ON CONSOMME. Jamais l'inverse.
    //
    // # Le premier piège — consommer avant d'afficher n'affiche rien
    //
    // `holder.consume()` remet le porteur à `null`, donc `pendingAck` change, donc cet effet
    // **se relance et annule sa coroutine précédente**. Or `showSnackbar` suspend pendant toute la
    // durée d'affichage. Consommer d'abord, c'est donc annuler l'affichage qu'on vient de décider :
    // le code s'exécute, la gate passe, et rien ne paraît. Motif du chemin mort, version fourbe —
    // l'effet est défait par sa propre condition de déclenchement.
    //
    // # Le second piège — un état local ne survit pas à une rotation
    //
    // (relecture Gemini du 2026-08-06, SC-ACK-LOSS, CONFIRMÉ) Une première correction scindait ce
    // bloc en deux effets et gardait la phrase dans un `remember`. Ça marchait, sauf sur recréation
    // d'activité : rotation, pliage, bascule de thème, changement de taille de police. Le porteur
    // avait déjà été consommé, `remember` était perdu, et la confirmation disparaissait
    // **définitivement** — rétablissant exactement le silence que ce lot corrige.
    //
    // La relecture proposait `rememberSaveable`. Ne pas le suivre : ce serait ajouter un second
    // dépositaire de la même information, à durée de vie différente de celle du porteur, donc
    // capable de ressortir une phrase que le TTL de 2 minutes aurait dû périmer. Deux sources de
    // vérité pour un même fait, c'est le doublon que la doctrine interdit.
    //
    // # Ce que l'ordre inverse donne, sans aucun état local
    //
    // Le porteur reste la seule source. Il n'est vidé qu'une fois la phrase réellement affichée :
    //
    //  - rotation en cours d'affichage → le porteur est encore plein, la nouvelle activité réaffiche ;
    //  - processus tué → le porteur meurt avec lui, et c'est correct : plus personne n'attend ;
    //  - verrou levé en cours de route → l'effet est relancé, l'affichage reprend après
    //    déverrouillage ;
    //  - péremption → tranchée par le porteur lui-même, pas par une copie.
    LaunchedEffect(pendingAck, showLock, isPanicDecoy) {
        val current = pendingAck ?: return@LaunchedEffect
        if (isPanicDecoy) {
            // Voir la note d'appel : en session leurre on efface, on n'attend pas.
            holder.clear()
            return@LaunchedEffect
        }
        if (showLock) return@LaunchedEffect
        // La péremption est tranchée ici parce qu'on ne consomme plus en tête. Effacer plutôt que
        // laisser en place : un porteur périmé qui resterait plein rejouerait cette évaluation à
        // chaque recomposition, sans jamais rien afficher.
        if (current.isExpired()) {
            holder.clear()
            return@LaunchedEffect
        }
        host.showSnackbar(
            when (current.ack) {
                SafetyCallAckHolder.Ack.TIMER_RESET -> timerResetMessage
                SafetyCallAckHolder.Ack.DISARMED -> disarmedMessage
                SafetyCallAckHolder.Ack.REARMED -> rearmedMessage
            },
        )
        // Affiché : le porteur peut être vidé. Cette ligne re-clé l'effet, mais elle est la
        // dernière — il n'y a plus rien à annuler.
        holder.consume()
    }

    // `fillMaxSize` + alignement bas : l'hôte se place là où tous les autres écrans posent le leur.
    // Le `Box` ne capte aucun geste — un `SnackbarHost` vide ne dessine rien et ne consomme pas les
    // touches, donc l'overlay est transparent à l'usage tant qu'aucune confirmation n'est en cours.
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        SmsTechSnackbarHost(host)
    }
}

/**
 * v1.27.12 — duree des transitions du [NavHost], en millisecondes.
 *
 * L'ecran qui entre n'accepte pas les gestes tant que la transition court (limite de
 * navigation-compose, cf. le commentaire au-dessus du `NavHost`). Cette duree est donc AUSSI la
 * fenetre pendant laquelle l'application parait figee au retour d'une conversation : la garder
 * courte n'est pas un choix esthetique, c'est ce qui rend le blocage imperceptible.
 *
 * 80 ms preserve la continuite visuelle entre deux ecrans tout en restant sous le seuil ou un
 * geste ignore se remarque. Ne pas l'allonger sans reverifier le glissement immediat apres un
 * retour, sur un appareil reel.
 */
private const val NAV_TRANSITION_MS = 80
