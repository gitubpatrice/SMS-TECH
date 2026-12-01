package com.filestech.sms.domain.repository

import com.filestech.sms.domain.model.Message

/**
 * 2026-12-01 — les messages REÇUS il y a peu, toutes conversations confondues : là où le garde-fou « code reçu
 * ailleurs » cherche un code de vérification qu'un envoi reprendrait. À part de [ConversationRepository], qui a
 * atteint sa taille : une lecture, une raison.
 */
interface MessagesRecusRepository {

    /**
     * Les messages reçus depuis [depuis] (epoch ms) dans une autre conversation que [sauf], les plus récents d'abord,
     * [limite] au plus. **Jamais le Coffre**, quelle que soit la session (comme la recherche) : un avertissement ne
     * doit rien en révéler, en session leurre moins que jamais.
     */
    suspend fun recusAilleursDepuis(depuis: Long, sauf: Long, limite: Int): List<Message>
}
