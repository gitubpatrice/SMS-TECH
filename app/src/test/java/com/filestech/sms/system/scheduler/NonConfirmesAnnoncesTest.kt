package com.filestech.sms.system.scheduler

import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.filestech.sms.domain.model.SendErrorCode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 (courriel de Nicole) — le chien de garde annonce ce qu'il passe en échec, et seulement cela.
 *
 * Nicole voyait « Not sent » dans la conversation sans en avoir été prévenue. [annoncerLesNonConfirmes] relit chaque
 * ligne lue avant le passage : une ligne confirmée entre-temps, en échec pour une autre raison (la radio l'a déjà
 * annoncé) ou supprimée ne doit pas produire un second avis.
 */
class NonConfirmesAnnoncesTest {

    private fun ligne(id: Long, status: MessageStatus = MessageStatus.PENDING, errorCode: Int? = null) = MessageEntity(
        id = id,
        conversationId = 3L,
        telephonyUri = null,
        address = "+33612345678",
        body = "Bonjour",
        type = MessageType.SMS,
        direction = MessageDirection.OUTGOING,
        date = 1_764_590_400_000L,
        dateSent = null,
        status = status,
        errorCode = errorCode,
    )

    private val retires = mutableListOf<Long>()

    private suspend fun annoncees(lues: List<MessageEntity>, apres: Map<Long, MessageEntity>): List<Long> {
        val vues = mutableListOf<Long>()
        annoncerLesNonConfirmes(lues, relire = { apres[it] }, retirer = { retires += it }) { vues += it.id }
        return vues
    }

    /**
     * Relecture GPT : l'accusé arrive entre la relecture et la pose de l'avis. Son `retirer` ne trouvait encore rien ;
     * l'avis restait, faux. Relu après la pose, il est retiré ; celui qui dit encore vrai reste.
     */
    @Test
    fun `un accuse arrive pendant la pose - l'avis est retire aussitot`() = runTest {
        val lectures = mutableMapOf(1L to 0, 2L to 0)
        val vues = mutableListOf<Long>()

        annoncerLesNonConfirmes(
            listOf(ligne(1), ligne(2)),
            relire = { id ->
                val n = lectures.getValue(id)
                lectures[id] = n + 1
                // La ligne 1 est confirmée juste après sa première relecture ; la 2 reste en échec.
                if (id == 1L && n > 0) {
                    ligne(id, MessageStatus.SENT)
                } else {
                    ligne(id, MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT)
                }
            },
            retirer = { retires += it },
        ) { vues += it.id }

        assertThat(vues).containsExactly(1L, 2L).inOrder()
        assertThat(retires).containsExactly(1L)
    }

    @Test
    fun `seule la ligne passee en echec par le chien de garde est annoncee`() = runTest {
        val lues = listOf(ligne(1), ligne(2), ligne(3), ligne(4))
        val apres = mapOf(
            1L to ligne(1, MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT),
            // Accusé arrivé entre la lecture et le passage : rien à dire.
            2L to ligne(2, MessageStatus.SENT),
            // La radio a déjà annoncé cet échec : pas de second avis.
            3L to ligne(3, MessageStatus.FAILED, errorCode = 1),
            // 4 : supprimée entre-temps.
        )

        assertThat(annoncees(lues, apres)).containsExactly(1L)
        // L'avis posé dit encore vrai à la relecture : il reste.
        assertThat(retires).isEmpty()
    }

    @Test
    fun `une ligne encore en attente n'est pas annoncee`() = runTest {
        val apres = mapOf(5L to ligne(5))

        assertThat(annoncees(listOf(ligne(5)), apres)).isEmpty()
    }

    @Test
    fun `chaque ligne passee en echec est annoncee une fois, dans l'ordre lu`() = runTest {
        val lues = listOf(ligne(8), ligne(6))
        val apres = mapOf(
            6L to ligne(6, MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT),
            8L to ligne(8, MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT),
        )

        assertThat(annoncees(lues, apres)).containsExactly(8L, 6L).inOrder()
    }

    /** Ces lignes ne sont plus en attente : le passage suivant ne les relirait pas. Une panne n'en perd qu'une. */
    @Test
    fun `une relecture ou un avis qui echoue n'empeche pas les suivants`() = runTest {
        val lues = listOf(ligne(1), ligne(2), ligne(3))
        val vues = mutableListOf<Long>()

        annoncerLesNonConfirmes(
            lues,
            relire = { id ->
                if (id == 1L) error("base illisible")
                ligne(id, MessageStatus.FAILED, SendErrorCode.WATCHDOG_TIMEOUT)
            },
            retirer = { retires += it },
        ) {
            if (it.id == 2L) error("notification refusée")
            vues += it.id
        }

        assertThat(vues).containsExactly(3L)
    }
}
