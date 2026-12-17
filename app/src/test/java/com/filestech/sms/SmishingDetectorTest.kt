package com.filestech.sms

import com.filestech.sms.domain.smishing.Expediteur
import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * v1.11.0 — Sujet 3 : tests garde-régression du détecteur anti-smishing.
 *
 * **Priorité doctrine** : on minimise les FAUX POSITIFS (un SMS légitime
 * de la banque ou des impôts NE DOIT PAS afficher de bandeau rouge). Le
 * seuil par défaut est calibré à 2 heuristiques positives — un seul
 * indicateur suspect ne suffit jamais.
 */
class SmishingDetectorTest {

    // ──────────────── Cas véritables : DOIVENT trigger ────────────────

    @Test fun `colissimo phishing typique (typosquatting + urgence + URL shortener)`() {
        val body = "Votre colis est bloqué ! Frais de livraison non payés. " +
            "Régulariser sous 24h : https://bit.ly/3xY9z2 colissimo-track.fr"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
        assertThat(verdict.reasons).contains(SmishingReason.UrlShortener)
    }

    @Test fun `fake impots avec typosquatting et urgence`() {
        val body = "Vous avez des impôts impayés. Régularisez sur https://1mpots.gouv.fr/payer " +
            "avant minuit pour éviter la majoration."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `numero premium plus mot urgence trigger`() {
        val body = "URGENT : votre compte est suspendu. Rappelez le 0899 12 34 56 immédiatement."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.PremiumNumber)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `URL shortener plus typosquatting trigger`() {
        val body = "Mettre à jour vos coordonnées paypa1.fr/update via http://t.co/abc1"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.UrlShortener)
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
    }

    @Test fun `scam Amazon EN avec urgence et shortener`() {
        val body = "Your account has been locked. Verify your identity now: https://bit.ly/3xyZ"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.UrlShortener)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    // ──────────────── Faux positifs FR : NE DOIVENT PAS trigger ────────────────

    @Test fun `SMS de la banque officiel sans typosquatting`() {
        val body = "Crédit Agricole : votre virement de 500€ vers Marie a bien été enregistré."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isFalse()
    }

    @Test fun `SMS impots officiel avec domaine exact`() {
        val body = "Service des impôts : votre avis 2024 est disponible sur https://impots.gouv.fr"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isFalse()
    }

    @Test fun `SMS quotidien sans indicateurs`() {
        val body = "Salut, on se voit ce soir au cinéma à 20h ?"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isFalse()
        assertThat(verdict.score).isEqualTo(0)
    }

    @Test fun `un seul mot urgent isole ne trigger pas (1 heuristique sous seuil)`() {
        // Seuil = 2, donc une seule heuristique positive ne suffit pas.
        val body = "Urgent : tu peux me rappeler quand tu peux ?"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isFalse()
        assertThat(verdict.score).isEqualTo(1)
        assertThat(verdict.reasons).containsExactly(SmishingReason.UrgencyKeyword)
    }

    @Test fun `un seul shortener isole ne trigger pas`() {
        val body = "Regarde cette vidéo trop drôle : https://bit.ly/abcXY"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isFalse()
        assertThat(verdict.score).isEqualTo(1)
    }

    @Test fun `numero mobile FR 06 ne trigger pas premium`() {
        val body = "Rappelle-moi au 06 12 34 56 78 dès que tu peux."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.reasons).doesNotContain(SmishingReason.PremiumNumber)
    }

    @Test fun `numero vert 0800 ne trigger pas premium`() {
        val body = "Pour assistance gratuite, appelez le 0800 123 456 (numéro vert)."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.reasons).doesNotContain(SmishingReason.PremiumNumber)
    }

    @Test fun `domaine ameli officiel ne trigger pas typosquatting`() {
        val body = "Votre attestation est disponible sur https://ameli.fr/connexion"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.reasons).doesNotContain(SmishingReason.TyposquattedDomain)
    }

    @Test fun `colissimo officiel ne trigger pas typosquatting`() {
        val body = "Votre colis sera livré demain. Suivez-le sur https://colissimo.fr"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.reasons).doesNotContain(SmishingReason.TyposquattedDomain)
    }

    @Test fun `body vide retourne score zero`() {
        val verdict = SmishingDetector.analyze("")
        assertThat(verdict.score).isEqualTo(0)
        assertThat(verdict.shouldWarn).isFalse()
    }

    @Test fun `body blanc retourne score zero`() {
        val verdict = SmishingDetector.analyze("    \n\n   ")
        assertThat(verdict.score).isEqualTo(0)
        assertThat(verdict.shouldWarn).isFalse()
    }

    // ──────────────── Levenshtein helper ────────────────

    @Test fun `levenshteinAtMost detects 1-char substitution`() {
        // impots vs 1mpots → distance 1 (substitution).
        assertThat(SmishingDetector.levenshteinAtMost("1mpots", "impots", 2)).isTrue()
    }

    @Test fun `levenshteinAtMost detects 2-char substitution`() {
        // paypal vs paypa1 → distance 1. paypa11 → distance 2.
        assertThat(SmishingDetector.levenshteinAtMost("paypa1", "paypal", 2)).isTrue()
        assertThat(SmishingDetector.levenshteinAtMost("paypa11", "paypal", 2)).isTrue()
    }

    @Test fun `levenshteinAtMost rejects distance over 2`() {
        // ameli vs amazone → distance 4 (a→a, m→m, e→a, l→z, i→o, _→n, _→e).
        assertThat(SmishingDetector.levenshteinAtMost("amazone", "ameli", 2)).isFalse()
    }

    @Test fun `levenshteinAtMost handles identical strings`() {
        assertThat(SmishingDetector.levenshteinAtMost("impots", "impots", 2)).isTrue()
    }

    @Test fun `levenshteinAtMost handles empty strings`() {
        assertThat(SmishingDetector.levenshteinAtMost("", "abc", 2)).isFalse()
        assertThat(SmishingDetector.levenshteinAtMost("", "ab", 2)).isTrue()
        assertThat(SmishingDetector.levenshteinAtMost("", "", 0)).isTrue()
        // v1.11.0 audit Q2 — cas symétrique (n=3, m=0) couvre la branche
        // `if (m == 0) return n <= maxDistance` non testée auparavant.
        assertThat(SmishingDetector.levenshteinAtMost("abc", "", 2)).isFalse()
        assertThat(SmishingDetector.levenshteinAtMost("ab", "", 2)).isTrue()
    }

    // ──────────────── Sécurité : cap de longueur ────────────────

    @Test fun `body extremement long ne fait pas crasher (cap 1000c)`() {
        val huge = "urgent paypal " + "a".repeat(10_000)
        val verdict = SmishingDetector.analyze(huge)
        // Le corps est cappé en interne mais l'analyse reste valide.
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    // ════════════════ v1.28.12 — les trois pays livrés avec les trois langues ════════════════
    //
    // Avant cette version, les trois listes (mots d'urgence, numéros surtaxés, domaines
    // officiels) ne connaissaient que la France. La version allemande de l'application
    // ANNONÇAIT pourtant détecter « e1ster.de » — alors qu'elster.de n'était nulle part.
    // Les cas ci-dessous auraient tous été manqués en silence.

    @Test fun `arnaque ALLEMANDE - elster usurpe, mot d urgence allemand`() {
        val body = "Dringend: Ihre Steuererklärung. Konto gesperrt. " +
            "Jetzt bestätigen: https://e1ster.de/login"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `arnaque ALLEMANDE - numero surtaxe 0900 plus urgence`() {
        val body = "Ihr Paket konnte nicht zugestellt werden. Rufen Sie 0900 123456 an."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.PremiumNumber)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `arnaque ITALIENNE - agence des impots usurpee, urgence italienne`() {
        val body = "Conto bloccato. Verifichi i suoi dati su agenziaentrata.gov.it " +
            "tramite https://bit.ly/9aZ1"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
        assertThat(verdict.reasons).contains(SmishingReason.UrlShortener)
    }

    @Test fun `arnaque ITALIENNE - numero surtaxe 899 plus urgence`() {
        val body = "Pacco in attesa di spese doganali. Chiami subito 899 123 456."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.PremiumNumber)
    }

    @Test fun `arnaque ESPAGNOLE - correos usurpe, urgence espagnole`() {
        val body = "Paquete retenido. Tarjeta bloqueada. Confirme sus datos en correros.es"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `arnaque ESPAGNOLE - numero surtaxe 806 plus urgence`() {
        val body = "Cuenta suspendida. Llame al 806 123 456 inmediatamente."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.PremiumNumber)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    // ════════════════ 2026-12 — le néerlandais ════════════════

    @Test fun `arnaque NEERLANDAISE - DigiD usurpe, mot d urgence neerlandais`() {
        val body = "Uw DigiD verloopt vandaag. Verifieer uw gegevens via https://d1gid.nl/verlengen"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `arnaque NEERLANDAISE - banque usurpee, compte bloque`() {
        val body = "Rabobank: uw rekening is geblokkeerd na een verdachte transactie. " +
            "Ga naar rab0bank.nl"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.TyposquattedDomain)
    }

    @Test fun `arnaque NEERLANDAISE - colis plus lien raccourci`() {
        val body = "PostNL: uw pakket kon niet worden bezorgd. Plan opnieuw in: https://bit.ly/3xYz"
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.shouldWarn).isTrue()
        assertThat(verdict.reasons).contains(SmishingReason.UrlShortener)
        assertThat(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
    }

    @Test fun `arnaque NEERLANDAISE - le 0900 a sept chiffres est lu par le motif allemand`() {
        val body = "Laatste kans om uw prijs te claimen. Bel 0900 1234567."
        val verdict = SmishingDetector.analyze(body)
        assertThat(verdict.reasons).contains(SmishingReason.PremiumNumber)
        assertThat(verdict.shouldWarn).isTrue()
    }

    @Test fun `SMS neerlandais legitimes - rien ne rougit`() {
        val legitimes = listOf(
            "Hoi, zien we elkaar om 18 uur op het station? Tot straks!",
            // Le prélèvement automatique : « incasso » n'est PAS dans la liste.
            "De automatische incasso van uw energierekening wordt op 28 november afgeschreven.",
            "PostNL: uw pakket ligt klaar bij het afhaalpunt. Bekijk het op postnl.nl",
            "Uw DigiD sms-code is 482913. Deel deze code met niemand.",
            "Belastingdienst: uw aangifte is ontvangen. Kijk op belastingdienst.nl",
            "Bel me even op 06 12345678",
        )
        for (body in legitimes) {
            assertThat(SmishingDetector.analyze(body).shouldWarn).isFalse()
        }
    }

    /**
     * L'audit adverse du 2026-12-01 sur l'ajout du néerlandais : des SMS que de vrais expéditeurs
     * envoient, et qui affichaient tous un bandeau. Les mots néerlandais n'étaient le plus souvent
     * que le PREMIER indice ; le second venait d'une règle déjà là, qui mordait sur un format
     * néerlandais, belge ou suisse :
     *  - 088 est la plage des numéros d'entreprise aux Pays-Bas (Rabobank, DigiD, ANWB), au tarif
     *    normal — et le motif français le lisait comme un « 08 8x » surtaxé, que l'ARCEP ne
     *    classe pas comme tel (surtaxés : 081, 082, 089) ;
     *  - `postnl` est à distance 2 de `post` : post.ch, post.at, post.lu, et de `portal` ;
     *  - un code postal 3200-3699 (Utrecht, Dordrecht, Hasselt, Thun) suivi du nom de la ville
     *    était lu comme un numéro court surtaxé français ;
     *  - « actie vereist » vit dans « transactie vereist » et dans « geen actie vereist ».
     */
    @Test fun `audit du neerlandais - SMS legitimes qui rougissaient`() {
        val legitimes = listOf(
            "Rabobank: we hebben een verdachte transactie op uw rekening tegengehouden. " +
                "Was u dit niet? Bel ons direct op 088 722 67 67.",
            "Uw DigiD-account is geblokkeerd na 5 foute pogingen. Hulp nodig? " +
                "Bel de DigiD helpdesk: 088 123 6555.",
            "Uw bankpas verloopt eind december. U ontvangt automatisch een nieuwe pas. " +
                "Vragen? Bel 088 722 67 67.",
            "Die Post: Ihr Paket konnte nicht zugestellt werden. Abholung bis 12.12. " +
                "in Ihrer Filiale. Details: post.ch/sendungen",
            "La Poste Suisse : votre colis en attente au guichet jusqu’au 12.12. Suivi : service.post.ch",
            "Verdachte inlogpoging op je Microsoft-account. Was jij dit niet? " +
                "Wijzig je wachtwoord via portal.office.com",
            "DHL: je pakket kon niet worden bezorgd. Het ligt klaar bij DHL ServicePoint, " +
                "Biltstraat 50, 3572 BD Utrecht.",
            "DHL: uw pakket kon niet worden geleverd. Afhalen kan bij DHL ServicePoint, " +
                "Kempische Steenweg 10, 3500 Hasselt.",
            "Ihr Paket konnte nicht zugestellt werden. Abholung: Postfiliale, Bahnhofstrasse 1, 3600 Thun",
            "Deze transactie vereist uw akkoord in de app. Uw code: 3418",
            "Je abonnement wordt automatisch verlengd, geen actie vereist. " +
                "Meer info: https://bit.ly/abo-info",
            "Bedankt voor je bestelling! Je pakket wordt binnen 24 uur verzonden. " +
                "Volg het hier: https://bit.ly/3Ab9xY",
            "Verifieer je telefoonnummer met code 3471. Deel deze code met niemand.",
        )
        val rougis = legitimes.filter { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()
    }

    /** Ce que les correctifs de l'audit ne doivent PAS perdre. */
    @Test fun `audit du neerlandais - les vraies usurpations restent vues`() {
        val arnaques = listOf(
            "PostNL: uw pakket kon niet worden bezorgd. Betaal de verzendkosten op p0stnl.nl",
            "PostNL: uw pakket kon niet worden bezorgd. Ga naar postnl.top",
            "Uw DigiD verloopt vandaag. Verifieer uw gegevens via https://d1gid.nl/verlengen",
            "Action immédiate requise : rappelez le 0899 12 34 56 pour éviter la facturation.",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
    }

    /**
     * Les défauts que l'audit du néerlandais a vus AILLEURS, déjà présents avant lui, et corrigés
     * le 2026-12-01 :
     *  - un numéro de Munich (089) ou de l'indicatif allemand 081x, écrit indicatif + abonné,
     *    était lu comme un surtaxé français ;
     *  - « action requise », « azione richiesta », « acción requerida », « action immédiate »
     *    vivent dans « trans**action requise** », et la négation (« aucune action requise »)
     *    les déclenchait aussi ;
     *  - « läuft ab » est aussi « court à partir de » : « Die Abholfrist läuft ab morgen » ;
     *  - les vrais domaines de la poste brésilienne (`correios`) et de la sécurité sociale
     *    brésilienne (`inss`) étaient à une lettre de `correos` et d'`inps` ;
     *  - `abnamro.app.link`, un lien d'application (Branch), était lu comme le nom exact d'une
     *    banque sur un domaine de tête jetable.
     */
    @Test fun `defauts preexistants - SMS legitimes qui rougissaient`() {
        val legitimes = listOf(
            "Dringend: Bitte rufen Sie uns an unter 089 1234567. Ihre Hausverwaltung",
            "Dringend! Rückruf erbeten unter 0811 123456.",
            "Paiement reçu, aucune action requise. Détails : https://bit.ly/3xYz",
            "Virement : transaction immédiate effectuée. Suivi : https://bit.ly/3xYz",
            "Votre transaction requise par le notaire est validée : https://bit.ly/3xYz",
            "Pagamento ricevuto, nessuna azione richiesta. Dettagli: https://bit.ly/3xYz",
            "La transazione richiesta è stata completata: https://bit.ly/3xYz",
            "Pago recibido, ninguna acción requerida. Detalles: https://bit.ly/3xYz",
            "Die Abholfrist läuft ab morgen 7 Tage. Details: https://bit.ly/3xYz",
            "URGENTE: sua encomenda aguarda retirada. Acompanhe em rastreamento.correios.com.br",
            "INSS: urgente, seu extrato está disponível em meu.inss.gov.br",
            "ABN AMRO: laatste kans! Download de app via abnamro.app.link/kerst",
        )
        val rougis = legitimes.filter { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()
    }

    /** Ce que ces correctifs ne doivent PAS perdre. */
    @Test fun `defauts preexistants - les vraies arnaques restent vues`() {
        val arnaques = listOf(
            "Action requise sur votre compte : https://bit.ly/3xYz",
            "Azione richiesta sul suo conto: https://bit.ly/3xYz",
            "Acción requerida en su cuenta: https://bit.ly/3xYz",
            "Ihr Konto läuft ab! Jetzt verlängern: https://bit.ly/3xYz",
            "Appelez vite le 08 99 12 34 56, action immédiate requise.",
            "Dernière chance : rappelez le 0899 123 456.",
            "Dringend! Rufen Sie 0900 1234567 an.",
            "URGENTE: taxa pendente, pague em c0rreios.com.br",
            "Ihr Paket konnte nicht zugestellt werden: paypal.top",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
    }

    // ──────────────── Portugais du Brésil (2026-12-01) ────────────────

    /** Les campagnes brésiliennes courantes : banque, Receita, Correios, points, token, INSS. */
    @Test fun `bresil - les arnaques courantes sont vues`() {
        val arnaques = listOf(
            "Bradesco: sua conta foi bloqueada. Regularize em https://bit.ly/3xYz",
            "Nubank: compra suspeita de R$ 1.890,00. Confirme em nubamk.com",
            "Correios: sua encomenda foi taxada. Pague a taxa em correios-rastreio.com",
            "Receita Federal: CPF irregular. Regularize em https://bit.ly/3xYz",
            "Seus pontos expiram hoje! Resgate em https://tinyurl.com/abc12",
            "Caixa: seu token expira hoje. Atualize em c4ixa.com",
            "INSS: benefício suspenso. Atualize seus dados em inss-beneficio.com",
            "Mercado Livre: última chance! Confirme em mercad0livre.com",
            "URGENTE: ligue 0900 123 4567 para desbloquear seu cartão",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
    }

    /** Les vrais SMS de banques, de la poste et des services brésiliens restent sans bandeau. */
    @Test fun `bresil - les SMS legitimes ne rougissent pas`() {
        val legitimes = listOf(
            "Bradesco: compra aprovada no cartão final 1234, R$ 89,90, PADARIA. Não reconhece? Ligue 4002-0022.",
            "Nubank: identificamos uma compra suspeita no seu cartão. Responda SIM se foi você. nubank.com.br",
            "Correios: seu objeto está aguardando retirada. rastreamento.correios.com.br",
            "CAIXA: seu código de acesso é 123456. Não compartilhe.",
            "Serasa: Limpa Nome com até 99% de desconto, última chance! Acesse serasa.com.br",
            "Itaú: seu token foi ativado com sucesso. itau.com.br",
            "Mercado Livre: seu pacote chega hoje. Acompanhe em mercadolivre.com.br",
            // À UNE lettre de `mercadolivre`, avec un vrai mot d'urgence espagnol : sans `mercadolibre.com` dans la
            // liste, le site argentin ou mexicain réunissait deux indices.
            "Mercado Libre: última oportunidad, envío gratis solo hoy en mercadolibre.com",
            "DETRAN-SP: seu licenciamento está disponível em detran.sp.gov.br",
            "DETRAN-RJ: agende sua vistoria, última chance em detran.rj.gov.br",
            "Promoção de baixa temporada, última chance: baixa.com.br/ofertas",
            "Santander: sua fatura fecha amanhã. Última chance de pagar sem juros em santander.com.br",
        )
        val rougis = legitimes.filter { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()
    }

    /**
     * Audit adverse du 2026-12-01 sur l'élargissement brésilien : ces SMS légitimes rougissaient (mesuré sur une copie
     * Python ET un portage `java.util.regex`, puis ici sur le Kotlin).
     */
    @Test fun `bresil - audit adverse - les SMS legitimes qui rougissaient`() {
        val legitimes = listOf(
            // `nubank` à tolérance 2 attrapait toute banque en « xxbank » — sur ses propres alertes.
            "C6 Bank: compra suspeita de R$ 249,90 no cartão final 4321. Não reconhece? Acesse o app ou c6bank.com.br",
            "C6 Bank: seu cartão foi bloqueado conforme solicitado no app. Dúvidas: c6bank.com.br/ajuda",
            "Webank: abbiamo bloccato una transazione sospetta sulla tua carta. Verifica nell'app o su webank.it",
            "SNS: we zien een verdachte transactie op uw rekening. Was u dit niet? Log in via snsbank.nl",
            "Pibank: hemos detectado un intento de fraude con tu tarjeta. Revisa tus movimientos en pibank.es",
            "Barclays: we have blocked a payment. Verify your identity in the app or at bank.barclays.co.uk",
            // Le nom d'un organisme dans le CHEMIN d'un lien (un article de presse), pas dans son hôte.
            "Mãe, cuidado com o golpe da encomenda taxada! Leia: " +
                "https://g1.globo.com/economia/noticia/2026/12/01/correios-alertam-para-golpe-do-falso-rastreio.ghtml",
            "Pai, última chance pra prova de vida: " +
                "https://g1.globo.com/economia/noticia/2026/11/28/inss-prova-de-vida-prazo-final.ghtml",
            // « último aviso » : la formule ordinaire des relances, et un homographe espagnol.
            "Último aviso: sua fatura de novembro venceu. Evite a suspensão da linha, pague pelo app: https://bit.ly/2viaFatura",
            "Último aviso: tu factura vence mañana. Descárgala aquí: https://bit.ly/FacturaDic",
            // « token expira » est une sous-chaîne d'« expiration ».
            "Your token expiration is set to 30 days. Manage it at https://bit.ly/tok-settings",
            // Un téléphone écrit avec un point : « 3535 » n'est pas un numéro court surtaxé français.
            "Santander: transação suspeita no cartão final 1234. Não reconhece? Ligue 4004.3535",
            "Itaú: compra suspeita no cartão final 9876. Ligue para (11) 3535.1234 se não reconhecer.",
            // Défauts antérieurs que le portugais rend visibles : « expire » dans « expirem », et la banque
            // portugaise Crédito Agrícola à deux lettres de `credit-agricole`.
            "Use seus pontos antes que expirem: https://bit.ly/MeusPontos",
            "Crédito Agrícola: tentativa de fraude bloqueada. Detalhes em creditoagricola.pt",
            // Question posée à GPT et Gemini (2026-12-01) : l'AVANT-dernière chance n'est pas la dernière — et le
            // défaut existait dans les six langues, pas seulement en portugais.
            "Penúltima chance para garantir seu ingresso: https://bit.ly/IngressoRock",
            "Avant-dernière chance : -20 % sur tout le site, https://bit.ly/soldes",
            "Vorletzte Chance: 20 % auf alles, https://bit.ly/sale",
            "Voorlaatste kans: 20% korting, https://bit.ly/sale",
            "Penultima possibilità: -20% su tutto, https://bit.ly/saldi",
            "Penúltima oportunidad: 20% en todo, https://bit.ly/rebajas",
            "Avant dernière chance : -20 % sur tout le site, https://bit.ly/soldes",
            "Avant‑dernière chance : -20 % sur tout le site, https://bit.ly/soldes",
            "Dernière chance de voir l'expo ce dimanche ! Plan : https://goo.gl/maps/AbCd12",
            // `maps.app.goo.gl` est le partage de position de Google Maps : il ne cache aucune destination.
            "Última chance: liquidação de fim de ano só até sábado! Como chegar: https://maps.app.goo.gl/AbCd1234",
        )
        val rougis = legitimes.filter { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()
    }

    /** Ce que ces correctifs ne doivent pas perdre. */
    @Test fun `bresil - audit adverse - les arnaques restent vues`() {
        val arnaques = listOf(
            "Nubank: compra suspeita de R$ 1.890,00. Confirme em nubamk.com",
            "Seu token expirado: reative em https://bit.ly/3xYz",
            "Your password will expire today: https://bit.ly/3xYz",
            "Your account expired. Renew now: https://bit.ly/3xYz",
            "Votre abonnement expire ce soir : https://bit.ly/3xYz",
            "URGENTE: taxa pendente, pague em https://correios-taxa.com/pagar",
            "Appelez le 0899 12 34 56 : dernière chance.",
            // « aller- » RENFORCE la dernière chance (allemand, néerlandais).
            "Allerletzte Chance: Ihre Prämie verfällt heute. https://bit.ly/3xYz",
            "Allerlaatste kans: claim uw cadeau via https://bit.ly/3xYz",
            // La dernière chance elle-même reste un mot d'urgence, dans chaque langue.
            "Dernière chance : confirmez sur https://bit.ly/3xYz",
            "Letzte Chance: bestätigen Sie unter https://bit.ly/3xYz",
            "Laatste kans: bevestig via https://bit.ly/3xYz",
            "Ultima possibilità: confermi su https://bit.ly/3xYz",
            "Última oportunidad: confirme en https://bit.ly/3xYz",
            "Última chance: confirme em https://bit.ly/3xYz",
            "Ultima chance: confirme em https://bit.ly/3xYz",
            // Un vrai raccourcisseur Google reste un raccourcisseur.
            "URGENT : votre compte est suspendu, https://goo.gl/abc12",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
    }

    // ──────────────── Les contrôles négatifs : rien de légitime ne doit rougir ────────────────
    //
    // C'est ici que ce genre d'élargissement fait des dégâts. Trois listes de plus, c'est
    // trois fois plus d'occasions de coller un bandeau rouge sur un SMS parfaitement normal.

    @Test fun `les domaines officiels EXACTS des pays couverts ne sont jamais signales`() {
        val legitimes = listOf(
            "Votre avis est disponible sur impots.gouv.fr",
            "Ihre Rechnung finden Sie auf telekom.de",
            "La sua bolletta è su unicredit.it",
            "Su factura está en iberdrola.es",
            "Uw aanslag staat op belastingdienst.nl en mijn.digid.nl",
            "Bekijk uw boete op cjib.nl of uw pakket op postnl.nl",
            "Inloggen via rabobank.nl of abnamro.nl",
        )
        for (body in legitimes) {
            assertThat(SmishingDetector.analyze(body).reasons)
                .doesNotContain(SmishingReason.TyposquattedDomain)
        }
    }

    @Test fun `un SMS allemand parfaitement normal ne declenche rien`() {
        val body = "Hallo, wir sehen uns um 18 Uhr am Bahnhof. Bis später!"
        assertThat(SmishingDetector.analyze(body).shouldWarn).isFalse()
    }

    @Test fun `un SMS italien parfaitement normal ne declenche rien`() {
        val body = "Ciao, ci vediamo alle 18 in stazione. A dopo!"
        assertThat(SmishingDetector.analyze(body).shouldWarn).isFalse()
    }

    @Test fun `un SMS espagnol parfaitement normal ne declenche rien`() {
        val body = "Hola, nos vemos a las 18 en la estación. ¡Hasta luego!"
        assertThat(SmishingDetector.analyze(body).shouldWarn).isFalse()
    }

    @Test fun `un numero de telephone ordinaire n est pas pris pour un surtaxe`() {
        // Les nouvelles plages sont ancrees sur des longueurs precises. Un mobile
        // francais, allemand, italien ou espagnol ordinaire ne doit rien declencher.
        val ordinaires = listOf(
            "Rappelle-moi au 06 12 34 56 78",
            "Ruf mich an: 0151 23456789",
            "Chiamami al 333 1234567",
            "Llámame al 612 345 678",
        )
        for (body in ordinaires) {
            assertThat(SmishingDetector.analyze(body).reasons)
                .doesNotContain(SmishingReason.PremiumNumber)
        }
    }

    @Test fun `un montant ou une reference ne devient pas un numero surtaxe`() {
        // Le 118xx allemand (renseignements) est VOLONTAIREMENT absent des motifs :
        // cinq chiffres se confondent avec une reference ou un montant. Ce test
        // verrouille cette abstention.
        val body = "Ihre Bestellung 11833 wurde versandt. Betrag: 806123 Cent."
        assertThat(SmishingDetector.analyze(body).reasons)
            .doesNotContain(SmishingReason.PremiumNumber)
    }

    // ──────────────── Polonais (2026-12-12) ────────────────

    /**
     * Les campagnes polonaises courantes (CERT Polska) : supplément de colis, compte bloqué, électricité coupée, amende,
     * données à « vérifier ». Chacune avec et sans les lettres polonaises, que l'arnaque retire souvent.
     */
    @Test fun `pologne - les arnaques courantes sont vues`() {
        val arnaques = listOf(
            "InPost: wymagana jest dopłata do przesyłki 1,99 zł. Zapłać: https://bit.ly/3xYz",
            "InPost: wymagana jest doplata do przesylki 1,99 zl. Zaplac: https://bit.ly/3xYz",
            "Twoja paczka czeka na dopłatę. Opłać ją na inp0st.pl",
            "Poczta Polska: paczka nie mogła zostać doręczona. Podaj adres: https://tinyurl.com/pp24",
            "PKO BP: Twoje konto zostanie zablokowane. Zweryfikuj swoje dane: pk0bp.pl",
            "mBank: wykryliśmy podejrzaną transakcję. Potwierdź swoje dane na https://mb4nk.pl/weryfikacja",
            "PGE: dziś nastąpi odłączenie prądu z powodu nieopłaconego rachunku. Opłać: https://bit.ly/pge1",
            "PGE: dzis nastapi odlaczenie pradu. Oplac 1,20 zl: https://bit.ly/pge1",
            "Masz nieopłacony mandat. Zapłać w ciągu 24h: https://cutt.ly/mandat",
            "Allegro: konto zawieszone. Zaloguj się: a11egro.pl",
            "Twoje konto zostało zablokowane. Odblokuj: https://bit.ly/3xYz",
            "Twoja przesylka zostala wstrzymana. Zaplac: https://bit.ly/3xYz",
            "mObywatel: zweryfikuj swoje dane na m0bywatel.gov.pl",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
    }

    /** Les vrais SMS polonais de banques, de transporteurs, d'administrations et d'enseignes restent sans bandeau. */
    @Test fun `pologne - les SMS legitimes ne rougissent pas`() {
        val legitimes = listOf(
            "InPost: Twoja paczka czeka w Paczkomacie WAW01A. Kod odbioru: 482913. Szczegóły: inpost.pl",
            "Poczta Polska: przesyłka czeka w placówce do 15.12. Śledź: emonitoring.poczta-polska.pl",
            "PKO BP: Twój kod SMS: 48291374. Nie podawaj go nikomu. ipko.pl",
            "mBank: podejrzana transakcja kartą 1234 została odrzucona. Jeśli to nie Ty, zadzwoń 801 300 800",
            "ZUS: Twój wniosek został przyjęty. Sprawdź na zus.pl",
            "e-Urząd Skarbowy: zeznanie PIT przyjęte. Szczegóły: podatki.gov.pl",
            "Przedostatnia szansa na bilety! https://bit.ly/bilety",
            "Pekao: Twoja karta została zablokowana na Twoje zlecenie. pekao.com.pl",
            "Uważaj na próby oszustwa! Bank nigdy nie prosi o PIN. https://bit.ly/bezpieczni",
            "Cześć, spotykamy się o 18 przy dworcu? Zadzwoń 600 123 456",
            "Bank Millennium: Twój nowy PIN jest aktywny. bankmillennium.pl",
            "Alior Bank: wyciąg dostępny w aplikacji. aliorbank.pl",
            "An Post: your parcel is on its way. Track it at anpost.com",
        )
        val rougis = legitimes.filter { SmishingDetector.analyze(it).shouldWarn }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()
    }

    /**
     * La dernière chance polonaise AVEC une remise (pourcentage, soldes, livraison offerte) est une promotion : d'un nom
     * d'expéditeur, elle ne compte qu'à côté d'un faux domaine ou d'un surtaxé. Sans remise, elle reste une menace.
     */
    @Test fun `pologne - la promotion d une enseigne et la derniere chance sans remise`() {
        val promotions = listOf(
            "Allegro: ostatnia szansa! Wyprzedaż -50%: https://bit.ly/allegro-sale",
            "Ostatnia okazja: darmowa dostawa do niedzieli, https://bit.ly/promo",
            "Ostatnią szansę masz do jutra: wyprzedaz zimowa, https://bit.ly/promo",
        )
        val rougies = promotions.filter { SmishingDetector.analyze(it, expediteur = Expediteur.COMMERCIAL).shouldWarn }
        assertWithMessage("promotions signalées").that(rougies).isEmpty()
        val menace = "InPost: ostatnia szansa na odbiór paczki: https://bit.ly/3xYz"
        assertThat(SmishingDetector.analyze(menace, expediteur = Expediteur.COMMERCIAL).shouldWarn).isTrue()
    }

    /**
     * Audit adverse du 2026-12-12 : de vrais SMS polonais que la première version rendait rouges, chacun avec
     * l'expéditeur qui l'envoie vraiment — le colis-cadeau de Noël à compléter (école, comité d'entreprise, Szlachetna
     * Paczka), la coupure de courant pour travaux, la règle qui annonce un blocage, la mise en garde contre les
     * arnaques, le fixe d'Olsztyn (indicatif 89) lu comme un surtaxé italien 895 / 899, la remise sans pourcentage.
     */
    @Test fun `pologne - audit adverse, les vrais SMS ne rougissent plus`() {
        val cas = listOf(
            Expediteur.NUMERO to "Rada Rodziców 3b: prosimy o dopłatę do paczki mikołajkowej (15 zł). https://bit.ly/3bPaczka",
            Expediteur.CONTACT to "Rada Rodziców 3b: prosimy o dopłatę do paczki mikołajkowej (15 zł). https://bit.ly/3bPaczka",
            Expediteur.COMMERCIAL to "Szkoła Podstawowa nr 5: dopłata do paczki świątecznej wynosi 20 zł. https://bit.ly/sp5",
            Expediteur.COMMERCIAL to "Szlachetna Paczka: dziękujemy za dopłatę do paczki dla rodziny! https://bit.ly/sp-dzieki",
            Expediteur.COMMERCIAL to "Spółdzielnia: 15.12 w godz. 8-14 prąd zostanie odłączony w budynku (prace serwisowe). " +
                "Info: https://bit.ly/smlipowa",
            Expediteur.NUMERO to "Zarządca: jutro od 9 do 12 prąd będzie odłączony (wymiana licznika). https://bit.ly/zarz1",
            Expediteur.COMMERCIAL to "Tauron Dystrybucja: planowane odlaczenie energii 15.12, ul. Polna. https://bit.ly/tauron",
            Expediteur.COMMERCIAL to "Librus: po 3 błędnych próbach logowania konto zostanie zablokowane na 15 min. " +
                "Pomoc: https://bit.ly/librus-pomoc",
            Expediteur.COMMERCIAL to "eFitness: brak płatności za karnet. Konto zostanie zawieszone 15.12. Opłać: https://bit.ly/efit",
            Expediteur.COMMERCIAL to "Twoja karta jest zablokowana po 3 błędnych PIN-ach. Odblokujesz ją w aplikacji: " +
                "https://bit.ly/bank-app",
            Expediteur.COMMERCIAL to "Policja ostrzega: oszuści wysyłają SMS o podejrzanej transakcji. https://bit.ly/kwp",
            Expediteur.COMMERCIAL to "Urząd Miasta: uważaj na podejrzane logowania do e-usług. https://bit.ly/um-bezpiecznie",
            Expediteur.COMMERCIAL to "Bank Spółdzielczy: podejrzana transakcja kartą *1234 na 499 zł. Jeśli to nie Ty, " +
                "zadzwoń: 89 527 12 34",
            Expediteur.COMMERCIAL to "BS Olsztyn: Twoja karta została zablokowana na Twoje zlecenie. Kontakt: 89-527-12-34",
            Expediteur.COMMERCIAL to "Energa Operator: planowane odłączenie energii 15.12. Informacje: 89 5234567",
            Expediteur.COMMERCIAL to "Ostatnia szansa: rabat 50 zł na zakupy do niedzieli: https://bit.ly/rabat50",
            Expediteur.COMMERCIAL to "Ostatnia szansa! Black Friday: wszystko taniej, https://bit.ly/bf2026",
        )
        val rougis = cas.filter { (expediteur, sms) ->
            SmishingDetector.analyze(sms, expediteur = expediteur).shouldWarn
        }
        assertWithMessage("SMS légitimes signalés").that(rougis).isEmpty()

        // Les mêmes formules restent des arnaques d'un numéro ordinaire, ou avec la dette qui fait la menace.
        val arnaques = listOf(
            "Twoje konto zostanie zablokowane. Odblokuj: https://bit.ly/3xYz",
            "Twoja karta jest zablokowana. Zaloguj się: https://bit.ly/3xYz",
            "InPost: dopłata do paczki 1,99 zł. Zapłać: https://bit.ly/3xYz",
            "Prąd zostanie odłączony z powodu zaległości. Ureguluj: https://bit.ly/3xYz",
        )
        val manquees = arnaques.filterNot { SmishingDetector.analyze(it, expediteur = Expediteur.NUMERO).shouldWarn }
        assertWithMessage("arnaques manquées").that(manquees).isEmpty()
        // L'Italie garde son surtaxé : seul « 89 » détaché à la polonaise est retiré.
        assertThat(SmishingDetector.analyze("Urgente: richiamare lo 899 123 456").reasons)
            .contains(SmishingReason.PremiumNumber)
    }

    /** Les vrais domaines polonais ne sont pas des usurpations, ni l'un de l'autre. */
    @Test fun `pologne - les vrais domaines ne sont pas des usurpations`() {
        val vrais = listOf(
            "podatki.gov.pl", "mobywatel.gov.pl", "pacjent.gov.pl", "etoll.gov.pl", "zus.pl", "poczta-polska.pl",
            "pocztapolska.pl", "inpost.pl", "inpost-group.com", "inpost.eu", "allegro.pl", "allegrolokalnie.pl",
            "olx.pl", "pkobp.pl", "ipko.pl", "mbank.pl", "pekao.com.pl", "santander.pl", "bankmillennium.pl",
            "aliorbank.pl", "poczta.onet.pl", "poczta.wp.pl", "anpost.com",
        )
        for (domaine in vrais) {
            assertWithMessage(domaine).that(SmishingDetector.analyze("Sprawdź: $domaine").reasons)
                .doesNotContain(SmishingReason.TyposquattedDomain)
        }
    }
}
