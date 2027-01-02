package com.filestech.sms.domain.adresse

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2027-01-02 — [AdressesPostales] sur les messages de deux passes d'un audit adverse, rangés dans
 * `src/test/resources/adresses/` :
 *
 * - `rien.txt` : SMS ordinaires (banques, colis, rendez-vous, scores…) et pièges (« Jan 15 Blood Drive, Houston, TX »,
 *   « Spring 2027, London », « via PayPal 45, Milano ») dans les huit langues. AUCUN lien ;
 * - `liens.txt` : de vraies adresses, telles qu'on les écrit ou les colle, avec le lien exact attendu. À la fin, les
 *   derniers liens de trop, admis et visibles : en gagner ou en perdre un se voit ici.
 */
class AdressesPostalesCorpusTest {

    private fun lignes(nom: String): List<String> {
        val flux = checkNotNull(javaClass.classLoader?.getResourceAsStream("adresses/$nom.txt")) { nom }
        return flux.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.replace("<NL>", "\n") }
    }

    private fun lues(message: String): String = AdressesPostales.trouver(message).joinToString(" + ") { it.recherche }

    @Test
    fun `aucun lien dans les messages ordinaires et les pieges`() {
        val messages = lignes("rien")

        assertThat(messages.size).isAtLeast(MESSAGES_SANS_LIEN)
        assertThat(messages.filter { lues(it).isNotEmpty() }.map { "$it => ${lues(it)}" }).isEmpty()
    }

    @Test
    fun `chaque adresse donne exactement son lien`() {
        val cas = lignes("liens").map { it.substringBefore('§') to it.substringAfter('§') }

        assertThat(cas.size).isAtLeast(MESSAGES_AVEC_LIEN)
        assertThat(cas.filter { (attendu, message) -> lues(message) != attendu }.map { "$it => ${lues(it.second)}" })
            .isEmpty()
    }

    private companion object {
        /** Un corpus vidé par erreur ferait passer ces tests sans rien vérifier. */
        const val MESSAGES_SANS_LIEN = 1_200
        const val MESSAGES_AVEC_LIEN = 600
    }
}
