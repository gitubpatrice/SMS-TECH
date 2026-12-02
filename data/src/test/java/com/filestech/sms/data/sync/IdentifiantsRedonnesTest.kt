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
 * état local perdu), ou détachée au Coffre. L'autre bord laisse le défaut d'origine : le nouveau SMS jamais importé,
 * l'ancien affiché à sa place.
 */
class IdentifiantsRedonnesTest {

    private fun sms(
        id: Long,
        adresse: String = "+33612345678",
        corps: String = "Bonjour",
        sens: MessageDirection = MessageDirection.INCOMING,
        date: Long = 1_000L,
        heureReseau: Long? = null,
    ) = MessageEntity(
        conversationId = 1L,
        telephonyUri = "content://sms/$id",
        address = adresse,
        body = corps,
        type = MessageType.SMS,
        direction = sens,
        date = date,
        dateSent = heureReseau,
    )

    /** Une ligne lue chez Android : sa date brute est celle de l'entité, sauf quand le fournisseur n'en a pas. */
    private fun ligne(id: Long, entite: MessageEntity, dateFournisseur: Long = entite.date) =
        DeltaRow(id, entite, dateFournisseur)

    private fun autre(local: MessageEntity, systeme: MessageEntity, dateFournisseur: Long = systeme.date) =
        IdentifiantsRedonnes.estUnAutreMessage(local, ligne(0L, systeme, dateFournisseur))

    @Test fun `le curseur redescend sous le fournisseur, jamais a zero`() {
        // Le haut de la table supprimé : les prochains SMS reprendront 19 et 20.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 15, maxId = 18))).isEqualTo(18L)
        // Rien au-dessus du curseur n'a disparu.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 15, maxId = 20))).isEqualTo(20L)
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 16, maxId = 21))).isEqualTo(20L)
        // Vide ou illisible, l'empreinte ne le dit pas : un curseur à zéro rouvrirait la première synchronisation.
        assertThat(IdentifiantsRedonnes.curseurRattrape(20L, SmsFingerprint(count = 0, maxId = 0))).isEqualTo(20L)
    }

    @Test fun `le curseur d un fournisseur vide lit tout sans rouvrir la premiere passe`() {
        val vide = IdentifiantsRedonnes.CURSEUR_FOURNISSEUR_VIDE
        // Sous l'identifiant 1, que le fournisseur redonne au premier SMS ; zéro est la première synchronisation.
        assertThat(vide).isLessThan(1L)
        assertThat(vide).isNotEqualTo(0L)
        // Ni le rattrapage ni une arrivée ne le remontent : c'est l'import qui avancera.
        assertThat(IdentifiantsRedonnes.curseurRattrape(vide, SmsFingerprint(count = 1, maxId = 1))).isEqualTo(vide)
        assertThat(IdentifiantsRedonnes.curseurRattrape(vide, SmsFingerprint(count = 0, maxId = 0))).isEqualTo(vide)
        // Et rien n'est importé deux fois : l'import incrémental lit tout ce qui est au-dessus.
        val decision = IdentifiantsRedonnes.decide(listOf(ligne(1, sms(1, corps = "neuf"))), listOf(sms(1)), vide)
        assertThat(decision.aRetirer).containsExactly("content://sms/1")
        assertThat(decision.aImporter).isEmpty()
    }

    @Test fun `un fournisseur vide se prouve deux fois`() {
        assertThat(IdentifiantsRedonnes.fournisseurVide(LongArray(0), smsMiroites = 0)).isTrue()
        // Une lecture impossible n'est pas un fournisseur vide.
        assertThat(IdentifiantsRedonnes.fournisseurVide(null, smsMiroites = 0)).isFalse()
        assertThat(IdentifiantsRedonnes.fournisseurVide(longArrayOf(1L), smsMiroites = 0)).isFalse()
        // Un SMS d'ici en tient encore une adresse : le rapprochement n'a pas confirmé l'effacement.
        assertThat(IdentifiantsRedonnes.fournisseurVide(LongArray(0), smsMiroites = 1)).isFalse()
    }

    @Test fun `le meme message n est pas un autre`() {
        val local = sms(11)
        assertThat(autre(local, sms(11))).isFalse()
        // Le numéro écrit autrement : la clé de la liste noire, comme le garde de l'effaceur.
        assertThat(autre(local, sms(11, adresse = "0612345678"))).isFalse()
        // Une date retouchée de quelques secondes par une autre application reste celle du même message.
        val envoi = sms(12, sens = MessageDirection.OUTGOING, date = 1_000L)
        assertThat(autre(envoi, sms(12, sens = MessageDirection.OUTGOING, date = 31_000L))).isFalse()
        // Une adresse absente d'un côté ne prouve rien.
        assertThat(autre(local, sms(11, adresse = ""))).isFalse()
    }

    @Test fun `sans date chez Android, l heure de la lecture n est pas comparee`() {
        // Relecture GPT : la lecture pose « maintenant » sur une ligne sans date. La ligne importée hier porte l'heure
        // de cet import ; relue une heure plus tard, elle passerait pour un autre message, à chaque passe.
        val importee = sms(11, date = HIER)
        assertThat(autre(importee, sms(11, date = HIER + UNE_HEURE), dateFournisseur = 0L)).isFalse()
        // Une vraie date chez Android, elle, compte.
        assertThat(autre(importee, sms(11, date = HIER + UNE_HEURE))).isTrue()
    }

    @Test fun `l heure reseau separe deux SMS recus identiques`() {
        // Relecture GPT : le même « OK » du même correspondant, reçu deux fois dans la minute.
        val premier = sms(11, corps = "OK", date = HIER, heureReseau = HIER - 2_000L)
        val second = sms(11, corps = "OK", date = HIER + 20_000L, heureReseau = HIER + 18_000L)
        assertThat(autre(premier, second)).isTrue()
        assertThat(autre(premier, premier.copy())).isFalse()
        // Absente d'un côté, elle ne prouve rien.
        assertThat(autre(premier.copy(dateSent = null), second)).isFalse()
        assertThat(autre(premier, second.copy(dateSent = null))).isFalse()
        // Pas pour un envoi : rien ne garantit aux deux côtés une même origine.
        val envoi = premier.copy(direction = MessageDirection.OUTGOING)
        assertThat(autre(envoi, second.copy(direction = MessageDirection.OUTGOING))).isFalse()
    }

    @Test fun `une sentinelle de reaction n est pas un autre message`() {
        // Relecture GPT : la trace locale d'une réaction porte un corps vide, la copie système le texte parti.
        val recue = sms(13, corps = "", heureReseau = 900L).copy(hidden = true)
        assertThat(autre(recue, sms(13, corps = "Reacted ❤️ to «Bonjour»", heureReseau = 900L))).isFalse()
        val envoyee = sms(14, corps = "", sens = MessageDirection.OUTGOING).copy(hidden = true)
        assertThat(autre(envoyee, sms(14, corps = "👍", sens = MessageDirection.OUTGOING))).isFalse()
        // Mais son identifiant redonné à un message d'une autre heure se voit encore…
        assertThat(autre(recue, sms(13, corps = "Nouveau", date = 600_000L))).isTrue()
        // … et, reçu dans la même minute, à son heure réseau (seconde relecture GPT).
        assertThat(autre(recue, sms(13, corps = "Nouveau", date = 21_000L, heureReseau = 20_000L))).isTrue()
    }

    @Test fun `un autre message sous la meme adresse`() {
        val local = sms(11)
        assertThat(autre(local, sms(11, corps = "Rappel"))).isTrue()
        assertThat(autre(local, sms(11, adresse = "+33698765432"))).isTrue()
        assertThat(autre(local, sms(11, sens = MessageDirection.OUTGOING))).isTrue()
        // Le même « Bonjour » du même correspondant, reçu deux minutes plus tard : sa date le distingue.
        assertThat(autre(local, sms(11, date = 121_000L))).isTrue()
        // À la limite : 60 s pile, c'est encore le même.
        assertThat(autre(local, sms(11, date = 61_000L))).isFalse()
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

    private companion object {
        /** Une date réelle (novembre 2025) : loin de zéro, comme celles que lit le fournisseur. */
        const val HIER = 1_764_000_000_000L
        const val UNE_HEURE = 3_600_000L
    }
}
