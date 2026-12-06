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
 * 2026-12-06 (courriel de Nicole) — deux envois qui échouaient sans un mot le disent désormais.
 *
 * - **L'envoi non confirmé** : le chien de garde passe en échec un message resté sans accusé un quart d'heure. Il est
 *   peut-être parti : le texte le dit, et aucun bouton « Renvoyer » (l'écran demande une confirmation avant ce
 *   renvoi-là ; un bouton à une tape la contournerait), pas même quand le verrou de l'app change.
 * - **L'envoi programmé** abandonné, ou parti en partie : même canal, même politique de confidentialité, jamais de
 *   « Renvoyer », et un identifiant qui ne prend pas la place de l'échec d'un message.
 *
 * Ces tests lisent la notification réellement postée.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EchecNonConfirmeEtProgrammeTest {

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
        // Verrou de l'app coupé (réglages par défaut) : c'est le cas où un SMS reçoit « Renvoyer ».
        coEvery { reglages.hydratedOrNull() } returns AppSettings()
        coEvery { visibilite.verdictPour(any(), any()) } answers { verdict }
        coEvery { visibilite.ecranVerrouille() } returns CorrespondentVisibilityPolicy.EcranVerrouille.PRIVE
        modeAvion(false)
        notifier = OutgoingFailureNotifier(contexte, visibilite, reglages, mockk(relaxed = true))
    }

    private fun modeAvion(actif: Boolean) {
        Settings.Global.putInt(contexte.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (actif) 1 else 0)
    }

    private fun actives() = shadowOf(nm).activeNotifications.toList()

    private fun unique(): Notification = actives().single().notification

    private fun Notification.texte(): String = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun Notification.titre(): String = extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    private fun Notification.libelles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private fun nonConfirme() = runBlocking {
        notifier.notifierEchec(MESSAGE, ADRESSE, CONVERSATION, incertain = true)
    }

    private fun programme(destinataires: List<String> = listOf(ADRESSE), incertain: Boolean = false) = runBlocking {
        notifier.nonEnvoye(PROGRAMME, destinataires, CONVERSATION, incertain)
    }

    // --- Envoi non confirmé (chien de garde) ---

    @Test
    fun `non confirme - il le dit, sans bouton Renvoyer`() {
        nonConfirme()
        val n = unique()
        assertThat(n.texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_unconfirmed, ADRESSE))
        assertThat(n.titre()).isEqualTo(contexte.getString(R.string.send_failure_notification_title))
        assertThat(n.libelles()).isEmpty()
    }

    @Test
    fun `non confirme en mode avion - l'incertitude prime, toujours sans bouton`() {
        modeAvion(true)
        nonConfirme()
        assertThat(unique().texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_unconfirmed, ADRESSE))
        assertThat(unique().libelles()).isEmpty()
    }

    @Test
    fun `non confirme - le bouton ne revient pas quand le verrou change`() {
        nonConfirme()
        runBlocking { notifier.reappliquerActions(verrouApp = false) }
        assertThat(unique().libelles()).isEmpty()
        runBlocking { notifier.reappliquerActions(verrouApp = true) }
        runBlocking { notifier.reappliquerActions(verrouApp = false) }
        assertThat(unique().libelles()).isEmpty()
    }

    /** Un accusé arrivé en retard rend le message envoyé : `SmsSentReceiver` et `MmsSentReceiver` retirent l'avis. */
    @Test
    fun `non confirme puis accuse tardif - l'avis est retire`() {
        nonConfirme()
        notifier.retirer(MESSAGE)
        assertThat(actives()).isEmpty()
    }

    /**
     * Chaque accusé SENT appelle `retirer` : il ne doit effacer que l'avis de SON message, pas celui d'un autre
     * message de même rang modulo la plage (5 et 10 005), ni celui du programmé de même numéro.
     */
    @Test
    fun `retirer - seulement l'avis de ce message`() {
        nonConfirme()
        runBlocking { notifier.notifierEchec(5L, ADRESSE, CONVERSATION) }
        programme()
        assertThat(actives()).hasSize(3)

        notifier.retirer(5L + OutgoingFailureNotifier.PLAGE_IDS)
        // Même numéro que le programmé n° 7, mais lui porte une étiquette.
        notifier.retirer(PROGRAMME)
        assertThat(actives()).hasSize(3)

        notifier.retirer(5L)
        assertThat(actives()).hasSize(2)
    }

    // --- Envoi programmé ---

    @Test
    fun `programme non parti - son texte, sans bouton`() {
        programme()
        val n = unique()
        assertThat(n.texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_scheduled, ADRESSE))
        assertThat(n.titre()).isEqualTo(contexte.getString(R.string.send_failure_notification_title))
        assertThat(n.libelles()).isEmpty()
    }

    @Test
    fun `programme vers un groupe - les membres, separes proprement`() {
        programme(listOf(ADRESSE, AUTRE))
        assertThat(unique().texte()).isEqualTo(
            contexte.getString(R.string.send_failure_notification_body_scheduled, "$ADRESSE, $AUTRE"),
        )
    }

    @Test
    fun `programme non parti en mode avion - la notification le dit`() {
        modeAvion(true)
        programme()
        assertThat(unique().texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_airplane, ADRESSE))
        assertThat(unique().libelles()).isEmpty()
    }

    @Test
    fun `programme interrompu - il est peut-etre parti`() {
        programme(incertain = true)
        assertThat(unique().texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_unconfirmed, ADRESSE))
    }

    @Test
    fun `programme - apercu masque, le destinataire reste anonyme`() {
        verdict = CorrespondentVisibilityPolicy.Verdict.ANONYMISER
        programme()
        val anonyme = contexte.getString(R.string.send_failure_notification_unknown_recipient)
        assertThat(unique().texte())
            .isEqualTo(contexte.getString(R.string.send_failure_notification_body_scheduled, anonyme))
        assertThat(unique().texte()).doesNotContain(ADRESSE)
    }

    @Test
    fun `programme - coffre ou session leurre, rien n'est poste`() {
        verdict = CorrespondentVisibilityPolicy.Verdict.TAIRE
        programme()
        assertThat(actives()).isEmpty()
    }

    /** Le correspondant passe au Coffre après la pose : à la repose suivante, l'avis disparaît. */
    @Test
    fun `programme - le verdict est refait a la repose`() {
        programme()
        runBlocking { notifier.reappliquerActions(verrouApp = false) }
        assertThat(unique().libelles()).isEmpty()
        verdict = CorrespondentVisibilityPolicy.Verdict.TAIRE
        runBlocking { notifier.reappliquerActions(verrouApp = true) }
        assertThat(actives()).isEmpty()
    }

    /** L'avis d'un programmé est retrouvé comme un échec d'envoi de sa conversation (Coffre, suppression). */
    @Test
    fun `programme - reconnu comme un echec d'envoi de sa conversation`() {
        programme()
        val sbn = actives().single()
        assertThat(OutgoingFailureNotifier.estUnEchecDEnvoiDe(sbn, CONVERSATION)).isTrue()
        assertThat(OutgoingFailureNotifier.estUnEchecDEnvoiDe(sbn, CONVERSATION + 1)).isFalse()
    }

    /**
     * Le programmé n° 7 a le même numéro de notification que le message n° 7 : son étiquette les sépare, l'un ne
     * remplace pas l'autre, dans un sens comme dans l'autre.
     */
    @Test
    fun `programme - son avis et l'echec du message de meme numero coexistent`() {
        runBlocking { notifier.notifierEchec(PROGRAMME, ADRESSE, CONVERSATION) }
        programme()
        runBlocking { notifier.notifierEchec(PROGRAMME, ADRESSE, CONVERSATION) }

        assertThat(actives()).hasSize(2)
        assertThat(actives().map { it.id }.distinct()).hasSize(1)
        assertThat(actives().map { it.tag }).containsExactly(null, OutgoingFailureNotifier.TAG_PROGRAMME)
    }

    /** Relancé depuis sa liste et parti à tous : son avis seul est retiré, pas l'échec du message de même numéro. */
    @Test
    fun `retirerProgramme - seulement l'avis du programme`() {
        runBlocking { notifier.notifierEchec(PROGRAMME, ADRESSE, CONVERSATION) }
        programme()

        notifier.retirerProgramme(PROGRAMME)

        assertThat(actives().single().tag).isNull()
    }

    private companion object {
        const val MESSAGE = 43L
        const val PROGRAMME = 7L
        const val CONVERSATION = 8L
        const val ADRESSE = "+33612345678"
        const val AUTRE = "+33698765432"
    }
}
