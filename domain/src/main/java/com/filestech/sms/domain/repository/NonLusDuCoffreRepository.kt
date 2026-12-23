package com.filestech.sms.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * 2026-12-23 (Santiago, décision de Patrice) — une conversation du Coffre a-t-elle un message non lu ? C'est le point
 * sur le cadenas de la liste, quand l'utilisateur l'a demandé. À part de [ConversationRepository], qui a atteint sa
 * taille, comme [MessagesRecusRepository] : une lecture, une raison.
 */
interface NonLusDuCoffreRepository {

    /**
     * `true` quand une conversation du Coffre a un message non lu, Coffre fermé compris : c'est tout l'objet du point.
     * **Toujours `false` en session leurre**, où le cadenas lui-même est caché.
     */
    fun observe(): Flow<Boolean>
}
