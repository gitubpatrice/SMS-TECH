package com.filestech.sms.data.repository

import androidx.room.withTransaction
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.TelephonyReader
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** 2026-12-25 — « marquer comme non lu » : le message, le compteur, puis la copie d'Android, qui ne défait rien. */
class MarquerNonLuTest {

    private val database = mockk<AppDatabase>()
    private val conversationDao = mockk<ConversationDao>(relaxed = true)
    private val messageDao = mockk<MessageDao>(relaxed = true)
    private val telephonyReader = mockk<TelephonyReader>()

    @BeforeEach
    fun transactionDirecte() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction(any<suspend () -> MessageEntity?>()) } coAnswers {
            secondArg<suspend () -> MessageEntity?>().invoke()
        }
        every { telephonyReader.markMessageUnreadInSystem(any()) } returns 1
    }

    @AfterEach
    fun liberer() = unmockkStatic("androidx.room.RoomDatabaseKt")

    private fun depot() = ConversationRepositoryImpl(
        database = database,
        conversationDao = conversationDao,
        messageDao = messageDao,
        attachmentDao = mockk(),
        appLock = mockk(),
        vaultSession = mockk(),
        blockedRepo = mockk(),
        notifier = mockk(),
        contactRepo = mockk(),
        telephonyReader = telephonyReader,
        phoneIdentity = mockk(),
        eraser = mockk(),
        io = Dispatchers.Unconfined,
    )

    private fun recu(uri: String?) = mockk<MessageEntity> {
        every { id } returns 42L
        every { telephonyUri } returns uri
    }

    @Test
    fun `le dernier recu devient non lu, le compteur suit, Android aussi`() = runTest {
        coEvery { messageDao.dernierRecu(7L) } returns recu("content://sms/9")

        assertThat(depot().markUnread(7L)).isTrue()

        coVerifyOrder {
            messageDao.setRead(42L, false)
            conversationDao.recomputeUnreadCount(7L)
            telephonyReader.markMessageUnreadInSystem("content://sms/9")
        }
    }

    @Test
    fun `sans message recu, rien ne change`() = runTest {
        coEvery { messageDao.dernierRecu(7L) } returns null

        assertThat(depot().markUnread(7L)).isFalse()

        coVerify(exactly = 0) { messageDao.setRead(any(), any()) }
        coVerify(exactly = 0) { conversationDao.recomputeUnreadCount(any()) }
        verify(exactly = 0) { telephonyReader.markMessageUnreadInSystem(any()) }
    }

    @Test
    fun `un refus d'Android ne defait pas le marquage`() = runTest {
        coEvery { messageDao.dernierRecu(7L) } returns recu("content://mms/9")
        every { telephonyReader.markMessageUnreadInSystem(any()) } throws SecurityException("role SMS perdu")

        assertThat(depot().markUnread(7L)).isTrue()
        coVerify(exactly = 1) { messageDao.setRead(42L, false) }
    }

    @Test
    fun `un message sans copie systeme se marque quand meme`() = runTest {
        coEvery { messageDao.dernierRecu(7L) } returns recu(uri = null)

        assertThat(depot().markUnread(7L)).isTrue()
        verify(exactly = 0) { telephonyReader.markMessageUnreadInSystem(any()) }
    }
}
