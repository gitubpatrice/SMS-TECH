package com.filestech.sms.data.local.db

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

/** 2026-12-24 — les requêtes de la sonnerie d'une conversation, sur la vraie base : le Coffre n'en a jamais. */
@RunWith(AndroidJUnit4::class)
class SonneriesDaoTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun entrerAuCoffreFaitPerdreLaSonnerieEtEnSortirNeLaRendPas(): Unit = runBlocking {
        val dao = db.conversationDao()
        val id = dao.insert(conversation("+33600000001"))
        assertThat(dao.setSonnerie(id, "a")).isEqualTo(1)
        assertThat(dao.sonneries()).containsExactly("a")

        dao.setInVault(id, true)
        assertThat(dao.findById(id)?.notificationChannelId).isNull()
        assertThat(dao.findById(id)?.inVault).isTrue()
        assertThat(dao.setSonnerie(id, "b")).isEqualTo(0)

        dao.setInVault(id, false)
        assertThat(dao.findById(id)?.inVault).isFalse()
        assertThat(dao.observeSonneries().first()).isEmpty()
    }

    @Test
    fun sortirDuCoffreNeToucheUneSonnerieNiCelleDesAutres(): Unit = runBlocking {
        val dao = db.conversationDao()
        val une = dao.insert(conversation("+33600000001"))
        val autre = dao.insert(conversation("+33600000002"))
        dao.setSonnerie(une, "a")
        dao.setSonnerie(autre, "b")

        dao.setInVault(une, false)
        dao.setInVault(autre, true)

        assertThat(dao.sonneries()).containsExactly("a")
    }

    private fun conversation(adresse: String) = ConversationEntity(
        threadId = null,
        addressesCsv = adresse,
        displayName = null,
        lastMessageAt = 1L,
        lastMessagePreview = "Bonjour",
    )
}
