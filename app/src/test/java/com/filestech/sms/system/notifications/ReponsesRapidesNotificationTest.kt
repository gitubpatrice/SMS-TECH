package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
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
import com.filestech.sms.domain.settings.SendingSettings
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
 * 2026-12-06 — **les réponses rapides sous « Répondre »** : la notification d'un message reçu propose les phrases de
 * l'utilisateur (ou celles de l'application) comme choix de la saisie ; une liste vidée n'en propose aucune ; et la
 * repose qui suit un changement de verrou les garde. Lu sur les notifications RÉELLEMENT postées.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReponsesRapidesNotificationTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val conversations = mockk<ConversationDao>()
    private var verrou = LockMode.OFF
    private var phrases: List<String>? = null

    private fun appSettings() = AppSettings(
        notifications = NotificationSettings(
            enabled = true,
            style = NotificationStyle.HEADS_UP,
            previewMode = PreviewMode.ALWAYS,
            inlineReply = true,
        ),
        security = SecuritySettings(lockMode = verrou),
        sending = SendingSettings(quickReplies = phrases),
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

    private fun poster() = runBlocking { notificateur().notifyIncoming(ADRESSE, "Bonjour", MESSAGE, CONVERSATION) }

    private fun reappliquer(verrouApp: Boolean) = runBlocking {
        notificateur().reappliquerActions(
            verrouApp = verrouApp,
            reponseActivee = true,
            suppressionActivee = false,
            modeApercu = PreviewMode.ALWAYS,
        )
    }

    private fun message(): Notification =
        shadowOf(nm).activeNotifications.single { it.tag == conversationTagFor(CONVERSATION) }.notification

    /** Les choix de la saisie de « Répondre », `null` s'il n'y a pas de « Répondre ». */
    private fun choix(): List<String>? {
        val repondre = message().actions.orEmpty()
            .firstOrNull { it.title.toString() == contexte.getString(R.string.notif_reply_label) }
            ?: return null
        return repondre.remoteInputs.single().choices.orEmpty().map { it.toString() }
    }

    @Test
    fun `sans liste a soi, les phrases de l'application`() {
        poster()

        assertThat(choix()).containsExactly(
            contexte.getString(R.string.quick_reply_default_1),
            contexte.getString(R.string.quick_reply_default_2),
            contexte.getString(R.string.quick_reply_default_3),
            contexte.getString(R.string.quick_reply_default_4),
        ).inOrder()
    }

    @Test
    fun `les phrases de l'utilisateur, dans son ordre`() {
        phrases = listOf("Je suis en réunion", "OK")

        poster()

        assertThat(choix()).containsExactly("Je suis en réunion", "OK").inOrder()
    }

    @Test
    fun `une liste videe ne propose aucune phrase, Repondre reste`() {
        phrases = emptyList()

        poster()

        assertThat(choix()).isEmpty()
    }

    @Test
    fun `la repose apres un verrou pose puis retire garde les phrases`() {
        phrases = listOf("Je rappelle")
        poster()

        verrou = LockMode.PIN
        reappliquer(verrouApp = true)
        assertThat(choix()).isNull()

        verrou = LockMode.OFF
        reappliquer(verrouApp = false)
        assertThat(choix()).containsExactly("Je rappelle")
    }

    private companion object {
        const val ADRESSE = "+33612345678"
        const val CONVERSATION = 7L
        const val MESSAGE = 42L
    }
}
