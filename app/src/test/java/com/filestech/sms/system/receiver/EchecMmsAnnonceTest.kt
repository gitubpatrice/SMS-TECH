package com.filestech.sms.system.receiver

import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.repository.OutgoingMessageMirror
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * 2026-12-04 — **l'échec d'un MMS sortant n'est annoncé que si son écriture a pris**, comme celui d'un SMS
 * (`SmsSentReceiver`). L'écriture est monotone : un accusé d'échec qui arrive sur une ligne déjà en échec, ou sur une
 * ligne qui n'existe plus, n'écrit rien — et ne doit pas reposer de notification.
 *
 * 2026-12-23 — et l'écriture porte la tentative de l'accusé : celui d'une tentative remplacée par un renvoi n'écrit rien.
 */
class EchecMmsAnnonceTest {

    private val miroir = mockk<OutgoingMessageMirror>()
    private val annonces = mutableListOf<Long>()

    private suspend fun echec(attempt: Int = 0): Boolean =
        ecrireEtAnnoncerEchecMms(LOCAL, CODE, miroir, attempt) { annonces += it }

    @Test
    fun `l'ecriture prend - l'echec est annonce, avec son code`() = runTest {
        coEvery { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 0) } returns true
        assertThat(echec()).isTrue()
        assertThat(annonces).containsExactly(LOCAL)
        coVerify(exactly = 1) { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 0) }
    }

    @Test
    fun `rien n'est ecrit - rien n'est annonce`() = runTest {
        coEvery { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 0) } returns false
        assertThat(echec()).isFalse()
        assertThat(annonces).isEmpty()
    }

    /** 2026-12-23 — la tentative de l'accusé va jusqu'à l'écriture, qui ne prend que pour elle (`SendAttemptStatusTest`). */
    @Test
    fun `la tentative de l'accuse est celle de l'ecriture`() = runTest {
        coEvery { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 2) } returns true
        assertThat(echec(attempt = 2)).isTrue()
        coVerify(exactly = 1) { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 2) }
        coVerify(exactly = 0) { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, 0) }
    }

    // ── Le résultat de quelle tentative ? ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `le resultat de la tentative en cours s'applique`() {
        assertThat(resultatDeLaTentativeEnCours(tentativeDuResultat = 0, tentativeEnCours = 0)).isTrue()
        assertThat(resultatDeLaTentativeEnCours(tentativeDuResultat = 3, tentativeEnCours = 3)).isTrue()
    }

    /**
     * Le renvoi a rouvert la ligne en tentative 1 ; l'accusé tardif du premier envoi (0) — y compris celui d'un envoi
     * fait avant la mise à jour, qui ne porte aucune tentative et compte donc pour 0 — ne la règle pas.
     */
    @Test
    fun `le resultat d'une tentative remplacee est ignore`() {
        assertThat(resultatDeLaTentativeEnCours(tentativeDuResultat = 0, tentativeEnCours = 1)).isFalse()
        assertThat(resultatDeLaTentativeEnCours(tentativeDuResultat = 1, tentativeEnCours = 2)).isFalse()
    }

    @Test
    fun `ligne illisible - le resultat passe, l'ecriture filtree tranchera`() {
        assertThat(resultatDeLaTentativeEnCours(tentativeDuResultat = 1, tentativeEnCours = null)).isTrue()
    }

    private companion object {
        const val LOCAL = 12L
        const val CODE = 4
    }
}
