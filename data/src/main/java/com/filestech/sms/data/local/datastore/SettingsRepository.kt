package com.filestech.sms.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.filestech.sms.di.ApplicationScope
import com.filestech.sms.domain.model.ReactionFormat
import com.filestech.sms.domain.settings.AdvancedSettings
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.AppSettingsSource
import com.filestech.sms.domain.settings.Appearance
import com.filestech.sms.domain.settings.AutoLockDelay
import com.filestech.sms.domain.settings.BackupSettings
import com.filestech.sms.domain.settings.BlockingSettings
import com.filestech.sms.domain.settings.ConversationSettings
import com.filestech.sms.domain.settings.EmergencyCallBehavior
import com.filestech.sms.domain.settings.ListDensity
import com.filestech.sms.domain.settings.LockMode
import com.filestech.sms.domain.settings.MmsImageQuality
import com.filestech.sms.domain.settings.NotificationSettings
import com.filestech.sms.domain.settings.NotificationStyle
import com.filestech.sms.domain.settings.PreviewMode
import com.filestech.sms.domain.settings.ReponsesRapides
import com.filestech.sms.domain.settings.SecuritySettings
import com.filestech.sms.domain.settings.SendingSettings
import com.filestech.sms.domain.settings.SortMode
import com.filestech.sms.domain.settings.SwipeAction
import com.filestech.sms.domain.settings.TextScale
import com.filestech.sms.domain.settings.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "sms_tech_settings")

/**
 * v1.26.1 (audit H14) — nombre de reprises sur une lecture DataStore en échec avant d'abandonner
 * l'émission. Trois : assez pour absorber une erreur d'E/S transitoire, assez peu pour ne pas
 * boucler indéfiniment sur un fichier réellement corrompu.
 */
private const val SETTINGS_READ_RETRIES = 3L

@Singleton
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val appScope: CoroutineScope,
) : AppSettingsSource {

    /**
     * v1.28.8 — le constructeur de l'application : le magasin unique du processus, comme avant.
     *
     * Le constructeur principal reçoit le [DataStore] pour que chaque test JVM ait le sien. Le
     * délégué `preferencesDataStore` garde la PREMIÈRE instance de la JVM, sur le fichier du premier
     * `Context` vu : sous Robolectric, tous les tests partageaient ce fichier, et sous Windows une
     * lecture en vol d'un test faisait échouer le remplacement du fichier par l'écriture d'un autre
     * (« Unable to rename »). Sur Android, un processus n'a qu'un `Context` d'application : rien ne
     * change.
     */
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @ApplicationScope appScope: CoroutineScope,
    ) : this(context.dataStore, appScope)

    /**
     * v1.26.1 (audit H14) — le flux SURVIT à une lecture qui échoue.
     *
     * `preferencesDataStore` n'a pas de `corruptionHandler` : une corruption fait lever
     * `dataStore.data` à CHAQUE lecture. Sans ce `retry`/`catch`, la coroutine de partage de
     * [state] mourait, le `StateFlow` restait figé sur `AppSettings()` — tous les réglages à leur
     * valeur par défaut — DÉFINITIVEMENT et en silence. Conséquences observées à la lecture :
     * `SafetyCallWorker` voyait `enabled = false` et le deadman ne se déclenchait plus jamais,
     * alors que l'utilisateur le croyait armé ; et les aperçus de notification réapparaissaient
     * chez quelqu'un qui les avait désactivés.
     *
     * On réessaie trois fois (une corruption transitoire d'E/S se résorbe), puis on cesse
     * d'émettre plutôt que de servir des défauts : le repli est ainsi « pas de nouvelle valeur »
     * et non « valeurs par défaut », ce qui laisse le dernier instantané VALIDE en place.
     */
    override val flow: Flow<AppSettings> = dataStore.data
        .retry(SETTINGS_READ_RETRIES) { t ->
            Timber.w(t, "SettingsRepository: DataStore read failed — retrying")
            true
        }
        .catch { t -> Timber.e(t, "SettingsRepository: DataStore unreadable — keeping last snapshot") }
        .map { prefs -> prefs.toAppSettings() }

    /**
     * v1.27.2 — `true` dès que [_state] a reçu au moins une valeur VENUE DU STOCKAGE.
     *
     * Écrit **après** la publication dans [_state] et lu **avant** [_state] : les deux champs
     * étant volatils (`MutableStateFlow.value` l'est par construction), quiconque observe
     * `hydrated == true` voit forcément l'instantané qui l'a précédé. L'inverse — annoncer puis
     * publier — aurait laissé une fenêtre où l'on affirme « hydraté » en servant encore les
     * défauts, ce qui est exactement le défaut qu'on ferme ici.
     */
    @Volatile
    private var hydrated: Boolean = false

    private val _state = MutableStateFlow(AppSettings())

    /**
     * v1.6.1 (audit PERF-01 / PERF-11) — snapshot chaud partagé via [StateFlow]. Tous
     * les call sites qui n'ont besoin que de la valeur courante des settings (notif
     * incoming, dispatch SMS, worker auto-purge) devraient lire `state.value` au lieu
     * de `flow.first()` qui ouvre/lit/ferme le fichier DataStore à chaque appel
     * (~5-10 ms × N call sites).
     *
     * Collecte unique lancée dans [appScope] (`@Singleton` scoped à l'app), équivalente au
     * `stateIn(..., SharingStarted.Eagerly, ...)` d'origine. La collecte est explicite ici pour
     * une seule raison : pouvoir lever [hydrated] APRÈS la publication (cf. ci-dessus), ce que
     * `stateIn` ne permet pas — un `onEach` en amont l'aurait levé AVANT.
     *
     * ⚠️ La valeur initiale reste `AppSettings()`, donc les DÉFAUTS. Lire `state.value` sur un
     * processus démarré à froid ne rend pas les réglages de l'utilisateur : utiliser
     * [hydratedOrNull] sur tout chemin réveillé par le système.
     */
    override val state: StateFlow<AppSettings> = _state.asStateFlow()

    /**
     * v1.27.2 (relecture Codex 2026-08-05, finding 2) — **barrière d'hydratation unique**.
     *
     * `true` = la collecte ci-dessous a publié au moins un instantané dans [_state] ;
     * `false` = le flux s'est terminé sans jamais émettre (fichier illisible après ses reprises).
     *
     * Elle existe pour que [hydratedOrNull] n'ait plus sa propre lecture indépendante. Avec deux
     * lectures concurrentes, l'appelant obtenait le bon instantané pendant que [_state] servait
     * encore les défauts à tout lecteur synchrone — au premier rang duquel
     * [com.filestech.sms.data.sms.PhoneNumberWireFormatter], appelé quelques instructions plus
     * loin sur le MÊME envoi. Un Safety call parti d'un processus froid pouvait ainsi résoudre la
     * bonne SIM et perdre l'indicatif pays choisi, donc composer un numéro étranger.
     *
     * Le contrat est désormais : après le retour de [hydratedOrNull], [state] connaît la même
     * valeur. Aucun consommateur synchrone ne peut plus voir de défauts derrière une lecture
     * hydratée réussie.
     */
    private val firstHydration = CompletableDeferred<Boolean>()

    init {
        val job = appScope.launch {
            flow.collect { snapshot ->
                _state.value = snapshot
                hydrated = true
                firstHydration.complete(true)
            }
        }
        // Débloque les attentes même si la collecte se termine sans avoir rien émis — fichier
        // illisible, portée annulée, ou coroutine annulée avant d'avoir démarré. Sans ce filet,
        // `hydratedOrNull()` resterait suspendu POUR TOUJOURS sur le chemin d'un SMS entrant.
        // `complete` est idempotent : après une hydratation réussie, cet appel est sans effet.
        job.invokeOnCompletion { firstHydration.complete(false) }
    }

    /**
     * v1.27.2 — cf. [AppSettingsSource.hydratedOrNull].
     *
     * Chemin chaud : aucun I/O, une lecture volatile et une lecture de `StateFlow`.
     * Chemin froid : on **attend la collecte partagée**, on ne lance pas la sienne.
     *
     * C'est le correctif du finding 2 de la relecture du 2026-08-05. La version précédente
     * appelait `flow.first()` de son côté : elle rendait le bon instantané, mais [_state] pouvait
     * encore servir les défauts à un lecteur synchrone exécuté juste après, sur le même envoi.
     * Attendre la barrière garantit que [state] est à jour **avant** le retour, ce qui répare du
     * même coup tous les consommateurs non convertis et non convertissables — au premier rang
     * [com.filestech.sms.data.sms.PhoneNumberWireFormatter], qui n'est pas suspendable.
     *
     * Effet de bord bienvenu : une seule lecture DataStore au lieu de deux sur un processus froid.
     *
     * `null` = le flux s'est terminé sans jamais émettre. `flow` absorbe déjà les erreurs
     * ([SETTINGS_READ_RETRIES] reprises puis `catch`), donc ce cas signifie « fichier durablement
     * illisible ». On rend `null` plutôt que `AppSettings()` : servir des défauts silencieux est
     * précisément ce qu'on cherche à empêcher.
     *
     * Ne peut pas se suspendre indéfiniment : la barrière est complétée soit par la première
     * émission, soit par la fin de la coroutine de collecte (`invokeOnCompletion`).
     * `CancellationException` traverse `await()` sans être avalée — une annulation n'est pas un
     * échec de lecture.
     */
    override suspend fun hydratedOrNull(): AppSettings? {
        if (hydrated) return _state.value
        return if (firstHydration.await()) _state.value else null
    }

    /**
     * v1.28.12 — ramène UNE FOIS le format de réaction au défaut déclaré par la v1.14.4.
     *
     * [langueDeLApp] est le code à deux lettres de la langue RÉSOLUE de l'application — celle
     * dans laquelle ses écrans s'affichent. Passé en paramètre plutôt que lu ici : `:data` n'a
     * pas à connaître les `Configuration` d'Android, et un test doit pouvoir dire « fr » ou
     * « de » sans monter un `Context`.
     *
     * Rend `true` si la valeur a changé. Ne fait rien sur une installation déjà migrée : c'est
     * ce qui permet à l'utilisateur de RECHOISIR la forme française ensuite sans qu'on la lui
     * reprenne au redémarrage suivant. Le drapeau est posé dans tous les cas, y compris sur une
     * installation neuve qui n'a rien à migrer.
     *
     * Tout tient dans un seul `edit` : lire puis écrire en deux temps laisserait une fenêtre où
     * un réglage enregistré entre les deux serait perdu.
     *
     * Voir [com.filestech.sms.domain.settings.AdvancedSettings.reactionFormatMigreV12812] pour
     * le pourquoi, et pour ce que cette migration coûte.
     */
    suspend fun migrerFormatDeReaction(langueDeLApp: String): Boolean {
        var change = false
        dataStore.edit { prefs ->
            if (prefs[K.reactionFormatMigreV12812] == true) return@edit
            prefs[K.reactionFormatMigreV12812] = true
            // ⚠️ L'EXCEPTION FRANÇAISE, et c'est elle qui rend cette migration honnête.
            //
            // Rien sur le disque ne distingue « a choisi la forme française » de « en a hérité ».
            // Mais la LANGUE de l'application dit pour qui ce choix est juste : quelqu'un dont
            // l'application est en français écrit très probablement à des correspondants qui
            // LISENT le français, et pour eux « Réagi par ❤️ à votre message » se lit, là où le
            // format tapback est du texte anglais.
            //
            // Le préjudice réel vise donc l'utilisateur allemand, italien, espagnol ou anglais
            // dont les réactions partent en français sans qu'il sache pourquoi. C'est lui, et lui
            // seul, que l'on corrige — on n'écrase le choix de personne d'autre.
            //
            // Le drapeau est posé quand même : one-shot veut dire une fois. Une migration qui
            // continuerait de guetter un changement de langue serait imprévisible, et le réglage
            // reste à deux tapes de toute façon.
            if (langueDeLApp == "fr") return@edit
            if (prefs[K.reactionFormat] == ReactionFormat.READABLE_FR.name) {
                prefs[K.reactionFormat] = ReactionFormat.EMOJI_WITH_QUOTE.name
                change = true
            }
        }
        return change
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toAppSettings()
            val next = transform(current)
            prefs.write(next)
        }
    }

    private fun Preferences.toAppSettings(): AppSettings {
        val p = this
        return AppSettings(
            appearance = Appearance(
                themeMode = enumOr(p, K.themeMode, ThemeMode.SYSTEM, ThemeMode::valueOf),
                dynamicColors = p[K.dynamicColors] ?: true,
                customAccentArgb = p[K.customAccentArgb],
                textScale = enumOr(p, K.textScale, TextScale.MEDIUM, TextScale::valueOf),
                density = enumOr(p, K.density, ListDensity.STANDARD, ListDensity::valueOf),
                amoledTrueBlack = p[K.amoled] ?: false,
                showMessageDate = p[K.showMessageDate] ?: false,
                defaultBubbleColorArgb = p[K.defaultBubbleColor],
            ),
            conversations = ConversationSettings(
                sortMode = enumOr(p, K.sortMode, SortMode.DATE, SortMode::valueOf),
                previewLines = p[K.previewLines] ?: 1,
                showAvatars = p[K.showAvatars] ?: true,
                signature = p[K.signature],
                swipeTowardEnd = enumOr(p, K.swipeTowardEnd, SwipeAction.DELETE, SwipeAction::valueOf),
                swipeTowardStart = enumOr(p, K.swipeTowardStart, SwipeAction.REPLY, SwipeAction::valueOf),
            ),
            sending = SendingSettings(
                confirmBeforeBroadcast = p[K.confirmBroadcast] ?: true,
                convertToMmsAfterSegments = p[K.convertMmsAfter] ?: 3,
                mmsImageQuality = enumOr(p, K.mmsQuality, MmsImageQuality.BALANCED, MmsImageQuality::valueOf),
                deliveryReports = p[K.deliveryReports] ?: false,
                undoSend = p[K.undoSend] ?: false,
                quickReplies = p[K.quickReplies]?.let(ReponsesRapides::decoder),
                defaultSubId = p[K.defaultSubId],
                userMsisdn = p[K.userMsisdn],
                groupMms = p[K.groupMms] ?: false,
                sendReactionsToRecipient = p[K.sendReactionsToRecipient] ?: true,
                reactionConfirmDismissed = p[K.reactionConfirmDismissed] ?: false,
                reactionEmojiOnly = p[K.reactionEmojiOnly] ?: false,
                // v1.8.0 (bug 5 fix) — migration douce. Si la nouvelle clé existe,
                // on l'utilise. Sinon (user qui upgrade depuis v1.7.x) :
                //  - reactionEmojiOnly=true → EMOJI_ONLY (préserve son choix)
                //  - reactionEmojiOnly=false → TAPBACK_EN (préserve l'ancien défaut
                //    "Reacted X to «…»" — l'user avait peut-être beaucoup de contacts
                //    iPhone et compte sur le parsing Tapback)
                //  - aucune clé présente (fresh install) → le défaut déclaré par AppSettings
                //
                // ⚠️ v1.28.12 — cette branche rendait `READABLE_FR`, et c'est le chemin
                // RÉELLEMENT emprunté : `toAppSettings()` passe chaque champ explicitement,
                // donc le défaut écrit sur la data-class n'est jamais atteint. La v1.14.4
                // avait changé ce défaut en `EMOJI_WITH_QUOTE` à la demande de l'utilisateur
                // — sur la déclaration seulement. Le changement n'a donc pris effet sur
                // AUCUNE installation, et toute installation neuve envoyait des réactions
                // en FRANÇAIS : « Réagi par ❤️ à votre message : «Wie geht's?» » à un
                // destinataire allemand. Collant, en outre : `update{}` réécrit toutes les
                // clés, donc au premier réglage modifié la valeur se gravait sur le disque.
                //
                // Relevé par un audit de contenu le 2026-09-17. Les installations qui
                // viennent de la v1.7.x portent `reactionEmojiOnly` et prennent les deux
                // branches au-dessus : seules les installations NEUVES changent, ce qui est
                // exactement ce que la v1.14.4 voulait.
                reactionFormat = p[K.reactionFormat]?.let {
                    runCatching { ReactionFormat.valueOf(it) }.getOrNull()
                } ?: when {
                    p[K.reactionEmojiOnly] == true -> ReactionFormat.EMOJI_ONLY
                    p[K.reactionEmojiOnly] == false -> ReactionFormat.TAPBACK_EN
                    else -> SendingSettings().reactionFormat
                },
                senderDisplayName = p[K.senderDisplayName]?.takeIf { it.isNotBlank() },
                defaultRegionIso = p[K.defaultRegion]?.takeIf { it.isNotBlank() },
            ),
            notifications = NotificationSettings(
                enabled = p[K.notifEnabled] ?: true,
                // « Bannière seule », retiré le 2026-12-24, ne sonnait pas : le laisser retomber sur la valeur par
                // défaut ferait sonner le téléphone de qui l'avait choisi.
                style = if (p[K.notifStyle] == K.STYLE_BANNIERE_SEULE) {
                    NotificationStyle.SILENT
                } else {
                    enumOr(p, K.notifStyle, NotificationStyle.HEADS_UP, NotificationStyle::valueOf)
                },
                previewMode = enumOr(p, K.notifPreview, PreviewMode.ALWAYS, PreviewMode::valueOf),
                inlineReply = p[K.inlineReply] ?: true,
                deleteAction = p[K.notifDelete] ?: false,
            ),
            security = SecuritySettings(
                lockMode = enumOr(p, K.lockMode, LockMode.OFF, LockMode::valueOf),
                autoLockDelay = enumOr(p, K.autoLockDelay, AutoLockDelay.ONE_MINUTE, AutoLockDelay::valueOf),
                flagSecure = p[K.flagSecure] ?: true,
                lockVaultOnLeave = p[K.lockVault] ?: true,
                vaultUnreadDot = p[K.vaultUnreadDot] ?: false,
                panicCodeEnabled = p[K.panicCode] ?: false,
                autoDeleteOlderThanDays = p[K.autoDeleteDays],
                lastAutoPurgeAt = p[K.lastAutoPurgeAt],
                vaultPurgeFailedOnce = p[K.vaultPurgeFailedOnce] ?: false,
                safetyCall = com.filestech.sms.domain.safetycall.SafetyCallConfig(
                    enabled = p[K.safetyCallEnabled] ?: false,
                    timeoutMs = p[K.safetyCallTimeoutMs]
                        ?: com.filestech.sms.domain.safetycall.SafetyCallConfig.TIMEOUT_48H_MS,
                    lastActivityAt = p[K.safetyCallLastActivityAt] ?: 0L,
                    // v1.10.0 SEC-11 — défaut 0L si absent (config v1.9.0
                    // héritée) → isExpired retournera false jusqu'au premier
                    // reset (cf. KDoc SafetyCallConfig.monotonicLastActivityAt).
                    monotonicLastActivityAt = p[K.safetyCallMonotonicLastActivityAt] ?: 0L,
                    // v1.27.2 — absent d'une config antérieure ⇒ `0L`, soit exactement le
                    // comportement précédent jusqu'au premier jalon du worker. Pas de saut.
                    monotonicAccumulatedMs = p[K.safetyCallMonotonicAccumulatedMs] ?: 0L,
                    // v1.27.2 — sequence de relances. Absents d'une config anterieure => 0,
                    // c'est-a-dire « jamais declenche » : le comportement d'avant, sans saut.
                    triggeredAt = p[K.safetyCallTriggeredAt] ?: 0L,
                    messagesSent = p[K.safetyCallMessagesSent] ?: 0,
                    claimedAt = p[K.safetyCallClaimedAt] ?: 0L,
                    claimId = p[K.safetyCallClaimId] ?: 0L,
                    generation = p[K.safetyCallGeneration] ?: 0L,
                    contacts = SafetyCallContactCodec.decode(p[K.safetyCallContactsJson]),
                    // v1.27.3 — absent d'une config anterieure => liste vide, c'est-a-dire
                    // « aucun declenchement connu ». Les cycles anterieurs a cette version ne
                    // seront donc pas dans l'historique : ils n'ont jamais ete archives.
                    history = SafetyCallHistoryCodec.decode(p[K.safetyCallHistory]),
                    template = enumOr(
                        p,
                        K.safetyCallTemplate,
                        com.filestech.sms.domain.safetycall.SafetyCallTemplate.CHECK_IN,
                        com.filestech.sms.domain.safetycall.SafetyCallTemplate::valueOf,
                    ),
                    customMessage = p[K.safetyCallCustomMessage].orEmpty(),
                ),
                // v1.10.0 — Mode urgence.
                emergency = com.filestech.sms.domain.emergency.EmergencyConfig(
                    enabled = p[K.emergencyEnabled] ?: false,
                    template = enumOr(
                        p,
                        K.emergencyTemplate,
                        com.filestech.sms.domain.emergency.EmergencyTemplate.NEED_HELP,
                        com.filestech.sms.domain.emergency.EmergencyTemplate::valueOf,
                    ),
                    includeLocation = p[K.emergencyIncludeLocation] ?: true,
                    lastTriggeredAt = p[K.emergencyLastTriggeredAt] ?: 0L,
                    monotonicLastTriggeredAt = p[K.emergencyMonotonicLastTriggeredAt] ?: 0L,
                ),
                // v1.11.0 — Sujet 3 anti-smishing. Défaut `true` (opt-in
                // sécurité, désactivable par l'user dans Settings).
                smishingDetectionEnabled = p[K.smishingDetectionEnabled] ?: true,
                // v1.12.0 — raccourci urgence. Défaut false (opt-in strict).
                emergencyShortcutEnabled = p[K.emergencyShortcutEnabled] ?: false,
                emergencyCallPoliceEnabled = p[K.emergencyCallPoliceEnabled] ?: false,
                // v1.13.0 — PIN distinct coffre. Défaut false (opt-in strict).
                vaultPinEnabled = p[K.vaultPinEnabled] ?: false,
                // v1.14.0 — comportement boutons 112/17. Défaut DIALER_ONLY
                // (zero-risk pocket-dial, behavior v1.12 préservé).
                emergencyCallBehavior = p[K.emergencyCallBehavior]
                    ?.let { runCatching { com.filestech.sms.domain.settings.EmergencyCallBehavior.valueOf(it) }.getOrNull() }
                    ?: com.filestech.sms.domain.settings.EmergencyCallBehavior.DIALER_ONLY,
                // v1.14.0 — SMS "Je vais bien" sur kill-switch. Default true.
                sendIAmOkSmsOnReset = p[K.sendIAmOkSmsOnReset] ?: true,
            ),
            blocking = BlockingSettings(
                blockUnknown = p[K.blockUnknown] ?: false,
            ),
            backup = BackupSettings(
                encrypt = p[K.backupEncrypt] ?: true,
            ),
            advanced = AdvancedSettings(
                lastSyncedSmsId = p[K.lastSyncedSmsId] ?: 0L,
                mmsImportCompleted = p[K.mmsImportCompleted] ?: false,
                splashShown = p[K.splashShown] ?: false,
                keepAliveService = p[K.keepAliveService] ?: false,
                unreadResetV180 = p[K.unreadResetV180] ?: false,
                dedupSameNumberV1230 = p[K.dedupSameNumberV1230] ?: false,
                attachmentsMovedToFilesDirV147 = p[K.attachmentsMovedToFilesDirV147] ?: false,
                startupDbMigrationsDone = p[K.startupDbMigrationsDone] ?: false,
                staleConversationPreviewsRepairedV1240 = p[K.staleConversationPreviewsRepairedV1240] ?: false,
                reactionFormatMigreV12812 = p[K.reactionFormatMigreV12812] ?: false,
                identityDedupRepairedV1272 = p[K.identityDedupRepairedV1272] ?: false,
                emptyConversationsPurgedV1272 = p[K.emptyConversationsPurgedV1272] ?: false,
                emptyConversationsPurgedV2 = p[K.emptyConversationsPurgedV2] ?: false,
                mediaPreviewFileNamesRemovedV1350 = p[K.mediaPreviewFileNamesRemovedV1350] ?: false,
                groupThreadsRegroupedV1300 = p[K.groupThreadsRegroupedV1300] ?: false,
                lastSyncedMmsId = p[K.lastSyncedMmsId] ?: -1L,
                copieMmsRecusDepuis = p[K.copieMmsRecusDepuis] ?: 0L,
                mmsNonTermines = p[K.mmsNonTermines] ?: emptySet(),
                copiesMmsAVerifier = p[K.copiesMmsAVerifier] ?: emptySet(),
                arriveesNotifieesJusqua = p[K.arriveesNotifieesJusqua] ?: -1L,
            ),
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(s: AppSettings) {
        this[K.themeMode] = s.appearance.themeMode.name
        this[K.dynamicColors] = s.appearance.dynamicColors
        s.appearance.customAccentArgb?.let { this[K.customAccentArgb] = it } ?: remove(K.customAccentArgb)
        this[K.textScale] = s.appearance.textScale.name
        this[K.density] = s.appearance.density.name
        this[K.amoled] = s.appearance.amoledTrueBlack
        this[K.showMessageDate] = s.appearance.showMessageDate
        s.appearance.defaultBubbleColorArgb?.let { this[K.defaultBubbleColor] = it } ?: remove(K.defaultBubbleColor)

        // v1.28.12 — `locale.languageTag` et `locale.firstDayOfWeek` retirés : persistés,
        // relus, jamais consultés. Un `.smsbk` ne les a jamais portées.
        //
        // v1.28.12 ter (audit S9) — et leurs clés sont maintenant EFFACÉES, pas seulement
        // ignorées. Cf. [K.CLES_RETIREES] : sur les installations existantes elles restaient
        // écrites, et `PanicService.nukeEverything` réécrit les réglages par-dessus au lieu de
        // vider le magasin — « supprimer toutes mes données » les laissait donc sur le disque,
        // dont le tag de langue choisi par l'utilisateur. Une purge qui se dit complète doit
        // l'être aussi pour ce qu'une version précédente a écrit.
        for (morte in K.CLES_RETIREES) this -= morte
        this[K.sortMode] = s.conversations.sortMode.name
        this[K.previewLines] = s.conversations.previewLines
        this[K.showAvatars] = s.conversations.showAvatars
        s.conversations.signature?.let { this[K.signature] = it } ?: remove(K.signature)
        this[K.swipeTowardEnd] = s.conversations.swipeTowardEnd.name
        this[K.swipeTowardStart] = s.conversations.swipeTowardStart.name

        this[K.confirmBroadcast] = s.sending.confirmBeforeBroadcast
        this[K.convertMmsAfter] = s.sending.convertToMmsAfterSegments
        this[K.mmsQuality] = s.sending.mmsImageQuality.name
        this[K.deliveryReports] = s.sending.deliveryReports
        this[K.undoSend] = s.sending.undoSend
        s.sending.quickReplies?.let { this[K.quickReplies] = ReponsesRapides.encoder(it) } ?: remove(K.quickReplies)
        s.sending.defaultSubId?.let { this[K.defaultSubId] = it } ?: remove(K.defaultSubId)
        s.sending.userMsisdn?.takeIf { it.isNotBlank() }?.let { this[K.userMsisdn] = it } ?: remove(K.userMsisdn)
        this[K.groupMms] = s.sending.groupMms
        this[K.sendReactionsToRecipient] = s.sending.sendReactionsToRecipient
        this[K.reactionConfirmDismissed] = s.sending.reactionConfirmDismissed
        this[K.reactionEmojiOnly] = s.sending.reactionEmojiOnly
        // v1.8.0 (bug 5 fix) — persiste le nouveau format. La clé legacy
        // `reactionEmojiOnly` continue à être écrite au-dessus pour ne pas
        // casser un éventuel downgrade vers v1.7.x.
        this[K.reactionFormat] = s.sending.reactionFormat.name
        s.sending.senderDisplayName?.takeIf { it.isNotBlank() }?.let { this[K.senderDisplayName] = it }
            ?: remove(K.senderDisplayName)
        s.sending.defaultRegionIso?.takeIf { it.isNotBlank() }?.let { this[K.defaultRegion] = it }
            ?: remove(K.defaultRegion)

        this[K.notifEnabled] = s.notifications.enabled
        this[K.notifStyle] = s.notifications.style.name
        this[K.notifPreview] = s.notifications.previewMode.name
        this[K.inlineReply] = s.notifications.inlineReply
        this[K.notifDelete] = s.notifications.deleteAction

        this[K.lockMode] = s.security.lockMode.name
        this[K.autoLockDelay] = s.security.autoLockDelay.name
        this[K.flagSecure] = s.security.flagSecure
        this[K.lockVault] = s.security.lockVaultOnLeave
        this[K.vaultUnreadDot] = s.security.vaultUnreadDot
        this[K.panicCode] = s.security.panicCodeEnabled
        s.security.autoDeleteOlderThanDays?.let { this[K.autoDeleteDays] = it } ?: remove(K.autoDeleteDays)
        s.security.lastAutoPurgeAt?.let { this[K.lastAutoPurgeAt] = it } ?: remove(K.lastAutoPurgeAt)
        this[K.vaultPurgeFailedOnce] = s.security.vaultPurgeFailedOnce
        // v1.9.0 — Safety call. La config est éclatée en 5 clés flat (cf.
        // doc [SecuritySettings.safetyCall]). Seuls [contacts] passent par un
        // codec pipe-separated, le reste est trivialement scalaire.
        this[K.safetyCallEnabled] = s.security.safetyCall.enabled
        this[K.safetyCallTimeoutMs] = s.security.safetyCall.timeoutMs
        this[K.safetyCallLastActivityAt] = s.security.safetyCall.lastActivityAt
        this[K.safetyCallMonotonicLastActivityAt] = s.security.safetyCall.monotonicLastActivityAt
        this[K.safetyCallMonotonicAccumulatedMs] = s.security.safetyCall.monotonicAccumulatedMs
        this[K.safetyCallTriggeredAt] = s.security.safetyCall.triggeredAt
        this[K.safetyCallMessagesSent] = s.security.safetyCall.messagesSent
        this[K.safetyCallClaimedAt] = s.security.safetyCall.claimedAt
        this[K.safetyCallClaimId] = s.security.safetyCall.claimId
        this[K.safetyCallGeneration] = s.security.safetyCall.generation
        this[K.safetyCallContactsJson] = SafetyCallContactCodec.encode(s.security.safetyCall.contacts)
        this[K.safetyCallHistory] = SafetyCallHistoryCodec.encode(s.security.safetyCall.history)
        this[K.safetyCallTemplate] = s.security.safetyCall.template.name
        this[K.safetyCallCustomMessage] = s.security.safetyCall.customMessage
        // v1.10.0 — Mode urgence.
        this[K.emergencyEnabled] = s.security.emergency.enabled
        this[K.emergencyTemplate] = s.security.emergency.template.name
        this[K.emergencyIncludeLocation] = s.security.emergency.includeLocation
        this[K.emergencyLastTriggeredAt] = s.security.emergency.lastTriggeredAt
        this[K.emergencyMonotonicLastTriggeredAt] = s.security.emergency.monotonicLastTriggeredAt
        // v1.11.0 — Sujet 3 anti-smishing.
        this[K.smishingDetectionEnabled] = s.security.smishingDetectionEnabled
        // v1.12.0 — raccourci urgence.
        this[K.emergencyShortcutEnabled] = s.security.emergencyShortcutEnabled
        this[K.emergencyCallPoliceEnabled] = s.security.emergencyCallPoliceEnabled
        // v1.13.0 — PIN distinct coffre.
        this[K.vaultPinEnabled] = s.security.vaultPinEnabled
        // v1.14.0 — call behavior 112/17.
        this[K.emergencyCallBehavior] = s.security.emergencyCallBehavior.name
        // v1.14.0 — SMS "Je vais bien" opt-in.
        this[K.sendIAmOkSmsOnReset] = s.security.sendIAmOkSmsOnReset

        this[K.blockUnknown] = s.blocking.blockUnknown
        // v1.3.5 G6 + audit F3 — `blockShortCodes` retiré (champ fantôme, voir
        // [BlockingSettings]). On purge ACTIVEMENT la clé orpheline pour ne pas
        // laisser la valeur user persister à jamais sur disque sans consommateur.
        // Le `remove` est idempotent ; appelé à chaque write c'est négligeable.
        remove(K.blockShort)

        // v1.26.1 (audit F5) — `autoBackup`, `backupUri`, `backupKeep` et `backupFormat` ont été
        // retirés avec la sauvegarde automatique. On les EFFACE explicitement du magasin : les
        // valeurs persistées chez les utilisateurs existants deviendraient sinon des orphelines
        // silencieuses, et `backup.uri` en particulier conserverait une permission d'URI vers un
        // dossier de l'utilisateur sans que plus rien ne la justifie.
        remove(K.autoBackup)
        remove(K.backupUri)
        remove(K.backupKeep)
        remove(K.backupFormat)
        this[K.backupEncrypt] = s.backup.encrypt

        this[K.lastSyncedSmsId] = s.advanced.lastSyncedSmsId
        this[K.mmsImportCompleted] = s.advanced.mmsImportCompleted
        this[K.splashShown] = s.advanced.splashShown
        this[K.keepAliveService] = s.advanced.keepAliveService
        this[K.unreadResetV180] = s.advanced.unreadResetV180
        this[K.dedupSameNumberV1230] = s.advanced.dedupSameNumberV1230
        this[K.attachmentsMovedToFilesDirV147] = s.advanced.attachmentsMovedToFilesDirV147
        this[K.startupDbMigrationsDone] = s.advanced.startupDbMigrationsDone
        this[K.staleConversationPreviewsRepairedV1240] = s.advanced.staleConversationPreviewsRepairedV1240
        this[K.reactionFormatMigreV12812] = s.advanced.reactionFormatMigreV12812
        this[K.identityDedupRepairedV1272] = s.advanced.identityDedupRepairedV1272
        this[K.emptyConversationsPurgedV1272] = s.advanced.emptyConversationsPurgedV1272
        this[K.emptyConversationsPurgedV2] = s.advanced.emptyConversationsPurgedV2
        this[K.mediaPreviewFileNamesRemovedV1350] = s.advanced.mediaPreviewFileNamesRemovedV1350
        this[K.groupThreadsRegroupedV1300] = s.advanced.groupThreadsRegroupedV1300
        this[K.lastSyncedMmsId] = s.advanced.lastSyncedMmsId
        this[K.copieMmsRecusDepuis] = s.advanced.copieMmsRecusDepuis
        this[K.mmsNonTermines] = s.advanced.mmsNonTermines
        this[K.copiesMmsAVerifier] = s.advanced.copiesMmsAVerifier
        this[K.arriveesNotifieesJusqua] = s.advanced.arriveesNotifieesJusqua
    }

    private inline fun <reified E : Enum<E>> enumOr(p: Preferences, key: Preferences.Key<String>, def: E, valueOf: (String) -> E): E =
        p[key]?.let { runCatching { valueOf(it) }.getOrNull() } ?: def

    private object K {
        val themeMode = stringPreferencesKey("appearance.themeMode")
        val dynamicColors = booleanPreferencesKey("appearance.dynamic")
        val customAccentArgb = intPreferencesKey("appearance.customAccent")
        val textScale = stringPreferencesKey("appearance.textScale")
        val density = stringPreferencesKey("appearance.density")
        val amoled = booleanPreferencesKey("appearance.amoled")
        val showMessageDate = booleanPreferencesKey("appearance.messageDate")
        val defaultBubbleColor = intPreferencesKey("appearance.bubbleColor")

        /**
         * v1.28.12 (audit S9) — les clés d'une version PRÉCÉDENTE, effacées à chaque écriture.
         *
         * `locale.tag` et `locale.firstDay` ont été retirés avec les deux champs qu'ils
         * portaient. Ne PAS réutiliser ces noms : ils ont une sémantique morte. Et ne pas se
         * contenter de ne plus les lire — tant qu'ils sont sur le disque, ils survivent à
         * « supprimer toutes mes données », qui réécrit les réglages par-dessus plutôt que de
         * vider le magasin.
         *
         * Toute clé retirée à l'avenir se pose ICI, et nulle part ailleurs : c'est le seul
         * endroit qui garantit qu'elle finisse par disparaître des installations existantes.
         *
         * ⚠️ **Et cette phrase a été fausse dès le jour où elle a été écrite.**
         * `advanced.isDefault` avait été retirée quelques heures plus tôt, dans le même lot, et
         * elle n'a pas été posée ici : la correction S9 reproduisait donc le défaut qu'elle
         * fermait, sur la clé d'à côté. Relevé par DEUX relectures externes indépendantes le
         * 2026-09-17, et c'est le motif le plus fréquent de ce dépôt : une règle posée sur un
         * seul de deux jumeaux.
         */
        val CLES_RETIREES: List<androidx.datastore.preferences.core.Preferences.Key<*>> = listOf(
            stringPreferencesKey("locale.tag"),
            stringPreferencesKey("locale.firstDay"),
            booleanPreferencesKey("advanced.isDefault"),
        )

        val sortMode = stringPreferencesKey("conv.sort")
        val previewLines = intPreferencesKey("conv.previewLines")
        val showAvatars = booleanPreferencesKey("conv.avatars")
        val signature = stringPreferencesKey("conv.signature")
        val swipeTowardEnd = stringPreferencesKey("conv.swipe.end")
        val swipeTowardStart = stringPreferencesKey("conv.swipe.start")
        val confirmBroadcast = booleanPreferencesKey("send.confirmBroadcast")
        val convertMmsAfter = intPreferencesKey("send.convertMmsAfter")
        val mmsQuality = stringPreferencesKey("send.mmsQuality")
        val deliveryReports = booleanPreferencesKey("send.delivery")
        val undoSend = booleanPreferencesKey("send.undo")
        val quickReplies = stringPreferencesKey("send.quickReplies")
        val defaultSubId = intPreferencesKey("send.subId")
        val userMsisdn = stringPreferencesKey("send.userMsisdn")
        val groupMms = booleanPreferencesKey("send.groupMms")
        val sendReactionsToRecipient = booleanPreferencesKey("send.reactions.toRecipient")
        val reactionConfirmDismissed = booleanPreferencesKey("send.reactions.confirmDismissed")
        val reactionEmojiOnly = booleanPreferencesKey("send.reactions.emojiOnly")
        // v1.8.0 (bug 5 fix) — nouveau format avec 3 valeurs (READABLE_FR / TAPBACK_EN
        // / EMOJI_ONLY). La clé `reactionEmojiOnly` ci-dessus reste écrite pour la
        // rétro-compat v1.7.x si un downgrade se produit.
        val reactionFormat = stringPreferencesKey("send.reactions.format")
        // v1.8.1 — override personnel du nom inclus dans les SMS de réaction
        // sortants. `null` = résolution auto via `ContactsContract.Profile`.
        val senderDisplayName = stringPreferencesKey("send.senderDisplayName")
        // v1.21.0 — indicatif pays par défaut pour la conversion E.164 des numéros
        // nationaux à l'envoi. null/absent = Auto (pays de la SIM).
        val defaultRegion = stringPreferencesKey("send.defaultRegion")

        // v1.9.0 — Safety call (opt-in, désactivé par défaut). 6 clés flat
        // pour rester lisible/debugable, la liste des contacts est sérialisée
        // en format pipe-separated via SafetyCallContactCodec. Le suffixe
        // `Json` dans la clé est conservé pour rétro-compatibilité de stockage.
        val safetyCallEnabled = booleanPreferencesKey("security.safetyCall.enabled")
        val safetyCallTimeoutMs = longPreferencesKey("security.safetyCall.timeoutMs")
        val safetyCallLastActivityAt = longPreferencesKey("security.safetyCall.lastActivityAt")
        // v1.10.0 SEC-11 — snapshot monotonic du dernier reset, anti clock-forward.
        val safetyCallMonotonicLastActivityAt =
            longPreferencesKey("security.safetyCall.monotonicLastActivityAt")

        // v1.27.2 — temps monotone capitalisé, pour que le deadman survive aux redémarrages.
        val safetyCallMonotonicAccumulatedMs =
            longPreferencesKey("security.safetyCall.monotonicAccumulatedMs")

        // v1.27.2 — sequence de relances : instant du premier envoi reussi, et compteur de
        // messages deja partis. Cf. [SafetyCallConfig.triggeredAt].
        val safetyCallTriggeredAt = longPreferencesKey("security.safetyCall.triggeredAt")

        /** v1.27.2 — bail sur le créneau réservé. Voir [SafetyCallConfig.claimedAt]. */
        val safetyCallClaimedAt = longPreferencesKey("security.safetyCall.claimedAt")

        /** v1.27.2 (audit Codex, C-03) — proprietaire du creneau reserve. */
        val safetyCallClaimId = longPreferencesKey("security.safetyCall.claimId")

        /** v1.27.2 (audit Codex, C-04) — generation du cycle, incrementee a chaque reset. */
        val safetyCallGeneration = longPreferencesKey("security.safetyCall.generation")
        val safetyCallMessagesSent = intPreferencesKey("security.safetyCall.messagesSent")
        val safetyCallContactsJson = stringPreferencesKey("security.safetyCall.contactsJson")

        /** v1.27.3 — historique des declenchements, encode par [SafetyCallHistoryCodec]. */
        val safetyCallHistory = stringPreferencesKey("security.safetyCall.history")
        val safetyCallTemplate = stringPreferencesKey("security.safetyCall.template")
        val safetyCallCustomMessage = stringPreferencesKey("security.safetyCall.customMessage")
        // v1.10.0 — Mode urgence (réutilise les contacts Safety call).
        val emergencyEnabled = booleanPreferencesKey("security.emergency.enabled")
        val emergencyTemplate = stringPreferencesKey("security.emergency.template")
        val emergencyIncludeLocation = booleanPreferencesKey("security.emergency.includeLocation")
        val emergencyLastTriggeredAt = longPreferencesKey("security.emergency.lastTriggeredAt")
        // v1.10.0 audit S2 — snapshot monotonic du dernier trigger urgence.
        val emergencyMonotonicLastTriggeredAt =
            longPreferencesKey("security.emergency.monotonicLastTriggeredAt")
        // v1.11.0 — Sujet 3 anti-smishing.
        val smishingDetectionEnabled = booleanPreferencesKey("security.smishingDetectionEnabled")
        // v1.12.0 — raccourci urgence (notif persistante lock-screen).
        val emergencyShortcutEnabled = booleanPreferencesKey("security.emergencyShortcutEnabled")
        // v1.12.0 — bouton Appeler Police 17 (FR uniquement, opt-in).
        val emergencyCallPoliceEnabled = booleanPreferencesKey("security.emergencyCallPoliceEnabled")
        // v1.13.0 — PIN distinct coffre (second-factor opt-in).
        val vaultPinEnabled = booleanPreferencesKey("security.vaultPinEnabled")
        // v1.14.0 — comportement boutons 112/17 (DIALER_ONLY ou HOLD_3S_DIRECT_CALL).
        val emergencyCallBehavior = stringPreferencesKey("security.emergencyCallBehavior")
        // v1.14.0 — SMS "Je vais bien" sur kill-switch.
        val sendIAmOkSmsOnReset = booleanPreferencesKey("security.sendIAmOkSmsOnReset")
        val notifEnabled = booleanPreferencesKey("notif.enabled")
        val notifStyle = stringPreferencesKey("notif.style")

        /** Nom enregistré du style « Bannière seule », retiré le 2026-12-24. */
        const val STYLE_BANNIERE_SEULE = "BANNER"
        val notifPreview = stringPreferencesKey("notif.preview")
        val inlineReply = booleanPreferencesKey("notif.inline")
        val notifDelete = booleanPreferencesKey("notif.delete")

        // v1.28.3 (audit global D-01, D-03) — `notif.sound`, `notif.vibrate`, `notif.vibPattern`,
        // `notif.led`, `notif.bubbles`, `conv.groupArchived`, `adv.mmsRoaming` ne sont plus lus
        // ni écrits ; les valeurs éventuellement présentes restent inertes dans le DataStore.
        val lockMode = stringPreferencesKey("security.lockMode")
        val autoLockDelay = stringPreferencesKey("security.autoLock")
        val flagSecure = booleanPreferencesKey("security.flagSecure")
        val lockVault = booleanPreferencesKey("security.lockVault")

        /** 2026-12-23 — le point sur le cadenas, cf. `SecuritySettings.vaultUnreadDot`. */
        val vaultUnreadDot = booleanPreferencesKey("security.vaultUnreadDot")
        val panicCode = booleanPreferencesKey("security.panic")
        val autoDeleteDays = intPreferencesKey("security.autoDeleteDays")
        val lastAutoPurgeAt = longPreferencesKey("security.lastAutoPurgeAt")
        val vaultPurgeFailedOnce = booleanPreferencesKey("security.vaultPurgeFailedOnce")
        val blockUnknown = booleanPreferencesKey("block.unknown")
        val blockShort = booleanPreferencesKey("block.short")

        // v1.26.1 (audit F5) — ces quatre clés ne sont plus JAMAIS lues : la sauvegarde
        // automatique a été retirée. Elles sont conservées uniquement pour pouvoir EFFACER les
        // valeurs déjà persistées chez les utilisateurs existants (cf. `write`). Sans elles, les
        // anciennes valeurs resteraient indéfiniment dans le magasin — et `backup.uri`
        // continuerait de désigner un dossier de l'utilisateur sans aucune raison.
        val autoBackup = stringPreferencesKey("backup.auto")
        val backupUri = stringPreferencesKey("backup.uri")
        val backupKeep = intPreferencesKey("backup.keep")
        val backupFormat = stringPreferencesKey("backup.format")
        val backupEncrypt = booleanPreferencesKey("backup.encrypt")
        val mmsRoaming = booleanPreferencesKey("advanced.mmsRoaming")
        // Bumped from a boolean ("didInitialSmsImport") to a long cursor: the latter encodes the
        // same first-run signal (0 vs > 0) AND tells the sync manager where to resume from.
        val lastSyncedSmsId = longPreferencesKey("advanced.lastSyncedSmsId")

        /**
         * v1.27.2 (audit Codex du 2026-08-05, P-10) — preuve PERSISTEE qu'un import MMS est alle
         * jusqu'a sa derniere page. `hasAnyMms` ne prouvait qu'une chose : une page avait ete
         * ecrite. Voir [com.filestech.sms.domain.settings.AdvancedSettings.mmsImportCompleted].
         */
        val mmsImportCompleted = booleanPreferencesKey("advanced.mmsImportCompleted")
        val splashShown = booleanPreferencesKey("advanced.splashShown")
        val keepAliveService = booleanPreferencesKey("advanced.keepAliveService")
        // v1.8.0 — flag one-shot pour la migration de purge des badges hérités v1.7.1.
        val unreadResetV180 = booleanPreferencesKey("advanced.unreadResetV180")
        // v1.22.x — flag de complétion de la dédup des conversations du même numéro.
        val dedupSameNumberV1230 = booleanPreferencesKey("advanced.dedupSameNumberV1230")
        // v1.14.7 — flag one-shot pour la migration des attachments MMS cacheDir → filesDir.
        val attachmentsMovedToFilesDirV147 = booleanPreferencesKey("advanced.attachmentsMovedToFilesDirV147")
        val startupDbMigrationsDone = booleanPreferencesKey("advanced.startupDbMigrationsDone")
        val staleConversationPreviewsRepairedV1240 =
            booleanPreferencesKey("advanced.staleConversationPreviewsRepairedV1240")

        // v1.28.12 — drapeau one-shot de la migration du format de réaction.
        val reactionFormatMigreV12812 = booleanPreferencesKey("advanced.reactionFormatV12812")

        /** v1.27.2 (audit Codex, LP-05) — rejeu de la dedup avec l identite region-aware. */
        val identityDedupRepairedV1272 =
            booleanPreferencesKey("advanced.identityDedupRepairedV1272")

        /** v1.27.2 (audit Codex, LP-07) — purge des coquilles deja creees. */
        val emptyConversationsPurgedV1272 =
            booleanPreferencesKey("advanced.emptyConversationsPurgedV1272")

        /** 2026-12-23 — la même purge, rejouée une fois : le dernier message supprimé laissait sa conversation vide. */
        val emptyConversationsPurgedV2 =
            booleanPreferencesKey("advanced.emptyConversationsPurgedV2")

        /** 2026-12-19 (v1.35.0) — aperçus de média sans nom de fichier, cf. `ApercuDeMedia`. */
        val mediaPreviewFileNamesRemovedV1350 =
            booleanPreferencesKey("advanced.mediaPreviewFileNamesRemovedV1350")

        /** 2026-11-06 (v1.30.0) — fils de groupe rangés dans leur conversation, cf. `FilsDeGroupe`. */
        val groupThreadsRegroupedV1300 =
            booleanPreferencesKey("advanced.groupThreadsRegroupedV1300")

        /** 2026-11-19 (issue #98) — curseur de l'import des nouveaux MMS, cf. `AdvancedSettings.lastSyncedMmsId`. */
        val lastSyncedMmsId = longPreferencesKey("advanced.lastSyncedMmsId")

        /** 2026-11-19 (issue #98) — début de la copie système des MMS reçus, cf. `CopieMmsRecus`. */
        val copieMmsRecusDepuis = longPreferencesKey("advanced.copieMmsRecusDepuis")

        /** 2026-11-19 (issue #98) — lignes MMS passées non terminées, cf. `CurseurMms`. */
        val mmsNonTermines = stringSetPreferencesKey("advanced.mmsNonTermines")

        /** 2026-11-19 (issue #98) — copies de MMS reçus à vérifier, cf. `CopieMmsRecus`. */
        val copiesMmsAVerifier = stringSetPreferencesKey("advanced.copiesMmsAVerifier")

        /** 2026-11-27 (issue #98) — repère des notifications d'un profil secondaire (`ArriveesDuProfilPrincipal`). */
        val arriveesNotifieesJusqua = longPreferencesKey("advanced.arriveesNotifieesJusqua")
    }
}
