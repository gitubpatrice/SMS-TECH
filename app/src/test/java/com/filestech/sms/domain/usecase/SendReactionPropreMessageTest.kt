package com.filestech.sms.domain.usecase

import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.ReactionFormat
import com.filestech.sms.domain.repository.ConversationRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * v1.3.1 (F1) — **aucune réaction à notre propre message ne part**, quel que soit le format, même
 * Tapback qui citerait le message. La réception, elle, pose la réaction d'un correspondant sur son
 * propre message (schema 17) : les deux sens ne sont pas symétriques, et c'est voulu.
 */
class SendReactionPropreMessageTest {

    private val envoye = Message(
        id = 5L,
        conversationId = 7L,
        address = "+33612345678",
        body = "On se voit demain ?",
        type = Message.Type.SMS,
        direction = Message.Direction.OUTGOING,
        date = 1_000L,
        dateSent = 1_000L,
        read = true,
        starred = false,
        status = Message.Status.SENT,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private val sendSms = mockk<SendSmsUseCase>(relaxed = true)

    @Test
    fun `aucun format n'envoie une reaction a notre propre message`() = runTest {
        val repo = mockk<ConversationRepository>()
        coEvery { repo.findMessageById(5L) } returns envoye

        for (format in ReactionFormat.entries) {
            val issue = SendReactionUseCase(sendSms, repo, mockk(relaxed = true)) { emptyList() }
                .invoke(5L, "❤️", format)
            assertThat(issue).isInstanceOf(Outcome.Failure::class.java)
        }
        coVerify(exactly = 0) { sendSms.invoke(any(), any(), any(), any(), any(), any(), any()) }
    }
}
