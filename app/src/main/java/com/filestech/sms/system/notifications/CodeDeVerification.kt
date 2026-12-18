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
 *   dire « si »), « Passwort », « Kennwort », « codice », « código », « clave », « contraseña », le polonais « kod »
 *   qualifié ou gouverné (« kod weryfikacyjny », « Twój kod », « użyj kodu », cf. [KOD])… Elle ne compte pas
 *   collée à « postal », « zip », « post » ou « area » (code postal, indicatif), ni suivie d'un taux (« TAN 6,95 % »,
 *   taux annuel en espagnol et en italien), ni suivie de près d'un code fait de lettres et de chiffres (« code
 *   NOEL20 », « Digicode : 4521B ») : le code est alors celui-là, que le bouton ne sait pas copier ;
 * - **les annonces faibles** « senha », « token », « wachtwoord », « hasło », et « kod » seul : ces mots disent
 *   surtout autre chose (un mot de passe changé ou bloqué, le Wi-Fi, un ticket de file d'attente, « a token of
 *   appreciation », la préposition « kod », « chez », en croate et en serbe). Ils ne lient que le nombre qui les SUIT
 *   dans une forme serrée (« senha: 482913 », « senha de acesso é 4829 », « wachtwoord is 482913 », « token
 *   482913 », « kod: 482913 ») ;
 * - **le candidat** : 4 à 8 chiffres (« 482913 », « 482 913 », « 482-913 », « G-482913 »), isolé, dans la MÊME
 *   phrase que l'annonce et à 40 caractères au plus avant ou après elle. Écartés : un nombre collé à une lettre, à
 *   un chiffre ou à un groupe de chiffres voisin (carte, téléphone, IBAN), une date, une décimale, un montant, un
 *   pourcentage, une année après un mois (« 31 décembre 2026 », « 31 de diciembre de 2026 ») ou dans une plage
 *   (« 2025-2026 »), une fin de carte (« ****1234 », « carte se terminant par 1234 », « ending in 1234 »), un
 *   numéro à appeler (« appelez le 3900 », « ligue para 4004-0001 »).
 *
 * Plusieurs candidats liés : rien. « Colis 12345678 : votre code de retrait est 4821 » n'a donc pas de bouton —
 * c'est le prix de ne jamais proposer 12345678 dans « code de retrait du colis 12345678 : 4821 ».
 *
 * Mesuré le 2026-11-28 sur un corpus de 213 messages construits dans les cinq langues par un audit adverse, porté le
 * 2026-12-02 à 364 avec le portugais du Brésil et le néerlandais (`src/test/resources/code-de-verification/`, cf.
 * `CodeDeVerificationCorpusTest`).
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
        val nombres = CANDIDAT.findAll(plat).map { Plage(it.range.first, it.range.last + 1) }.toList()
        // Les suites de 4 à 8 chiffres qui peuvent être un code, et celles reconnues comme autre chose (cf. [lie]).
        val candidats = nombres.filter { estUnCode(plat, it) }
        val nonCodes = nombres.filter { estAutreChose(plat, it) }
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

    /** Une plage du texte : [debut, fin[ ; [faible] pour une annonce faible (cf. [lie]). */
    private data class Plage(val debut: Int, val fin: Int, val faible: Boolean = false)

    /**
     * Le candidat est dans la phrase de l'annonce, à [PORTEE] caractères au plus avant ou après elle, et moins de
     * [CHIFFRES_INTERCALES_MAX] chiffres de forme inconnue les séparent : dans « code : 48 29 13 pour la commande
     * 12345678 », le vrai code a une forme non reconnue, et 12345678 ne doit pas prendre sa place. Ne comptent pas
     * les chiffres d'un nombre reconnu comme autre chose ([nonCodes], cf. [estAutreChose]) ; « 3D Secure »,
     * « valable 10 min » passent.
     *
     * Une annonce faible ne lie que le nombre qui la suit en [LIEN_SERRE], et jamais un nombre en deux groupes de
     * quatre, la forme d'un téléphone (« desbloqueio de senha: 4002 0022 », « wachtwoord: 0900-0024 »). « token »
     * veut au moins [CHIFFRES_TOKEN] chiffres, ceux des tokens bancaires : « Token no: 1047 » est un ticket de file,
     * « Token amount: 25000 » un acompte. « hasło » aussi, comme les codes des banques polonaises (6 à 8) : « Hasło
     * akcji to 1000 nagród! » est un slogan. Une senha peut n'en avoir que quatre.
     */
    private fun lie(plat: String, original: String, a: Plage, c: Plage, nonCodes: List<Plage>): Boolean {
        if (a.faible) {
            val mot = plat.substring(a.debut, a.fin)
            val nombre = plat.substring(c.debut, c.fin)
            val haslo = HASLO.matches(mot)
            val chiffresMin = if (mot == "token" || haslo) CHIFFRES_TOKEN else LONGUEUR_MIN
            val lien = if (haslo || mot == "kod") LIEN_SERRE_POLONAIS else LIEN_SERRE
            return c.debut >= a.fin && c.debut - a.fin <= PORTEE &&
                lien.matches(plat.substring(a.fin, c.debut)) &&
                !EN_DEUX_GROUPES_DE_QUATRE.matches(nombre) && nombre.count(Char::isDigit) >= chiffresMin
        }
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
        val trouvees = MOTS.findAll(plat).map {
            Plage(it.range.first, it.range.last + 1, faible = ANNONCE_FAIBLE.matches(it.value))
        } + KOD.findAll(plat).mapNotNull { m ->
            // « kod » : fort qualifié ou gouverné, faible seul, rien décliné (cf. [KOD]).
            val fort = KOD_GOUVERNE.containsMatchIn(plat.substring(0, m.range.first)) ||
                KOD_QUALIFIE.containsMatchIn(plat.substring(m.range.last + 1))
            when {
                fort -> Plage(m.range.first, m.range.last + 1)
                m.value == "kod" -> Plage(m.range.first, m.range.last + 1, faible = true)
                else -> null
            }
        } + TAN.findAll(original).map { Plage(it.range.first, it.range.last + 1) }
        return trouvees.filterNot { a ->
            val gauche = plat.substring(maxOf(0, a.debut - FENETRE_POSTAL_AVANT), a.debut)
            val droite = plat.substring(a.fin, minOf(plat.length, a.fin + FENETRE_POSTAL_APRES))
            POSTAL_AVANT.containsMatchIn(gauche) || POSTAL_APRES.containsMatchIn(droite) ||
                PROMO_AVANT.containsMatchIn(plat.substring(maxOf(0, a.debut - FENETRE_PROMO), a.debut)) ||
                PROMO_APRES.containsMatchIn(plat.substring(a.fin, minOf(plat.length, a.fin + FENETRE_PROMO))) ||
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

    private fun estUnCode(plat: String, p: Plage): Boolean =
        estIsole(plat, p) &&
            !estDateOuDecimale(plat, p) &&
            // Un groupe de chiffres voisin, à un espace ou un tiret près : carte, téléphone, IBAN.
            !groupeVoisin(plat, p.debut - 1, -1) && !groupeVoisin(plat, p.fin, +1) &&
            !estAutreChose(plat, p) &&
            !estUnNumeroAAppeler(plat, p)

    /**
     * Un nombre reconnu comme autre chose qu'un code, dont les chiffres ne séparent pas une annonce de son code (cf.
     * [lie]) : montant, année, fin de carte. Pas un numéro à appeler : « Code d'entrée : composez 4821, chambre
     * 1205 » rendrait 1205.
     */
    private fun estAutreChose(plat: String, p: Plage): Boolean =
        estUnMontant(plat, p) || estUneAnneeDatee(plat, p) || estUnePlageDAnnees(plat, p) ||
            estUneFinDeCarte(plat, p)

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

    /** Une année après un mois (« 31 décembre 2026 »), ou suivie de son nom en polonais (« 2026 rok », « 2026 r. »). */
    private fun estUneAnneeDatee(plat: String, p: Plage): Boolean =
        estUneAnnee(plat.substring(p.debut, p.fin)) && (
            MOIS.containsMatchIn(plat.substring(maxOf(0, p.debut - CONTEXTE_MOIS), p.debut)) ||
                ANNEE_NOMMEE_APRES.containsMatchIn(plat.substring(p.fin, minOf(plat.length, p.fin + CONTEXTE)))
            )

    /** 2026-12-12 — le polonais nomme l'année APRÈS elle : « na 2026 rok », « w 2026 roku », « do 2026 r. ». */
    private val ANNEE_NOMMEE_APRES = Regex("^$BLANC*(?:r\\.|rok\\b|roku\\b)")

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

    /**
     * Un numéro à appeler : un verbe d'appel juste avant, à un pronom ou une préposition près (« appelez le 3900 »,
     * « call me at », « ligue para 4004-0001 », « bel mij op 0900-1234 »), ou un indicatif entre parenthèses, la forme
     * brésilienne (« (11) 3003-4070 »). Des verbes seulement, suivis directement de leur numéro : « sur votre
     * téléphone : 482913 », « Passcode for the call: 482913 », « naast de bel: 4829 » annoncent bien un code.
     * « composer » veut l'article du téléphone (« composez le 3900 ») : « Code portail à composer : 4821 »,
     * « composez 4821 » sont des digicodes.
     */
    private fun estUnNumeroAAppeler(plat: String, p: Plage): Boolean =
        plat.substring(maxOf(0, p.debut - FENETRE_APPEL), p.debut).let {
            APPEL.containsMatchIn(it) || INDICATIF.containsMatchIn(it)
        }

    /** Au plus ce nombre de caractères entre l'annonce et le code, dans un sens ou dans l'autre. */
    private const val PORTEE = 40

    /** À partir de ce nombre de chiffres entre l'annonce et le candidat, le candidat n'est plus lié. */
    private const val CHIFFRES_INTERCALES_MAX = 3

    /** Les chiffres d'un token bancaire, au moins (cf. [lie]). */
    private const val CHIFFRES_TOKEN = 6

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
    private const val FENETRE_APPEL = 25

    /** Fenêtres lues autour d'une annonce pour « postal » et pour un taux. */
    private const val FENETRE_POSTAL_AVANT = 8
    private const val FENETRE_POSTAL_APRES = 9
    private const val FENETRE_TAUX = 14

    private val ANNEES = 1900..2099
    private val TIRETS = setOf('-', '\u2013')

    /** Les blancs écrits en clair : `\s` n'a pas le même sens sur la JVM des tests et dans l'ICU du téléphone. */
    private const val BLANC = "[ \\t\\n\\r\\u00a0\\u202f]"
    private val SEPARATEURS = setOf(' ', '-', '\u00a0', '\u202f')

    /**
     * 2026-12-02 — portugais du Brésil, néerlandais, et l'anglais « token » des banques brésiliennes (cf. [lie]).
     * « senha » seule (ni « resenha », un avis, ni « desenha », ni « senhas ») ; « token » au singulier (« 1000
     * tokens » est une récompense) ; « wachtwoord » en fin de mot (« wifi-wachtwoord », « toegangswachtwoord »), pas
     * en tête (« wachtwoordhulp », « wachtwoordherstel »). Pas « chave » : la clé Pix est un téléphone, un CPF, une
     * adresse.
     */
    // 2026-12-12 — polonais : « hasło » (le mot de passe, et l'ancien nom du code SMS des banques : « Hasło 3D Secure:
    // 482913 ») est faible comme « wachtwoord » : il dit aussi le mot de passe changé, le Wi-Fi, le slogan. Le `ł` n'a
    // pas de forme décomposée ([aplatir] le garde), et beaucoup l'écrivent `l`.
    private val MOTS_FAIBLES = listOf(
        "\\bsenha\\b",
        "\\btoken\\b",
        "wachtwoord(?![a-z])",
        "(?<![a-z])has[lł]o(?![a-zł])",
    )
    private val ANNONCE_FAIBLE = Regex(MOTS_FAIBLES.joinToString("|"))
    private val HASLO = Regex("has[lł]o")
    private val MOTS = Regex(
        (
            listOf(
                // « code » finit le mot (« Bestätigungscode », « Digicode », « codes ») : pas « décodeur », « codex »,
                // ni les verbes « decode », « encode ».
                "(?<!de|en)codes?(?![a-z])", "codice", "codigo", "clave", "contrasena", "passcode", "password",
                "passwort", "kennwort", "mot de passe", "\\bpin\\b", "\\botp\\b", "\\bmtan\\b", "\\bsmstan\\b",
                "\\bmobiletan\\b",
            ) + MOTS_FAIBLES
            ).joinToString("|"),
    )

    /**
     * 2026-12-12 — le polonais « kod », décliné (« kodu », « kodem », « kodzie », « kody », « kodów »), en mot entier :
     * ni « szkoda » (dommage), ni « Skoda », ni « kodeks », ni « dekoder ».
     *
     * Audit adverse du jour : « kod » est aussi la préposition « chez », « lors de » du croate, du serbe et du bosnien
     * (« Vaša narudžba 48291 čeka vas kod nas », « Kod uplate navedite poziv na broj 48291374 »), et le mot « code » du
     * tchèque, du slovaque, du hongrois, du suédois et, décliné (« Sipariş kodu 48291374 »), du turc, où il nomme aussi
     * une commande ou un abonné. Annonce FORTE seulement ([annonces]) :
     *  - qualifiée par un mot polonais qui ne dit qu'un code ([KOD_QUALIFIE] : « kod weryfikacyjny », « kod SMS »,
     *    « kod do domofonu ») ;
     *  - ou gouvernée par le mot qui la précède ([KOD_GOUVERNE] : « Twój kod », « ten kod », « wpisz kod », « użyj
     *    kodu », « za pomocą kodu ») ;
     *  - sinon « kod » seul est FAIBLE, comme « hasło » (« Kod: 482913 ») ; ses formes déclinées (« kodu », « kodem »…)
     *    ne comptent pas.
     * Perdu, en connaissance de cause : « Kod, którym potwierdzisz operację: 482913 », « Potwierdź operację kodem
     * 482913 », et les codes des langues voisines écrits « kod je 482913 ».
     */
    private val KOD = Regex("(?<![a-z])kod(?:u|em|zie|y|ow)?(?![a-z])")

    /** Le mot qui gouverne « kod » juste avant lui, sans accents ([aplatir]) : « Twój kod », « użyj kodu ». */
    private val KOD_GOUVERNE = Regex(
        "(?<![a-zł])(?:twoj|twojego|twoim|ten|tego|tym|nowy|nowego|jednorazowy|jednorazowego|wpisz|podaj|uzyj|" +
            "wprowadz|potwierdz|pomoca)$BLANC+$",
    )

    /**
     * Le mot polonais qui qualifie « kod » juste après lui, ou après « do », et ne dit qu'un code : « kod
     * weryfikacyjny », « kod SMS », « kod do autoryzacji », « kod do bramy ». Écrits à la polonaise (`operacj`,
     * `transakcj`) : le croate « kod operacije », « kod transakcije » (« lors de ») ne s'y lit pas.
     */
    private val KOD_QUALIFIE = Regex(
        "^$BLANC+(?:do$BLANC+)?(?:weryfikac|autoryzac|aktywac|jednorazow|potwierdz|dostep|logowani|odbior|resetu|" +
            "domofon|bram|furtk|szafk|operacj|przelew|p[lł]atno|transakcj|(?:sms|blik|pin|puk|3d)(?![a-z]))",
    )

    /**
     * Ce qui peut séparer une annonce faible du nombre qui la suit : rien qu'un deux-points (« senha: »), ou au plus
     * deux mots, puis le verbe « être » (« senha de acesso é », « wachtwoord is ») ou un deux-points (« token de
     * segurança: »). Ni chiffre, ni autre ponctuation : « senha, dúvidas 4004 4828 » ne lie pas le téléphone.
     */
    private val LIEN_SERRE = Regex("(?:$BLANC|-)*(?:$AVANT_LE_VERBE(?:e|is)$APRES_LE_VERBE|$SANS_VERBE)(?:$BLANC|-)*")

    /**
     * Le même lien pour les annonces polonaises, « hasło » et « kod » seul, dont le verbe est « to » ou « jest »
     * (« hasło jednorazowe to ») : partagé, « to » liait aussi l'anglais « Token sent to 48291374 » (audit du
     * 2026-12-12).
     */
    private val LIEN_SERRE_POLONAIS =
        Regex("(?:$BLANC|-)*(?:$AVANT_LE_VERBE(?:to|jest)$APRES_LE_VERBE|$SANS_VERBE)(?:$BLANC|-)*")

    /**
     * Un mot de [LIEN_SERRE] : des lettres, et peut-être des chiffres, mais au moins une lettre. « Hasło 3D Secure:
     * 48291374 », le SMS de paiement des banques polonaises, garde son code (2026-12-12) ; un NOMBRE seul coupe
     * toujours le lien (« senha de 6 dígitos é 482913 » reste sans bouton).
     */
    private const val MOT_DU_LIEN = "[0-9]*\\p{L}[\\p{L}0-9]*"

    /** Les morceaux de [LIEN_SERRE] : au plus deux mots avant le verbe ; ou au plus deux mots et un deux-points. */
    private const val AVANT_LE_VERBE = "(?:$MOT_DU_LIEN(?:$BLANC|-)+){0,2}"
    private const val APRES_LE_VERBE = "(?:$BLANC|-)*:?"
    private const val SANS_VERBE = "(?:$MOT_DU_LIEN(?:$BLANC|-)+)?$MOT_DU_LIEN(?:$BLANC|-)*:|:?"

    /** « 4002 0022 », « 0900-0024 » : la forme d'un téléphone, jamais liée à une annonce faible (cf. [lie]). */
    private val EN_DEUX_GROUPES_DE_QUATRE = Regex("[0-9]{4}[^0-9][0-9]{4}")
    private val TAN = Regex("\\b(?:TAN|mTAN|smsTAN|mobileTAN)\\b")

    /**
     * Code postal, indicatif (« area code »), code guichet britannique (« sort code »). En polonais, que le génitif
     * suit sans préposition : le code postal (« kod pocztowy ») et les IDENTIFIANTS — client, produit, marchandise,
     * code-barres, commande, erreur (« kod błędu 4012 ») —, que l'italien « codice cliente » laisse passer (F83).
     */
    private val POSTAL_AVANT = Regex("(?:postal|zip|post|area|sort)[ \\-]?$")
    private val POSTAL_APRES =
        Regex("^[ \\-]?(?:postal|postale|pocztow|klienta|produktu|towaru|kreskow|zamowien|b[lł]edu)")
    private val TAUX = Regex("^$BLANC*(?:[a-z]+$BLANC+)?[0-9]+(?:[,.][0-9]+)?$BLANC*%")

    /**
     * 2026-12-18 (relecture Claude de la 1.35.0) — **un code promo n'est pas un code de vérification**, et le nombre
     * voisin est d'ordinaire une commande : « Pour la commande 48291374, utilisez le code promo HIVER », « Do
     * zamówienia 48291374 użyj kodu rabatowego ZIMA » proposaient 48291374. L'annonce est écartée quand le mot qui
     * la qualifie dit une promotion, juste avant elle (« promo code », « discount code », « Rabattcode »,
     * « Aktionscode », « kortingscode », « actiecode ») ou juste après (« code promo », « code de réduction »,
     * « codice sconto », « código de descuento », « código promocional », « kod rabatowy », « kod promocyjny »,
     * « kod zniżkowy »). En début de mot avant : « transactiecode », « Transaktionscode » annoncent un vrai code.
     */
    private val PROMO_AVANT = Regex(
        "(?<![a-z])(?:promo|promotional|discount|coupon|voucher|rabatt|gutschein|aktions|kortings?|actie)$BLANC?-?$",
    )
    private val PROMO_APRES = Regex("^$BLANC*(?:promo|(?:de$BLANC+)?(?:reduc|descuent|descont)|sconto|rabat|znizk)")
    private const val FENETRE_PROMO = 14

    /** 4 à 8 chiffres d'un bloc, ou deux groupes de 3 ou de 4 séparés d'un espace, d'une insécable ou d'un tiret. */
    private val CANDIDAT = Regex(
        "[0-9]{3}[ \\-\u00a0\u202f][0-9]{3}(?![0-9])|[0-9]{4}[ \\-\u2013\u00a0\u202f][0-9]{4}(?![0-9])|[0-9]{4,8}",
    )

    /**
     * « R$ » est couvert par « $ » ; le réal s'écrit aussi en toutes lettres (« 1500 reais »), le złoty en abrégé
     * (« 1500 zł », « 1500 zl ») ou en toutes lettres (« złotych »), et « PLN ». Depuis l'audit du 2026-12-12, les
     * couronnes et le forint des pays voisins (« nad 1500 Kč », « 1500 Ft », « över 1500 kr ») et la livre turque
     * (« 1500 TL ») : « Your code is valid on orders over 1500 kr » copiait 1500.
     */
    private val MONNAIE_AVANT = Regex("[€$£]$BLANC*$|\\b(?:eur|usd|chf|brl|pln)$BLANC*$")
    private val MONNAIE_APRES = Regex(
        "^$BLANC*(?:[€$£%]|eur\\b|euros?\\b|usd\\b|chf\\b|brl\\b|reais\\b|dollars?\\b|pln\\b|z[lł](?:ot\\p{L}*)?(?![a-z])|" +
            "(?:kc|czk|ft|huf|kr|sek|nok|dkk|tl)\\b)",
    )

    private val MOIS = Regex(
        listOf(
            "janv", "jan", "fev", "feb", "mars", "mar", "maerz", "avr", "apr", "abr", "mai", "may", "mag", "juin",
            "jun", "giu", "juil", "jul", "lug", "aout", "aug", "ago", "sept", "sep", "set", "oct", "okt", "ott",
            "nov", "dec", "dez", "dic", "ene", "gen",
            // Portugais (« outubro ») et néerlandais (« maart », « mrt », « mei »).
            "out", "maart", "mrt", "mei",
            // Polonais, sans accents (« 12 grudnia 2026 », « października » → « pazdziernika ») ; « mar » et « lis »
            // étaient déjà là ou s'y ajoutent. « sie » est aussi « się » : un code égal à une année juste après lui
            // perd son bouton, le côté sans danger.
            "sty", "lut", "kwi", "maj", "cze", "lip", "sie", "wrz", "paz", "lis", "gru",
        ).joinToString(
            "|",
            prefix = "\\b(?:",
            postfix = ")[a-z]*\\.?$BLANC*(?:del?$BLANC+)?(?:[0-9]{1,2}(?:st|nd|rd|th)?,?$BLANC*)?$",
        ),
    )

    private val FIN_DE_CARTE = Regex(
        "(?:ending(?: in)?|ends in|terminant par|finissant par|terminee par|endnummer|endziffern?|" +
            "endet (?:mit|auf)|endend (?:mit|auf)|endung|termina(?:nte)? (?:con|in|per)|terminata (?:con|in|per)|" +
            "terminada en|acabada en|termina en|" +
            // Portugais (« cartão final 1234 », « terminado em ») et néerlandais (« eindigend op », « eindcijfers »).
            "final|termina(?:do|da|ndo) em|eindigend op|eindigt op|eindcijfers?|" +
            // Polonais (« karta zakończona na 1234 », « kończąca się na », « o końcówce 1234 »).
            "zakonczon\\p{L}* (?:na|cyframi)|konczac\\p{L}* sie (?:na|cyframi)|koncowk\\p{L}*|koncowce)" +
            "$BLANC*:?$BLANC*$",
    )

    /** Les verbes d'appel de [estUnNumeroAAppeler] ; en polonais, sans accents : « zadzwoń pod numer », « dzwoń na ». */
    private val APPEL = Regex(
        "\\b(?:(?:appel(?:ez|er)|call|dial|chiam(?:a|are|ate|aci|ami)|llam(?:a|ar|e|anos|ame)|lig(?:ue|ar)|bel(?:len)?|" +
            "(?:za)?dzwon(?:ic|cie)?)" +
            "(?:(?:$BLANC|-)+(?:nous|moi|us|me|ons|mij|nos|le|au|at|on|al|il|para|op|o|pod|na|numer|nr|do|nas)){0,2}|" +
            "compos(?:ez|er)$BLANC+(?:le|au))$BLANC*$",
    )

    /** L'indicatif d'un téléphone, de deux ou trois chiffres entre parenthèses, collé au numéro ou à un blanc près. */
    private val INDICATIF = Regex("\\([0-9]{2,3}\\)$BLANC?$")
    private val MASQUE_AVANT = Regex("(?:[*•·]|\\.\\.|xx)$BLANC?$")
    private val MASQUE_APRES = Regex("^$BLANC?(?:[*•·]|xx)")
}
