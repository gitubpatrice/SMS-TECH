package com.filestech.sms.domain.adresse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.random.Random

/**
 * 2027-01-02 — **les adresses postales d'un message** ([AdressesPostales]). Le premier devoir de la règle est de se
 * taire : les messages ordinaires viennent d'abord, et chacun porte des nombres, des types de voie ou des villes.
 */
class AdressesPostalesTest {

    private fun lues(message: String): List<String> = AdressesPostales.trouver(message).map { it.recherche }

    // ---- Rien à souligner ------------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(
        strings = [
            "",
            "ok",
            "On se voit rue des Lilas",
            "12 rue des Lilas",
            "Je suis au 12 rue des Lilas, j'arrive",
            "12 rue de Paris",
            "12 rue Saint-Denis",
            "J'ai 2 places pour Paris, 15000 personnes attendues",
            "2 cours de maths, Paris demain",
            "3 passages à Lyon cette semaine",
            "RDV à 12h rue des Lilas, Paris",
            "RDV 12h30 rue des Lilas, 75011 Paris",
            "Le 12/01/2027 rue des Lilas",
            "Votre commande 75011 est prête, 12 articles",
            "12 rue des Lilas 15000 euros",
            "12 rue des Lilas, 15000 €",
            "Loyer 12 rue des Lilas: 75011€",
            "Code 48213. Ne le partagez pas.",
            "Votre code est 12345, valable 10 minutes",
            "Colis 6A12345678901 livré le 12 à 14h",
            "06 12 34 56 78",
            "J'habite avenue de Lyon à Paris",
            "Virement de 12 000 € place de la banque",
            "Il reste 20 euros rue de Paris, 75011 Paris",
        ],
    )
    fun `un message francais ordinaire ne donne rien`(message: String) {
        assertThat(lues(message)).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "See you on Main Street",
            "I'm at 123 Main St",
            "I'm at 123 Main St, call me",
            "5 PEOPLE ON THE WAY, CALL ME",
            "5 people on the way, OK",
            "Meet at 5 Oak St, Bob OR Jim",
            "2 way street, no parking",
            "I have 3 Dr appointments in Austin",
            "Dr Smith has 3 openings, Austin TX 78701",
            "Only 2 blocks down the road, Boston is nice",
            "Your code is 78701",
            "Order 12345 shipped to TX",
            "Save \$20 at Drive Time, Dallas TX",
            "\$500 Main Street Grant, Austin, TX 78701",
            "We had 12 items in the court, order 12345",
            "2027 Main Street Festival, Austin TX",
            "123 Main Street 15000 people",
            "I ran 5 miles in Central Park, New York",
            "Flight 1234 to Dallas TX at 5 pm, gate 12 court side",
            "Call 512 555 1234",
            "Meet 24/7 Main St, Austin, TX",
            "At 12:30 Main St, Austin, TX",
            "I paid 12.50 Park Place, Boston",
            "5 stars for the drive, me and you",
            "123 Main St, Order 12345",
            "12 oak street. London is nice",
            "1 way or another, London",
            "It's 5 pm Main St, Boston",
            "Win 1 of 500 prizes. Reply WAY to 78701",
        ],
    )
    fun `un message anglais ordinaire ne donne rien`(message: String) {
        assertThat(lues(message)).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "Treffen wir uns in der Hauptstraße",
            "Hauptstraße 5",
            "Hauptstraße 8 Uhr Berlin",
            "Parkplatz 12, 10115 Berlin",
            "Sitzplatz 12, Berlin",
            "Ich bin auf dem Heimweg 5 Minuten, Berlin",
            "Hauptstraße 5, Essen ist fertig",
            "Hauptstraße 12 15000 Euro",
            "Im Juli 12, 10000 Besucher",
            "Ci vediamo in via Roma",
            "Via Roma 12",
            "Via Roma alle 12, 20 persone",
            "Rispondi via email 3, 12345 codice",
            "Rue de la Loi 1000 Bruxelles",
            "Rue de la Loi, 1000 Bruxelles",
            "Hauptstraße, 10115 Berlin",
            "Via Roma 20121 Milano",
            "Mandalo via WhatsApp 12 volte",
            "Nos vemos en la calle Mayor",
            "Calle Mayor 5",
            "Plaza 5, 20000 personas",
            "Te veo en la plaza 5 minutos, Madrid",
            "Moro na Rua Augusta",
            "Rua Augusta, 1234",
            "Rua Augusta 20 reais, São Paulo",
            "Ik woon in de Kerkstraat",
            "Kerkstraat 12",
            "Ik ben onderweg 5 minuten, Amsterdam",
            "Kerkstraat 12, 2027 wordt mooi",
            "Spotkajmy się na ul. Długiej",
            "ul. Długa 5",
            "ul. Długa 5 minut, Warszawa",
            "Kod 00-238",
            "R 12, 75011 Paris",
            "C 5, 28013 Madrid",
        ],
    )
    fun `un message ordinaire des autres langues ne donne rien`(message: String) {
        assertThat(lues(message)).isEmpty()
    }

    // ---- États-Unis, Canada, Royaume-Uni ---------------------------------------------------------------------------

    private fun verifier(vararg cas: Pair<String, String>) {
        // Toutes d'un coup : un échec montre chaque adresse manquée, pas la première.
        val ecarts = cas.filter { (message, attendu) -> lues(message) != listOf(attendu) }
            .map { (message, attendu) -> "$message => ${lues(message)}, attendu $attendu" }
        assertThat(ecarts).isEmpty()
    }

    @Test
    fun `les adresses des Etats-Unis`() = verifier(
        "I'm at 123 Main St, Austin, TX 78701 now" to "123 Main St, Austin, TX 78701",
        "123 Main Street, Austin, TX 78701-1234, USA" to "123 Main Street, Austin, TX 78701-1234, USA",
        "come to 123 main st austin tx 78701 pls" to "123 main st austin tx 78701",
        "123 MAIN ST AUSTIN TX 78701" to "123 MAIN ST AUSTIN TX 78701",
        "123 Main St Austin, TX" to "123 Main St Austin, TX",
        "123 Main St. Austin, TX." to "123 Main St. Austin, TX",
        "1600 Pennsylvania Avenue NW, Washington, DC 20500" to "1600 Pennsylvania Avenue NW, Washington, DC 20500",
        "1600 Pennsylvania Ave. N.W., Washington, D.C. 20500" to "1600 Pennsylvania Ave. N.W., Washington, D.C. 20500",
        "350 5th Ave, New York, NY 10118" to "350 5th Ave, New York, NY 10118",
        "12 W 42nd Street Apt 4B, New York, NY 10036" to "12 W 42nd Street Apt 4B, New York, NY 10036",
        "500 Market St #12, St. Louis, MO 63101" to "500 Market St #12, St. Louis, MO 63101",
        "500 Market St, Suite 200, Portland, OR" to "500 Market St, Suite 200, Portland, OR",
        "77 Oak Dr, 4th Floor, Salt Lake City, Utah 84101" to "77 Oak Dr, 4th Floor, Salt Lake City, Utah 84101",
        "1600 Broadway, New York, NY" to "1600 Broadway, New York, NY",
        "1234 Highway 50, Carson City, NV 89701" to "1234 Highway 50, Carson City, NV 89701",
        "350 Avenue B, New York, NY 10009" to "350 Avenue B, New York, NY 10009",
        "1200 Avenue of the Americas, New York, NY 10036" to "1200 Avenue of the Americas, New York, NY 10036",
        "123 Camino Real, San Diego, CA 92101" to "123 Camino Real, San Diego, CA 92101",
        "123 Martin Luther King Jr Blvd, Dallas" to "123 Martin Luther King Jr Blvd, Dallas",
        "123 Park Place Drive, Reno, NV 89501" to "123 Park Place Drive, Reno, NV 89501",
        "123 Main St, Austin 78701" to "123 Main St, Austin 78701",
        "123 Main St, Boston. See you!" to "123 Main St, Boston",
        "123 Oak Ln, Raleigh, North Carolina" to "123 Oak Ln, Raleigh, North Carolina",
        "Jane Doe\n123 Main St\nApt 4\nAustin, TX 78701\nCall first" to "123 Main St, Apt 4, Austin, TX 78701",
        "(123 Main St, Austin, TX)" to "123 Main St, Austin, TX",
    )

    @Test
    fun `les adresses du Canada et du Royaume-Uni`() = verifier(
        "290 Bremner Blvd, Toronto, ON M5V 3L9" to "290 Bremner Blvd, Toronto, ON M5V 3L9",
        "1234 rue Sainte-Catherine, Montréal, QC H3B 1A7" to "1234 rue Sainte-Catherine, Montréal, QC H3B 1A7",
        "10 Downing Street, London SW1A 2AA" to "10 Downing Street, London SW1A 2AA",
        "221B Baker Street, London" to "221B Baker Street, London",
        "12 high street, camden, london nw1 0jh" to "12 high street, camden, london nw1 0jh",
        "4 Church Road, Little Snoring, NR21 0HZ, UK" to "4 Church Road, Little Snoring, NR21 0HZ, UK",
    )

    // ---- Les autres pays -------------------------------------------------------------------------------------------

    @Test
    fun `les adresses de France, de Belgique et de Suisse`() = verifier(
        "RDV au 12 rue des Lilas, 75011 Paris à 15h" to "12 rue des Lilas, 75011 Paris",
        "12 rue des lilas 75011 paris" to "12 rue des lilas 75011 paris",
        "12 bis, rue de la Paix 69740 Genas merci" to "12 bis, rue de la Paix 69740 Genas",
        "12B avenue du 8 mai 1945, 69100 Villeurbanne" to "12B avenue du 8 mai 1945, 69100 Villeurbanne",
        "3 place Bellecour, 69002 Lyon" to "3 place Bellecour, 69002 Lyon",
        "12 rue des Lilas, Bâtiment B, 75011 Paris" to "12 rue des Lilas, Bâtiment B, 75011 Paris",
        "12 rue des Lilas, 2e étage, 75011 Paris" to "12 rue des Lilas, 2e étage, 75011 Paris",
        "5 chemin du Lac, Le Bourg, 38000 Grenoble" to "5 chemin du Lac, Le Bourg, 38000 Grenoble",
        "8 quai Voltaire 94200 Ivry sur Seine" to "8 quai Voltaire 94200 Ivry sur Seine",
        "1 bd Ney, 75018 Paris CEDEX 18, France" to "1 bd Ney, 75018 Paris CEDEX 18, France",
        "12 rue des Lilas, Paris" to "12 rue des Lilas, Paris",
        "12 avenue de Lyon à Paris" to "12 avenue de Lyon à Paris",
        "12 rue des Lilas 75011" to "12 rue des Lilas 75011",
        "4 rue d'Or, 93200 Saint Denis" to "4 rue d'Or, 93200 Saint Denis",
        "Marie\n12 rue des Lilas\n75011 Paris" to "12 rue des Lilas, 75011 Paris",
        "Rue de la Loi 16, 1000 Bruxelles" to "Rue de la Loi 16, 1000 Bruxelles",
        "Rue du Rhône 12, CH-1204 Genève" to "Rue du Rhône 12, CH-1204 Genève",
    )

    @Test
    fun `les adresses d'Allemagne, d'Autriche et des Pays-Bas`() = verifier(
        "Wir sind in der Hauptstraße 5, 10115 Berlin" to "Hauptstraße 5, 10115 Berlin",
        "Hauptstr. 5a, 10115 Berlin" to "Hauptstr. 5a, 10115 Berlin",
        "Komm zur Kölner Straße 12 in Berlin" to "Kölner Straße 12 in Berlin",
        "hauptstraße 5 10115 berlin" to "hauptstraße 5 10115 berlin",
        "Große Bleichen-Allee 7, 60311 Frankfurt am Main" to "Große Bleichen-Allee 7, 60311 Frankfurt am Main",
        "Mariahilfer Straße 12, 1060 Wien" to "Mariahilfer Straße 12, 1060 Wien",
        "Ik ben op de Nieuwe Kerkstraat 12, 1018 AB Amsterdam" to "Nieuwe Kerkstraat 12, 1018 AB Amsterdam",
        "Jan van Galenstraat 8, 1051KM Amsterdam" to "Jan van Galenstraat 8, 1051KM Amsterdam",
        "Herengracht 12-A, Amsterdam" to "Herengracht 12-A, Amsterdam",
    )

    @Test
    fun `les adresses d'Italie et d'Espagne`() = verifier(
        "Ci vediamo in Via Roma 12, 20121 Milano" to "Via Roma 12, 20121 Milano",
        "via roma 12, 20121 milano" to "via roma 12, 20121 milano",
        "Via XX Settembre, 12/3, 16121 Genova" to "Via XX Settembre, 12/3, 16121 Genova",
        "V.le Europa n. 5, 00144 Roma" to "V.le Europa n. 5, 00144 Roma",
        "Piazza del Duomo 1, Milano" to "Piazza del Duomo 1, Milano",
        "Estoy en la Calle Mayor, 5, 28013 Madrid" to "Calle Mayor, 5, 28013 Madrid",
        "C/ Alcalá, 42, 3º B, 28014 Madrid" to "C/ Alcalá, 42, 3º B, 28014 Madrid",
        "Avda. de la Constitución nº 7, 41001 Sevilla" to "Avda. de la Constitución nº 7, 41001 Sevilla",
        "Passeig de Gràcia 43, Barcelona" to "Passeig de Gràcia 43, Barcelona",
    )

    @Test
    fun `les adresses du Bresil, du Portugal et de Pologne`() = verifier(
        "Av. Paulista, 1578 - Bela Vista, São Paulo - SP, 01310-200" to
            "Av. Paulista, 1578 - Bela Vista, São Paulo - SP, 01310-200",
        "Rua Augusta, 1234, São Paulo" to "Rua Augusta, 1234, São Paulo",
        "Rua das Flores, 12, Niterói/RJ" to "Rua das Flores, 12, Niterói/RJ",
        "R. das Flores, 12, Niterói/RJ, 24020-000" to "R. das Flores, 12, Niterói/RJ, 24020-000",
        "Rua 7 de Setembro, 123, apto 45, Centro, Curitiba - PR" to
            "Rua 7 de Setembro, 123, apto 45, Centro, Curitiba - PR",
        "Rua Garrett 12, 1200-204 Lisboa" to "Rua Garrett 12, 1200-204 Lisboa",
        "Spotkajmy się: ul. Długa 5/7, 00-238 Warszawa" to "ul. Długa 5/7, 00-238 Warszawa",
        "al. Jana Pawła II 12 m. 5, 31-571 Kraków" to "al. Jana Pawła II 12 m. 5, 31-571 Kraków",
        "ul. 3 Maja 5 w Katowicach, ul. Polna 8, Gdańsk" to "ul. Polna 8, Gdańsk",
    )

    // ---- La forme --------------------------------------------------------------------------------------------------

    @Test
    fun `les places rendues sont celles du message`() {
        val message = "Hi!\n123 Main St\nAustin, TX 78701, then 12 rue des Lilas, 75011 Paris."

        val lues = AdressesPostales.trouver(message)

        assertThat(lues.map { message.substring(it.debut, it.fin) })
            .containsExactly("123 Main St\nAustin, TX 78701", "12 rue des Lilas, 75011 Paris").inOrder()
    }

    @Test
    fun `un message hostile se lit en un instant`() {
        val hostiles = listOf("12 rue ", "1 a st ", "Via a 1 ", "1, ", "St. ", "a.", "1-", "12 Main St, A, ")
        for (motif in hostiles) {
            val debut = System.nanoTime()
            AdressesPostales.trouver(motif.repeat(2_000 / motif.length))
            assertWithMessage(motif).that((System.nanoTime() - debut) / 1_000_000).isLessThan(1_000)
        }
    }

    // ---- Un message reçu ne fait jamais tomber la lecture ----------------------------------------------------------

    /** Audit de la 1.37.0 : un accent sans lettre, ou un sélecteur d'emoji isolé, après un nombre faisait planter. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "1 \u0301",
            "Code 12 \uFE0F",
            "Total 3, \uFE0F merci",
            "12 \u0301 rue des Lilas",
            "Via Roma 12 \u0301",
            "\u0301",
            "1 \u20E3",
            "12\u00B0 \u0308",
            "J'arrive à 18 \u2764\uFE0F",
            "Top 10 \u2600\uFE0F \u2614\uFE0F",
            "1\uFE0F\u20E3 2\uFE0F\u20E3 3\uFE0F\u20E3",
            "On est 3 \uD83D\uDC69\u200D\u2764\uFE0F\u200D\uD83D\uDC68",
        ],
    )
    fun `un signe sans lettre se lit sans erreur`(message: String) {
        assertThat(lues(message)).isEmpty()
    }

    @Test
    fun `un signe colle a un mot ne cache pas l'adresse`() {
        val entoure = "\u2764\uFE0F 12 rue des Lilas, 75011 Paris \uFE0F"
        assertThat(lues(entoure)).containsExactly("12 rue des Lilas, 75011 Paris")
        assertThat(lues("12 rue de l'E\u0301glise, 75011 Paris")).hasSize(1)
    }

    /** Des morceaux d'adresse et des signes rares, dans tous les ordres ; toujours les mêmes, d'un passage à l'autre. */
    @Test
    fun `aucun melange de mots et de signes ne fait tomber la lecture`() {
        val hasard = Random(1370)
        repeat(60_000) {
            val message = buildString { repeat(hasard.nextInt(1, 14)) { append(MORCEAUX.random(hasard)) } }
            val erreur = runCatching { AdressesPostales.trouver(message) }.exceptionOrNull()
            val codes = message.map { "%04X".format(it.code) }
            assertWithMessage("%s", codes).that(erreur).isNull()
        }
    }

    private companion object {
        val MORCEAUX = listOf(
            " ", " ", " ", " ", ", ", "\n", ".", "-", "/", "#", "'", "\u2019", "\u00A0", ":", "\u00B0",
            "1", "12", "75011", "2027", "12-14", "1/2", "3rd", "A", "b", "bis", "No", "n\u00B0",
            "rue", "Grande", "Rue", "via", "Via", "C/", "calle", "ul.", "St", "Main", "Avenue", "of", "the", "US", "FM", "el",
            "Hauptstr.", "Kerkstraat", "Stra\u00DFe", "de", "des", "Lilas", "Roma", "Paris", "Austin", "TX", "Mai", "du", "au",
            "\u0301", "\uFE0F", "\u20E3", "\u0345", "\u200D", "\u2764", "\uD83D", "\uDE00", "\u0E31", "\u093E", "\u0660", "\u00BD",
        )
    }
}
