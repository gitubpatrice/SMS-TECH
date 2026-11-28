package com.filestech.sms.system.notifications

import java.text.Normalizer

/**
 * 2026-11-28 — **le code à usage unique d'un SMS**, pour le bouton « Copier » de sa notification.
 *
 * Principe : **un seul nombre possible, sinon rien.** Un bouton absent ne coûte rien (c'était le cas avant) ; un
 * bouton qui copie le MAUVAIS nombre — une fin de carte, un numéro de colis, un numéro court — trompe. Un code n'est
 * donc retenu que s'il est le seul candidat lié à un mot qui l'annonce :
 *
 * - **l'annonce** : « code », « mot de passe », « PIN », « OTP », « TAN » (en capitales : en espagnol, « tan » veut
 *   dire « si »), « Passwort », « Kennwort », « codice », « código », « clave », « contraseña »… Elle ne compte pas
 *   collée à « postal », « zip », « post » ou « area » (code postal, indicatif), ni suivie d'un taux (« TAN 6,95 % »,
 *   taux annuel en espagnol et en italien), ni suivie de près d'un code fait de lettres et de chiffres (« code
 *   NOEL20 », « Digicode : 4521B ») : le code est alors celui-là, que le bouton ne sait pas copier ;
 * - **le candidat** : 4 à 8 chiffres (« 482913 », « 482 913 », « 482-913 », « G-482913 »), isolé, dans la MÊME
 *   phrase que l'annonce et à 40 caractères au plus avant ou après elle. Écartés : un nombre collé à une lettre, à
 *   un chiffre ou à un groupe de chiffres voisin (carte, téléphone, IBAN), une date, une décimale, un montant, un
 *   pourcentage, une année après un mois (« 31 décembre 2026 », « 31 de diciembre de 2026 ») ou dans une plage
 *   (« 2025-2026 »), une fin de carte (« ****1234 », « carte se terminant par 1234 », « ending in 1234 »).
 *
 * Plusieurs candidats liés : rien. « Colis 12345678 : votre code de retrait est 4821 » n'a donc pas de bouton —
 * c'est le prix de ne jamais proposer 12345678 dans « code de retrait du colis 12345678 : 4821 ».
 *
 * Mesuré le 2026-11-28 sur un corpus de 213 messages construits dans les cinq langues par un audit adverse
 * (`src/test/resources/code-de-verification/`, cf. `CodeDeVerificationCorpusTest`).
 */
internal object CodeDeVerification {

    /** Le code, chiffres seuls (« 482 913 » → « 482913 »), ou `null`. */
    fun dans(texte: String): String? {
        // Un SMS de code tient en un ou deux segments. Au-delà, rien : la recherche compare chaque annonce à chaque
        // candidat, et un long MMS forgé (« code 1234 » mille fois) occuperait la pose des notifications.
        if (texte.isBlank() || texte.length > LONGUEUR_MAX_ANALYSEE) return null
        val plat = aplatir(texte)
        val annonces = annonces(plat, texte)
        if (annonces.isEmpty()) return null
        val candidats = candidats(plat)
        val nonCodes = nonCodesConnus(plat)
        // Chaque annonce qui a un candidat lié met en concurrence TOUS les candidats de sa phrase, à toute distance :
        // « code de confirmation pour l'opération n°12345678 est : 482913 » a deux nombres, donc pas de bouton,
        // même si le second est trop loin pour être lié.
        val enConcurrence = annonces
            .filter { a -> candidats.any { c -> lie(plat, texte, a, c, nonCodes) } }
            .flatMap { a -> candidats.filter { c -> dansLaPhrase(plat, texte, a, c) } }
            .map { plat.substring(it.debut, it.fin).filter { ch -> ch in '0'..'9' } }
            .distinct()
        return enConcurrence.singleOrNull()
    }

    /** [c] est dans la même phrase que [a], à toute distance. */
    private fun dansLaPhrase(plat: String, original: String, a: Plage, c: Plage): Boolean = when {
        c.debut >= a.fin -> !finDePhraseEntre(plat, original, a.fin, c.debut)
        c.fin <= a.debut -> !finDePhraseEntre(plat, original, c.fin, a.debut)
        else -> false
    }

    /** Une plage du texte : [debut, fin[. */
    private data class Plage(val debut: Int, val fin: Int)

    /**
     * Le candidat est dans la phrase de l'annonce, à [PORTEE] caractères au plus avant ou après elle, et moins de
     * [CHIFFRES_INTERCALES_MAX] chiffres de forme inconnue les séparent : dans « code : 48 29 13 pour la commande
     * 12345678 », le vrai code a une forme non reconnue, et 12345678 ne doit pas prendre sa place. Ne comptent pas
     * les chiffres d'un nombre reconnu comme autre chose ([nonCodes] : montant, année, fin de carte) ; « 3D Secure »,
     * « valable 10 min » passent.
     */
    private fun lie(plat: String, original: String, a: Plage, c: Plage, nonCodes: List<Plage>): Boolean {
        val (de, a2) = when {
            c.debut >= a.fin -> a.fin to c.debut
            c.fin <= a.debut -> c.fin to a.debut
            else -> return false
        }
        val intercales = (de until a2).count { i ->
            plat[i] in '0'..'9' && nonCodes.none { i in it.debut until it.fin }
        }
        return a2 - de <= PORTEE && !finDePhraseEntre(plat, original, de, a2) && intercales < CHIFFRES_INTERCALES_MAX
    }

    /**
     * Une fin de phrase entre [de] et [a] : « . », « ! » ou « ? », un blanc, puis une MAJUSCULE (ou la fin du
     * texte). « nov. 2026 », « Dr. Martin » ne coupent donc pas ; « … votre code. Appelez le 3900 » coupe.
     */
    private fun finDePhraseEntre(plat: String, original: String, de: Int, a: Int): Boolean =
        (maxOf(0, de) until minOf(a, plat.length)).any { finDePhrase(plat, original, it) }

    private fun finDePhrase(plat: String, original: String, i: Int): Boolean {
        if (plat[i] != '.' && plat[i] != '!' && plat[i] != '?') return false
        var k = i + 1
        if (k >= plat.length) return true
        if (!plat[k].isWhitespace()) return false
        while (k < plat.length && plat[k].isWhitespace()) k++
        return k >= original.length || original[k].isUpperCase()
    }

    /** Minuscules sans accents, MÊME LONGUEUR que le texte : les positions restent celles de l'original. */
    private fun aplatir(texte: String): String = buildString(texte.length) {
        for (c in texte) {
            val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
            append(base.lowercaseChar())
        }
    }

    /** Les mots qui annoncent un code (cf. la classe pour ceux qui ne comptent pas). */
    private fun annonces(plat: String, original: String): List<Plage> {
        val trouvees = MOTS.findAll(plat).map { Plage(it.range.first, it.range.last + 1) } +
            TAN.findAll(original).map { Plage(it.range.first, it.range.last + 1) }
        return trouvees.filterNot { a ->
            val gauche = plat.substring(maxOf(0, a.debut - FENETRE_POSTAL_AVANT), a.debut)
            val droite = plat.substring(a.fin, minOf(plat.length, a.fin + FENETRE_POSTAL_APRES))
            POSTAL_AVANT.containsMatchIn(gauche) || POSTAL_APRES.containsMatchIn(droite) ||
                TAUX.containsMatchIn(plat.substring(a.fin, minOf(plat.length, a.fin + FENETRE_TAUX))) ||
                codeAlphanumeriqueVoisin(plat, original, a, apres = true) ||
                codeAlphanumeriqueVoisin(plat, original, a, apres = false)
        }.toList()
    }

    /**
     * Le premier mot qui porte un chiffre et compte au moins 4 caractères, dans la phrase et à
     * [PORTEE_ALPHANUMERIQUE] caractères au plus de l'annonce, du côté [apres] ou de l'autre, mêle-t-il lettres et
     * chiffres ? Alors le code annoncé est celui-là, que le bouton ne sait pas copier : après (« code NOEL20 »,
     * « Digicode : 4521B », « password: hotel2024 ») ou avant (« A4821 est votre code de retrait, colis 12345678 »).
     */
    private fun codeAlphanumeriqueVoisin(plat: String, original: String, a: Plage, apres: Boolean): Boolean {
        val pas = if (apres) 1 else -1
        var k = if (apres) a.fin else a.debut - 1
        var parcourus = 0
        while (k in plat.indices && parcourus < PORTEE + PORTEE_ALPHANUMERIQUE) {
            if (finDePhrase(plat, original, k)) return false
            if (!plat[k].isLetterOrDigit()) {
                k += pas
                parcourus++
                continue
            }
            var bout = k
            while (bout + pas in plat.indices && plat[bout + pas].isLetterOrDigit()) bout += pas
            val mot = plat.substring(minOf(k, bout), maxOf(k, bout) + 1)
            if (mot.length >= LONGUEUR_MIN && mot.any(Char::isDigit)) {
                val ecart = if (apres) k - a.fin else a.debut - (k + 1)
                return mot.any(Char::isLetter) && ecart <= PORTEE_ALPHANUMERIQUE
            }
            parcourus += mot.length
            k = bout + pas
        }
        return false
    }

    /** Les suites de 4 à 8 chiffres qui peuvent être un code. */
    private fun candidats(plat: String): List<Plage> = CANDIDAT.findAll(plat)
        .map { Plage(it.range.first, it.range.last + 1) }
        .filter { estUnCode(plat, it) }
        .toList()

    /** Les nombres reconnus comme autre chose qu'un code : montant, année, fin de carte (cf. [lie]). */
    private fun nonCodesConnus(plat: String): List<Plage> = CANDIDAT.findAll(plat)
        .map { Plage(it.range.first, it.range.last + 1) }
        .filter {
            estUnMontant(plat, it) || estUneAnneeDatee(plat, it) || estUnePlageDAnnees(plat, it) ||
                estUneFinDeCarte(plat, it)
        }
        .toList()

    private fun estUnCode(plat: String, p: Plage): Boolean =
        estIsole(plat, p) &&
            !estDateOuDecimale(plat, p) &&
            // Un groupe de chiffres voisin, à un espace ou un tiret près : carte, téléphone, IBAN.
            !groupeVoisin(plat, p.debut - 1, -1) && !groupeVoisin(plat, p.fin, +1) &&
            !estUnMontant(plat, p) &&
            !estUneAnneeDatee(plat, p) &&
            !estUnePlageDAnnees(plat, p) &&
            !estUneFinDeCarte(plat, p)

    /**
     * Ni lettre ni chiffre collés au nombre (« A7K9 », un nombre plus long), ni la suite d'un identifiant à tirets
     * (« FR-2026-ABCD »). Le préfixe de « G-482913 », « FB-48291 » (Google, Facebook), AVANT le nombre, est permis.
     */
    private fun estIsole(plat: String, p: Plage): Boolean {
        val suiteDIdentifiant = plat.getOrNull(p.fin) == '-' && plat.getOrNull(p.fin + 1)?.isLetterOrDigit() == true
        return plat.getOrNull(p.debut - 1)?.isLetterOrDigit() != true &&
            plat.getOrNull(p.fin)?.isLetterOrDigit() != true && !suiteDIdentifiant
    }

    /** Date, chemin, décimale : « 27/03/2024 », « 27.03.2024 », « 1500,00 ». */
    private fun estDateOuDecimale(plat: String, p: Plage): Boolean {
        val avant = plat.getOrNull(p.debut - 1)
        val apres = plat.getOrNull(p.fin)
        val decimaleAvant = (avant == '.' || avant == ',') && plat.getOrNull(p.debut - 2)?.isDigit() == true
        val decimaleApres = (apres == '.' || apres == ',') && plat.getOrNull(p.fin + 1)?.isDigit() == true
        return avant == '/' || apres == '/' || decimaleAvant || decimaleApres
    }

    /** Un séparateur (espace, insécable, tiret) suivi d'un chiffre, dans la direction [pas]. */
    private fun groupeVoisin(plat: String, depuis: Int, pas: Int): Boolean {
        val separateur = plat.getOrNull(depuis) ?: return false
        if (separateur !in SEPARATEURS) return false
        return plat.getOrNull(depuis + pas)?.isDigit() == true
    }

    /** Une monnaie ou un pourcentage juste avant ou juste après : « 1500 € », « EUR 2500 », « 15 % ». */
    private fun estUnMontant(plat: String, p: Plage): Boolean =
        MONNAIE_AVANT.containsMatchIn(plat.substring(maxOf(0, p.debut - CONTEXTE), p.debut)) ||
            MONNAIE_APRES.containsMatchIn(plat.substring(p.fin, minOf(plat.length, p.fin + CONTEXTE)))

    private fun estUneAnneeDatee(plat: String, p: Plage): Boolean =
        estUneAnnee(plat.substring(p.debut, p.fin)) &&
            MOIS.containsMatchIn(plat.substring(maxOf(0, p.debut - CONTEXTE_MOIS), p.debut))

    /** « 2025-2026 », « 2025–2026 » : deux années croissantes jointes par un tiret. */
    private fun estUnePlageDAnnees(plat: String, p: Plage): Boolean {
        val nombre = plat.substring(p.debut, p.fin)
        if (nombre.length == LONGUEUR_PLAGE && nombre[LONGUEUR_ANNEE] in TIRETS) {
            val (debut, fin) = nombre.substring(0, LONGUEUR_ANNEE) to nombre.substring(LONGUEUR_ANNEE + 1)
            return estUneAnnee(debut) && estUneAnnee(fin) && fin.toInt() >= debut.toInt()
        }
        if (!estUneAnnee(nombre)) return false
        val suivante = plat.getOrNull(p.fin)?.takeIf { it in TIRETS }
            ?.let { plat.substring(p.fin + 1, minOf(plat.length, p.fin + 1 + LONGUEUR_ANNEE)) }
        val precedente = plat.getOrNull(p.debut - 1)?.takeIf { it in TIRETS }
            ?.let { plat.substring(maxOf(0, p.debut - 1 - LONGUEUR_ANNEE), p.debut - 1) }
        return suivante?.let(::estUneAnnee) == true || precedente?.let(::estUneAnnee) == true
    }

    private fun estUneAnnee(s: String): Boolean =
        s.length == LONGUEUR_ANNEE && s.all(Char::isDigit) && s.toInt() in ANNEES

    /**
     * Une fin de carte, sur 4 chiffres seulement : un masque collé (« ****1234 », « ...1234 », « xx1234 »,
     * « 4970 **** »), ou une formule de fin (« se terminant par », « ending in », « Endnummer », « termina con »…).
     * La paire « *4829* » (gras d'une messagerie) n'est pas un masque.
     */
    private fun estUneFinDeCarte(plat: String, p: Plage): Boolean {
        if (p.fin - p.debut != LONGUEUR_ANNEE) return false
        val gauche = plat.substring(maxOf(0, p.debut - FENETRE_CARTE), p.debut)
        val droite = plat.substring(p.fin, minOf(plat.length, p.fin + FENETRE_MASQUE_APRES))
        val gras = plat.getOrNull(p.debut - 1) == '*' && plat.getOrNull(p.fin) == '*'
        val masque = !gras && (MASQUE_AVANT.containsMatchIn(gauche) || MASQUE_APRES.containsMatchIn(droite))
        return masque || FIN_DE_CARTE.containsMatchIn(gauche)
    }

    /** Au plus ce nombre de caractères entre l'annonce et le code, dans un sens ou dans l'autre. */
    private const val PORTEE = 40

    /** À partir de ce nombre de chiffres entre l'annonce et le candidat, le candidat n'est plus lié. */
    private const val CHIFFRES_INTERCALES_MAX = 3

    /** Au-delà de cette longueur, le texte n'est pas analysé (un SMS de code tient en un ou deux segments). */
    private const val LONGUEUR_MAX_ANALYSEE = 480

    /** Un code alphanumérique annule l'annonce s'il commence à moins de ce nombre de caractères après elle. */
    private const val PORTEE_ALPHANUMERIQUE = 20
    private const val LONGUEUR_MIN = 4
    private const val LONGUEUR_ANNEE = 4
    private const val LONGUEUR_PLAGE = 9

    /** Fenêtres lues autour d'un nombre pour y chercher une monnaie, un mois, une formule de fin de carte. */
    private const val CONTEXTE = 15
    private const val CONTEXTE_MOIS = 20
    private const val FENETRE_CARTE = 30
    private const val FENETRE_MASQUE_APRES = 3

    /** Fenêtres lues autour d'une annonce pour « postal » et pour un taux. */
    private const val FENETRE_POSTAL_AVANT = 8
    private const val FENETRE_POSTAL_APRES = 9
    private const val FENETRE_TAUX = 14

    private val ANNEES = 1900..2099
    private val TIRETS = setOf('-', '\u2013')

    /** Les blancs écrits en clair : `\s` n'a pas le même sens sur la JVM des tests et dans l'ICU du téléphone. */
    private const val BLANC = "[ \\t\\n\\r\\u00a0\\u202f]"
    private val SEPARATEURS = setOf(' ', '-', '\u00a0', '\u202f')

    private val MOTS = Regex(
        listOf(
            // « code » finit le mot (« Bestätigungscode », « Digicode », « codes ») : pas « décodeur », « codex », ni
            // les verbes « decode », « encode ».
            "(?<!de|en)codes?(?![a-z])", "codice", "codigo", "clave", "contrasena", "passcode", "password", "passwort",
            "kennwort", "mot de passe", "\\bpin\\b", "\\botp\\b", "\\bmtan\\b", "\\bsmstan\\b", "\\bmobiletan\\b",
        ).joinToString("|"),
    )
    private val TAN = Regex("\\b(?:TAN|mTAN|smsTAN|mobileTAN)\\b")

    /** Code postal, indicatif (« area code »), code guichet britannique (« sort code »). */
    private val POSTAL_AVANT = Regex("(?:postal|zip|post|area|sort)[ \\-]?$")
    private val POSTAL_APRES = Regex("^[ \\-]?(?:postal|postale)")
    private val TAUX = Regex("^$BLANC*(?:[a-z]+$BLANC+)?[0-9]+(?:[,.][0-9]+)?$BLANC*%")

    /** 4 à 8 chiffres d'un bloc, ou deux groupes de 3 ou de 4 séparés d'un espace, d'une insécable ou d'un tiret. */
    private val CANDIDAT = Regex(
        "[0-9]{3}[ \\-\u00a0\u202f][0-9]{3}(?![0-9])|[0-9]{4}[ \\-\u2013\u00a0\u202f][0-9]{4}(?![0-9])|[0-9]{4,8}",
    )

    private val MONNAIE_AVANT = Regex("[€$£]$BLANC*$|\\b(?:eur|usd|chf)$BLANC*$")
    private val MONNAIE_APRES = Regex("^$BLANC*(?:[€$£%]|eur\\b|euros?\\b|usd\\b|chf\\b|dollars?\\b)")

    private val MOIS = Regex(
        listOf(
            "janv", "jan", "fev", "feb", "mars", "mar", "maerz", "avr", "apr", "abr", "mai", "may", "mag", "juin",
            "jun", "giu", "juil", "jul", "lug", "aout", "aug", "ago", "sept", "sep", "set", "oct", "okt", "ott",
            "nov", "dec", "dez", "dic", "ene", "gen",
        ).joinToString(
            "|",
            prefix = "\\b(?:",
            postfix = ")[a-z]*\\.?$BLANC*(?:del?$BLANC+)?(?:[0-9]{1,2}(?:st|nd|rd|th)?,?$BLANC*)?$",
        ),
    )

    private val FIN_DE_CARTE = Regex(
        "(?:ending(?: in)?|ends in|terminant par|finissant par|terminee par|endnummer|endziffern?|" +
            "endet (?:mit|auf)|endend (?:mit|auf)|endung|termina(?:nte)? (?:con|in|per)|terminata (?:con|in|per)|" +
            "terminada en|acabada en|termina en)$BLANC*:?$BLANC*$",
    )
    private val MASQUE_AVANT = Regex("(?:[*•·]|\\.\\.|xx)$BLANC?$")
    private val MASQUE_APRES = Regex("^$BLANC?(?:[*•·]|xx)")
}
