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
            assertWithMessage(texte).that(bandeau(texte)).isFalse()
        }
    }

    private fun bandeau(texte: String, expediteur: Expediteur = Expediteur.INCONNU): Boolean =
        SmishingDetector.analyze(texte, expediteur = expediteur).shouldWarn

    /** AP04 : le cas type d'un vrai blocage, qu'aucune forme ne sépare d'une arnaque. */
    private val mediatheque = "Médiathèques de Montreuil : 3 documents sont en retard. Votre carte est suspendue " +
        "jusqu'à leur retour. Prolongez-les : https://bit.ly/mediatheques-montreuil"

    @Test fun `une menace en phrase pese selon l expediteur, comme une promotion`() {
        // Les 24 messages de l'audit : 6 ci-dessus (grammaire), 14 ici d'un nom d'expéditeur, 1 d'un contact, 3 coûts
        // acceptés. D'un nom, le lien raccourci ne suffit plus : de vrais blocages (AP04-AP08, AP12, AP13, AP20, AP23),
        // des préventions qui citent l'arnaque (AP01-AP03), « in sospeso » (en attente, AP21), une condition (AP24).
        val dUnNom = listOf(
            mediatheque,
            "Library notice: your library card is blocked due to overdue items. Renew online: https://bit.ly/lib-renew",
            "Ville de Pessac – Portail Famille : le solde est négatif. Votre compte sera bloqué pour les réservations " +
                "cantine. Rechargez : https://bit.ly/pessac-famille",
            "Renner: seu cartão Renner está bloqueado por atraso. Pague a fatura via Pix e libere na hora: " +
                "https://bit.ly/renner-fatura",
            "Cantina Escolar: seu cartão cantina foi bloqueado por saldo insuficiente. Recarregue pelo link " +
                "https://bit.ly/cantina-recarga",
            "Claro: Tu paquete de datos ha sido suspendido por falta de saldo. Recarga aquí: https://bit.ly/claro-recarga",
            "Stadtbibliothek Köln: Ihr Benutzerkonto wurde wegen überfälliger Medien gesperrt. Jetzt verlängern: " +
                "https://bit.ly/stbib-koeln",
            "SNAI: il tuo conto gioco è sospeso in attesa del documento d'identità. Caricalo qui: " +
                "https://bit.ly/snai-documenti",
            "PureGym: your membership card has been suspended as your last payment failed. Update payment: " +
                "https://bit.ly/pg-pay",
            "Mairie de Vannes – Prévention : un SMS disant que votre compte Ameli est suspendu est une arnaque. Infos : " +
                "https://bit.ly/vannes-arnaques",
            "Scam alert: we will never text you to say your account is locked. Never click links in such texts. " +
                "Learn more: https://bit.ly/scam-tips",
            "Mairie de Saint-Malo – Prévention : attention aux faux SMS « votre colis est bloqué ». Ne cliquez jamais " +
                "sur leur lien. Infos : https://bit.ly/stmalo-arnaques",
            "Aggiornamento spedizione: la consegna del tuo pacco è momentaneamente in sospeso per maltempo. " +
                "Dettagli: https://bit.ly/3kTr9Pq",
            "Si tu tarjeta está bloqueada, desbloquéala en segundos desde la app: https://bit.ly/app-desbloqueo",
        )
        for (texte in dUnNom) {
            assertWithMessage(texte).that(bandeau(texte, Expediteur.COMMERCIAL)).isFalse()
        }
        // D'un contact : jamais (AP19, un ami qui partage un article ; `ihr` = « son »).
        val ami = "Krass, lies mal: Die Sparkasse hat ihr Konto ohne jede Vorwarnung gesperrt https://t.co/Xq81bZ"
        assertWithMessage(ami).that(bandeau(ami, Expediteur.CONTACT)).isFalse()

        // AP11 était un coût accepté : `unicred.com.br`, à deux lettres de `unicredit`, passait pour une usurpation.
        // La règle des domaines est corrigée (2026-12-02, `SmishingVraisDomainesTest`) : le message d'un nom est vert.
        val unicred = "Unicred: seu cartão de débito foi bloqueado conforme solicitado. Peça a segunda via no app ou em " +
            "unicred.com.br"
        assertWithMessage(unicred).that(bandeau(unicred, Expediteur.COMMERCIAL)).isFalse()

        // Coûts acceptés, écrits pour qu'un changement se voie : d'un numéro ordinaire, le vrai blocage est rouge ;
        // d'un nom, un numéro surtaxé suffit (AP09, AP10 : le 0892 705 705 des oppositions).
        assertWithMessage(mediatheque).that(bandeau(mediatheque, Expediteur.NUMERO)).isTrue()
        val coutsDUnNom = listOf(
            "Crédit Mutuel : votre nouvelle carte est disponible en agence. Votre ancienne carte sera bloquée dès " +
                "l'activation de la nouvelle. Perte ou vol : 0 892 705 705",
            "Votre carte a été bloquée à votre demande. En cas de perte ou de vol, faites opposition au 0 892 705 705.",
        )
        for (texte in coutsDUnNom) {
            assertWithMessage(texte).that(bandeau(texte, Expediteur.COMMERCIAL)).isTrue()
        }

        // L'arnaque : d'un numéro ordinaire ou d'un inconnu, elle compte ; d'un contact, jamais.
        val arnaque = "Votre compte a été suspendu, régularisez : https://bit.ly/3xYz"
        assertWithMessage("numéro").that(bandeau(arnaque, Expediteur.NUMERO)).isTrue()
        assertWithMessage("inconnu").that(bandeau(arnaque)).isTrue()
        assertWithMessage("contact").that(bandeau(arnaque, Expediteur.CONTACT)).isFalse()
        // La forme collée, elle, compte toujours, même d'un nom (décision du 2026-12-01).
        val collee = "Votre compte bloqué, régularisez : https://bit.ly/3xYz"
        assertWithMessage(collee).that(bandeau(collee, Expediteur.COMMERCIAL)).isTrue()
        // Une dernière chance SANS remise reste une menace pleine, même avec une phrase au passif : elle passe avant.
        val derniere = "Dernière chance : votre compte sera suspendu, régularisez : https://bit.ly/3xYz"
        assertWithMessage(derniere).that(bandeau(derniere, Expediteur.COMMERCIAL)).isTrue()
    }
}
