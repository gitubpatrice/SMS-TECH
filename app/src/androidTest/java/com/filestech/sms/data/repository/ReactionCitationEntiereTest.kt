package com.filestech.sms.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.AppDatabase
import com.filestech.sms.data.sms.PhoneIdentity
import com.filestech.sms.data.sms.PhoneNumberWireFormatter
import com.filestech.sms.domain.model.Contact
import com.filestech.sms.domain.model.MessageStatus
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

/**
 * Une réaction dont la citation finit par `…` vise d'abord le message qui est EXACTEMENT cette
 * citation, sur un vrai Room.
 *
 * Un iPhone cite le message entier : `Reacted 👍 to “On verra…”` vise « On verra… », pas le plus
 * récent message commençant par « On verra ». Le match préfixe ne sert plus que si aucun message
 * n'est égal à la citation (citation réellement coupée par un autre SMS Tech).
 *
 * La citation peut aussi viser LEUR message : un iPhone ou Google Messages laisse réagir à son
 * propre message ; la réaction va alors dans `author_reaction_emoji` du message reçu.
 */
@RunWith(AndroidJUnit4::class)
class ReactionCitationEntiereTest {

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
    fun uneCitationFinissantParPointsDeSuspensionViseLeMessageExact(): Unit = runBlocking {
        val vise = envoyer("On verra…", date = 1_000L)
        envoyer("On verra demain", date = 2_000L)

        val applique = reagir("Reacted 👍 to “On verra…”")

        assertThat(applique?.targetMessageId).isEqualTo(vise)
    }

    @Test
    fun lEspaceAvantLesPointsNeChangePasLeMessageVise(): Unit = runBlocking {
        val vise = envoyer("On verra …", date = 1_000L)
        envoyer("On verra demain", date = 2_000L)

        assertThat(reagir("Loved “On verra …”")?.targetMessageId).isEqualTo(vise)
    }

    @Test
    fun sansMessageExactLaCitationCoupeeRetombeSurLePrefixe(): Unit = runBlocking {
        envoyer("On verra plus tard", date = 1_000L)
        val vise = envoyer("On verra demain", date = 2_000L)

        val applique = reagir("Reacted 👍 to «On verra…»")

        assertThat(applique?.targetMessageId).isEqualTo(vise)
    }

    @Test
    fun uneCitationSansMarqueDeDirectionRetrouveLeMessageQuiEnPorte(): Unit = runBlocking {
        // La réception retire LRM/RLM de la citation ; notre message envoyé les garde.
        val vise = envoyer("\u200Fשלום עולם\u200F", date = 1_000L)

        val applique = reagir("Reacted 👍 to “שלום עולם”")

        assertThat(applique?.targetMessageId).isEqualTo(vise)
    }

    @Test
    fun uneReactionASonPropreMessageSePoseSurLeMessageRecu(): Unit = runBlocking {
        envoyer("Coucou", date = 1_000L)
        val leSien = recevoir("Je suis en route", date = 2_000L)

        val applique = reagir("👍 to “Je suis en route”")

        assertThat(applique?.targetMessageId).isEqualTo(leSien)
        assertThat(applique?.aSonPropreMessage).isTrue()
        val ligne = db.messageDao().findById(leSien)!!
        assertThat(ligne.authorReactionEmoji).isEqualTo("👍")
        assertThat(ligne.reactionEmoji).isNull()
    }

    @Test
    fun aTexteEgalNotreMessagePasseAvantLeSienMemePlusRecent(): Unit = runBlocking {
        // On réagit d'ordinaire à ce qu'on a reçu : le correspondant, à NOS messages.
        val notre = envoyer("ok", date = 1_000L)
        val leSien = recevoir("ok", date = 2_000L)

        assertThat(reagir("Reacted ❤️ to “ok”")?.targetMessageId).isEqualTo(notre)
        assertThat(db.messageDao().findById(leSien)!!.authorReactionEmoji).isNull()

        // Entre nos messages, le plus récent.
        envoyer("ok", date = 3_000L).also { recent ->
            assertThat(reagir("Reacted 👍 to “ok”")?.targetMessageId).isEqualTo(recent)
        }
    }

    @Test
    fun nosMessagesRestentAPorteeQuandIlEcritBeaucoup(): Unit = runBlocking {
        // Avant, la fenêtre de 50 couvrait nos seuls envois : ses messages à lui ne la remplissent pas.
        val notre = envoyer("On se voit à 8h ?", date = 1_000L)
        repeat(60) { i -> recevoir("message $i", date = 2_000L + i) }

        assertThat(reagir("Loved “On se voit à 8h ?”")?.targetMessageId).isEqualTo(notre)
    }

    @Test
    fun uneCitationAvecEspaceInsecableRetrouveLeMessage(): Unit = runBlocking {
        val notre = envoyer("Ça va\u202F? On part à 9h", date = 1_000L)

        assertThat(reagir("Reacted 👍 to «Ça va\u202F? On part à 9h»")?.targetMessageId).isEqualTo(notre)
        assertThat(reagir("Reacted 👍 to «Ça va ? On part à 9h»")?.targetMessageId).isEqualTo(notre)
    }

    /** 2026-12-24 — une égalité sur SON message passe avant une ressemblance sur le nôtre. */
    @Test
    fun leSienMotPourMotPasseAvantLeDebutDuNotre(): Unit = runBlocking {
        envoyer("On verra demain", date = 1_000L)
        val leSien = recevoir("On verra…", date = 2_000L)

        val applique = reagir("👍 to “On verra…”")

        assertThat(applique?.targetMessageId).isEqualTo(leSien)
        assertThat(applique?.aSonPropreMessage).isTrue()
    }

    /** 2026-12-24 — « I… » irait au premier message commençant par « I », et le SMS disparaîtrait du fil. */
    @Test
    fun uneCitationCoupeeTropCourteNeDesignePersonne(): Unit = runBlocking {
        val notre = envoyer("Il pleut", date = 1_000L)

        assertThat(reagir("Loved “I…”")).isNull()
        assertThat(db.messageDao().findById(notre)!!.reactionEmoji).isNull()

        // Contrôle positif : mot pour mot, la longueur ne compte pas.
        val court = envoyer("I…", date = 2_000L)
        assertThat(reagir("Loved “I…”")?.targetMessageId).isEqualTo(court)
        assertThat(reagir("Loved “Il pleu…”")?.targetMessageId).isEqualTo(notre)
    }

    private suspend fun recevoir(corps: String, date: Long): Long = mirror.upsertIncomingSms(
        address = ALICE,
        body = corps,
        date = date,
        dateSent = date,
        telephonyUri = null,
    )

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

    private suspend fun envoyer(corps: String, date: Long): Long = mirror.upsertOutgoingSms(
        address = ALICE,
        body = corps,
        date = date,
        telephonyUri = null,
        subId = null,
        initialStatus = MessageStatus.SENT,
        replyToMessageId = null,
        localMirrorBody = null,
    )

    private companion object {
        const val ALICE = "+33612345678"
    }
}
