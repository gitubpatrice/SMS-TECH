package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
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
 * 2026-12-18 (PR #168, Andrew Alexander) — **« Uniquement après déverrouillage » montre le message une fois le
 * téléphone déverrouillé, et rien sur l'écran verrouillé.**
 *
 * Le mode remplaçait le texte par « Nouveau message », exactement comme « Jamais » : déverrouillé, la notification ne
 * montrait jamais le message. Il porte désormais le vrai texte en VISIBILITY_SECRET, qu'Android ne montre sur aucun
 * écran verrouillé sécurisé, avec une version publique sans le texte pour un écran qui ignorerait SECRET. Ces tests
 * lisent les notifications RÉELLEMENT postées.
 *
 * 2026-12-21 — "Copy code" and "Delete" are now offered in this mode too: see [texteMontreSelon].
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ApercuApresDeverrouillageTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val conversations = mockk<ConversationDao>()
    private var apercu = PreviewMode.WHEN_UNLOCKED
    private var suppression = true

    private fun appSettings() = AppSettings(
        notifications = NotificationSettings(
            enabled = true,
            style = NotificationStyle.HEADS_UP,
            previewMode = apercu,
            inlineReply = true,
            deleteAction = suppression,
        ),
        security = SecuritySettings(lockMode = LockMode.OFF),
    )

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        coEvery { reglages.hydratedOrNull() } answers { appSettings() }
        coEvery { conversations.findById(CONVERSATION) } returns ConversationEntity(
            id = CONVERSATION,
            threadId = 1,
            addressesCsv = ADRESSE,
            displayName = "Alice",
            lastMessageAt = 0,
            lastMessagePreview = null,
        )
    }

    private fun notificateur() = IncomingMessageNotifier(
        context = contexte,
        settings = reglages,
        contacts = mockk(relaxed = true),
        activeConversationTracker = ActiveConversationTracker(),
        conversationDao = conversations,
        intentToken = mockk(relaxed = true),
        sonneries = SonneriesDeConversation(contexte, conversations, Dispatchers.Unconfined),
        io = Dispatchers.Unconfined,
    )

    private fun poster(texte: String = TEXTE) =
        runBlocking { notificateur().notifyIncoming(ADRESSE, texte, MESSAGE, CONVERSATION) }

    private fun message(): Notification =
        shadowOf(nm).activeNotifications.single { it.tag == conversationTagFor(CONVERSATION) }.notification

    private fun Notification.texte(): String? = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    /** Le texte que porte le MessagingStyle : c'est lui qu'affiche une notification de conversation. */
    private fun Notification.texteDuStyle(): String? =
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(this)
            ?.messages?.singleOrNull()?.text?.toString()

    private fun Notification.libelles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private fun Notification.reposee(): Boolean = flags and Notification.FLAG_ONLY_ALERT_ONCE != 0

    /** Ce que fait `MainApplication` à chaque valeur des réglages, avec ceux de [appSettings]. */
    private fun reappliquer(mode: PreviewMode, verrouApp: Boolean = false) = runBlocking {
        notificateur().reappliquerActions(
            verrouApp = verrouApp,
            reponseActivee = true,
            suppressionActivee = suppression,
            modeApercu = mode,
        )
    }

    private val masque get() = contexte.getString(R.string.notif_preview_hidden_content)
    private val repondre get() = contexte.getString(R.string.notif_reply_label)
    private val marquerLu get() = contexte.getString(R.string.notif_mark_read_label)
    private val copier get() = contexte.getString(R.string.notif_copy_code_label, "482913")
    private val supprimer get() = contexte.getString(R.string.action_delete)

    @Test
    fun `uniquement apres deverrouillage, le vrai texte en SECRET`() {
        poster()

        val n = message()
        assertThat(n.texte()).isEqualTo(TEXTE)
        assertThat(n.texteDuStyle()).isEqualTo(TEXTE)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
    }

    /**
     * Pour un écran verrouillé qui ignorerait SECRET : « Nouveau message », sans actions, sans le texte, et sans
     * l'expéditeur (relecture GPT de la 1.35.0 : le réglage promet que rien ne paraît sur l'écran verrouillé).
     */
    @Test
    fun `uniquement apres deverrouillage, une version publique sans le texte, les actions ni l'expediteur`() {
        poster()

        val n = message()
        assertThat(n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()).isEqualTo(ADRESSE)
        val publique = n.publicVersion
        assertThat(publique).isNotNull()
        assertThat(publique!!.texte()).isEqualTo(masque)
        assertThat(publique.extras.getCharSequence(Notification.EXTRA_TITLE)).isNull()
        assertThat(publique.actions.orEmpty()).isEmpty()
        assertThat(publique.extras.toString()).doesNotContain(TEXTE)
        assertThat(publique.extras.toString()).doesNotContain(ADRESSE)
    }

    /**
     * 2026-12-21 — "Copy" (the code is in the text the unlocked notification shows) and "Delete" (its setting is on),
     * both requiring unlocking the phone; "Mark as read" gives up its place (three actions at most). The lock-screen
     * version has neither button nor the code: the buttons do not appear there.
     */
    @Test
    fun `uniquement apres deverrouillage, copier et supprimer`() {
        poster(CODE)

        val n = message()
        assertThat(n.texte()).isEqualTo(CODE)
        assertThat(n.libelles()).containsExactly(copier, repondre, supprimer).inOrder()
        assertThat(n.actions[0].isAuthenticationRequired).isTrue()
        assertThat(n.actions[2].isAuthenticationRequired).isTrue()
        assertThat(IdentiteNotif.depuis(n.extras)?.code).isEqualTo("482913")
        val publique = n.publicVersion!!
        assertThat(publique.actions.orEmpty()).isEmpty()
        assertThat(publique.extras.toString()).doesNotContain("482913")
    }

    /**
     * 2026-12-21 — switched to "Never" after posting: "Copy", "Delete" and the code stored in the extras are removed.
     */
    @Test
    fun `passer de uniquement apres deverrouillage a jamais retire copier, supprimer et le code`() {
        poster(CODE)

        apercu = PreviewMode.NEVER
        reappliquer(PreviewMode.NEVER)

        val n = message()
        assertThat(n.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(IdentiteNotif.depuis(n.extras)?.code).isNull()
    }

    /** Une repose (verrou de l'app activé ensuite) garde le texte, SECRET et la version publique. */
    @Test
    fun `une repose garde le texte, SECRET et la version publique`() {
        poster()

        reappliquer(PreviewMode.WHEN_UNLOCKED, verrouApp = true)

        val n = message()
        assertThat(n.libelles()).containsExactly(marquerLu)
        assertThat(n.texte()).isEqualTo(TEXTE)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion?.texte()).isEqualTo(masque)
    }

    /** Android jette les mises à jour au-delà de quelques par seconde : même réglage, notification inchangée. */
    @Test
    fun `rien n'est repose quand le reglage d'apercu ne change pas`() {
        poster()

        reappliquer(PreviewMode.WHEN_UNLOCKED)

        assertThat(message().reposee()).isFalse()
    }

    /**
     * 2026-12-18 (relecture GPT de la 1.35.0) — l'aperçu rendu plus strict APRÈS la pose : la notification affichée,
     * posée en PUBLIC, quitte l'écran verrouillé. Elle était copiée telle quelle, visibilité comprise.
     */
    @Test
    fun `passer de toujours a uniquement apres deverrouillage cache la notification affichee`() {
        apercu = PreviewMode.ALWAYS
        poster()
        assertThat(message().visibility).isEqualTo(Notification.VISIBILITY_PUBLIC)

        apercu = PreviewMode.WHEN_UNLOCKED
        reappliquer(PreviewMode.WHEN_UNLOCKED)

        val n = message()
        assertThat(n.reposee()).isTrue()
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion?.texte()).isEqualTo(masque)
        assertThat(n.publicVersion!!.extras.toString()).doesNotContain(ADRESSE)
        assertThat(n.texte()).isEqualTo(TEXTE)
    }

    /** « Supprimer » coupé : les actions ne changent pas, seule la visibilité commande la repose. */
    @Test
    fun `passer de toujours a jamais cache la notification affichee, sans version publique`() {
        suppression = false
        apercu = PreviewMode.ALWAYS
        poster()
        assertThat(message().libelles()).containsExactly(repondre, marquerLu).inOrder()

        apercu = PreviewMode.NEVER
        reappliquer(PreviewMode.NEVER)

        val n = message()
        assertThat(n.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion).isNull()
    }

    /** Même cas d'actions inchangées entre les deux modes masqués : la version d'écran verrouillé apparaît. */
    @Test
    fun `passer de jamais a uniquement apres deverrouillage ajoute la version publique`() {
        apercu = PreviewMode.NEVER
        poster()
        assertThat(message().publicVersion).isNull()

        apercu = PreviewMode.WHEN_UNLOCKED
        reappliquer(PreviewMode.WHEN_UNLOCKED)

        val n = message()
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion?.texte()).isEqualTo(masque)
    }

    /**
     * 2026-12-18 (relecture Claude de la 1.35.0) — posée en « Jamais », la notification ne dit que « Nouveau message »,
     * et le passage à « Toujours » ne lui rend pas le texte : « Supprimer » n'y est pas ajouté (on effacerait un
     * message jamais lu). Posée en « Uniquement après déverrouillage », elle montre le message : il l'est.
     */
    @Test
    fun `passer a toujours n'ajoute supprimer qu'a une notification qui montre le message`() {
        apercu = PreviewMode.NEVER
        poster()
        apercu = PreviewMode.ALWAYS
        reappliquer(PreviewMode.ALWAYS)
        assertThat(message().texte()).isEqualTo(masque)
        assertThat(message().libelles()).containsExactly(repondre, marquerLu).inOrder()
        nm.cancelAll()

        apercu = PreviewMode.WHEN_UNLOCKED
        poster()
        apercu = PreviewMode.ALWAYS
        reappliquer(PreviewMode.ALWAYS)
        assertThat(message().texte()).isEqualTo(TEXTE)
        assertThat(message().libelles()).containsExactly(repondre, supprimer, marquerLu).inOrder()
    }

    /** Dans l'autre sens, le réglage est suivi aussi : PUBLIC, et plus de version d'écran verrouillé. */
    @Test
    fun `revenir a toujours rend la notification affichee publique`() {
        poster()

        apercu = PreviewMode.ALWAYS
        reappliquer(PreviewMode.ALWAYS)

        val n = message()
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_PUBLIC)
        assertThat(n.publicVersion).isNull()
        assertThat(n.texte()).isEqualTo(TEXTE)
    }

    @Test
    fun `jamais, le texte reste masque meme deverrouille, en SECRET, sans version publique`() {
        apercu = PreviewMode.NEVER
        poster()

        val n = message()
        assertThat(n.texte()).isEqualTo(masque)
        assertThat(n.texteDuStyle()).isEqualTo(masque)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion).isNull()
    }

    @Test
    fun `toujours, le texte en PUBLIC, sans version publique`() {
        apercu = PreviewMode.ALWAYS
        poster()

        val n = message()
        assertThat(n.texte()).isEqualTo(TEXTE)
        assertThat(n.texteDuStyle()).isEqualTo(TEXTE)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_PUBLIC)
        assertThat(n.publicVersion).isNull()
    }

    /** La table propre aux messages ; celle des notifications d'échec, qui ne portent jamais de texte, ne bouge pas. */
    @Test
    fun `table des visibilites`() {
        assertThat(visibiliteDuMessage(PreviewMode.ALWAYS)).isEqualTo(NotificationCompat.VISIBILITY_PUBLIC)
        assertThat(visibiliteDuMessage(PreviewMode.WHEN_UNLOCKED)).isEqualTo(NotificationCompat.VISIBILITY_SECRET)
        assertThat(visibiliteDuMessage(PreviewMode.NEVER)).isEqualTo(NotificationCompat.VISIBILITY_SECRET)
        assertThat(PreviewMode.WHEN_UNLOCKED.ecranVerrouille().versNotificationCompat())
            .isEqualTo(NotificationCompat.VISIBILITY_PRIVATE)
    }

    private companion object {
        const val ADRESSE = "+33612345678"
        const val CONVERSATION = 7L
        const val MESSAGE = 42L
        const val TEXTE = "On se retrouve à 19 h devant la gare"
        const val CODE = "Votre code de vérification est 482913"
    }
}
