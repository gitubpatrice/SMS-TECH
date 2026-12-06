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
 * 2026-12-02 — **un identifiant de SMS redonné, et le Coffre** : le contrat du DAO sur lequel repose
 * `TelephonySyncManager.rattraperLesIdentifiantsRedonnes`, sur une vraie base. Les adresses dont la ligne locale est un
 * message effacé du système passent par `deleteByTelephonyUris`, qui épargne le Coffre dans sa requête même ; ce qui
 * reste est au Coffre et n'est que détaché ; le nouveau message prend alors l'adresse (index unique). Le gestionnaire
 * lui-même (transaction, curseur, notifications) est mesuré sur émulateur, pas ici (relecture GPT : cette KDoc disait
 * le contraire).
 */
@RunWith(AndroidJUnit4::class)
class IdentifiantRedonneCoffreDaoTest {

    private lateinit var db: AppDatabase

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private companion object {
        const val CONV_OUVERTE = 1L
        const val CONV_COFFRE = 2L
        const val ADRESSE_OUVERTE = "content://sms/40"
        const val ADRESSE_COFFRE = "content://sms/41"
    }

    // ⚠️ Corps de BLOC : JUnit4 exige des méthodes `void` (cf. ReconcileDeletionsPreviewTest).
    @Before
    fun setUp() { runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db.conversationDao().insert(conversation(CONV_OUVERTE, "+33611111111", inVault = false))
        db.conversationDao().insert(conversation(CONV_COFFRE, "+33622222222", inVault = true))
        db.messageDao().insert(message(id = 1L, convId = CONV_OUVERTE, uri = ADRESSE_OUVERTE, body = "efface ailleurs"))
        db.messageDao().insert(message(id = 2L, convId = CONV_COFFRE, uri = ADRESSE_COFFRE, body = "au coffre"))
    } }

    @After
    fun tearDown() = db.close()

    @Test
    fun le_coffre_est_detache_jamais_efface_et_le_nouveau_message_prend_l_adresse() { runBlocking {
        val dao = db.messageDao()
        val adresses = listOf(ADRESSE_OUVERTE, ADRESSE_COFFRE)

        // 1. Le chemin du rapprochement : seule la ligne hors Coffre part.
        assertThat(dao.deleteByTelephonyUris(adresses)).isEqualTo(1)
        assertThat(dao.findById(1L)).isNull()

        // 2. Ce qui reste est au Coffre : détaché, jamais effacé.
        val restantes = dao.findByTelephonyUris(adresses)
        assertThat(restantes.map { it.id }).containsExactly(2L)
        restantes.forEach { dao.detacherDuSysteme(it.id) }
        val coffre = dao.findById(2L)
        assertThat(coffre).isNotNull()
        assertThat(coffre!!.body).isEqualTo("au coffre")
        assertThat(coffre.telephonyUri).isNull()

        // 3. Les nouveaux messages prennent les deux adresses : l'index unique ne les refuse plus.
        val inseres = dao.insertAll(
            listOf(
                message(id = 0L, convId = CONV_OUVERTE, uri = ADRESSE_OUVERTE, body = "nouveau 40"),
                message(id = 0L, convId = CONV_OUVERTE, uri = ADRESSE_COFFRE, body = "nouveau 41"),
            ),
        )
        assertThat(inseres.all { it > 0L }).isTrue()
        assertThat(dao.findByTelephonyUri(ADRESSE_COFFRE)?.body).isEqualTo("nouveau 41")
    } }

    private fun conversation(id: Long, address: String, inVault: Boolean) =
        ConversationEntity(
            id = id,
            threadId = id,
            addressesCsv = address,
            displayName = null,
            lastMessageAt = 1_000L,
            lastMessagePreview = "",
            unreadCount = 0,
            inVault = inVault,
        )

    private fun message(id: Long, convId: Long, uri: String, body: String) = MessageEntity(
        id = id,
        conversationId = convId,
        telephonyUri = uri,
        address = "+3360000000$convId",
        body = body,
        type = MessageType.SMS,
        direction = MessageDirection.INCOMING,
        date = 1_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = MessageStatus.DELIVERED,
    )
}
