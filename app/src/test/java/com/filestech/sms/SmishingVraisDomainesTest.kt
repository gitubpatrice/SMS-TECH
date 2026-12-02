package com.filestech.sms

import com.filestech.sms.domain.smishing.Expediteur
import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * La faute de frappe SANS CHIFFRE sur un nom officiel ([SmishingDetector.estUneFauteSansChiffre]), 2026-12-02.
 *
 * Un premier audit adverse a essayé 328 domaines et mots légitimes : 59 étaient lus comme l'usurpation d'un nom
 * officiel, `amelie.fr`, `inpi.fr`, `enelx.com`, `deutsche-post.de` ou `unicred.com.br` parmi eux. Un second, sur la
 * règle corrigée, a trouvé ce qu'elle gardait de l'ancienne : `lacoste.com` lu comme `laposte`, et des mots qui
 * remplacent ou ajoutent une lettre (`imposte`, `papai`, `corretos`), et des noms de boîte aux lettres
 * (`john.engle@…`). Les usurpations que la règle voit encore sont listées, et celles qu'elle ne voit plus sont écrites
 * comme perdues.
 */
class SmishingVraisDomainesTest {

    private fun usurpation(texte: String): Boolean =
        SmishingReason.TyposquattedDomain in SmishingDetector.analyze(texte).reasons

    @Test fun `les vrais domaines releves par les audits ne sont plus des usurpations`() {
        val vrais = listOf(
            "unicred.com.br", // unicredit
            "inpi.fr", "procedures.inpi.fr", "inpe.br", // inps
            "enelx.com", "enem.inep.gov.br", "anel.com.br", // enel
            "amelie.fr", "www.amelie.fr", // ameli
            "evry.fr", // evri
            "dvsa.gov.uk", // dvla
            "flow.microsoft.com", "reflow.com", // eflow
            "deutsche-post.de", "www.deutsche-post.de", // deutschepost : le vrai domaine de la poste allemande
            "correio.ufsc.br", "webmail.correio.br", "torres.es", "cortes.es", "correas.es", // correos
            "paypay.ne.jp", "payal.shah@nhs.net", // paypal
            "sparkassen.de", // sparkasse
            "lacoste.com", "marie.laporte@gmail.com", "pierre.lacoste@orange.fr", // laposte
            "enresa.es", "endeca.com", // endesa
            // Le nom d'une boîte aux lettres n'est pas un hôte.
            "john.engle@acme.com", "sarah.amell@gmail.com", "marco.enei@libero.it",
        )
        for (domaine in vrais) {
            assertWithMessage(domaine).that(usurpation("Voir $domaine")).isFalse()
        }
    }

    @Test fun `une promotion Lacoste n est pas une arnaque`() {
        // Le second audit : la remise comptait comme une promotion PARCE QUE `lacoste.com` passait pour un faux
        // domaine, et ces deux indices suffisaient, sans aucun lien raccourci.
        val promo = "LACOSTE : Dernière chance ! Jusqu'à -40 % sur la collection été, sur lacoste.com"
        assertThat(SmishingDetector.analyze(promo, expediteur = Expediteur.COMMERCIAL).shouldWarn).isFalse()
    }

    @Test fun `un mot apres un point sans espace n est pas un domaine usurpe`() {
        // « Está correto.Obrigado » : la phrase oublie l'espace, et `correto.obrigado` a la forme d'un domaine.
        val mots = listOf(
            "correio", "correto", "correta", "cortes", "correr", "correu", "correm", "cores", "corpos", "torres",
            "corredor", "corretos", "corremos", "corres", "correus", "laposta", "lapost", "lepost", "imposte",
            "laporte", "endes", "bradesc", "unicred", "unicredito", "papai", "papal", "amelia", "amelie", "inns",
            "inks", "imps", "ings", "crib", "bava", "enol", "anel", "enem", "sparkassen", "post-office",
        )
        for (mot in mots) {
            assertWithMessage(mot).that(usurpation("Ok.$mot.ok")).isFalse()
        }
        assertThat(usurpation("Está correto.Obrigado pela compra")).isFalse()
    }

    @Test fun `les usurpations restent vues`() {
        val usurpations = listOf(
            // Avec un chiffre : la comparaison entière, inchangée.
            "1mpots.gouv.fr", "amel1.fr", "paypa1.fr", "1nps.it", "p0ste.it", "0range.fr", "e1ster.de",
            "c0rreios.com.br", "1nss.gov.br", "d1gid.nl", "p0stnl.nl", "c4ixa.com", "1tau.com", "s3rasa.com",
            "d3tran.com", "dh1.de", "c1c.fr", "bbv4.es", "www.paypa1.fr", "secure.paypa1.fr", "1mp0ts.fr",
            "c0rre0s.es", "nub4nk.com.br", "https://paypa1.fr@exemple.com",
            // Sans chiffre, sur un nom de six lettres ou plus : une lettre du nom répétée…
            "correros.es", "colisssimo.fr", "paypall.com", "lapooste.fr", "boursorrama.com", "posteitalianne.it",
            "intesasanpaollo.com", "unicreddit.it", "belastingdiennst.nl", "bradescco.com.br", "chronoposst.fr",
            "agenziaentrrate.it", "societegenerrale.fr", "iberdrolla.es",
            // … ou une lettre double réduite à une seule, un `n` pour un `m`, deux lettres voisines inversées.
            "colisimo.fr", "bnparibas.fr", "sparkase.de", "postofice.co.uk", "nubamk.com.br", "caixabamk.es",
            "payapl.com", "papyal.com", "colsisimo.fr", "lapotse.fr",
            // `l` pour `i`, y compris sur un nom court ou un nom trop commun ; `analyze` met `I` en minuscule.
            "lnps.it", "amell.fr", "paypai.com", "creditagrlcole.fr", "evrl.com", "dvia.co.uk", "cjlb.nl",
            "lmpots.gouv.fr", "dlgid.nl", "eIster.de", "agenciatributarla.es", "seg-soclal.es", "royalmall.com",
            // La concaténation et le nom exact sur un domaine de tête à bas coût, que la règle ne touche pas.
            "inps-sicurezza.com", "hmrc-refund.com", "mon-impots.fr", "correios-rastreio.com",
            "ameli-remboursement.com", "paypal.top", "hmrc.help", "dhl.top", "poste.support", "deutsche-post.top",
            "deutschepost.top",
        )
        for (domaine in usurpations) {
            assertWithMessage(domaine).that(usurpation("Voir $domaine")).isTrue()
        }
    }

    @Test fun `ce qui est perdu et ce qui reste sont ecrits`() {
        // Perdu : une lettre remplacée sans chiffre, une lettre retirée qui n'était pas double, deux fautes, un bord
        // touché, une autre lettre qu'un `l` sur un nom court, le nom exact hors de son pays (comme `paypal.be`, que
        // la règle n'a jamais signalé), une boîte aux lettres nommée comme un faux domaine.
        val perdus = listOf(
            "bradezco.com.br", "mercadolivfe.com.br", "commerzbnk.de",
            "payapll.com", "paypla.com", "rnercadolivre.com.br", "aypal.com", "paypa.com",
            "colissim.fr", "mypaypal.com", "agenziaentrata.it", "lapost.fr", "amelli.fr", "deutsche-post.com",
            "paypa1.fr@gmail.com",
        )
        for (domaine in perdus) {
            assertWithMessage(domaine).that(usurpation("Voir $domaine")).isFalse()
        }
        // Reste vu : une lettre double réduite qui fait un mot (`coreos`), un nom propre égal à un nom officiel à
        // `l` pour `i` près (`engle` pour engie, `eister` pour elster). Il leur faut un second indice.
        val restants = listOf("Ok.coreos.ok", "Voir engle.com", "Voir eister.de")
        for (texte in restants) {
            assertWithMessage(texte).that(usurpation(texte)).isTrue()
        }
    }

    @Test fun `les trois regles sans chiffre`() {
        val faute = SmishingDetector::estUneFauteSansChiffre
        // `l` pour `i`, la seule faute admise sur un nom court, et sur un nom trop commun.
        assertThat(faute("lnps", "inps")).isTrue()
        assertThat(faute("lmpots", "impots")).isTrue()
        // Un nom de cinq lettres est court ; à six, une lettre du nom répétée suffit.
        assertThat(faute("amelli", "ameli")).isFalse()
        assertThat(faute("paypall", "paypal")).isTrue()
        // Une lettre du nom répétée, pas une lettre étrangère.
        assertThat(faute("correros", "correos")).isTrue()
        assertThat(faute("corretos", "correos")).isFalse()
        // Une lettre double réduite, pas une lettre simple retirée.
        assertThat(faute("colisimo", "colissimo")).isTrue()
        assertThat(faute("corres", "correos")).isFalse()
        // Aucune autre lettre remplacée qu'un `n` pour un `m`, aucune faute double.
        assertThat(faute("nubamk", "nubank")).isTrue()
        assertThat(faute("connerzbank", "commerzbank")).isFalse()
        // Deux lettres VOISINES inversées ; ni éloignées, ni deux lettres voisines remplacées.
        assertThat(faute("payapl", "paypal")).isTrue()
        assertThat(faute("ppyaal", "paypal")).isFalse()
        assertThat(faute("payqzl", "paypal")).isFalse()
        // Le nom lui-même n'est pas une faute.
        assertThat(faute("paypal", "paypal")).isFalse()
        assertThat(faute("lacoste", "laposte")).isFalse()
        assertThat(faute("cortes", "correos")).isFalse()
        // Les bords : la première lettre, la dernière, telles quelles (`l` pour `i` ne vaut qu'au nom entier).
        assertThat(faute("aposte", "laposte")).isFalse()
        assertThat(faute("laposta", "laposte")).isFalse()
        assertThat(faute("iapooste", "laposte")).isFalse()
        // Une faute admise ailleurs ne l'est plus si elle touche un bord : inversion, `n` pour `m`.
        assertThat(faute("apypal", "paypal")).isFalse()
        assertThat(faute("paypla", "paypal")).isFalse()
        assertThat(faute("mubank", "nubank")).isFalse()
        // Les noms trop communs restent hors de la règle des noms longs.
        assertThat(faute("impotts", "impots")).isFalse()
        assertThat(faute("postnnl", "postnl")).isFalse()
    }
}
