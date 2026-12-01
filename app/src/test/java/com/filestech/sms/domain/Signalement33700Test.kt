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
