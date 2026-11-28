package com.filestech.sms.system.notifications

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-11-28 — [CodeDeVerification] sur le corpus d'un audit adverse : 213 messages construits dans les cinq langues
 * (vrais codes, fins de carte, références, numéros courts, codes promo, codes postaux, dates, montants, taux,
 * années…), rangés dans `src/test/resources/code-de-verification/`, une ligne par message :
 * `identifiant§attendu§message`, `attendu` valant `null` quand aucun bouton n'est voulu ; `<NL>`, `<NBSP>` et
 * `<NNBSP>` y écrivent un saut de ligne, une insécable et une insécable fine.
 *
 * L'exigence est asymétrique, comme le coût d'une erreur :
 * - **jamais un mauvais nombre** sur un message qui annonce un code ;
 * - **pas de bouton sur un message sans code**, hors des cas listés dans [FAUX_POSITIFS_CONNUS] ;
 * - un bouton qui manque est permis (c'était le cas avant) : ils sont listés dans [MANQUES_CONNUS], pour qu'un
 *   changement de la règle qui en gagne ou en perd se voie.
 */
class CodeDeVerificationCorpusTest {

    private data class Cas(val id: String, val attendu: String?, val message: String)

    private fun corpus(): List<Cas> = FICHIERS.flatMap { nom ->
        val flux = checkNotNull(javaClass.classLoader?.getResourceAsStream("code-de-verification/$nom.txt")) { nom }
        flux.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { ligne ->
                val (id, attendu, message) = ligne.split("§", limit = 3)
                Cas(id, attendu.takeUnless { it == "null" }, decoder(message))
            }
    }

    private fun decoder(s: String) = s.replace("<NL>", "\n").replace("<NBSP>", " ").replace("<NNBSP>", " ")

    @Test
    fun `le corpus de l'audit adverse`() {
        val cas = corpus()
        val resultats = cas.associateWith { CodeDeVerification.dans(it.message) }
        val mauvais = resultats.filter { (c, r) -> c.attendu != null && r != null && r != c.attendu }
        val fauxPositifs = resultats.filter { (c, r) -> c.attendu == null && r != null }
        val manques = resultats.filter { (c, r) -> c.attendu != null && r == null }
        println("corpus : ${cas.size} messages, ${resultats.count { (c, r) -> c.attendu == r }} conformes")
        mauvais.forEach { (c, r) -> println("MAUVAIS ${c.id} attendu ${c.attendu} rendu $r | ${c.message}") }
        fauxPositifs.forEach { (c, r) -> println("FAUX+   ${c.id} rendu $r | ${c.message}") }
        manques.forEach { (c, _) -> println("MANQUE  ${c.id} attendu ${c.attendu} | ${c.message}") }

        assertThat(cas.size).isEqualTo(TAILLE_DU_CORPUS)
        assertThat(mauvais.keys.map { it.id }).isEmpty()
        assertThat(fauxPositifs.keys.map { it.id }).containsExactlyElementsIn(FAUX_POSITIFS_CONNUS)
        assertThat(manques.keys.map { it.id }).containsExactlyElementsIn(MANQUES_CONNUS)
    }

    private companion object {
        val FICHIERS = listOf("existants", "adverse", "couts", "fn", "fp", "rien", "extra", "annees", "tan")
        const val TAILLE_DU_CORPUS = 213

        /**
         * Boutons de trop, rares, et sans danger : le nombre copié est affiché dans la notification, et plusieurs sont
         * des identifiants qu'il peut servir de copier.
         * - « Dress code: cocktail. 1450 Oak Street » (F35), « el día clave … aula 2104 » (F37) : le mot n'annonce
         *   pas un code ;
         * - « Codice prenotazione 12345678 » (F38), « codice cliente è 1234567 » (F83), « code erreur 4012 » (F84) :
         *   des identifiants ;
         * - « Code promo : -20% jusqu'à fin 2026 » (F76), « Kennwort: Ferienlager 2024 » (F78), « Le code de la
         *   porte a changé en 2024 » (F91) : une année ;
         * - « Composez le code PUK ou appelez le 3900 » (F97) : un numéro court, seul nombre de sa phrase.
         */
        val FAUX_POSITIFS_CONNUS = listOf("F35", "F37", "F38", "F76", "F78", "F83", "F84", "F91", "F97")

        /**
         * Boutons absents, comme avant la fonction : plusieurs nombres dans la phrase du code (fin de carte, colis,
         * référence, montant, IBAN : W04-W08, W17-W19, W28-W29, W61, W65-W66, W81-W82, P09, C02, C05, C14, W10, W90,
         * E04, T04, C29), annonce à plus de 40 caractères (W46-W48), formats non couverts (« 48 29 13 »,
         * « G482913 », « 482.913 », « 482913 1/2 », « pushTAN », carte « XX1234 » : W50b-W54, W62, W51), identifiant
         * alphanumérique juste après l'annonce (C07), date du jour dans la phrase (W55), « maison » lu comme le mois
         * de mai (W56), code écrit comme une plage d'années (Y05).
         */
        val MANQUES_CONNUS = listOf(
            "P09", "W04", "W05", "W17", "W18", "W29", "W07", "W06", "W08", "W28", "W81", "W82", "W10", "W90", "C02",
            "C05", "C07", "C14", "C29", "W46", "W47", "W48", "W50b", "W51", "W52", "W53", "W54", "W55", "W56", "W61",
            "W62", "W19", "W65", "W66", "T04", "E04", "Y05",
        )
    }
}
