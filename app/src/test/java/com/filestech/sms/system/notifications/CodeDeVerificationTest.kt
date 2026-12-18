package com.filestech.sms.system.notifications

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.stream.Stream

/**
 * 2026-11-28 — le code à usage unique d'un SMS, pour le bouton « Copier » de sa notification. Des formes réelles
 * dans les cinq premières langues de l'app (le portugais et le néerlandais sont dans le corpus, `ptnl.txt`), puis
 * des messages qui ressemblent à un code sans en être un : un bouton de trop coûterait peu, mais la règle doit
 * tenir les pièges courants (code postal, carte, date, montant, téléphone).
 */
class CodeDeVerificationTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("codes")
    fun `un code annonce est trouve`(message: String, attendu: String) {
        assertThat(CodeDeVerification.dans(message)).isEqualTo(attendu)
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "Rendez-vous le 27/03/2024 à 14h30 au cabinet.",
            "Votre commande 12345678 a été expédiée.",
            "Le code postal est 75001, pas 75002.",
            "What's the zip code? 90210 I think",
            "Montant débité : 1500,00 EUR.",
            "Votre code promo expire le 31 décembre 2026.",
            "Your discount code expires on December 31, 2026.",
            "Appelle-moi au 06 12 34 56 78 ce soir.",
            "Code carte 4970 1234 5678 9012, ne le partagez pas",
            "Je t'envoie le code demain, promis.",
            "Spring shopping 2024 is here",
            "Llego tan pronto como pueda, a las 1830 más o menos",
            "Le code est le même que l'an dernier : 2500 € de caution",
            "IBAN FR76 3000 6000 0112 3456 7890 189, code banque 30006 000",
            // 2026-12-18 (relecture Claude de la 1.35.0) — un numéro de commande, puis un code promo en lettres : un
            // code promo n'est pas un code de vérification, dans aucune des huit langues.
            "Pour la commande 48291374, utilisez le code promo HIVER",
            "Commande 48291374 : votre code de réduction est HIVER",
            "Use promo code SPRING on order 48291374",
            "Order 48291374: your discount code is SPRING",
            "Bestellung 48291374: Ihr Rabattcode lautet WINTER",
            "Per l'ordine 48291374 usa il codice sconto INVERNO",
            "Para el pedido 48291374 usa el código de descuento INVIERNO",
            "No pedido 48291374, use o código promocional VERAO",
            "Bestelling 48291374: je kortingscode is WINTER",
            "Do zamówienia 48291374 użyj kodu rabatowego ZIMA",
            "Zamówienie 48291374: Twój kod promocyjny to ZIMA",
        ],
    )
    fun `rien n'est retenu sans code annonce et isole`(message: String) {
        assertThat(CodeDeVerification.dans(message)).isNull()
    }

    /**
     * Deux candidats liés à l'annonce : rien, plutôt qu'un pari. Le prix : pas de bouton ici, où le code était
     * pourtant le second nombre — pour ne jamais proposer le numéro de colis dans la forme inverse.
     */
    @Test
    fun `deux candidats lies, pas de bouton`() {
        assertThat(CodeDeVerification.dans("Colis 12345678 : votre code de retrait est 4821.")).isNull()
        assertThat(CodeDeVerification.dans("Votre code de retrait pour le colis 12345678 est 4821")).isNull()
    }

    /**
     * Relectures externes du 2026-11-28 (Claude, GPT) : un vrai code d'une forme non reconnue ne doit pas laisser sa
     * place à un autre nombre ; « decode », « encode » n'annoncent rien ; un texte trop long n'est pas analysé.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "Votre code : 48 29 13 pour la commande 12345678",
            "Code: 482.913 pour la commande 12345678",
            "A4821 est votre code de retrait, colis 12345678",
            "Please decode 482913 from the payload.",
            "The service encodes 482913 in the reference.",
            "Ce codex de 1920 est rare.",
        ],
    )
    fun `relectures, aucun nombre de substitution`(message: String) {
        assertThat(CodeDeVerification.dans(message)).isNull()
    }

    @Test
    fun `un texte trop long n'est pas analyse`() {
        assertThat(CodeDeVerification.dans("Votre code est 482913. " + "a".repeat(LONG))).isNull()
        assertThat(CodeDeVerification.dans("code 1234 ".repeat(LONG))).isNull()
    }

    @Test
    fun `une annonce faible ne porte pas au-dela de 40 caracteres`() {
        // La forme serrée (« senha: ») admet des blancs et des tirets en nombre ; la portée, elle, reste celle d'un
        // code ordinaire.
        assertThat(CodeDeVerification.dans("Senha:" + " ".repeat(10) + "482913")).isEqualTo("482913")
        assertThat(CodeDeVerification.dans("Senha:" + " ".repeat(40) + "482913")).isNull()
    }

    @Test
    fun `un message vide ou blanc n'a pas de code`() {
        assertThat(CodeDeVerification.dans("")).isNull()
        assertThat(CodeDeVerification.dans("   ")).isNull()
    }

    companion object {
        private const val LONG = 5_000

        @JvmStatic
        fun codes(): Stream<Arguments> = Stream.of(
            // Anglais
            Arguments.of("G-482913 is your Google verification code.", "482913"),
            Arguments.of("FB-48291 is your Facebook confirmation code", "48291"),
            Arguments.of("Your WhatsApp code: 482-913. Don't share this code with others", "482913"),
            Arguments.of("Your Apple Account code is: 482913. Don't share it with anyone.", "482913"),
            Arguments.of("Use 4829137 as Microsoft account security code", "4829137"),
            Arguments.of("Your Uber code: 4829. Never share this code.", "4829"),
            Arguments.of("Your one-time passcode (OTP) is 482 913", "482913"),
            // Français
            Arguments.of("Votre code de vérification est : 482913", "482913"),
            Arguments.of("482913 est votre code de vérification Amazon. Ne le partagez pas.", "482913"),
            Arguments.of("Code de sécurité : 48291374 pour valider votre opération de 25,90 €", "48291374"),
            // 2026-12-18 — « promo » plus loin dans la phrase n'éteint pas l'annonce (cf. les codes promo écartés).
            Arguments.of("Votre code 482913 pour valider la commande promo", "482913"),
            // … et un mot composé qui FINIT comme « actie », « aktions » reste un vrai code.
            Arguments.of("Uw transactiecode is 482913", "482913"),
            Arguments.of("Ihr Transaktionscode lautet 482913", "482913"),
            Arguments.of("Votre mot de passe temporaire : 4829", "4829"),
            Arguments.of("Votre code PIN provisoire est 2019", "2019"),
            // Allemand
            Arguments.of("Ihr Bestätigungscode lautet 482913.", "482913"),
            Arguments.of("Ihre TAN für die Überweisung: 482913", "482913"),
            Arguments.of("Ihre mTAN lautet 482913, gültig bis 14:30", "482913"),
            // Italien
            Arguments.of("Il tuo codice di verifica è 482913", "482913"),
            Arguments.of("Codice OTP: 482913. Non condividerlo con nessuno.", "482913"),
            // Espagnol
            Arguments.of("Tu código de verificación es 482913", "482913"),
            Arguments.of("Su clave de acceso es 4829", "4829"),
            Arguments.of("Tu contraseña temporal: 48291374", "48291374"),
        )
    }
}
