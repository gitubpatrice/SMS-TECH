package com.filestech.sms.domain.adresse

import com.filestech.sms.domain.adresse.VocabulaireDAdresse as Mots

/**
 * Lit ce qui suit la voie : compléments, code postal, ville, État. C'est cette fin qui fait l'adresse — sans elle,
 * « 12 rue des Lilas » reste du texte. Chaque lecture rend la place du dernier mot, ou `null`.
 *
 * `codeExige` : la voie est douteuse (cf. [LecteurDeVoie]), un État ou une ville seuls ne suffisent pas.
 */
@Suppress("ReturnCount") // Une lecture abandonne au premier mot qui ne convient pas : un retour par garde.
internal class LecteurDeFin(private val texte: String, private val jetons: List<Jeton>) {

    /** Après le nom qui finit en [bout] : « 12 rue des Lilas » + ? */
    fun apresLeNom(bout: Int, codeExige: Boolean): Int? {
        for (place in departs(bout)) {
            codeEtVille(place, villeConnueSeulement = false)?.let { return it }
            if (codeExige) continue
            (codeSeul(place) ?: codePuisMinuscules(place))?.let { return it }
            // Sans code postal, le nom de la ville doit être détaché : « 12 rue Saint-Denis » n'est pas à Saint-Denis.
            villeDetachee(place, Mots.VILLES, minuscules = true)?.let { return it }
        }
        return null
    }

    /**
     * Après le numéro en [bout] : « Via Roma 12 » + ? Un nom tout en minuscules (« via roma 12 ») demande un code ET
     * une ville connue.
     */
    fun apresLeNumero(bout: Int, nomEnCapitales: Boolean, codeExige: Boolean): Int? {
        for (place in departs(bout)) {
            codeEtVille(place, villeConnueSeulement = !nomEnCapitales)?.let { return it }
            if (!nomEnCapitales) continue
            codeSeul(place)?.let { return it }
            // Avant la ville seule : « , Curitiba - PR » va plus loin que « , Curitiba ».
            bresilienne(place, codeExige)?.let { return it }
            if (!codeExige) villeDetachee(place, Mots.VILLES, memeCollee = true)?.let { return it }
        }
        return null
    }

    /** La place qui suit [bout], puis celles qui suivent un ou deux compléments, ou un lieu-dit entre virgules. */
    private fun departs(bout: Int): List<Int> {
        val places = ArrayList<Int>(4)
        var i = bout
        repeat(3) {
            if (i >= jetons.lastIndex || jetons[i].ecart == Ecart.COUPE) return places
            places += i
            i = apresComplement(i) ?: apresLieuDit(i) ?: return places
        }
        return places
    }

    /** « , Bâtiment B », « , 2e étage », « , 3º B », « , 2ºA ». */
    private fun apresComplement(bout: Int): Int? {
        val premier = jetons[bout + 1]
        val second = jetons.getOrNull(bout + 2)?.takeIf { premier.ecart == Ecart.ESPACE }
        return when {
            premier.plie in Mots.COMPLEMENTS ->
                if (second != null && second.brut.length <= 3 && codeEn(bout + 2) == null) bout + 2 else bout + 1
            ETAGE_ET_PORTE.matches(premier.plie) -> bout + 1
            !RANG.matches(premier.plie) -> null
            second != null && (second.plie in Mots.COMPLEMENTS || second.brut.length == 1) -> bout + 2
            else -> bout + 1
        }
    }

    /** « , Le Bourg, » : un nom court, en capitale, entre deux virgules ou seul sur sa ligne. */
    private fun apresLieuDit(bout: Int): Int? {
        if (!jetons[bout].ecart.detache() || !jetons[bout + 1].capitale) return null
        for (k in bout + 1..minOf(bout + 4, jetons.lastIndex)) {
            if (!jetons[k].enLettres || jetons[k].plie in Mots.MOTS_DE_PHRASE) return null
            if (jetons[k].ecart.detache()) return k
            if (jetons[k].ecart != Ecart.ESPACE) return null
        }
        return null
    }

    // ---- Code postal et ville --------------------------------------------------------------------------------------

    private class Code(val dernier: Int, val seulSuffit: Boolean, val quatreChiffres: Boolean)

    /** Le code postal qui commence en [i]. */
    private fun codeEn(i: Int): Code? {
        val jeton = jetons.getOrNull(i) ?: return null
        if (estUneSomme(i)) return null
        val nu = jeton.brut.uppercase().replace(PAYS_DEVANT_CODE, "")
        val suivant = jetons.getOrNull(i + 1)?.takeIf { jeton.ecart == Ecart.ESPACE }
        return when {
            CODE_COLLE.matches(nu) -> Code(i, seulSuffit = true, quatreChiffres = false)
            CODE_A_CINQ.matches(nu) -> Code(i, seulSuffit = false, quatreChiffres = false)
            !CODE_A_QUATRE.matches(nu) -> null
            suivant != null && DEUX_CAPITALES.matches(suivant.brut) && suivant.brut !in LETTRES_INTERDITES ->
                Code(i + 1, seulSuffit = true, quatreChiffres = false)
            // « CH-3920 » dit son pays ; « 2000 » pourrait compter autre chose.
            else -> Code(i, seulSuffit = false, quatreChiffres = nu.length == jeton.brut.length)
        }
    }

    /**
     * « 75011 Paris ». Après quatre chiffres (« 1200 Warmmiete » : tout nom allemand a sa capitale) ou un saut de
     * ligne, la ville doit être connue.
     */
    private fun codeEtVille(bout: Int, villeConnueSeulement: Boolean): Int? {
        if (!jetons[bout].ecart.permis() && jetons[bout].ecart != Ecart.TIRET) return null
        val code = codeEn(bout + 1) ?: return null
        val ecart = jetons[code.dernier].ecart
        val ville = code.dernier + 1
        if (ville > jetons.lastIndex || !ecart.permis()) return null
        villeConnue(ville, Mots.VILLES)?.let { return avecPays(apresCedex(it)) }
        if (villeConnueSeulement || code.quatreChiffres || ecart == Ecart.LIGNE) return null
        return villeEcrite(ville)?.let { avecPays(apresCedex(it)) }
    }

    /** Un code postal sans sa ville : rien ne doit laisser penser que le nombre compte autre chose. */
    private fun codeSeul(bout: Int): Int? {
        if (!jetons[bout].ecart.permis()) return null
        val code = codeEn(bout + 1) ?: return null
        val acheve = jetons[code.dernier].ecart != Ecart.ESPACE
        return code.dernier.takeIf { code.seulSuffit || (acheve && CODE_A_CINQ.matches(jetons[it].brut)) }
    }

    /** « 12 rue des lilas 38190 crolles » : tout en minuscules, le lien s'arrête au code, qui suffit à la carte. */
    private fun codePuisMinuscules(bout: Int): Int? {
        val code = bout + 1
        if (!jetons[bout].ecart.permis() || !CODE_A_CINQ.matches(jetons[code].brut)) return null
        val suit = jetons[code].ecart == Ecart.ESPACE && jetons[code + 1].enLettres && !jetons[code + 1].capitale
        return code.takeIf { suit && !estUneSomme(it) }
    }

    /** Une somme ou une mesure : « 15000 € », « $15000 », « 15000 personnes ». */
    private fun estUneSomme(i: Int): Boolean {
        val jeton = jetons[i]
        val apres = texte.drop(jeton.fin).take(3).trimStart().firstOrNull()
        val avant = texte.getOrNull(jeton.debut - 1)
        val suivant = jetons.getOrNull(i + 1)?.plie.takeIf { jeton.ecart == Ecart.ESPACE }
        return apres != null && apres in MONNAIES || avant != null && avant in MONNAIES || suivant in Mots.MESURES
    }

    /** Une ville écrite avec sa capitale : un mot, ou davantage si le premier en appelle un autre. */
    private fun villeEcrite(i: Int): Int? {
        if (!estUnMotDeVille(i)) return null
        var k = i
        // « Saint Denis », « Sesto San Giovanni ».
        while (k < i + 2 && jetons[k].plie in Mots.DEBUTS_DE_VILLE && suitUnMotDeVille(k)) k++
        // « Frankfurt am Main », « Ivry sur Seine ».
        val liaison = jetons[k].ecart == Ecart.ESPACE && jetons[k + 1].brut in Mots.LIAISONS_DE_VILLE
        return if (liaison && suitUnMotDeVille(k + 1)) k + 2 else k
    }

    private fun suitUnMotDeVille(i: Int): Boolean = jetons[i].ecart == Ecart.ESPACE && estUnMotDeVille(i + 1)

    private fun estUnMotDeVille(i: Int): Boolean {
        val jeton = jetons.getOrNull(i) ?: return false
        return jeton.enLettres && jeton.capitale && jeton.brut.length > 1 &&
            jeton.plie !in Mots.MOTS_DE_PHRASE && jeton.plie !in Mots.COMPLEMENTS
    }

    /** « 75011 Paris CEDEX 11 ». */
    private fun apresCedex(i: Int): Int {
        if (jetons[i].ecart != Ecart.ESPACE || jetons[i + 1].plie != "cedex") return i
        val numero = jetons.getOrNull(i + 2)?.brut
        return if (jetons[i + 1].ecart == Ecart.ESPACE && numero != null && RANG.matches(numero)) i + 2 else i + 1
    }

    /** Le plus long nom de [villes] (ou de pays) qui commence en [i], quelle que soit sa casse. */
    private fun villeConnue(i: Int, villes: Set<String>): Int? {
        var trouvee: Int? = null
        val nom = StringBuilder()
        for (k in i..minOf(i + 3, jetons.lastIndex)) {
            nom.append(jetons[k].plie)
            if (nom.toString() in villes) trouvee = k
            if (jetons[k].ecart != Ecart.ESPACE) break
            nom.append(' ')
        }
        return trouvee
    }

    /**
     * « , Paris », « à Paris », « in Berlin ». [memeCollee] : aussi « Hauptstraße 5 Berlin » et « 600 Congress Ave
     * Austin », où le numéro ou le type de voie finit déjà la rue. [minuscules] : aussi « 12 rue des lilas, paris ».
     */
    private fun villeDetachee(
        bout: Int,
        villes: Set<String>,
        memeCollee: Boolean = false,
        minuscules: Boolean = false,
    ): Int? {
        val ecart = jetons[bout].ecart
        val preposition = ecart == Ecart.ESPACE && jetons[bout + 1].plie in Mots.DEVANT_VILLE &&
            jetons[bout + 1].ecart == Ecart.ESPACE
        val ville = if (preposition) bout + 2 else bout + 1
        // « Rue de la Loi 1000 Bruxelles » : quatre chiffres collés à la ville sont son code, pas le numéro.
        val unCode = CODE_A_QUATRE.matches(jetons[bout].brut)
        val collee = ecart == Ecart.TIRET || (ecart == Ecart.ESPACE && !unCode)
        val detachee = preposition || ecart.detache() || (memeCollee && collee)
        if (!detachee || !(minuscules || jetons[ville].capitale)) return null
        return villeConnue(ville, villes)?.let { villeAchevee(it) }
    }

    /**
     * Sans code postal, la ville doit finir le groupe : « Oxford Road », « Boston University » et « Dallas is next » ne
     * sont pas des villes où aller. Rend le dernier mot, pays ou code compris (« Paris 75011 »).
     */
    private fun villeAchevee(i: Int): Int? {
        val pays = avecPays(i)
        if (pays > i) return pays
        if (jetons[i].ecart != Ecart.ESPACE) return i
        val suivant = jetons[i + 1]
        return when {
            CODE_A_CINQ.matches(suivant.brut) && !estUneSomme(i + 1) -> i + 1
            suivant.plie in Mots.APRES_VILLE || ARRONDISSEMENT.matches(suivant.plie) -> i
            else -> null
        }
    }

    /** « , USA », « , United States » : la place du dernier mot du pays, ou [i]. */
    private fun avecPays(i: Int): Int {
        if (!jetons[i].ecart.permis() || !jetons[i + 1].capitale) return i
        return villeConnue(i + 1, Mots.PAYS) ?: i
    }

    // ---- États-Unis, Canada, Royaume-Uni ---------------------------------------------------------------------------

    /** [SURE] : État et code accordés, code britannique ou canadien. [CODE] : cinq chiffres sans État. */
    private enum class Force { SURE, ETAT, CODE }

    private class Ancre(val dernier: Int, val force: Force, val etatMot: Boolean = false, val ecrit: Boolean = true)

    /**
     * Après la voie qui finit en [bout] : « , Austin, TX 78701 », « , London SW1A 2AA », « , Toronto, ON M5V 2T6 ».
     * [nomEnCapitales] : sinon, il faut une fin sûre, ou une ville connue devant l'État ou le code.
     */
    fun anglaise(bout: Int, nomEnCapitales: Boolean, codeExige: Boolean): Int? {
        val voie = apresLogement(bout)
        if (voie >= jetons.lastIndex || !(jetons[voie].ecart.permis() || jetons[voie].ecart == Ecart.TIRET)) return null
        val dans = jetons[voie].ecart == Ecart.ESPACE && jetons[voie + 1].plie == "in" &&
            jetons[voie + 1].ecart == Ecart.ESPACE
        val ville = if (dans) voie + 2 else voie + 1
        val villeCollee = jetons[ville - 1].ecart == Ecart.ESPACE
        var virgules = 0
        for (k in ville..minOf(ville + MOTS_DE_VILLE, jetons.lastIndex)) {
            val ancre = ancreEn(k)
            // « 2027 Main Street Festival, Austin TX » : un mot collé à la voie, puis une virgule, n'est pas la ville.
            val rompue = villeCollee && virgules > if (jetons[k - 1].ecart.detache()) 1 else 0
            if (ancre != null && !rompue && convient(ancre, ville, k, nomEnCapitales, codeExige)) {
                return avecPays(ancre.dernier)
            }
            // « Ft. Worth » n'est pas une mesure.
            val phrase = jetons[k].plie in Mots.MOTS_DE_PHRASE && jetons[k].brut != "Ft"
            if (!jetons[k].enLettres || phrase || !jetons[k].ecart.permis()) break
            if (jetons[k].ecart.detache()) virgules++
        }
        if (!nomEnCapitales || codeExige) return null
        // « 12 Oak Road, Ealing, London » : le quartier d'abord.
        return villeDetachee(voie, Mots.VILLES_ANGLAISES, memeCollee = true)
            ?: apresLieuDit(voie)?.let { villeDetachee(it, Mots.VILLES_ANGLAISES) }
    }

    private fun convient(ancre: Ancre, ville: Int, k: Int, nomEnCapitales: Boolean, codeExige: Boolean): Boolean {
        if (ancre.force == Force.SURE) return true
        val sansVille = ville == k
        val acheve = villeAchevee(ancre.dernier) != null
        val connue = !sansVille && villeConnue(ville, Mots.VILLES_AVEC_ETAT) == k - 1
        if (ancre.force == Force.CODE) {
            // « 12 Oak Court, Gate 45678 » : un code sans État veut une ville connue, ou rien du tout devant lui.
            return acheve && (connue || (sansVille && nomEnCapitales && !codeExige))
        }
        if (sansVille || codeExige) return false
        // « Bob OR Jim », « CALL ME », « Jane Doe, MD » : le code d'un État qui est aussi un mot doit finir le groupe.
        if (ancre.etatMot) return connue && acheve && ancre.ecrit
        val enCapitales = (ville until k).all { jetons[it].capitale || jetons[it].plie in Mots.LIAISONS_DE_VILLE }
        return connue || (nomEnCapitales && enCapitales && ancre.ecrit)
    }

    private fun ancreEn(k: Int): Ancre? = codeDuCommonwealth(k)?.let { Ancre(it, Force.SURE) }
        ?: etatEn(k)
        ?: k.takeIf { ZIP.matches(jetons[k].brut) && !estUneSomme(k) }?.let { Ancre(it, Force.CODE) }

    /**
     * « SW1A 2AA », « M5V 2T6 », et la province qui précède : « ON M5V 2T6 ». Toujours en deux moitiés : d'un seul
     * tenant, une référence de réservation a la même forme (« KL47RT »).
     */
    private fun codeDuCommonwealth(k: Int): Int? {
        val province = jetons[k].plie in Mots.PROVINCES && jetons[k].ecart.permis()
        val debut = if (province) k + 1 else k
        val premier = jetons[debut]
        val second = jetons.getOrNull(debut + 1)?.takeIf { premier.ecart == Ecart.ESPACE } ?: return null
        val entier = premier.plie + second.plie
        val coupe = premier.brut.length in 2..4 && second.brut.length == 3
        return (debut + 1).takeIf { coupe && (CODE_CANADIEN.matches(entier) || CODE_BRITANNIQUE.matches(entier)) }
    }

    /** « TX 78701 », « TX », « Texas 78701 », « North Carolina », « ON ». */
    private fun etatEn(k: Int): Ancre? {
        val mot = jetons[k]
        val deuxMots = jetons.getOrNull(k + 1)?.takeIf { mot.ecart == Ecart.ESPACE }?.let { mot.plie + " " + it.plie }
        val double = deuxMots != null && (deuxMots in Mots.NOMS_DETATS || deuxMots in Mots.NOMS_DE_PROVINCES)
        val nom = if (double) checkNotNull(deuxMots) else mot.plie
        val bout = if (double) k + 1 else k
        val etat = Mots.NOMS_DETATS[nom] ?: nom.takeIf { it in Mots.ETATS }
        val province = nom in Mots.PROVINCES || nom in Mots.NOMS_DE_PROVINCES
        if (etat == null && !province) return null
        val zip = jetons.getOrNull(bout + 1)?.takeIf { jetons[bout].ecart.permis() && ZIP.matches(it.brut) }
        if (etat != null && zip != null && !estUneSomme(bout + 1)) {
            return if (zip.brut.take(1) == Mots.ETATS[etat]) Ancre(bout + 1, Force.SURE) else null
        }
        val etatMot = nom in Mots.ETATS_MOTS
        // « TX », « Tx » que la correction automatique écrit ; « Me » et « Or » sont des mots.
        val ecrit = mot.capitale && (nom.length > 2 || !etatMot || mot.toutEnCapitales)
        return Ancre(bout, Force.ETAT, etatMot, ecrit)
    }

    /** « Apt 4B », « , Suite 200 », « #12 », « , 4B », « 4th Floor » : deux au plus. */
    private fun apresLogement(bout: Int): Int {
        var i = bout
        repeat(3) {
            val premier = jetons.getOrNull(i + 1)
            if (premier == null || jetons[i].ecart == Ecart.COUPE) return i
            val second = jetons.getOrNull(i + 2)
                ?.takeIf { premier.ecart == Ecart.ESPACE || premier.ecart == Ecart.DIESE }
            i += when {
                jetons[i].ecart == Ecart.DIESE && premier.brut.length <= 5 -> 1
                premier.plie in Mots.LOGEMENTS && second != null && second.brut.length <= 5 -> 2
                second != null && second.plie in ETAGES && RANG.matches(premier.plie) -> 2
                LOGEMENT_SEUL.matches(premier.plie) -> 1
                else -> return i
            }
        }
        return i
    }

    // ---- Brésil ----------------------------------------------------------------------------------------------------

    /** « - Bela Vista, São Paulo - SP, 01310-100 » : quartier, ville, État, code, dans cet ordre, chacun facultatif. */
    private fun bresilienne(bout: Int, codeExige: Boolean): Int? {
        for (k in bout + 1..minOf(bout + MOTS_BRESILIENS, jetons.lastIndex)) {
            val jeton = jetons[k]
            val avant = jetons[k - 1].ecart
            if (avant == Ecart.COUPE || jeton.plie in Mots.MOTS_DE_PHRASE) return null
            if (CEP.matches(jeton.brut)) return avecPays(k)
            val etat = jeton.toutEnCapitales && jeton.plie in Mots.ETATS_DU_BRESIL && avant != Ecart.ESPACE
            if (etat && k > bout + 1 && estUnMotDeVille(k - 1)) {
                val code = if (jetons.getOrNull(k + 1)?.plie == "cep") k + 2 else k + 1
                val suit = jeton.ecart != Ecart.COUPE && jetons.getOrNull(code)?.let { CEP.matches(it.brut) } == true
                return if (suit) avecPays(code) else avecPays(k).takeIf { !codeExige }
            }
            val court = jeton.enLettres || jeton.brut.length <= 4
            if (!court) return null
        }
        return null
    }

    private fun Ecart.permis(): Boolean = this == Ecart.ESPACE || this == Ecart.VIRGULE || this == Ecart.LIGNE

    private fun Ecart.detache(): Boolean = this == Ecart.VIRGULE || this == Ecart.LIGNE

    private companion object {
        const val MOTS_DE_VILLE = 6
        const val MOTS_BRESILIENS = 14
        const val MONNAIES = "$€£%"

        /** Des formats qui ne servent qu'à un code postal : Pologne, Portugal, Brésil, Pays-Bas sans espace. */
        val CODE_COLLE = Regex("[0-9]{2}-[0-9]{3}|[1-9][0-9]{3}-[0-9]{3}|[0-9]{5}-[0-9]{3}|[1-9][0-9]{3}[A-Z]{2}")
        val CODE_A_CINQ = Regex("[0-9]{5}")
        val CODE_A_QUATRE = Regex("[1-9][0-9]{3}")
        val DEUX_CAPITALES = Regex("[A-Z]{2}")

        /** Le code néerlandais ne les emploie pas. */
        val LETTRES_INTERDITES = setOf("SA", "SD", "SS")
        val PAYS_DEVANT_CODE = Regex("^(D|DE|F|FR|CH|A|AT|B|BE|L|LU|I|E|NL|PL|P|PT)-(?=[0-9])")
        val CEP = Regex("[0-9]{5}-[0-9]{3}")
        val ZIP = Regex("[0-9]{5}(-[0-9]{4})?")
        val RANG = Regex("[0-9]{1,2}(er|e|eme|st|nd|rd|th|o|a|º|ª|°)?")
        val ETAGE_ET_PORTE = Regex("[0-9]{1,2}[ºª°]?[a-h]")
        val ARRONDISSEMENT = Regex("[0-9]{1,2}(er|e|eme)")
        val ETAGES = setOf("floor", "fl")
        val LOGEMENT_SEUL = Regex("[0-9]{1,4}[a-h]")

        /** Plié, d'un seul tenant. La seconde moitié n'emploie jamais c, i, k, m, o ni v : « 2pm » n'en est pas une. */
        val CODE_BRITANNIQUE = Regex("[a-z]{1,2}[0-9][a-z0-9]?[0-9](?!st|nd|rd|th)[abd-hjlnp-uw-z]{2}")
        val CODE_CANADIEN = Regex("[abceghj-nprstvxy][0-9][a-z][0-9][a-z][0-9]")
    }
}
