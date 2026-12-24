package com.filestech.sms.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.sms.PhoneIdentity
import com.filestech.sms.data.sms.PhoneNumberWireFormatter
import com.filestech.sms.domain.mms.MediaAttachmentSpec
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.reaction.IncomingReactionDecoder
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
import java.io.File

/**
 * Une réaction d'iPhone à une pièce jointe vise le dernier message envoyé du MÊME genre, sur un vrai Room :
 * `an image` une image fixe, `an attachment` tout le reste (vocal, vidéo, GIF…).
 */
@RunWith(AndroidJUnit4::class)
class ReactionPieceJointeTest {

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
    fun uneImageViseLaDerniereImageEtPasLeVocalPlusRecent(): Unit = runBlocking {
        val photo = envoyer("image/jpeg", date = 1_000L)
        envoyer("audio/amr", date = 2_000L)

        val applique = reagir("Reacted ❤️ to an image")

        assertThat(applique?.targetMessageId).isEqualTo(photo)
    }

    @Test
    fun unePieceJointeViseLeDernierNonImage(): Unit = runBlocking {
        val gif = envoyer("image/gif", date = 1_000L)
        envoyer("image/jpeg", date = 2_000L)

        val applique = reagir("Loved an attachment")

        assertThat(applique?.targetMessageId).isEqualTo(gif)
    }

    @Test
    fun uneVideoNeVaPasAuVocalPlusRecent(): Unit = runBlocking {
        val video = envoyer("video/mp4", date = 1_000L)
        val vocal = envoyer("audio/amr", date = 2_000L)

        assertThat(reagir("Loved a movie")?.targetMessageId).isEqualTo(video)
        assertThat(reagir("Reacted 👍 to an audio message")?.targetMessageId).isEqualTo(vocal)
    }

    @Test
    fun sansMessageDuBonGenreLeSmsResteUnTexte(): Unit = runBlocking {
        envoyer("audio/amr", date = 1_000L)

        assertThat(reagir("Liked an image")).isNull()
    }

    private suspend fun reagir(corps: String): ConversationMirror.ReactionApplied? {
        val decode = IncomingReactionDecoder.decode(corps)!!
        return mirror.applyIncomingReaction(
            address = ALICE,
            emoji = decode.emoji,
            bodyPrefix = decode.previewPrefix,
            kind = decode.kind,
            wasTruncated = decode.wasTruncated,
            pieceJointe = decode.pieceJointe,
        )
    }

    private suspend fun envoyer(mimeType: String, date: Long): Long = mirror.upsertOutgoingMediaMms(
        address = ALICE,
        attachments = listOf(MediaAttachmentSpec(File(context.cacheDir, "piece-$date"), mimeType)),
        textBody = "",
        date = date,
        subId = null,
    )

    private companion object {
        const val ALICE = "+33612345678"
    }
}
