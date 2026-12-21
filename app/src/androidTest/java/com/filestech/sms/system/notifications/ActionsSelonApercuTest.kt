package com.filestech.sms.system.notifications

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.LockMode
import com.filestech.sms.domain.settings.PreviewMode
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * 2026-12-21 — **"Copy 482913" and "Delete" on the notification ACTUALLY posted, for each preview setting.**
 *
 * "Only after unlock" shows the message once the phone is unlocked (PR #168, #177); both buttons are now offered
 * there too (see [texteMontreSelon]). These tests read the active notifications of a real Android 13+ device.
 * Skipped on a locked phone: the SECRET notification is not shown there, by design.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = ANDROID_13)
class ActionsSelonApercuTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var notificateur: IncomingMessageNotifier

    @Inject lateinit var reglages: SettingsRepository

    @Inject lateinit var conversations: ConversationRepository

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private var avant: AppSettings? = null
    private var conversationId = 0L

    @Before
    fun preparer(): Unit = runBlocking {
        hilt.inject()
        assumeFalse(
            "phone is locked",
            contexte.getSystemService(KeyguardManager::class.java).isDeviceLocked,
        )
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(contexte.packageName, Manifest.permission.POST_NOTIFICATIONS)
        // Hilt's test application does not create the channels (`MainApplication` does): without them, nothing is
        // posted.
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        avant = reglages.hydratedOrNull()
        conversationId = (conversations.findOrCreate(listOf(PhoneAddress.of(ADRESSE))) as Outcome.Success).value.id
    }

    @After
    fun nettoyer(): Unit = runBlocking {
        nm.cancel(conversationTagFor(conversationId), notificationIdFor(MESSAGE))
        avant?.let { reglages.update { _ -> it } }
        conversations.delete(conversationId)
    }

    private fun poster(mode: PreviewMode): Notification = runBlocking {
        reglages.update {
            it.copy(
                notifications = it.notifications.copy(enabled = true, previewMode = mode, deleteAction = true),
                security = it.security.copy(lockMode = LockMode.OFF),
            )
        }
        notificateur.notifyIncoming(ADRESSE, CODE, MESSAGE, conversationId)
        postee()
    }

    /** `notify` returns before Android has posted the notification: wait for it, at most [ATTENTE_MS]. */
    private fun postee(): Notification {
        val limite = SystemClock.elapsedRealtime() + ATTENTE_MS
        while (true) {
            nm.activeNotifications.firstOrNull { it.tag == conversationTagFor(conversationId) }
                ?.let { return it.notification }
            check(SystemClock.elapsedRealtime() < limite) { "no notification posted" }
            SystemClock.sleep(PAS_MS)
        }
    }

    private fun Notification.libelles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private val copier get() = contexte.getString(R.string.notif_copy_code_label, "482913")

    private val supprimer get() = contexte.getString(R.string.action_delete)

    @Test
    fun toujours_copierEtSupprimer() {
        assertThat(poster(PreviewMode.ALWAYS).libelles()).containsAtLeast(copier, supprimer).inOrder()
    }

    @Test
    fun uniquementApresDeverrouillage_copierEtSupprimer_etRienSurLaVersionPublique() {
        val n = poster(PreviewMode.WHEN_UNLOCKED)

        assertThat(n.libelles()).containsAtLeast(copier, supprimer).inOrder()
        assertThat(n.libelles().first()).isEqualTo(copier)
        val boutons = n.actions.filter { it.title.toString() in listOf(copier, supprimer) }
        assertThat(boutons.map { it.isAuthenticationRequired }).containsExactly(true, true)
        assertThat(n.visibility).isEqualTo(Notification.VISIBILITY_SECRET)
        assertThat(n.publicVersion?.actions.orEmpty()).isEmpty()
    }

    @Test
    fun jamais_niCopierNiSupprimer() {
        val libelles = poster(PreviewMode.NEVER).libelles()

        assertThat(libelles).doesNotContain(copier)
        assertThat(libelles).doesNotContain(supprimer)
    }

    private companion object {
        const val ADRESSE = "+33600000529"
        const val MESSAGE = 529_529L
        const val CODE = "Votre code de vérification est 482913"
        const val ATTENTE_MS = 5_000L
        const val PAS_MS = 100L
    }
}

private const val ANDROID_13 = 33
