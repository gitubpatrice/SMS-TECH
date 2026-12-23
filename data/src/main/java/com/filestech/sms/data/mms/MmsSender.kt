package com.filestech.sms.data.mms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.FileProvider
import com.filestech.sms.core.result.AppError
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.mms.MmsAttachment
import com.filestech.sms.domain.mms.MmsDispatcher
import com.filestech.sms.domain.mms.SurveillanceDesEnvoisMms
import com.filestech.sms.pdu.NotifyRespInd
import com.filestech.sms.pdu.PduComposer
import com.filestech.sms.pdu.PduHeaders
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dispatches an MMS `m-send.req` PDU via [SmsManager.sendMultimediaMessage] (Android 5+, API 21).
 *
 * Android takes care of the heavy lifting: APN selection, MMSC HTTP POST, transient retries,
 * and PDU response parsing. We only need to:
 *   1. encode the PDU bytes (via [MmsBuilder])
 *   2. drop them into a [FileProvider]-shareable file
 *   3. wire a [PendingIntent] that funnels the result back to [MmsSentReceiver]
 *
 * The PDU file is short-lived — [MmsSentReceiver] deletes it on dispatch completion.
 *
 * v1.2.4 refactor: the voice + media send paths used to be two near-identical 70-line blocks
 * of cleanup-on-each-failure. They now share a single [dispatchMms] private engine — public
 * `sendVoiceMms` / `sendMediaMms` are thin wrappers that differ only in input validation and
 * which `MmsBuilder` overload they pick for PDU encoding.
 */
@Singleton
class MmsSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val builder: MmsBuilder,
    private val systemWriteback: MmsSystemWriteback,
    private val messageDao: MessageDao,
    private val wireFormatter: com.filestech.sms.data.sms.PhoneNumberWireFormatter,
    @IoDispatcher private val io: CoroutineDispatcher,
    // 2026-12-23 (courriel de Santiago) — le chien de garde propre à chaque envoi, cf. [dispatchMms].
    private val surveillance: SurveillanceDesEnvoisMms,
) : MmsDispatcher {

    /**
     * Encodes and dispatches a voice MMS. Returns immediately after [SmsManager] takes ownership
     * — the final SENT/FAILED status arrives asynchronously via [MmsSentReceiver].
     *
     * @param localMessageId the Room id of the outgoing message (passed back via the
     *   PendingIntent so the receiver can update the correct row)
     */
    override suspend fun sendVoiceMms(
        localMessageId: Long,
        recipients: List<String>,
        audioFile: File,
        mimeType: String,
        subId: Int?,
        requestDeliveryReport: Boolean,
    ): Outcome<Unit> = withContext(io) {
        if (recipients.isEmpty()) return@withContext Outcome.Failure(AppError.Validation("no recipients"))
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext Outcome.Failure(AppError.Validation("audio file missing"))
        }
        val attachments = listOf(
            MmsAttachment(audioFile, mimeType, MmsAttachment.Kind.AUDIO),
        )
        // E.164 normalisation for the PDU "To" field only (foreign-SIM routing). The system
        // writeback below keeps the raw recipients — symmetric with the SMS path.
        val wireRecipients = recipients.map { wireFormatter.toWireFormat(it, subId) }
        dispatchMms(
            localMessageId = localMessageId,
            recipients = recipients,
            attachments = attachments,
            // v1.3.10 revert — le caption "🎤" causait une régression d'envoi sur
            // Samsung One UI (test S24 FE 2026-05-18). On revient à null en attendant
            // de comprendre l'origine du rejet OEM. À re-tenter avec un caption ASCII
            // pur (ex: ".") ou via un toggle settings opt-in.
            textBody = null,
            subId = subId,
            attempt = 0,
            encodePdu = {
                builder.buildVoiceSendReq(
                    audioFile = audioFile,
                    mimeType = mimeType,
                    recipients = wireRecipients,
                    requestDeliveryReport = requestDeliveryReport,
                )
            },
        )
    }

    /**
     * Generic media-MMS dispatch — works with any combination of audio / image / video / file
     * parts + an optional text body. Calls into [MmsBuilder.buildMultipartSendReq] which already
     * knows how to encode the multipart SMIL for non-voice MIME types and which uses reflection
     * compat for Samsung One UI 6+.
     */
    override suspend fun sendMediaMms(
        localMessageId: Long,
        recipients: List<String>,
        attachments: List<MmsAttachment>,
        textBody: String?,
        subId: Int?,
        requestDeliveryReport: Boolean,
        attempt: Int,
    ): Outcome<Unit> = withContext(io) {
        if (recipients.isEmpty()) return@withContext Outcome.Failure(AppError.Validation("no recipients"))
        if (attachments.isEmpty() && textBody.isNullOrBlank()) {
            return@withContext Outcome.Failure(AppError.Validation("no payload"))
        }
        for (a in attachments) {
            if (!a.file.exists() || a.file.length() == 0L) {
                return@withContext Outcome.Failure(AppError.Validation("attachment file missing: ${a.file.name}"))
            }
        }
        // E.164 normalisation for the PDU "To" field only (foreign-SIM routing). The system
        // writeback below keeps the raw recipients — symmetric with the SMS path.
        val wireRecipients = recipients.map { wireFormatter.toWireFormat(it, subId) }
        dispatchMms(
            localMessageId = localMessageId,
            recipients = recipients,
            attachments = attachments,
            textBody = textBody,
            subId = subId,
            attempt = attempt,
            encodePdu = {
                builder.buildMultipartSendReq(
                    attachments = attachments,
                    textBody = textBody,
                    recipients = wireRecipients,
                    requestDeliveryReport = requestDeliveryReport,
                )
            },
        )
    }

    /**
     * The shared dispatch engine for both send paths. Lifecycle:
     *
     *  1. Mirror the outbox row into `content://mms` so the message survives a reinstall even
     *     if the result broadcast never fires (Samsung One UI does not writeback on its own).
     *  2. Encode the PDU via the provided [encodePdu] closure (voice vs multipart).
     *  3. Persist the PDU bytes to a FileProvider-mapped cache file.
     *  4. Build the FileProvider URI that the OS reads from.
     *  5. Wire the result PendingIntent (explicit-class so the receiver stays `exported=false`).
     *  6. Hand off to `SmsManager.sendMultimediaMessage`.
     *
     * Every failure path rolls back: deletes the cache file if it was created, deletes the
     * system OUTBOX row if we inserted one. Caller gets a typed [Outcome.Failure].
     */
    /**
     * v1.2.7 audit Q1 — Mutex par `localMessageId`. Sérialise les `dispatchMms` concurrents
     * pour un même message Room (cas double-tap "Retry" rapide). Sans ce mutex, deux retries
     * pouvaient lire le même `mmsSystemId` stale, supprimer la même row, et créer deux nouvelles
     * rows OUTBOX dans `content://mms` (la 1ère devenant alors orpheline indélétable). Une
     * `ConcurrentHashMap` parce que `computeIfAbsent` y est atomique ; les entrées ne sont
     * jamais supprimées (faible empreinte : 1 Mutex par message en cours de dispatch).
     */
    private val perMessageLocks = ConcurrentHashMap<Long, Mutex>()

    private fun lockFor(localMessageId: Long): Mutex =
        perMessageLocks.computeIfAbsent(localMessageId) { Mutex() }

    private suspend fun dispatchMms(
        localMessageId: Long,
        recipients: List<String>,
        attachments: List<MmsAttachment>,
        textBody: String?,
        subId: Int?,
        attempt: Int,
        encodePdu: () -> ByteArray?,
    ): Outcome<Unit> = lockFor(localMessageId).withLock {
        // 2026-12-23 — la ligne que le chien de garde de cet envoi surveillera (cf. plus bas) : sa tentative et sa date de
        // création, qui font son identité. Lue ICI, avant toute écriture dans `content://mms` (relecture Claude) : plus
        // bas, une annulation à cette suspension laissait la ligne système insérée sans retour arrière.
        val surveillee = com.filestech.sms.core.result.runCatchingCancellable {
            messageDao.findById(localMessageId)
        }.getOrNull()

        // v1.2.6 audit F2 idempotence retry + v1.2.7 audit Q2 atomicité — délimité par le mutex
        // au-dessus : un retry concurrent attend la fin de la séquence (find → delete → insert
        // → setMmsSystemId) avant de lire à son tour.
        // v1.28.5 — une annulation remonte, sinon `null` laissait la ligne systeme precedente
        // orpheline dans `content://mms`, visible des autres applications.
        com.filestech.sms.core.result.runCatchingCancellable { messageDao.findMmsSystemId(localMessageId) }
            .getOrNull()
            ?.takeIf { it > 0L }
            ?.let { previous ->
                Timber.i("dispatchMms: deleting previous system row %d before retry of local=%d", previous, localMessageId)
                systemWriteback.delete(previous)
            }

        val mmsSystemId = systemWriteback.insertOutbox(
            recipients = recipients,
            attachments = attachments,
            textBody = textBody,
        ) ?: -1L

        // v1.2.7 audit Q11 — si la persistance échoue (DB locked, SQLCipher closed), on ne
        // peut PAS continuer en silence : un retry futur ne saurait pas qu'il faut supprimer
        // la row qu'on vient d'insérer, et créerait un doublon. On rollback et on échoue.
        if (mmsSystemId > 0L) {
            val persisted = runCatching { messageDao.setMmsSystemId(localMessageId, mmsSystemId) }
            if (persisted.isFailure) {
                Timber.w(persisted.exceptionOrNull(), "dispatchMms: setMmsSystemId(%d, %d) failed — rolling back", localMessageId, mmsSystemId)
                systemWriteback.delete(mmsSystemId)
                return@withLock Outcome.Failure(AppError.Storage(
                    persisted.exceptionOrNull() ?: IllegalStateException("setMmsSystemId failed"),
                ))
            }
        }

        val pdu = encodePdu() ?: run {
            rollback(localMessageId, mmsSystemId, pduFile = null)
            return@withLock Outcome.Failure(AppError.Telephony("PDU encoding failed"))
        }

        val pduFile = writePduFile(pdu).getOrElse { t ->
            Timber.w(t, "Writing MMS PDU file failed")
            rollback(localMessageId, mmsSystemId, pduFile = null)
            return@withLock Outcome.Failure(AppError.Storage(t))
        }

        val pduUri = pduFileProviderUri(pduFile).getOrElse { t ->
            Timber.w(t, "FileProvider URI build failed")
            rollback(localMessageId, mmsSystemId, pduFile)
            return@withLock Outcome.Failure(AppError.Storage(t))
        }

        val pi = buildSentIntent(localMessageId, pduFile, mmsSystemId, attempt)
        armerLeChienDeGarde(localMessageId, surveillee)

        try {
            val sm = subscriptionAwareManager(subId)
            sm.sendMultimediaMessage(context, pduUri, null, null, pi)
            Outcome.Success(Unit)
        } catch (t: Throwable) {
            Timber.w(t, "SmsManager.sendMultimediaMessage failed")
            rollback(localMessageId, mmsSystemId, pduFile)
            Outcome.Failure(AppError.Telephony("sendMultimediaMessage failed", t))
        }
    }

    /**
     * 2026-12-23 (courriel de Santiago du 19-12) — **le chien de garde de CET envoi.** Si le verdict d'Android ne revient
     * jamais (service MMS du système bloqué, téléphone redémarré avant la réponse), la ligne restait « Envoi… » jusqu'au
     * passage suivant de `TelephonySyncWorker`, à l'ouverture de l'appli ou dans 12 h. Celui-ci la passe en « non
     * confirmé » quelques minutes plus tard, appli fermée.
     *
     * Armé JUSTE AVANT la remise à Android (relecture GPT) : un processus tué entre la remise et l'armement laissait un
     * envoi sans minuterie. Si la remise échoue aussitôt, la ligne passe en échec et la minuterie, qui ne touche qu'une
     * ligne encore en attente, n'y fait rien. Non suspendu, sous filet : un échec à l'armer n'empêche pas l'envoi.
     *
     * Pas de minuterie sans identité (relectures GPT et Claude) : une ligne illisible ici l'armerait pour « n'importe
     * quelle tentative, n'importe quelle date », ce qu'elle existe pour exclure. Le chien de garde général reste le filet.
     */
    private fun armerLeChienDeGarde(localMessageId: Long, surveillee: MessageEntity?) {
        if (surveillee == null) {
            Timber.w("MMS watchdog not armed for local=%d: row unreadable", localMessageId)
            return
        }
        runCatching { surveillance.surveiller(localMessageId, surveillee.sendAttempt, surveillee.date) }
            .onFailure { Timber.w(it, "MMS watchdog not armed for local=%d", localMessageId) }
    }

    /**
     * 2026-11-06 — **RÉPOND AU MMSC** : le `m-notifyresp.ind` que la norme demande au client pour
     * chaque `m-notification.ind`.
     *
     * SMS Tech n'en envoyait aucun. Le service MMS d'Android ne le fait pas à notre place : son
     * `DownloadRequest` télécharge, rien d'autre (relu dans AOSP le 2026-11-06). C'est l'app SMS par
     * défaut qui répond, et AOSP Messaging envoie `STATUS_RETRIEVED` après chaque retrait
     * (`MmsUtils.insertDownloadedMessageAndSendResponse`). Sans réponse, le MMSC ne sait pas que le
     * message est arrivé : selon l'opérateur, il renvoie sa notification, ou l'expéditeur n'apprend
     * jamais la remise.
     *
     * - [PduHeaders.STATUS_RETRIEVED] : le message a été retiré, et son sort est réglé ;
     * - [PduHeaders.STATUS_REJECTED] : SMS Tech ne peut pas le recevoir (plus gros que
     *   [PdusEnAttente.PLAFOND_OCTETS]) et ne le recevra jamais ; le MMSC peut cesser de le proposer.
     *
     * Le PDU est celui d'AOSP octet pour octet (`NotifyRespFormatTest`), et son adresse suit la même
     * règle ([adresseDeLaReponse]). Au mieux de l'effort : un échec ne change rien au message reçu, il
     * est seulement journalisé, et c'est pourquoi aucun accusé n'est demandé (`sentIntent` nul). Le
     * fichier du PDU, que le service MMS lit après notre retour, part avec les deux balayages par âge
     * de `mms_outgoing/` : une heure au verrouillage (`AutoLockObserver.purgeStaleOutgoingPdus`), un
     * jour sinon (`TelephonySyncWorker.pruneStaleOutboundCaches`). Il ne porte que l'identifiant de
     * transaction.
     *
     * @param transactionId le `transactionId` de la NOTIFICATION, en octets, tel qu'elle l'a porté.
     * @param contentLocation l'adresse de téléchargement du message.
     */
    fun repondreAuMmsc(transactionId: ByteArray?, contentLocation: String?, statut: Int, subId: Int?): Outcome<Unit> {
        if (transactionId == null || transactionId.isEmpty()) {
            return Outcome.Failure(AppError.Validation("no transaction id"))
        }
        val pdu = runCatching {
            PduComposer(context, NotifyRespInd(PduHeaders.CURRENT_MMS_VERSION, transactionId, statut)).make()
        }.getOrNull() ?: return Outcome.Failure(AppError.Telephony("m-notifyresp.ind encoding failed"))
        val pduFile = writePduFile(pdu, prefixe = "notifyresp").getOrElse { t ->
            return Outcome.Failure(AppError.Storage(t))
        }
        return try {
            val pduUri = pduFileProviderUri(pduFile).getOrThrow()
            val sm = subscriptionAwareManager(subId)
            // 2026-11-06 (Visible/Verizon) — la famille Verizon attend la réponse à l'adresse de téléchargement
            // (`enabledNotifyWapMMSC`), même quand la configuration de l'opérateur ne le dit pas : cf. [FamilleVerizon].
            val viaAdresseDeTelechargement = runCatching {
                sm.carrierConfigValues.getBoolean(SmsManager.MMS_CONFIG_NOTIFY_WAP_MMSC_ENABLED, false)
            }.getOrDefault(false) || FamilleVerizon.contient(operateurSim(context, subId))
            sm.sendMultimediaMessage(
                context,
                pduUri,
                adresseDeLaReponse(viaAdresseDeTelechargement, contentLocation),
                null,
                null,
            )
            Timber.i("m-notifyresp.ind handed to the MMS service (status=0x%02x)", statut)
            Outcome.Success(Unit)
        } catch (t: Throwable) {
            runCatching { pduFile.delete() }
            Timber.w(t, "m-notifyresp.ind not sent (status=0x%02x)", statut)
            Outcome.Failure(AppError.Telephony("m-notifyresp.ind not sent", t))
        }
    }

    /**
     * Best-effort rollback of any side-effect we may have already produced. Called on every
     * failure branch of [dispatchMms]. Idempotent — safe to invoke even when nothing was
     * created (e.g. `mmsSystemId == -1L`, `pduFile == null`).
     *
     * v1.2.6 audit F2 — clears the persisted mmsSystemId from Room as well so the **next**
     * retry doesn't mistake the just-deleted system row for a stale one to re-delete.
     */
    private suspend fun rollback(localMessageId: Long, mmsSystemId: Long, pduFile: File?) {
        pduFile?.let { runCatching { it.delete() } }
        if (mmsSystemId > 0L) {
            systemWriteback.delete(mmsSystemId)
            runCatching { messageDao.setMmsSystemId(localMessageId, null) }
                .onFailure { Timber.w(it, "rollback: setMmsSystemId(%d, null) failed", localMessageId) }
        }
    }

    /**
     * Writes [pdu] bytes to a uniquely-named cache file under `mms_outgoing/`. Caller is
     * responsible for deleting the returned [File] on any subsequent failure (handled by the
     * dispatch engine). [prefixe] : `send` pour un message, `notifyresp` pour une réponse au MMSC.
     */
    private fun writePduFile(pdu: ByteArray, prefixe: String = "send"): Result<File> {
        return runCatching {
            val pduDir = File(context.cacheDir, MMS_OUT_DIR).apply { mkdirs() }
            val nom = "$prefixe-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}.pdu"
            val pduFile = File(pduDir, nom)
            pduFile.writeBytes(pdu)
            pduFile
        }
    }

    /** Builds the FileProvider URI the OS will use to read the PDU bytes back. */
    private fun pduFileProviderUri(pduFile: File): Result<Uri> = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pduFile)
    }

    /**
     * Builds the result-broadcast PendingIntent shared by both send paths. Explicit class
     * routing (vs. an `<intent-filter>` + `setPackage`) keeps the receiver `exported=false`
     * on Android 12+ while still being reachable, and works around Samsung One UI's
     * static-receiver routing quirks.
     *
     * 2026-12-23 — **la tentative [attempt] voyage avec le résultat** (relecture GPT du chien de garde), comme côté SMS
     * depuis F23. Le `requestCode` ne dépendait que de l'identifiant : le renvoi d'un message réutilisait le même
     * `PendingIntent`, et `FLAG_UPDATE_CURRENT` réécrivait les extras de celui que le service MMS tenait encore pour la
     * tentative précédente. Le résultat tardif de celle-ci arrivait donc avec les extras de la nouvelle, et la réglait.
     * Le numéro de tentative entre désormais dans le code ([mmsSentRequestCode]) et dans les extras.
     */
    private fun buildSentIntent(localMessageId: Long, pduFile: File, mmsSystemId: Long, attempt: Int): PendingIntent {
        val intent = Intent(ACTION_MMS_SENT)
            .setClassName(context, "com.filestech.sms.system.receiver.MmsSentReceiver")
            .apply {
                putExtra(EXTRA_LOCAL_ID, localMessageId)
                putExtra(EXTRA_PDU_FILE, pduFile.absolutePath)
                putExtra(EXTRA_MMS_SYSTEM_ID, mmsSystemId)
                putExtra(EXTRA_ATTEMPT, attempt)
            }
        return PendingIntent.getBroadcast(
            context,
            mmsSentRequestCode(localMessageId, attempt),
            intent,
            drapeauxDeLAccuseDEnvoi(Build.VERSION.SDK_INT),
        )
    }

    private fun subscriptionAwareManager(subId: Int?): SmsManager = when {
        subId == null -> @Suppress("DEPRECATION") SmsManager.getDefault()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
        else -> @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(
            if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                SubscriptionManager.getDefaultSmsSubscriptionId()
            } else subId,
        )
    }

    companion object {
        const val ACTION_MMS_SENT: String = "com.filestech.sms.action.MMS_SENT"
        const val EXTRA_LOCAL_ID: String = "com.filestech.sms.extra.LOCAL_ID"
        const val EXTRA_PDU_FILE: String = "com.filestech.sms.extra.PDU_FILE"
        const val EXTRA_MMS_SYSTEM_ID: String = "com.filestech.sms.extra.MMS_SYSTEM_ID"

        /**
         * 2026-12-23 — la tentative d'envoi que porte le résultat. Absente d'un `PendingIntent` créé par une version
         * antérieure : le receveur l'applique alors sans filtre, comme avant.
         */
        const val EXTRA_ATTEMPT: String = "com.filestech.sms.extra.MMS_ATTEMPT"

        private const val MMS_OUT_DIR: String = "mms_outgoing"
    }
}

/**
 * 2026-12-23 — `requestCode` de l'accusé d'envoi d'un MMS : distinct d'une tentative à l'autre du même message, et d'un
 * message à l'autre. La règle est celle des accusés SMS ([smsTrackingRequestCode], F23), sur une seule partie ; l'action
 * différente sépare les deux familles.
 */
internal fun mmsSentRequestCode(localMessageId: Long, attempt: Int): Int =
    com.filestech.sms.data.sms.smsTrackingRequestCode(MmsSender.ACTION_MMS_SENT, localMessageId, 0, attempt)

/**
 * 2026-11-06 — où envoyer la réponse au MMSC. `null` : au MMSC de l'APN, choisi par Android, le cas
 * général. Un opérateur peut la vouloir à l'adresse de téléchargement
 * (`SmsManager.MMS_CONFIG_NOTIFY_WAP_MMSC_ENABLED`) : même règle qu'AOSP Messaging
 * (`getNotifyWapMMSC() ? contentLocation : null`), et seulement vers une adresse `http(s)`, comme le
 * téléchargement lui-même ([MmsDownloader.adresseHttp]).
 */
internal fun adresseDeLaReponse(viaAdresseDeTelechargement: Boolean, contentLocation: String?): String? =
    contentLocation?.takeIf { viaAdresseDeTelechargement && MmsDownloader.adresseHttp(it) }

/**
 * 2026-10-29 (issue #53) — drapeaux de l'accusé d'envoi MMS : MUTABLE, et c'est le cœur du correctif.
 *
 * Le service MMS d'Android joint la réponse de l'opérateur (`SmsManager.EXTRA_MMS_DATA`) par un
 * fill-in au moment d'envoyer ce PendingIntent. IMMUTABLE la jetait : mesuré sur un S24
 * (Android 16), le receveur la trouvait ABSENTE et ne pouvait jamais voir un refus ; en MUTABLE,
 * même téléphone, même opérateur : « X-Mms-Response-Status=0x80 » lu.
 *
 * ⚠️ Ne pas « durcir » en IMMUTABLE : sans risque ici — intent explicite vers un receveur non
 * exporté, et `Intent.fillIn` garde nos propres extras prioritaires. Avant Android 12, un
 * PendingIntent est mutable par défaut (même règle que `PendingIntentCompat`).
 */
internal fun drapeauxDeLAccuseDEnvoi(sdk: Int): Int =
    PendingIntent.FLAG_UPDATE_CURRENT or
        if (sdk >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
