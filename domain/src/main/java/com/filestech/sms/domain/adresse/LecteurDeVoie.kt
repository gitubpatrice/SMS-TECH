package com.filestech.sms.domain.adresse

import com.filestech.sms.domain.adresse.VocabulaireDAdresse as Mots

/**
 * Lit le numéro et la voie, puis demande la suite (code postal, ville) à [LecteurDeFin]. Trois ordres :
 *
 * 1. numéro, type, nom : « 12 bis rue des Lilas » ;
 * 2. numéro, nom, type : « 123 N Main St » ;
 * 3. type et nom, puis numéro : « Via Roma 12 », « Hauptstraße 5 ».
 *
 * **Au moindre doute, le code postal est exigé** (`codeExige`) : type de voie qui est aussi un mot courant, nombre qui
 * suit un jour, un mois ou « Bus », numéro en forme d'année. Une ville seule ne prouve rien — « Jan 15 Blood Drive,
 * Houston », « Spring 2027, Berlin », « via PayPal 45, Milano ».
 */
@Suppress("ReturnCount") // Une lecture abandonne au premier mot qui ne convient pas : un retour par garde.
internal class LecteurDeVoie(private val texte: String, private val jetons: List<Jeton>) {

    private val fin = LecteurDeFin(texte, jetons)

    /** L'adresse qui commence au mot [i] (ou dont le type de voie est en [i]), ou `null`. */
    fun lire(i: Int): Lecture? = when {
        estUnNumero(i, avantLaVoie = true) -> (typePuisNom(i) ?: nomPuisType(i))?.let { Lecture(i, it) }
        jetons[i].enLettres -> typeNomNumero(i) ?: voieDUnSeulTenant(i)
        else -> null
    }

    // ---- 1. « 12 bis rue des Lilas » -------------------------------------------------------------------------------

    private fun typePuisNom(numero: Int): Int? {
        var i = numero + 1
        if (!suitDePres(numero)) return null
        if (jetons[i].plie in Mots.RANGS || estUneLettreDeNumero(i)) {
            if (!suitDePres(i)) return null
            i++
        }
        // « 3000 El Camino Real ».
        if (jetons[i].plie == "el" && suitDePres(i)) i++
        grandeRue(i)?.let { return fin.apresLeNom(it, codeExige = estDouteux(numero)) }
        val type = jetons[i].plie
        val franc = type in Mots.TYPES_FRANCS
        val hispanique = type in Mots.TYPES_HISPANIQUES
        val courant = type in Mots.TYPES_COURANTS
        val estUnType = franc || hispanique || courant
        if (!estUnType || jetons[i].ecart != Ecart.ESPACE) return null
        val nom = jetons[i + 1]
        if (courant && estUnDecompte(jetons[numero], type, nom)) return null
        // « 1 route fermée à Lyon », « 3 route options, Denver » : un nom commun, pas un nom de rue.
        val nomCommun = nom.enLettres && !nom.capitale && nom.plie !in Mots.PARTICULES
        // « 3 BD Tintin, Bruxelles » : des bandes dessinées.
        val codeExige = !franc || nomCommun || estDouteux(numero) || jetons[i].brut == "BD"
        for (k in i + 1..minOf(i + MOTS_DU_NOM, jetons.lastIndex)) {
            if (!estDansUnNom(k) || commenceUneAutreAdresse(k)) return null
            // « 12 rue de » : une particule n'achève pas un nom.
            if (jetons[k].ecart != Ecart.COUPE && jetons[k].plie !in Mots.PARTICULES) {
                // « 350 Avenue B, New York, NY 10009 » : la lecture qui va le plus loin.
                val lu = if (hispanique) null else fin.apresLeNom(k, codeExige)
                val anglaise = fin.anglaise(k, nomEnCapitales = jetons[k].capitale, codeExige = codeExige)
                listOfNotNull(lu, anglaise).maxOrNull()?.let { return it }
            }
            if (jetons[k].ecart != Ecart.ESPACE) return null
        }
        return null
    }

    /** « 12 Grande Rue », « 12 Grand'Rue » : la place du dernier mot. */
    private fun grandeRue(i: Int): Int? = when {
        jetons[i].plie in GRANDES_RUES -> i
        jetons[i].plie in GRANDES && jetons[i].ecart == Ecart.ESPACE && jetons[i + 1].plie == "rue" -> i + 1
        else -> null
    }?.takeIf { jetons[it].ecart != Ecart.COUPE }

    /** « 1 place Concert Angèle, 75012 Paris », « 2 cours Pilates » : un billet, une leçon, pas un numéro. */
    private fun estUnDecompte(numero: Jeton, type: String, nom: Jeton): Boolean {
        val petit = numero.brut == "1" || (numero.brut.length == 1 && type in INVARIABLES)
        return petit && nom.brut !in Mots.PARTICULES
    }

    /** « 12 rue des Lilas au 8 rue de Lyon, 75012 Paris » : la seconde porte le code postal. */
    private fun commenceUneAutreAdresse(i: Int): Boolean {
        val suivant = jetons.getOrNull(i + 1)?.plie.takeIf { jetons[i].ecart == Ecart.ESPACE }
        return !jetons[i].enLettres && (suivant in Mots.TYPES_FRANCS || suivant in Mots.TYPES_COURANTS)
    }

    // ---- 2. « 123 N Main St » --------------------------------------------------------------------------------------

    private fun nomPuisType(numero: Int): Int? {
        if (!suitDePres(numero)) return null
        val debut = if (jetons[numero + 1].brut == "1/2" && suitDePres(numero + 1)) numero + 2 else numero + 1
        val douteux = estDouteux(numero) || jetons[numero].ecart == Ecart.VIRGULE
        voieNumerotee(debut, douteux)?.let { return it }
        var nomEnCapitales = true
        var codeExige = douteux
        for (k in debut..minOf(debut + MOTS_DU_NOM, jetons.lastIndex)) {
            val jeton = jetons[k]
            val courant = jeton.plie in Mots.TYPES_APRES_NOM_COURANTS
            val nomme = k > debut || jeton.plie == "broadway"
            val estUnType = nomme && (courant || jeton.plie in Mots.TYPES_APRES_NOM)
            if (estUnType && jeton.ecart != Ecart.COUPE) {
                val nomCommun = courant || (k > debut && jetons[k - 1].plie in Mots.NOMS_DEVENEMENT) ||
                    (jeton.plie in Mots.TYPES_A_GRAND_NUMERO && jetons[numero].brut.length <= 2)
                apresLaVoieAnglaise(k, nomEnCapitales, codeExige || nomCommun)?.let { return it }
            }
            if (jeton.ecart != Ecart.ESPACE || !estDansUnNomAnglais(k)) return null
            nomEnCapitales = nomEnCapitales && (jeton.capitale || !jeton.enLettres)
            // « 14 Feb Leicester Square », « Sat 12 March … ».
            codeExige = codeExige || jeton.plie in Mots.MOIS || jeton.plie in Mots.JOURS
        }
        return null
    }

    /** La suite, après le type de voie en [k] et une orientation facultative : « Main St W ». */
    private fun apresLaVoieAnglaise(k: Int, nomEnCapitales: Boolean, codeExige: Boolean): Int? {
        val oriente = jetons[k].ecart == Ecart.ESPACE && k < jetons.lastIndex &&
            jetons[k + 1].ecart != Ecart.COUPE && jetons[k + 1].plie in Mots.ORIENTATIONS
        return (if (oriente) fin.anglaise(k + 1, nomEnCapitales, codeExige) else null)
            ?: fin.anglaise(k, nomEnCapitales, codeExige)
    }

    /** « 1234 Highway 50 », « 1234 FM 1960 Rd W », « 5500 US-290 », « 350 Avenue B », « … Avenue of the Americas ». */
    private fun voieNumerotee(debut: Int, codeExige: Boolean): Int? {
        var k = debut
        while (k < jetons.lastIndex && jetons[k].plie in PREFIXES_DE_ROUTE && jetons[k].ecart == Ecart.ESPACE) k++
        val type = jetons[k]
        val prefixe = type.plie.substringBefore('-')
        if (ROUTE_COLLEE.matches(type.plie) && (prefixe in Mots.PREFIXES_DE_ROUTE_COLLES || prefixe in Mots.ETATS)) {
            return apresLaVoieAnglaise(k, type.capitale, codeExige)
        }
        if (type.plie !in Mots.VOIES_NUMEROTEES || type.ecart != Ecart.ESPACE) return null
        val nom = jetons[k + 1]
        val lettre = type.plie in Mots.VOIES_A_LETTRE && nom.brut.length == 1 && nom.capitale
        if (NUMERO_DE_ROUTE.matches(nom.brut) || lettre) {
            val rue = k + 2 <= jetons.lastIndex && nom.ecart == Ecart.ESPACE && jetons[k + 2].plie in ROUTES
            return apresLaVoieAnglaise(if (rue) k + 2 else k + 1, type.capitale, codeExige)
        }
        val desAmeriques = AMERIQUES.indices.all { jetons.getOrNull(k + 1 + it)?.plie == AMERIQUES[it] }
        return if (desAmeriques) fin.anglaise(k + AMERIQUES.size, type.capitale, codeExige) else null
    }

    // ---- 3. « Via Roma 12 », « C/ Mayor, 5 » -----------------------------------------------------------------------

    private fun typeNomNumero(type: Int): Lecture? {
        val typeCourant = estCourantAvantLeNom(type) ?: return null
        var nomEnCapitales = true
        for (k in type + 1..minOf(type + MOTS_DU_NOM, jetons.lastIndex)) {
            val mot = jetons[k]
            val premierMot = k == type + 1
            val marque = !premierMot && mot.plie in Mots.MARQUES_DE_NUMERO && mot.ecart == Ecart.ESPACE
            val numero = if (marque) k + 1 else k
            if (!premierMot && estUnNumero(numero, avantLaVoie = false)) {
                if (!marque && estUneDate(k)) return null
                val codeExige = typeCourant || estUneAnnee(jetons[numero]) || (!marque && suitUnMois(k))
                apresLeNumero(numero, nomEnCapitales, codeExige)?.let { return Lecture(type, it) }
            }
            if (marque || !estDansUnNom(k)) return null
            // Une virgule peut précéder le numéro (« Calle Mayor, 5 »), jamais un autre mot du nom.
            val numeroSuit = k < jetons.lastIndex &&
                (jetons[k + 1].brut.first().isDigit() || jetons[k + 1].plie in Mots.MARQUES_DE_NUMERO)
            if (mot.ecart != Ecart.ESPACE && !(mot.ecart == Ecart.VIRGULE && numeroSuit)) return null
            nomEnCapitales = nomEnCapitales && (mot.capitale || !mot.enLettres || mot.plie in Mots.PARTICULES)
        }
        return null
    }

    /** Le mot en [i] ouvre-t-il un nom de voie ? `null` : non ; `true` : oui, mais le code postal est exigé. */
    private fun estCourantAvantLeNom(i: Int): Boolean? {
        val jeton = jetons[i]
        val suite = texte.getOrNull(jeton.fin)
        return when {
            estColle(jeton) || texte.getOrNull(jeton.debut - 1) == '.' -> null
            jeton.plie == "c" && suite == '/' -> false
            jeton.plie in Mots.TYPES_POINTES ->
                if (suite == '.') jeton.plie in Mots.TYPES_POINTES_COURANTS else null
            jeton.ecart != Ecart.ESPACE -> null
            jeton.plie == "via" && jetons[i + 1].plie in Mots.CANAUX -> null
            jeton.plie == "via" -> !jeton.capitale && !(precede(i) && jetons[i - 1].plie in Mots.DEVANT_VIA)
            jeton.plie in Mots.TYPES_AVANT_NOM -> false
            jeton.plie in Mots.TYPES_AVANT_NOM_COURANTS -> true
            else -> null
        }
    }

    /** « Hauptstraße 5 », « Kölner Straße 12 », « Nieuwe Kerkstraat 8 ». */
    private fun voieDUnSeulTenant(voie: Int): Lecture? {
        val jeton = jetons[voie]
        if (jeton.ecart != Ecart.ESPACE || estColle(jeton) || !estUnNumero(voie + 1, avantLaVoie = false)) return null
        val aPart = jeton.plie in Mots.VOIES_A_PART
        val neerlandaise = jeton.finitPar(Mots.FINS_NEERLANDAISES)
        val courante = jeton.plie in Mots.FINS_COURANTES || jeton.finitPar(Mots.FINS_COURANTES)
        val seule = neerlandaise || courante || jeton.finitPar(Mots.FINS_ALLEMANDES)
        if ((!aPart && !seule) || jeton.plie in Mots.FAUSSES_VOIES) return null
        val premier = debutDeLaVoie(voie, aPart, neerlandaise)
        if (aPart && premier == voie) return null
        val codeExige = courante || jeton.plie in Mots.VOIES_ENTIERES_COURANTES || estUneAnnee(jetons[voie + 1])
        return apresLeNumero(voie + 1, nomEnCapitales = jetons[premier].capitale, codeExige = codeExige)
            ?.let { Lecture(premier, it) }
    }

    private fun Jeton.finitPar(fins: Set<String>): Boolean =
        fins.any { plie.length >= it.length + 2 && plie.endsWith(it) }

    /**
     * Le premier mot du nom de la voie : « Kölner Straße », « Rosa Luxemburg Straße », « Nieuwe Kerkstraat », « Eerste
     * Constantijn Huygensstraat », « Jan van Galenstraat ». Un mot de trop gêne moins la carte que la mauvaise rue.
     */
    private fun debutDeLaVoie(voie: Int, aPart: Boolean, neerlandaise: Boolean): Int {
        var premier = voie
        if (aPart && nomPrecede(voie)) {
            premier--
            if (!jetons[premier].plie.endsWith("er") && nomPrecede(premier)) premier--
        }
        while (neerlandaise && voie - premier < 3 && nomPrecede(premier)) premier--
        while (precede(premier) && jetons[premier - 1].plie in Mots.EPITHETES) premier--
        var k = premier
        while (precede(k) && jetons[k - 1].plie in PARTICULES_DU_NORD) k--
        if (k < premier && jetons[k].capitale) premier = k
        if (k < premier && nomPrecede(k)) premier = k - 1
        while (neerlandaise && precede(premier) && jetons[premier - 1].plie in Mots.EPITHETES) premier--
        return premier
    }

    private fun precede(i: Int): Boolean = i > 0 && jetons[i - 1].ecart == Ecart.ESPACE

    private fun nomPrecede(i: Int): Boolean =
        precede(i) && jetons[i - 1].capitale && jetons[i - 1].enLettres && jetons[i - 1].plie !in Mots.MOTS_DE_PHRASE

    private fun apresLeNumero(numero: Int, nomEnCapitales: Boolean, codeExige: Boolean): Int? {
        val suite = numero + 1
        // « 12 A », « 12 bis », et « 43 - 45 » : la fin du numéro, écrite à part.
        val aPart = when {
            suite > jetons.lastIndex -> false
            jetons[numero].ecart == Ecart.ESPACE ->
                jetons[suite].plie in Mots.RANGS || (jetons[suite].capitale && estUneLettreDeNumero(suite))
            else -> jetons[numero].ecart == Ecart.TIRET && estUnNumero(suite, avantLaVoie = false)
        }
        return fin.apresLeNumero(numero, nomEnCapitales, codeExige)
            ?: if (aPart) fin.apresLeNumero(suite, nomEnCapitales, codeExige) else null
    }

    // ---- Le numéro -------------------------------------------------------------------------------------------------

    /**
     * Un numéro de voie : « 12 », « 12B », « 12-14 » ; « 12/3 » et « 12/A » seulement après la voie (Italie, Pologne) :
     * devant, ce serait une date. Jamais collé à une monnaie ou un signe, ni la fin d'un téléphone.
     */
    private fun estUnNumero(i: Int, avantLaVoie: Boolean): Boolean {
        val jeton = jetons.getOrNull(i)?.takeIf { NUMERO.matches(it.brut) } ?: return false
        if (TELEPHONE.matches(jeton.brut)) return false
        // « rue des Lilas, 75011 Paris » : après la voie, cinq chiffres sont le code postal, pas le numéro.
        if (!avantLaVoie) return !CINQ_CHIFFRES.matches(jeton.brut)
        return '/' !in jeton.brut && !estColle(jeton) && !finitUnTelephone(i)
    }

    private fun estColle(jeton: Jeton): Boolean = texte.getOrNull(jeton.debut - 1)?.let { it in SIGNES_COLLES } == true

    /** « 06 12 34 56 78 », « 512 555 1234 » : deux groupes de même longueur juste avant. */
    private fun finitUnTelephone(i: Int): Boolean {
        val groupes = (i - 2 until i).mapNotNull { jetons.getOrNull(it) }
        return groupes.size == 2 && groupes.all { it.ecart == Ecart.ESPACE && GROUPE.matches(it.brut) } &&
            groupes[0].brut.length == groupes[1].brut.length
    }

    /** Le mot qui précède le numéro [i] en fait-il une date (« Jan 15 »), une ligne (« Bus 73 ») ou une porte ? */
    private fun estDouteux(i: Int): Boolean {
        if (estUneAnnee(jetons[i])) return true
        if (!precede(i)) return false
        val jour = estUnQuantieme(jetons[i]) && (estUneDate(i) || apresUnMois(i) || finitUnIntervalle(i))
        return jour || jetons[i - 1].plie in Mots.PORTEURS_DE_NOMBRE
    }

    /** « du 10 au 24 rue Nationale », « de 8 à 18 rue des Carmes », « jusqu'à 19 rue de Rivoli ». */
    private fun finitUnIntervalle(i: Int): Boolean {
        val lien = jetons[i - 1].plie
        val second = lien in Mots.INTERVALLES && precede(i - 1) && jetons[i - 2].brut.first().isDigit()
        return second || lien in Mots.JUSQU_A
    }

    private fun estUnQuantieme(jeton: Jeton): Boolean = jeton.brut.toIntOrNull()?.let { it <= 31 } == true

    /** « Samedi 12 », « el 12 ». */
    private fun estUneDate(i: Int): Boolean =
        precede(i) && (jetons[i - 1].plie in Mots.JOURS || jetons[i - 1].plie in Mots.ARTICLES_DE_DATE)

    private fun apresUnMois(i: Int): Boolean = precede(i) && jetons[i - 1].plie in Mots.MOIS

    /** « Piazza Duomo Settembre 12 », mais pas « Via XX Settembre 12 » ni « Rua 7 de Setembro 12 ». */
    private fun suitUnMois(i: Int): Boolean {
        if (!apresUnMois(i)) return false
        val avant = jetons[i - 2]
        return avant.enLettres && avant.plie != "de" && !avant.plie.all { it in "ivx" }
    }

    private fun estUneAnnee(jeton: Jeton): Boolean = jeton.brut.toIntOrNull()?.let { it in 1900..2099 } == true

    private fun estUneLettreDeNumero(i: Int): Boolean =
        jetons[i].brut.length == 1 && jetons[i].plie.firstOrNull()?.let { it in 'a'..'g' } == true

    private fun suitDePres(i: Int): Boolean =
        i < jetons.lastIndex && (jetons[i].ecart == Ecart.ESPACE || jetons[i].ecart == Ecart.VIRGULE)

    // ---- Le nom ----------------------------------------------------------------------------------------------------

    /** Un mot du nom, après le type : des lettres, ou un petit nombre (« rue du 8 mai 1945 », « Calle 50 »). */
    private fun estDansUnNom(i: Int): Boolean {
        val jeton = jetons[i]
        if (jeton.brut == "à" || (jeton.plie in Mots.MOTS_DE_PHRASE && jeton.plie !in Mots.PARTICULES)) return false
        val petitNombre = jeton.brut.length <= 4 && jeton.brut.all { it.isDigit() }
        return jeton.enLettres || petitNombre || ORDINAL.matches(jeton.plie)
    }

    private fun estDansUnNomAnglais(i: Int): Boolean {
        val jeton = jetons[i]
        return jeton.plie !in Mots.MOTS_DE_PHRASE && (jeton.enLettres || ORDINAL.matches(jeton.plie))
    }

    private companion object {
        /** Combien de mots, au plus, entre le type et le numéro, ou entre le numéro et le type. */
        const val MOTS_DU_NOM = 7
        const val SIGNES_COLLES = "$€£#+*%=_&/-"

        val NUMERO = Regex("[1-9][0-9]{0,4}(-[0-9]{1,5}|/[0-9]{1,4}|[-/])?[a-gA-G]?|[1-9][0-9]{0,3}[a-gA-G]/[0-9]{1,4}")
        val CINQ_CHIFFRES = Regex("[0-9]{5}")
        val TELEPHONE = Regex("[0-9]{3}-[0-9]{4}")
        val GROUPE = Regex("[0-9]{2,3}")
        val ORDINAL = Regex("[0-9]{1,3}(st|nd|rd|th|e|er|eme|o|a|º|ª|°)")

        /** « cours » et « passages » ne disent pas leur nombre : « 2 cours Pilates ». */
        val INVARIABLES = setOf("cours", "crs")

        val GRANDES = setOf("grande", "grand")
        val GRANDES_RUES = setOf("grand'rue", "grand-rue", "grande-rue")

        val PREFIXES_DE_ROUTE = setOf("us", "state", "county", "co", "old") + Mots.ORIENTATIONS
        val ROUTE_COLLEE = Regex("[a-z]{1,2}-[0-9]{1,4}")
        val NUMERO_DE_ROUTE = Regex("[0-9]{1,4}[a-zA-Z]?")
        val ROUTES = setOf("rd", "road")
        val AMERIQUES = listOf("of", "the", "americas")
        val PARTICULES_DU_NORD = setOf("van", "von", "de", "der", "den", "ten", "ter", "het", "'t")
    }
}
