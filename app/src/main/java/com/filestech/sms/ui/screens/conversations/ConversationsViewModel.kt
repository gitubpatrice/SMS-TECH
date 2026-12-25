package com.filestech.sms.ui.screens.conversations

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.repository.ConversationMirror
import com.filestech.sms.data.sms.DefaultSmsAppManager
import com.filestech.sms.data.sync.TelephonySyncManager
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.MessageSearchHit
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.NonLusDuCoffreRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.SortMode
import com.filestech.sms.domain.usecase.BlockNumberUseCase
import com.filestech.sms.domain.usecase.ToggleConversationStateUseCase
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.AiguillagePartage
import com.filestech.sms.system.share.IncomingShareHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * State holder for the [ConversationsScreen]. Exposes a single [UiState] driven by four flows
 * (Room repository, persisted settings, local search query, telephony sync state) and a small
 * set of mutation methods.
 *
 * The search filters conversations by display name, raw / normalized phone numbers, and last
 * message preview — case- and accent-insensitive, client-side because the dataset stays modest.
 * v1.28.8 (issue #17): the TEXT of every message is searched too, through the full-text index
 * ([messageHits]); before, a message older than the last one of its conversation was never found.
 *
 * The SMS import is no longer driven from this ViewModel — it is owned by [TelephonySyncManager],
 * a singleton registered in [com.filestech.sms.MainApplication.onCreate] that listens on the
 * system `content://sms` URI. We just surface its [TelephonySyncManager.state] so the screen
 * can show a banner during the very first sync.
 */
@HiltViewModel
class ConversationsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: ConversationRepository,
    private val settings: SettingsRepository,
    private val toggle: ToggleConversationStateUseCase,
    private val mirror: ConversationMirror,
    private val syncManager: TelephonySyncManager,
    private val appLock: AppLockManager,
    private val blockNumber: BlockNumberUseCase,
    private val unblockNumber: com.filestech.sms.domain.usecase.UnblockNumberUseCase,
    private val iAmOk: com.filestech.sms.domain.usecase.IAmOkUseCase,
    // v1.6.1 (audit QUAL-03) — privé : la screen passe désormais par
    // [buildChangeDefaultIntent] au lieu de manipuler le manager directement.
    private val defaultAppManager: DefaultSmsAppManager,
    // Audit H4 (v1.14.8) — `MessageDao`, `ConversationDao` et `TelephonyReader` retirés des
    // dépendances directes du VM. La logique "tout marquer comme lu" est désormais dans
    // [ConversationRepository.markAllRead]. Le VM respecte data → domain → presentation.
    @IoDispatcher private val io: CoroutineDispatcher,
    /** 2026-12-11 — le partage qui attend sa conversation, cf. [partageAChoisir]. */
    private val incomingShare: IncomingShareHolder,
    /** 2026-12-23 — cf. [pointSurLeCoffre]. */
    private val nonLusDuCoffre: NonLusDuCoffreRepository,
) : ViewModel() {

    private val archivedFlag: Boolean = savedStateHandle.get<Boolean>("archived") ?: false

    /** 2026-11-06 — la vue montrée : liste principale, Archives, ou dossier des bloquées. */
    private val vue: VueConversations = when {
        savedStateHandle.get<Boolean>("blocked") == true -> VueConversations.BLOQUEES
        archivedFlag -> VueConversations.ARCHIVES
        else -> VueConversations.PRINCIPALE
    }

    /**
     * v1.27.9 — **texte saisi dans le champ de recherche, en état Compose (snapshot).**
     *
     * `OutlinedTextField(value = …, onValueChange = …)` exige que la valeur remontée par
     * `onValueChange` lui revienne **dans la même recomposition**. Elle transitait ici par un
     * `MutableStateFlow` qui alimentait `UiState.query` **après le `debounce(200 ms)`** : le
     * champ se voyait donc réécrire, 200 ms plus tard, une valeur périmée — **et la position
     * de curseur qui l'accompagne**. Mesuré sur Galaxy S9 (v1.27.8) : « christine » tapé au
     * clavier donnait `hrrrttttc`, et trois « effacer » retiraient des lettres au milieu du
     * mot au lieu de la dernière.
     *
     * Le champ lit désormais [searchInput] directement : la frappe est rendue dans la frame
     * courante. Le `debounce` reste intact — il ne pilote plus que le **filtrage**, ce qui
     * était sa seule raison d'être (audit PERF-06).
     */
    var searchInput by mutableStateOf("")
        private set

    /** Pont état Compose → Flow, en entrée de [debouncedQuery]. */
    private val query = snapshotFlow { searchInput }

    /**
     * Bumped whenever the host screen suspects the OS-side default-SMS state may have changed
     * (e.g. user returns from the role-request dialog, or the screen comes back to foreground).
     * The combine() chain re-evaluates [DefaultSmsAppManager.isDefault] on every emission, so a
     * single bump is enough to refresh the banner.
     */
    private val defaultRefreshTick = MutableStateFlow(0L)

    /** Le passage sur le titre des groupes en cours, pour ne pas en lancer un second par-dessus. */
    private var relectureDesTitres: Job? = null

    /** Le premier retour au premier plan suit l'ouverture de l'écran, que le bloc `init` couvre déjà. */
    private var premierRetour = true

    init {
        // Backfill contact names for conversations that existed before READ_CONTACTS was granted
        // or that imported with displayName=null. Cheap when there's nothing to do.
        relectureDesTitres = viewModelScope.launch {
            runCatchingCancellable { mirror.refreshContactNames() }
            // 2026-12-12 (courriel de Jovanna) — puis le nom des conversations à deux : il ne suivait pas un contact
            // renommé. Avant les groupes, qui profitent alors des noms relus.
            runCatchingCancellable { repo.rafraichirNomsDesContacts() }
            // 2026-12-06 (courriel de Nicole) — puis le titre des groupes : il ne suivait pas les contacts
            // enregistrés depuis leur création. Après le passage ci-dessus, jamais en même temps.
            runCatchingCancellable { repo.rafraichirTitresDeGroupe() }
        }
        // v1.13.0 audit SEC-4 — purge la sélection multiple à chaque entrée
        // en PanicDecoy (séparé du combine pour éviter une mutation depuis un
        // flow transform — anti-pattern fragile face à un futur changement de
        // .stateIn → .shareIn). collect distinctUntilChanged-equivalent via
        // StateFlow sémantique : aucune cascade.
        viewModelScope.launch {
            appLock.state.collect { lockState ->
                if (lockState is AppLockManager.LockState.PanicDecoy) {
                    selectedIds.value = emptySet()
                }
            }
        }
    }

    // v1.6.1 (audit QUAL-17) — @Stable : Compose traite la classe comme stable et
    // skip les recompositions de sous-arbres dont les inputs n'ont pas changé.
    @androidx.compose.runtime.Stable
    data class UiState(
        val isLoading: Boolean = true,
        val conversations: List<Conversation> = emptyList(),
        val settings: AppSettings = AppSettings(),
        val isDefaultSmsApp: Boolean = true,
        val archived: Boolean = false,
        /** 2026-11-06 — la vue est le dossier des conversations bloquées, cf. [VueConversations]. */
        val blockedView: Boolean = false,
        /** 2026-11-06 — au moins une conversation bloquée existe : l'icône du dossier s'affiche. */
        val hasBlocked: Boolean = false,
        /**
         * v1.27.9 — le texte saisi **n'est plus** dans [UiState] : il vit dans
         * [ConversationsViewModel.searchInput] (état Compose), seul moyen de le rendre au
         * champ dans la frame courante. Ne rien remettre ici : une valeur de champ de
         * saisie qui repasse par `StateFlow` + `debounce` casse la saisie au clavier.
         */
        val filtered: Boolean = false,
        /**
         * v1.28.3 (audit global C-03) — noms de contact partagés par au moins deux conversations
         * (même contact, numéro FR et numéro étranger). L'écran n'affiche le numéro sous le nom
         * que pour celles-là. Calculé ICI, sur le dispatcher IO avec le filtre et le tri, et non
         * plus dans un `remember` de l'écran : c'était un parcours de toute la liste sur le fil
         * principal à chaque écriture de la table `conversations`.
         */
        val duplicateDisplayNames: Set<String> = emptySet(),
        val isImporting: Boolean = false,
        val importedCount: Int = 0,
        /**
         * `true` when the session was unlocked via the panic code. The host screen uses this to
         * hide all vault entry points (top-bar icon, deep-link buttons). Combined with the
         * navigation gate in [com.filestech.sms.ui.AppRoot] and the data-layer filter in
         * [com.filestech.sms.data.repository.ConversationRepositoryImpl.observeVault], it makes
         * the panic decoy a real privacy backstop (audit S-P0-1).
         */
        @Deprecated(
            "v1.26.1 (audit H18) — ne plus lire ce champ pour masquer une entrée sensible : il " +
                "vaut `false` pendant toute la fenêtre de repli du flux agrégé. Utiliser " +
                "`ConversationsViewModel.isPanicDecoy`, dérivé directement de l'état du verrou.",
        )
        val isPanicDecoy: Boolean = false,
        /**
         * v1.14.0 — `true` si l'user a déclenché le mode urgence il y a moins de
         * [I_AM_OK_WINDOW_MS] (30 min) et la session n'est pas en PanicDecoy.
         * Quand `true`, ConversationsScreen affiche un chip flottant
         * "Je vais bien" qui ouvre un dialog de confirmation puis appelle
         * [com.filestech.sms.domain.usecase.IAmOkUseCase]. Le flag retombe
         * à `false` automatiquement à l'écoulement de la fenêtre OU dès le
         * reset (via `lastTriggeredAt = 0L`).
         */
        val showIAmOkChip: Boolean = false,
        /**
         * v1.13.0 — sélection multiple de conversations pour action en masse
         * "Déplacer vers le coffre". `selectedIds` non vide ⇒ TopAppBar bascule en
         * mode contextuel (titre = count, action principale = déplacer, navigation
         * icon = X annule). Toujours vide quand `isPanicDecoy=true` (toute entrée
         * en mode décoy vide la sélection par `clearSelection`).
         */
        val selectedIds: Set<Long> = emptySet(),
    ) {
        val selectionMode: Boolean get() = selectedIds.isNotEmpty()

        /**
         * 2026-12-18 — tout ce que l'écran montre est coché : « Tout sélectionner » devient « Tout décocher ».
         * [selectedIds] ne garde que les conversations affichées (cf. `effectiveSelection`) : la taille suffit.
         */
        val toutCoche: Boolean get() = selectionMode && selectedIds.size >= conversations.size
    }

    /**
     * v1.6.1 (audit PERF-06) — `debounce(200ms)` sur la query de recherche pour éviter
     * une recomposition LazyColumn complète à chaque frappe. Une saisie rapide "bonjour"
     * (7 frappes en < 200 ms) déclenchait 7 recherches ([chercherConversations]) + 7 émissions stateIn.
     * Désormais : un seul filter + une seule émission après stabilisation. La valeur
     * vide est émise immédiatement (cas "effacer la recherche") via `distinctUntilChanged`
     * appliqué sur l'OUTPUT du debounce — pas de perte de réactivité perceptible.
     */
    @OptIn(FlowPreview::class)
    private val debouncedQuery = query
        .debounce { q -> if (q.isEmpty()) 0L else 200L }
        .distinctUntilChanged()

    /**
     * v1.13.0 — IDs des conversations actuellement sélectionnées pour une action
     * en masse. Mutée par [toggleSelection] / [clearSelection] depuis l'UI.
     * Mergée dans le `combine` via le tuple `(defaultRefreshTick, appLock.state)`
     * pour conserver le 5-arg cap typé de kotlinx-coroutines.
     */
    private val selectedIds = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * 2026-11-06 — ce que la vue montre, et l'état du dossier des bloquées, cf. [repartir]. Toutes les vues
     * lisent TOUTES les conversations hors coffre, archivées comprises : une conversation bloquée quitte les
     * Archives pour le dossier, et l'icône du dossier doit la voir même archivée. Une seule lecture, pas
     * deux combinées : celles-ci se rafraîchissaient l'une après l'autre, et une conversation archivée
     * depuis le dossier en sortait le temps d'une émission (état vide affiché un instant). Partagé entre
     * [state] et [messageHits], qui en tire les conversations à écarter de la recherche.
     */
    private val repartition: Flow<Repartition> = repo.observeAllNonVault()
        .map { horsCoffre -> repartir(vue, horsCoffre) }
        .flowOn(io)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    val state: StateFlow<UiState> = combine(
        repartition,
        settings.flow,
        debouncedQuery,
        // v1.13.0 — Triple : on packe defaultRefreshTick + appLock.state + selectedIds
        // pour rester dans la limite 5-args typée. Tous sont des inputs de
        // recomposition pure ; le packing est sound.
        combine(defaultRefreshTick, appLock.state, selectedIds) { _, lockState, sel ->
            lockState to sel
        },
        syncManager.state,
    ) { rep, s, q, lockAndSelection, syncState ->
        val (lockState, sel) = lockAndSelection
        val sorted = chercherConversations(rep.conversations, q, s.conversations.sortMode)
        val nomsPartages = sorted
            .mapNotNull { it.displayName?.takeIf { n -> n.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= 2 }
            .keys
        // v1.13.0 — sélection effective filtrée :
        //  - PanicDecoy → purge via le collector dans `init {}` (audit SEC-4),
        //    ici on rend juste emptySet par sécurité défensive.
        //  - sinon → intersect avec les conv présentes (filtre les IDs orphelins
        //    si une conv est supprimée pendant la sélection multi).
        val effectiveSelection: Set<Long> = if (lockState is AppLockManager.LockState.PanicDecoy) {
            emptySet()
        } else {
            val present = sorted.mapTo(HashSet(sorted.size)) { it.id }
            sel.intersect(present)
        }
        // v1.14.0 — chip "Je vais bien" visible si l'user a déclenché urgence
        // < 30 min ET non-PanicDecoy. Anti-tampering : décoy masque le chip
        // pour ne pas révéler à l'agresseur qu'un déclenchement a eu lieu.
        val isPanic = lockState is AppLockManager.LockState.PanicDecoy
        val triggeredAt = s.security.emergency.lastTriggeredAt
        val showChip = !isPanic &&
            triggeredAt > 0L &&
            (System.currentTimeMillis() - triggeredAt) < I_AM_OK_WINDOW_MS
        UiState(
            isLoading = false,
            conversations = sorted,
            settings = s,
            isDefaultSmsApp = defaultAppManager.isDefault(),
            archived = archivedFlag,
            blockedView = vue == VueConversations.BLOQUEES,
            hasBlocked = rep.bloqueesExistent,
            filtered = q.isNotBlank(),
            duplicateDisplayNames = nomsPartages,
            // Show the "Importing your SMS…" banner only during the very first sync — after that,
            // delta syncs touch a handful of rows and complete in milliseconds, no banner needed.
            isImporting = syncState is TelephonySyncManager.State.Running && syncState.isFirstRun,
            importedCount = (syncState as? TelephonySyncManager.State.Running)?.importedSoFar ?: 0,
            isPanicDecoy = isPanic,
            showIAmOkChip = showChip,
            selectedIds = effectiveSelection,
        )
    }
        // v1.6.1 (audit QUAL-02) — `defaultAppManager.isDefault()` est un IPC Binder
        // synchrone (RoleManager.isRoleHeld + ContentProvider query) qui peut bloquer
        // ~5-15 ms sur OEM lents. `flowOn(io)` déplace tout le `combine` sur le
        // dispatcher IO ; le dernier émetteur (stateIn) bascule sur Main pour la
        // souscription côté Compose, comme attendu.
        .flowOn(io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), UiState())

    /**
     * v1.28.8 (issue #17) — messages dont le TEXTE correspond à la recherche, sous les conversations.
     *
     * Hors coffre, donc aussi en session leurre, qui voit la même liste. Une requête qui échoue ne
     * rend une liste vide que pour ELLE : l'erreur est absorbée dans `flatMapLatest`, pas après,
     * sans quoi la première erreur couperait toutes les recherches suivantes.
     *
     * 2026-11-06 — sans les messages des conversations bloquées, qui ne sont plus dans la liste
     * ([sansConversationsBloquees]). Le dossier des bloquées ne cherche que dans les noms et les numéros :
     * la recherche plein texte porte sur les conversations actives OU archivées, et les siennes sont les deux.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val messageHits: StateFlow<List<MessageSearchHit>> = combine(
        debouncedQuery.flatMapLatest { q ->
            if (vue == VueConversations.BLOQUEES) {
                flowOf(emptyList())
            } else {
                repo.observeMessageSearch(q, archivedOnly = archivedFlag)
                    .catch { t ->
                        Timber.w(t, "ConversationsViewModel: recherche de messages en echec")
                        emit(emptyList())
                    }
            }
        },
        repartition,
    ) { hits, rep -> sansConversationsBloquees(hits, rep.idsBloques) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /** Forces a re-evaluation of [DefaultSmsAppManager.isDefault]. Call from ON_RESUME / role result. */
    fun refreshDefaultStatus() {
        defaultRefreshTick.update { it + 1 }
    }

    /**
     * 2026-12-06 (courriel de Nicole) — au retour sur la liste (ON_RESUME), refait le titre des groupes : on revient
     * souvent de l'application Contacts, où l'on vient d'enregistrer l'un de leurs membres. Sans cela, le titre ne
     * suivait qu'au prochain démarrage de l'application. Le premier retour, qui suit l'ouverture, est laissé au bloc
     * `init` ; un passage en cours n'est pas doublé.
     */
    fun relireLesTitres() {
        if (premierRetour) {
            premierRetour = false
            return
        }
        if (relectureDesTitres?.isActive == true) return
        relectureDesTitres = viewModelScope.launch {
            // 2026-12-12 (courriel de Jovanna) — et le nom d'un contact renommé ; une seule lecture s'il n'a pas changé.
            runCatchingCancellable { repo.rafraichirNomsDesContacts() }
            runCatchingCancellable { repo.rafraichirTitresDeGroupe() }
        }
    }

    /**
     * v1.6.1 (audit QUAL-03) — facade pour la screen, qui n'a plus à tenir une référence
     * directe à [DefaultSmsAppManager] (couche data). Retourne l'`Intent` à lancer pour
     * que l'utilisateur choisisse SMS Tech comme app SMS par défaut, ou `null` si l'OS
     * n'expose pas cette demande (Android < 7 — hors target ici puisque minSdk=26).
     */
    fun buildChangeDefaultIntent(): android.content.Intent? =
        defaultAppManager.buildChangeDefaultIntent()

    /**
     * Triggered by the host screen when SMS permissions are freshly granted, so the sync manager
     * picks up rows it couldn't read before. The manager itself debounces concurrent calls.
     */
    fun requestSyncNow() {
        syncManager.requestSync(reason = "permission granted")
    }

    /**
     * v1.8.0 — action utilisateur "Tout marquer comme lu" depuis le menu
     * overflow de la liste. Marque tous les messages INCOMING `read=0`
     * comme lus EN MASSE puis recalcule les `conversations.unread_count`
     * pour repasser tous les badges à 0. Très utile quand l'utilisateur a
     * lu ses messages dans une autre app SMS sans ouvrir SMS Tech : sans
     * cette action, les badges restent indéfiniment car SMS Tech ne re-lit
     * pas le flag `READ` système pour les messages déjà mirror-és.
     *
     * Le dialog de confirmation est géré côté UI ([ConversationsScreen]).
     */
    fun markAllAsRead() {
        // Audit H4 (v1.14.8) — Délégué au [ConversationRepository.markAllRead] qui encapsule
        // les 3 étapes (Room markAllIncomingAsRead + recomputeAllUnreadCounts + propagation
        // content://sms+mms). Le VM ne touche plus aux DAOs ni au TelephonyReader directement.
        viewModelScope.launch { repo.markAllRead() }
    }

    fun setQuery(q: String) { searchInput = q }
    fun clearQuery() { searchInput = "" }

    /** Persists the picked sort mode — observed by the conversations Flow which re-sorts. */
    fun setSortMode(mode: SortMode) = viewModelScope.launch {
        settings.update { it.copy(conversations = it.conversations.copy(sortMode = mode)) }
    }

    /**
     * v1.26.1 (audit H18) — état leurre dérivé DIRECTEMENT du verrou, hors du flux agrégé.
     *
     * Porté par `UiState`, il valait `false` pendant toute la fenêtre de repli : le `combine`
     * amont agrège Room, DataStore et l'état de synchronisation en `flowOn(io)`, donc sa première
     * émission coûte une requête chiffrée et un appel Binder. Et avec `WhileSubscribed(5 s)`, la
     * valeur EN CACHE — calculée avant le verrouillage, donc avec `isPanicDecoy = false` — était
     * resservie au dépilement de l'écran de verrouillage. Résultat : en session leurre, l'icône
     * du Coffre s'affichait le temps que le flux redémarre, alors que tout le mode leurre
     * s'emploie à nier son EXISTENCE.
     *
     * Ici la source est `appLock.state`, déjà chaude et autoritaire, avec un repli `Locked` —
     * donc jamais « session normale » par défaut.
     */
    val isPanicDecoy: StateFlow<Boolean> = appLock.state
        .map { it is AppLockManager.LockState.PanicDecoy }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * 2026-12-23 (Santiago, décision de Patrice) — le point sur le cadenas : une conversation du Coffre a un message non
     * lu, et l'utilisateur l'a demandé (`SecuritySettings.vaultUnreadDot`, désactivé par défaut). Le réglage coupé, la
     * base n'est pas lue ; la session leurre rend `false` dès le dépôt ([NonLusDuCoffreRepository]).
     *
     * `replayExpirationMillis = 0` (relecture Claude) : la liste revenue au premier plan après plus de 5 s — le Coffre
     * lu entre-temps, ou le réglage coupé — repart de `false` au lieu de redessiner le dernier point le temps d'une
     * lecture de la base.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pointSurLeCoffre: StateFlow<Boolean> = settings.flow
        .map { it.security.vaultUnreadDot }
        .distinctUntilChanged()
        .flatMapLatest { demande -> if (demande) nonLusDuCoffre.observe() else flowOf(false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L, replayExpirationMillis = 0L), false)

    /**
     * 2026-12-11 — un partage venu d'une autre application attend qu'on choisisse sa conversation : la liste le dit
     * par un bandeau ([BandeauPartage]), et toucher une ligne le lui donne (`AppRoot`). Un transfert ou le texte d'un
     * lien `sms:` n'y figurent pas : ils ont déjà leur conversation, ou l'attendent de « Nouveau message ». Jamais en
     * session leurre, où aucun partage n'entre (`AiguillagePartage` l'y efface aussitôt). Lu sur le relais et le
     * verrou eux-mêmes, `Eagerly`, sans flux agrégé (cf. [isPanicDecoy]) : rien de périmé à l'arrivée sur l'écran.
     * Même définition que dans « Nouveau message » : [AiguillagePartage.bandeau].
     */
    val partageAChoisir: StateFlow<Boolean> = AiguillagePartage.bandeau(incomingShare, appLock.state, viewModelScope)

    /** 2026-12-11 — Annuler, sur le bandeau du partage. */
    fun annulerPartage() = incomingShare.annulerPartage()

    /**
     * v1.28.9 (septième note d'Andrew, point 5) — une conversation conservée se dit. La liste
     * n'affiche pas le coffre, mais un état illisible ou une suppression locale qui échoue laissent
     * aussi la ligne en place : sans message, le geste semblait simplement ignoré.
     */
    fun delete(id: Long) = viewModelScope.launch {
        val copieSysteme = when (toggle.delete(id)) {
            com.filestech.sms.domain.repository.ConversationDeleteResult.DELETED -> return@launch
            com.filestech.sms.domain.repository.ConversationDeleteResult.KEPT_SYSTEM_COPY -> true
            com.filestech.sms.domain.repository.ConversationDeleteResult.KEPT_LOCAL_FAILURE -> false
        }
        _events.trySend(Event.DeleteKept(copieSysteme))
    }

    /**
     * v1.26.1 (audit F1) — épingler / archiver / mettre en sourdine.
     *
     * `setPinned`, `setArchived` et `setMuted` existaient sur les quatre couches — DAO,
     * repository, interface, use case — avec **zéro appelant**. L'interface, elle, montrait déjà
     * les conséquences : le tri « Épinglés d'abord » du menu 3-points était donc rigoureusement
     * identique au tri par date, la sous-page « Archivés » était structurellement toujours vide,
     * et les deux badges de [ConversationRow] ne pouvaient jamais s'allumer. Les six libellés
     * étaient déjà traduits FR et EN, référencés par personne. Il ne manquait que le geste.
     */
    /** v1.28.3 — nommer un groupe depuis l'appui long ; la normalisation est dans le use case. */
    fun rename(conversation: Conversation, raw: String?) = viewModelScope.launch {
        toggle.rename(conversation.id, raw)
    }

    fun togglePinned(conversation: Conversation) = viewModelScope.launch {
        toggle.setPinned(conversation.id, !conversation.pinned)
    }

    fun toggleMuted(conversation: Conversation) = viewModelScope.launch {
        toggle.setMuted(conversation.id, !conversation.muted)
    }

    /**
     * v1.25.3 — débloque toutes les adresses d'une conversation. Le geste réparateur du blocage :
     * la conversation quitte la section « Bloqués » et retrouve sa place, sans qu'aucune donnée
     * n'ait été touchée entre-temps. Chaque adresse est isolée pour qu'un échec sur l'une
     * n'empêche pas les autres.
     */
    fun unblock(conversation: Conversation) = viewModelScope.launch {
        for (addr in conversation.addresses) {
            runCatching { unblockNumber.invoke(addr.raw) }
                .onFailure { Timber.w(it, "unblock: unblock threw for one address") }
        }
    }

    /**
     * Blocks **every recipient** of a conversation.
     *
     * v1.25.4 — la description d'origine (« puis supprime la conversation, ici comme dans le
     * fournisseur système ») ne vaut plus : la suppression a été retirée en v1.25.3 après qu'elle
     * a réellement détruit des conversations. La conversation reste, marquée `Conversation.blocked`
     * et regroupée en fin de liste ; l'effacement est un geste distinct, explicite et confirmé.
     *
     * Each address is sent individually to [BlockNumberUseCase] so a group-MMS with one already-
     * blocked party still adds the others without partial-failure noise. Idempotent.
     *
     * v1.25.3 (audit H16) — la conversation était supprimée même quand **aucun** blocage n'avait
     * abouti : le `runCatching` n'attrapait que les exceptions, et [BlockNumberUseCase] signale
     * ses échecs par un `Outcome.Failure`, pas en jetant. L'utilisateur perdait donc son
     * historique en croyant avoir bloqué un numéro qui ne l'était pas. On ne supprime plus
     * qu'après au moins un blocage réellement réussi, et l'échec total est remonté à l'écran.
     */
    fun block(conversation: Conversation) = viewModelScope.launch {
        val blocked = conversation.addresses.count { addr ->
            runCatching { blockNumber.invoke(addr.raw, conversation.displayName) }
                .onFailure { Timber.w(it, "block: block threw for one address") }
                .getOrNull() is Outcome.Success
        }
        // v1.25.3 — bloquer ne SUPPRIME plus la conversation. Le `delete()` datait de la v1.2.5,
        // quand un blocage laissait le fil visible ; il effaçait les messages de Room ET du
        // fournisseur système, sans que la confirmation le dise. La conversation reste désormais
        // en place, signalée comme bloquée dans la liste ([Conversation.blocked]), et l'utilisateur
        // la retrouve intacte au déblocage.
        when {
            blocked == conversation.addresses.size -> Unit
            blocked > 0 -> _events.trySend(
                Event.BlockPartial(blocked = blocked, total = conversation.addresses.size),
            )
            else -> _events.trySend(Event.BlockFailed)
        }
    }

    /**
     * v1.11.0 — déplace la conversation dans le coffre depuis la liste
     * principale. Délègue à [ToggleConversationStateUseCase.requestMoveToVault]
     * qui check `AppLockState` (refuse PanicDecoy + Locked). Émet un [Event] de
     * résultat pour que l'UI affiche le snackbar de confirmation ou d'erreur.
     *
     * v1.27.2 (audit externe 2026-08-04 #3) — le déplacement n'arme PLUS la
     * session coffre : l'ouverture du Coffre repasse par son second facteur.
     */
    fun moveConversationToVault(conversationId: Long) = viewModelScope.launch {
        val outcome = toggle.requestMoveToVault(conversationId, intoVault = true)
        _events.trySend(
            when (outcome) {
                is Outcome.Success -> Event.MovedToVault(count = 1)
                is Outcome.Failure -> Event.MoveToVaultFailed(count = 1)
            },
        )
    }

    /**
     * v1.13.0 — entre en mode sélection multiple sur un long-press d'item, OU
     * toggle l'appartenance d'un item dans la sélection si on est déjà en mode
     * sélection. Pas d'effet si `id` n'existe plus (la sélection effective est
     * filtrée dans le `combine` à chaque émission).
     */
    fun toggleSelection(id: Long) {
        selectedIds.update { current ->
            if (current.contains(id)) current - id else current + id
        }
    }

    /**
     * v1.13.0 — sort du mode sélection (TopAppBar `navigationIcon = X`,
     * `onBack`, sortie vers `VaultScreen`, etc.). Idempotent.
     */
    fun clearSelection() {
        selectedIds.update { emptySet() }
    }

    /**
     * 2026-12-18 (courriel du 2026-12-17) — **coche toutes les conversations que l'écran montre** : la liste ou les
     * Archives, recherche comprise. Une conversation masquée par la recherche n'est pas cochée, comme les actions
     * groupées n'agissent que sur ce que l'écran montre coché ([prendreSelectionVisible]). Rien en session leurre, où
     * la sélection n'existe pas.
     */
    fun selectAll() {
        if (appLock.state.value is AppLockManager.LockState.PanicDecoy) return
        selectedIds.value = state.value.conversations.mapTo(HashSet()) { it.id }
    }

    /**
     * v1.13.0 — action "Déplacer les N conv sélectionnées vers le coffre".
     * Boucle séquentielle (pas batch transactionnel — Room WAL absorbe et la
     * défense PanicDecoy est ré-évaluée à chaque appel). Émet un seul
     * [Event.MovedToVault] avec le count effectif (`success`) ; si TOUTES les
     * conv échouent (e.g. décoy actif), émet `MoveToVaultFailed`. Mixed
     * outcome rare en pratique mais traité défensivement.
     */
    fun bulkMoveSelectedToVault() = viewModelScope.launch {
        // 2026-11-16 (v1.31.0) — la sélection VISIBLE, plus la brute : celle-ci gardait les conversations que la
        // recherche avait masquées depuis, et le Coffre les recevait sans que l'écran les montre cochées. Prise et
        // vidée d'un seul geste, AVANT l'appel : la sélection n'était vidée qu'après la transaction, et un second
        // appui pendant celle-ci déplaçait deux fois (relecture du 2026-11-16).
        val ids = prendreSelectionVisible()
        if (ids.isEmpty()) return@launch
        // v1.14.8 R8 — Wrap atomique Room transaction. Avant : boucle itérative N appels →
        // process-kill au milieu = état partiel non-récupérable. Maintenant : succès complet
        // ou rollback complet. Cf. [ConversationRepository.bulkMoveToVault].
        val outcome = toggle.requestBulkMoveToVault(ids = ids, intoVault = true)
        _events.trySend(
            when (outcome) {
                is Outcome.Success<Int> -> {
                    if (outcome.value > 0) Event.MovedToVault(count = outcome.value)
                    else Event.MoveToVaultFailed(count = ids.size)
                }
                is Outcome.Failure -> Event.MoveToVaultFailed(count = ids.size)
            }
        )
    }

    /**
     * 2026-11-16 (v1.31.0) — **prend la sélection et la vide, d'un seul geste**, puis n'en garde que les
     * conversations QUE L'ÉCRAN MONTRE (liste affichée, recherche comprise). Une action groupée n'agit que sur ce
     * que l'utilisateur voit coché.
     *
     * D'un seul geste parce que [state] se recalcule de façon asynchrone (`combine` + `flowOn`) : relue après un
     * simple `clearSelection()`, la sélection valait encore l'ancienne le temps d'une émission, et un second appui
     * rapide relançait la même action sur les mêmes conversations (relectures GPT, Gemini et Claude du 2026-11-16).
     * [limiteA] : la sélection telle que la fenêtre de confirmation l'a comptée ; ce qui s'y ajouterait depuis
     * (une conversation masquée par la recherche qui y revient) n'est pas pris. Rien en session leurre.
     */
    private fun prendreSelectionVisible(limiteA: Collection<Long>? = null): List<Long> {
        val prises = selectedIds.getAndUpdate { emptySet() }
        if (appLock.state.value is AppLockManager.LockState.PanicDecoy) return emptyList()
        val affichees = state.value.conversations.mapTo(HashSet()) { it.id }
        // 2026-11-27 — ni une conversation en cours de suppression groupée (cf. [bulkDeleteSelected]) : une seconde
        // action, quelle qu'elle soit, ne la reprend pas.
        return prises.filter {
            it in affichees && it !in enCoursDeSuppression && (limiteA == null || it in limiteA)
        }
    }

    /**
     * 2026-11-16 (v1.31.0) — le bilan d'une action groupée, sauf en session leurre : une suppression longue peut
     * finir après une réouverture par le code de panique, et son bilan dirait à l'agresseur ce qui vient d'être fait
     * (relecture Claude du 2026-11-16).
     */
    private fun emettreBilan(bilan: Event.Groupe) {
        if (appLock.state.value is AppLockManager.LockState.PanicDecoy) return
        _events.trySend(bilan)
    }

    /**
     * 2026-11-16 (v1.31.0, courriel du 2026-11-11) — archive la sélection depuis la liste, ou la désarchive depuis
     * les Archives. Une transaction : toutes ou aucune.
     */
    fun bulkArchiveSelected() = viewModelScope.launch {
        val ids = prendreSelectionVisible()
        if (ids.isEmpty()) return@launch
        archiverEtDireLeBilan(ids, archiver = vue != VueConversations.ARCHIVES)
    }

    /**
     * 2026-12-18 (courriel du 2026-12-17, point 7) — archive une conversation, ou la désarchive si elle l'est : le
     * glissement réglé sur « Archiver » et l'entrée de l'appui long. Même bilan qu'une action groupée d'une
     * conversation : la ligne quitte l'écran, le message dit pourquoi. L'appui long passait jusqu'ici par
     * `toggleArchived`, sans bilan, et une erreur de la base y restait sans prise. Rien en session leurre, où l'écran
     * ne propose ni l'un ni l'autre.
     */
    fun archiverUne(conversation: Conversation) = viewModelScope.launch {
        if (appLock.state.value is AppLockManager.LockState.PanicDecoy) return@launch
        archiverEtDireLeBilan(listOf(conversation.id), archiver = !conversation.archived)
    }

    /**
     * 2026-12-25 — marque lue une conversation qui a des non-lus, ou rend non lu son dernier message reçu : le
     * glissement réglé ainsi. La pastille de la ligne montre le résultat, sans autre message ; une conversation sans
     * aucun message reçu, elle, le dit. Rien en session leurre, comme [archiverUne].
     */
    fun basculerLu(conversation: Conversation) = viewModelScope.launch {
        if (appLock.state.value is AppLockManager.LockState.PanicDecoy) return@launch
        runCatchingCancellable {
            if (conversation.unreadCount > 0) {
                repo.markRead(conversation.id)
            } else if (!repo.markUnread(conversation.id)) {
                _events.trySend(Event.AucunRecuAMarquer)
            }
        }.onFailure { Timber.w(it, "marquage lu ou non lu en echec") }
    }

    /** Une transaction pour [ids] (toutes ou aucune), puis le bilan ; cf. [bulkArchiveSelected]. */
    private suspend fun archiverEtDireLeBilan(ids: List<Long>, archiver: Boolean) {
        val modifiees = runCatchingCancellable { toggle.setArchivedAll(ids, archived = archiver) }
            .onFailure { Timber.w(it, "archivage en echec") }
            .getOrNull()
        emettreBilan(
            if (modifiees == null || modifiees == 0) {
                Event.Groupe.ArchivageEchoue(archivees = archiver)
            } else {
                Event.Groupe.Archivees(nombre = modifiees, archivees = archiver)
            },
        )
    }

    /**
     * 2026-11-16 (v1.31.0, courriel du 2026-11-11) — supprime la sélection, après la confirmation de l'écran.
     * [confirmees] : les conversations que la fenêtre a comptées ; la suppression ne peut que s'y restreindre, jamais
     * s'étendre. Chaque conversation garde ses règles de conservation ([ToggleConversationStateUseCase.deleteAll]) ;
     * le bilan dit combien sont restées. `NonCancellable` : une suppression commencée va au bout même si l'écran se
     * ferme entre deux conversations, au lieu de s'arrêter au milieu de la sélection sans rien en dire.
     */
    fun bulkDeleteSelected(confirmees: Collection<Long>) = viewModelScope.launch {
        // 2026-11-27 (relecture Claude, jumeau du Coffre) — une conversation déjà en cours de suppression n'est pas
        // reprise (filtrée par [prendreSelectionVisible]) : ses lignes restent affichées jusqu'à leur effacement, et
        // les resélectionner relançait leur suppression, avec deux bilans au compte gonflé.
        val ids = prendreSelectionVisible(limiteA = confirmees)
        if (ids.isEmpty()) return@launch
        enCoursDeSuppression += ids
        val bilan = try {
            withContext(NonCancellable) { toggle.deleteAll(ids) }
        } finally {
            enCoursDeSuppression -= ids.toSet()
        }
        emettreBilan(
            if (bilan.conservees > 0) {
                Event.Groupe.SuppressionsConservees(nombre = bilan.conservees)
            } else {
                Event.Groupe.Supprimees(nombre = bilan.supprimees)
            },
        )
    }

    /** 2026-11-27 — les conversations en cours de suppression groupée, cf. [bulkDeleteSelected] ; thread principal. */
    private val enCoursDeSuppression = HashSet<Long>()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /**
     * v1.14.0 — Trigger "Je vais bien" : reset cooldown urgence + (optionnel)
     * SMS aux contacts safety. Délègue à [com.filestech.sms.domain.usecase.IAmOkUseCase].
     * Émet un [Event] selon outcome. Idempotent : si pas de trigger récent,
     * NothingToReset → pas d'event.
     */
    fun triggerIAmOk() = viewModelScope.launch {
        val result = iAmOk()
        val event = when (result) {
            is com.filestech.sms.domain.usecase.IAmOkUseCase.Result.ResetAndSmsSent ->
                Event.IAmOkDoneWithSms(sent = result.sent, failed = result.failed)
            is com.filestech.sms.domain.usecase.IAmOkUseCase.Result.ResetWithoutSms ->
                Event.IAmOkDoneNoSms
            is com.filestech.sms.domain.usecase.IAmOkUseCase.Result.NothingToReset -> null
            is com.filestech.sms.domain.usecase.IAmOkUseCase.Result.PanicSuppressed -> null
        }
        if (event != null) _events.trySend(event)
    }

    /**
     * v1.13.0 — le count permet à l'UI d'afficher le bon snackbar
     * ("N déplacées" au pluriel) sans dupliquer les events. count = 1 pour
     * un mouvement single (long-press → menu), count = N pour la sélection
     * multiple.
     */
    sealed interface Event {
        data class MovedToVault(val count: Int) : Event
        data class MoveToVaultFailed(val count: Int) : Event

        /**
         * v1.28.9 — les échecs qui s'affichent en rouge, sous UNE seule branche de l'écran : sa
         * complexité est au seuil de detekt. Le texte de chacun est choisi hors de l'écran, à partir
         * de chaînes résolues à la composition (audit H16).
         */
        sealed interface Erreur : Event

        /** v1.25.3 (audit H16) — aucun numéro n'a pu être bloqué ; la conversation est conservée. */
        data object BlockFailed : Erreur

        /** v1.25.3 (audit SEC3) — blocage partiel ; la conversation est conservée volontairement. */
        data class BlockPartial(val blocked: Int, val total: Int) : Event

        /**
         * v1.28.9 (septième note d'Andrew, point 5) — la suppression n'a pas eu lieu. [copieSysteme] :
         * la copie d'une conversation du coffre résiste dans la messagerie du téléphone ; sinon, un
         * élément local n'a pas pu être supprimé ou l'état de la conversation n'a pas pu être lu.
         */
        data class DeleteKept(val copieSysteme: Boolean) : Erreur

        /** 2026-12-25 — « marquer comme non lu » sur une conversation qui n'a aucun message reçu. */
        data object AucunRecuAMarquer : Erreur

        /**
         * 2026-11-16 (v1.31.0) — le bilan d'une action groupée. Une seule branche dans l'écran, au seuil de
         * complexité de detekt : le texte est choisi par [texteDuBilan].
         */
        sealed interface Groupe : Event {
            data class Archivees(val nombre: Int, val archivees: Boolean) : Groupe

            /** [archivees] : le geste tenté — archiver, ou rendre à la liste depuis les Archives. */
            data class ArchivageEchoue(val archivees: Boolean) : Groupe
            data class Supprimees(val nombre: Int) : Groupe

            /** Au moins une conversation de la sélection est restée, cf. [Event.DeleteKept]. */
            data class SuppressionsConservees(val nombre: Int) : Groupe
        }

        /** v1.14.0 — Reset cooldown + SMS "Je vais bien" envoyé. */
        data class IAmOkDoneWithSms(val sent: Int, val failed: Int) : Event
        /** v1.14.0 — Reset cooldown effectué, pas de SMS (opt-in OFF). */
        data object IAmOkDoneNoSms : Event
    }

    companion object {
        /**
         * v1.14.0 — Fenêtre d'affichage du chip "Je vais bien" sur
         * [com.filestech.sms.ui.screens.conversations.ConversationsScreen].
         * 30 minutes post-trigger : assez long pour que l'user constate
         * que c'était une fausse alerte et envoie une rassurance.
         */
        const val I_AM_OK_WINDOW_MS: Long = 30L * 60L * 1000L
    }
}
