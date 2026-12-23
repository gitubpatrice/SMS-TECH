package com.filestech.sms.data.local.db

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-23 (Santiago) — `ConversationDao.observeVaultHasUnread`, la lecture du point sur le cadenas.
 *
 * Vrai seulement pour une conversation DU Coffre, non lue : un non-lu de la liste ordinaire a déjà sa pastille et ne
 * doit pas allumer le cadenas. La sourdine compte aussi : le Coffre n'offre aucun moyen de la lever.
 */
@RunWith(AndroidJUnit4::class)
class NonLusDuCoffreDaoTest {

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
    fun unNonLuDuCoffreAllumeLePoint(): Unit = runBlocking {
        db.conversationDao().insert(conv("+33600000001", inVault = true, nonLus = 1))

        assertThat(db.conversationDao().observeVaultHasUnread().first()).isTrue()
    }

    /** Une conversation mise en sourdine avant d'entrer au Coffre allume le point comme les autres. */
    @Test
    fun uneConversationEnSourdineAllumeLePointAussi(): Unit = runBlocking {
        db.conversationDao().insert(conv("+33600000001", inVault = true, nonLus = 2, enSourdine = true))

        assertThat(db.conversationDao().observeVaultHasUnread().first()).isTrue()
    }

    /** Contrôles « rien » : hors Coffre, lu, Coffre vide. */
    @Test
    fun niHorsCoffreNiLu(): Unit = runBlocking {
        val dao = db.conversationDao()
        assertThat(dao.observeVaultHasUnread().first()).isFalse()

        dao.insert(conv("+33600000001", inVault = false, nonLus = 3))
        dao.insert(conv("+33600000002", inVault = true, nonLus = 0))

        assertThat(dao.observeVaultHasUnread().first()).isFalse()
    }

    private fun conv(address: String, inVault: Boolean, nonLus: Int, enSourdine: Boolean = false) =
        ConversationEntity(
            threadId = null,
            addressesCsv = address,
            displayName = null,
            lastMessageAt = 1_000L,
            lastMessagePreview = null,
            unreadCount = nonLus,
            muted = enSourdine,
            inVault = inVault,
        )
}
