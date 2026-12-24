package com.filestech.sms.system.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.filestech.sms.MainActivity
import com.filestech.sms.R
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.notification.ConversationNotificationCanceller
import com.filestech.sms.domain.repository.ContactRepository
import com.filestech.sms.domain.settings.LockMode
import com.filestech.sms.domain.settings.NotificationSettings
import com.filestech.sms.domain.settings.NotificationStyle
import com.filestech.sms.domain.settings.PreviewMode
import com.filestech.sms.system.settings.phrasesDeReponse
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IncomingMessageNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val contacts: ContactRepository,
    private val activeConversationTracker: ActiveConversationTracker,
    private val conversationDao: ConversationDao,
    // v1.26.1 (audit H2) — authentifie l'intent d'ouverture de conversation, cf.
    // [NotificationIntentToken]. `MainActivity` est expose : sans ce secret, une app tierce
    // pouvait forger `ACTION_OPEN_CONVERSATION` et forcer l'affichage d'un fil arbitraire.
    private val intentToken: NotificationIntentToken,
    private val sonneries: SonneriesDeConversation,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ConversationNotificationCanceller {

    /** 2026-11-15 (v1.30.1) — sérialise la pose ([notifyIncoming]) et la reconstruction ([reposer]). */
    private val verrouPose = Mutex()

    /**
     * 2026-11-15 (v1.30.1) — pose et reconstruction ([reposer]) passent l'une après l'autre (relecture Claude du
     * 2026-11-15) : un message arrivé pendant qu'on refait les actions aurait été posé avec celles d'avant le
     * changement de verrou, après que la reconstruction l'eut manqué.
     */
    suspend fun notifyIncoming(
        address: String,
        body: String,
        messageId: Long,
        conversationId: Long,
    ) = verrouPose.withLock { poser(address, body, messageId, conversationId) }

    private suspend fun poser(
        address: String,
        body: String,
        messageId: Long,
        conversationId: Long,
    ) = withContext(io) {
        // v1.11.0 — Vault gate. Si la conversation est dans le coffre, on
        // n'affiche AUCUNE notification — ni nom, ni preview, ni heads-up,
        // ni icône silencieuse. Cohérent avec la promesse Vault "les conv
        // déplacées disparaissent ET des notifications". Le badge unread
        // côté Vault reste comptabilisé (via Room) pour le récap à l'ouverture
        // explicite du coffre.
        //
        // Lecture synchrone Room (~1-3 ms) acceptable sur SMS entrant.
        // v1.26.1 (audit H16) — le repli dit désormais « traiter comme SI c'était dans le coffre ».
        //
        // Il disait l'inverse (`false` = « pas dans le coffre ») : toute erreur de lecture Room /
        // SQLCipher — base tenue par une transaction concurrente, I/O disque, base non ouvrable
        // après une réparation — faisait afficher nom de l'expéditeur ET aperçu du corps sur
        // l'écran de verrouillage pour une conversation protégée. La promesse du coffre (« ni
        // nom, ni preview, ni icône ») tombait exactement quand la base allait mal.
        //
        // Le coût du repli sûr est une notification manquée ; le message reste lisible dans
        // l'application. Le coût du repli permissif était l'aperçu d'une conversation du coffre
        // sur un écran verrouillé. Ce n'est pas symétrique.
        // v1.26.1 (audit F1) — une seule lecture sert désormais aux DEUX gardes : coffre et
        // sourdine. `muted` n'était lu par aucun notifier, si bien que mettre une conversation
        // en sourdine n'aurait rien silencié même une fois le geste câblé.
        //
        // Les trois cas sont distingués volontairement, pour ne pas changer la sémantique
        // existante en passant :
        //  - ÉCHEC de lecture  → on ne notifie pas (repli sûr, cf. audit H16 ci-dessus) ;
        //  - conversation ABSENTE → on notifie, comportement d'origine (`?.inVault == true`
        //    rendait `false` dans ce cas) ;
        //  - `inVault` ou `muted` → on ne notifie pas.
        val convResult = runCatching { conversationDao.findById(conversationId) }
        if (convResult.isFailure) {
            Timber.w(
                convResult.exceptionOrNull(),
                "IncomingMessageNotifier: conversation lookup failed, suppressing notification",
            )
            return@withContext
        }
        val conv = convResult.getOrNull()
        val inVault = conv?.inVault == true
        val muted = conv?.muted == true
        if (muted) return@withContext
        // v1.11.0 audit S3 — pas de log explicite "conv #N suppressed in vault"
        // pour éviter qu'un ReleaseTree mal configuré (Crashlytics bêta, OEM
        // logcat persistant) corrèle le conversationId avec le fait qu'il
        // s'agit d'une conv vault. Le silence du return suffit côté debug.
        if (inVault) return@withContext

        // Resolve the contact name so the notification shows "Marie" instead of "+33612345678".
        // Falls back gracefully if READ_CONTACTS is denied or no match exists.
        // 2026-12-01 — le même nom dit aussi si l'expéditeur est un contact, comme dans la conversation (`Expediteur`).
        val nomDeContact = runCatching { contacts.lookupByPhone(address)?.displayName }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        val senderName = nomDeContact ?: address
        // v1.6.1 (audit PERF-11) — on évite `flow.first()` sur chaque SMS entrant (ouverture
        // DataStore + désérialisation, 5-15 ms sous charge, notification retardée d'autant).
        //
        // v1.27.2 — mais on ne peut PAS se contenter de `settings.state.value` ici. Ce
        // `StateFlow` démarre sur `AppSettings()` et s'hydrate depuis DataStore de façon
        // asynchrone : tant que la première émission n'est pas arrivée, il rend les valeurs PAR
        // DÉFAUT. Or un SMS entrant réveille très souvent un processus qui VIENT de naître —
        // c'est même le cas nominal quand le téléphone dort. Le défaut par défaut le plus grave
        // est `previewMode = ALWAYS` : l'aperçu du message s'affichait sur l'écran de
        // verrouillage de quelqu'un qui avait explicitement choisi de le masquer. Le réglage
        // tombait exactement dans la situation contre laquelle il existe.
        //
        // [hydratedOrNull] garde le chemin chaud à coût nul et ne paie la lecture qu'une fois
        // par démarrage à froid. Même famille de défaut que celui corrigé dans
        // [com.filestech.sms.system.scheduler.SafetyCallWorker].
        val reglages = settings.hydratedOrNull()
        val notifSettings = reglages?.notifications ?: FALLBACK_NOTIFICATIONS
        // 2026-11-15 (v1.30.1) — avec le verrou de l'app, « Marquer comme lu » n'agit que sur un téléphone
        // déverrouillé (cf. `NotificationActionReceiver.refuseeSousVerrou`) : Android fait déverrouiller
        // d'abord quand on le touche depuis l'écran de verrouillage. Réglages illisibles : on l'exige.
        val verrouApp = verrouAppActif(reglages)
        if (!notifSettings.enabled) return@withContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) return@withContext
        }

        // v1.8.0 (bug 3 fix) — route vers le canal silent quand l'utilisateur a
        // explicitement choisi `NotificationStyle.SILENT` dans Paramètres →
        // Notifications. Le canal silent est IMPORTANCE_LOW → pas de heads-up,
        // son masqué par le système. L'utilisateur garde l'icône de notif dans
        // le shade (utile pour ne pas rater un message) mais sans dérangement
        // sonore ni visuel intrusif.
        //
        // Pour `BANNER` (Heads-up désactivé mais son conservé), on reste sur le
        // canal HIGH mais on coupe le son côté NotificationCompat — Android
        // tente d'afficher un heads-up pour les notifs HIGH "qui font du bruit",
        // donc en désamorçant le son on neutralise effectivement le pop-up tout
        // en conservant le badge + icône shade. Compromis volontairement
        // documenté dans le toggle UI ([R.string.settings_notif_style_banner_hint]).
        // v1.28.12 — ce renvoi nommait `settings_notif_style_desc`, une chaîne qui n'était
        // rendue nulle part : le compromis était donc « documenté » dans un texte que
        // personne ne voyait. C'est `settings_notif_style_banner_hint` qui le décrit à
        // l'écran, et la chaîne orpheline a été retirée des cinq langues.
        // v1.28.13 — table partagée avec la bannière des Réglages, qui vérifie CE canal.
        // 2026-12-24 — la sonnerie choisie pour cette conversation l'emporte sur le style général, « Silencieux »
        // compris ; la sourdine, elle, est déjà passée plus haut.
        val channelId = sonneries.canalExistant(conv?.notificationChannelId) ?: canalDesMessages(notifSettings.style)

        // Audit F15: the legacy "WHEN_UNLOCKED" branch leaked the body in setContentText on some
        // OEMs that disregarded VISIBILITY_PRIVATE.
        //
        // 2026-12-18 (PR #168, Andrew Alexander) — but redacting the body for WHEN_UNLOCKED too meant the real text
        // never reached the notification: it read "New message" even with the phone unlocked, and "Only after
        // unlock" behaved exactly like "Never". WHEN_UNLOCKED now carries the real body as VISIBILITY_SECRET (cf.
        // [visibiliteDuMessage]): no secure lock screen shows it, the shade does once the phone is unlocked. NEVER
        // keeps the placeholder.
        val mode = notifSettings.previewMode
        val hidePreview = mode == PreviewMode.NEVER
        // L'aperçu montré sur l'écran VERROUILLÉ : « Copier le code » et « Supprimer » en dépendent (inchangé).
        val apercuMontre = mode == PreviewMode.ALWAYS
        val redactedPreview = context.getString(R.string.notif_preview_hidden_content)
        val visiblePreview = if (hidePreview) redactedPreview else body
        // 2026-11-28 — le code d'un SMS de vérification, pour « Copier 482913 » ; seulement quand l'aperçu est
        // montré (la notification affiche alors déjà le code, le bouton ne révèle rien de plus), et à partir
        // d'Android 13 (cf. [copieDuCodeProposee]).
        val code = if (!apercuMontre || !copieDuCodeProposee()) null else CodeDeVerification.dans(body)
        // 2026-12-01 (décision de Patrice : « seulement si suspect ») — un SMS signalé, ou dont un lien déguise son
        // adresse, n'a pas les actions qu'Android génère (puce « Ouvrir le lien », réponses suggérées) : elles
        // ouvriraient le navigateur sans le garde-fou de la conversation. Même réglage que la détection des arnaques ;
        // illisible, on la tient pour active.
        val sansActionsDuSysteme = reglages?.security?.smishingDetectionEnabled != false &&
            runCatching {
                com.filestech.sms.domain.smishing.LienTouche.notificationSansActionsDuSysteme(
                    corps = body,
                    expediteur = com.filestech.sms.domain.smishing.Expediteur.de(address, nomDeContact != null),
                    liens = com.filestech.sms.ui.components.ciblesDesLiens(body),
                )
            }.getOrDefault(false)

        val person = Person.Builder().setName(senderName).setKey(address).build()
        val notificationId = stableNotificationId(messageId)

        val openIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_CONVERSATION)
                .putExtra(EXTRA_ADDRESS, address)
                .putExtra(EXTRA_MESSAGE_ID, messageId)
                // v1.8.0 (bug 4 fix) — on passe le `conversationId` en extra pour
                // que MainActivity.handleSharedIntent puisse le déposer dans
                // PendingNavHolder sans avoir à résoudre `address → conversationId`
                // de manière asynchrone (qui aurait nécessité une requête Room
                // côté MainActivity, source potentielle de race avec l'import).
                .putExtra(EXTRA_CONVERSATION_ID, conversationId)
                .putExtra(NotificationIntentToken.EXTRA_NAV_TOKEN, intentToken.current())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // v1.3.9 — si l'utilisateur est ACTUELLEMENT en train de regarder cette
        // conversation au foreground (cf. [ActiveConversationTracker]), on pose
        // quand même la notification (son + heads-up éphémère = signal sonore
        // préservé : le user "entend" le nouveau message) mais on demande à Android
        // de la cancel automatiquement après [ACTIVE_CONV_TIMEOUT_MS] ms — l'icone
        // ne persiste pas dans le shade puisque l'utilisateur voit déjà le message
        // arriver en temps réel dans la conv ouverte. `setTimeoutAfter` est l'API
        // officielle Android 8+ (API 26+, dans notre minSdk) pour ce besoin précis,
        // sans timer/coroutine custom côté app (Android s'en charge atomiquement).
        val isActiveConversation = activeConversationTracker.isActive(conversationId)

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_message)
            .setContentTitle(senderName)
            .setContentText(visiblePreview)
            .setStyle(
                // v1.6.1 (audit SEC-01) — Passe `visiblePreview` (redacté quand
                // `previewMode` est NEVER / WHEN_UNLOCKED) au lieu de `body` brut.
                // L'ancien code laissait fuiter le contenu via `MessagingStyle.Message`
                // sur certains OEMs (Xiaomi MIUI / HyperOS, Samsung One UI < 5) qui
                // ignorent `VISIBILITY_SECRET` pour MessagingStyle. Désormais le body
                // sensible n'est exposé QUE quand l'utilisateur a explicitement choisi
                // PreviewMode.ALWAYS.
                // 2026-12-18 — et WHEN_UNLOCKED, en VISIBILITY_SECRET, avec une version publique
                // sans le texte pour un écran verrouillé qui ignorerait SECRET (cf. plus bas).
                NotificationCompat.MessagingStyle(person).addMessage(
                    NotificationCompat.MessagingStyle.Message(
                        visiblePreview,
                        System.currentTimeMillis(),
                        person,
                    ),
                ),
            )
            // v1.28.3 (audit global D-02) — la table vit dans la politique commune, les deux
            // notificateurs d'échec la lisent aussi. 2026-12-18 — sauf WHEN_UNLOCKED : cf. [visibiliteDuMessage].
            .setVisibility(visibiliteDuMessage(mode))
            .also { b ->
                // 2026-12-18 (PR #168, Andrew Alexander) — pour un écran verrouillé qui ignorerait SECRET (cf.
                // [versionPublique]). Android ne l'affiche pas, lui.
                if (mode == PreviewMode.WHEN_UNLOCKED) b.setPublicVersion(versionPublique(channelId))
            }
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAllowSystemGeneratedContextualActions(!sansActionsDuSysteme)
            // v1.3.3 bug #6 — Z4 audit fix : on N'utilise PAS `setGroup(...)` (qui peut
            // créer un summary phantome sur OneUI/MIUI et complique le cleanup). À la
            // place, on poste les notifs avec un TAG dérivé du conversationId. Lookup
            // côté [cancelAllForConversation] = `for (sbn in activeNotifications)
            // if (sbn.tag == tag) nm.cancel(tag, sbn.id)`. Simple, fiable, pas de
            // summary à gérer.
            .also { b ->
                // 2026-11-15 (v1.30.1) — les actions dépendent du verrou de l'app (cf. [ajouterActions]),
                // et l'identité reste dans la notification pour pouvoir les refaire quand il change.
                val identite = IdentiteNotif(
                    address,
                    messageId,
                    notificationId,
                    conversationId,
                    code,
                    texteMontre = !hidePreview,
                )
                // 2026-12-06 — et les réponses rapides, proposées sous « Répondre ».
                val phrases = phrasesDeReponse(context, reglages?.sending?.quickReplies)
                val voulues = Voulu(
                    verrouApp = verrouApp,
                    reponseActivee = notifSettings.inlineReply,
                    suppressionActivee = notifSettings.deleteAction,
                    mode = mode,
                    sousTexte = null,
                    phrases = phrases,
                )
                ajouterActions(b, identite, voulues)
                b.addExtras(identite.versExtras())
                if (isActiveConversation) {
                    b.setTimeoutAfter(ACTIVE_CONV_TIMEOUT_MS)
                }
                // v1.8.0 (bug 3 fix) — mode BANNER : neutralise le son côté notif
                // pour empêcher Android d'inférer un heads-up. Le canal reste HIGH
                // (conservé pour ne pas perturber les users en HEADS_UP existants),
                // mais sans son la notif retombe à un simple badge dans le shade.
                // En SILENT, le canal LOW se charge déjà de masquer son + heads-up,
                // donc pas besoin de setSound ici.
                if (notifSettings.style == NotificationStyle.BANNER) {
                    b.setSound(null)
                    b.setDefaults(0)
                }
            }
            .build()
        // Z4 audit fix — tag-based notif : permet à `cancelAllForConversation` de
        // tout cancel via `nm.cancel(tag, id)` sans toucher à un éventuel summary.
        NotificationManagerCompat.from(context).notify(
            conversationTag(conversationId),
            notificationId,
            notif,
        )
    }

    /**
     * Maps a Room message id to a unique notification id.
     *
     * Audit F38 avait corrigé un `msgId.toInt().or(1)` qui collisionnait un message sur deux —
     * mais le remède, `hash or BASE_TAG`, **collisionnait à son tour**, et c'est ce qu'a relevé
     * la relecture externe (F19).
     *
     * `or 0x10000` force le bit 16 : `1` et `65537` rendaient tous deux `65537`, et plus
     * généralement toute paire `(n, n xor 0x10000)` se confondait. Le `or` détruisait de
     * l'information pour une raison — ne jamais rendre `0`, que le système écarterait — qu'un
     * simple remplacement du seul cas `0` traite sans rien perdre.
     *
     * v1.28.3 — la collision d'AFFICHAGE était bornée (la notification porte un tag de
     * conversation), mais l'identifiant sert aussi de `requestCode` aux `PendingIntent` des
     * actions, où la conséquence était tout autre. Cf. [buildReplyAction].
     */
    private fun stableNotificationId(messageId: Long): Int = notificationIdFor(messageId)

    /**
     * 2026-11-15 (v1.30.1) — **les actions d'une notification de message, selon le verrou de l'app.**
     *
     * Sous verrou, « Répondre » n'est plus proposé (décision de Patrice du 2026-11-15) : le receveur refuse
     * toute réponse tant que l'app est verrouillée — un téléphone tenu par un tiers ne doit pas envoyer au nom
     * de son propriétaire —, et avec le verrou l'app l'est presque toujours quand une notification arrive. Le
     * bouton invitait donc à taper un texte perdu sans un mot. « Marquer comme lu », lui, reste ; il exige
     * alors le déverrouillage du TÉLÉPHONE (cf. [buildMarkReadAction]).
     */
    private fun ajouterActions(b: NotificationCompat.Builder, id: IdentiteNotif, voulu: Voulu) {
        actionsVoulues(id, voulu).forEach { b.addAction(it) }
    }

    /** L'ordre et le plafond de trois sont décidés par [actionsDeMessage] ; ici, chacune est construite. */
    private fun actionsVoulues(id: IdentiteNotif, voulu: Voulu) = actionsDeMessage(
        copier = id.code != null,
        repondre = reponseProposee(voulu.reponseActivee, voulu.verrouApp),
        // 2026-12-18 (relecture Claude de la 1.35.0) — et seulement si la notification montre le message : posée en
        // « Jamais », elle ne dit que « Nouveau message », et le passage à « Toujours » ne le lui rend pas.
        supprimer = suppressionProposee(
            voulu.suppressionActivee,
            voulu.verrouApp,
            voulu.apercuMontre && id.texteMontre,
        ),
    ).mapNotNull { action ->
        when (action) {
            ActionDeMessage.COPIER -> id.code?.let { buildCopyCodeAction(id, it) }
            ActionDeMessage.REPONDRE ->
                buildReplyAction(id.address, id.messageId, id.notificationId, id.conversationId, voulu.phrases)
            ActionDeMessage.SUPPRIMER -> buildDeleteAction(id)
            ActionDeMessage.MARQUER_LU ->
                buildMarkReadAction(id.address, id.messageId, id.notificationId, id.conversationId, voulu.verrouApp)
        }
    }

    /**
     * Notification posée par une version antérieure (sans [IdentiteNotif]) : ses actions ne peuvent pas être
     * reconstruites, mais elles peuvent être DURCIES. Sous verrou, les actions à saisie (« Répondre ») tombent et les
     * autres exigent le déverrouillage du téléphone ; hors verrou, elles restent telles quelles.
     */
    private fun actionsAncienneVersion(
        n: android.app.Notification,
        verrouApp: Boolean,
    ): List<NotificationCompat.Action> {
        val actuelles = actionsDe(n)
        if (!verrouApp) return actuelles
        return actuelles
            .filter { it.remoteInputs.isNullOrEmpty() }
            .map { NotificationCompat.Action.Builder(it).setAuthenticationRequired(true).build() }
    }

    private fun actionsDe(n: android.app.Notification): List<NotificationCompat.Action> =
        (0 until NotificationCompat.getActionCount(n)).mapNotNull { NotificationCompat.getAction(n, it) }

    /**
     * 2026-11-15 (v1.30.1) — met les actions des notifications de message AFFICHÉES en accord avec le verrou de l'app
     * et le réglage « Répondre depuis la notification ».
     *
     * Les actions d'une notification sont figées à sa pose. Une notification posée verrou désactivé gardait donc
     * « Répondre » — refusé ensuite sans un mot — et un « Marquer comme lu » qui, touché depuis l'écran de
     * verrouillage, ne faisait pas demander le code du téléphone : le receveur le refusait, en silence.
     *
     * Appelé par `MainApplication` à CHAQUE valeur lue sur le stockage, la première comprise (une notification
     * d'avant un redémarrage, ou posée quand les réglages étaient illisibles, y est remise d'aplomb) ; les valeurs
     * sont celles de l'émission, pas une relecture qui pourrait être en retard (relecture Claude du 2026-11-15).
     * Ne repose que ce qui change : Android jette les mises à jour d'une application au-delà de quelques par
     * seconde, sans le dire.
     *
     * 2026-12-18 (relecture GPT de la 1.35.0) — et leur visibilité sur l'écran verrouillé, d'après [modeApercu] : un
     * aperçu rendu plus strict après la pose laissait lisible, sur l'écran verrouillé, une notification posée en
     * PUBLIC.
     */
    suspend fun reappliquerActions(
        verrouApp: Boolean,
        reponseActivee: Boolean,
        suppressionActivee: Boolean,
        modeApercu: PreviewMode,
    ) = withContext(io) {
        val voulu = Voulu(
            verrouApp = verrouApp,
            reponseActivee = reponseActivee,
            suppressionActivee = suppressionActivee,
            mode = modeApercu,
            sousTexte = null,
        )
        reposer(voulu) { true }
    }

    /**
     * 2026-11-15 (v1.30.1) — un geste vient d'être refusé sous verrou ([motif]) : la notification est reposée avec
     * les actions du moment et une ligne qui dit pourquoi. Sans cela, une réponse refusée laissait l'indicateur
     * d'envoi tourner sans fin, et le texte disparaissait sans explication.
     */
    suspend fun signalerRefus(conversationId: Long, notificationId: Int, motif: MotifRefus) = withContext(io) {
        val reglages = settings.hydratedOrNull()
        val notifications = reglages?.notifications ?: FALLBACK_NOTIFICATIONS
        val tag = conversationTag(conversationId)
        val voulu = Voulu(
            verrouApp = verrouAppActif(reglages),
            reponseActivee = notifications.inlineReply,
            suppressionActivee = notifications.deleteAction,
            mode = notifications.previewMode,
            sousTexte = context.getString(motif.texte),
            // 2026-12-01 (relecture adverse) — « Répondre » reste offert après un refus de code : un second refus
            // identique ne changerait rien à la notification, qui ne serait pas reposée, et l'indicateur d'envoi
            // tournerait sans fin. La repose, seule, l'arrête.
            forcer = motif == MotifRefus.CODE,
        )
        reposer(voulu) { it.tag == tag && it.id == notificationId }
    }

    /**
     * Repose chaque notification de message affichée que [cible] retient, à l'identique hormis les actions, la
     * ligne de [motif] (effacée quand il n'y en a pas : un « verrouillée » ne doit pas survivre au déverrouillage) et
     * la visibilité sur l'écran verrouillé, qui suit le réglage d'aperçu du moment.
     *
     * - La copie (`NotificationCompat.Builder(context, notification)`) reprend canal, style, texte et délai ;
     *   `setOnlyAlertOnce` évite un second son. Le texte, lui, n'est pas refait : passé à « Jamais », une
     *   notification posée en « Toujours » garde son texte dans le volet, mais plus sur l'écran verrouillé (SECRET).
     * - Une notification disparue entre-temps (lue ailleurs, effacée) ne doit pas revenir : sa présence est revérifiée
     *   juste avant, sans suspension.
     * - Conversation passée au Coffre : la notification est RETIRÉE (promesse du Coffre). En sourdine ou illisible :
     *   on n'y touche pas.
     * - Une pose par [INTERVALLE_REPOSE_MS] au plus, sous le même verrou que [notifyIncoming].
     */
    private suspend fun reposer(
        voulu: Voulu,
        cible: (android.service.notification.StatusBarNotification) -> Boolean,
    ) = verrouPose.withLock {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withLock
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return@withLock
        val actives = runCatching { nm.activeNotifications.toList() }.getOrDefault(emptyList())
        // 2026-12-06 — les réponses rapides du moment : l'action « Répondre » reconstruite les garde.
        val phrases = phrasesDeReponse(context, settings.hydratedOrNull()?.sending?.quickReplies)
        var reposees = 0
        for (sbn in actives) {
            if (cible(sbn) && reposerUne(nm, sbn, voulu.copy(phrases = phrases), attendre = reposees > 0)) reposees++
        }
    }

    /**
     * Ce que la reconstruction doit obtenir : l'état du verrou, le réglage de réponse, le réglage d'aperçu, la
     * ligne de refus. 2026-11-28 (relectures Claude et GPT) — [apercuMontre] : passé à « masqué » après la pose, le
     * réglage retire « Copier » ET le code rangé dans les extras, que lirait un service d'écoute des notifications.
     */
    private data class Voulu(
        val verrouApp: Boolean,
        val reponseActivee: Boolean,
        /** 2026-12-18 — le réglage « Supprimer » sur la notification (cf. [suppressionProposee]). */
        val suppressionActivee: Boolean,
        /** 2026-12-18 — le réglage d'aperçu entier : il décide aussi de la visibilité (cf. [visibiliteDuMessage]). */
        val mode: PreviewMode,
        val sousTexte: String?,
        /** Reposer même si rien n'a changé : seule la repose arrête l'indicateur d'une réponse refusée. */
        val forcer: Boolean = false,
        /** 2026-12-06 — les réponses rapides proposées sous « Répondre », lues par [reposer]. */
        val phrases: List<String> = emptyList(),
    ) {
        /** L'aperçu ne paraît sur l'écran verrouillé qu'en « Toujours » : « Copier » et « Supprimer » en dépendent. */
        val apercuMontre: Boolean get() = mode == PreviewMode.ALWAYS

        /** La version d'écran verrouillé n'existe qu'en « Uniquement après déverrouillage » (cf. [versionPublique]). */
        val avecVersionPublique: Boolean get() = mode == PreviewMode.WHEN_UNLOCKED
    }

    /** @return vrai si [sbn] a été reposée. Cf. [reposer]. */
    private suspend fun reposerUne(
        nm: NotificationManager,
        sbn: android.service.notification.StatusBarNotification,
        voulu: Voulu,
        attendre: Boolean,
    ): Boolean {
        val conversation = conversationIdDuTag(sbn.tag)
            ?.let { id -> runCatchingCancellable { conversationDao.findById(id) }.getOrNull() }
            ?: return false
        if (conversation.inVault) {
            runCatching { nm.cancel(sbn.tag, sbn.id) }
            return false
        }
        val id = IdentiteNotif.depuis(sbn.notification.extras)
            ?.let { if (voulu.apercuMontre && copieDuCodeProposee()) it else it.copy(code = null) }
        val actions = if (id != null) {
            actionsVoulues(id, voulu)
        } else {
            actionsAncienneVersion(sbn.notification, voulu.verrouApp)
        }
        if (conversation.muted || (!voulu.forcer && rienAChanger(sbn.notification, actions, voulu))) {
            return false
        }
        if (attendre) delay(INTERVALLE_REPOSE_MS)
        val toujoursAffichee = runCatching { nm.activeNotifications.any { it.key == sbn.key } }.getOrDefault(false)
        if (toujoursAffichee) {
            // Pas de `setSilent` : NotificationCompat le réalise en rangeant la notification dans un GROUPE, ce que
            // ces notifications évitent exprès (résumé fantôme sur One UI / MIUI, cf. la pose).
            val b = NotificationCompat.Builder(context, sbn.notification)
                .clearActions()
                .setOnlyAlertOnce(true)
                .setSubText(voulu.sousTexte)
                // 2026-12-18 (relecture GPT de la 1.35.0) — la visibilité du réglage du moment, pas celle de la pose.
                .setVisibility(visibiliteDuMessage(voulu.mode))
                .setPublicVersion(
                    if (voulu.avecVersionPublique) versionPublique(sbn.notification.channelId) else null,
                )
            // 2026-12-01 — un SMS suspect garde, reposé, le refus des actions générées par Android (cf. la pose).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                b.setAllowSystemGeneratedContextualActions(sbn.notification.allowSystemGeneratedContextualActions)
            }
            actions.forEach { b.addAction(it) }
            if (id?.code == null) IdentiteNotif.retirerCode(b.extras)
            runCatching { nm.notify(sbn.tag, sbn.id, b.build()) }
                .onFailure { Timber.w(it, "Notification de message non reposee") }
        }
        return toujoursAffichee
    }

    /**
     * Mêmes actions (libellé, saisie, et déverrouillage exigé là où Android le porte), même ligne, même visibilité et
     * même présence d'une version d'écran verrouillé : rien à faire.
     */
    private fun rienAChanger(
        n: android.app.Notification,
        voulues: List<NotificationCompat.Action>,
        voulu: Voulu,
    ): Boolean {
        return signature(actionsDe(n)) == signature(voulues) &&
            NotificationCompat.getSubText(n)?.toString() == voulu.sousTexte &&
            n.visibility == visibiliteDuMessage(voulu.mode) &&
            (n.publicVersion != null) == voulu.avecVersionPublique
    }

    /**
     * 2026-12-18 (PR #168, Andrew Alexander ; relecture GPT de la 1.35.0) — ce qu'un écran verrouillé qui ignorerait
     * VISIBILITY_SECRET montrerait d'un message en « Uniquement après déverrouillage » : « Nouveau message », sans le
     * texte, sans actions, et sans l'expéditeur. Le réglage promet que rien ne paraît sur l'écran verrouillé ; le nom
     * d'un correspondant y serait de trop (même règle que [CorrespondentVisibilityPolicy] : aperçu masqué,
     * correspondant anonyme). Android, lui, ne l'affiche pas : SECRET n'y montre rien.
     */
    private fun versionPublique(canal: String): android.app.Notification =
        NotificationCompat.Builder(context, canal)
            .setSmallIcon(R.drawable.ic_notification_message)
            .setContentText(context.getString(R.string.notif_preview_hidden_content))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

    private fun signature(actions: List<NotificationCompat.Action>) = actions.map {
        Triple(
            it.title?.toString(),
            !it.remoteInputs.isNullOrEmpty(),
            // Avant Android 12, la notification postée ne garde pas ce drapeau : le comparer y ferait tout reposer.
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.isAuthenticationRequired,
        )
    }

    /**
     * v1.28.3 (F19) — donne à chaque action de notification une IDENTITÉ propre.
     *
     * `PendingIntent.filterEquals` **ignore les extras**. Deux actions dont l'`Intent` ne diffère
     * que par ses `putExtra` sont donc le même `PendingIntent` aux yeux du système, et
     * `FLAG_UPDATE_CURRENT` réécrit les extras du premier avec ceux du second. L'identité ne
     * tenait ici qu'au `requestCode`, dérivé de [stableNotificationId] — qui collisionnait.
     *
     * Conséquence concrète, et c'est la seule qui compte : `NotificationActionReceiver` lit
     * l'adresse du destinataire dans ces extras. Une réponse tapée depuis l'ancienne
     * notification pouvait donc **partir à quelqu'un d'autre**.
     *
     * Un `data` distinct par (action, message) fait porter l'identité par `filterEquals`
     * lui-même, sans dépendre du `requestCode`. L'`Intent` est explicite (composant posé, aucun
     * `intent-filter` au manifeste) : ce `data` ne change que l'identité, jamais le routage.
     */
    private fun identiteAction(action: String, messageId: Long): android.net.Uri =
        "smstech://notification/$action/$messageId".toUri()

    private fun buildReplyAction(
        address: String,
        messageId: Long,
        notificationId: Int,
        conversationId: Long,
        phrases: List<String>,
    ): NotificationCompat.Action {
        val remoteInput = RemoteInput.Builder(KEY_REPLY)
            .setLabel(context.getString(R.string.notif_reply_label))
            // 2026-12-06 — les réponses rapides de l'utilisateur, en boutons sous la notification : une phrase
            // touchée arrive au receveur comme un texte tapé (même clé), et part par le même chemin.
            .apply { if (phrases.isNotEmpty()) setChoices(phrases.toTypedArray<CharSequence>()) }
            .build()
        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            // Audit F8: clamp the intent to our component so even with an action collision
            // (matching string), no other app can receive it.
            component = ComponentName(context, NotificationActionReceiver::class.java)
            action = NotificationActionReceiver.ACTION_REPLY
            `package` = context.packageName
            // v1.28.3 (F19) — l'identite du PendingIntent, que les extras ne portent PAS.
            data = identiteAction("reply", messageId)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            // ⚠️ v1.28.12 — la CONVERSATION, pas seulement l'expéditeur. L'intent d'OUVERTURE
            // le porte depuis la v1.8.0 (« bug 4 fix ») ; ses deux jumeaux d'action ne l'ont
            // jamais reçu, et ils résolvaient donc la conversation par l'ADRESSE. Sur un MMS
            // de groupe, la notification est posée pour le GROUPE : répondre partait au seul
            // expéditeur, la ligne miroir s'écrivait dans un fil 1-à-1, la notification —
            // étiquetée par l'id du groupe — ne se fermait pas, et « marquer comme lu » pouvait
            // CRÉER une conversation vide. Relevé par un audit de motifs le 2026-09-17.
            putExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, conversationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            notificationId.xor(REPLY_REQUEST_SALT),
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_notification_reply,
            context.getString(R.string.notif_reply_label),
            pi,
        ).addRemoteInput(remoteInput).setAllowGeneratedReplies(true).build()
    }

    /**
     * 2026-11-28 — **« Copier 482913 »**, sur la notification d'un SMS qui annonce un code (cf. [CodeDeVerification]).
     *
     * Le code voyage dans l'`Intent` de l'action, que seule l'app peut lire (`PendingIntent` immuable, composant
     * posé), et non dans un texte relu ensuite. L'action exige TOUJOURS le déverrouillage du téléphone, verrou de
     * l'app ou non : depuis l'écran de verrouillage, le code ne sort pas (cf.
     * `NotificationActionReceiver.copierLeCode`).
     */
    private fun buildCopyCodeAction(id: IdentiteNotif, code: String): NotificationCompat.Action {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            component = ComponentName(context, NotificationActionReceiver::class.java)
            action = NotificationActionReceiver.ACTION_COPY_CODE
            `package` = context.packageName
            // Cf. [identiteAction] : distincte de celles de la réponse et du « lu ».
            data = identiteAction("copy", id.messageId)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, id.address)
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, id.messageId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, id.notificationId)
            putExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, id.conversationId)
            putExtra(NotificationActionReceiver.EXTRA_CODE, code)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            id.notificationId.xor(COPY_CODE_REQUEST_SALT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_notification_copy,
            context.getString(R.string.notif_copy_code_label, code),
            pi,
        ).setAuthenticationRequired(true).build()
    }

    private fun buildMarkReadAction(
        address: String,
        messageId: Long,
        notificationId: Int,
        conversationId: Long,
        authentificationRequise: Boolean,
    ): NotificationCompat.Action {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            component = ComponentName(context, NotificationActionReceiver::class.java)
            action = NotificationActionReceiver.ACTION_MARK_READ
            `package` = context.packageName
            // v1.28.3 (F19) — cf. [identiteAction] : distincte de celle de la reponse.
            data = identiteAction("read", messageId)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, messageId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            // ⚠️ v1.28.12 — la CONVERSATION, pas seulement l'expéditeur. L'intent d'OUVERTURE
            // le porte depuis la v1.8.0 (« bug 4 fix ») ; ses deux jumeaux d'action ne l'ont
            // jamais reçu, et ils résolvaient donc la conversation par l'ADRESSE. Sur un MMS
            // de groupe, la notification est posée pour le GROUPE : répondre partait au seul
            // expéditeur, la ligne miroir s'écrivait dans un fil 1-à-1, la notification —
            // étiquetée par l'id du groupe — ne se fermait pas, et « marquer comme lu » pouvait
            // CRÉER une conversation vide. Relevé par un audit de motifs le 2026-09-17.
            putExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, conversationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            notificationId.xor(MARK_READ_REQUEST_SALT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_notification_check,
            context.getString(R.string.notif_mark_read_label),
            pi,
        )
            // API 31+ ; ignoré avant, où le receveur refuse seul quand le téléphone est verrouillé.
            .setAuthenticationRequired(authentificationRequise)
            .build()
    }

    /**
     * 2026-12-18 (courriel du 17-12) — **« Supprimer »** : efface le message que la notification annonce, sans
     * confirmation (le réglage le dit). Le déverrouillage du TÉLÉPHONE est toujours exigé, verrou de l'app ou non :
     * depuis l'écran de verrouillage, rien ne s'efface (le receveur le revérifie, cf.
     * `NotificationActionReceiver.supprimer`). Proposée seulement selon [suppressionProposee].
     */
    private fun buildDeleteAction(id: IdentiteNotif): NotificationCompat.Action {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            component = ComponentName(context, NotificationActionReceiver::class.java)
            action = NotificationActionReceiver.ACTION_DELETE
            `package` = context.packageName
            // Cf. [identiteAction] : distincte de celles de la réponse, du « lu » et de la copie.
            data = identiteAction("delete", id.messageId)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, id.address)
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, id.messageId)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, id.notificationId)
            putExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, id.conversationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            id.notificationId.xor(DELETE_REQUEST_SALT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_notification_delete,
            context.getString(R.string.action_delete),
            pi,
        ).setAuthenticationRequired(true).build()
    }

    /**
     * v1.28.6 — remplace un `cancel(messageId: Long)` qui était **mort ET faux**.
     *
     * Il annulait par `nm.cancel(id)`, sans tag, alors que tout est posté avec tag (cf. le
     * `notify` ci-dessus) : il ne pouvait rien annuler. Aucun appelant, ni dans le source ni
     * dans les tests — donc aucun défaut observable, mais un piège posé pour qui l'aurait
     * câblé en croyant tenir la suppression d'un message. Celle-ci le tient : même tag qu'à la
     * pose, même identité que [cancelAllForConversation] emploie.
     */
    override fun cancelForMessage(conversationId: Long, messageId: Long) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
            ?: return
        runCatching { nm.cancel(conversationTag(conversationId), stableNotificationId(messageId)) }
            .onFailure { Timber.w(it, "cancelForMessage: %d", messageId) }
    }

    /** v1.28.7 — voir [ConversationNotificationCanceller.cancelForMessages]. */
    override fun cancelForMessages(messagesByConversation: Map<Long, Collection<Long>>) {
        if (messagesByConversation.isEmpty()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
            ?: return
        runCatching {
            val actives = nm.activeNotifications.map { it.tag to it.id }
            for ((tag, id) in notificationsToCancel(actives, messagesByConversation)) nm.cancel(tag, id)
        }.onFailure { Timber.w(it, "cancelForMessages") }
    }

    /**
     * v1.3.3 bug #6 — cancel TOUTES les notifications affichées qui appartiennent à la
     * conversation [conversationId]. Appelé depuis `ConversationRepositoryImpl.markRead`
     * pour que l'ouverture de la thread depuis l'app efface le pavé de notifs cumulées
     * (qui n'était précédemment effacé QUE par les actions Reply / MarkAsRead émises
     * directement depuis la notif).
     *
     * Z4 audit fix — implémentation **tag-based** : chaque notif est postée avec
     * `tag = conversationTag(id)`. Cancel = itère `activeNotifications`, filtre par
     * tag, `nm.cancel(tag, id)`. Pas de `setGroup` → pas de risque de summary phantome
     * non-cancellé sur OneUI/MIUI. Pas de cache RAM (qui se viderait au kill process
     * et raterait les notifs déposées en background) — on demande au système la liste
     * à chaque appel.
     */
    override fun cancelAllForConversation(conversationId: Long) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
            ?: return
        val tag = conversationTag(conversationId)
        runCatching {
            for (sbn in nm.activeNotifications) {
                // 2026-12-04 — et l'échec d'envoi d'un message de cette conversation, sans étiquette (cf.
                // [OutgoingFailureNotifier.estUnEchecDEnvoiDe]) : il restait après le passage au Coffre.
                if (sbn.tag == tag || OutgoingFailureNotifier.estUnEchecDEnvoiDe(sbn, conversationId)) {
                    nm.cancel(sbn.tag, sbn.id)
                }
            }
        }
    }

    /**
     * v1.3.3 — tag stable pour toutes les notifs d'une conversation donnée. Inclut le
     * préfixe `com.filestech.sms.conv.` pour rendre le tag auto-explicatif dans les
     * outils debug (`dumpsys notification`) et éviter toute collision avec d'éventuels
     * tags posés par d'autres composants futurs.
     */
    private fun conversationTag(conversationId: Long): String = conversationTagFor(conversationId)

    companion object {
        const val KEY_REPLY = "key_reply_text"

        /**
         * v1.8.0 (bug 4 fix) — constantes partagées avec [com.filestech.sms.MainActivity]
         * et les tests, pour éviter la duplication littérale source de bugs (typo
         * silencieuse type "OPEN_CONVERSARTION" → handler jamais déclenché, etc.).
         */
        const val ACTION_OPEN_CONVERSATION = "com.filestech.sms.OPEN_CONVERSATION"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_MESSAGE_ID = "messageId"
        const val EXTRA_CONVERSATION_ID = "conversationId"

        /**
         * v1.27.2 — réglages retenus quand DataStore reste **illisible**
         * ([SettingsRepository.hydratedOrNull] rend `null` après ses reprises).
         *
         * Ce n'est PAS `NotificationSettings()` : les défauts du constructeur sont taillés pour
         * un premier lancement confortable, pas pour un repli. Ici chaque champ est choisi par
         * le sens dans lequel il échoue :
         *
         *  - `previewMode = NEVER` — masquer un aperçu que l'utilisateur voulait voir est une
         *    gêne visible et réversible ; afficher un aperçu qu'il avait masqué est une fuite
         *    silencieuse sur un écran verrouillé. Ce n'est pas symétrique.
         *  - `inlineReply = false` — pas de champ de saisie posé sur la base d'une configuration
         *    qu'on ne sait pas lire.
         *  - `enabled = true` — on notifie quand même. Taire un SMS entrant dans une application
         *    de SMS est un échec fonctionnel que l'utilisateur subit sans comprendre, alors que
         *    la notification masquée ne divulgue rien : l'expéditeur seul, sans le corps.
         *  - `style = HEADS_UP` — comportement attendu par défaut, sans effet sur la vie privée.
         */
        private val FALLBACK_NOTIFICATIONS = NotificationSettings(
            enabled = true,
            style = NotificationStyle.HEADS_UP,
            previewMode = PreviewMode.NEVER,
            inlineReply = false,
        )

        private const val REPLY_REQUEST_SALT = 0x52455050 // 'REPL'
        private const val MARK_READ_REQUEST_SALT = 0x4D524541 // 'MREA'
        private const val COPY_CODE_REQUEST_SALT = 0x434F5059 // 'COPY'
        private const val DELETE_REQUEST_SALT = 0x44454C45 // 'DELE'

        /**
         * v1.3.9 — durée après laquelle Android cancel automatiquement la notification
         * d'un message arrivant sur la conv actuellement ouverte au foreground. 1500 ms
         * laisse jouer le son + le heads-up (peak ≈ 800 ms sur la plupart des OEMs)
         * tout en garantissant que la notification ne persiste pas dans le shade
         * (l'utilisateur voit déjà le message en temps réel dans la conv ouverte).
         */
        private const val ACTIVE_CONV_TIMEOUT_MS: Long = 1500L

        /**
         * 2026-11-15 (v1.30.1) — écart entre deux notifications reposées. Android limite les mises à jour d'une
         * application à quelques par seconde (au-delà, il les jette sans rien dire) : 250 ms en laisse passer quatre.
         */
        internal const val INTERVALLE_REPOSE_MS: Long = 250L
    }
}

/**
 * v1.28.3 (F19) — identifiant de notification stable pour un identifiant de message Room.
 *
 * Extrait de [IncomingMessageNotifier] pour être **testable sans échafaudage** : le défaut relevé
 * par la relecture externe était purement arithmétique, et le notifier compte sept dépendances
 * dont un `Context`. Le tester là où il vit aurait voulu dire ne pas le tester.
 *
 * # Le défaut, et le correctif qu'il a fallu corriger à son tour
 *
 * L'audit F38 avait remplacé `msgId.toInt().or(1)`, qui collisionnait un message sur deux, par
 * `hash or BASE_TAG`. Le remède collisionnait aussi : `or 0x10000` force le bit 16, donc `1` et
 * `65537` rendaient tous deux `65537`, et plus généralement toute paire `(n, n xor 0x10000)`.
 *
 * Le `or` détruisait de l'information pour une raison légitime — ne jamais rendre `0`, que le
 * système écarterait — qu'un simple remplacement du seul cas `0` traite sans rien perdre.
 *
 * L'enjeu n'est pas l'affichage, borné par le tag de conversation : c'est que cet identifiant
 * sert de `requestCode` aux `PendingIntent` des actions, où une collision pouvait faire partir
 * une réponse au mauvais destinataire.
 */
internal fun notificationIdFor(messageId: Long): Int {
    val hash = (messageId xor (messageId ushr 32)).toInt() and 0x7FFFFFFF
    return if (hash == 0) NOTIFICATION_ID_FALLBACK else hash
}

/** Seule valeur de repli, pour l'unique identifiant dont le hachage vaut `0`. */
internal const val NOTIFICATION_ID_FALLBACK = 0x10000

/**
 * v1.28.7 — le tag de toutes les notifications d'une conversation. Sorti de la classe pour que
 * [notificationsToCancel] le construise à l'identique : deux écritures du même littéral auraient
 * pu diverger, et l'annulation ne toucherait alors plus rien, sans erreur.
 */
internal fun conversationTagFor(conversationId: Long): String = "$PREFIXE_TAG_CONVERSATION$conversationId"

/** 2026-11-15 (v1.30.1) — l'inverse de [conversationTagFor] ; `null` pour toute autre étiquette (ou aucune). */
internal fun conversationIdDuTag(tag: String?): Long? =
    tag?.takeIf { it.startsWith(PREFIXE_TAG_CONVERSATION) }?.removePrefix(PREFIXE_TAG_CONVERSATION)?.toLongOrNull()

private const val PREFIXE_TAG_CONVERSATION = "com.filestech.sms.conv."

/**
 * 2026-11-15 (v1.30.1) — « Répondre » n'est proposé que réglage activé ET verrou de l'app désactivé : sous verrou,
 * le receveur refuse toute réponse. Cf. `IncomingMessageNotifier.ajouterActions`.
 */
internal fun reponseProposee(reponseActivee: Boolean, verrouApp: Boolean): Boolean = reponseActivee && !verrouApp

/**
 * 2026-12-18 (courriel du 17-12) — « Supprimer » n'est proposé que réglage activé, verrou de l'app désactivé (le
 * receveur refuse sous verrou, comme « Répondre » : un téléphone tenu par un tiers ne doit rien effacer) et aperçu
 * MONTRÉ : on supprime ce qu'on a lu, jamais un message dont la notification ne dit que « Nouveau message ».
 */
internal fun suppressionProposee(suppressionActivee: Boolean, verrouApp: Boolean, apercuMontre: Boolean): Boolean =
    suppressionActivee && !verrouApp && apercuMontre

/**
 * 2026-12-18 (PR #168, Andrew Alexander) — **la visibilité d'une notification de MESSAGE.**
 *
 * « Uniquement après déverrouillage » porte désormais le vrai texte, donc SECRET : Android ne la montre sur aucun
 * écran verrouillé sécurisé, quel que soit le réglage « contenu sensible » du téléphone, et le volet la montre une
 * fois le téléphone déverrouillé. PRIVÉ ne suffisait pas : Android ne masque une notification PRIVÉE que si
 * l'utilisateur a choisi de cacher le contenu sensible, ce qui n'est pas le réglage par défaut — le texte se serait
 * affiché sur l'écran verrouillé. Les deux autres modes suivent la table commune ([ecranVerrouille]), que lisent
 * aussi les notifications d'échec : elles ne portent jamais le texte d'un message, PRIVÉ leur suffit.
 */
internal fun visibiliteDuMessage(mode: PreviewMode): Int = when (mode) {
    PreviewMode.WHEN_UNLOCKED -> NotificationCompat.VISIBILITY_SECRET
    PreviewMode.ALWAYS, PreviewMode.NEVER -> mode.ecranVerrouille().versNotificationCompat()
}

/** 2026-12-18 — les actions d'une notification de message, dans l'ordre où elles s'affichent. */
internal enum class ActionDeMessage { COPIER, REPONDRE, SUPPRIMER, MARQUER_LU }

/**
 * 2026-12-18 — **l'ordre des actions, et le plafond de trois.**
 *
 * « Copier le code » en tête (sur un SMS de vérification, c'est le geste attendu, 2026-11-28), puis « Répondre »,
 * « Supprimer », « Marquer comme lu ». Android n'en affiche que trois : avec un code, une réponse ET la suppression,
 * « Marquer comme lu » cède sa place — répondre ou supprimer retire aussi la notification. La liste est coupée ici
 * plutôt que laissée à Android, qui en montrerait quatre sur une montre et trois sur le téléphone.
 */
internal fun actionsDeMessage(copier: Boolean, repondre: Boolean, supprimer: Boolean): List<ActionDeMessage> =
    buildList {
        if (copier) add(ActionDeMessage.COPIER)
        if (repondre) add(ActionDeMessage.REPONDRE)
        if (supprimer) add(ActionDeMessage.SUPPRIMER)
        add(ActionDeMessage.MARQUER_LU)
    }.take(ACTIONS_AFFICHEES)

/** Ce qu'Android affiche d'actions sur une notification. */
private const val ACTIONS_AFFICHEES = 3

/**
 * 2026-11-28 (décision de Patrice) — « Copier le code » à partir d'Android 13 seulement, là où les trois protections
 * existent ensemble : le déverrouillage exigé pour l'action (Android 12), la marque « sensible » du presse-papiers,
 * qui ôte l'aperçu du code à l'écran et le retient hors de l'historique des claviers, et l'effacement automatique du
 * presse-papiers par le système (Android 13). Avant Android 10, toute application pouvait en outre lire le
 * presse-papiers en arrière-plan. Le receveur applique la même règle.
 */
internal fun copieDuCodeProposee(version: Int = Build.VERSION.SDK_INT): Boolean =
    version >= Build.VERSION_CODES.TIRAMISU

/**
 * 2026-11-15 (v1.30.1) — le verrou de l'app est-il actif ? Lu par les notificateurs pour choisir leurs actions.
 * Réglages illisibles : on le tient pour ACTIF — un bouton en moins vaut mieux qu'un bouton refusé sans un mot,
 * et « Marquer comme lu » demande alors le code du téléphone plutôt que de s'en passer.
 */
internal fun verrouAppActif(reglages: com.filestech.sms.domain.settings.AppSettings?): Boolean =
    reglages?.security?.lockMode?.let { it != LockMode.OFF } ?: true

/**
 * 2026-11-15 (v1.30.1) — ce qu'il faut pour refaire les actions d'une notification de message déjà affichée,
 * rangé dans ses extras à la pose. Une notification posée avant cette version n'en porte pas : elle n'est pas
 * reposée (elle garde ses actions, comme avant).
 *
 * 2026-11-28 — [code] : celui que « Copier » propose, pour que l'action survive à une repose (verrou activé ou
 * retiré). Facultatif : une notification posée par la 1.31 n'en porte pas, et reste lisible. Il n'est rangé que
 * lorsque l'aperçu est montré, donc quand le texte de la notification l'affiche déjà.
 *
 * 2026-12-18 (relecture Claude de la 1.35.0) — [texteMontre] : la notification porte-t-elle le vrai texte, ou
 * « Nouveau message » ? Une repose ne refait pas le texte ; « Supprimer » n'est offert que sur un message montré.
 * Absent (notification d'une version antérieure) : faux, le repli prudent.
 */
internal data class IdentiteNotif(
    val address: String,
    val messageId: Long,
    val notificationId: Int,
    val conversationId: Long,
    val code: String? = null,
    val texteMontre: Boolean = false,
) {
    fun versExtras(): android.os.Bundle = android.os.Bundle().apply {
        putString(CLE_ADRESSE, address)
        putLong(CLE_MESSAGE, messageId)
        putInt(CLE_NOTIFICATION, notificationId)
        putLong(CLE_CONVERSATION, conversationId)
        code?.let { putString(CLE_CODE, it) }
        putBoolean(CLE_TEXTE_MONTRE, texteMontre)
    }

    companion object {
        private const val CLE_ADRESSE = "com.filestech.sms.notif.adresse"
        private const val CLE_MESSAGE = "com.filestech.sms.notif.message"
        private const val CLE_NOTIFICATION = "com.filestech.sms.notif.notification"
        private const val CLE_CONVERSATION = "com.filestech.sms.notif.conversation"
        private const val CLE_CODE = "com.filestech.sms.notif.code"
        private const val CLE_TEXTE_MONTRE = "com.filestech.sms.notif.texte_montre"

        /** Retire le code des extras d'une notification reposée sans « Copier » (aperçu passé à « masqué »). */
        fun retirerCode(extras: android.os.Bundle) = extras.remove(CLE_CODE)

        /** `null` si une clé manque : notification d'une version antérieure, ou d'un autre notificateur. */
        fun depuis(extras: android.os.Bundle?): IdentiteNotif? {
            if (extras == null) return null
            val cles = listOf(CLE_ADRESSE, CLE_MESSAGE, CLE_NOTIFICATION, CLE_CONVERSATION)
            if (cles.any { !extras.containsKey(it) }) return null
            val adresse = extras.getString(CLE_ADRESSE) ?: return null
            return IdentiteNotif(
                adresse,
                extras.getLong(CLE_MESSAGE),
                extras.getInt(CLE_NOTIFICATION),
                extras.getLong(CLE_CONVERSATION),
                extras.getString(CLE_CODE),
                extras.getBoolean(CLE_TEXTE_MONTRE, false),
            )
        }
    }
}

/** 2026-11-15 (v1.30.1) — pourquoi un geste de notification vient d'être refusé, et la ligne qui le dit. */
enum class MotifRefus(val texte: Int) {
    /** Réponse tapée app verrouillée : elle n'est pas partie. */
    REPONSE(R.string.notif_reply_refused_locked),

    /** « Marquer comme lu » touché téléphone verrouillé, sans que le code ait été demandé. */
    LECTURE(R.string.notif_mark_read_refused_locked),

    /** 2026-12-01 — « Copier le code » touché téléphone verrouillé : rien n'a été copié. */
    COPIE(R.string.notif_copy_code_refused_locked),

    /**
     * 2026-12-01 — réponse qui reprend un code de vérification reçu ailleurs : elle n'est pas partie, la conversation
     * ouverte la fera confirmer (cf. `CodeRecuAilleurs`).
     */
    CODE(R.string.notif_reply_refused_code),

    /** 2026-12-18 — « Supprimer » touché app verrouillée (posée avant le verrou) : rien n'a été effacé. */
    SUPPRESSION(R.string.notif_delete_refused_locked),

    /** 2026-12-18 — « Supprimer » touché téléphone verrouillé, sans que le code ait été demandé (avant Android 12). */
    SUPPRESSION_TELEPHONE(R.string.notif_delete_refused_phone_locked),
}

/**
 * v1.28.7 — parmi les notifications [actives] (tag, identifiant), celles qui portent un des
 * messages [cibles], groupés par conversation.
 *
 * Fonction pure, et c'est le point : la décision d'annuler se teste sans `NotificationManager`.
 * Une notification appartient à un message par la PAIRE tag + identifiant — l'identifiant seul
 * est un hachage, deux conversations peuvent le partager. Les notifications sans tag
 * (raccourci d'urgence, échecs d'envoi) ne sont jamais concernées.
 */
internal fun notificationsToCancel(
    actives: List<Pair<String?, Int>>,
    cibles: Map<Long, Collection<Long>>,
): List<Pair<String, Int>> {
    val voulues = HashSet<Pair<String, Int>>()
    for ((conversationId, messages) in cibles) {
        val tag = conversationTagFor(conversationId)
        for (messageId in messages) voulues += tag to notificationIdFor(messageId)
    }
    return actives.mapNotNull { (tag, id) -> if (tag != null && (tag to id) in voulues) tag to id else null }
}
