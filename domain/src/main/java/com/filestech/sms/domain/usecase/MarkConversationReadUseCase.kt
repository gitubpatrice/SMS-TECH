package com.filestech.sms.domain.usecase

import com.filestech.sms.domain.repository.ConversationRepository
import javax.inject.Inject

class MarkConversationReadUseCase @Inject constructor(
    private val repo: ConversationRepository,
) {
    /** @param retirerNotifications cf. [ConversationRepository.markRead]. */
    suspend operator fun invoke(conversationId: Long, retirerNotifications: Boolean = true) =
        repo.markRead(conversationId, retirerNotifications)
}
