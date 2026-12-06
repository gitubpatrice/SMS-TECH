package com.filestech.sms.domain.settings

/**
 * 2026-12-06 — **réponses rapides** : des phrases enregistrées, proposées dans le champ de saisie d'une conversation
 * et sous « Répondre » dans la notification d'un message reçu.
 *
 * Dans [SendingSettings.quickReplies], `null` vaut « les phrases de l'application », traduites dans la langue de
 * l'application ; une liste, même vide, est celle de l'utilisateur. La règle de forme vit ici, seule : le stockage
 * et la boîte de dialogue des réglages passent tous deux par [normaliser].
 */
object ReponsesRapides {

    /** Au-delà, la liste ne tient plus dans un menu, et Android n'en montre de toute façon que quelques-unes. */
    const val MAX_PHRASES: Int = 10

    /** Une phrase tient dans un seul SMS (160 caractères de l'alphabet GSM). */
    const val MAX_LONGUEUR: Int = 160

    private const val SEPARATEUR = "\n"

    private val BLANCS = Regex("\\s+")

    /** La phrase telle qu'on la range : sur une seule ligne, sans blancs en trop, bornée ; `null` si elle est vide. */
    fun nettoyer(phrase: String): String? =
        phrase.replace(BLANCS, " ").trim().take(MAX_LONGUEUR).trimEnd().ifEmpty { null }

    /** La liste rangée : chaque phrase nettoyée, sans doublon, dans l'ordre, [MAX_PHRASES] au plus. */
    fun normaliser(phrases: List<String>): List<String> = phrases.mapNotNull(::nettoyer).distinct().take(MAX_PHRASES)

    /** Pour le stockage : une phrase par ligne (une phrase rangée n'en contient jamais). */
    fun encoder(phrases: List<String>): String = normaliser(phrases).joinToString(SEPARATEUR)

    /** L'inverse d'[encoder] ; un texte vide donne une liste vide (l'utilisateur a tout retiré), pas `null`. */
    fun decoder(texte: String): List<String> = normaliser(texte.split(SEPARATEUR))
}
