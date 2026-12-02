package com.filestech.sms.domain.smishing

import com.filestech.sms.domain.smishing.LienTouche.Motif
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **le garde-fou au toucher d'un lien** ([LienTouche]) : quand demander avant d'ouvrir, et quoi dire.
 * Les lettres trompeuses sont écrites en échappements : « \u0430 » est le « а » cyrillique, que rien ne distingue à
 * l'écran du « a » latin.
 */
class LienToucheTest {

    private fun motifs(url: String, signale: Boolean = false) = LienTouche.avis(url, signale)?.motifs.orEmpty()

    // ──────────────── Ce qui s'ouvre sans rien demander ────────────────

    @Test fun `un lien ordinaire d un message non signale s ouvre`() {
        val ordinaires = listOf(
            "https://www.ameli.fr/assure",
            "https://bit.ly/soldes", // un raccourcisseur seul ne demande rien hors message signalé
            "https://medium.com/@auteur/article", // un « @ » dans le CHEMIN ne compte pas
            "https://m\u00FCller.de/kontakt", // latin accentué
            "https://xn--mller-kva.de/", // le même, en punycode
            "https://\u043C\u043E\u0441\u043A\u0432\u0430.\u0440\u0444/", // tout en cyrillique sous « .рф »
            "https://www.example.com:8443/connexion",
        )
        for (url in ordinaires) {
            assertWithMessage(url).that(LienTouche.avis(url, messageSignale = false)).isNull()
        }
    }

    // ──────────────── Message signalé ────────────────

    @Test fun `un lien d un message signale demande toujours, et dit ou il mene`() {
        val avis = LienTouche.avis("https://secure-login.example/ameli", messageSignale = true)
        assertThat(avis?.motifs).containsExactly(Motif.MESSAGE_SIGNALE)
        assertThat(avis?.hote).isEqualTo("secure-login.example")
    }

    @Test fun `un lien raccourci d un message signale dit que sa destination est cachee`() {
        assertThat(motifs("https://bit.ly/3xYz", signale = true))
            .containsExactly(Motif.MESSAGE_SIGNALE, Motif.LIEN_RACCOURCI).inOrder()
        // Le partage de Google Maps ne cache rien (même règle que le détecteur).
        assertThat(motifs("https://maps.app.goo.gl/abc", signale = true)).containsExactly(Motif.MESSAGE_SIGNALE)
    }

    // ──────────────── Les trois ruses, quel que soit le message ────────────────

    @Test fun `un nom qui mele les alphabets demande, meme hors message signale`() {
        val trompeurs = listOf(
            "https://\u0430meli.fr/connexion", // « а » cyrillique dans un mot latin
            "https://www.p\u0430ypal.com/", // idem
            "https://\u0440\u0430\u0443\u0440\u0430\u04CF.com/", // un mot tout en cyrillique sous « .com »
            "https://xn--80ak6aa92e.com/", // « аррӏе » en punycode, sous « .com »
        )
        for (url in trompeurs) {
            assertWithMessage(url).that(motifs(url)).contains(Motif.ALPHABETS_MELES)
        }
    }

    @Test fun `une adresse numerique publique a la place d un nom demande`() {
        val publiques = listOf(
            "http://203.0.113.10/login",
            "http://172.32.0.1/", // juste hors de 172.16/12
            "http://010.010.010.010/", // un zéro en tête : le navigateur le lit en octal (8.8.8.8)
            "http://3232235777/",
            "http://[2001:db8::1]/admin",
        )
        for (url in publiques) {
            assertWithMessage(url).that(motifs(url)).contains(Motif.ADRESSE_NUMERIQUE)
        }
    }

    @Test fun `une adresse du reseau local s ouvre - la box, le serveur de la maison`() {
        // Audit des faux positifs : les SMS des fournisseurs d'accès et des alarmes donnent ces adresses.
        val locales = listOf(
            "http://192.168.1.1",
            "http://192.168.178.1/",
            "http://10.0.0.5:8096/",
            "http://172.20.1.2/",
            "http://127.0.0.1:8123/lovelace/0",
            "http://169.254.1.1/",
            "http://100.101.102.103/", // CGNAT, Tailscale
        )
        for (url in locales) {
            assertWithMessage(url).that(LienTouche.avis(url, messageSignale = false)).isNull()
        }
    }

    @Test fun `le raccourcisseur se juge apres le arobase, comme le navigateur`() {
        assertThat(motifs("https://bit.ly@site.example/x", signale = true))
            .containsExactly(Motif.MESSAGE_SIGNALE, Motif.AROBASE)
        assertThat(motifs("https://site.example@bit.ly/x", signale = true))
            .containsExactly(Motif.MESSAGE_SIGNALE, Motif.LIEN_RACCOURCI, Motif.AROBASE)
    }

    @Test fun `un arobase avant le nom demande, et le nom affiche est celui qui suit`() {
        val avis = LienTouche.avis("https://www.ameli.fr@site-pirate.example/remboursement", messageSignale = false)
        assertThat(avis?.motifs).containsExactly(Motif.AROBASE)
        assertThat(avis?.hote).isEqualTo("site-pirate.example")
    }

    // ──────────────── La notification : actions générées par Android (décision de Patrice) ────────────────

    @Test fun `une notification suspecte refuse les actions generees par Android, les autres non`() {
        fun sans(corps: String, liens: List<String>, expediteur: Expediteur = Expediteur.NUMERO) =
            LienTouche.notificationSansActionsDuSysteme(corps, expediteur, liens)

        // Signalé par le détecteur (menace + lien raccourci), comme dans `SmishingExpediteurTest`.
        val raccourci = "https://bit.ly/3xYz"
        assertThat(sans("Compte suspendu, régularisez : $raccourci", listOf(raccourci))).isTrue()
        // Un lien qui déguise son adresse, dans un message que le détecteur ne signale pas.
        val deguise = "https://www.ameli.fr@site.example/r"
        assertThat(sans("Ton remboursement : $deguise", listOf(deguise))).isTrue()
        // Ordinaire : un rendez-vous, une boutique (promotion avec remise d'un nom d'expéditeur), un lien de box.
        val rdv = "https://www.doctolib.fr/rdv"
        assertThat(sans("Rendez-vous demain à 9 h : $rdv", listOf(rdv))).isFalse()
        val soldes = "https://bit.ly/x"
        assertThat(sans("Dernière chance : -50 % sur tout, $soldes", listOf(soldes), Expediteur.COMMERCIAL)).isFalse()
        assertThat(sans("Box : connectez-vous à 192.168.1.1", listOf("https://192.168.1.1"))).isFalse()
    }

    // ──────────────── La lecture du lien ────────────────

    @Test fun `le nom se lit sans identifiant, sans port, en minuscules`() {
        assertThat(LienTouche.autoriteDe("https://Www.Exemple.FR:8080/a?b#c")).isEqualTo("Www.Exemple.FR:8080")
        assertThat(LienTouche.hoteDe("user:mdp@Www.Exemple.FR:8080")).isEqualTo("www.exemple.fr")
        assertThat(LienTouche.hoteDe("[2001:db8::1]:443")).isEqualTo("[2001:db8::1]")
        assertThat(LienTouche.autoriteDe("exemple.fr/sans-scheme")).isNull()
    }

    // ──────────────── Le déchiffrement punycode (RFC 3492) ────────────────

    /** Une chaîne écrite par ses points de code : lisible, là où l'échappement d'un mot arabe ne l'est pas. */
    private fun points(vararg code: Int) = String(code, 0, code.size)

    @Test fun `les vecteurs de la RFC 3492 se dechiffrent`() {
        // (A) arabe
        assertThat(Punycode.dechiffrer("egbpdaj6bu4bxfgehfvwxn")).isEqualTo(
            points(
                0x0644, 0x064A, 0x0647, 0x0645, 0x0627, 0x0628, 0x062A, 0x0643, 0x0644, 0x0645, 0x0648, 0x0634,
                0x0639, 0x0631, 0x0628, 0x064A, 0x061F,
            ),
        )
        // (B) chinois simplifié
        assertThat(Punycode.dechiffrer("ihqwcrb4cv8a8dqg056pqjye"))
            .isEqualTo(points(0x4ED6, 0x4EEC, 0x4E3A, 0x4EC0, 0x4E48, 0x4E0D, 0x8BF4, 0x4E2D, 0x6587))
        // (L) japonais, avec des caractères de base
        assertThat(Punycode.dechiffrer("3B-ww4c5e180e575a65lsy2b"))
            .isEqualTo(points(0x0033, 0x5E74, 0x0042, 0x7D44, 0x91D1, 0x516B, 0x5148, 0x751F))
        assertThat(Punycode.dechiffrer("mller-kva")).isEqualTo(points(0x6D, 0xFC, 0x6C, 0x6C, 0x65, 0x72)) // müller
    }

    @Test fun `une lettre posterieure a Unicode 3_2 se dechiffre aussi`() {
        // « аррӏе » : le « ӏ » (U+04CF) date d'Unicode 5.0 ; java.net.IDN (IDNA2003) le rendait intact.
        assertThat(Punycode.dechiffrer("80ak6aa92e")).isEqualTo(points(0x0430, 0x0440, 0x0440, 0x04CF, 0x0435))
    }

    @Test fun `un mot invalide ne se dechiffre pas`() {
        // « ib9b » et « a-9z5g » se déchiffreraient en points de substitution (U+D800, U+DC00) : refusés (audit).
        for (mot in listOf("", "!!", "abc-é", "a".repeat(64), "99999999999999999999", "ib9b", "a-9z5g")) {
            assertWithMessage(mot).that(Punycode.dechiffrer(mot)).isNull()
        }
    }
}
