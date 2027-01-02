package com.filestech.sms.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.data.repository.ConversationRepositoryImpl
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 2027-01-02 — deux conversations peuvent montrer la même image, sous un seul accès durable : le rendre en changeant
 * l'une faisait disparaître celle de l'autre au redémarrage. JUnit 4 par le moteur vintage : corps en bloc.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class AvatarPartageTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    private val depot = ConversationRepositoryImpl(
        database = db,
        conversationDao = db.conversationDao(),
        messageDao = mockk(),
        attachmentDao = mockk(),
        appLock = mockk(),
        vaultSession = mockk(),
        blockedRepo = mockk(),
        notifier = mockk(),
        contactRepo = mockk(),
        telephonyReader = mockk(),
        phoneIdentity = mockk(),
        eraser = mockk(),
        io = Dispatchers.Unconfined,
    )

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun conversation(numero: String, avatar: String?): Long = db.conversationDao().insert(
        ConversationEntity(
            threadId = null,
            addressesCsv = numero,
            displayName = null,
            lastMessageAt = 0L,
            lastMessagePreview = null,
            avatarUri = avatar,
        ),
    )

    @Test
    fun `l'image n'est a rendre que si plus personne ne la montre`() {
        runBlocking {
            val alice = conversation("+33600000001", PHOTO)
            val bruno = conversation("+33600000002", PHOTO)

            assertThat(depot.setAppearance(alice, null, null)).isNull()
            assertThat(depot.setAppearance(bruno, null, AUTRE)).isEqualTo(PHOTO)
        }
    }

    @Test
    fun `garder la meme image, ou n'en avoir aucune, ne rend rien`() {
        runBlocking {
            val alice = conversation("+33600000001", PHOTO)
            val bruno = conversation("+33600000002", null)

            assertThat(depot.setAppearance(alice, ROUGE, PHOTO)).isNull()
            assertThat(depot.setAppearance(bruno, ROUGE, AUTRE)).isNull()
            assertThat(db.conversationDao().findById(bruno)?.avatarUri).isEqualTo(AUTRE)
        }
    }

    private companion object {
        const val PHOTO = "content://media/picker/0/photo/1"
        const val AUTRE = "content://media/picker/0/photo/2"
        const val ROUGE = 0xFFC62828.toInt()
    }
}
