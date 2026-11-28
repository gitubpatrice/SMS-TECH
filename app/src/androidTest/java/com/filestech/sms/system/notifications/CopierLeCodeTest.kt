package com.filestech.sms.system.notifications

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.ACTION_COPY_CODE
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.EXTRA_ADDRESS
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.EXTRA_CODE
import com.filestech.sms.system.notifications.NotificationActionReceiver.Companion.EXTRA_CONVERSATION_ID
import com.filestech.sms.ui.security.EXTRA_IS_SENSITIVE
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
 * 2026-11-28 — **« Copier 482913 »** depuis la notification d'un SMS de code, de bout en bout : la diffusion
 * réelle de l'action, le receveur de l'app, le presse-papiers relu par une activité au premier plan (Android 10 et
 * plus ne le laissent lire qu'à elle).
 *
 * À partir d'Android 13 : le code arrive marqué sensible ; une conversation passée au Coffre depuis la pose ne le
 * livre pas ; rien d'autre que 4 à 8 chiffres ASCII n'est copié. Avant Android 13, rien n'est copié. Sauté sur un
 * téléphone verrouillé : la copie y est refusée, c'est voulu.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CopierLeCodeTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Inject lateinit var conversations: ConversationRepository

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val creees = mutableListOf<Long>()

    @Before
    fun preparer() {
        hilt.inject()
        val gardien = contexte.getSystemService(KeyguardManager::class.java)
        assumeFalse("téléphone verrouillé : la copie y est refusée", gardien.isDeviceLocked)
        ecrire(AVANT)
    }

    @After
    fun nettoyer() = runBlocking {
        for (id in creees) {
            conversations.bulkMoveToVault(listOf(id), inVault = false)
            conversations.delete(id)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = ANDROID_13)
    fun toucherCopier_metLeCodeAuPressePapiers_marqueSensible() {
        toucherCopier(conversation(), "482913")

        val clip = attendre { it == "482913" }
        assertThat(clip).isNotNull()
        assertThat(clip!!.description.extras?.getBoolean(EXTRA_IS_SENSITIVE)).isTrue()
    }

    @Test
    @SdkSuppress(minSdkVersion = ANDROID_13)
    fun uneConversationPasseeAuCoffre_neLivrePasSonCode() {
        val id = conversation()
        runBlocking { conversations.bulkMoveToVault(listOf(id), inVault = true) }

        toucherCopier(id, "482913")

        assertThat(texteApres(ATTENTE_RIEN_MS)).isEqualTo(AVANT)
    }

    @Test
    @SdkSuppress(minSdkVersion = ANDROID_13)
    fun rienDAutreQueQuatreAHuitChiffres_nEstCopie() {
        val id = conversation()
        for (faux in listOf("abc123", "123", "123456789", "48 2913", "٤٨٢٩١٣")) toucherCopier(id, faux)

        assertThat(texteApres(ATTENTE_RIEN_MS)).isEqualTo(AVANT)
    }

    /** Décision de Patrice (2026-11-28) : avant Android 13, rien n'est copié, même un code valide. */
    @Test
    @SdkSuppress(maxSdkVersion = ANDROID_13 - 1)
    fun avantAndroid13_rienNEstCopie() {
        toucherCopier(conversation(), "482913")

        assertThat(texteApres(ATTENTE_RIEN_MS)).isEqualTo(AVANT)
    }

    private fun conversation(): Long = runBlocking {
        (conversations.findOrCreate(listOf(PhoneAddress.of(ADRESSE))) as Outcome.Success).value.id
    }.also { creees += it }

    private fun toucherCopier(conversationId: Long, code: String) {
        contexte.sendBroadcast(
            Intent(contexte, NotificationActionReceiver::class.java).apply {
                action = ACTION_COPY_CODE
                `package` = contexte.packageName
                putExtra(EXTRA_ADDRESS, ADRESSE)
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
                putExtra(EXTRA_CODE, code)
            },
        )
    }

    private fun pressePapiers(): ClipboardManager = compose.activity.getSystemService(ClipboardManager::class.java)

    private fun ecrire(texte: String) = compose.runOnUiThread {
        pressePapiers().setPrimaryClip(ClipData.newPlainText("test", texte))
    }

    private fun lire(): ClipData? {
        var clip: ClipData? = null
        compose.runOnUiThread { clip = pressePapiers().primaryClip }
        return clip
    }

    /** Le presse-papiers dès que son texte satisfait [voulu], au plus [ATTENTE_MS] ; `null` sinon. */
    private fun attendre(voulu: (String?) -> Boolean): ClipData? {
        val limite = SystemClock.elapsedRealtime() + ATTENTE_MS
        while (SystemClock.elapsedRealtime() < limite) {
            val clip = lire()
            if (voulu(clip?.getItemAt(0)?.text?.toString())) return clip
            SystemClock.sleep(PAS_MS)
        }
        return null
    }

    /** Le texte du presse-papiers après [ms] : laisse au receveur le temps de faire ce qu'il ne doit pas faire. */
    private fun texteApres(ms: Long): String? {
        SystemClock.sleep(ms)
        return lire()?.getItemAt(0)?.text?.toString()
    }

    private companion object {
        const val ANDROID_13 = 33
        const val ADRESSE = "+33600000528"
        const val AVANT = "rien de copié"
        const val ATTENTE_MS = 5_000L
        const val ATTENTE_RIEN_MS = 2_000L
        const val PAS_MS = 100L
    }
}
