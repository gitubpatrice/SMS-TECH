package com.filestech.sms.data.local.db

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-24 — une réaction reçue ne se pose jamais sur une ligne masquée (la trace d'une réaction que NOUS avons
 * envoyée) : le badge n'y paraîtrait nulle part, et le SMS du correspondant non plus.
 */
@RunWith(AndroidJUnit4::class)
class CibleDUneReactionDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun laReactionViseLeDernierMessageVisibleEtNonLaTraceDUneReaction(): Unit = runBlocking {
        val conversation = db.conversationDao().insert(
            ConversationEntity(
                threadId = null,
                addressesCsv = "+33600000001",
                displayName = null,
                lastMessageAt = 2L,
                lastMessagePreview = "Bonjour",
            ),
        )
        val dao = db.messageDao()
        val visible = dao.insert(message(conversation, "Bonjour", date = 1_000L, masque = false))
        dao.insert(message(conversation, "Bonjour, trace", date = 2_000L, masque = true))

        assertThat(dao.findMostRecentOutgoing(conversation)?.id).isEqualTo(visible)
        assertThat(dao.findMostRecentOutgoingAfter(conversation, 0L)?.id).isEqualTo(visible)
        assertThat(dao.findMostRecentOutgoingAfter(conversation, 1_500L)).isNull()
        assertThat(dao.findMostRecentOutgoingByBodyPrefix(conversation, "Bonjour")?.id).isEqualTo(visible)
        assertThat(dao.findRecentOutgoingForConversation(conversation, 10).map { it.id }).containsExactly(visible)
    }

    private fun message(conversation: Long, corps: String, date: Long, masque: Boolean) = MessageEntity(
        conversationId = conversation,
        telephonyUri = null,
        address = "+33600000001",
        body = corps,
        type = MessageType.SMS,
        direction = MessageDirection.OUTGOING,
        date = date,
        dateSent = null,
        read = true,
        starred = false,
        status = MessageStatus.SENT,
        errorCode = null,
        subId = null,
        scheduledAt = null,
        attachmentsCount = 0,
        hidden = masque,
    )
}
