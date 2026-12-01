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
 * 2026-12-01 — `MessageDao.recusAilleursDepuis`, là où le garde-fou « code reçu ailleurs » cherche un code de
 * vérification qu'un envoi reprendrait. Elle doit rendre les messages REÇUS depuis la borne, ailleurs que dans la
 * conversation de l'envoi, les plus récents d'abord — et **jamais un message du Coffre**, qu'un avertissement
 * révélerait en session leurre. [jamaisLeCoffre] est le contrôle négatif de [lesRecusRecentsDesAutresConversations].
 */
@RunWith(AndroidJUnit4::class)
class RecusAilleursDaoTest {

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
    fun lesRecusRecentsDesAutresConversations(): Unit = runBlocking {
        val ici = conversation("+33600000001")
        val ailleurs = conversation("38000")
        val dao = db.messageDao()
        val ancien = dao.insert(message(ailleurs, date = 500L))
        val aLaBorne = dao.insert(message(ailleurs, date = 1_000L)) // reçu à l'instant même de la borne : compté
        val recent = dao.insert(message(ailleurs, date = 2_000L))
        val plusRecent = dao.insert(message(ailleurs, date = 3_000L))
        dao.insert(message(ici, date = 2_500L)) // la conversation de l'envoi
        dao.insert(message(ailleurs, date = 2_600L, direction = MessageDirection.OUTGOING)) // un message envoyé
        dao.insert(message(ailleurs, date = 2_700L, hidden = true)) // une sentinelle de réaction

        val lus = dao.recusAilleursDepuis(depuis = 1_000L, sauf = ici, limite = 10)

        assertThat(lus.map { it.id }).containsExactly(plusRecent, recent, aLaBorne).inOrder()
        assertThat(lus.map { it.id }).doesNotContain(ancien)
        assertThat(dao.recusAilleursDepuis(depuis = 1_000L, sauf = ici, limite = 1).map { it.id })
            .containsExactly(plusRecent)
    }

    @Test
    fun jamaisLeCoffre(): Unit = runBlocking {
        val ici = conversation("+33600000001")
        val coffre = conversation("38000", inVault = true)
        db.messageDao().insert(message(coffre, date = 2_000L))

        assertThat(db.messageDao().recusAilleursDepuis(depuis = 1_000L, sauf = ici, limite = 10)).isEmpty()
    }

    private suspend fun conversation(adresse: String, inVault: Boolean = false): Long =
        db.conversationDao().insert(
            ConversationEntity(
                threadId = null,
                addressesCsv = adresse,
                displayName = null,
                lastMessageAt = 0L,
                lastMessagePreview = null,
                pinned = false,
                archived = false,
                inVault = inVault,
            ),
        )

    private fun message(
        conversationId: Long,
        date: Long,
        direction: MessageDirection = MessageDirection.INCOMING,
        hidden: Boolean = false,
    ) = MessageEntity(
        conversationId = conversationId,
        telephonyUri = null,
        address = "38000",
        body = "Votre code : 482913",
        type = MessageType.SMS,
        direction = direction,
        date = date,
        dateSent = null,
        read = true,
        starred = false,
        status = if (direction == MessageDirection.INCOMING) MessageStatus.RECEIVED else MessageStatus.SENT,
        hidden = hidden,
    )
}
