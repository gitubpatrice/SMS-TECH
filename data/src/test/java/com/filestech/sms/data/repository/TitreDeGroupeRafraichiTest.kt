package com.filestech.sms.data.repository

import androidx.room.withTransaction
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.ContactPhone
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.repository.ContactRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-06 (courriel de Nicole) — **le titre d'un groupe suit les contacts enregistrés après sa création.**
 *
 * Il était calculé une fois et seulement complété s'il était vide : sa capture montrait « Julie …, 1925…, 1540… »
 * en titre, et Kristen, Julie et Pauline dans le détail du même groupe.
 */
class TitreDeGroupeRafraichiTest {

    private val database = mockk<AppDatabase>()
    private val conversationDao = mockk<ConversationDao>(relaxed = true)

    /** Les contacts d'Android, et les numéros dont le cache a été oublié. */
    private class Contacts(var noms: Map<String, String>) : ContactRepository {
        val oublies = mutableListOf<String>()
        override suspend fun lookupByPhone(rawPhone: String): Contact? = noms[rawPhone]?.let {
            Contact(id = 1L, displayName = it, phones = listOf(ContactPhone(PhoneAddress.of(rawPhone))))
        }
        override suspend fun listAll(): List<Contact> = emptyList()
        override suspend fun oublier(rawPhone: String) {
            oublies += rawPhone
        }

        var inconnusOublies = 0
        override suspend fun oublierLesInconnus() {
            inconnusOublies++
        }
    }

    private val contacts = Contacts(mapOf(JULIE to "Julie", KRISTEN to "Kristen", PAULINE to "Pauline"))

    @BeforeEach
    fun transactionDirecte() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction(any<suspend () -> Unit>()) } coAnswers {
            secondArg<suspend () -> Unit>().invoke()
        }
    }

    @AfterEach
    fun liberer() = unmockkStatic("androidx.room.RoomDatabaseKt")

    private fun depot() = ConversationRepositoryImpl(
        database = database,
        conversationDao = conversationDao,
        messageDao = mockk(),
        attachmentDao = mockk(),
        appLock = mockk(),
        vaultSession = mockk(),
        blockedRepo = mockk(),
        notifier = mockk(),
        contactRepo = contacts,
        telephonyReader = mockk(),
        phoneIdentity = mockk(),
        eraser = mockk(),
        io = Dispatchers.Unconfined,
    )

    private fun groupe(
        id: Long,
        titre: String?,
        membres: String = "$JULIE;$KRISTEN;$PAULINE",
        nomChoisi: String? = null,
    ) = ConversationEntity(
        id = id,
        threadId = null,
        addressesCsv = membres,
        displayName = titre,
        lastMessageAt = 0L,
        lastMessagePreview = null,
        customName = nomChoisi,
    )

    @Test
    fun `la capture de Nicole - les deux membres enregistres depuis entrent dans le titre`() = runTest {
        val perime = groupe(7L, titre = "Julie, $KRISTEN, $PAULINE")
        coEvery { conversationDao.snapshotGroupConversations() } returns listOf(perime)
        coEvery { conversationDao.findById(7L) } returns perime

        depot().rafraichirTitresDeGroupe()

        coVerify(exactly = 1) { conversationDao.setDisplayName(7L, "Julie, Kristen, Pauline") }
        // Le passage sur tous les groupes n'oublie que les numéros introuvables (un membre enregistré depuis dans
        // l'application Contacts), pas chaque membre de chaque groupe.
        assertThat(contacts.oublies).isEmpty()
        assertThat(contacts.inconnusOublies).isEqualTo(1)
    }

    @Test
    fun `le groupe ouvert - le cache de ses membres est oublie, puis son titre refait`() = runTest {
        val perime = groupe(7L, titre = "Julie, $KRISTEN, $PAULINE")
        coEvery { conversationDao.findById(7L) } returns perime

        depot().rafraichirTitresDeGroupe(7L)

        // Sinon, un numéro enregistré pendant la vie du processus resterait « sans contact » (cache négatif).
        assertThat(contacts.oublies).containsExactly(JULIE, KRISTEN, PAULINE)
        coVerify(exactly = 1) { conversationDao.setDisplayName(7L, "Julie, Kristen, Pauline") }
    }

    @Test
    fun `une seule conversation - celle demandee, et rien sans changement`() = runTest {
        val ajour = groupe(7L, titre = "Julie, Kristen, Pauline")
        coEvery { conversationDao.findById(7L) } returns ajour

        depot().rafraichirTitresDeGroupe(7L)

        coVerify(exactly = 0) { conversationDao.snapshotGroupConversations() }
        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `une conversation a deux n'est pas un groupe - son titre n'est pas touche`() = runTest {
        coEvery { conversationDao.findById(3L) } returns groupe(3L, titre = "Autre", membres = JULIE)

        depot().rafraichirTitresDeGroupe(3L)

        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `contacts illisibles - le titre connu reste, il ne redevient pas une suite de numeros`() = runTest {
        contacts.noms = emptyMap()
        val nomme = groupe(7L, titre = "Julie, Kristen, Pauline")
        coEvery { conversationDao.snapshotGroupConversations() } returns listOf(nomme)

        depot().rafraichirTitresDeGroupe()

        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `un groupe modifie pendant les recherches n'est pas ecrase`() = runTest {
        val lu = groupe(7L, titre = "Julie, $KRISTEN, $PAULINE")
        coEvery { conversationDao.snapshotGroupConversations() } returns listOf(lu)
        // Entre la lecture et l'écriture : un membre de plus, donc un autre titre à calculer.
        coEvery { conversationDao.findById(7L) } returns lu.copy(addressesCsv = "$JULIE;$KRISTEN;$PAULINE;+15550009999")

        depot().rafraichirTitresDeGroupe()

        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `le nom choisi par l'utilisateur n'est jamais touche - il vit a part`() = runTest {
        val renomme = groupe(7L, titre = "Julie, $KRISTEN, $PAULINE", nomChoisi = "Fam")
        coEvery { conversationDao.snapshotGroupConversations() } returns listOf(renomme)
        coEvery { conversationDao.findById(7L) } returns renomme

        depot().rafraichirTitresDeGroupe()

        // Seul le titre automatique change ; `custom_name` n'a pas d'écrivain ici.
        coVerify(exactly = 1) { conversationDao.setDisplayName(7L, "Julie, Kristen, Pauline") }
        coVerify(exactly = 0) { conversationDao.setCustomName(any(), any()) }
    }

    private companion object {
        const val JULIE = "+15551110000"
        const val KRISTEN = "+15402220000"
        const val PAULINE = "+19253330000"
    }
}
