package com.filestech.sms.system.scheduler

import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.filestech.sms.domain.model.SendErrorCode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

/**
 * 2026-12-23 (courriel de Santiago du 19-12) — le chien de garde d'UN envoi MMS.
 *
 * Ses photos restaient « Envoi… », même après un redémarrage : Android ne rendait plus de verdict, et le chien de garde
 * général ne passe qu'à l'ouverture de l'appli, au démarrage ou toutes les 12 h. Celui-ci passe l'envoi en échec
 * supposé, et l'annonce, s'il attend toujours ; il ne dit rien d'un envoi déjà réglé.
 */
class ChienDeGardeMmsTest {

    private fun ligne(status: MessageStatus, errorCode: Int? = null) = MessageEntity(
        id = ID,
        conversationId = 3L,
        telephonyUri = null,
        address = "+15551234567",
        body = "",
        type = MessageType.MMS,
        direction = MessageDirection.OUTGOING,
        date = 1_766_500_000_000L,
        dateSent = null,
        status = status,
        errorCode = errorCode,
    )

    /** La base imitée : la ligne telle que [relire] la rend, que [promouvoir] fait basculer comme la vraie requête. */
    private var enBase: MessageEntity? = ligne(MessageStatus.PENDING)
    private val promotions = mutableListOf<EnvoiSurveille>()
    private val annoncees = mutableListOf<Long>()
    private val retirees = mutableListOf<Long>()

    private suspend fun passer(tentative: Int? = 0, apresLAnnonce: () -> Unit = {}): Boolean =
        passerEnEchecLEnvoiSansReponse(
            envoi = EnvoiSurveille(ID, tentative, CREE_LE),
            promouvoir = { envoi ->
                promotions += envoi
                val l = enBase
                if (l != null && l.status == MessageStatus.PENDING) {
                    enBase = l.copy(status = MessageStatus.FAILED, errorCode = SendErrorCode.WATCHDOG_TIMEOUT)
                    1
                } else {
                    0
                }
            },
            relire = { enBase },
            retirer = { retirees += it },
        ) {
            annoncees += it.id
            apresLAnnonce()
        }

    @Test
    fun `un envoi toujours en attente passe en echec suppose et s'annonce`() = runTest {
        assertThat(passer(tentative = 2)).isTrue()

        assertThat(promotions).containsExactly(EnvoiSurveille(ID, 2, CREE_LE))
        assertThat(enBase?.errorCode).isEqualTo(SendErrorCode.WATCHDOG_TIMEOUT)
        assertThat(annoncees).containsExactly(ID)
        assertThat(retirees).isEmpty()
    }

    @Test
    fun `un envoi confirme entre-temps ne s'annonce pas`() = runTest {
        enBase = ligne(MessageStatus.SENT)

        assertThat(passer()).isFalse()

        assertThat(annoncees).isEmpty()
        assertThat(enBase?.status).isEqualTo(MessageStatus.SENT)
    }

    /** Le chien de garde général l'a déjà passé en échec, et déjà annoncé : pas de second avis. */
    @Test
    fun `un envoi deja passe en echec par le chien de garde general ne s'annonce pas deux fois`() = runTest {
        enBase = ligne(MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT)

        assertThat(passer()).isFalse()

        assertThat(annoncees).isEmpty()
    }

    @Test
    fun `un message supprime ne touche a rien`() = runTest {
        enBase = null

        assertThat(passer()).isFalse()

        assertThat(promotions).isEmpty()
        assertThat(annoncees).isEmpty()
    }

    /** L'accusé d'Android arrive pendant la pose de l'avis : relu après, l'avis est retiré aussitôt. */
    @Test
    fun `un accuse arrive pendant la pose - l'avis est retire`() = runTest {
        assertThat(passer { enBase = ligne(MessageStatus.SENT) }).isTrue()

        assertThat(annoncees).containsExactly(ID)
        assertThat(retirees).containsExactly(ID)
    }

    @Test
    fun `la minuterie part dix minutes apres la prise en charge`() {
        val requete = ChienDeGardeMmsWorker.requete(EnvoiSurveille(ID, 4, CREE_LE))

        assertThat(requete.workSpec.initialDelay).isEqualTo(TimeUnit.MINUTES.toMillis(10))
    }

    @Test
    fun `l'envoi fait l'aller-retour, sans tentative ni date compris`() {
        val complet = EnvoiSurveille(ID, 4, CREE_LE)
        val sansRien = EnvoiSurveille(ID, null, null)

        assertThat(ChienDeGardeMmsWorker.entree(ChienDeGardeMmsWorker.requete(complet).workSpec.input))
            .isEqualTo(complet)
        assertThat(ChienDeGardeMmsWorker.entree(ChienDeGardeMmsWorker.requete(sansRien).workSpec.input))
            .isEqualTo(sansRien)
        assertThat(ChienDeGardeMmsWorker.entree(androidx.work.Data.EMPTY)).isNull()
    }

    @Test
    fun `un nom par message - un renvoi remplace la minuterie du meme message seulement`() {
        assertThat(ChienDeGardeMmsWorker.nom(ID)).isEqualTo(ChienDeGardeMmsWorker.nom(ID))
        assertThat(ChienDeGardeMmsWorker.nom(ID)).isNotEqualTo(ChienDeGardeMmsWorker.nom(ID + 1))
    }

    private companion object {
        const val ID = 42L
        const val CREE_LE = 1_766_500_000_000L
    }
}
