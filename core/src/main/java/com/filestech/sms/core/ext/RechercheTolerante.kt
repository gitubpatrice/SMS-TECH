package com.filestech.sms.core.ext

import kotlin.math.abs

/**
 * 2026-12-19 (courriel de Jovanna, Pixel 9a, GrapheneOS) — **retrouver un nom sans l'écrire exactement.**
 *
 * La liste des conversations et « Nouveau message » cherchaient la requête ENTIÈRE dans le nom : « karlsson anna »
 * ne trouvait pas « Anna Karlsson », « jovana » pas « Jovanna », et « anna karlsson » pas le contact enregistré
 * « Anna » tout court. Qui ne se rappelait ni l'orthographe ni s'il avait mis le nom de famille n'obtenait rien.
 *
 * Désormais la requête se lit mot par mot, dans n'importe quel ordre :
 *  - [Pertinence.EXACTE] : la requête entière figure dans le nom (tout ce que trouvait l'ancienne recherche l'est
 *    toujours, au même rang), ou chaque mot de la requête commence un mot du nom (« karlsson anna », « kar ann ») ;
 *  - [Pertinence.PROCHE] : sinon, un mot de la requête est un mot entier du nom (un prénom enregistré seul, cherché
 *    avec le nom de famille), ou il ressemble à un mot du nom : deux lettres voisines inversées dès 4 lettres, une
 *    faute dès 5 (une lettre oubliée, en trop, changée, ou deux voisines inversées), deux dès 8 ; dès 6 lettres, il
 *    peut aussi ressembler au début d'un mot plus long (un nom en cours de frappe).
 *
 * Un mot ne compte que s'il commence un mot du nom : « anna k » ne trouve pas « Joanna Black », ni « the »
 * « Catherine ». Les chiffres n'ont droit à aucune faute : un numéro tapé ne trouve que les noms qui le contiennent.
 * Les appelants montrent les résultats exacts d'abord, puis les proches, chacun dans son ordre habituel. Les deux côtés
 * passent par [foldForSearch] : la casse, les accents et les lettres comme « ł » ou « ø » ne comptent pas.
 *
 * Relecture du même jour : la première version comptait un mot trouvé n'importe où dans le nom, et une faute au début
 * de tout mot dès 4 lettres ; « jean » trouvait « Jennifer », « anna k » trouvait « Joanna Black ».
 */
class RechercheTolerante(requete: String) {

    /** Ce que vaut un nom pour la requête, du meilleur au moins bon. */
    enum class Pertinence { EXACTE, PROCHE, AUCUNE }

    private val aiguille: String = requete.trim().foldForSearch()

    private val mots: List<String> = aiguille.decouperEnMots()

    /** Les mots assez longs, et sans chiffre, pour qu'une faute y soit pardonnée. */
    private val motsAFaute: List<String> = mots.filter { it.length >= LONGUEUR_MIN_INVERSION && it.none(Char::isDigit) }

    /**
     * Ce que vaut le nom [nomReplie], déjà passé par [foldForSearch], pour cette requête. Une requête vide ne trouve
     * rien : à l'appelant de tout montrer dans ce cas, comme avant.
     */
    fun evaluer(nomReplie: String): Pertinence = when {
        aiguille.isEmpty() || nomReplie.isEmpty() -> Pertinence.AUCUNE
        estExact(nomReplie) -> Pertinence.EXACTE
        estProche(nomReplie) -> Pertinence.PROCHE
        else -> Pertinence.AUCUNE
    }

    private fun estExact(nom: String): Boolean =
        nom.contains(aiguille) || (mots.isNotEmpty() && mots.all { nom.aUnMotQuiCommencePar(it) })

    private fun estProche(nom: String): Boolean {
        if (mots.any { it.length >= LONGUEUR_MIN_MOT_ENTIER && nom.contientLeMot(it) }) return true
        if (motsAFaute.isEmpty()) return false
        val motsDuNom = nom.decouperEnMots()
        return motsAFaute.any { mot -> motsDuNom.any { ressemble(mot, it) } }
    }

    private companion object {
        /** Un mot entier plus court ne suffit pas : « de » ou « la » rendraient proches trop de noms. */
        const val LONGUEUR_MIN_MOT_ENTIER = 3

        /** À 4 lettres, seule l'inversion de deux voisines passe : une lettre changée fait de « jean » « sean ». */
        const val LONGUEUR_MIN_INVERSION = 4

        const val LONGUEUR_MIN_FAUTE = 5

        /** Le début d'un mot plus long, pas avant : « marie » ressemblerait au début de « Marcel ». */
        const val LONGUEUR_MIN_DEBUT = 6

        const val LONGUEUR_DEUX_FAUTES = 8

        /** Un mot : des lettres, des marques (une voyelle d'une écriture indienne) et des chiffres. */
        private val MOT = Regex("""[\p{L}\p{M}\p{N}]+""")

        fun String.decouperEnMots(): List<String> = MOT.findAll(this).map { it.value }.toList()

        /** Le pendant de [MOT] pour un seul caractère. */
        fun Char.estDansUnMot(): Boolean = category.code.first() in "LMN"

        fun String.commenceUnMotA(i: Int): Boolean = i == 0 || !this[i - 1].estDansUnMot()

        fun String.finitUnMotA(i: Int): Boolean = i == length || !this[i].estDansUnMot()

        fun String.aUnMotQuiCommencePar(mot: String): Boolean = uneOccurrence(mot) { commenceUnMotA(it) }

        fun String.contientLeMot(mot: String): Boolean =
            uneOccurrence(mot) { commenceUnMotA(it) && finitUnMotA(it + mot.length) }

        /** Une occurrence de [mot], à l'indice que [retenue] accepte. */
        inline fun String.uneOccurrence(mot: String, retenue: (Int) -> Boolean): Boolean {
            var i = indexOf(mot)
            while (i >= 0) {
                if (retenue(i)) return true
                i = indexOf(mot, i + 1)
            }
            return false
        }

        /** [mot] ressemble à [cible] entier, ou, s'il est assez long, au début de [cible] (un mot en cours de frappe). */
        fun ressemble(mot: String, cible: String): Boolean {
            if (mot.length < LONGUEUR_MIN_FAUTE) return mot.length == cible.length && voisinesInversees(mot, cible)
            val tolerance = if (mot.length >= LONGUEUR_DEUX_FAUTES) 2 else 1
            if (distance(mot, cible, tolerance) <= tolerance) return true
            // Le début de la cible à la longueur du mot ou un peu plus, jamais moins : retirer une lettre au mot
            // laisserait passer tout nom qui commence pareil.
            return mot.length >= LONGUEUR_MIN_DEBUT &&
                (mot.length..mot.length + tolerance).any { n ->
                    n < cible.length && distance(mot, cible.substring(0, n), tolerance) <= tolerance
                }
        }

        /** [a] et [b], de même longueur, ne diffèrent que par deux lettres voisines inversées. */
        fun voisinesInversees(a: String, b: String): Boolean {
            val i = a.indices.firstOrNull { a[it] != b[it] } ?: return false
            if (i + 1 >= a.length) return false
            return a[i] == b[i + 1] && a[i + 1] == b[i] && a.regionMatches(i + 2, b, i + 2, a.length - i - 2)
        }

        /**
         * Distance d'édition « alignement optimal » (Damerau-Levenshtein restreinte : insertion, suppression,
         * substitution, inversion de deux lettres voisines), arrêtée dès qu'elle dépasse [plafond] : rend alors
         * `plafond + 1`.
         */
        fun distance(a: String, b: String, plafond: Int): Int {
            if (abs(a.length - b.length) > plafond) return plafond + 1
            var avantAvant = IntArray(b.length + 1)
            var avant = IntArray(b.length + 1) { it }
            var courante = IntArray(b.length + 1)
            for (i in 1..a.length) {
                courante[0] = i
                var minimum = i
                for (j in 1..b.length) {
                    val cout = if (a[i - 1] == b[j - 1]) 0 else 1
                    var v = minOf(avant[j] + 1, courante[j - 1] + 1, avant[j - 1] + cout)
                    if (lettresInversees(a, b, i, j)) v = minOf(v, avantAvant[j - 2] + 1)
                    courante[j] = v
                    minimum = minOf(minimum, v)
                }
                if (minimum > plafond) return plafond + 1
                val recyclee = avantAvant
                avantAvant = avant
                avant = courante
                courante = recyclee
            }
            return avant[b.length]
        }

        /** Les lettres `i - 2, i - 1` de [a] sont celles `j - 1, j - 2` de [b] : deux voisines inversées. */
        fun lettresInversees(a: String, b: String, i: Int, j: Int): Boolean =
            i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]
    }
}
