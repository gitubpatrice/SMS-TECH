package com.filestech.sms.core.ext

import com.filestech.sms.core.ext.RechercheTolerante.Pertinence.AUCUNE
import com.filestech.sms.core.ext.RechercheTolerante.Pertinence.EXACTE
import com.filestech.sms.core.ext.RechercheTolerante.Pertinence.PROCHE
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-19 (courriel de Jovanna) — la recherche d'un nom, mot par mot et à une faute près.
 *
 * Chaque cas est une recherche qu'une personne fait vraiment : l'ordre des mots, une faute de frappe, le nom de
 * famille qu'elle croit avoir enregistré, une lettre polonaise qu'elle ne tape pas. Les cas « rien » comptent autant :
 * une recherche qui trouve tout ne sert à rien.
 */
class RechercheToleranteTest {

    private fun pertinence(requete: String, nom: String) = RechercheTolerante(requete).evaluer(nom.foldForSearch())

    @Test
    fun `tout ce que l'ancienne recherche trouvait reste exact`() {
        // L'ancienne règle : la requête entière, repliée, contenue dans le nom replié.
        val noms = listOf("Anna Karlsson", "Maïté Fructus", "Jean-Pierre", "Mamie ❤️", "Dr. Who", "O'Brien", "Max")
        val requetes = listOf("anna", "anna k", "karl", "maite", "jean-p", "pierre", "❤️", "dr. w", "o'b", "x", "a")
        for (nom in noms) {
            for (requete in requetes) {
                if (nom.foldForSearch().contains(requete.trim().foldForSearch())) {
                    assertThat(pertinence(requete, nom)).isEqualTo(EXACTE)
                }
            }
        }
    }

    @Test
    fun `les mots se cherchent dans n'importe quel ordre`() {
        assertThat(pertinence("karlsson anna", "Anna Karlsson")).isEqualTo(EXACTE)
        assertThat(pertinence("kar ann", "Anna Karlsson")).isEqualTo(EXACTE)
        assertThat(pertinence("  ANNA   karlsson ", "Anna Karlsson")).isEqualTo(EXACTE)
    }

    @Test
    fun `une faute de frappe donne un resultat proche`() {
        // Une lettre en moins, en trop, changée, deux lettres inversées.
        assertThat(pertinence("jovana", "Jovanna")).isEqualTo(PROCHE)
        assertThat(pertinence("karlson", "Anna Karlsson")).isEqualTo(PROCHE)
        assertThat(pertinence("svennson", "Erik Svensson")).isEqualTo(PROCHE)
        assertThat(pertinence("jonsa", "Jonas")).isEqualTo(PROCHE)
        assertThat(pertinence("maria", "Marie")).isEqualTo(PROCHE)
        // Deux fautes à partir de huit lettres.
        assertThat(pertinence("alexsandar", "Aleksandra")).isEqualTo(PROCHE)
    }

    @Test
    fun `a quatre lettres seule l'inversion de deux voisines passe`() {
        assertThat(pertinence("jhon", "John Smith")).isEqualTo(PROCHE)
        assertThat(pertinence("jean", "Sean")).isEqualTo(AUCUNE)
        assertThat(pertinence("paul", "Saul")).isEqualTo(AUCUNE)
        assertThat(pertinence("mari", "Kari")).isEqualTo(AUCUNE)
    }

    @Test
    fun `une faute dans un long mot en cours de frappe donne un resultat proche`() {
        assertThat(pertinence("svanss", "Erik Svensson")).isEqualTo(PROCHE)
        assertThat(pertinence("aleksadn", "Aleksandra")).isEqualTo(PROCHE)
    }

    @Test
    fun `un mot court ne ressemble pas au debut d'un nom plus long`() {
        // Relecture du 19-12 : la première version les rendait tous proches.
        assertThat(pertinence("jean", "Jennifer")).isEqualTo(AUCUNE)
        assertThat(pertinence("paul", "Paloma")).isEqualTo(AUCUNE)
        assertThat(pertinence("mari", "Marc")).isEqualTo(AUCUNE)
        assertThat(pertinence("marie", "Marcel")).isEqualTo(AUCUNE)
        assertThat(pertinence("anna karlsson", "Anatole")).isEqualTo(AUCUNE)
        assertThat(pertinence("karlsson anna", "Annika")).isEqualTo(AUCUNE)
    }

    @Test
    fun `un mot ne compte que s'il commence un mot du nom`() {
        // Relecture du 19-12 : la première version les trouvait au milieu des mots, parfois même comme exacts.
        assertThat(pertinence("anna k", "Joanna Black")).isEqualTo(AUCUNE)
        assertThat(pertinence("o'b", "Bob")).isEqualTo(AUCUNE)
        assertThat(pertinence("dr. w", "Andrew")).isEqualTo(AUCUNE)
        assertThat(pertinence("les dupont", "Charles")).isEqualTo(AUCUNE)
        assertThat(pertinence("see you at the station", "Catherine Dubois")).isEqualTo(AUCUNE)
        assertThat(pertinence("ludwig van beethoven", "Vanessa")).isEqualTo(AUCUNE)
    }

    @Test
    fun `les chiffres n'ont droit a aucune faute`() {
        assertThat(pertinence("0613", "Anna, 0612345678")).isEqualTo(AUCUNE)
        assertThat(pertinence("061234", "Anna, 0612345678")).isEqualTo(EXACTE)
        assertThat(pertinence("061243", "Anna, 0612345678")).isEqualTo(AUCUNE)
    }

    @Test
    fun `un nom de famille qui n'a pas ete enregistre n'empeche pas de trouver le prenom`() {
        assertThat(pertinence("anna karlsson", "Anna")).isEqualTo(PROCHE)
        assertThat(pertinence("anna karlsson", "Karlsson")).isEqualTo(PROCHE)
        assertThat(pertinence("jovana petrovic", "Jovanna")).isEqualTo(PROCHE)
    }

    @Test
    fun `les lettres sans accent detachable se tapent sans lui`() {
        assertThat(pertinence("lukasz", "Łukasz Wałęsa")).isEqualTo(EXACTE)
        assertThat(pertinence("walesa", "Łukasz Wałęsa")).isEqualTo(EXACTE)
        assertThat(pertinence("soren", "Søren")).isEqualTo(EXACTE)
        assertThat(pertinence("dorde", "Đorđe")).isEqualTo(EXACTE)
    }

    @Test
    fun `ce qui ne ressemble pas ne sort pas`() {
        assertThat(pertinence("anna", "Bertil")).isEqualTo(AUCUNE)
        assertThat(pertinence("bob", "Rob")).isEqualTo(AUCUNE)
        assertThat(pertinence("bob", "Robert")).isEqualTo(AUCUNE)
        assertThat(pertinence("jovanna", "Johan")).isEqualTo(AUCUNE)
        assertThat(pertinence("karlsson", "Carlos")).isEqualTo(AUCUNE)
        // Un mot de deux lettres ne suffit pas à rendre un nom proche, même s'il y figure.
        assertThat(pertinence("de la fontaine", "Marie de Villiers")).isEqualTo(AUCUNE)
        assertThat(pertinence("anna", "")).isEqualTo(AUCUNE)
    }

    @Test
    fun `une requete vide ou faite d'espaces ne trouve rien`() {
        assertThat(pertinence("", "Anna")).isEqualTo(AUCUNE)
        assertThat(pertinence("   ", "Anna")).isEqualTo(AUCUNE)
    }

    @Test
    fun `une requete sans lettre ni chiffre se cherche telle quelle`() {
        assertThat(pertinence("❤️", "Mamie ❤️")).isEqualTo(EXACTE)
        assertThat(pertinence("❤️", "Anna")).isEqualTo(AUCUNE)
    }
}
