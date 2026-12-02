package com.filestech.sms.domain.reaction

/**
 * Le mot d'un Tapback sur un message sans texte : `Reacted <emoji> to <noun>`.
 *
 * Les mots sont ceux qu'iOS écrit lui-même, relevés dans un historique Messages réel (`chat.db`
 * d'un seul utilisateur, donc un échantillon limité) : `an image`, `a movie` et `an audio message`,
 * ces deux derniers vus aussi en SMS. `an attachment` n'y apparaît jamais : on le garde pour les
 * autres fichiers (vCard, types mélangés, inconnus). Le GIF reste `an attachment`, faute d'avoir vu
 * ce qu'iOS écrit pour lui.
 */
enum class TapbackAttachment(val noun: String) {
    IMAGE("an image"),
    MOVIE("a movie"),
    AUDIO("an audio message"),
    OTHER("an attachment"),
}

/**
 * Classe les pièces jointes d'un message pour un Tapback ; `null` sans pièce jointe.
 *
 * [TapbackAttachment.IMAGE] seulement quand TOUTES sont des images fixes (`image/…` hors GIF),
 * [TapbackAttachment.MOVIE] quand toutes sont des vidéos, [TapbackAttachment.AUDIO] quand toutes
 * sont de l'audio ; tout autre mélange est [TapbackAttachment.OTHER].
 */
fun tapbackAttachmentOf(mimeTypes: List<String>): TapbackAttachment? = when {
    mimeTypes.isEmpty() -> null
    mimeTypes.all { it.isStillImageMimeType() } -> TapbackAttachment.IMAGE
    mimeTypes.all { it.startsWith("video/", ignoreCase = true) } -> TapbackAttachment.MOVIE
    mimeTypes.all { it.startsWith("audio/", ignoreCase = true) } -> TapbackAttachment.AUDIO
    else -> TapbackAttachment.OTHER
}

/**
 * `true` quand le message ne porte que des images fixes, cf. [tapbackAttachmentOf].
 *
 * Partagé par l'envoi ([com.filestech.sms.domain.usecase.SendReactionUseCase]) et la réception
 * (`ConversationMirror.applyIncomingReaction`), pour que les deux sens classent un message pareil.
 * À la réception, `a movie` et `an audio message` sont lus comme `an attachment`.
 */
fun isTapbackImage(mimeTypes: List<String>): Boolean = tapbackAttachmentOf(mimeTypes) == TapbackAttachment.IMAGE

private fun String.isStillImageMimeType(): Boolean =
    startsWith("image/", ignoreCase = true) && !equals("image/gif", ignoreCase = true)
