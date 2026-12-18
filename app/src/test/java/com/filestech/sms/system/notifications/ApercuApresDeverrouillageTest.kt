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
 * écran verrouillé sécurisé, avec une version publique sans le texte pour un écran qui ignorerait SECRET. « Copier le
 * code » et « Supprimer » restent réservés à « Toujours ». Ces tests lisent les notifications RÉELLEMENT postées.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ApercuApresDeverrouillageTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val conversations = mockk<ConversationDao>()
    private var apercu = PreviewMode.WHEN_UNLOCKED

    private fun appSettings() = AppSettings(
        notifications = NotificationSettings(
            enabled = true,
            style = NotificationStyle.HEADS_UP,
            previewMode = apercu,
            inlineReply = true,
            deleteAction = true,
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

    private val masque get() = contexte.getString(R.string.notif_preview_hidden_content)
    private val repondre get() = contexte.getString(R.string.notif_reply_label)
    private val marquerLu get() = contexte.getString(R.string.notif_mark_read_label)

    @Test
    fun `uniquement apres deverrouillage, le vrai texte en SECRET`() {
        poster()

        val n = message()
        assertThat(n.texte()).isEqualTo(TEXTE)
        assertThat(n.texteDuStyle()).isEqualTo(TEXTE)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
    }

    /** Pour un écran verrouillé qui ignorerait SECRET : l'expéditeur et « Nouveau message », sans actions. */
    @Test
    fun `uniquement apres deverrouillage, une version publique sans le texte ni les actions`() {
        poster()

        val n = message()
        val publique = n.publicVersion
        assertThat(publique).isNotNull()
        assertThat(publique!!.texte()).isEqualTo(masque)
        assertThat(publique.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
            .isEqualTo(n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertThat(publique.actions.orEmpty()).isEmpty()
        assertThat(publique.extras.toString()).doesNotContain(TEXTE)
    }

    /** Ni « Copier », ni le code dans les extras, ni « Supprimer » (réglage pourtant activé) : réservés à « Toujours ». */
    @Test
    fun `uniquement apres deverrouillage, ni copier ni supprimer`() {
        poster(CODE)

        val n = message()
        assertThat(n.texte()).isEqualTo(CODE)
        assertThat(n.libelles()).containsExactly(repondre, marquerLu).inOrder()
        assertThat(IdentiteNotif.depuis(n.extras)?.code).isNull()
    }

    /** Une repose (verrou de l'app activé ensuite) garde le texte, SECRET et la version publique. */
    @Test
    fun `une repose garde le texte, SECRET et la version publique`() {
        poster()

        runBlocking {
            notificateur().reappliquerActions(
                verrouApp = true,
                reponseActivee = true,
                suppressionActivee = true,
                apercuMontre = false,
            )
        }

        val n = message()
        assertThat(n.libelles()).containsExactly(marquerLu)
        assertThat(n.texte()).isEqualTo(TEXTE)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion?.texte()).isEqualTo(masque)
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
