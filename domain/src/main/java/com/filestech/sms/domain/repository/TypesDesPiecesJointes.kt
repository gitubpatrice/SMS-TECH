package com.filestech.sms.domain.repository

/**
 * Les types MIME des pièces jointes d'un message, que [ConversationRepository.findMessageById] ne joint pas. Lus par
 * [com.filestech.sms.domain.usecase.SendReactionUseCase], qui n'écrit `… to an image` que pour une vraie image.
 */
fun interface TypesDesPiecesJointes {
    /** Vide quand le message n'a pas de pièce jointe. */
    suspend fun de(messageId: Long): List<String>
}
