package com.filestech.sms.ui.screens.thread

import com.filestech.sms.domain.model.Message
import com.filestech.sms.ui.components.BurstPosition
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 (courriel de Nicole, groupes avec des iPhone) — une rafale de bulles est celle d'UN expéditeur.
 *
 * Seul le sens était comparé : deux membres d'un groupe qui écrivaient à moins d'une minute d'écart formaient une
 * rafale, et la bulle du second perdait son nom (posé sur Solo/First seulement). Sur ses captures : le « Laughed at… »
 * de Tina collé sous le message de Twit, sans nom, alors que la notification disait « Tina ».
 */
class RafaleParExpediteurTest {

    private fun recu(id: Long, date: Long, de: String) = message(id, date, de, Message.Direction.INCOMING)

    private fun envoye(id: Long, date: Long, a: String = "+15550000000") =
        message(id, date, a, Message.Direction.OUTGOING)

    private fun message(id: Long, date: Long, address: String, direction: Message.Direction) = Message(
        id = id,
        conversationId = 1L,
        address = address,
        body = "Test $id",
        type = Message.Type.MMS,
        direction = direction,
        date = date,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.DELIVERED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private fun positions(fil: List<Message>): List<BurstPosition> =
        fil.indices.map { i -> computeBurstPosition(fil.getOrNull(i - 1), fil[i], fil.getOrNull(i + 1)) }

    @Test
    fun `deux membres a moins d'une minute - deux rafales, chacune avec son nom`() {
        val fil = listOf(
            recu(1, MIDI, de = TWIT),
            recu(2, MIDI + 40_000L, de = TINA),
        )

        assertThat(positions(fil)).containsExactly(BurstPosition.Solo, BurstPosition.Solo).inOrder()
    }

    @Test
    fun `trois reactions de trois membres en rafale - aucune ne perd son nom`() {
        val fil = listOf(
            recu(1, MIDI, de = TINA),
            recu(2, MIDI + 5_000L, de = TWIT),
            recu(3, MIDI + 10_000L, de = TINA),
        )

        assertThat(positions(fil)).containsExactly(BurstPosition.Solo, BurstPosition.Solo, BurstPosition.Solo).inOrder()
    }

    @Test
    fun `un meme membre reste groupe, quelle que soit l'ecriture de son numero`() {
        val fil = listOf(
            recu(1, MIDI, de = TINA),
            recu(2, MIDI + 10_000L, de = "5552223333/TYPE=PLMN"),
            recu(3, MIDI + 20_000L, de = "+1 (555) 222-3333"),
        )

        assertThat(positions(fil))
            .containsExactly(BurstPosition.First, BurstPosition.Middle, BurstPosition.Last).inOrder()
    }

    @Test
    fun `les envois restent groupes - l'adresse d'un envoi n'est pas un expediteur`() {
        val fil = listOf(
            envoye(1, MIDI, a = "+15552223333;+15554445555"),
            envoye(2, MIDI + 10_000L, a = "+15554445555"),
        )

        assertThat(positions(fil)).containsExactly(BurstPosition.First, BurstPosition.Last).inOrder()
    }

    @Test
    fun `la regle d'avant tient toujours - une minute de plus, ou l'autre sens, ferme la rafale`() {
        val fil = listOf(
            recu(1, MIDI, de = TINA),
            recu(2, MIDI + 60_000L, de = TINA),
            recu(3, MIDI + 120_001L, de = TINA),
            envoye(4, MIDI + 121_000L),
        )

        assertThat(positions(fil))
            .containsExactly(BurstPosition.First, BurstPosition.Last, BurstPosition.Solo, BurstPosition.Solo).inOrder()
    }

    private companion object {
        /** Un midi quelconque : loin de minuit, la frontière du jour n'entre pas en jeu. */
        const val MIDI = 1_764_590_400_000L
        const val TINA = "+15552223333"
        const val TWIT = "+15556667777"
    }
}
