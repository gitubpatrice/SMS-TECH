package com.filestech.sms.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.data.local.datastore.SettingsRepository
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.local.db.entity.ConversationEntity
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.NotificationSettings
import com.filestech.sms.domain.settings.NotificationStyle
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 2026-12-24 — la sonnerie propre à une conversation : son canal naît à la demande, porte les notifications de cette
 * conversation et d'elle seule, et disparaît avec elle. La base est simulée par une table en mémoire.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SonneriesDeConversationTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val nm: NotificationManager = contexte.getSystemService(NotificationManager::class.java)
    private val table = mutableMapOf<Long, ConversationEntity>()
    private val dao = mockk<ConversationDao>()
    private val sonneries = SonneriesDeConversation(contexte, dao, Dispatchers.Unconfined)
    private var style = NotificationStyle.HEADS_UP

    @Before
    fun preparer() {
        shadowOf(contexte as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannelInitializer(contexte).ensureDefaultChannels()
        table[ALICE] = conversation(ALICE)
        table[BRUNO] = conversation(BRUNO)
        coEvery { dao.findById(any()) } answers { table[firstArg()] }
        coEvery { dao.setSonnerie(any(), any()) } answers {
            val c = table[firstArg<Long>()]?.takeUnless { it.inVault }
            if (c != null) table[c.id] = c.copy(notificationChannelId = secondArg())
            if (c == null) 0 else 1
        }
        coEvery { dao.sonneries() } answers { voulues() }
        every { dao.observeSonneries() } answers { flowOf(voulues()) }
    }

    private fun voulues() = table.values.filterNot { it.inVault }.mapNotNull { it.notificationChannelId }

    private fun conversation(id: Long) = ConversationEntity(
        id = id,
        threadId = id,
        addressesCsv = "+3361234567$id",
        displayName = "Alice Martin",
        lastMessageAt = 0,
        lastMessagePreview = null,
    )

    private fun canaux() = nm.notificationChannels
        .map { it.id }
        .filter { it.startsWith(SonneriesDeConversation.PREFIXE) }

    private fun canalDeLaNotification(conversation: Long): String {
        val reglages = mockk<SettingsRepository>()
        coEvery { reglages.hydratedOrNull() } returns
            AppSettings(notifications = NotificationSettings(enabled = true, style = style))
        val notificateur = IncomingMessageNotifier(
            context = contexte,
            settings = reglages,
            contacts = mockk(relaxed = true),
            activeConversationTracker = ActiveConversationTracker(),
            conversationDao = dao,
            intentToken = mockk(relaxed = true),
            sonneries = sonneries,
            io = Dispatchers.Unconfined,
        )
        runBlocking { notificateur.notifyIncoming("+3361234567$conversation", "Bonjour", conversation, conversation) }
        return shadowOf(nm).activeNotifications
            .single { it.tag == conversationTagFor(conversation) }.notification.channelId
    }

    @Test
    fun `une sonnerie choisie porte les notifications de sa conversation, pas des autres`(): Unit = runBlocking {
        val canal = sonneries.preparer(ALICE)

        assertThat(canal).isNotNull()
        assertThat(canaux()).containsExactly(canal)
        assertThat(sonneries.aUneSonnerie(ALICE)).isTrue()
        assertThat(sonneries.aUneSonnerie(BRUNO)).isFalse()
        assertThat(canalDeLaNotification(ALICE)).isEqualTo(canal)
        assertThat(canalDeLaNotification(BRUNO)).isEqualTo(NotificationChannelInitializer.CHANNEL_INCOMING)
    }

    @Test
    fun `elle l'emporte sur le style silencieux`(): Unit = runBlocking {
        style = NotificationStyle.SILENT
        val canal = sonneries.preparer(ALICE)

        assertThat(canalDeLaNotification(ALICE)).isEqualTo(canal)
        assertThat(canalDeLaNotification(BRUNO)).isEqualTo(NotificationChannelInitializer.CHANNEL_INCOMING_SILENT)
    }

    /** Mesuré le 2026-12-24 sur Android 14 : « Bannière seule » sonnait, malgré « Pas de pop-up, pas de son ». */
    @Test
    fun `le style banniere seule part sur un canal qui ne sonne pas, sauf sonnerie propre`(): Unit = runBlocking {
        style = NotificationStyle.BANNER
        val canal = sonneries.preparer(ALICE)

        val general = nm.getNotificationChannel(canalDeLaNotification(BRUNO))
        assertThat(general.importance).isLessThan(NotificationManager.IMPORTANCE_DEFAULT)
        assertThat(canalDeLaNotification(ALICE)).isEqualTo(canal)
    }

    @Test
    fun `en sourdine, aucune notification malgre la sonnerie`(): Unit = runBlocking {
        sonneries.preparer(ALICE)
        table[ALICE] = table.getValue(ALICE).copy(muted = true)

        val poste = runCatching { canalDeLaNotification(ALICE) }

        assertThat(poste.isFailure).isTrue()
        assertThat(shadowOf(nm).activeNotifications).isEmpty()
    }

    /** Le canal se lit dans les réglages d'Android, hors du verrou de l'application : ni nom, ni numéro, ni identifiant. */
    @Test
    fun `le canal ne dit pas de qui il s'agit`(): Unit = runBlocking {
        val canal = nm.getNotificationChannel(sonneries.preparer(ALICE))
        val visible = "${canal.id} ${canal.name} ${canal.description}"

        assertThat(visible).doesNotContain("Alice")
        assertThat(visible).doesNotContain("612345671")
        assertThat(canal.importance).isEqualTo(NotificationManager.IMPORTANCE_HIGH)
    }

    /** Sortir de la page d'Android sans rien choisir ne doit pas changer ce qu'on entend. */
    @Test
    fun `le canal nait avec le son et la vibration des autres messages`(): Unit = runBlocking {
        val son = Uri.parse("content://media/internal/audio/media/42")
        // Le canal simulé est rendu par référence : le modifier ici, c'est l'utilisateur qui le règle dans Android.
        nm.getNotificationChannel(NotificationChannelInitializer.CHANNEL_INCOMING).apply {
            setSound(son, Notification.AUDIO_ATTRIBUTES_DEFAULT)
            enableVibration(false)
        }

        val canal = nm.getNotificationChannel(sonneries.preparer(ALICE))

        assertThat(canal.sound).isEqualTo(son)
        assertThat(canal.shouldVibrate()).isFalse()
    }

    @Test
    fun `demander deux fois garde le meme canal`(): Unit = runBlocking {
        val premier = sonneries.preparer(ALICE)

        assertThat(sonneries.preparer(ALICE)).isEqualTo(premier)
        assertThat(canaux()).containsExactly(premier)
    }

    @Test
    fun `revenir au son par defaut retire ce canal et lui seul`(): Unit = runBlocking {
        sonneries.preparer(ALICE)
        val deBruno = sonneries.preparer(BRUNO)

        sonneries.retirer(ALICE)

        assertThat(canaux()).containsExactly(deBruno)
        assertThat(canalDeLaNotification(ALICE)).isEqualTo(NotificationChannelInitializer.CHANNEL_INCOMING)
    }

    @Test
    fun `une conversation supprimee ou entree au Coffre perd son canal`(): Unit = runBlocking {
        sonneries.preparer(ALICE)
        sonneries.preparer(BRUNO)
        table.remove(ALICE)
        table[BRUNO] = table.getValue(BRUNO).copy(inVault = true)

        sonneries.suivre()

        assertThat(canaux()).isEmpty()
        // Les canaux de l'application, eux, restent.
        assertThat(nm.getNotificationChannel(NotificationChannelInitializer.CHANNEL_INCOMING)).isNotNull()
    }

    @Test
    fun `au Coffre ou disparue, une conversation n'obtient pas de sonnerie`(): Unit = runBlocking {
        table[ALICE] = table.getValue(ALICE).copy(inVault = true)

        assertThat(sonneries.preparer(ALICE)).isNull()
        assertThat(sonneries.preparer(99L)).isNull()
        assertThat(canaux()).isEmpty()
    }

    /** Restauration d'une sauvegarde : l'identifiant peut revenir sans son canal, qui vit dans Android. */
    @Test
    fun `un identifiant sans canal vaut pas de sonnerie, et le suivant repart de zero`(): Unit = runBlocking {
        val perdu = SonneriesDeConversation.PREFIXE + "perdu"
        table[ALICE] = table.getValue(ALICE).copy(notificationChannelId = perdu)

        assertThat(sonneries.aUneSonnerie(ALICE)).isFalse()
        assertThat(canalDeLaNotification(ALICE)).isEqualTo(NotificationChannelInitializer.CHANNEL_INCOMING)
        assertThat(sonneries.preparer(ALICE)).isNotEqualTo(perdu)
    }

    @Test
    fun `une base illisible ne retire aucun canal`(): Unit = runBlocking {
        val canal = sonneries.preparer(ALICE)
        coEvery { dao.sonneries() } throws IllegalStateException("base illisible")

        sonneries.suivre()

        assertThat(canaux()).containsExactly(canal)
    }

    @Test
    fun `tout effacer retire les sonneries et garde les canaux de l'application`(): Unit = runBlocking {
        sonneries.preparer(ALICE)

        AllNotificationsCancellerImpl(contexte).retirerLesSonneries()

        assertThat(canaux()).isEmpty()
        assertThat(nm.getNotificationChannel(NotificationChannelInitializer.CHANNEL_INCOMING)).isNotNull()
    }

    private companion object {
        const val ALICE = 1L
        const val BRUNO = 2L
    }
}
