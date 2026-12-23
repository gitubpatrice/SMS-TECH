package com.filestech.sms.system.scheduler

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.domain.mms.SurveillanceDesEnvoisMms
import com.filestech.sms.domain.model.MessageType
import com.filestech.sms.system.notifications.OutgoingFailureNotifier
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 2026-12-23 (courriel de Santiago du 19-12) — **le chien de garde d'UN envoi MMS**, armé par `MmsSender` dès
 * qu'Android a pris le message.
 *
 * Santiago (Verizon, données mobiles) : après un premier échec, toutes ses photos sont restées « Envoi… », sans
 * erreur, même après un redémarrage. Le service MMS du système ne rendait plus de verdict (un redémarrage perd aussi
 * ceux qu'il gardait en mémoire), et le seul chien de garde, celui de [TelephonySyncWorker], ne passe qu'à
 * l'ouverture de l'appli, au démarrage du téléphone ou toutes les 12 h, et à un quart d'heure seulement.
 *
 * Celui-ci est propre à l'envoi : WorkManager le garde à travers un redémarrage et le lance appli fermée,
 * [DELAI_MIN] minutes après la prise en charge. Si la ligne attend toujours, pour la même tentative, il la passe en
 * échec SUPPOSÉ (`WATCHDOG_TIMEOUT`, comme le chien de garde général) et l'annonce « non confirmé », sans
 * « Renvoyer » (cf. `OutgoingFailureNotifier.notifierEchec`, `incertain`). Le message est peut-être parti : le vrai
 * accusé, s'il arrive ensuite, remplace l'échec supposé et retire l'avis (`MmsSentReceiver.handleOk`).
 *
 * Un nom unique par message et `REPLACE` : un renvoi réarme la minuterie de sa propre tentative.
 */
@HiltWorker
class ChienDeGardeMmsWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val messageDao: MessageDao,
    // `Lazy` : il n'est atteint que si l'envoi est resté sans réponse.
    private val echecNotifier: dagger.Lazy<OutgoingFailureNotifier>,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val envoi = entree(inputData) ?: return Result.success()
        val messageId = envoi.messageId
        return try {
            val passe = passerEnEchecLEnvoiSansReponse(
                envoi = envoi,
                promouvoir = { messageDao.timeoutPendingSend(it.messageId, it.tentative, it.creeLe) },
                relire = { messageDao.findById(it) },
                retirer = { echecNotifier.get().retirer(it) },
            ) { ligne ->
                echecNotifier.get().notifierEchec(
                    messageId = ligne.id,
                    destinataire = ligne.address,
                    conversationId = ligne.conversationId,
                    mms = ligne.type == MessageType.MMS,
                    incertain = true,
                )
            }
            if (passe) Timber.i("Chien de garde MMS : envoi %d sans reponse, passe en non confirme", messageId)
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            // Base indisponible, le plus souvent : on réessaie un peu, puis le chien de garde général prend le relais.
            Timber.w(t, "Chien de garde MMS : passe echouee pour %d", messageId)
            if (runAttemptCount < TENTATIVES_MAX) Result.retry() else Result.success()
        }
    }

    companion object {
        /**
         * Le délai entre la prise en charge par Android et le verdict « non confirmé » : « quelques minutes », comme
         * promis à Santiago.
         *
         * Une fois le réseau MMS obtenu, le service MMS d'Android rend son verdict en six minutes et quelques au
         * pire : trois essais HTTP au plus, chacun borné par un délai de connexion puis un délai de lecture que fixe
         * l'opérateur (une minute chacun par défaut), avec 2, 4 puis 8 s de pause entre eux (lu dans AOSP le
         * 2026-12-23 : `MmsRequest`, `MmsHttpClient`, `CarrierConfigManager`). Dix minutes les couvrent. Seule
         * l'attente du RÉSEAU mobile peut durer davantage (jusqu'à [TelephonySyncWorker.ATTENTE_MAX_SERVICE_MMS_MS],
         * `MmsNetworkManager`) : le message y est dit « non confirmé », ce qui est vrai, et l'accusé qui arrive ensuite
         * le rétablit.
         */
        internal const val DELAI_MIN = 10L

        private const val TENTATIVES_MAX = 3
        private const val CLE_MESSAGE = "message"
        private const val CLE_TENTATIVE = "tentative"
        private const val CLE_CREE_LE = "cree_le"
        private const val AUCUN_MESSAGE = -1L

        /** `null` ne s'écrit pas dans un `Data` : cette valeur, qu'aucun `send_attempt` ne prend, le représente. */
        private const val TOUTE_TENTATIVE = Int.MIN_VALUE

        /** De même pour une date de création inconnue : aucune ligne n'est datée de là. */
        private const val DATE_INCONNUE = Long.MIN_VALUE

        internal fun nom(messageId: Long): String = "mms_chien_de_garde_$messageId"

        internal fun requete(envoi: EnvoiSurveille): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ChienDeGardeMmsWorker>()
                .setInitialDelay(DELAI_MIN, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        CLE_MESSAGE to envoi.messageId,
                        CLE_TENTATIVE to (envoi.tentative ?: TOUTE_TENTATIVE),
                        CLE_CREE_LE to (envoi.creeLe ?: DATE_INCONNUE),
                    ),
                )
                .build()

        /** L'envoi que porte [donnees], ou `null` sans message : l'inverse de [requete]. */
        internal fun entree(donnees: Data): EnvoiSurveille? {
            val messageId = donnees.getLong(CLE_MESSAGE, AUCUN_MESSAGE).takeIf { it != AUCUN_MESSAGE } ?: return null
            return EnvoiSurveille(
                messageId = messageId,
                tentative = donnees.getInt(CLE_TENTATIVE, TOUTE_TENTATIVE).takeIf { it != TOUTE_TENTATIVE },
                creeLe = donnees.getLong(CLE_CREE_LE, DATE_INCONNUE).takeIf { it != DATE_INCONNUE },
            )
        }

        internal fun planifier(context: Context, envoi: EnvoiSurveille) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(nom(envoi.messageId), ExistingWorkPolicy.REPLACE, requete(envoi))
        }
    }
}

/**
 * L'envoi qu'une minuterie surveille : le message, sa tentative (`null` : quelle qu'elle soit) et sa date de création
 * (`null` : non vérifiée), qui avec l'identifiant désigne CE message, cf. `MessageDao.timeoutPendingSend`.
 */
internal data class EnvoiSurveille(val messageId: Long, val tentative: Int?, val creeLe: Long?)

/** L'implémentation du port domaine : une minuterie WorkManager par envoi, cf. [ChienDeGardeMmsWorker]. */
@Singleton
class SurveillanceDesEnvoisMmsWorkManager @Inject constructor(
    @ApplicationContext private val context: Context,
) : SurveillanceDesEnvoisMms {
    override fun surveiller(messageId: Long, tentative: Int?, creeLe: Long?) =
        ChienDeGardeMmsWorker.planifier(context, EnvoiSurveille(messageId, tentative, creeLe))
}

/**
 * Passe en échec supposé [envoi] s'il attend toujours, et l'annonce.
 *
 * Seule la ligne que CE passage a fait basculer est annoncée ([promouvoir] rend 1) : celle que le chien de garde
 * général a déjà passée en échec l'a déjà été, celle qu'un accusé a réglée n'a rien à dire. L'annonce suit la règle de
 * [annoncerLesNonConfirmes] : relue après la pose, et retirée si un accusé est arrivé entre-temps. Sortie du worker pour
 * être testée sans WorkManager.
 *
 * @return la ligne vient de passer en échec.
 */
internal suspend fun passerEnEchecLEnvoiSansReponse(
    envoi: EnvoiSurveille,
    promouvoir: suspend (EnvoiSurveille) -> Int,
    relire: suspend (Long) -> MessageEntity?,
    retirer: (Long) -> Unit,
    annoncer: suspend (MessageEntity) -> Unit,
): Boolean {
    val avant = relire(envoi.messageId) ?: return false
    if (promouvoir(envoi) == 0) return false
    annoncerLesNonConfirmes(listOf(avant), relire, retirer, annoncer)
    return true
}
