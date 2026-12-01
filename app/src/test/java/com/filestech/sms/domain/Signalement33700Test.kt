package com.filestech.sms.domain

import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.smishing.Signalement33700
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * 2026-12-01 — [Signalement33700] : quand le signalement est proposé, et les réponses prêtes que le 33700 demandera
 * (numéro de l'expéditeur, date `JJMM`, heure `HHMM`).
 */
class Signalement33700Test {

    private fun message(
        adresse: String = "+33612345678",
        corps: String = "Votre colis est bloqué : https://bit.ly/x",
        direction: Message.Direction = Message.Direction.INCOMING,
        type: Message.Type = Message.Type.SMS,
    ) = Message(
        id = 1L,
        conversationId = 1L,
        address = adresse,
        body = corps,
        type = type,
        direction = direction,
        date = 0L,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private fun proposable(
        m: Message = message(),
        simFrancaise: Boolean = true,
        auCoffre: Boolean = false,
        sessionLeurre: Boolean = false,
    ) = Signalement33700.proposable(m, simFrancaise, auCoffre, sessionLeurre)

    @Test
    fun `un SMS recu sur une SIM francaise est proposable`() {
        assertThat(proposable()).isTrue()
        assertThat(proposable(message(adresse = "AMELI"))).isTrue()
    }

    /**
     * Le pays d'une SIM vient de son indicatif mobile (`MccTable` d'Android) : 340 → `gp` (Antilles et Guyane), 647 →
     * `re` (La Réunion et Mayotte), 742 → `gf`, 308 → `pm`. Les autres codes de l'outre-mer sont acceptés si un
     * téléphone les déduit plus finement. La Nouvelle-Calédonie, la Polynésie, Wallis-et-Futuna et Monaco ont leurs
     * propres opérateurs.
     */
    @Test
    fun `les SIM de metropole et d outre-mer joignent le 33700, pas les autres`() {
        for (pays in listOf("fr", "FR", " fr ", "gp", "mq", "gf", "mf", "bl", "re", "yt", "pm")) {
            assertThat(Signalement33700.simFrancaise(pays)).isTrue()
        }
        for (pays in listOf("be", "ch", "mc", "nc", "pf", "wf", "us", "", null)) {
            assertThat(Signalement33700.simFrancaise(pays)).isFalse()
        }
    }

    @Test
    fun `rien hors d une SIM francaise, au Coffre ou en session leurre`() {
        assertThat(proposable(simFrancaise = false)).isFalse()
        assertThat(proposable(auCoffre = true)).isFalse()
        assertThat(proposable(sessionLeurre = true)).isFalse()
    }

    @Test
    fun `rien pour un message envoye, un MMS, un corps vide, ni pour le 33700 lui-meme`() {
        assertThat(proposable(message(direction = Message.Direction.OUTGOING))).isFalse()
        assertThat(proposable(message(type = Message.Type.MMS))).isFalse()
        assertThat(proposable(message(corps = "   "))).isFalse()
        assertThat(proposable(message(adresse = ""))).isFalse()
        assertThat(proposable(message(adresse = "33700"))).isFalse()
        assertThat(proposable(message(adresse = "33 700"))).isFalse()
    }

    @Test
    fun `le numero de l expediteur sous la forme que le 33700 attend`() {
        assertThat(Signalement33700.numeroDeLExpediteur("+33612345678")).isEqualTo("0612345678")
        assertThat(Signalement33700.numeroDeLExpediteur("+33 6 12 34 56 78")).isEqualTo("0612345678")
        assertThat(Signalement33700.numeroDeLExpediteur("0033612345678")).isEqualTo("0612345678")
        assertThat(Signalement33700.numeroDeLExpediteur("06 12 34 56 78")).isEqualTo("0612345678")
        assertThat(Signalement33700.numeroDeLExpediteur("38015")).isEqualTo("38015")
        // L'outre-mer aussi prend sa forme nationale à dix chiffres.
        assertThat(Signalement33700.numeroDeLExpediteur("+262 692 12 34 56")).isEqualTo("0692123456")
        assertThat(Signalement33700.numeroDeLExpediteur("+590690123456")).isEqualTo("0690123456")
        assertThat(Signalement33700.numeroDeLExpediteur("+594 694 12 34 56")).isEqualTo("0694123456")
        assertThat(Signalement33700.numeroDeLExpediteur("00596696123456")).isEqualTo("0696123456")
        // Un numéro étranger garde son indicatif ; un expéditeur alphanumérique n'a pas de numéro.
        assertThat(Signalement33700.numeroDeLExpediteur("+44 7700 900123")).isEqualTo("+447700900123")
        assertThat(Signalement33700.numeroDeLExpediteur("AMELI")).isEqualTo("AMELI")
        assertThat(Signalement33700.numeroDeLExpediteur("Info-Colis")).isEqualTo("Info-Colis")
    }

    @Test
    fun `la date et l heure de reception, dans le fuseau du telephone`() {
        val paris = TimeZone.getTimeZone("Europe/Paris")
        // Le 26 avril 2026 à 12 h 10, heure de Paris.
        val reception = Calendar.getInstance(paris).apply {
            clear()
            set(2026, Calendar.APRIL, 26, 12, 10)
        }.timeInMillis
        val r = Signalement33700.reponses("+33612345678", reception, paris)
        assertThat(r).isEqualTo(Signalement33700.Reponses(numero = "0612345678", date = "2604", heure = "1210"))
        // Un chiffre seul prend son zéro : le 3 février à 8 h 05.
        val matin = Calendar.getInstance(paris).apply {
            clear()
            set(2026, Calendar.FEBRUARY, 3, 8, 5)
        }.timeInMillis
        assertThat(Signalement33700.reponses("AMELI", matin, paris).date).isEqualTo("0302")
        assertThat(Signalement33700.reponses("AMELI", matin, paris).heure).isEqualTo("0805")
        // Le même instant lu à Tokyo n'est pas la même heure : c'est le fuseau du téléphone qui compte.
        assertThat(Signalement33700.reponses("AMELI", reception, TimeZone.getTimeZone("Asia/Tokyo")).heure)
            .isEqualTo("1910")
    }
}
