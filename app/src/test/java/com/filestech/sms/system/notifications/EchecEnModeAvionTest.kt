package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.R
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
 * 2026-12-03 — **un SMS refusé en mode avion le dit.** Un utilisateur dont chaque message échouait (courriel du 3-12)
 * avait mis son téléphone en mode avion sans s'en rendre compte ; la notification ne disait que « impossible
 * d'envoyer ». Ces tests lisent la notification réellement postée, réglage d'Android posé dans un sens puis dans
 * l'autre.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EchecEnModeAvionTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val visibilite = mockk<CorrespondentVisibilityPolicy>()
    private var verdict = CorrespondentVisibilityPolicy.Verdict.NOMMER

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        coEvery { reglages.hydratedOrNull() } returns AppSettings()
        coEvery { visibilite.verdictPour(any(), any()) } answers { verdict }
        coEvery { visibilite.ecranVerrouille() } returns CorrespondentVisibilityPolicy.EcranVerrouille.PRIVE
    }

    private fun modeAvion(actif: Boolean) {
        Settings.Global.putInt(contexte.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (actif) 1 else 0)
    }

    private fun notificationDEchec(): Notification {
        val notifier = OutgoingFailureNotifier(contexte, visibilite, reglages)
        runBlocking { notifier.notifierEchec(MESSAGE, ADRESSE, CONVERSATION) }
        return shadowOf(nm).activeNotifications.single().notification
    }

    private fun Notification.texte(): String = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun Notification.titre(): String = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    @Test
    fun `mode avion coupe - le texte reste celui d'avant`() {
        modeAvion(false)
        val n = notificationDEchec()
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body, ADRESSE))
    }

    @Test
    fun `mode avion active - la notification le dit, titre et action inchanges`() {
        modeAvion(true)
        val n = notificationDEchec()
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body_airplane, ADRESSE))
        assertThat(n.texte()).contains("airplane mode is on")
        assertThat(n.titre()).isEqualTo(contexte.getString(R.string.send_failure_notification_title))
        assertThat(n.actions.orEmpty().map { it.title.toString() })
            .containsExactly(contexte.getString(R.string.action_retry))
    }

    @Test
    fun `mode avion et apercu masque - le destinataire reste anonyme`() {
        verdict = CorrespondentVisibilityPolicy.Verdict.ANONYMISER
        modeAvion(true)
        val n = notificationDEchec()
        val anonyme = contexte.getString(R.string.send_failure_notification_unknown_recipient)
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body_airplane, anonyme))
        assertThat(n.texte()).doesNotContain(ADRESSE)
    }

    private companion object {
        const val MESSAGE = 42L
        const val CONVERSATION = 7L
        const val ADRESSE = "+33612345678"
    }
}
