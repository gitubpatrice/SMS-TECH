package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.MainActivity
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.domain.settings.AppSettings
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 2026-12-04 — **toucher la notification d'un envoi en échec ouvre sa conversation**, plus seulement l'appli (Patrice).
 * Ces tests lisent l'intention que porte la notification réellement postée : celle que `MainActivity` route vers
 * `AppRoot`, qui n'ouvre une conversation que si le jeton est le bon (audit H2).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TapEchecOuvreConversationTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val visibilite = mockk<CorrespondentVisibilityPolicy>()
    private val jeton = mockk<NotificationIntentToken>()
    private lateinit var notifier: OutgoingFailureNotifier

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        coEvery { reglages.hydratedOrNull() } returns AppSettings()
        coEvery { visibilite.verdictPour(any(), any()) } returns CorrespondentVisibilityPolicy.Verdict.NOMMER
        coEvery { visibilite.ecranVerrouille() } returns CorrespondentVisibilityPolicy.EcranVerrouille.PRIVE
        coEvery { jeton.current() } returns JETON
        notifier = OutgoingFailureNotifier(contexte, visibilite, reglages, jeton)
    }

    private fun poster(messageId: Long, conversationId: Long?, mms: Boolean = false) =
        runBlocking { notifier.notifierEchec(messageId, ADRESSE, conversationId, mms = mms) }

    private fun notification(messageId: Long): Notification =
        shadowOf(nm).activeNotifications.single {
            it.notification.extras.getLong("com.filestech.sms.notif.echec.message", -1L) == messageId
        }.notification

    private fun Notification.intentionDuTap(): Intent = shadowOf(contentIntent).savedIntent

    private fun Intent.estUneOuvertureDe(conversationId: Long) {
        assertThat(component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(action).isEqualTo(IncomingMessageNotifier.ACTION_OPEN_CONVERSATION)
        assertThat(getLongExtra(IncomingMessageNotifier.EXTRA_CONVERSATION_ID, -1L)).isEqualTo(conversationId)
        assertThat(getLongExtra(NotificationIntentToken.EXTRA_NAV_TOKEN, 0L)).isEqualTo(JETON)
    }

    private fun Intent.ouvreSeulementLAppli() {
        assertThat(component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(action).isNull()
        assertThat(hasExtra(IncomingMessageNotifier.EXTRA_CONVERSATION_ID)).isFalse()
        assertThat(hasExtra(NotificationIntentToken.EXTRA_NAV_TOKEN)).isFalse()
    }

    @Test
    fun `SMS en echec - le tap ouvre sa conversation, jeton compris`() {
        poster(MESSAGE, CONVERSATION)
        notification(MESSAGE).intentionDuTap().estUneOuvertureDe(CONVERSATION)
    }

    @Test
    fun `MMS en echec - le tap ouvre sa conversation, jeton compris`() {
        poster(MESSAGE, CONVERSATION, mms = true)
        notification(MESSAGE).intentionDuTap().estUneOuvertureDe(CONVERSATION)
    }

    @Test
    fun `conversation inconnue - le tap ouvre l'appli, comme avant`() {
        poster(MESSAGE, conversationId = null)
        notification(MESSAGE).intentionDuTap().ouvreSeulementLAppli()
    }

    @Test
    fun `jeton illisible - le tap ouvre l'appli, sans conversation`() {
        coEvery { jeton.current() } throws IllegalStateException("magasin illisible")
        poster(MESSAGE, CONVERSATION)
        notification(MESSAGE).intentionDuTap().ouvreSeulementLAppli()
    }

    /**
     * `filterEquals` ignore les extras : deux échecs de deux conversations ne doivent pas partager la même intention,
     * sinon la seconde pose réécrirait la conversation de la première. Leurs `data` diffèrent.
     */
    @Test
    fun `deux echecs, deux conversations - chacun garde la sienne`() {
        poster(MESSAGE, CONVERSATION)
        poster(AUTRE_MESSAGE, AUTRE_CONVERSATION)
        val premiere = notification(MESSAGE).intentionDuTap()
        val seconde = notification(AUTRE_MESSAGE).intentionDuTap()
        premiere.estUneOuvertureDe(CONVERSATION)
        seconde.estUneOuvertureDe(AUTRE_CONVERSATION)
        assertThat(premiere.filterEquals(seconde)).isFalse()
    }

    /**
     * Même action et même composant que le tap d'un message reçu : sans `data` propre, une collision de `requestCode`
     * ferait de l'un et l'autre le même `PendingIntent`. L'intention du message reçu n'a pas de `data`.
     */
    @Test
    fun `l'intention ne se confond pas avec celle d'un message recu`() {
        poster(MESSAGE, CONVERSATION)
        val recu = Intent(contexte, MainActivity::class.java)
            .setAction(IncomingMessageNotifier.ACTION_OPEN_CONVERSATION)
        assertThat(notification(MESSAGE).intentionDuTap().filterEquals(recu)).isFalse()
    }

    /**
     * L'entonnoir qui retire les notifications d'une conversation (ouverte, passée au Coffre, supprimée) retire aussi
     * son échec d'envoi — et seulement le sien. Avant, l'échec restait dans le volet après le passage au Coffre, et son
     * tap mènerait désormais à une conversation supprimée.
     */
    @Test
    fun `retirer les notifications d'une conversation retire son echec d'envoi, pas celui d'une autre`() {
        poster(MESSAGE, CONVERSATION)
        poster(AUTRE_MESSAGE, AUTRE_CONVERSATION, mms = true)
        val messages = IncomingMessageNotifier(
            context = contexte,
            settings = reglages,
            contacts = mockk(relaxed = true),
            activeConversationTracker = ActiveConversationTracker(),
            conversationDao = mockk(relaxed = true),
            intentToken = jeton,
            sonneries = mockk(relaxed = true),
            io = kotlinx.coroutines.Dispatchers.Unconfined,
        )

        messages.cancelAllForConversation(CONVERSATION)

        val restantes = shadowOf(nm).activeNotifications.map {
            it.notification.extras.getLong("com.filestech.sms.notif.echec.message", -1L)
        }
        assertThat(restantes).containsExactly(AUTRE_MESSAGE)
    }

    private companion object {
        const val MESSAGE = 44L
        const val AUTRE_MESSAGE = 45L
        const val CONVERSATION = 9L
        const val AUTRE_CONVERSATION = 10L
        const val JETON = 0x5EC12E7L
        const val ADRESSE = "+33612345678"
    }
}
