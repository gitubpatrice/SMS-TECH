package com.filestech.sms

import com.filestech.sms.domain.smishing.Expediteur
import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 — le vocabulaire que la menace au passif ([SmishingMenacesAuPassifTest]) ne connaissait pas encore, relevé
 * par son audit du même jour. Un second audit adverse a construit 80 SMS légitimes contre un premier jet, plus large
 * (`menaces-au-passif/audit-vocabulaire.txt`) : n'est resté que ce qu'il n'a pas su retourner. Ce qui a été rejeté
 * est écrit ici aussi, comme des arnaques que la règle ne voit pas : qu'un élargissement futur se voie.
 */
class SmishingMenacesVocabulaireTest {

    private val lien = " https://bit.ly/3xYz"

    private fun alerte(texte: String) = SmishingDetector.analyze(texte + lien)

    @Test fun `le vocabulaire retenu donne le bandeau`() {
        val arnaques = listOf(
            "Votre espace client a été bloqué", "Votre espace client est temporairement suspendu",
            "Il tuo account è stato sospeso", "Il suo account è stato bloccato", "Ihr Account wurde gesperrt",
            "Ihr Online-Banking wurde gesperrt", "Ihr Onlinebanking ist vorübergehend gesperrt",
            "Sua chave Pix foi bloqueada", "Sua chave Pix está suspensa",
        )
        for (texte in arnaques) {
            val verdict = alerte(texte)
            assertWithMessage(texte).that(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
            assertWithMessage(texte).that(verdict.shouldWarn).isTrue()
        }
    }

    @Test fun `le vocabulaire retenu garde les gardes de la regle`() {
        val legitimes = listOf(
            // Les deux mots ensemble : « espace » seul, « chave » seule ne sont pas le sujet.
            "Votre espace exposant est bloqué jusqu'au 5/12",
            "Sua chave ficou retida na recepção",
            // Négation, première personne
            "Votre espace client n'est pas bloqué",
            "Mon espace client est bloqué, tu peux m'aider ?",
            "Ihr Online-Banking ist nicht gesperrt",
            // « in sospeso » : en attente, pas suspendu
            "Il tuo account è in sospeso fino alla consegna del certificato medico",
            "Il tuo pacco è in sospeso per maltempo",
        )
        for (texte in legitimes) {
            val verdict = alerte(texte)
            assertWithMessage(texte).that(verdict.reasons).doesNotContain(SmishingReason.UrgencyKeyword)
            assertWithMessage(texte).that(verdict.shouldWarn).isFalse()
        }
    }

    @Test fun `le vocabulaire rejete reste rate`() {
        // L'accès (physique d'abord), « limité », « on hold », cinq mots avant le participe : voir le KDoc de la règle.
        val ratees = listOf(
            "Votre accès a été suspendu",
            "Ihr Zugang wurde gesperrt",
            "Seu acesso foi bloqueado",
            "Your access was suspended",
            "Votre compte PayPal a été limité",
            "Your PayPal account is limited",
            "Your parcel is on hold",
            "Ihr Konto wurde aufgrund verdächtiger Aktivitäten vorübergehend gesperrt",
        )
        for (texte in ratees) {
            assertWithMessage(texte).that(alerte(texte).reasons).doesNotContain(SmishingReason.UrgencyKeyword)
        }
    }

    @Test fun `les 80 SMS legitimes de l audit restent sans bandeau`() {
        val flux = checkNotNull(javaClass.classLoader?.getResourceAsStream("menaces-au-passif/audit-vocabulaire.txt"))
        val lignes = flux.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotBlank() }
        assertThat(lignes).hasSize(80)
        for (ligne in lignes) {
            val (id, expediteur, texte) = ligne.split("§", limit = 3)
            val verdict = SmishingDetector.analyze(texte, expediteur = Expediteur.valueOf(expediteur))
            assertWithMessage("$id $texte").that(verdict.shouldWarn).isFalse()
        }
    }
}
