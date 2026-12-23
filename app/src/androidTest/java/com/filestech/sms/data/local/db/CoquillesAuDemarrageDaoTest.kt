package com.filestech.sms.data.local.db

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-23 (Santiago, v1.35.0) — `ConversationDao.deleteAllEmptyConversations`, la purge des conversations vides
 * rejouée au démarrage.
 *
 * Elle retire les lignes vides datées de 1970, et garde celles qui portent encore quelque chose : un brouillon, le Coffre,
 * un message (sentinelle de réaction comprise), ou un réglage — épinglée, en sourdine, nom, couleur, photo. « Archivée »
 * seule n'en est pas un : le prochain message la sortirait des Archives. [lesVraiesCoquillesPartent] est le témoin de
 * [cellesQuiPortentQuelqueChoseRestent].
 */
@RunWith(AndroidJUnit4::class)
class CoquillesAuDemarrageDaoTest {

    private lateinit var db: AppDatabase

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun lesVraiesCoquillesPartent(): Unit = runBlocking {
        val dao = db.conversationDao()
        val vide = dao.insert(conv("+33600000001"))
        val archivee = dao.insert(conv("+33600000002").copy(archived = true))
        val nomBlanc = dao.insert(conv("+33600000003").copy(customName = "   "))
        val brouillonBlanc = dao.insert(conv("+33600000004").copy(draft = " "))

        assertThat(dao.deleteAllEmptyConversations()).isEqualTo(4)
        for (id in listOf(vide, archivee, nomBlanc, brouillonBlanc)) assertThat(dao.findById(id)).isNull()
    }

    @Test
    fun cellesQuiPortentQuelqueChoseRestent(): Unit = runBlocking {
        val dao = db.conversationDao()
        val gardees = listOf(
            conv("+33600000011").copy(pinned = true),
            conv("+33600000012").copy(muted = true),
            conv("+33600000013").copy(archived = true, muted = true),
            conv("+33600000014").copy(customName = "Famille"),
            conv("+33600000015").copy(bubbleColorArgb = 0xFF2E7D32.toInt()),
            conv("+33600000016").copy(avatarUri = "content://media/external/images/media/1"),
            conv("+33600000017").copy(notificationChannelId = "conv_17"),
            conv("+33600000018").copy(draft = "À finir"),
            conv("+33600000019").copy(inVault = true),
        ).map { dao.insert(it) }
        val avecReaction = dao.insert(conv("+33600000020"))
        reactionCachee(avecReaction, "+33600000020")

        assertThat(dao.deleteAllEmptyConversations()).isEqualTo(0)
        for (id in gardees + avecReaction) assertThat(dao.findById(id)).isNotNull()
    }

    private suspend fun reactionCachee(conversationId: Long, adresse: String) {
        db.messageDao().insert(
            MessageEntity(
                conversationId = conversationId,
                telephonyUri = "content://sms/77",
                address = adresse,
                body = "",
                type = MessageType.SMS,
                direction = MessageDirection.INCOMING,
                date = 1_000L,
                dateSent = null,
                read = true,
                starred = false,
                status = MessageStatus.RECEIVED,
                errorCode = null,
                subId = null,
                scheduledAt = null,
                attachmentsCount = 0,
                hidden = true,
            ),
        )
    }

    private fun conv(address: String) = ConversationEntity(
        threadId = null,
        addressesCsv = address,
        displayName = null,
        lastMessageAt = 0L,
        lastMessagePreview = null,
    )
}
