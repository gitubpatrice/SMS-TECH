package com.filestech.sms.system.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.filestech.sms.R
import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 2026-12-24 — **une sonnerie propre à une conversation.**
 *
 * Depuis Android 8, le son appartient au CANAL de notification, pas à la notification : une conversation qui a sa
 * sonnerie a donc son canal, créé à la demande, et c'est la page d'Android qui propose les sons (aucune permission).
 *
 * L'identifiant du canal est opaque ([UUID]) et gardé sur la ligne de la conversation : ni le numéro ni l'identifiant de
 * conversation, qu'Android conserverait. Le NOM du canal, lisible dans les réglages d'Android sans passer par le verrou
 * de l'application, est neutre pour la même raison.
 *
 * Les canaux suivent la base, et non chacun des chemins qui y touchent : une conversation supprimée, fusionnée ou entrée
 * au Coffre n'a plus de sonnerie dans [ConversationDao.sonneries], et [accorder] retire alors son canal. Dans l'autre
 * sens, un identifiant sans canal (restauration d'une sauvegarde) vaut « pas de sonnerie » : cf. [canalExistant].
 */
@Singleton
class SonneriesDeConversation @Inject constructor(
    @ApplicationContext private val context: Context,
    private val conversationDao: ConversationDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** La base et les canaux changent ensemble : sans lui, [accorder] pourrait retirer un canal qui vient de naître. */
    private val verrou = Mutex()

    private val nm: NotificationManager? get() = context.getSystemService(NotificationManager::class.java)

    /** [id] s'il désigne un canal de sonnerie qui existe vraiment ; `null` : la conversation suit le réglage général. */
    fun canalExistant(id: String?): String? =
        id?.takeIf { it.startsWith(PREFIXE) && nm?.getNotificationChannel(it) != null }

    suspend fun aUneSonnerie(conversationId: Long): Boolean = withContext(io) {
        canalExistant(conversationDao.findById(conversationId)?.notificationChannelId) != null
    }

    /**
     * Le canal de la conversation, créé s'il manque ; `null` si elle ne peut pas en avoir (disparue, ou au Coffre, qui ne
     * notifie rien : la condition est dans la requête d'écriture, pas seulement ici).
     */
    suspend fun preparer(conversationId: Long): String? = withContext(io) {
        verrou.withLock {
            val manager = nm ?: return@withLock null
            val conversation = conversationDao.findById(conversationId)?.takeUnless { it.inVault } ?: return@withLock null
            canalExistant(conversation.notificationChannelId)?.let { return@withLock it }
            val id = PREFIXE + UUID.randomUUID()
            if (conversationDao.setSonnerie(conversationId, id) == 0) return@withLock null
            manager.createNotificationChannel(canal(id).commeLesAutresMessages(manager))
            id
        }
    }

    /** Rend la conversation au réglage général. */
    suspend fun retirer(conversationId: Long) = withContext(io) {
        verrou.withLock {
            conversationDao.setSonnerie(conversationId, null)
            retirerLesOrphelins()
        }
    }

    /** Suit la base tant que l'application vit : à chaque changement des sonneries, les canaux sont remis d'accord. */
    suspend fun suivre() {
        conversationDao.observeSonneries().distinctUntilChanged().collect {
            runCatchingCancellable { accorder() }
                .onFailure { e -> Timber.w(e, "Sonneries : canaux non accordes") }
        }
    }

    /**
     * La base est RELUE sous le verrou : la valeur émise peut être en retard sur une sonnerie choisie entre-temps. Une
     * lecture en échec lève, et rien n'est retiré : ne pas savoir n'est pas « plus aucune sonnerie ».
     */
    internal suspend fun accorder() = withContext(io) { verrou.withLock { retirerLesOrphelins() } }

    private suspend fun retirerLesOrphelins() {
        val manager = nm ?: return
        val voulus = conversationDao.sonneries().toSet()
        canauxDeSonnerie(manager).forEach { c ->
            // Recréer un canal existant ne change que son nom et sa description : ils suivent la langue de l'appli.
            if (c.id in voulus) {
                manager.createNotificationChannel(canal(c.id))
            } else {
                manager.deleteNotificationChannel(c.id)
            }
        }
    }

    private fun canal(id: String) = NotificationChannel(
        id,
        context.getString(R.string.channel_conversation_label),
        NotificationManager.IMPORTANCE_HIGH,
    ).apply {
        description = context.getString(R.string.channel_conversation_desc)
        enableLights(true)
        enableVibration(true)
        setShowBadge(true)
    }

    /**
     * Le canal naît avec le son et la vibration réglés dans Android pour les autres messages : quitter la page d'Android
     * sans rien choisir garde ce son-là. Sous le style « Silencieux », la conversation sonne quand même dès cet instant :
     * la fenêtre l'annonce, et c'est ce qu'on lui demande. Android ignore ces valeurs pour un canal qui existe déjà.
     */
    private fun NotificationChannel.commeLesAutresMessages(manager: NotificationManager) = apply {
        val general = manager.getNotificationChannel(NotificationChannelInitializer.CHANNEL_INCOMING) ?: return@apply
        setSound(general.sound, general.audioAttributes)
        // Le motif d'abord : le poser règle aussi « vibre ou non ».
        vibrationPattern = general.vibrationPattern
        enableVibration(general.shouldVibrate())
    }

    companion object {
        const val PREFIXE = "conversation_sound_"

        private fun canauxDeSonnerie(manager: NotificationManager) =
            manager.notificationChannels.filter { it.id.startsWith(PREFIXE) }

        /** « Supprimer toutes mes données » : sans la base, déjà détruite à ce moment-là. */
        fun retirerTousLesCanaux(manager: NotificationManager) =
            canauxDeSonnerie(manager).forEach { manager.deleteNotificationChannel(it.id) }
    }
}
