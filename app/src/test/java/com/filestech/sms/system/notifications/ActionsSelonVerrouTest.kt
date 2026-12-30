package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.R
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.LockMode
import com.filestech.sms.domain.settings.NotificationSettings
import com.filestech.sms.domain.settings.NotificationStyle
import com.filestech.sms.domain.settings.PreviewMode
import com.filestech.sms.domain.settings.SecuritySettings
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 2026-11-15 (v1.30.1) — **les actions des notifications suivent le verrou de l'app, et un refus se dit.**
 *
 * Trois défauts antérieurs, corrigés sur décision de Patrice : sous verrou, « Répondre » et « Renvoyer » étaient
 * proposés puis refusés sans un mot (une réponse tapée disparaissait) ; et les actions, figées à la pose, ne
 * suivaient pas un verrou activé ensuite. Puis la relecture du correctif (GPT, Claude) : Coffre, sourdine, ancienne
 * version, ligne de refus qui survit, reposes inutiles. Ces tests lisent les notifications RÉELLEMENT postées.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ActionsSelonVerrouTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val conversations = mockk<ConversationDao>()
    private val visibilite = mockk<CorrespondentVisibilityPolicy>()
    private var verrou = LockMode.OFF
    private var apercu = PreviewMode.ALWAYS
    private var suppression = false

    private fun appSettings() = AppSettings(
        notifications = NotificationSettings(
            enabled = true,
            style = NotificationStyle.HEADS_UP,
            previewMode = apercu,
            inlineReply = true,
            deleteAction = suppression,
        ),
        security = SecuritySettings(lockMode = verrou),
    )

    private fun conversation(auCoffre: Boolean = false, enSourdine: Boolean = false) = ConversationEntity(
        id = CONVERSATION,
        threadId = 1,
        addressesCsv = ADRESSE,
        displayName = "Alice",
        lastMessageAt = 0,
        lastMessagePreview = null,
        inVault = auCoffre,
        muted = enSourdine,
    )

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        coEvery { reglages.hydratedOrNull() } answers { appSettings() }
        coEvery { conversations.findById(CONVERSATION) } returns conversation()
        coEvery { visibilite.verdictPour(any(), any()) } returns CorrespondentVisibilityPolicy.Verdict.NOMMER
        coEvery { visibilite.ecranVerrouille() } returns CorrespondentVisibilityPolicy.EcranVerrouille.PRIVE
    }

    private fun messages() = IncomingMessageNotifier(
        context = contexte,
        settings = reglages,
        contacts = mockk(relaxed = true),
        activeConversationTracker = ActiveConversationTracker(),
        conversationDao = conversations,
        intentToken = mockk(relaxed = true),
        sonneries = SonneriesDeConversation(contexte, conversations, Dispatchers.Unconfined),
        io = Dispatchers.Unconfined,
    )

    private fun echecs() = OutgoingFailureNotifier(contexte, visibilite, reglages, mockk(relaxed = true))

    private fun posterMessage(texte: String = "Bonjour") =
        runBlocking { messages().notifyIncoming(ADRESSE, texte, MESSAGE, CONVERSATION) }

    private fun posterUnCode() = posterMessage("Votre code de vérification est 482913")

    private fun reappliquer(
        verrouApp: Boolean,
        modeApercu: PreviewMode = apercu,
        suppressionActivee: Boolean = suppression,
    ) = runBlocking {
        messages().reappliquerActions(
            verrouApp = verrouApp,
            reponseActivee = true,
            suppressionActivee = suppressionActivee,
            modeApercu = modeApercu,
        )
    }

    private fun message(): Notification? =
        shadowOf(nm).activeNotifications.singleOrNull { it.tag == conversationTagFor(CONVERSATION) }?.notification

    private fun echec(): Notification? = shadowOf(nm).activeNotifications.singleOrNull { it.tag == null }?.notification

    private fun Notification.libelles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private fun Notification.reposee(): Boolean = flags and Notification.FLAG_ONLY_ALERT_ONCE != 0

    private fun Notification.ligne(): String? = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

    private val repondre get() = contexte.getString(R.string.notif_reply_label)
    private val marquerLu get() = contexte.getString(R.string.notif_mark_read_label)
    private val renvoyer get() = contexte.getString(R.string.action_retry)
    private val copier get() = contexte.getString(R.string.notif_copy_code_label, "482913")
    private val supprimer get() = contexte.getString(R.string.action_delete)

    /** 2026-12-18 (courriel du 17-12) — « Supprimer », réglage activé : avant « Marquer comme lu », déverrouillage exigé. */
    @Test
    fun `reglage active, supprimer s'ajoute et exige le deverrouillage du telephone`() {
        suppression = true
        posterMessage()

        assertThat(message()!!.libelles()).containsExactly(repondre, supprimer, marquerLu).inOrder()
        val action = message()!!.actions[1]
        assertThat(action.isAuthenticationRequired).isTrue()
        val intention = shadowOf(action.actionIntent).savedIntent
        assertThat(intention.action).isEqualTo(NotificationActionReceiver.ACTION_DELETE)
        assertThat(intention.getLongExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, -1L)).isEqualTo(MESSAGE)
        assertThat(intention.getLongExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, -1L))
            .isEqualTo(CONVERSATION)
    }

    /** Trois actions au plus : avec un code et une réponse, « Marquer comme lu » cède sa place. */
    @Test
    fun `un code, une reponse et supprimer, marquer comme lu cede sa place`() {
        suppression = true
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(copier, repondre, supprimer).inOrder()
    }

    /** Sous verrou de l'app, ou aperçu masqué (on supprimerait un message jamais lu), pas de « Supprimer ». */
    @Test
    fun `sous verrou ou apercu masque, pas de supprimer`() {
        suppression = true
        verrou = LockMode.PIN
        posterMessage()
        assertThat(message()!!.libelles()).containsExactly(marquerLu)
        nm.cancelAll()

        verrou = LockMode.OFF
        apercu = PreviewMode.NEVER
        posterMessage()
        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()
    }

    /**
     * 2026-12-21 — "Only after unlock" shows the message once the phone is unlocked (PR #168, #177): "Delete" is now
     * offered there too, and requires unlocking the phone as it does with "Always".
     */
    @Test
    fun `uniquement apres deverrouillage, supprimer est propose`() {
        suppression = true
        apercu = PreviewMode.WHEN_UNLOCKED
        posterMessage()

        assertThat(message()!!.libelles()).containsExactly(repondre, supprimer, marquerLu).inOrder()
        assertThat(message()!!.actions[1].isAuthenticationRequired).isTrue()
    }

    /** Le réglage suit les notifications déjà affichées, dans les deux sens. */
    @Test
    fun `activer supprimer l'ajoute a une notification affichee, le couper le retire`() {
        posterMessage()
        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()

        reappliquer(verrouApp = false, suppressionActivee = true)
        assertThat(message()!!.libelles()).containsExactly(repondre, supprimer, marquerLu).inOrder()

        reappliquer(verrouApp = true, suppressionActivee = true)
        assertThat(message()!!.libelles()).containsExactly(marquerLu)

        reappliquer(verrouApp = false, suppressionActivee = false)
        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()
    }

    /** Les deux refus de « Supprimer » se disent, chacun avec sa ligne. */
    @Test
    fun `un refus de suppression se dit`() {
        suppression = true
        posterMessage()
        val idNotification = shadowOf(nm).activeNotifications.single().id

        runBlocking { messages().signalerRefus(CONVERSATION, idNotification, MotifRefus.SUPPRESSION_TELEPHONE) }
        assertThat(message()!!.ligne()).isEqualTo(contexte.getString(R.string.notif_delete_refused_phone_locked))

        verrou = LockMode.PIN
        runBlocking { messages().signalerRefus(CONVERSATION, idNotification, MotifRefus.SUPPRESSION) }
        assertThat(message()!!.ligne()).isEqualTo(contexte.getString(R.string.notif_delete_refused_locked))
        assertThat(message()!!.libelles()).containsExactly(marquerLu)
    }

    /** 2026-11-28 — « Copier 482913 » en tête, déverrouillage du téléphone exigé, le code porté par l'action. */
    @Test
    fun `un SMS de code propose copier en tete, deverrouillage exige`() {
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(copier, repondre, marquerLu).inOrder()
        val action = message()!!.actions.first()
        assertThat(action.isAuthenticationRequired).isTrue()
        val intention = shadowOf(action.actionIntent).savedIntent
        assertThat(intention.action).isEqualTo(NotificationActionReceiver.ACTION_COPY_CODE)
        assertThat(intention.getStringExtra(NotificationActionReceiver.EXTRA_CODE)).isEqualTo("482913")
        assertThat(intention.getLongExtra(NotificationActionReceiver.EXTRA_CONVERSATION_ID, -1L))
            .isEqualTo(CONVERSATION)
    }

    @Test
    fun `sous verrou, copier reste, et chaque action exige le deverrouillage`() {
        verrou = LockMode.PIN
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(copier, marquerLu).inOrder()
        assertThat(message()!!.actions.all { it.isAuthenticationRequired }).isTrue()
    }

    /** Le code est gardé dans l'identité de la notification : la repose d'un changement de verrou le retrouve. */
    @Test
    fun `copier survit a l'activation puis au retrait du verrou`() {
        posterUnCode()

        reappliquer(verrouApp = true)
        assertThat(message()!!.libelles()).containsExactly(copier, marquerLu).inOrder()

        reappliquer(verrouApp = false)
        assertThat(message()!!.libelles()).containsExactly(copier, repondre, marquerLu).inOrder()
    }

    /**
     * 2026-11-28 (relectures Claude et GPT) — l'aperçu passé à « masqué » APRÈS la pose : la repose retire « Copier »
     * et le code rangé dans les extras, que lirait un service d'écoute des notifications.
     */
    @Test
    fun `passer l'apercu a masque retire copier et le code de la notification affichee`() {
        posterUnCode()
        assertThat(IdentiteNotif.depuis(message()!!.extras)?.code).isEqualTo("482913")

        reappliquer(verrouApp = false, modeApercu = PreviewMode.NEVER)

        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(IdentiteNotif.depuis(message()!!.extras)?.code).isNull()
    }

    /** Décision de Patrice (2026-11-28) : à partir d'Android 13 seulement. */
    @Test
    @Config(sdk = [32])
    fun `avant Android 13, pas de copier`() {
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(IdentiteNotif.depuis(message()!!.extras)?.code).isNull()
    }

    /** Aperçu masqué : la notification n'affiche pas le code, le bouton ne le donne pas non plus. */
    @Test
    fun `apercu masque, pas de copier`() {
        apercu = PreviewMode.NEVER
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(IdentiteNotif.depuis(message()!!.extras)?.code).isNull()
    }

    /**
     * 2026-12-21 — "Only after unlock" shows the message once the phone is unlocked (PR #168, #177): "Copy" is now
     * offered there, first, and requires unlocking as it does with "Always".
     */
    @Test
    fun `uniquement apres deverrouillage, copier est propose`() {
        apercu = PreviewMode.WHEN_UNLOCKED
        posterUnCode()

        assertThat(message()!!.libelles()).containsExactly(copier, repondre, marquerLu).inOrder()
        assertThat(message()!!.actions.first().isAuthenticationRequired).isTrue()
        assertThat(IdentiteNotif.depuis(message()!!.extras)?.code).isEqualTo("482913")
    }

    /** 2026-12-21 — the notification carries the text, and so "Copy" and "Delete", in every mode except "Never". */
    @Test
    fun `table du texte montre selon l'apercu`() {
        assertThat(texteMontreSelon(PreviewMode.ALWAYS)).isTrue()
        assertThat(texteMontreSelon(PreviewMode.WHEN_UNLOCKED)).isTrue()
        assertThat(texteMontreSelon(PreviewMode.NEVER)).isFalse()
    }

    @Test
    fun `sans verrou, repondre et marquer comme lu`() {
        posterMessage()

        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu)
    }

    @Test
    fun `sous verrou, plus de repondre, et marquer comme lu exige le deverrouillage`() {
        verrou = LockMode.PIN
        posterMessage()

        assertThat(message()!!.libelles()).containsExactly(marquerLu)
        assertThat(message()!!.actions.single().isAuthenticationRequired).isTrue()
    }

    @Test
    fun `activer le verrou retire repondre d'une notification deja affichee, et le retirer le remet`() {
        posterMessage()
        val titre = message()!!.extras.getCharSequence(Notification.EXTRA_TITLE)

        reappliquer(verrouApp = true)
        assertThat(message()!!.libelles()).containsExactly(marquerLu)
        assertThat(message()!!.extras.getCharSequence(Notification.EXTRA_TITLE)).isEqualTo(titre)
        assertThat(message()!!.reposee()).isTrue()

        reappliquer(verrouApp = false)
        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu)
    }

    /** Android jette les mises à jour au-delà de quelques par seconde : on ne repose que ce qui change. */
    @Test
    fun `rien n'est repose quand rien ne change`() {
        posterMessage()

        reappliquer(verrouApp = false)

        assertThat(message()!!.reposee()).isFalse()
    }

    @Test
    fun `un refus est dit dans la notification, et la ligne s'efface ensuite`() {
        posterMessage()
        verrou = LockMode.PIN
        val idNotification = shadowOf(nm).activeNotifications.single().id

        runBlocking { messages().signalerRefus(CONVERSATION, idNotification, MotifRefus.REPONSE) }
        assertThat(message()!!.ligne()).isEqualTo(contexte.getString(R.string.notif_reply_refused_locked))
        assertThat(message()!!.libelles()).containsExactly(marquerLu)

        reappliquer(verrouApp = false)
        assertThat(message()!!.ligne()).isNull()
        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu)
    }

    /** Promesse du Coffre (« ni nom, ni aperçu ») : la notification d'une conversation passée au Coffre est retirée. */
    @Test
    fun `une conversation passee au Coffre perd sa notification`() {
        posterMessage()
        coEvery { conversations.findById(CONVERSATION) } returns conversation(auCoffre = true)

        reappliquer(verrouApp = true)

        assertThat(message()).isNull()
    }

    @Test
    fun `une conversation en sourdine n'est pas reposee`() {
        posterMessage()
        coEvery { conversations.findById(CONVERSATION) } returns conversation(enSourdine = true)

        reappliquer(verrouApp = true)

        assertThat(message()!!.libelles()).containsExactly(repondre, marquerLu)
        assertThat(message()!!.reposee()).isFalse()
    }

    /** Notification d'une version antérieure (sans identité) : sous verrou, elle perd « Répondre » et se durcit. */
    @Test
    fun `une notification d'une version anterieure est durcie sous verrou`() {
        val pi = PendingIntent.getBroadcast(contexte, 1, Intent("x"), PendingIntent.FLAG_IMMUTABLE)
        val ancienne = NotificationCompat.Builder(contexte, NotificationChannelInitializer.CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_notification_message)
            .setContentTitle("Alice")
            .addAction(
                NotificationCompat.Action.Builder(0, repondre, pi)
                    .addRemoteInput(RemoteInput.Builder(IncomingMessageNotifier.KEY_REPLY).build())
                    .build(),
            )
            .addAction(NotificationCompat.Action.Builder(0, marquerLu, pi).build())
            .build()
        nm.notify(conversationTagFor(CONVERSATION), 99, ancienne)

        reappliquer(verrouApp = true)

        assertThat(message()!!.libelles()).containsExactly(marquerLu)
        assertThat(message()!!.actions.single().isAuthenticationRequired).isTrue()
    }

    @Test
    fun `renvoyer suit le verrou, et son refus se dit`() {
        verrou = LockMode.PIN
        runBlocking { echecs().notifierEchec(MESSAGE, ADRESSE, CONVERSATION) }
        assertThat(echec()!!.libelles()).isEmpty()

        runBlocking { echecs().reappliquerActions(verrouApp = false) }
        assertThat(echec()!!.libelles()).containsExactly(renvoyer)

        verrou = LockMode.PIN
        val id = shadowOf(nm).activeNotifications.single { it.tag == null }.id
        runBlocking { echecs().signalerRefus(id) }
        assertThat(echec()!!.libelles()).isEmpty()
        assertThat(echec()!!.ligne()).isEqualTo(contexte.getString(R.string.send_failure_refused_locked))
    }

    /** Correspondant passé au Coffre, ou session leurre : le verdict est refait, la notification d'échec retirée. */
    @Test
    fun `un echec d'envoi devenu confidentiel est retire`() {
        runBlocking { echecs().notifierEchec(MESSAGE, ADRESSE, CONVERSATION) }
        coEvery { visibilite.verdictPour(any(), any()) } returns CorrespondentVisibilityPolicy.Verdict.TAIRE

        runBlocking { echecs().reappliquerActions(verrouApp = true) }

        assertThat(echec()).isNull()
    }

    @Test
    fun `regles pures`() {
        assertThat(reponseProposee(reponseActivee = true, verrouApp = false)).isTrue()
        assertThat(reponseProposee(reponseActivee = true, verrouApp = true)).isFalse()
        assertThat(reponseProposee(reponseActivee = false, verrouApp = false)).isFalse()
        assertThat(verrouAppActif(null)).isTrue()
        assertThat(IdentiteNotif.depuis(IdentiteNotif("+1", 2L, 3, 4L).versExtras()))
            .isEqualTo(IdentiteNotif("+1", 2L, 3, 4L))
        assertThat(IdentiteNotif.depuis(IdentiteNotif("+1", 2L, 3, 4L, "482913").versExtras())?.code)
            .isEqualTo("482913")
        assertThat(IdentiteNotif.depuis(IdentiteNotif("+1", 2L, 3, 4L, texteMontre = true).versExtras())?.texteMontre)
            .isTrue()
        // Une notification d'avant la 1.35.0 ne porte pas la clé : le texte n'est pas tenu pour montré.
        val sansCle = IdentiteNotif("+1", 2L, 3, 4L, texteMontre = true).versExtras()
        sansCle.remove("com.filestech.sms.notif.texte_montre")
        assertThat(IdentiteNotif.depuis(sansCle)?.texteMontre).isFalse()
        assertThat(copieDuCodeProposee(version = 32)).isFalse()
        assertThat(copieDuCodeProposee(version = 33)).isTrue()
        assertThat(IdentiteNotif.depuis(android.os.Bundle())).isNull()
        assertThat(conversationIdDuTag(conversationTagFor(123_456L))).isEqualTo(123_456L)
        assertThat(conversationIdDuTag("autre.7")).isNull()
        assertThat(conversationIdDuTag(null)).isNull()
    }

    /** 2026-12-18 — qui peut voir « Supprimer », et l'ordre des actions sous le plafond de trois. */
    @Test
    fun `regles pures de supprimer`() {
        assertThat(suppressionProposee(suppressionActivee = true, verrouApp = false, texteMontre = true)).isTrue()
        assertThat(suppressionProposee(suppressionActivee = false, verrouApp = false, texteMontre = true)).isFalse()
        assertThat(suppressionProposee(suppressionActivee = true, verrouApp = true, texteMontre = true)).isFalse()
        assertThat(suppressionProposee(suppressionActivee = true, verrouApp = false, texteMontre = false)).isFalse()

        assertThat(actionsDeMessage(copier = false, repondre = false, supprimer = false))
            .containsExactly(ActionDeMessage.MARQUER_LU)
        assertThat(actionsDeMessage(copier = true, repondre = false, supprimer = true))
            .containsExactly(ActionDeMessage.COPIER, ActionDeMessage.SUPPRIMER, ActionDeMessage.MARQUER_LU).inOrder()
        assertThat(actionsDeMessage(copier = true, repondre = true, supprimer = true))
            .containsExactly(ActionDeMessage.COPIER, ActionDeMessage.REPONDRE, ActionDeMessage.SUPPRIMER).inOrder()
        assertThat(actionsDeMessage(copier = true, repondre = true, supprimer = false))
            .containsExactly(ActionDeMessage.COPIER, ActionDeMessage.REPONDRE, ActionDeMessage.MARQUER_LU).inOrder()
    }

    private companion object {
        const val ADRESSE = "+33612345678"
        const val CONVERSATION = 7L
        const val MESSAGE = 42L
    }
}
