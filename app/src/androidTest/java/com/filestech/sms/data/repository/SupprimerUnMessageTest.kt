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
import com.google.common.truth.Truth.assertWithMessage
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
 * datée du 1er janvier 1970 (« Dec 31, 1969 » aux États-Unis). Un brouillon, un envoi programmé ou un réglage la
 * retiennent ; le Coffre aussi (`VaultPurgeRetryTest`). Les réactions cachées qui ne répondent plus à rien partent avec
 * le dernier message.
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
        // La conversation partie, toutes ses notifications avec elle (un échec d'envoi, par exemple).
        assertThat(annulations.conversations).containsExactly(ALICE)
    }

    /**
     * Un réglage garde la conversation : sans lui, un expéditeur mis en sourdine se remettrait à sonner au message
     * suivant. Chaque réglage est essayé seul ; « archivée » seule ne retient pas ([uneArchiveeSansSourdinePart]).
     */
    @Test
    fun unReglageGardeLaConversation(): Unit = runBlocking {
        val reglages: List<Pair<String, (ConversationEntity) -> ConversationEntity>> = listOf(
            "épinglée" to { c -> c.copy(pinned = true) },
            "en sourdine" to { c -> c.copy(muted = true) },
            "archivée et en sourdine" to { c -> c.copy(archived = true, muted = true) },
            "nom" to { c -> c.copy(customName = "Famille") },
            "couleur" to { c -> c.copy(bubbleColorArgb = 0xFF2E7D32.toInt()) },
            "photo" to { c -> c.copy(avatarUri = "content://media/external/images/media/1") },
            "sonnerie" to { c -> c.copy(notificationChannelId = "conv_10") },
        )
        for ((nom, reglage) in reglages) {
            conversation(nonLus = 0, reglage = reglage)
            val seul = recu(lu = true, date = 1_000L)

            eraser().eraseMessage(seul)

            assertWithMessage(nom).that(db.messageDao().findById(seul)).isNull()
            assertWithMessage(nom).that(db.conversationDao().findById(ALICE)).isNotNull()
            db.conversationDao().delete(ALICE)
        }
        assertThat(annulations.conversations).isEmpty()
    }

    /** Témoin de [unReglageGardeLaConversation] : le prochain message la sortirait des Archives, elle part. */
    @Test
    fun uneArchiveeSansSourdinePart(): Unit = runBlocking {
        conversation(nonLus = 0, reglage = { it.copy(archived = true) })
        val seul = recu(lu = true, date = 1_000L)

        eraser().eraseMessage(seul)

        assertThat(db.conversationDao().findById(ALICE)).isNull()
    }

    /**
     * Les réactions cachées répondaient aux messages supprimés : elles partent avec le dernier, copie système comprise
     * (elle cite le début du message), et ne retiennent plus la conversation.
     */
    @Test
    fun lesReactionsOrphelinesPartentAvecLeDernierMessage(): Unit = runBlocking {
        conversation(nonLus = 0)
        val seul = recu(lu = true, date = 1_000L)
        val reaction = reactionCachee(date = 2_000L)
        val copies = EffaceurEspion(accepte = true)

        eraser(copies).eraseMessage(seul)

        assertThat(copies.effaces).containsExactly(seul, reaction)
        assertThat(db.messageDao().findById(reaction)).isNull()
        assertThat(db.conversationDao().findById(ALICE)).isNull()
    }

    /** Une réaction dont la copie système résiste reste, et la conversation avec elle : sinon elle reviendrait en bulle. */
    @Test
    fun uneReactionDontLaCopieResteGardeLaConversation(): Unit = runBlocking {
        conversation(nonLus = 0)
        val seul = recu(lu = true, date = 1_000L)
        val reaction = reactionCachee(date = 2_000L)

        eraser(EffaceurEspion(accepte = false)).eraseMessage(seul)

        assertThat(db.messageDao().findById(seul)).isNull()
        assertThat(db.messageDao().findById(reaction)).isNotNull()
        assertThat(db.conversationDao().findById(ALICE)).isNotNull()
    }

    /** Témoin : tant qu'un message visible reste, les réactions ne sont pas touchées, ni leur copie système. */
    @Test
    fun lesReactionsRestentTantQuUnMessageReste(): Unit = runBlocking {
        conversation(nonLus = 0)
        recu(lu = true, date = 1_000L, corps = "Premier")
        val second = recu(lu = true, date = 2_000L, corps = "Second")
        val reaction = reactionCachee(date = 3_000L)
        val copies = EffaceurEspion(accepte = true)

        eraser(copies).eraseMessage(second)

        assertThat(copies.effaces).containsExactly(second)
        assertThat(db.messageDao().findById(reaction)).isNotNull()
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
        assertThat(annulations.conversations).isEmpty()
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

    /** Retient les messages dont on lui demande la copie système ; [accepte] dit si elle part. */
    private class EffaceurEspion(private val accepte: Boolean) : SystemCopyEraser {
        val effaces = mutableListOf<Long>()
        override fun erase(message: MessageEntity): Boolean {
            effaces += message.id
            return accepte || !message.hidden
        }
    }

    private fun eraser(copies: SystemCopyEraser = ToutSEfface) = ConversationEraser(
        db,
        db.conversationDao(),
        db.messageDao(),
        copies,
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

    private suspend fun conversation(
        nonLus: Int,
        brouillon: String? = null,
        reglage: (ConversationEntity) -> ConversationEntity = { it },
    ) {
        db.conversationDao().insert(
            reglage(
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
            ),
        )
    }

    /** Une sentinelle de réaction, comme `ConversationMirror.upsertReactionSentinel` l'écrit. */
    private suspend fun reactionCachee(date: Long): Long = db.messageDao().insert(
        MessageEntity(
            conversationId = ALICE,
            telephonyUri = "content://sms/$date",
            address = ADRESSE,
            body = "",
            type = MessageType.SMS,
            direction = MessageDirection.INCOMING,
            date = date,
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
