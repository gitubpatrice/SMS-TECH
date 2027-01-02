package com.filestech.sms.ui.components

import com.filestech.sms.domain.adresse.AdressesPostales
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2027-01-02 — [AdressesPostales] sur le corpus de `CodeDeVerificationCorpusTest` : 457 messages réunis pour une autre
 * règle (codes, montants, dates, codes postaux, références, rendez-vous), donc écrits sans penser aux adresses. Ce
 * qu'elle y souligne est listé ici, un par un.
 */
class AdressesDansLesMessagesCourantsTest {

    private fun messages(): List<String> = FICHIERS.flatMap { nom ->
        val flux = checkNotNull(javaClass.classLoader?.getResourceAsStream("code-de-verification/$nom.txt")) { nom }
        flux.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split("§", limit = 3)[2] }
            .map { it.replace("<NL>", "\n").replace("<NBSP>", "\u00A0").replace("<NNBSP>", "\u202F") }
    }

    @Test
    fun `les messages courants ne donnent que de vraies adresses`() {
        val messages = messages()

        assertThat(messages.size).isEqualTo(TAILLE_DU_CORPUS)
        assertThat(messages.flatMap { AdressesPostales.trouver(it) }.map { it.recherche })
            .containsExactlyElementsIn(VRAIES_ADRESSES)
    }

    private companion object {
        val FICHIERS = listOf(
            "existants", "adverse", "couts", "fn", "fp", "rien", "extra", "annees", "tan", "ptnl", "ptnl-adverse", "pl",
            "pl-adverse",
        )
        const val TAILLE_DU_CORPUS = 457
        val VRAIES_ADRESSES = listOf(
            "12 rue des Lilas, 75011 Paris",
            "12 rue des Lilas, 75011 Paris",
            "12 rue des Lilas 75011 Paris",
            "12 rue des Lilas 75011 Paris",
            "12 rue de la Paix 75002 Paris",
            "12 rue X, 75011 Paris",
        )
    }
}
