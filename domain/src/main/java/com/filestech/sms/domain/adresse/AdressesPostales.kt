package com.filestech.sms.domain.adresse

/**
 * 2027-01-02 — **les adresses postales d'un message**, pour que la bulle en fasse un lien vers la carte.
 *
 * La reconnaissance d'Android (`TextClassifier`) est coupée exprès dans l'application : elle peut remettre le texte à
 * un service de Google. Ces règles-ci sont locales, et STRICTES — mieux vaut manquer une adresse que souligner du
 * texte ordinaire. Il faut, dans cet ordre, sans rien d'étranger entre eux :
 *
 * - un **numéro** et un **type de voie** (« 12 rue des Lilas », « 123 Main St », « Hauptstraße 5 », « Via Roma 12 ») ;
 * - un **code postal**, un **État** américain, ou le nom d'une **grande ville**.
 *
 * « 12 rue des Lilas, 75011 Paris » est une adresse ; « on se voit rue des Lilas » et « 12 rue des Lilas » seul n'en
 * sont pas. Pays : ceux des langues de l'application, les États-Unis d'abord.
 *
 * Règles pures, sans Android : lecture mot à mot, chaque étape bornée ([decouper], [LecteurDeVoie], [LecteurDeFin]).
 */
object AdressesPostales {

    /**
     * @property debut place du premier caractère dans le message.
     * @property fin place qui suit le dernier.
     * @property recherche l'adresse sur une seule ligne, telle qu'on la donne à l'application de cartes.
     */
    data class Adresse(val debut: Int, val fin: Int, val recherche: String)

    fun trouver(texte: String): List<Adresse> {
        // Pas de chiffre, pas d'adresse : le cas de la plupart des messages.
        if (texte.none { it.isDigit() }) return emptyList()
        val jetons = decouper(texte)
        val voies = LecteurDeVoie(texte, jetons)
        val trouvees = ArrayList<Adresse>()
        var i = 0
        var libre = 0
        while (i < jetons.size) {
            val lue = voies.lire(i)?.takeIf { it.premier >= libre }
            if (lue == null) {
                i++
                continue
            }
            val debut = jetons[lue.premier].debut
            val fin = jetons[lue.dernier].fin
            trouvees += Adresse(debut, fin, surUneLigne(texte.substring(debut, fin)))
            i = lue.dernier + 1
            libre = i
        }
        return trouvees
    }

    private fun surUneLigne(adresse: String): String = adresse
        .split('\n')
        .map { ligne -> ligne.trim { it.isWhitespace() || it == ',' } }
        .filter { it.isNotEmpty() }
        .joinToString(", ") { ligne -> ligne.split(' ').filter { it.isNotBlank() }.joinToString(" ") }
}

/** Une adresse lue : ses premier et dernier mots, compris. */
internal data class Lecture(val premier: Int, val dernier: Int)
