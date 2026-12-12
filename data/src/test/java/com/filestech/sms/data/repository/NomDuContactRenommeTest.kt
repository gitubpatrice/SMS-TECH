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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * 2026-12-12 (courriel de Jovanna, Pixel 9a sous GrapheneOS) — **le nom d'une conversation à deux suit le contact
 * renommé.**
 *
 * Deux contacts renommés gardaient leur ancien nom dans la liste, après l'arrêt de l'application, le redémarrage du
 * téléphone, le retrait puis le retour de la permission Contacts : le nom était écrit en base une fois, à la création,
 * puis seulement complété s'il était vide.
 */
class NomDuContactRenommeTest {

    private val database = mockk<AppDatabase>()
    private val conversationDao = mockk<ConversationDao>(relaxed = true)

    /** Les contacts d'Android, leur état (date de la dernière modification), et ce qui en a été demandé. */
    private class Contacts(var noms: Map<String, String>, var etat: Long?) : ContactRepository {
        var recherches = 0
        var toutOublie = 0
        override suspend fun lookupByPhone(rawPhone: String): Contact? {
            recherches++
            return noms[rawPhone]?.let {
                Contact(id = 1L, displayName = it, phones = listOf(ContactPhone(PhoneAddress.of(rawPhone))))
            }
        }
        override suspend fun listAll(): List<Contact> = emptyList()
        override suspend fun toutOublier() {
            toutOublie++
        }
        override suspend fun etatDesContacts(): Long? = etat
    }

    private val contacts = Contacts(mapOf(ANNA to "Anna Berg", BJORN to "Björn"), etat = 1_000L)

    @BeforeEach
    fun transactionDirecte() {
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { database.withTransaction(any<suspend () -> Unit>()) } coAnswers {
            secondArg<suspend () -> Unit>().invoke()
        }
    }

    @AfterEach
    fun liberer() = unmockkStatic("androidx.room.RoomDatabaseKt")

    private fun depot(contactRepo: ContactRepository = contacts) = ConversationRepositoryImpl(
        database = database,
        conversationDao = conversationDao,
        messageDao = mockk(),
        attachmentDao = mockk(),
        appLock = mockk(),
        vaultSession = mockk(),
        blockedRepo = mockk(),
        notifier = mockk(),
        contactRepo = contactRepo,
        telephonyReader = mockk(),
        phoneIdentity = mockk(),
        eraser = mockk(),
        io = Dispatchers.Unconfined,
    )

    private fun aDeux(id: Long, numero: String, nom: String?) = ConversationEntity(
        id = id,
        threadId = null,
        addressesCsv = numero,
        displayName = nom,
        lastMessageAt = 0L,
        lastMessagePreview = null,
    )

    @Test
    fun `le cas de Jovanna - le contact renomme donne son nouveau nom a la conversation`() = runTest {
        val anna = aDeux(4L, ANNA, nom = "Anna")
        val bjorn = aDeux(5L, BJORN, nom = "Björn")
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(anna, bjorn)
        coEvery { conversationDao.findById(4L) } returns anna

        depot().rafraichirNomsDesContacts()

        coVerify(exactly = 1) { conversationDao.setDisplayName(4L, "Anna Berg") }
        // Björn n'a pas changé : rien à écrire.
        coVerify(exactly = 0) { conversationDao.setDisplayName(5L, any()) }
        // Le nom gardé en mémoire le temps du processus aurait été l'ancien.
        assertThat(contacts.toutOublie).isEqualTo(1)
    }

    @Test
    fun `contacts inchanges depuis le dernier passage - une lecture, aucune recherche`() = runTest {
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(aDeux(4L, ANNA, nom = "Anna Berg"))
        val depot = depot()
        depot.rafraichirNomsDesContacts()
        val apresLePremier = contacts.recherches

        depot.rafraichirNomsDesContacts()
        depot.rafraichirNomsDesContacts()

        assertThat(contacts.recherches).isEqualTo(apresLePremier)
        assertThat(contacts.toutOublie).isEqualTo(1)
        coVerify(exactly = 1) { conversationDao.snapshotOneToOneConversations() }
    }

    @Test
    fun `un contact renomme pendant la vie du processus - le passage suivant le voit`() = runTest {
        val anna = aDeux(4L, ANNA, nom = "Anna Berg")
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(anna)
        coEvery { conversationDao.findById(4L) } returns anna
        val depot = depot()
        depot.rafraichirNomsDesContacts()
        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }

        // Renommée dans l'application Contacts : le fournisseur avance sa date de modification.
        contacts.noms = mapOf(ANNA to "Anna B.", BJORN to "Björn")
        contacts.etat = 2_000L
        depot.rafraichirNomsDesContacts()

        coVerify(exactly = 1) { conversationDao.setDisplayName(4L, "Anna B.") }
        assertThat(contacts.toutOublie).isEqualTo(2)
    }

    @Test
    fun `etat illisible - un passage au premier appel du processus, puis plus rien`() = runTest {
        // La date de modification ne se lit pas (requête refusée par le fournisseur), mais les contacts, si : le
        // passage du démarrage, celui qui corrige le nom périmé, ne doit pas en dépendre.
        contacts.etat = null
        val anna = aDeux(4L, ANNA, nom = "Anna")
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(anna)
        coEvery { conversationDao.findById(4L) } returns anna
        val depot = depot()

        depot.rafraichirNomsDesContacts()
        val apresLePremier = contacts.recherches
        depot.rafraichirNomsDesContacts()

        coVerify(exactly = 1) { conversationDao.setDisplayName(4L, "Anna Berg") }
        assertThat(contacts.recherches).isEqualTo(apresLePremier)
    }

    @Test
    fun `deux appels en meme temps - un seul passage`() = runTest {
        // La liste et le fil l'appellent tous deux au démarrage.
        val porte = CompletableDeferred<Unit>()
        val lente = object : ContactRepository by contacts {
            override suspend fun lookupByPhone(rawPhone: String): Contact? {
                porte.await()
                return contacts.lookupByPhone(rawPhone)
            }
        }
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(aDeux(4L, ANNA, nom = "Anna Berg"))
        val depot = depot(lente)

        val premier = launch { depot.rafraichirNomsDesContacts() }
        val second = launch { depot.rafraichirNomsDesContacts() }
        // Les deux démarrent avant l'ouverture de la porte : le premier attend sa recherche, le second le verrou.
        runCurrent()
        porte.complete(Unit)
        premier.join()
        second.join()

        coVerify(exactly = 1) { conversationDao.snapshotOneToOneConversations() }
    }

    @Test
    fun `un contact que plus rien ne nomme - le nom connu reste, il ne redevient pas un numero`() = runTest {
        contacts.noms = emptyMap()
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(aDeux(4L, ANNA, nom = "Anna"))

        depot().rafraichirNomsDesContacts()

        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `une conversation modifiee pendant les recherches n'est pas ecrasee`() = runTest {
        val lu = aDeux(4L, ANNA, nom = "Anna")
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(lu)
        // Entre la lecture et l'écriture, un autre passage lui a déjà donné un nom.
        coEvery { conversationDao.findById(4L) } returns lu.copy(displayName = "Anna Berg")

        depot().rafraichirNomsDesContacts()

        coVerify(exactly = 0) { conversationDao.setDisplayName(any(), any()) }
    }

    @Test
    fun `un passage interrompu a l'ecriture est refait au suivant`() = runTest {
        val anna = aDeux(4L, ANNA, nom = "Anna")
        coEvery { conversationDao.snapshotOneToOneConversations() } returns listOf(anna)
        coEvery { conversationDao.findById(4L) } returns anna
        coEvery { conversationDao.setDisplayName(4L, any()) } throws IllegalStateException("base fermée") andThen Unit
        val depot = depot()

        runCatching { depot.rafraichirNomsDesContacts() }
        depot.rafraichirNomsDesContacts()

        // Sans changement des contacts entre les deux : l'état n'avait pas été retenu, le passage est refait.
        coVerify(exactly = 2) { conversationDao.setDisplayName(4L, "Anna Berg") }
    }

    private companion object {
        const val ANNA = "+46701234567"
        const val BJORN = "+46709876543"
    }
}
