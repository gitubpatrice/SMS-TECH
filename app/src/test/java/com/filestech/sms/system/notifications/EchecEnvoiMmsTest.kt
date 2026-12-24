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
 * 2026-12-04 — **un MMS qui ne part pas le dit, comme un SMS.** Jusqu'ici seule la ligne « Non envoyé » sous la bulle
 * l'indiquait : appli fermée, l'utilisateur ne l'apprenait qu'en rouvrant le fil. Ces tests lisent la notification
 * réellement postée.
 *
 * Ce qui la distingue de celle d'un SMS : **aucun bouton « Réessayer »**. Le renvoi d'un MMS n'existait pas alors ;
 * depuis le 2026-12-23 il se fait depuis la conversation, où le texte envoie l'utilisateur, et pas depuis la notification
 * (cf. `OutgoingFailureNotifier.notifierEchec`). Le bouton ne doit pas revenir quand le verrou de l'app change
 * (`reappliquerActions`).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EchecEnvoiMmsTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val reglages = mockk<SettingsRepository>()
    private val visibilite = mockk<CorrespondentVisibilityPolicy>()
    private var verdict = CorrespondentVisibilityPolicy.Verdict.NOMMER
    private lateinit var notifier: OutgoingFailureNotifier

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        // Verrou de l'app coupé (réglages par défaut) : c'est le cas où un SMS reçoit « Réessayer ».
        coEvery { reglages.hydratedOrNull() } returns AppSettings()
        coEvery { visibilite.verdictPour(any(), any()) } answers { verdict }
        coEvery { visibilite.ecranVerrouille() } returns CorrespondentVisibilityPolicy.EcranVerrouille.PRIVE
        modeAvion(false)
        notifier = OutgoingFailureNotifier(contexte, visibilite, reglages, mockk(relaxed = true))
    }

    private fun modeAvion(actif: Boolean) {
        Settings.Global.putInt(contexte.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (actif) 1 else 0)
    }

    private fun echecMms(adresse: String? = ADRESSE): Notification {
        runBlocking { notifier.notifierEchec(MESSAGE, adresse, CONVERSATION, mms = true) }
        return shadowOf(nm).activeNotifications.single().notification
    }

    private fun Notification.texte(): String = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun Notification.titre(): String = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.libelles(): List<String> = actions.orEmpty().map { it.title.toString() }

    @Test
    fun `un MMS en echec - son texte, le titre des echecs, aucun bouton Reessayer`() {
        val n = echecMms()
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body_mms, ADRESSE))
        assertThat(n.texte()).contains("MMS")
        assertThat(n.titre()).isEqualTo(contexte.getString(R.string.send_failure_notification_title))
        assertThat(n.libelles()).isEmpty()
    }

    @Test
    fun `un MMS en echec en mode avion - la notification le dit, toujours sans bouton`() {
        modeAvion(true)
        val n = echecMms()
        assertThat(n.texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_mms_airplane, ADRESSE))
        assertThat(n.texte()).contains("airplane mode is on")
        assertThat(n.libelles()).isEmpty()
    }

    /** Le verrou de l'app change : les notifications d'échec sont reposées. Celle d'un MMS ne gagne pas de bouton. */
    @Test
    fun `le bouton Reessayer ne revient pas quand le verrou change`() {
        echecMms()
        runBlocking { notifier.reappliquerActions(verrouApp = false) }
        assertThat(shadowOf(nm).activeNotifications.single().notification.libelles()).isEmpty()
        runBlocking { notifier.reappliquerActions(verrouApp = true) }
        runBlocking { notifier.reappliquerActions(verrouApp = false) }
        assertThat(shadowOf(nm).activeNotifications.single().notification.libelles()).isEmpty()
    }

    /** Témoin : le SMS, lui, garde son bouton — c'est le même notificateur. */
    @Test
    fun `temoin - un SMS en echec garde Reessayer`() {
        runBlocking { notifier.notifierEchec(MESSAGE, ADRESSE, CONVERSATION) }
        val n = shadowOf(nm).activeNotifications.single().notification
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body, ADRESSE))
        assertThat(n.libelles()).containsExactly(contexte.getString(R.string.action_retry))
    }

    /** Un MMS de groupe est UNE ligne, dont l'adresse est la liste des membres : « a;b » ne s'affiche pas tel quel. */
    @Test
    fun `MMS de groupe - les membres, separes proprement`() {
        val n = echecMms("+33612345678;+33698765432")
        assertThat(n.texte()).isEqualTo(
            contexte.getString(R.string.send_failure_notification_body_mms, "+33612345678, +33698765432"),
        )
        assertThat(n.texte()).doesNotContain(";")
    }

    @Test
    fun `apercu masque - le destinataire reste anonyme`() {
        verdict = CorrespondentVisibilityPolicy.Verdict.ANONYMISER
        val n = echecMms()
        val anonyme = contexte.getString(R.string.send_failure_notification_unknown_recipient)
        assertThat(n.texte()).isEqualTo(contexte.getString(R.string.send_failure_notification_body_mms, anonyme))
        assertThat(n.texte()).doesNotContain(ADRESSE)
    }

    @Test
    fun `coffre ou session leurre - rien n'est poste`() {
        verdict = CorrespondentVisibilityPolicy.Verdict.TAIRE
        runBlocking { notifier.notifierEchec(MESSAGE, ADRESSE, CONVERSATION, mms = true) }
        assertThat(shadowOf(nm).activeNotifications).isEmpty()
    }

    @Test
    fun `adresse affichee - regles pures`() {
        assertThat(adresseAffichee("+33612345678")).isEqualTo("+33612345678")
        assertThat(adresseAffichee("+33612345678;+33698765432")).isEqualTo("+33612345678, +33698765432")
        assertThat(adresseAffichee(" +336 ; ; +337 ")).isEqualTo("+336, +337")
        // Suffixe de passerelle MMS et caractère invisible (RLO) retirés, comme pour l'expéditeur d'un MMS reçu.
        assertThat(adresseAffichee("+33612345678/TYPE=PLMN")).isEqualTo("+33612345678")
        assertThat(adresseAffichee("\u202E+33612345678")).isEqualTo("+33612345678")
        assertThat(adresseAffichee(";;")).isEmpty()
    }

    private companion object {
        const val MESSAGE = 43L
        const val CONVERSATION = 8L
        const val ADRESSE = "+33612345678"
    }
}
