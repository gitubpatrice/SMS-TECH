package com.filestech.sms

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
}
