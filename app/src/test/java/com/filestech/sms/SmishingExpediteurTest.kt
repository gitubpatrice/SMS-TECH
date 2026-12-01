package com.filestech.sms

import com.filestech.sms.domain.smishing.Expediteur
import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * 2026-12-01 — **l'expéditeur dans la décision** (décision de Patrice, « avec l'entre-deux » pour les contacts).
 *
 * Les mots de PROMOTION (« dernière chance », « vos points expirent ») ne comptent plus comme urgence quand le SMS vient
 * d'un émetteur commercial identifié (numéro court, nom) et n'a pour second indice qu'un lien raccourci, ni jamais quand
 * il vient d'un contact. Les mots de menace, les faux domaines et les numéros surtaxés comptent toujours.
 */
class SmishingExpediteurTest {

    private fun alerte(corps: String, expediteur: Expediteur) =
        SmishingDetector.analyze(corps, expediteur = expediteur).shouldWarn

    // ──────────────── Le type de l'expéditeur, lu sur l'adresse ────────────────

    @Test fun `le type de l expediteur se lit sur l adresse`() {
        assertThat(Expediteur.de("AMELI", estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
        assertThat(Expediteur.de("LIVELO", estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
        assertThat(Expediteur.de("38000", estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
        assertThat(Expediteur.de("27182", estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
        assertThat(Expediteur.de("+33612345678", estUnContact = false)).isEqualTo(Expediteur.NUMERO)
        assertThat(Expediteur.de("+55 11 91234-5678", estUnContact = false)).isEqualTo(Expediteur.NUMERO)
        assertThat(Expediteur.de("0612345678", estUnContact = false)).isEqualTo(Expediteur.NUMERO)
        // Sept chiffres, vide, forme inattendue : on ne tranche pas.
        assertThat(Expediteur.de("1234567", estUnContact = false)).isEqualTo(Expediteur.INCONNU)
        assertThat(Expediteur.de("", estUnContact = false)).isEqualTo(Expediteur.INCONNU)
        assertThat(Expediteur.de(null, estUnContact = false)).isEqualTo(Expediteur.INCONNU)
        assertThat(Expediteur.de("#31#", estUnContact = false)).isEqualTo(Expediteur.INCONNU)
        // Le contact l'emporte, quelle que soit la forme de l'adresse.
        assertThat(Expediteur.de("+33612345678", estUnContact = true)).isEqualTo(Expediteur.CONTACT)
        assertThat(Expediteur.de("AMELI", estUnContact = true)).isEqualTo(Expediteur.CONTACT)
    }

    @Test fun `seul un vrai nom ou un vrai numero court est commercial`() {
        // Un nom d'expéditeur tient en onze caractères (3GPP TS 23.040).
        for (nom in listOf("SFR 123", "DHL Express", "PostNL", "La-Poste", "Free")) {
            assertWithMessage(nom).that(Expediteur.de(nom, estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
        }
        // Audit adverse du 2026-12-01 : une lettre ne fait pas un nom. Ces adresses gardent le comportement d'avant.
        val pasDesNoms = listOf(
            "scam123@icloud.com", // MMS envoyé depuis une adresse e-mail
            "a@b.fr", // une adresse e-mail courte : la longueur ne suffit pas, les signes l'écartent
            "+33612345678/TYPE=PLMN", // adresse d'un MMS importé du fournisseur, non nettoyée
            "tel:+33612345678",
            "Credit Agricole Info", // plus de onze caractères : pas une adresse de SMS
            "+12345", // un indicatif : pas un numéro court
        )
        for (adresse in pasDesNoms) {
            assertWithMessage(adresse).that(Expediteur.de(adresse, estUnContact = false)).isEqualTo(Expediteur.INCONNU)
        }
        // Une marque de sens invisible (U+200E) devant un numéro court ne le rend pas inconnu.
        assertThat(Expediteur.de("\u200E38000", estUnContact = false)).isEqualTo(Expediteur.COMMERCIAL)
    }

    // ──────────────── Les promotions d'un émetteur commercial ────────────────

    /** Les cinq faux positifs restants de l'audit du portugais du Brésil, et leurs équivalents ailleurs. */
    private val promotions = listOf(
        "Última chance! Frete grátis em todo o site até meia-noite. Aproveite: https://bit.ly/3BlackFriday",
        "Ultima chance: -30% su tutto fino a mezzanotte! Scopri le offerte: https://bit.ly/3SaldiTop",
        "¡Última chance! Hasta 40% OFF en Hot Sale, solo hoy: https://bit.ly/HotSaleAR",
        "Seus pontos expiram em 31/12. Troque por produtos ou milhas: https://bit.ly/MeusPontos",
        "Livelo: 2.000 pontos vão expirar em 31/12. Troque agora: https://bit.ly/livelo-troca",
        "Dernière chance : -50 % sur tout le site jusqu'à minuit, https://bit.ly/soldes",
        "Letzte Chance: 30 % auf alles, nur heute. https://bit.ly/sale",
        "Limited time: 2 for 1 on all pizzas tonight, https://bit.ly/pizza",
    )

    @Test fun `une promotion d un emetteur commercial avec un lien raccourci n alerte plus`() {
        for (corps in promotions) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.COMMERCIAL)).isFalse()
        }
    }

    @Test fun `la meme promotion d un numero ordinaire alerte toujours - c est la forme de l arnaque`() {
        for (corps in promotions) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.NUMERO)).isTrue()
        }
        // Les mêmes points, d'un numéro de mobile ordinaire : la forme d'une campagne d'arnaque.
        assertThat(alerte("Seus pontos expiram hoje! Resgate em https://tinyurl.com/abc12", Expediteur.NUMERO)).isTrue()
    }

    @Test fun `un expediteur inconnu se comporte exactement comme avant`() {
        for (corps in promotions) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.INCONNU)).isTrue()
            assertWithMessage(corps).that(SmishingDetector.analyze(corps).shouldWarn).isTrue()
        }
    }

    @Test fun `d un emetteur commercial, une promotion avec un faux domaine ou un numero surtaxe alerte toujours`() {
        // Des promotions (une remise) : sans elle, la dernière chance serait une menace et ne testerait rien ici.
        val fauxDomaine = "Mercado Livre: última chance, 50% OFF! Confirme em mercad0livre.com"
        assertThat(alerte(fauxDomaine, Expediteur.COMMERCIAL)).isTrue()
        assertThat(alerte("Dernière chance -50 % : rappelez le 0899 12 34 56", Expediteur.COMMERCIAL)).isTrue()
    }

    @Test fun `d un emetteur commercial, une menace alerte toujours - un nom peut etre usurpe`() {
        val bradesco = "Bradesco: sua conta foi bloqueada. Regularize em https://bit.ly/3xYz"
        assertThat(alerte(bradesco, Expediteur.COMMERCIAL)).isTrue()
        val colis = "Colis bloqué : frais de livraison non payés. Régulariser : https://bit.ly/3xY9z2"
        assertThat(alerte(colis, Expediteur.COMMERCIAL)).isTrue()
        // Une menace ET une promotion : la menace l'emporte.
        assertThat(alerte("Dernière chance -50 % : votre compte bloqué, https://bit.ly/3xYz", Expediteur.COMMERCIAL))
            .isTrue()
    }

    @Test fun `une derniere chance SANS remise reste une menace, quel que soit l expediteur`() {
        // Audit adverse du 2026-12-01 : la formule d'un faux avis, envoyé sous le nom usurpé d'une enseigne.
        val fauxAvis = listOf(
            "Chronopost : dernière chance pour récupérer votre colis, reprogrammez la livraison : https://bit.ly/3kPz",
            "DHL: Letzte Chance, Ihr Paket abzuholen. Termin wählen: https://bit.ly/3kPz",
            "ING: laatste kans om uw nieuwe bankpas te activeren: https://bit.ly/3kPz",
            "Poste Italiane: ultima possibilità per ritirare il pacco: https://bit.ly/3kPz",
            "Correos: última oportunidad para recoger su paquete: https://bit.ly/3kPz",
            "Correios: última chance para retirar sua encomenda: https://bit.ly/3kPz",
            // Les arnaques de `SmishingDetectorTest` (« les arnaques restent vues »).
            "Letzte Chance: bestätigen Sie unter https://bit.ly/3xYz",
            "Laatste kans: bevestig via https://bit.ly/3xYz",
            "Ultima possibilità: confermi su https://bit.ly/3xYz",
            "Última oportunidad: confirme en https://bit.ly/3xYz",
            "Última chance: confirme em https://bit.ly/3xYz",
            "Allerletzte Chance: Ihre Prämie verfällt heute. https://bit.ly/3xYz",
            "Allerlaatste kans: claim uw cadeau via https://bit.ly/3xYz",
        )
        for (corps in fauxAvis) {
            for (expediteur in Expediteur.entries) {
                assertWithMessage("$expediteur : $corps").that(alerte(corps, expediteur)).isTrue()
            }
        }
    }

    @Test fun `ce qui fait une remise, et ce qui n en fait pas`() {
        // Une remise : la dernière chance devient une promotion, muette d'un émetteur commercial.
        val remises = listOf(
            "Dernière chance : -50\u00A0% sur tout le site, https://bit.ly/x", // espace insécable, à la française
            "Dernière chance : -50\u202F% sur tout le site, https://bit.ly/x", // espace fine insécable
            "Última chance: R$ 50 OFF na sua compra, https://bit.ly/x",
            "Dernière chance : les soldes finissent dimanche, https://bit.ly/x",
            "Letzte Chance: versandkostenfrei bestellen, https://bit.ly/x",
            "Última chance: frete grátis no site, https://bit.ly/x",
        )
        for (corps in remises) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.COMMERCIAL)).isFalse()
        }
        // Pas une remise : un chiffre sans %, « off » au début d'un mot (« 2 offene »), « off » sans montant.
        val pasDeRemise = listOf(
            "Dernière chance : 50 colis en attente, https://bit.ly/x",
            "Letzte Chance: 2 offene Rechnungen, zahlen Sie unter https://bit.ly/x",
            "Dernière chance avant que votre ligne passe en mode off : https://bit.ly/x",
            "Última chance: retire 3 encomendas em https://bit.ly/x",
        )
        for (corps in pasDeRemise) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.COMMERCIAL)).isTrue()
        }
    }

    // ──────────────── L'entre-deux pour les contacts ────────────────

    @Test fun `d un contact, une promotion ne compte jamais`() {
        for (corps in promotions) {
            assertWithMessage(corps).that(alerte(corps, Expediteur.CONTACT)).isFalse()
        }
        // Même avec un faux domaine : il reste seul indice.
        assertThat(alerte("Última chance! 50% OFF, olha isso: mercad0livre.com", Expediteur.CONTACT)).isFalse()
    }

    @Test fun `d un contact, une menace ou deux vrais indices alertent toujours`() {
        assertThat(alerte("Compte suspendu, régularisez : https://bit.ly/3xYz", Expediteur.CONTACT)).isTrue()
        assertThat(alerte("Regarde : https://bit.ly/3xYz paypa1.com", Expediteur.CONTACT)).isTrue()
    }

    @Test fun `le bandeau ne cite jamais une urgence qui n a pas compte`() {
        val verdict = SmishingDetector.analyze(
            "Mercado Livre: última chance, 50% OFF! Veja em mercad0livre.com https://bit.ly/x",
            expediteur = Expediteur.CONTACT,
        )
        assertThat(verdict.reasons).doesNotContain(SmishingReason.UrgencyKeyword)
        assertThat(verdict.reasons).containsExactly(SmishingReason.UrlShortener, SmishingReason.TyposquattedDomain)
    }

    @Test fun `limited time n est pas dans unlimited time`() {
        assertThat(SmishingDetector.analyze("Unlimited time on our servers: https://bit.ly/x").reasons)
            .doesNotContain(SmishingReason.UrgencyKeyword)
    }
}
