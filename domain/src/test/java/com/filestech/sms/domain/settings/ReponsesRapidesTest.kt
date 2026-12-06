package com.filestech.sms.domain.settings

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 — **la forme d'une réponse rapide** : une ligne, sans blancs en trop, bornée, sans doublon, et une
 * liste vidée par l'utilisateur qui reste vide (elle ne redevient pas celle de l'application).
 */
class ReponsesRapidesTest {

    @Test
    fun `une phrase tient sur une ligne, sans blancs en trop`() {
        assertThat(ReponsesRapides.nettoyer("  J'arrive\ndans  5 min \r\n")).isEqualTo("J'arrive dans 5 min")
    }

    @Test
    fun `une phrase vide n'est pas rangee`() {
        assertThat(ReponsesRapides.nettoyer(" \n\t ")).isNull()
    }

    @Test
    fun `une phrase trop longue est coupee a la taille d'un SMS`() {
        val longue = "a".repeat(ReponsesRapides.MAX_LONGUEUR + 40)

        assertThat(ReponsesRapides.nettoyer(longue)).hasLength(ReponsesRapides.MAX_LONGUEUR)
    }

    @Test
    fun `la liste garde l'ordre, sans doublon ni phrase vide, et dix phrases au plus`() {
        val saisies = listOf("OK", " ", "Merci", "OK ") + (1..20).map { "Phrase $it" }

        val rangees = ReponsesRapides.normaliser(saisies)

        assertThat(rangees).hasSize(ReponsesRapides.MAX_PHRASES)
        assertThat(rangees.take(3)).containsExactly("OK", "Merci", "Phrase 1").inOrder()
    }

    @Test
    fun `aller-retour par le stockage, phrase a plusieurs lignes comprise`() {
        val phrases = listOf("OK", "Je rappelle\ndès que possible", "Merci !")

        val relues = ReponsesRapides.decoder(ReponsesRapides.encoder(phrases))

        assertThat(relues).containsExactly("OK", "Je rappelle dès que possible", "Merci !").inOrder()
    }

    @Test
    fun `une liste videe par l'utilisateur reste vide`() {
        assertThat(ReponsesRapides.decoder(ReponsesRapides.encoder(emptyList()))).isEmpty()
    }
}
