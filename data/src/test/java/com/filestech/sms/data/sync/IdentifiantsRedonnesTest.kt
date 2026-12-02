package com.filestech.sms.data.sync

import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.TelephonyReader.DeltaRow
import com.filestech.sms.data.sms.TelephonyReader.SmsFingerprint
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageType
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 — **un identifiant de SMS redonné à un autre message** ([IdentifiantsRedonnes]).
 *
 * Le bord dangereux est de prendre le MÊME message pour un autre : sa ligne serait retirée puis réimportée (son
 * état local perdu), ou un message envoyé d'ici effacé. L'autre bord laisse le défaut d'origine : le nouveau SMS
 * jamais importé, l'ancien affiché à sa place.
 */
class IdentifiantsRedonnesTest {

    private fun sms(
        id: Long,
        adresse: String = "+33612345678",
        corps: String = "Bonjour",
        sens: MessageDirection = MessageDirection.INCOMING,
        date: Long = 1_000L,
    ) = MessageEntity(
        conversationId = 1L,
        telephonyUri = "content://sms/$id",
        address = adresse,
        body = corps,
        type = MessageType.SMS,
        direction = sens,
        date = date,
        dateSent = null,
    )

    private fun ligne(id: Long, entite: MessageEntity) = DeltaRow(id, entite)

    @Test fun `le curseur redescend sous le fournisseur, jamais a zero`() {
        // Le haut de la table supprimé : les prochains SMS reprendront 19 et 20.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 15, maxId = 18))).isEqualTo(18L)
        // Rien au-dessus du curseur n'a disparu.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 15, maxId = 20))).isEqualTo(20L)
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 16, maxId = 21))).isEqualTo(20L)
        // Vide ou illisible : un curseur à zéro rouvrirait la première synchronisation.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 0, maxId = 0))).isEqualTo(20L)
    }

    @Test fun `le meme message n est pas un autre`() {
        val local = sms(11)
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11))).isFalse()
        // Le numéro écrit autrement : la clé de la liste noire, comme le garde de l'effaceur.
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, adresse = "0612345678"))).isFalse()
        // Un envoi dont la date est réécrite de quelques secondes quand il part reste le même message.
        val envoi = sms(12, sens = MessageDirection.OUTGOING, date = 1_000L)
        assertThat(
            IdentifiantsRedonnes.estUnAutreMessage(envoi, sms(12, sens = MessageDirection.OUTGOING, date = 31_000L)),
        ).isFalse()
        // Une adresse absente d'un côté ne prouve rien.
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, adresse = ""))).isFalse()
    }

    @Test fun `une sentinelle de reaction n est pas un autre message`() {
        // Relecture GPT : la trace locale d'une réaction porte un corps vide, la copie système le texte parti.
        val recue = sms(13, corps = "").copy(hidden = true)
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(recue, sms(13, corps = "Reacted ❤️ to «Bonjour»")))
            .isFalse()
        val envoyee = sms(14, corps = "", sens = MessageDirection.OUTGOING).copy(hidden = true)
        assertThat(
            IdentifiantsRedonnes.estUnAutreMessage(envoyee, sms(14, corps = "👍", sens = MessageDirection.OUTGOING)),
        ).isFalse()
        // Mais son identifiant redonné à un message d'une autre heure se voit encore.
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(recue, sms(13, corps = "Nouveau", date = 600_000L)))
            .isTrue()
    }

    @Test fun `un autre message sous la meme adresse`() {
        val local = sms(11)
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, corps = "Rappel"))).isTrue()
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, adresse = "+33698765432"))).isTrue()
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, sens = MessageDirection.OUTGOING))).isTrue()
        // Le même « Bonjour » du même correspondant, reçu deux minutes plus tard : sa date le distingue.
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, date = 121_000L))).isTrue()
        // À la limite : 60 s pile, c'est encore le même.
        assertThat(IdentifiantsRedonnes.estUnAutreMessage(local, sms(11, date = 61_000L))).isFalse()
    }

    @Test fun `la decision retire l ancien et importe le nouveau sous le curseur`() {
        val ancien = sms(11, corps = "essai-lu")
        val nouveau = sms(11, corps = "essai-nonlu", date = 5_000L)
        val decision = IdentifiantsRedonnes.decide(listOf(ligne(11, nouveau)), listOf(ancien), curseur = 11L)
        assertThat(decision.aRetirer).containsExactly("content://sms/11")
        assertThat(decision.aImporter).containsExactly(nouveau)
    }

    @Test fun `au-dessus du curseur, l import le fera`() {
        val ancien = sms(19, corps = "supprime")
        val nouveau = sms(19, corps = "arrive", date = 5_000L)
        val decision = IdentifiantsRedonnes.decide(listOf(ligne(19, nouveau)), listOf(ancien), curseur = 18L)
        assertThat(decision.aRetirer).containsExactly("content://sms/19")
        assertThat(decision.aImporter).isEmpty()
    }

    @Test fun `rien sans preuve positive`() {
        // Le même message : rien.
        assertThat(IdentifiantsRedonnes.decide(listOf(ligne(11, sms(11))), listOf(sms(11)), 11L).aRetirer)
            .isEmpty()
        // Une ligne du système sans équivalent ici (un numéro bloqué, un message supprimé ici) : jamais importée.
        val sansLocal = IdentifiantsRedonnes.decide(listOf(ligne(7, sms(7))), emptyList(), curseur = 11L)
        assertThat(sansLocal.aRetirer).isEmpty()
        assertThat(sansLocal.aImporter).isEmpty()
        // Une ligne locale sans adresse système ne désigne rien.
        val detachee = sms(11).copy(telephonyUri = null)
        assertThat(
            IdentifiantsRedonnes.decide(listOf(ligne(11, sms(11, corps = "autre"))), listOf(detachee), 11L)
                .aRetirer,
        ).isEmpty()
    }
}
