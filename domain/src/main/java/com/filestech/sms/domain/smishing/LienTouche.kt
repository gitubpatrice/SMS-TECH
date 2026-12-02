package com.filestech.sms.domain.smishing

/**
 * 2026-12-01 — **le garde-fou au toucher d'un lien** : avant d'ouvrir un lien d'un message reçu, faut-il demander ?
 *
 * Toucher un lien l'ouvrait aussitôt dans le navigateur, même sous un bandeau d'arnaque. La règle reste sobre — une
 * confirmation sur chaque lien d'un inconnu lasserait, et un avertissement qui lasse ne se lit plus :
 *
 * - **Message signalé** (bandeau d'arnaque) : on demande toujours, en disant où mène le lien ([Motif.MESSAGE_SIGNALE]),
 *   et s'il passe par un raccourcisseur, que sa destination reste cachée ([Motif.LIEN_RACCOURCI]).
 * - **Quel que soit le message**, trois ruses techniques qu'un vrai lien n'emploie pour ainsi dire jamais :
 *   - [Motif.ALPHABETS_MELES] : un nom qui mêle des alphabets (« аmeli.fr », dont le « а » est cyrillique), ou un nom
 *     tout en cyrillique ou en grec sous un domaine latin (« .com », « .fr ») ;
 *   - [Motif.ADRESSE_NUMERIQUE] : une adresse IP à la place d'un nom ;
 *   - [Motif.AROBASE] : un « @ » avant le nom (« https://www.ameli.fr@site.example ») — ce qui le précède ne compte
 *     pas, le lien mène au nom qui suit.
 * - Sinon, le lien s'ouvre comme avant : un lien raccourci d'une boutique, seul, ne demande rien.
 *
 * Règles pures, sans Android : le texte du lien vient de la bulle (`MessageTextWithLinks`), qui n'en rend cliquables
 * que les `http(s)://`.
 */
object LienTouche {

    enum class Motif { MESSAGE_SIGNALE, LIEN_RACCOURCI, ALPHABETS_MELES, ADRESSE_NUMERIQUE, AROBASE }

    /**
     * Ce que la confirmation doit dire.
     *
     * @property hote le nom où mène réellement le lien : après un éventuel « @ », sans port, en minuscules, sans point
     *   final.
     */
    data class Avis(val url: String, val hote: String, val motifs: List<Motif>)

    /** Les alphabets qu'un faux nom mêle au latin pour l'imiter. */
    private val IMITATEURS = setOf(Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK)

    private val IPV4 = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")

    /** Un nom fait seulement de chiffres (« http://3232235777/ ») : une adresse IP écrite d'un seul nombre. */
    private val NOMBRE = Regex("""\d+""")

    /**
     * L'avis sur [url], ou `null` si le lien peut s'ouvrir sans rien demander. [messageSignale] : le message porte le
     * bandeau d'arnaque.
     */
    fun avis(url: String, messageSignale: Boolean): Avis? {
        val autorite = autoriteDe(url)
        val hote = autorite?.let { hoteDe(it) }
        // Le raccourcisseur se juge sur le lien tel que le navigateur le suit, sans ce qui précède « @ » (relecture) :
        // « https://bit.ly@site.example » mène à site.example, « https://site.example@bit.ly/x » à bit.ly.
        val lienSuivi = if (autorite != null && hote != null) {
            "https://" + hote + url.substringAfter("://").removePrefix(autorite)
        } else {
            url
        }
        val motifs = buildList {
            if (messageSignale) add(Motif.MESSAGE_SIGNALE)
            if (messageSignale && SmishingDetector.estUnLienRaccourci(lienSuivi)) add(Motif.LIEN_RACCOURCI)
            if (hote != null && alphabetsMeles(hote)) add(Motif.ALPHABETS_MELES)
            if (hote != null && estUneAdresseNumerique(hote)) add(Motif.ADRESSE_NUMERIQUE)
            if (autorite != null && '@' in autorite) add(Motif.AROBASE)
        }
        return if (motifs.isEmpty()) null else Avis(url, hote ?: url, motifs)
    }

    /**
     * 2026-12-01 (décision de Patrice : « seulement si suspect ») — la notification de ce SMS reçu doit-elle refuser les
     * actions qu'Android génère lui-même (puce « Ouvrir le lien », réponses suggérées) ? Elles ouvriraient le
     * navigateur sans ce garde-fou. Oui quand le détecteur signale le message, ou qu'un de ses [liens] (cibles sûres,
     * comme dans la bulle) déguise son adresse ; les autres notifications gardent leurs puces.
     */
    fun notificationSansActionsDuSysteme(corps: String, expediteur: Expediteur, liens: List<String>): Boolean =
        SmishingDetector.analyze(corps, expediteur = expediteur).shouldWarn ||
            liens.any { avis(it, messageSignale = false) != null }

    /** Ce qui suit `scheme://` jusqu'au premier `/`, `?` ou `#` ; `null` sans scheme. */
    internal fun autoriteDe(url: String): String? {
        val debut = url.indexOf("://").takeIf { it > 0 }?.plus(3) ?: return null
        val fin = url.indexOfAny(charArrayOf('/', '?', '#'), debut).takeIf { it >= 0 } ?: url.length
        return url.substring(debut, fin).takeIf { it.isNotEmpty() }
    }

    /** Le nom de [autorite] : après le dernier « @ », sans le port, en minuscules. */
    internal fun hoteDe(autorite: String): String? {
        val apresArobase = autorite.substringAfterLast('@')
        val sansPort = if (apresArobase.startsWith("[")) {
            apresArobase.substringBefore(']') + "]"
        } else {
            apresArobase.substringBefore(':')
        }
        return sansPort.lowercase().trimEnd('.').takeIf { it.isNotEmpty() }
    }

    /**
     * Un nom qui mêle le latin à un alphabet [IMITATEURS] dans un même mot, ou dont un mot est tout entier dans un de
     * ces alphabets sous un domaine de premier niveau latin. Les mots écrits en punycode (`xn--`) sont lus déchiffrés
     * ([Punycode]).
     * Un nom latin accentué (« müller.de ») ou tout en cyrillique sous « .рф » passe.
     */
    internal fun alphabetsMeles(hote: String): Boolean {
        val mots = hote.split('.').map { mot ->
            if (mot.startsWith("xn--")) Punycode.dechiffrer(mot.removePrefix("xn--")) ?: mot else mot
        }
        if (mots.size < 2) return false
        val alphabets = mots.map { mot ->
            mot.filter { it.isLetter() }
                .map { Character.UnicodeScript.of(it.code) }
                .toSet()
        }
        if (alphabets.any { Character.UnicodeScript.LATIN in it && (it intersect IMITATEURS).isNotEmpty() }) return true
        val premierNiveauLatin = alphabets.last() == setOf(Character.UnicodeScript.LATIN)
        return premierNiveauLatin && alphabets.dropLast(1).any { it.isNotEmpty() && it.all { a -> a in IMITATEURS } }
    }

    /**
     * Une adresse IPv4 publique (`203.0.113.10`), IPv6 (`[2001:db8::1]`) ou d'un seul nombre, à la place d'un nom. Une
     * adresse du réseau local ne compte pas ([estLocale]) : la box (`192.168.1.1`), le serveur de la maison, la caméra
     * — l'audit des faux positifs les a trouvés dans les SMS des fournisseurs d'accès des huit pays. (L'IPv6 et le
     * nombre seul ne viennent pas d'une bulle aujourd'hui : `Patterns.WEB_URL` ne les rend pas cliquables. La règle
     * les couvre pour elle-même.)
     */
    internal fun estUneAdresseNumerique(hote: String): Boolean =
        hote.startsWith("[") || NOMBRE.matches(hote) || (IPV4.matches(hote) && !estLocale(hote))

    /**
     * Une IPv4 du réseau local ou de la machine : 10/8, 172.16/12, 192.168/16, 127/8, 169.254/16, 100.64/10 (CGNAT,
     * Tailscale). Un octet écrit avec un zéro en tête n'en est jamais une : le navigateur le lit en OCTAL, et
     * « 010.010.010.010 » mène à 8.8.8.8.
     */
    internal fun estLocale(ipv4: String): Boolean {
        val octets = ipv4.split('.')
        if (octets.any { it.length > 1 && it.startsWith('0') }) return false
        val n = octets.map { it.toInt() }
        return when {
            n.any { it > OCTET_MAX } -> false
            n[0] == 10 || n[0] == 127 -> true
            n[0] == 172 && n[1] in 16..31 -> true
            n[0] == 192 && n[1] == 168 -> true
            n[0] == 169 && n[1] == 254 -> true
            else -> n[0] == 100 && n[1] in 64..127
        }
    }

    private const val OCTET_MAX = 255
}

/**
 * 2026-12-01 — le déchiffrement punycode d'un mot de nom de domaine (RFC 3492, sans le préfixe `xn--`), ou `null`
 * s'il est invalide. Écrit ici plutôt que `java.net.IDN` : celui-ci suit IDNA2003, figé sur Unicode 3.2, et rend
 * intact — en silence — un nom qui emploie une lettre plus récente. « аррӏе.com » (`xn--80ak6aa92e`, dont le « ӏ »
 * date d'Unicode 5.0), l'exemple même du faux nom, lui échappait ; Android suit la même norme.
 */
internal object Punycode {
    private const val BASE = 36
    private const val T_MIN = 1
    private const val T_MAX = 26
    private const val SKEW = 38
    private const val DAMP = 700
    private const val BIAS_INITIAL = 72
    private const val N_INITIAL = 128

    /** Un mot de domaine fait 63 caractères au plus (RFC 1035) : au-delà, ce n'est pas un nom. */
    private const val LONGUEUR_MAX = 63
    private const val PLUS_GRAND_POINT_DE_CODE = 0x10FFFF
    private val SUBSTITUTIONS = 0xD800L..0xDFFFL

    /** Le mot déchiffré, ou `null` s'il n'est pas un punycode valide. */
    fun dechiffrer(mot: String): String? = try {
        dechiffrerOuRefuser(mot)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** L'algorithme de la RFC 3492 (§6.2) ; chaque `require` refuse un mot invalide ou qui déborderait. */
    private fun dechiffrerOuRefuser(mot: String): String {
        require(mot.isNotEmpty() && mot.length <= LONGUEUR_MAX)
        val delimiteur = mot.lastIndexOf('-')
        val points = ArrayList<Int>(mot.length)
        for (indice in 0 until maxOf(delimiteur, 0)) {
            require(mot[indice].code < N_INITIAL)
            points += mot[indice].code
        }
        var position = if (delimiteur >= 0) delimiteur + 1 else 0
        var n = N_INITIAL.toLong()
        var i = 0L
        var bias = BIAS_INITIAL
        while (position < mot.length) {
            val ancienI = i
            var poids = 1L
            var k = BASE
            while (true) {
                require(position < mot.length)
                val chiffre = valeur(mot[position++])
                i += chiffre * poids
                require(i <= Int.MAX_VALUE)
                val seuil = when {
                    k <= bias -> T_MIN
                    k >= bias + T_MAX -> T_MAX
                    else -> k - bias
                }
                if (chiffre < seuil) break
                poids *= (BASE - seuil)
                require(poids <= Int.MAX_VALUE)
                k += BASE
            }
            bias = adapter(i - ancienI, points.size + 1, ancienI == 0L)
            n += i / (points.size + 1)
            i %= (points.size + 1)
            require(n <= PLUS_GRAND_POINT_DE_CODE)
            // Un point de substitution (U+D800 à U+DFFF) n'est pas un caractère : `String(IntArray)` l'accepterait
            // (audit), un nom de domaine jamais.
            require(n !in SUBSTITUTIONS)
            points.add(i.toInt(), n.toInt())
            i++
        }
        return String(points.toIntArray(), 0, points.size)
    }

    private fun valeur(c: Char): Long = when (c) {
        in 'a'..'z' -> (c - 'a').toLong()
        in 'A'..'Z' -> (c - 'A').toLong()
        in '0'..'9' -> (c - '0' + 26).toLong()
        else -> throw IllegalArgumentException("chiffre punycode invalide")
    }

    private fun adapter(deltaInitial: Long, nombreDePoints: Int, premiereFois: Boolean): Int {
        var delta = if (premiereFois) deltaInitial / DAMP else deltaInitial / 2
        delta += delta / nombreDePoints
        var k = 0
        while (delta > ((BASE - T_MIN) * T_MAX) / 2) {
            delta /= (BASE - T_MIN)
            k += BASE
        }
        return k + (((BASE - T_MIN + 1) * delta) / (delta + SKEW)).toInt()
    }
}
