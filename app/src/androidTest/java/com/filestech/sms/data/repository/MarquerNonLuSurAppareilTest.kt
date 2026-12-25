package com.filestech.sms.data.repository

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.TelephonyReader
import com.filestech.sms.domain.model.MessageDirection
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.MessageType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-25 — « marquer comme non lu », sur une vraie base Room (quel message est visé) et sur le vrai fournisseur
 * d'Android (sa copie redevient `READ=0`, un message envoyé ne bouge pas). La seconde partie exige le rôle SMS ; sans
 * lui, elle est ignorée plutôt que verte.
 */
@RunWith(AndroidJUnit4::class)
class MarquerNonLuSurAppareilTest {

    private lateinit var db: AppDatabase

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        runBlocking {
            for (id in listOf(FIL, AUTRE)) {
                db.conversationDao().insert(
                    ConversationEntity(
                        id = id,
                        threadId = id,
                        addressesCsv = "+3361111111$id",
                        displayName = null,
                        lastMessageAt = 0L,
                        lastMessagePreview = null,
                    ),
                )
            }
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun leDernierRecuVisible_estVise(): Unit = runBlocking {
        inserer(1L, FIL, date = 1_000L)
        inserer(2L, FIL, date = 3_000L)
        inserer(3L, FIL, date = 2_000L) // importé après, mais plus ancien
        inserer(4L, FIL, date = 4_000L, sens = MessageDirection.OUTGOING)
        inserer(5L, FIL, date = 5_000L, cachee = true) // sentinelle de réaction
        inserer(6L, AUTRE, date = 6_000L)

        assertThat(db.messageDao().dernierRecu(FIL)?.id).isEqualTo(2L)

        db.messageDao().setRead(2L, false)
        db.conversationDao().recomputeUnreadCount(FIL)
        assertThat(db.conversationDao().findById(FIL)?.unreadCount).isEqualTo(1)
        assertThat(db.conversationDao().findById(AUTRE)?.unreadCount).isEqualTo(0)
    }

    @Test
    fun sansAucunRecu_rienNEstVise(): Unit = runBlocking {
        inserer(1L, FIL, date = 1_000L, sens = MessageDirection.OUTGOING)

        assertThat(db.messageDao().dernierRecu(FIL)).isNull()
    }

    @Test
    fun laCopieDAndroidRedevientNonLue(): Unit = surUneLigneSysteme(Telephony.Sms.MESSAGE_TYPE_INBOX) { uri ->
        assertThat(TelephonyReader(context).markMessageUnreadInSystem(uri.toString())).isEqualTo(1)
        assertThat(lu(uri)).isEqualTo(0)
    }

    @Test
    fun unMessageEnvoyeNeBougePas(): Unit = surUneLigneSysteme(Telephony.Sms.MESSAGE_TYPE_SENT) { uri ->
        assertThat(TelephonyReader(context).markMessageUnreadInSystem(uri.toString())).isEqualTo(0)
        assertThat(lu(uri)).isEqualTo(1)
    }

    private fun surUneLigneSysteme(type: Int, verifier: (Uri) -> Unit) {
        val valeurs = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, "+33000000000")
            put(Telephony.Sms.BODY, "SMS Tech — sonde de test, a supprimer")
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.TYPE, type)
        }
        val creee = runCatching { context.contentResolver.insert(Telephony.Sms.CONTENT_URI, valeurs) }.getOrNull()
        assumeTrue("ecriture dans content://sms refusee, pas de role SMS", creee != null)
        val uri = Uri.parse("content://sms/${creee!!.lastPathSegment}")
        try {
            assumeTrue("lecture de content://sms refusee", runCatching { lu(uri) }.getOrNull() == 1)
            verifier(uri)
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }

    private fun lu(uri: Uri): Int? =
        context.contentResolver.query(uri, arrayOf(Telephony.Sms.READ), null, null, null)?.use {
            if (it.moveToFirst()) it.getInt(0) else null
        }

    private suspend fun inserer(
        id: Long,
        conversation: Long,
        date: Long,
        sens: MessageDirection = MessageDirection.INCOMING,
        cachee: Boolean = false,
    ) {
        db.messageDao().insert(
            MessageEntity(
                id = id,
                conversationId = conversation,
                telephonyUri = "content://sms/$id",
                address = "+3361111111$conversation",
                body = "m$id",
                type = MessageType.SMS,
                direction = sens,
                date = date,
                dateSent = null,
                read = true,
                starred = false,
                status = if (sens == MessageDirection.INCOMING) MessageStatus.RECEIVED else MessageStatus.SENT,
                hidden = cachee,
            ),
        )
    }

    private companion object {
        const val FIL = 1L
        const val AUTRE = 2L
    }
}
