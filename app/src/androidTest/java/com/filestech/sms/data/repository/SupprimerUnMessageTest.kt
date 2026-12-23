package com.filestech.sms.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.local.db.entity.ScheduledMessageEntity
import com.filestech.sms.data.sms.SystemCopyEraser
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
 * 2026-12-18 (courriel du 17-12) — **supprimer un message NON LU ne laisse pas de pastille derrière lui.**
 *
 * « Supprimer » sur la notification efface un message que personne n'a encore ouvert. L'effaceur recalculait
 * l'aperçu de la conversation, pas son compteur de non-lus : la liste aurait gardé une pastille « 1 » sur un message
 * qui n'existait plus. Depuis le fil, le message supprimé était déjà lu, et le défaut ne se voyait pas.
 *
 * 2026-12-23 (Santiago, v1.35.0) — **ni de conversation vide.** Le même geste sur la notification d'un nouveau
 * correspondant ou d'un code à usage unique, donc sur le SEUL message d'une conversation, laissait une ligne sans aperçu
 * datée du 1er janvier 1970 (« Dec 31, 1969 » aux États-Unis). Un brouillon ou un envoi programmé la retiennent ; le
 * Coffre aussi (`VaultPurgeRetryTest`).
 */
@RunWith(AndroidJUnit4::class)
class SupprimerUnMessageTest {

    private lateinit var db: AppDatabase
    private val annulations = AnnulateurDeNotificationsEspion()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private object ToutSEfface : SystemCopyEraser {
        override fun erase(message: MessageEntity): Boolean = true
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun supprimerUnMessageNonLuRetireSaPastilleEtSaNotification(): Unit = runBlocking {
        conversation(nonLus = 2)
        val premier = recu(lu = false, date = 1_000L)
        val second = recu(lu = false, date = 2_000L)

        eraser().eraseMessage(second)

        assertThat(db.messageDao().findById(second)).isNull()
        assertThat(db.conversationDao().findById(ALICE)?.unreadCount).isEqualTo(1)
        assertThat(annulations.messages).containsExactly(ALICE to second)

        eraser().eraseMessage(premier)

        // Le dernier : la conversation part avec lui, pastille comprise.
        assertThat(db.conversationDao().findById(ALICE)).isNull()
    }

    @Test
    fun supprimerLeSeulMessageRetireLaConversation(): Unit = runBlocking {
        conversation(nonLus = 1)
        val code = recu(lu = false, date = 1_000L, corps = "Your code is 482913")

        eraser().eraseMessage(code)

        assertThat(db.messageDao().findById(code)).isNull()
        assertThat(db.conversationDao().findById(ALICE)).isNull()
        assertThat(annulations.messages).containsExactly(ALICE to code)
    }

    /** Témoin : un message sur deux supprimé laisse la conversation, datée et résumée par celui qui reste. */
    @Test
    fun supprimerUnMessageSurDeuxGardeLaConversation(): Unit = runBlocking {
        conversation(nonLus = 0)
        recu(lu = true, date = 1_000L, corps = "Premier")
        val second = recu(lu = true, date = 2_000L, corps = "Second")

        eraser().eraseMessage(second)

        val restante = db.conversationDao().findById(ALICE)
        assertThat(restante?.lastMessageAt).isEqualTo(1_000L)
        assertThat(restante?.lastMessagePreview).isEqualTo("Premier")
    }

    @Test
    fun unBrouillonGardeLaConversation(): Unit = runBlocking {
        conversation(nonLus = 0, brouillon = "À finir")
        val seul = recu(lu = true, date = 1_000L)

        eraser().eraseMessage(seul)

        assertThat(db.conversationDao().findById(ALICE)?.draft).isEqualTo("À finir")
    }

    @Test
    fun unEnvoiProgrammeGardeLaConversation(): Unit = runBlocking {
        conversation(nonLus = 0)
        val seul = recu(lu = true, date = 1_000L)
        db.scheduledMessageDao().upsert(
            ScheduledMessageEntity(
                conversationId = ALICE,
                addressesCsv = ADRESSE,
                body = "Plus tard",
                scheduledAt = System.currentTimeMillis() + 3_600_000L,
                createdAt = System.currentTimeMillis(),
            ),
        )

        eraser().eraseMessage(seul)

        assertThat(db.conversationDao().findById(ALICE)).isNotNull()
    }

    /** Témoin : un message déjà lu (le cas du fil) laisse le compteur des autres tel quel. */
    @Test
    fun supprimerUnMessageLuNeTouchePasAuxAutresNonLus(): Unit = runBlocking {
        conversation(nonLus = 1)
        recu(lu = false, date = 1_000L)
        val lu = recu(lu = true, date = 2_000L)

        eraser().eraseMessage(lu)

        assertThat(db.conversationDao().findById(ALICE)?.unreadCount).isEqualTo(1)
    }

    private fun eraser() = ConversationEraser(
        db,
        db.conversationDao(),
        db.messageDao(),
        ToutSEfface,
        db.scheduledMessageDao(),
        object : com.filestech.sms.domain.scheduler.ScheduledMessageScheduler {
            override fun scheduleAt(scheduledMessageId: Long, epochMillis: Long) = Unit
            override fun cancel(scheduledMessageId: Long) = Unit
        },
        db.attachmentDao(),
        FichiersDePiecesJointes(db.attachmentDao(), db.scheduledMessageDao(), context),
        com.filestech.sms.security.VaultPurgeBarrier(),
        annulations,
    )

    private suspend fun conversation(nonLus: Int, brouillon: String? = null) {
        db.conversationDao().insert(
            ConversationEntity(
                id = ALICE,
                threadId = ALICE,
                addressesCsv = ADRESSE,
                displayName = null,
                lastMessagePreview = "",
                lastMessageAt = 0L,
                unreadCount = nonLus,
                draft = brouillon,
            ),
        )
    }

    private suspend fun recu(lu: Boolean, date: Long, corps: String = "Bonjour"): Long = db.messageDao().insert(
        MessageEntity(
            conversationId = ALICE,
            telephonyUri = null,
            address = ADRESSE,
            body = corps,
            type = MessageType.SMS,
            direction = MessageDirection.INCOMING,
            date = date,
            dateSent = null,
            read = lu,
            starred = false,
            status = MessageStatus.RECEIVED,
            errorCode = null,
            subId = null,
            scheduledAt = null,
            attachmentsCount = 0,
        ),
    )

    private companion object {
        const val ALICE = 10L
        const val ADRESSE = "+33600000001"
    }
}
