package com.filestech.sms.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.PhoneIdentity
import com.filestech.sms.data.sms.PhoneNumberWireFormatter
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.filestech.sms.domain.repository.ContactRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-18 (courriel du 2026-12-17, en 1.34.0) — **un message reçu fait revenir sa conversation des Archives**, sur
 * un vrai Room. Jusqu'ici la réception mettait à jour la date, l'aperçu et les non-lus, jamais l'archivage : la
 * conversation restait dans les Archives, et le message n'apparaissait pas dans la liste.
 *
 * Deux limites, tenues ici aussi : une conversation archivée ET en sourdine reste archivée (rangée pour de bon), et
 * une synchronisation ne vide pas les Archives (elle réécrit des messages anciens).
 */
@RunWith(AndroidJUnit4::class)
class ArchiveeRevientALaReceptionTest {

    private lateinit var db: AppDatabase
    private lateinit var mirror: ConversationMirror
    private val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private object SansContacts : ContactRepository {
        override suspend fun lookupByPhone(rawPhone: String): Contact? = null
        override suspend fun listAll(): List<Contact> = emptyList()
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        mirror = ConversationMirror(
            db,
            db.conversationDao(),
            db.messageDao(),
            db.scheduledMessageDao(),
            db.attachmentDao(),
            SansContacts,
            PhoneIdentity(PhoneNumberWireFormatter(context, SettingsRepository(context, portee))),
            AnnulateurDeNotificationsEspion(),
            Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun unSmsRecuFaitRevenirLaConversationArchivee(): Unit = runBlocking {
        val conversation = conversationArchivee()

        mirror.upsertIncomingSms(ALICE, "tu es là ?", date = 2_000L, dateSent = null, telephonyUri = "content://sms/2")

        assertThat(archivee(conversation)).isFalse()
    }

    @Test
    fun unMmsRecuFaitRevenirLaConversationArchivee(): Unit = runBlocking {
        val conversation = conversationArchivee()

        val recu = mirror.inscrireMmsRecu(
            address = ALICE,
            pieces = emptyList(),
            caption = "regarde",
            previewLabel = "regarde",
            date = 2_000L,
            transactionKey = "cle-1",
        )

        assertThat(recu?.nouveau).isTrue()
        assertThat(archivee(conversation)).isFalse()
    }

    @Test
    fun unSmsDejaMiroiteParUneSynchroFaitAussiRevenirLaConversation(): Unit = runBlocking {
        // La synchronisation a écrit ce SMS entre la copie système et le receveur : il n'est pas « nouveau » pour la
        // base, mais il vient bien d'arriver.
        val premier = mirror.upsertIncomingSms(ALICE, "salut", date = 1_000L, dateSent = null, telephonyUri = URI)
        val conversation = db.messageDao().findById(premier)!!.conversationId
        db.conversationDao().setArchived(conversation, true)

        val second = mirror.upsertIncomingSms(ALICE, "salut", date = 1_000L, dateSent = null, telephonyUri = URI)

        assertThat(second).isEqualTo(premier)
        assertThat(archivee(conversation)).isFalse()
    }

    @Test
    fun uneConversationArchiveeEtEnSourdineResteArchivee(): Unit = runBlocking {
        val conversation = conversationArchivee()
        db.conversationDao().setMuted(conversation, true)

        mirror.upsertIncomingSms(ALICE, "promo", date = 2_000L, dateSent = null, telephonyUri = "content://sms/2")
        mirror.inscrireMmsRecu(
            address = ALICE,
            pieces = emptyList(),
            caption = "promo",
            previewLabel = "promo",
            date = 3_000L,
            transactionKey = "cle-2",
        )

        assertThat(archivee(conversation)).isTrue()
        // Le message est bien arrivé : seule la place de la conversation ne change pas.
        assertThat(db.conversationDao().findById(conversation)!!.unreadCount).isEqualTo(3)
    }

    @Test
    fun uneSynchronisationNeVidePasLesArchives(): Unit = runBlocking {
        mirror.bulkImportFromTelephony(listOf(smsDuFil("content://sms/10", date = 1_000L)))
        val conversation = db.conversationDao().findByThreadId(FIL)!!.id
        db.conversationDao().setArchived(conversation, true)

        mirror.bulkImportFromTelephony(listOf(smsDuFil("content://sms/11", date = 2_000L)))

        assertThat(db.messageDao().findByConversation(conversation)).hasSize(2)
        assertThat(archivee(conversation)).isTrue()
    }

    // ---- Outils ----

    /** Une conversation avec ALICE, qui a déjà un message reçu, puis archivée. */
    private suspend fun conversationArchivee(): Long {
        val id = mirror.upsertIncomingSms(ALICE, "bonjour", date = 1_000L, dateSent = null, telephonyUri = URI)
        val conversation = db.messageDao().findById(id)!!.conversationId
        assertThat(db.conversationDao().setArchived(conversation, true)).isEqualTo(1)
        assertThat(archivee(conversation)).isTrue()
        return conversation
    }

    private suspend fun archivee(conversation: Long): Boolean = db.conversationDao().findById(conversation)!!.archived

    /** `bulkImportFromTelephony` porte le `thread_id` système dans `conversationId`. */
    private fun smsDuFil(uri: String, date: Long) = MessageEntity(
        conversationId = FIL,
        telephonyUri = uri,
        address = ALICE,
        body = "importé",
        type = MessageType.SMS,
        direction = MessageDirection.INCOMING,
        date = date,
        dateSent = date,
        read = false,
        status = MessageStatus.RECEIVED,
    )

    private companion object {
        const val ALICE = "+33612345678"
        const val URI = "content://sms/1"
        const val FIL = 77L
    }
}
