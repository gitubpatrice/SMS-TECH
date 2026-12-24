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
import com.filestech.sms.domain.model.SendErrorCode
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 2026-12-23 (courriel de Santiago du 19-12) — la requête du chien de garde d'UN envoi MMS, `timeoutPendingSend`, sur
 * du vrai SQLite.
 *
 * Elle passe en échec supposé la seule ligne surveillée, encore en attente, pour la tentative surveillée ; elle ne lit
 * pas l'âge (la minuterie l'a déjà compté, depuis l'envoi et non depuis la création du message) ; et le vrai accusé
 * arrivé ensuite la remplace, comme celle du chien de garde général.
 */
@RunWith(AndroidJUnit4::class)
class ChienDeGardeDUnEnvoiTest {

    private lateinit var db: AppDatabase

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            db.conversationDao().insert(
                ConversationEntity(
                    id = 1,
                    threadId = 1,
                    addressesCsv = "+15551234567",
                    displayName = "Alice",
                    lastMessageAt = 0,
                    lastMessagePreview = null,
                ),
            )
        }
    }

    @After
    fun tearDown() = db.close()

    /** Un MMS sortant créé À L'INSTANT : le chien de garde général, qui lit l'âge, ne le verrait pas. */
    private fun mms(
        status: MessageStatus = MessageStatus.PENDING,
        direction: MessageDirection = MessageDirection.OUTGOING,
        uri: String = "content://mms/1",
        id: Long = 0,
        date: Long = System.currentTimeMillis(),
        type: MessageType = MessageType.MMS,
    ): Long = runBlocking {
        db.messageDao().insert(
            MessageEntity(
                id = id,
                conversationId = 1,
                telephonyUri = uri,
                address = "+15551234567",
                body = "",
                type = type,
                direction = direction,
                date = date,
                dateSent = null,
                status = status,
            ),
        )
    }

    private suspend fun ligne(id: Long) = db.messageDao().findById(id)

    /** La minuterie telle que `MmsSender` l'arme : identifiant, tentative, et la date de création lue à l'envoi. */
    private suspend fun chienDeGarde(id: Long, tentative: Int = 0): Int =
        db.messageDao().timeoutPendingSend(id, tentative, checkNotNull(ligne(id)).date)

    @Test
    fun unEnvoiSansReponsePasseEnEchecSuppose(): Unit = runBlocking {
        val dao = db.messageDao()
        val id = mms()

        assertThat(chienDeGarde(id, 0)).isEqualTo(1)

        assertThat(ligne(id)?.status).isEqualTo(MessageStatus.FAILED)
        assertThat(ligne(id)?.errorCode).isEqualTo(SendErrorCode.WATCHDOG_TIMEOUT)
    }

    /** Le témoin : le chien de garde général, lui, ne touche pas un envoi de l'instant. */
    @Test
    fun leChienDeGardeGeneralNeLeVoyaitPas(): Unit = runBlocking {
        val dao = db.messageDao()
        val id = mms()

        val maintenant = System.currentTimeMillis()

        assertThat(dao.timeoutStalePending(maintenant - QUART_D_HEURE_MS, maintenant - DEMI_HEURE_MS)).isEqualTo(0)

        assertThat(ligne(id)?.status).isEqualTo(MessageStatus.PENDING)
    }

    /**
     * 2026-12-23 (Patrice : « ok pour 30 minutes ») — le chien de garde général attend une demi-heure un MMS, que
     * le service MMS d'Android peut garder autant en attendant le réseau mobile, et un quart d'heure un SMS. Vingt
     * minutes après l'envoi, seul le SMS est dit « non confirmé ».
     */
    @Test
    fun leChienDeGardeGeneralAttendUneDemiHeureUnMms(): Unit = runBlocking {
        val dao = db.messageDao()
        val maintenant = System.currentTimeMillis()
        val photo = mms(date = maintenant - VINGT_MINUTES_MS)
        val texte = mms(uri = "content://sms/2", date = maintenant - VINGT_MINUTES_MS, type = MessageType.SMS)
        val seuilSms = maintenant - QUART_D_HEURE_MS
        val seuilMms = maintenant - DEMI_HEURE_MS

        assertThat(dao.findStalePending(seuilSms, seuilMms, limit = 10).map { it.id }).containsExactly(texte)
        assertThat(dao.timeoutStalePending(seuilSms, seuilMms)).isEqualTo(1)

        assertThat(ligne(photo)?.status).isEqualTo(MessageStatus.PENDING)
        assertThat(ligne(texte)?.status).isEqualTo(MessageStatus.FAILED)
    }

    /** Contrôle positif du précédent : passé la demi-heure, le MMS est rattrapé lui aussi. */
    @Test
    fun unMmsSansReponseDepuisPlusDUneDemiHeureFinitNonConfirme(): Unit = runBlocking {
        val dao = db.messageDao()
        val maintenant = System.currentTimeMillis()
        val photo = mms(date = maintenant - DEMI_HEURE_MS - 60_000L)
        val seuilSms = maintenant - QUART_D_HEURE_MS
        val seuilMms = maintenant - DEMI_HEURE_MS

        assertThat(dao.findStalePending(seuilSms, seuilMms, limit = 10).map { it.id }).containsExactly(photo)
        assertThat(dao.timeoutStalePending(seuilSms, seuilMms)).isEqualTo(1)

        assertThat(ligne(photo)?.errorCode).isEqualTo(SendErrorCode.WATCHDOG_TIMEOUT)
    }

    /** La minuterie de la tentative 0 sonne après le renvoi : elle ne touche pas la tentative 1. */
    @Test
    fun laMinuterieDUneTentativePerimeeNeTouchePasLaSuivante(): Unit = runBlocking {
        val dao = db.messageDao()
        val id = mms()
        chienDeGarde(id, 0)
        assertThat(dao.openNextSendAttempt(id, System.currentTimeMillis())).isEqualTo(1)

        assertThat(chienDeGarde(id, 0)).isEqualTo(0)
        assertThat(ligne(id)?.status).isEqualTo(MessageStatus.PENDING)

        // Contrôle positif : celle de la tentative 1, elle, s'applique.
        assertThat(chienDeGarde(id, 1)).isEqualTo(1)
        assertThat(ligne(id)?.status).isEqualTo(MessageStatus.FAILED)
    }

    @Test
    fun unEnvoiRegleNEstPasTouche(): Unit = runBlocking {
        val dao = db.messageDao()
        val envoye = mms(MessageStatus.SENT, uri = "content://mms/1")
        val echoue = mms(MessageStatus.PENDING, uri = "content://mms/2")
        dao.promoteStatusMonotonic(echoue, MessageStatus.FAILED, 3, errorCode = 4, attempt = null)
        val recu = mms(MessageStatus.PENDING, MessageDirection.INCOMING, uri = "content://mms/3")

        assertThat(chienDeGarde(envoye)).isEqualTo(0)
        assertThat(chienDeGarde(echoue)).isEqualTo(0)
        assertThat(chienDeGarde(recu)).isEqualTo(0)

        assertThat(ligne(envoye)?.status).isEqualTo(MessageStatus.SENT)
        // Le vrai échec garde le code d'Android, qui dit pourquoi.
        assertThat(ligne(echoue)?.errorCode).isEqualTo(4)
        assertThat(ligne(recu)?.status).isEqualTo(MessageStatus.PENDING)
    }

    /** Seule la ligne surveillée bascule : sa voisine, en attente elle aussi, a sa propre minuterie. */
    @Test
    fun seuleLaLigneSurveilleeBascule(): Unit = runBlocking {
        val dao = db.messageDao()
        val surveillee = mms(uri = "content://mms/1")
        val voisine = mms(uri = "content://mms/2")

        chienDeGarde(surveillee, 0)

        assertThat(ligne(voisine)?.status).isEqualTo(MessageStatus.PENDING)
    }

    /** Le résultat d'Android arrive après la minuterie (réseau mobile retrouvé) : il remplace la supposition. */
    @Test
    fun unEnvoiTardifRemplaceLaSupposition(): Unit = runBlocking {
        val dao = db.messageDao()
        val id = mms()
        chienDeGarde(id, 0)

        assertThat(dao.promoteStatusMonotonic(id, MessageStatus.SENT, 1, null, null)).isEqualTo(1)

        assertThat(ligne(id)?.status).isEqualTo(MessageStatus.SENT)
        assertThat(ligne(id)?.errorCode).isNull()
    }

    /**
     * Relecture data-room du 2026-12-23 : l'effacement d'urgence détruit la base, et sa numérotation repart de 1. La
     * minuterie d'un envoi d'avant ne doit pas frapper le message neuf qui a reçu le même identifiant : la date de
     * création, lue à l'envoi, les distingue.
     */
    @Test
    fun unIdentifiantRedonneNEstPasTouche(): Unit = runBlocking {
        val dao = db.messageDao()
        val ancien = mms(id = 7, date = AVANT)
        dao.delete(ancien)
        val neuf = mms(id = 7, date = APRES, uri = "content://mms/2")
        assertThat(neuf).isEqualTo(ancien)

        assertThat(dao.timeoutPendingSend(7, 0, AVANT)).isEqualTo(0)
        assertThat(ligne(7)?.status).isEqualTo(MessageStatus.PENDING)

        // Contrôle positif : la minuterie du message neuf, elle, s'applique.
        assertThat(dao.timeoutPendingSend(7, 0, APRES)).isEqualTo(1)
    }

    private companion object {
        const val AVANT = 1_766_000_000_000L
        const val APRES = 1_766_000_600_000L
        const val QUART_D_HEURE_MS = 15L * 60L * 1_000L
        const val VINGT_MINUTES_MS = 20L * 60L * 1_000L

        /** Le seuil d'un MMS, celui de `TelephonySyncWorker` : l'attente du service MMS d'Android. */
        const val DEMI_HEURE_MS = com.filestech.sms.system.scheduler.TelephonySyncWorker.ATTENTE_MAX_SERVICE_MMS_MS
    }
}
