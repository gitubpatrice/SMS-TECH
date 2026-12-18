package com.filestech.sms.system.notifications

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.RemoteInput
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.di.ApplicationScope
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.usecase.SendSmsUseCase
import com.filestech.sms.domain.usecase.SimPourConversationUseCase
import com.filestech.sms.security.AppLockManager
import com.filestech.sms.ui.security.copyToClipboardSensitive
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject

/**
 * Handles inline notification actions (reply / mark-read).
 *
 * **Audit F7 mitigation**: actions are refused while the app lock is held — typing a reply from
 * a locked phone shouldn't ship an SMS in the user's name. The notification visibility settings
 * already restrict who can see the body, but the *write* path is the dangerous side.
 * Since 1.30.1, "mark as read" is the exception: it sends nothing (cf. [refuseeSousVerrou]).
 *
 * **Audit F38 mitigation**: the notification id used by [NotificationManagerCompat.cancel] now
 * comes from a dedicated extra ([EXTRA_NOTIFICATION_ID]) populated by [IncomingMessageNotifier].
 * The `msgId.toInt().or(1)` hack caused collisions between two consecutive message ids.
 */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    // v1.24.0 SEC-CRIT — `Lazy` : atteint un DAO donc `AppDatabase` donc la réparation zéro-clé.
    // L'injection de champ Hilt précède le corps, sur le main thread.
    //
    // v1.28.12 — `sendSmsLazy` retire avec le passage a l'aiguillage unique : le garder aurait
    // laisse ici une dependance morte, et une porte ouverte pour qu'un futur appelant reprenne
    // le chemin qu'on vient de fermer.
    @Inject lateinit var conversationRepoLazy: dagger.Lazy<ConversationRepository>

    /**
     * v1.28.12 — l'AIGUILLAGE unique (SMS / MMS / MMS de groupe), et non plus
     * [SendSmsUseCase] en direct. Ce receveur etait le quatrieme point d'envoi de
     * l'application ; `HeadlessSmsSendService` etait le troisieme, migre en v1.28.5 pour
     * exactement la meme raison. Une reponse a un MMS de groupe suit desormais le reglage
     * « MMS de groupe » comme le fil et l'envoi programme.
     */
    @Inject lateinit var envoyerLazy: dagger.Lazy<com.filestech.sms.domain.usecase.EnvoyerMessageUseCase>

    /** v1.28.3 — action « Renvoyer » de la notification d'echec d'envoi. `Lazy` : cf. ci-dessus. */
    @Inject lateinit var retrySendLazy: dagger.Lazy<com.filestech.sms.domain.usecase.RetrySendUseCase>

    /**
     * 2026-11-10 (v1.30.1) — la SIM de la conversation, pour que la reponse rapide parte par la SIM qui a
     * recu, comme depuis le fil. `Lazy` : elle lit les messages, donc atteint un DAO (cf. ci-dessus).
     */
    @Inject lateinit var simPourConversationLazy: dagger.Lazy<SimPourConversationUseCase>

    /**
     * 2026-11-15 (v1.30.1) — pour dire, DANS la notification, pourquoi un geste vient d'être refusé sous verrou
     * (cf. [signalerLeRefus]). `Lazy` : ils lisent des DAO (cf. ci-dessus).
     */
    @Inject lateinit var notificateurMessagesLazy: dagger.Lazy<IncomingMessageNotifier>

    @Inject lateinit var notificateurEchecsLazy: dagger.Lazy<OutgoingFailureNotifier>

    /**
     * 2026-12-01 — le réglage « Détection des arnaques », dont dépend le garde-fou « code reçu ailleurs » (cf.
     * [codeRepris]). `Lazy` : il lit le DataStore, inutile pour les autres actions.
     */
    @Inject lateinit var settingsLazy: dagger.Lazy<com.filestech.sms.data.local.datastore.SettingsRepository>

    /** 2026-12-01 — les messages reçus il y a peu, où chercher le code repris (cf. [codeRepris]). `Lazy` : un DAO. */
    @Inject lateinit var messagesRecusLazy: dagger.Lazy<com.filestech.sms.domain.repository.MessagesRecusRepository>

    @Inject lateinit var appLock: AppLockManager

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        // v1.28.3 — l'adresse n'est exigee que des actions qui en ont besoin. `ACTION_RETRY_SEND`
        // ne connait qu'un id de message : la sortir en tete l'aurait rendue inatteignable.
        val address = intent.getStringExtra(EXTRA_ADDRESS)
        if (address == null && intent.action != ACTION_RETRY_SEND) return
        // v1.28.12 — `-1` quand l'extra est absent : c'est le cas des notifications posees par
        // une version anterieure, dont le `PendingIntent` survit a la mise a jour. Les deux
        // appelants retombent alors sur l'adresse, comme avant.
        val conversationIdOuNull = intent.getLongExtra(EXTRA_CONVERSATION_ID, -1L)
            .takeIf { it > 0L }
        val pending = goAsync()
        scope.launch {
            try {
                // Audit P-P0-5: previously the lock check ran synchronously on the main thread,
                // which forced [MainApplication.onCreate] to `runBlocking` on a DataStore read
                // (50-200 ms) to keep this branch correct on cold start. Now we lazily wait for
                // the resolution inside the receiver's own coroutine context — the cost is paid
                // once per process and the main thread is freed entirely.
                appLock.ensureResolved()
                val appOuverte = appLock.isOpenForUi(appLock.state.value)
                // 2026-12-01 (audit 3 axes de la 1.32.0, L2) — l'état du téléphone, mesuré ici, est transmis à la
                // copie du code au lieu d'être attendu une seconde fois.
                var telephoneVerrouilleMesure: Boolean? = null
                if (!appOuverte) {
                    // L'état du téléphone ne compte que pour « Marquer comme lu » : les autres actions sont
                    // refusées sous verrou dans tous les cas, sans attendre.
                    val telephoneVerrouille = intent.action in ACTIONS_SANS_ENVOI && telephoneEncoreVerrouille(context)
                    if (intent.action in ACTIONS_SANS_ENVOI) telephoneVerrouilleMesure = telephoneVerrouille
                    if (refuseeSousVerrou(intent.action, telephoneVerrouille)) {
                        Timber.i("NotificationActionReceiver: refused while app is locked")
                        signalerLeRefus(intent, conversationIdOuNull)
                        return@launch
                    }
                }
                // v1.3.3 Z4 audit fix — la fermeture de la notif passe désormais
                // exclusivement par `markRead` → `cancelAllForConversation` (tag-based).
                // `findOrCreate` retourne la conv (la même qu'à la réception) ; `markRead`
                // efface l'unread count + clear toutes les notifs taggées pour cette conv.
                // Pas de cancel manuel ici → cohérence avec le pattern ouverture-depuis-app.
                when (intent.action) {
                    ACTION_REPLY -> {
                        // `address` est nullable depuis que `ACTION_RETRY_SEND`, qui n'en a pas
                        // besoin, partage ce receveur. Les deux actions qui l'exigent la lient ici.
                        val adresse = address ?: return@launch
                        val text = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(IncomingMessageNotifier.KEY_REPLY)
                            ?.toString()
                            ?.takeIf { it.isNotBlank() }
                            ?: return@launch
                        // 2026-12-01 — la réponse reprend un code de vérification reçu il y a peu dans une AUTRE
                        // conversation (« envoie-moi le code que tu viens de recevoir ») : elle ne part pas d'ici,
                        // où rien ne peut le dire ni le faire confirmer. La notification le dit ; ouverte, la
                        // conversation le fera confirmer (cf. `CodeRecuAilleurs`, `ThreadViewModel.CodeRepris`).
                        if (codeRepris(text, conversationIdOuNull)) {
                            Timber.i("NotificationActionReceiver: reponse refusee, elle reprend un code recu")
                            signalerCodeRepris(intent, conversationIdOuNull, text)
                            return@launch
                        }
                        // v1.28.12 — on repond a la CONVERSATION, pas au seul expediteur, et
                        // par l'AIGUILLAGE unique (SMS / MMS / MMS de groupe) et non plus
                        // `SendSmsUseCase` en direct.
                        //
                        // Ce receveur etait le QUATRIEME point d'envoi de l'application, apres
                        // celui du fil, l'envoi programme, et `HeadlessSmsSendService` — ce
                        // dernier migre en v1.28.5 comme « le troisieme point d'envoi, celui que
                        // le refactor du 2026-09-10 n'avait pas vu ». Celui-ci est le suivant.
                        //
                        // Sur un MMS de groupe : la reponse partait au SEUL expediteur, la ligne
                        // miroir s'ecrivait dans un fil 1-a-1, et les deux autres membres ne
                        // recevaient rien. L'utilisateur croyait avoir repondu au groupe.
                        val destinataires = conversationIdOuNull
                            ?.let { conversationRepoLazy.get().findById(it)?.addresses }
                            ?.takeIf { it.isNotEmpty() }
                            ?: listOf(PhoneAddress.of(adresse))
                        // 2026-11-10 (v1.30.1) — par la SIM de la conversation (celle du dernier message,
                        // donc d'ordinaire celle qui vient de recevoir), comme le composeur du fil.
                        val subId = runCatchingCancellable {
                            simPourConversationLazy.get().pourConversation(conversationIdOuNull)
                        }.getOrNull()
                        envoyerLazy.get().invoke(recipients = destinataires, body = text, subId = subId)
                        // Marquer comme lu (et donc clear notifs via le notifier câblé
                        // dans markRead). Cohérent : répondre = avoir vu le message.
                        markReadAndCancelNotifs(adresse, conversationIdOuNull)
                    }
                    ACTION_MARK_READ -> marquerLu(conversationIdOuNull)
                    ACTION_COPY_CODE -> copierLeCode(context, intent, conversationIdOuNull, telephoneVerrouilleMesure)
                    ACTION_DELETE -> supprimer(context, intent, conversationIdOuNull)
                    // v1.28.3 — « Renvoyer » depuis la notification d'echec d'envoi.
                    //
                    // Le geste est celui de la bulle rouge dans le fil, et il passe par le MEME
                    // use case : liste noire respectee, nouvelle tentative ouverte et numerotee
                    // (F23), issue remontee. Rien n'est renvoye automatiquement — c'est tout
                    // l'objet de cette action, et la raison pour laquelle
                    // `retryFailedAutomatically` a ete retire plutot que cable.
                    //
                    // Elle n'est proposee que sur un refus de la pile telephonie, ou le message
                    // n'est CERTAINEMENT pas parti. Les echecs du chien de garde, eux, peuvent
                    // avoir atteint leur destinataire : l'ecran continue d'exiger une
                    // confirmation pour ceux-la, et une action a une tape ne doit jamais
                    // court-circuiter un avertissement de doublon.
                    ACTION_RETRY_SEND -> {
                        val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
                        if (messageId <= 0L) return@launch
                        when (val issue = retrySendLazy.get().invoke(messageId)) {
                            is Outcome.Success ->
                                Timber.i("Renvoi demande depuis la notification : message %d", messageId)
                            is Outcome.Failure ->
                                Timber.w("Renvoi refuse pour le message %d : %s", messageId, issue.error)
                        }
                        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                        if (notificationId > 0) {
                            runCatching {
                                androidx.core.app.NotificationManagerCompat.from(context)
                                    .cancel(notificationId)
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * v1.28.12 — marque la conversation que la NOTIFICATION visait.
     *
     * Elle resolvait par l'adresse, via `findOrCreate`. Sur un MMS de groupe, cela marquait
     * lu un fil 1-a-1 : la notification — etiquetee par l'id du GROUPE — restait dans le
     * volet, le groupe restait non lu, et `findOrCreate` pouvait CREER une conversation vide
     * qui apparaissait dans la liste.
     *
     * L'adresse reste le repli pour les notifications posees avant cette version, dont le
     * `PendingIntent` ne porte pas encore l'identifiant.
     */
    /**
     * 2026-11-15 (v1.30.1) — « Marquer comme lu », qui peut désormais tourner app verrouillée (cf.
     * [refuseeSousVerrou]). D'où trois règles que le chemin commun [markReadAndCancelNotifs] n'avait pas :
     *
     * - **jamais de création** : seule la conversation que la notification désigne est marquée. Le repli
     *   par adresse (`findOrCreate`) créait une conversation vide quand celle de la notification avait été
     *   supprimée entre-temps — et, app verrouillée, cela devenait possible sans s'authentifier ;
     * - **jamais dans le Coffre** (cf. [conversationAMarquerLue]) : une écriture dans une zone censée être
     *   inaccessible, comme le refuse déjà `markAllIncomingAsRead`. Une conversation du Coffre ne reçoit pas
     *   de notification ; il n'en reste qu'à une conversation déplacée au Coffre après la pose de la sienne.
     *   La règle ne dépend PAS de l'état du verrou (relecture GPT du 2026-11-15) : lu en tête du receveur, il
     *   pouvait avoir changé avant l'écriture, et une session leurre passe pour « app ouverte » ;
     * - **une base indisponible n'est pas un plantage** : l'exception est journalisée, la notification reste.
     *
     * Une notification posée avant la v1.28.12 ne porte pas d'identifiant : l'action n'y fait plus rien,
     * la balayer reste possible.
     */
    /**
     * 2026-11-15 (v1.30.1) — **un refus sous verrou se dit.** Il était muet : une réponse tapée disparaissait
     * (l'indicateur d'envoi tournait sans fin), « Marquer comme lu » ou « Renvoyer » ne faisaient rien. La
     * notification est reposée avec les actions du moment — sous verrou, plus de « Répondre » ni de « Renvoyer »
     * — et une ligne qui dit quoi faire. Depuis cette version, seules les notifications posées AVANT que le verrou
     * soit activé y arrivent encore (les autres n'ont plus ces boutons) ; « Marquer comme lu » depuis l'écran de
     * verrouillage, sur Android 11 et avant, aussi.
     */
    private suspend fun signalerLeRefus(intent: Intent, conversationId: Long?, motif: MotifRefus? = null) {
        val idNotification = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (idNotification == -1) return
        // Borné : le receveur n'a que quelques secondes (`goAsync`), et ce signalement n'en vaut pas un dépassement.
        withTimeoutOrNull(BUDGET_SIGNALEMENT_MS) {
            signalerLeRefusSansBorne(intent, conversationId, idNotification, motif)
        } ?: Timber.w("Refus sous verrou : signalement abandonne (budget depasse)")
    }

    /** [motif] : la ligne voulue quand l'action seule ne la détermine pas (« Supprimer » : app ou téléphone). */
    private suspend fun signalerLeRefusSansBorne(
        intent: Intent,
        conversationId: Long?,
        idNotification: Int,
        motif: MotifRefus?,
    ) {
        runCatchingCancellable {
            when (intent.action) {
                ACTION_REPLY -> conversationId?.let {
                    notificateurMessagesLazy.get().signalerRefus(it, idNotification, MotifRefus.REPONSE)
                }
                ACTION_MARK_READ -> conversationId?.let {
                    notificateurMessagesLazy.get().signalerRefus(it, idNotification, MotifRefus.LECTURE)
                }
                ACTION_RETRY_SEND -> notificateurEchecsLazy.get().signalerRefus(idNotification)
                // 2026-12-01 (audit 3 axes de la 1.32.0, L1) — il était muet ici. On n'y arrive que téléphone
                // verrouillé (cf. [refuseeSousVerrou]) : c'est le seul refus de copie qui se dit (cf. [refusASignaler]).
                ACTION_COPY_CODE -> conversationId?.let {
                    notificateurMessagesLazy.get().signalerRefus(it, idNotification, MotifRefus.COPIE)
                }
                // 2026-12-18 — refusée en tête : l'app est verrouillée (cf. [refuseeSousVerrou]) ; depuis [supprimer] :
                // le téléphone l'est.
                ACTION_DELETE -> conversationId?.let {
                    notificateurMessagesLazy.get().signalerRefus(it, idNotification, motif ?: MotifRefus.SUPPRESSION)
                }
                else -> Unit
            }
        }.onFailure { Timber.w(it, "Refus sous verrou non signale") }
    }

    /**
     * 2026-12-01 — [texte] reprend-il un code de vérification reçu il y a peu ailleurs que dans [conversationId] ?
     * Décision dans [CodeRecuAilleurs.retenirLaReponse] (réglages illisibles = détection ACTIVE ; messages illisibles =
     * la réponse part), testée là.
     */
    private suspend fun codeRepris(texte: String, conversationId: Long?): Boolean =
        CodeRecuAilleurs.retenirLaReponse(
            texte = texte,
            conversationId = conversationId,
            detectionActive = runCatchingCancellable { settingsLazy.get().hydratedOrNull() }
                .getOrNull()
                ?.security
                ?.smishingDetectionEnabled,
            repo = messagesRecusLazy.get(),
            maintenant = System.currentTimeMillis(),
            calcul = Dispatchers.Default,
        )

    /**
     * 2026-12-01 — la réponse refusée parce qu'elle reprend un code. Elle est rangée en BROUILLON de la conversation
     * (s'il n'y en a pas déjà un) : ouverte, la conversation la montre, et « Envoyer » la fait confirmer — l'issue du
     * garde. La notification reposée dit pourquoi, même au second refus (`MotifRefus.CODE` force la repose, qui seule
     * arrête l'indicateur d'envoi).
     */
    private suspend fun signalerCodeRepris(intent: Intent, conversationId: Long?, texte: String) {
        val idNotification = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (conversationId != null) {
            runCatchingCancellable {
                val depot = conversationRepoLazy.get()
                if (depot.findById(conversationId)?.draft.isNullOrBlank()) depot.setDraft(conversationId, texte)
            }.onFailure { Timber.w(it, "Code repris : reponse non rangee en brouillon") }
        }
        if (idNotification == -1 || conversationId == null) return
        withTimeoutOrNull(BUDGET_SIGNALEMENT_MS) {
            runCatchingCancellable {
                notificateurMessagesLazy.get().signalerRefus(conversationId, idNotification, MotifRefus.CODE)
            }.onFailure { Timber.w(it, "Code repris : refus non signale") }
        } ?: Timber.w("Code repris : signalement abandonne (budget depasse)")
    }

    private suspend fun marquerLu(conversationId: Long?) {
        runCatchingCancellable {
            val depot = conversationRepoLazy.get()
            val conversation = conversationId?.takeIf { it > 0L }?.let { depot.findById(it) }
            val id = conversationAMarquerLue(conversation)
            if (id == null) {
                Timber.i("Marquer comme lu : conversation introuvable ou au Coffre, rien n'est fait")
            } else {
                depot.markRead(id)
            }
        }.onFailure { Timber.w(it, "Marquer comme lu : echec") }
    }

    /**
     * 2026-11-28 — **« Copier 482913 »** : le code d'un SMS de vérification, dans le presse-papiers.
     *
     * - **Android 13 et plus seulement** (cf. `copieDuCodeProposee`, la règle de la notification) : une action d'une
     *   autre version ne copie rien.
     * - **Téléphone déverrouillé seulement**, que l'app soit verrouillée ou non. L'action exige le déverrouillage
     *   (`setAuthenticationRequired`, mesuré sur Android 16 : le PIN est demandé avant toute copie) ; le receveur le
     *   revérifie. Un téléphone tenu verrouillé par un tiers ne lui livre pas le code.
     * - **Même règle de conversation que « Marquer comme lu »** (cf. [conversationAMarquerLue]) : rien pour une
     *   conversation supprimée ou passée au Coffre depuis la pose de la notification.
     * - **Presse-papiers marqué sensible** (cf. `copyToClipboardSensitive`) : pas d'aperçu en surimpression, pas
     *   d'historique dans les claviers qui respectent la marque. Android confirme lui-même la copie.
     * - Le code arrive par l'action, et doit être fait de 4 à 8 chiffres : rien d'autre n'est copié.
     * - 2026-12-01 (audit 3 axes de la 1.32.0, L1) — **un refus pour téléphone verrouillé se dit**, comme celui de
     *   « Marquer comme lu » ; les autres restent muets, cf. [refusASignaler]. [telephoneVerrouilleMesure] : l'état
     *   que [onReceive] a déjà attendu, app verrouillée (L2) ; `null` s'il ne l'a pas mesuré.
     */
    private suspend fun copierLeCode(
        context: Context,
        intent: Intent,
        conversationId: Long?,
        telephoneVerrouilleMesure: Boolean?,
    ) {
        if (!copieDuCodeProposee()) return
        val chiffres = intent.getStringExtra(EXTRA_CODE)
            ?.takeIf { it.length in LONGUEURS_DE_CODE && it.all { ch -> ch in '0'..'9' } }
            ?: return
        // Borné sous les dix secondes de `goAsync` : attente du déverrouillage, base, presse-papiers (relecture GPT).
        // Le signalement d'un refus a son propre budget, hors de celui-ci : une copie qui a attendu le déverrouillage
        // jusqu'au bout ne doit pas lui retirer le temps de se dire.
        val refus = withTimeoutOrNull(BUDGET_COPIE_MS) {
            copierSiPermis(context, conversationId, chiffres, telephoneVerrouilleMesure)
        }
        if (refus == null) {
            Timber.w("Copier le code : abandonne (budget depasse)")
        } else if (refusASignaler(refus.getOrNull()) != null) {
            signalerLeRefus(intent, conversationId)
        }
    }

    /** @return le refus, ou `Result.success(null)` si le code a été copié ; un échec se journalise. */
    private suspend fun copierSiPermis(
        context: Context,
        conversationId: Long?,
        chiffres: String,
        telephoneVerrouilleMesure: Boolean?,
    ): Result<RefusDeCopie?> {
        val telephoneVerrouille = telephoneVerrouilleMesure ?: telephoneEncoreVerrouille(context)
        return runCatchingCancellable {
            val conversation = conversationId?.takeIf { it > 0L }?.let { conversationRepoLazy.get().findById(it) }
            val refus = refusDeCopie(telephoneVerrouille, appLock.state.value, conversation)
            if (refus != null) {
                Timber.i("Copier le code : refuse (%s), rien n'est copie", refus)
                return@runCatchingCancellable refus
            }
            withContext(Dispatchers.Main) { context.copyToClipboardSensitive(ETIQUETTE_CODE, chiffres) }
            null
        }.onFailure { Timber.w(it, "Copier le code : echec") }
    }

    /**
     * 2026-12-18 (courriel du 17-12) — **« Supprimer »** : efface le message que la notification annonce, par le chemin
     * de « Supprimer » dans la conversation (`ConversationRepository.deleteMessage` : copie système et pièces jointes
     * comprises ; l'effaceur retire la notification et recalcule le compteur de non-lus).
     *
     * - **Sous verrou de l'app, refusée en tête** (cf. [refuseeSousVerrou]), comme « Répondre » ; elle n'y est plus
     *   proposée (cf. `suppressionProposee`). Ce refus se dit.
     * - **Téléphone déverrouillé seulement** : l'action l'exige (Android 12 et plus), et le receveur le revérifie —
     *   avant Android 12, rien ne demande le code depuis l'écran de verrouillage. Ce refus se dit aussi.
     * - **Mêmes règles que la copie du code** (cf. [refusDeCopie]) : rien en session leurre, rien pour une conversation
     *   supprimée ou passée au Coffre depuis la pose ; ces refus restent muets (cf. [refusASignaler]).
     * - **Le message doit être celui de la notification** (cf. [messageDeLaNotification]).
     * - Une fois commencée, la suppression n'est pas coupée par le budget : interrompue, elle laisserait la copie
     *   système partie sous une ligne restée.
     */
    private suspend fun supprimer(context: Context, intent: Intent, conversationId: Long?) {
        val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L).takeIf { it > 0L } ?: return
        val refus = withTimeoutOrNull(BUDGET_SUPPRESSION_MS) { supprimerSiPermis(context, conversationId, messageId) }
        if (refus == null) {
            Timber.w("Supprimer : abandonne (budget depasse)")
        } else if (refusASignaler(refus.getOrNull()) != null) {
            signalerLeRefus(intent, conversationId, MotifRefus.SUPPRESSION_TELEPHONE)
        }
    }

    /** @return le refus, ou `Result.success(null)` si rien ne s'y opposait ; un échec se journalise. */
    private suspend fun supprimerSiPermis(
        context: Context,
        conversationId: Long?,
        messageId: Long,
    ): Result<RefusDeCopie?> {
        val telephoneVerrouille = telephoneEncoreVerrouille(context)
        return runCatchingCancellable {
            val depot = conversationRepoLazy.get()
            val conversation = conversationId?.takeIf { it > 0L }?.let { depot.findById(it) }
            val refus = refusDeCopie(telephoneVerrouille, appLock.state.value, conversation)
            when {
                refus != null -> Timber.i("Supprimer : refuse (%s), rien n'est efface", refus)
                !messageDeLaNotification(depot.findMessageById(messageId), conversation) ->
                    Timber.i("Supprimer : message absent ou etranger a la notification, rien n'est efface")
                else -> withContext(NonCancellable) { depot.deleteMessage(messageId) }
            }
            refus
        }.onFailure { Timber.w(it, "Supprimer : echec") }
    }

    private suspend fun markReadAndCancelNotifs(address: String, conversationId: Long?) {
        val depot = conversationRepoLazy.get()
        val id = conversationId?.takeIf { it > 0L && depot.findById(it) != null }
            ?: (depot.findOrCreate(listOf(PhoneAddress.of(address))) as? Outcome.Success)?.value?.id
            ?: return
        depot.markRead(id)
    }

    companion object {
        /**
         * 2026-11-15 (v1.30.1, courriel d'Andrew) — **seules les actions qui ENVOIENT sont refusées sous
         * verrou.**
         *
         * Le garde F7 visait la réponse : un téléphone tenu par un tiers, l'app verrouillée, ne doit pas
         * envoyer un message au nom de son propriétaire. Il refusait pourtant TOUTES les actions, et
         * sans rien dire : « Marquer comme lu » ne faisait rien dès que le verrou de l'app était actif,
         * c'est-à-dire presque toujours quand une notification arrive (mesuré sur émulateur API 34 :
         * notification restée, `refused while app is locked`). Marquer comme lu n'envoie rien et ne
         * montre rien que la notification n'affiche déjà ; c'est le geste de la balayer, plus le
         * compteur de non-lus. Il passe donc. Réponse et renvoi restent refusés : eux envoient.
         *
         * Une action inconnue est refusée : un ajout futur devra choisir sa place ici.
         *
         * **Seulement sur un téléphone DÉVERROUILLÉ** (relecture Claude du 2026-11-15). Une action de
         * notification se touche aussi depuis l'écran de verrouillage du TÉLÉPHONE : sans cette condition,
         * quiconque le tient verrouillé aurait pu marquer lu une conversation, effaçant le compteur de
         * non-lus qui signalait à son propriétaire l'arrivée d'un message — ce que le verrou de l'app
         * empêchait jusqu'ici. Sur Android 12 et plus, l'action demande alors de déverrouiller d'abord
         * (`setAuthenticationRequired`, posé par `IncomingMessageNotifier` quand le verrou de l'app est
         * actif) ; avant, ou si l'état est illisible, elle est refusée comme avant.
         */
        internal fun refuseeSousVerrou(action: String?, appareilVerrouille: Boolean): Boolean =
            action !in ACTIONS_SANS_ENVOI || appareilVerrouille

        /**
         * Les actions qui n'envoient rien et ne montrent rien que la notification n'affiche déjà : « Marquer comme
         * lu », et depuis le 2026-11-28 « Copier le code », proposée seulement quand l'aperçu du message est montré.
         * Sous verrou de l'app, elles passent sur un téléphone déverrouillé (cf. [refuseeSousVerrou]).
         */
        private val ACTIONS_SANS_ENVOI = setOf(ACTION_MARK_READ, ACTION_COPY_CODE)

        /**
         * 2026-11-15 (v1.30.1) — la conversation que « Marquer comme lu » peut marquer : celle que la
         * notification désigne, si elle existe et n'est PAS au Coffre. Aucune création, aucun repli par
         * adresse. Cf. [marquerLu].
         */
        internal fun conversationAMarquerLue(conversation: com.filestech.sms.domain.model.Conversation?): Long? =
            conversation?.takeUnless { it.inVault }?.id

        /**
         * 2026-12-18 — le message que « Supprimer » peut effacer : celui que la notification annonce — présent, REÇU,
         * et dans la conversation qu'elle désigne. La notification reste affichée pendant que la base vit (restauration
         * d'une sauvegarde, resynchronisation, suppression ailleurs) : un identifiant qui ne désigne plus ce message-là
         * n'efface rien.
         */
        internal fun messageDeLaNotification(
            message: com.filestech.sms.domain.model.Message?,
            conversation: com.filestech.sms.domain.model.Conversation?,
        ): Boolean = message != null && message.isIncoming && message.conversationId == conversation?.id

        /** 2026-11-28 — pourquoi « Copier le code » ne copie pas (cf. [refusDeCopie]). */
        internal enum class RefusDeCopie { TELEPHONE_VERROUILLE, SESSION_LEURRE, CONVERSATION }

        /**
         * 2026-11-28 — **la copie d'un code est-elle permise ?** `null` si oui. Le verrou de l'app seul ne la refuse
         * pas (elle n'envoie rien, et ne montre rien que la notification n'affiche déjà) ; la refusent :
         * - un téléphone verrouillé ;
         * - la session leurre : quelqu'un d'autre tient peut-être le téléphone ; le code est affiché, mais rien ne
         *   sort de l'application pour lui (relecture GPT du 2026-11-28) ;
         * - une conversation absente ou passée au Coffre depuis la pose (règle de « Marquer comme lu »).
         *
         * 2026-12-18 — les mêmes trois règles gardent « Supprimer » (cf. [supprimer]), et ses refus se disent de même
         * (cf. [refusASignaler]).
         */
        internal fun refusDeCopie(
            telephoneVerrouille: Boolean,
            etat: AppLockManager.LockState,
            conversation: com.filestech.sms.domain.model.Conversation?,
        ): RefusDeCopie? = when {
            telephoneVerrouille -> RefusDeCopie.TELEPHONE_VERROUILLE
            etat is AppLockManager.LockState.PanicDecoy -> RefusDeCopie.SESSION_LEURRE
            conversationAMarquerLue(conversation) == null -> RefusDeCopie.CONVERSATION
            else -> null
        }

        /**
         * 2026-12-01 (audit 3 axes de la 1.32.0, L1) — **quel refus de copie se dit**, et par quelle ligne.
         *
         * Seul le téléphone verrouillé : « Déverrouillez le téléphone pour copier le code », comme « Marquer comme
         * lu ». Les deux autres restent muets, et c'est voulu :
         * - la session leurre : dire pourquoi rien n'a été copié révélerait la session à qui tient le téléphone ;
         * - la conversation supprimée ou passée au Coffre : la notification n'a plus lieu d'être (celle d'une
         *   conversation du Coffre est retirée à toute repose, cf. `IncomingMessageNotifier.reposer`).
         */
        internal fun refusASignaler(refus: RefusDeCopie?): MotifRefus? = when (refus) {
            RefusDeCopie.TELEPHONE_VERROUILLE -> MotifRefus.COPIE
            RefusDeCopie.SESSION_LEURRE, RefusDeCopie.CONVERSATION, null -> null
        }

        /**
         * Le TÉLÉPHONE est-il verrouillé ? Illisible : on le tient pour verrouillé.
         *
         * Android livre l'action d'une notification « authentification requise » au moment même où l'écran
         * de verrouillage se retire, et `isDeviceLocked` peut encore dire vrai à cet instant : mesuré sur
         * émulateur API 34, l'action, livrée juste après la saisie du code, était refusée. On laisse donc au
         * téléphone [ATTENTE_DEVERROUILLAGE_MS] pour finir de se déverrouiller. Un toucher depuis l'écran de
         * verrouillage sans code (Android 11 et avant, où rien ne demande le code) reste refusé à l'issue de
         * l'attente. Le receveur dispose de dix secondes (`goAsync`).
         */
        private suspend fun telephoneEncoreVerrouille(context: Context): Boolean {
            val gardien = context.getSystemService(KeyguardManager::class.java) ?: return true
            val limite = SystemClock.elapsedRealtime() + ATTENTE_DEVERROUILLAGE_MS
            while (true) {
                val verrouille = runCatching { gardien.isDeviceLocked }.getOrDefault(true)
                if (!verrouille || SystemClock.elapsedRealtime() >= limite) return verrouille
                delay(PAS_ATTENTE_DEVERROUILLAGE_MS)
            }
        }

        private const val ATTENTE_DEVERROUILLAGE_MS = 3_000L

        /** 2026-11-15 — au plus ce temps pour reposer la notification d'un geste refusé (cf. [signalerLeRefus]). */
        private const val BUDGET_SIGNALEMENT_MS = 4_000L
        private const val PAS_ATTENTE_DEVERROUILLAGE_MS = 100L

        const val ACTION_REPLY = "com.filestech.sms.action.NOTIF_REPLY"
        const val ACTION_MARK_READ = "com.filestech.sms.action.NOTIF_MARK_READ"

        /** v1.28.3 — relance d'un envoi en echec, depuis sa notification. */
        const val ACTION_RETRY_SEND = "com.filestech.sms.action.NOTIF_RETRY_SEND"

        /** 2026-11-28 — « Copier 482913 » sur la notification d'un SMS qui annonce un code (cf. [copierLeCode]). */
        const val ACTION_COPY_CODE = "com.filestech.sms.action.NOTIF_COPY_CODE"

        /** 2026-12-18 — « Supprimer » sur la notification d'un message reçu (cf. [supprimer]). */
        const val ACTION_DELETE = "com.filestech.sms.action.NOTIF_DELETE"

        /** Le code à copier, chiffres seuls (cf. `CodeDeVerification`). */
        const val EXTRA_CODE = "extra_code"

        /** Étiquette technique du presse-papiers, jamais affichée. */
        private const val ETIQUETTE_CODE = "code"

        /** Les longueurs que `CodeDeVerification` peut rendre. */
        private val LONGUEURS_DE_CODE = 4..8

        /** Au plus ce temps pour copier, sous les dix secondes de `goAsync` (cf. [copierLeCode]). */
        private const val BUDGET_COPIE_MS = 6_000L

        /** Au plus ce temps pour décider de supprimer, sous les dix secondes de `goAsync` (cf. [supprimer]). */
        private const val BUDGET_SUPPRESSION_MS = 6_000L
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        /**
         * v1.28.12 — la CONVERSATION visee, et non son seul expediteur.
         *
         * Les deux actions resolvaient la conversation par l'ADRESSE, alors que la
         * notification est posee pour la CONVERSATION. Sur un MMS de groupe, les deux ne
         * sont pas la meme chose. Voir [IncomingMessageNotifier] pour ce que cela coutait.
         */
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    }
}
