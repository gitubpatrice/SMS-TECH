package com.filestech.sms

import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * La faute de frappe SANS CHIFFRE sur un nom officiel ([SmishingDetector.estUneFauteSansChiffre]), 2026-12-02.
 *
 * Un audit adverse a essayé 328 domaines et mots légitimes : 59 étaient lus comme l'usurpation d'un nom officiel,
 * `amelie.fr`, `inpi.fr`, `enelx.com`, `deutsche-post.de` ou `unicred.com.br` parmi eux. Il en reste six, écrits
 * plus bas comme des coûts. Les usurpations que la règle voyait, elle les voit toujours, sauf celles qui sont
 * écrites ici comme perdues.
 */
class SmishingVraisDomainesTest {

    private fun usurpation(texte: String): Boolean =
        SmishingReason.TyposquattedDomain in SmishingDetector.analyze(texte).reasons

    @Test fun `les vrais domaines releves par l audit ne sont plus des usurpations`() {
        val vrais = listOf(
            "unicred.com.br", // unicredit
            "inpi.fr", "procedures.inpi.fr", "inpe.br", // inps
            "enelx.com", "enem.inep.gov.br", "anel.com.br", // enel
            "amelie.fr", "www.amelie.fr", // ameli
            "evry.fr", // evri
            "dvsa.gov.uk", // dvla
            "flow.microsoft.com", "reflow.com", // eflow
            "deutsche-post.de", "www.deutsche-post.de", // deutschepost : le vrai domaine de la poste allemande
            "correio.ufsc.br", "webmail.correio.br", "torres.es", "cortes.es", // correos
            "paypay.ne.jp", // paypal
            "sparkassen.de", // sparkasse
        )
        for (domaine in vrais) {
            assertWithMessage(domaine).that(usurpation("Voir $domaine")).isFalse()
        }
    }

    @Test fun `un mot apres un point sans espace n est pas un domaine usurpe`() {
        // « Está correto.Obrigado » : la phrase oublie l'espace, et `correto.obrigado` a la forme d'un domaine.
        val mots = listOf(
            "correio", "correto", "correta", "cortes", "correr", "correu", "correm", "cores", "corpos", "torres",
            "corredor", "laposta", "lapost", "lepost", "endes", "bradesc", "unicred", "unicredito", "amelia",
            "amelie", "inns", "inks", "imps", "ings", "crib", "bava", "enol", "anel", "enem", "sparkassen",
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
            "c0rre0s.es",
            // Sans chiffre, UNE faute à l'intérieur d'un nom de six lettres ou plus.
            "correros.es", "colisimo.fr", "colisssimo.fr", "paypall.com", "lapooste.fr", "bnparibas.fr",
            "boursorrama.com", "sparkase.de", "commerzbnk.de", "posteitalianne.it", "intesasanpaollo.com",
            "unicreddit.it", "belastingdiennst.nl", "bradezco.com.br", "bradescco.com.br", "nubamk.com.br",
            "royalmall.com", "postofice.co.uk", "chronoposst.fr", "mercadolivfe.com.br", "agenziaentrrate.it",
            "societegenerrale.fr", "iberdrolla.es", "caixabamk.es", "agenciatributarla.es", "seg-soclal.es",
            // `l` pour `i`, y compris sur un nom court ou un nom trop commun ; `analyze` met `I` en minuscule.
            "lnps.it", "amell.fr", "paypai.com", "creditagrlcole.fr", "evrl.com", "dvia.co.uk", "cjlb.nl",
            "lmpots.gouv.fr", "dlgid.nl", "eIster.de",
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
        // Perdu : deux fautes sans chiffre, un bord touché, une autre lettre qu'un `l` sur un nom court, et le nom
        // exact hors de son pays (comme `paypal.be`, que la règle n'a jamais signalé).
        val perdus = listOf(
            "papyal.com", "paypla.com", "colsisimo.fr", "rnercadolivre.com.br", "aypal.com", "paypa.com",
            "colissim.fr", "mypaypal.com", "agenziaentrata.it", "lapost.fr", "amelli.fr", "deutsche-post.com",
        )
        for (domaine in perdus) {
            assertWithMessage(domaine).that(usurpation("Voir $domaine")).isFalse()
        }
        // Reste vu : une faute intérieure sur un nom long, la forme même d'une usurpation. `correas` (des courroies),
        // `corres` (tu cours), `coreos`, `correus` (la poste en catalan) contre `correos` ; `papal` contre `paypal`.
        val restants = listOf("Voir correas.es", "Ok.corres.ok", "Ok.coreos.ok", "Ok.correus.ok", "Ok.papal.ok")
        for (texte in restants) {
            assertWithMessage(texte).that(usurpation(texte)).isTrue()
        }
    }

    @Test fun `les trois regles sans chiffre`() {
        val faute = SmishingDetector::estUneFauteSansChiffre
        // `l` pour `i`, la seule faute admise sur un nom court, et sur un nom trop commun.
        assertThat(faute("lnps", "inps")).isTrue()
        assertThat(faute("lmpots", "impots")).isTrue()
        // Un nom de cinq lettres est court ; à six, une faute intérieure suffit.
        assertThat(faute("amelli", "ameli")).isFalse()
        assertThat(faute("paypall", "paypal")).isTrue()
        // Les bords : la première lettre, la dernière, comparées à `l` pour `i` près.
        assertThat(faute("aposte", "laposte")).isFalse()
        assertThat(faute("laposta", "laposte")).isFalse()
        assertThat(faute("paypaii", "paypal")).isTrue()
        // Une seule faute : à deux, même entre les mêmes bords, c'est un autre mot.
        assertThat(faute("cortes", "correos")).isFalse()
        // Les noms trop communs restent hors de la faute intérieure.
        assertThat(faute("imports", "impots")).isFalse()
        assertThat(faute("postal", "postnl")).isFalse()
    }
}
