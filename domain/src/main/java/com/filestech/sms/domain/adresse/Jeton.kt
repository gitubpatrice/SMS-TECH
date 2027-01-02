package com.filestech.sms.domain.adresse

import java.text.Normalizer
import java.util.Locale

/** Ce qui sépare un mot du suivant. [COUPE] : tout ce qu'une adresse ne contient pas — la lecture s'y arrête. */
internal enum class Ecart { ESPACE, VIRGULE, LIGNE, TIRET, BARRE, DIESE, COUPE }

/**
 * Un mot du message, avec sa place et ce qui le suit. Il commence par une lettre ou un chiffre ([decouper]) : ni [brut]
 * ni [plie] ne sont vides.
 *
 * @property plie le mot sans accents, sans points et en minuscules : la forme que les listes comparent.
 */
internal class Jeton(val brut: String, val debut: Int, val fin: Int, val ecart: Ecart) {
    val plie: String = plier(brut)
    val enLettres: Boolean = brut.none { it.isDigit() }
    val capitale: Boolean = brut.first().isUpperCase()
    val toutEnCapitales: Boolean = brut.length > 1 && brut.none { it.isLowerCase() }
}

private val SIGNES_COMBINES = setOf(
    CharCategory.NON_SPACING_MARK,
    CharCategory.COMBINING_SPACING_MARK,
    CharCategory.ENCLOSING_MARK,
)

internal fun plier(texte: String): String {
    val decompose = Normalizer.normalize(texte, Normalizer.Form.NFD).lowercase(Locale.ROOT)
    return buildString(decompose.length) {
        for (c in decompose) {
            when {
                c.category in SIGNES_COMBINES || c == '.' -> Unit
                c == 'ł' -> append('l')
                c == 'ß' -> append("ss")
                c == '’' -> append('\'')
                else -> append(c)
            }
        }
    }
}

/**
 * Découpe un message en mots, à la main plutôt que par expressions régulières : celles d'Android (ICU) et celles de
 * la JVM des tests ne s'accordent pas sur les limites de mot accentuées, et aucune entrée ne peut faire exploser une
 * lecture linéaire.
 *
 * Restent d'un seul tenant « 01310-100 », « 12/3 », « 12/A », « 12:30 », « 12,50 », « Saint-Denis », « d'Or »,
 * « D.C. », « V.le ».
 */
internal fun decouper(texte: String): List<Jeton> {
    val bornes = ArrayList<IntRange>()
    var i = 0
    while (i < texte.length) {
        // Un signe combinant (accent, sélecteur d'emoji) prolonge un mot, il n'en commence pas : seul, il donnerait un
        // mot que [plier] rend vide. Un message « 1 » suivi d'un accent isolé faisait planter la conversation.
        if (!texte[i].isLetterOrDigit()) {
            i++
            continue
        }
        var fin = i + 1
        while (fin < texte.length && (estDeMot(texte, fin) || joint(texte, i, fin))) fin++
        bornes += i until fin
        i = fin
    }
    return bornes.mapIndexed { n, borne ->
        val brut = texte.substring(borne)
        val fin = borne.last + 1
        val suivant = bornes.getOrNull(n + 1)?.first
        val ecart = if (suivant == null) Ecart.COUPE else ecartEntre(brut, texte.substring(fin, suivant))
        Jeton(brut, borne.first, fin, ecart)
    }
}

private fun estDeMot(texte: String, i: Int): Boolean {
    val c = texte[i]
    return c.isLetterOrDigit() || c.category in SIGNES_COMBINES ||
        (c == '°' && i > 0 && (texte[i - 1].isDigit() || texte[i - 1] in "nN"))
}

/** Le signe en [i] tient-il ensemble ce qui l'entoure, dans le mot commencé en [debut] ? */
private fun joint(texte: String, debut: Int, i: Int): Boolean {
    if (i + 1 >= texte.length || !texte[i + 1].isLetterOrDigit() || !texte[i - 1].isLetterOrDigit()) return false
    val entreChiffres = texte[i - 1].isDigit() && texte[i + 1].isDigit()
    return when (texte[i]) {
        '\'', '’', '-' -> true
        ':', '–' -> entreChiffres
        // « 12/3 », et « 12/A » en Italie.
        '/' -> entreChiffres || (texte[i - 1].isDigit() && texte.getOrNull(i + 2)?.isLetterOrDigit() != true)
        // « 12.50 », ou un sigle et une abréviation italienne : « D.C. », « V.le ».
        '.' -> entreChiffres || (texte[i + 1].isLetter() && lettresIsolees(texte, debut, i))
        // « 12,50 » et « 15,000 », mais pas « 5,28013 Madrid ».
        ',' -> entreChiffres && chiffresDepuis(texte, i + 1) <= 3
        else -> false
    }
}

private fun chiffresDepuis(texte: String, debut: Int): Int {
    var i = debut
    while (i < texte.length && texte[i].isDigit()) i++
    return i - debut
}

/** Vrai si de [debut] à [fin] le mot n'a que des lettres isolées (« D », « J.F »). */
private fun lettresIsolees(texte: String, debut: Int, fin: Int): Boolean =
    (debut until fin).all { if ((it - debut) % 2 == 0) texte[it].isLetter() else texte[it] == '.' } &&
        (fin - debut) % 2 == 1

private fun estBlanc(c: Char): Boolean = c != '\n' && (c.isWhitespace() || c.category == CharCategory.SPACE_SEPARATOR)

private fun ecartEntre(mot: String, entre: String): Ecart {
    val lignes = entre.count { it == '\n' }
    val signes = entre.filterNot { estBlanc(it) || it == '\n' }
    return when {
        lignes > 1 -> Ecart.COUPE
        signes.isEmpty() -> if (lignes == 1) Ecart.LIGNE else Ecart.ESPACE
        signes == "," || signes == ".," -> Ecart.VIRGULE
        signes == "." && lignes == 1 -> Ecart.LIGNE
        lignes == 1 -> Ecart.COUPE
        // Un point n'est permis qu'après une abréviation ; ailleurs, il finit la phrase.
        signes == "." -> if (estAbrege(mot)) Ecart.ESPACE else Ecart.COUPE
        signes == "-" || signes == "–" || signes == ",-" -> Ecart.TIRET
        signes == "/" -> Ecart.BARRE
        signes == "#" || signes == ",#" || signes == ".#" -> Ecart.DIESE
        else -> Ecart.COUPE
    }
}

/** « St », « Hauptstr », « J », et un sigle : « D.C ». */
private fun estAbrege(brut: String): Boolean {
    val mot = plier(brut)
    return mot.length == 1 || mot.endsWith("str") || mot in VocabulaireDAdresse.ABREGES ||
        lettresIsolees(brut, 0, brut.length)
}
