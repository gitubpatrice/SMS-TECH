package com.filestech.sms

import com.filestech.sms.domain.smishing.Expediteur
import com.filestech.sms.domain.smishing.SmishingDetector
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * 2026-12-02 — **la menace au passif** : « Votre compte a été suspendu », « Ihr Konto wurde gesperrt »… Mesuré avant le
 * correctif : 38 formes de ce genre, dans les sept langues, passaient TOUTES avec un lien raccourci (le détecteur ne
 * connaissait que la forme collée, « compte bloqué ») ; la liste en garde 54, un cas au moins par possessif, sujet et
 * participe. Chaque message est suivi d'un lien raccourci : la menace décide seule du bandeau.
 */
class SmishingMenacesAuPassifTest {

    private val lien = " https://bit.ly/3xYz"

    private fun alerte(texte: String) = SmishingDetector.analyze(texte + lien)

    @Test fun `une menace au passif, dans les sept langues, donne le bandeau`() {
        val arnaques = listOf(
            // Français
            "Votre compte est bloqué, régularisez :", "Votre compte a été bloqué.", "Votre compte a été suspendu :",
            "Votre compte sera suspendu sous 24h :", "Votre compte va être bloqué", "Votre carte a été bloquée",
            "Votre carte bancaire est bloquée", "Votre colis est bloqué", "Votre colis a été bloqué au centre de tri",
            "Votre compte Ameli a été suspendu", "Ton compte a été bloqué", "Votre compte est temporairement suspendu",
            "Ta carte a été bloquée", "Votre compte a été gelé", "Votre compte client Ameli a été suspendu",
            // Allemand
            "Ihr Konto ist gesperrt", "Ihr Konto wurde vorübergehend gesperrt", "Ihre Karte wurde gesperrt",
            "Ihre Karte ist gesperrt", "Ihre Kreditkarte wurde gesperrt", "Dein Konto wurde gesperrt",
            "Deine Karte ist gesperrt",
            // Italien
            "Il suo conto è stato bloccato", "La sua carta è stata bloccata", "Il tuo pacco è bloccato",
            "Il tuo conto è stato sospeso", "La tua carta è stata bloccata",
            // Espagnol
            "Su cuenta ha sido bloqueada", "Tu cuenta está bloqueada", "Su tarjeta ha sido bloqueada",
            "Tu paquete está retenido", "Su cuenta ha sido suspendida",
            // Portugais du Brésil (« tua », « teu » : le tutoiement du Sud et du Portugal)
            "Sua conta está bloqueada", "Seu cartão está bloqueado", "Sua conta foi suspensa",
            "Sua encomenda está retida", "Seu cartão foi suspenso", "Sua encomenda internacional foi taxada",
            "Seu CPF está suspenso", "Seu benefício foi suspenso", "Tua conta está bloqueada", "Teu cartão está suspenso",
            // Néerlandais
            "Uw rekening is tijdelijk geblokkeerd", "Uw pas wordt geblokkeerd", "Uw account is opgeschort",
            "Uw betaalpas is geblokkeerd", "Je rekening wordt tijdelijk geblokkeerd", "Jouw account wordt opgeschort",
            // Anglais
            "Your account is locked", "Your card has been blocked", "Your account is suspended", "Your card is blocked",
            "Your bank account is locked", "Your Amazon Prime account is suspended",
        )
        for (texte in arnaques) {
            val verdict = alerte(texte)
            assertWithMessage(texte).that(verdict.reasons).contains(SmishingReason.UrgencyKeyword)
            assertWithMessage(texte).that(verdict.shouldWarn).isTrue()
        }
    }

    @Test fun `la negation, le deblocage, la premiere personne et la phrase suivante ne sont pas une menace`() {
        val legitimes = listOf(
            // Le contraire de la menace
            "Votre compte a été débloqué :", "Votre compte n'est pas bloqué, aucune action requise",
            "Votre carte n'a pas été bloquée", "Bonne nouvelle, votre colis n'est plus bloqué",
            "Ihr Konto ist wieder entsperrt", "Ihr Konto ist nicht gesperrt", "Il suo conto non è stato bloccato",
            "Su cuenta ya no está bloqueada", "Sua conta foi desbloqueada", "Sua conta não foi bloqueada",
            "Uw rekening is niet geblokkeerd", "Your card has been unblocked", "Your account isn't locked",
            "Your card hasn't been blocked", "Your account is not locked",
            // Un autre mot, ou le verbe à l'infinitif
            "Votre compteur est bloqué, contactez votre fournisseur",
            "Votre compte vous permet de bloquer votre carte en un clic",
            // `pas` néerlandais = « seulement » : une information, pas une menace
            "Let op: uw pas wordt pas geblokkeerd na drie foute pincodes",
            // La première personne : un proche qui demande de l'aide
            "Mon compte est bloqué, tu peux m'aider ?", "Ma carte a été bloquée au distributeur, tu m'avances ?",
            // La phrase suivante, ou trop loin
            "Votre compte est à jour. Les cartes bloquées se débloquent en agence",
            "Votre compte de fidélité vous attend, avec 500 points et une carte cadeau bloquée",
            "Votre compte fidélité vous offre une carte cadeau bloquée jusqu'à Noël",
            "Votre colis est arrivé, retrait suspendu le dimanche",
        )
        for (texte in legitimes) {
            val verdict = alerte(texte)
            assertWithMessage(texte).that(verdict.reasons).doesNotContain(SmishingReason.UrgencyKeyword)
            assertWithMessage(texte).that(verdict.shouldWarn).isFalse()
        }
    }

    // ──────────────── Audit adverse du 2026-12-02 (regles-faux-positifs-auditor) ────────────────

    @Test fun `ni verbe ni article avant le sujet, et toutes les negations`() {
        val legitimes = listOf(
            // `wordt` avant le sujet : le second `pas` (« seulement ») passait pour le sujet (AP14, AP15).
            "Let op: uw betaalpas wordt pas geblokkeerd na drie foute pincodes. Meer weten? https://bit.ly/pinpas-tips",
            "Let op: je account wordt pas geblokkeerd na vijf foute pogingen. Tips: https://bit.ly/inlog-tips",
            // `jamais` portugais, `niemals` allemand, `cannot` anglais (AP16, AP17).
            "Lembrete: seu cartão jamais será bloqueado por SMS. Saiba mais: https://bit.ly/golpe-sms",
            "Sparkasse-Hinweis: Ihre Karte wird niemals per SMS gesperrt. Infos: https://bit.ly/spk-sicher",
            "Reminder: your account cannot be locked by a text message. Tips: https://bit.ly/scam-tips",
            "Recuerda: tu tarjeta jamás será bloqueada por SMS. Más información: https://bit.ly/estafas-sms",
            "Hinweis: Ihr Konto wird keinesfalls per SMS gesperrt. Infos: https://bit.ly/spk-sicher",
            // `ihr` = « vous », suivi d'un article (AP18).
            "Liebe Eltern, habt ihr die Mensakarte eures Kindes gesperrt, meldet euch bitte im Sekretariat. " +
                "Infos: https://bit.ly/gs-mensa",
            // « gelée » est un nom ; « gelé » ne vaut que pour un compte ou une carte (AP22).
            "Les Ruchers du Morvan : votre colis de gelée royale fraîche est parti ! Suivi : https://bit.ly/3Rk9fQz",
        )
        for (texte in legitimes) {
            assertWithMessage(texte).that(SmishingDetector.analyze(texte).shouldWarn).isFalse()
        }
    }

    @Test fun `une menace en phrase pese selon l expediteur, comme une promotion`() {
        // De vrais blocages qu'aucune forme ne sépare d'une arnaque (AP04-AP08, AP12, AP13, AP20, AP23), et des
        // préventions qui citent l'arnaque (AP01-AP03) : d'un nom d'expéditeur, le lien raccourci ne suffit plus.
        val dUnNom = listOf(
            "Médiathèques de Montreuil : 3 documents sont en retard. Votre carte est suspendue jusqu'à leur retour. " +
                "Prolongez-les : https://bit.ly/mediatheques-montreuil",
            "Library notice: your library card is blocked due to overdue items. Renew online: https://bit.ly/lib-renew",
            "Ville de Pessac – Portail Famille : le solde est négatif. Votre compte sera bloqué pour les réservations " +
                "cantine. Rechargez : https://bit.ly/pessac-famille",
            "Renner: seu cartão Renner está bloqueado por atraso. Pague a fatura via Pix e libere na hora: " +
                "https://bit.ly/renner-fatura",
            "Claro: Tu paquete de datos ha sido suspendido por falta de saldo. Recarga aquí: https://bit.ly/claro-recarga",
            "Stadtbibliothek Köln: Ihr Benutzerkonto wurde wegen überfälliger Medien gesperrt. Jetzt verlängern: " +
                "https://bit.ly/stbib-koeln",
            "SNAI: il tuo conto gioco è sospeso in attesa del documento d'identità. Caricalo qui: " +
                "https://bit.ly/snai-documenti",
            "PureGym: your membership card has been suspended as your last payment failed. Update payment: " +
                "https://bit.ly/pg-pay",
            "Mairie de Vannes – Prévention : un SMS disant que votre compte Ameli est suspendu est une arnaque. Infos : " +
                "https://bit.ly/vannes-arnaques",
        )
        for (texte in dUnNom) {
            assertWithMessage(texte).that(SmishingDetector.analyze(texte, expediteur = Expediteur.COMMERCIAL).shouldWarn)
                .isFalse()
        }
        val arnaque = "Votre compte a été suspendu, régularisez : https://bit.ly/3xYz"
        // D'un numéro ordinaire ou d'un inconnu : la menace compte. D'un contact : jamais.
        assertWithMessage("numéro").that(SmishingDetector.analyze(arnaque, expediteur = Expediteur.NUMERO).shouldWarn)
            .isTrue()
        assertWithMessage("inconnu").that(SmishingDetector.analyze(arnaque).shouldWarn).isTrue()
        assertWithMessage("contact").that(SmishingDetector.analyze(arnaque, expediteur = Expediteur.CONTACT).shouldWarn)
            .isFalse()
        // D'un nom, avec un numéro surtaxé : elle compte. Coût accepté, AP10 (une opposition et le 0892 705 705).
        val avecSurtaxe = "Votre carte a été bloquée à votre demande. En cas de perte ou de vol, faites opposition au " +
            "0 892 705 705."
        assertWithMessage(avecSurtaxe)
            .that(SmishingDetector.analyze(avecSurtaxe, expediteur = Expediteur.COMMERCIAL).shouldWarn).isTrue()
        // La forme collée, elle, compte toujours, même d'un nom (décision du 2026-12-01).
        val collee = "Votre compte bloqué, régularisez : https://bit.ly/3xYz"
        assertWithMessage(collee).that(SmishingDetector.analyze(collee, expediteur = Expediteur.COMMERCIAL).shouldWarn)
            .isTrue()
        // Une dernière chance SANS remise reste une menace pleine, même avec une phrase au passif : elle passe avant.
        val derniere = "Dernière chance : votre compte sera suspendu, régularisez : https://bit.ly/3xYz"
        assertWithMessage(derniere)
            .that(SmishingDetector.analyze(derniere, expediteur = Expediteur.COMMERCIAL).shouldWarn).isTrue()
    }
}
