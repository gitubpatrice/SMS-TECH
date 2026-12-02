package com.filestech.sms.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Les deux colonnes de réaction se lisent par personne, pas par colonne : `reactionEmoji` est la
 * réaction de l'AUTRE partie que l'auteur, `authorReactionEmoji` celle de l'auteur sur son message.
 */
class MessageReactionsTest {

    private fun message(direction: Message.Direction, autre: String?, auteur: String?) = Message(
        id = 1L,
        conversationId = 1L,
        address = "+33612345678",
        body = "Salut",
        type = Message.Type.SMS,
        direction = direction,
        date = 1_000L,
        dateSent = 1_000L,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
        reactionEmoji = autre,
        authorReactionEmoji = auteur,
    )

    @Test
    fun `sur un message recu, ma reaction est celle de l'autre partie`() {
        val m = message(Message.Direction.INCOMING, autre = "❤️", auteur = "👍")
        assertThat(m.myReaction).isEqualTo("❤️")
        assertThat(m.theirReaction).isEqualTo("👍")
    }

    @Test
    fun `sur un message envoye, ma reaction est celle de l'auteur`() {
        val m = message(Message.Direction.OUTGOING, autre = "❤️", auteur = "👍")
        assertThat(m.myReaction).isEqualTo("👍")
        assertThat(m.theirReaction).isEqualTo("❤️")
    }

    @Test
    fun `le badge montre la sienne puis la mienne, ou rien`() {
        assertThat(message(Message.Direction.INCOMING, autre = "❤️", auteur = "👍").combinedReactions)
            .isEqualTo("👍❤️")
        assertThat(message(Message.Direction.OUTGOING, autre = "❤️", auteur = null).combinedReactions)
            .isEqualTo("❤️")
        assertThat(message(Message.Direction.OUTGOING, autre = null, auteur = null).combinedReactions).isNull()
    }
}
