package com.filestech.sms.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.sms.PhoneIdentity
import com.filestech.sms.data.sms.PhoneNumberWireFormatter
import com.filestech.sms.domain.mms.MediaAttachmentSpec
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.PhoneAddress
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
 * 2026-12-19 (Santiago, Galaxy S25, 1.34.0) — **l'aperçu d'un MMS envoyé sans texte ne montre pas le nom du
 * fichier**, sur un vrai Room.
 *
 * La liste affichait « 🖼️ out-1797647140292-1941ab2c.jpg » : le nom que l'appli donne au fichier en le rangeant.
 * Les envois (à une personne, à un groupe) n'écrivent plus que le libellé, celui d'un MMS reçu ; la passe de
 * démarrage ([ApercuDeMedia.retirerLesNomsDeFichier]) ramène au libellé les aperçus déjà écrits, Archives et Coffre
 * compris, sans toucher un texte écrit par quelqu'un ni un aperçu changé entre-temps.
 */
@RunWith(AndroidJUnit4::class)
class ApercuDUnMmsEnvoyeTest {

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

    // ───── Les envois ─────

    @Test
    fun unePhotoEnvoyeeSansTexteSAnnonceParSonLibelleSeul(): Unit = runBlocking {
        val id = mirror.upsertOutgoingMediaMms(ALICE, listOf(piece("image/jpeg", "jpg")), "", 1_000L, null)

        assertThat(apercuDuMessage(id)).isEqualTo("🖼️")
    }

    @Test
    fun uneLegendeResteLApercu(): Unit = runBlocking {
        val id = mirror.upsertOutgoingMediaMms(ALICE, listOf(piece("image/jpeg", "jpg")), " regarde ", 1_000L, null)

        assertThat(apercuDuMessage(id)).isEqualTo("regarde")
    }

    @Test
    fun chaqueTypeDePieceASonLibelle(): Unit = runBlocking {
        val cas = listOf(
            "video/mp4" to "🎞️",
            "audio/3gpp" to "🎤",
            "text/x-vcard" to "👤",
            "application/pdf" to "📎",
        )
        for ((index, paire) in cas.withIndex()) {
            val (mime, attendu) = paire
            val id = mirror.upsertOutgoingMediaMms(
                "+3361234567$index",
                listOf(piece(mime, "bin")),
                "",
                1_000L + index,
                null,
            )
            assertThat(apercuDuMessage(id)).isEqualTo(attendu)
        }
    }

    @Test
    fun unePhotoEnvoyeeAUnGroupeSansTexteSAnnonceParSonLibelleSeul(): Unit = runBlocking {
        val membres = listOf(PhoneAddress.of(ALICE), PhoneAddress.of(BOB))

        val id = mirror.upsertOutgoingGroupMms(membres, listOf(piece("image/png", "png")), "", 1_000L, null)

        assertThat(apercuDuMessage(id)).isEqualTo("🖼️")
    }

    // ───── Le rattrapage des aperçus déjà écrits ─────

    @Test
    fun lesApercusDejaEcritsPerdentLeNomFabrique_ArchivesEtCoffreCompris(): Unit = runBlocking {
        conversation(1L, "🖼️ out-1797647140292-1941ab2c.jpg")
        conversation(2L, "🎤 voice-1797647140292-a1b2c3d4.3gp", archivee = true)
        conversation(3L, "📎 out-1797647140292-a1b2c3d4.pdf", auCoffre = true)
        conversation(4L, "📎 files-tech.com")
        conversation(5L, "🖼️ IMG_20261218_181500.jpg")
        conversation(6L, "Ok gracias")
        conversation(7L, null)

        val reecrites = ApercuDeMedia.retirerLesNomsDeFichier(db.conversationDao())

        assertThat(reecrites).isEqualTo(3)
        assertThat(apercu(1L)).isEqualTo("🖼️")
        assertThat(apercu(2L)).isEqualTo("🎤")
        assertThat(apercu(3L)).isEqualTo("📎")
        assertThat(apercu(4L)).isEqualTo("📎 files-tech.com")
        assertThat(apercu(5L)).isEqualTo("🖼️ IMG_20261218_181500.jpg")
        assertThat(apercu(6L)).isEqualTo("Ok gracias")
        assertThat(apercu(7L)).isNull()
        // Rejouée, la passe ne trouve plus rien.
        assertThat(ApercuDeMedia.retirerLesNomsDeFichier(db.conversationDao())).isEqualTo(0)
    }

    @Test
    fun unApercuChangeDepuisLaLectureNEstPasEcrase(): Unit = runBlocking {
        conversation(1L, "Ok gracias")

        val reecrites = db.conversationDao().remplacerApercu(1L, "🖼️ out-1797647140292-1941ab2c.jpg", "🖼️")

        assertThat(reecrites).isEqualTo(0)
        assertThat(apercu(1L)).isEqualTo("Ok gracias")
    }

    private fun piece(mime: String, extension: String) = MediaAttachmentSpec(
        file = File(context.cacheDir, "out-1797647140292-1941ab2c.$extension"),
        mimeType = mime,
    )

    private suspend fun apercuDuMessage(messageId: Long): String? {
        val conversation = db.messageDao().findById(messageId)!!.conversationId
        return apercu(conversation)
    }

    private suspend fun apercu(conversation: Long): String? =
        db.conversationDao().findById(conversation)!!.lastMessagePreview

    private suspend fun conversation(
        id: Long,
        apercu: String?,
        archivee: Boolean = false,
        auCoffre: Boolean = false,
    ) {
        db.conversationDao().insert(
            ConversationEntity(
                id = id,
                threadId = id,
                addressesCsv = "+3360000000$id",
                displayName = null,
                lastMessagePreview = apercu,
                lastMessageAt = 1_000L,
                unreadCount = 0,
                archived = archivee,
                inVault = auCoffre,
            ),
        )
    }

    private companion object {
        const val ALICE = "+33612345678"
        const val BOB = "+33698765432"
    }
}
