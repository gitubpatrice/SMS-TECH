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
 */
class EchecMmsAnnonceTest {

    private val miroir = mockk<OutgoingMessageMirror>()
    private val annonces = mutableListOf<Long>()

    private suspend fun echec(): Boolean =
        ecrireEtAnnoncerEchecMms(LOCAL, CODE, miroir) { annonces += it }

    @Test
    fun `l'ecriture prend - l'echec est annonce, avec son code`() = runTest {
        coEvery { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, null) } returns true
        assertThat(echec()).isTrue()
        assertThat(annonces).containsExactly(LOCAL)
        coVerify(exactly = 1) { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, null) }
    }

    @Test
    fun `rien n'est ecrit - rien n'est annonce`() = runTest {
        coEvery { miroir.updateOutgoingStatus(LOCAL, MessageStatus.FAILED, CODE, null) } returns false
        assertThat(echec()).isFalse()
        assertThat(annonces).isEmpty()
    }

    private companion object {
        const val LOCAL = 12L
        const val CODE = 4
    }
}
