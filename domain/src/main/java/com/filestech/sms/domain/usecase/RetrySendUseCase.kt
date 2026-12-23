package com.filestech.sms.domain.usecase

import com.filestech.sms.core.result.AppError
import com.filestech.sms.core.result.Outcome
import com.filestech.sms.domain.mms.LecteurDeMmsARenvoyer
import com.filestech.sms.domain.mms.MmsARenvoyer
import com.filestech.sms.domain.mms.MmsDispatcher
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.MessageStatus
import com.filestech.sms.domain.model.SendErrorCode
import com.filestech.sms.domain.repository.BlockedNumberRepository
import com.filestech.sms.domain.repository.ConversationRepository
import com.filestech.sms.domain.repository.OutgoingMessageMirror
import com.filestech.sms.domain.sender.SmsSender
import com.filestech.sms.domain.settings.AppSettings
import com.filestech.sms.domain.settings.AppSettingsSource
import timber.log.Timber
import javax.inject.Inject

/**
 * Re-dispatches a previously [MessageStatus.FAILED] outgoing message: an SMS through [SmsSender], and since
 * 2026-12-23 a one-to-one MMS through [MmsDispatcher] (see [renvoyer]).
 *
 * Idempotence note (audit M-1): when the previous failure was tagged with
 * [SendErrorCode.WATCHDOG_TIMEOUT], the message *may* in fact have been delivered by the radio
 * — we simply never received the sent-broadcast confirmation. Retrying in that case can
 * produce a duplicate SMS at the recipient. We log a clear warning so the dev surfaces this
 * in telemetry; the UI layer is expected to display a confirmation dialog on those retries
 * (covered in v1.1 UX polish, the data side is already wired here).
 */
class RetrySendUseCase @Inject constructor(
    private val conversationRepo: ConversationRepository,
    private val sender: SmsSender,
    private val mirror: OutgoingMessageMirror,
    // v1.27.2 (audit de cohérence 2026-08-04) — cf. la garde de liste noire ci-dessous.
    private val blockedRepo: BlockedNumberRepository,
    // 2026-11-10 (v1.30.1) — la SIM du message, si elle est encore active ; cf. [SimDEnvoi.valider].
    private val simDEnvoi: SimDEnvoi,
    // 2026-12-23 (courriel de Santiago) — le renvoi d'un MMS : ses pièces relues, puis la voie MMS. Cf. [renvoyer].
    private val lecteurMms: LecteurDeMmsARenvoyer,
    private val mmsDispatcher: MmsDispatcher,
    private val settings: AppSettingsSource,
) {
    suspend operator fun invoke(messageId: Long): Outcome<Unit> {
        val msg = conversationRepo.findMessageForResend(messageId)
            ?: return Outcome.Failure(AppError.NotFound("message"))
        val mms = when (val preparation = preparer(msg)) {
            is Outcome.Failure -> return preparation
            is Outcome.Success -> preparation.value
        }
        if (msg.errorCode == SendErrorCode.WATCHDOG_TIMEOUT) {
            Timber.w(
                "Retry of watchdog-timed-out message %d: previous attempt may have reached the recipient",
                messageId,
            )
        }
        // v1.26.1 (audit M8) — rétrogradation DÉLIBÉRÉE : `updateOutgoingStatus` est désormais
        // monotone et refuserait ce retour en arrière depuis `FAILED`.
        //
        // v1.28.3 (F23) — et c'est précisément cette rétrogradation qui rouvrait la porte. En
        // ramenant la ligne au bas de l'échelle monotone, elle rendait de nouveau applicable
        // l'accusé TARDIF de la tentative précédente : un `FAILED` en retard d'une minute
        // écrivait `3`, sommet de l'échelle, que le succès réel de cette nouvelle tentative ne
        // pouvait plus jamais promouvoir — bulle rouge définitive sur un message reçu. La
        // rétrogradation ouvre donc désormais une TENTATIVE numérotée, et c'est ce numéro que
        // l'on transmet à la pile téléphonie pour que ses accusés soient reconnaissables.
        val attempt = mirror.resetOutgoingForRetry(messageId)
            ?: return rienARelancer(messageId)
        return dispatcher(msg, messageId, attempt, mms)
    }

    /**
     * Tout ce qui se décide AVANT d'écrire : les refus ([refusPrealable]), puis, pour un MMS, ses pièces relues
     * (`Success(null)` pour un SMS). Rétrograder puis refuser laisserait la ligne rouverte, ni envoyée ni en échec.
     *
     * 2026-12-23 — un MMS qui ne peut plus être refait à l'identique (une pièce manque, ou son fichier n'est plus sur le
     * téléphone, cf. [LecteurDeMmsARenvoyer.lire]) garde le refus typé d'avant : son texte dit de le renvoyer depuis la
     * zone de saisie, et c'est alors vrai — le seul geste qui reste.
     */
    private suspend fun preparer(msg: Message): Outcome<MmsARenvoyer?> {
        refusPrealable(msg)?.let { return Outcome.Failure(it) }
        if (msg.type != Message.Type.MMS) return Outcome.Success(null)
        val mms = lecteurMms.lire(msg.id)
        if (mms == null) Timber.i("Retry refused: MMS %d can no longer be rebuilt (attachment missing)", msg.id)
        return mms?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.MmsRetryUnsupported)
    }

    /**
     * 2026-11-15 (v1.30.1) — la ligne n'a pas été rouverte. Soit elle n'existe plus ; soit elle n'est plus
     * en échec : le vrai accusé d'un envoi que le chien de garde avait supposé perdu est arrivé pendant que
     * l'avertissement de doublon était ouvert. Le message est parti, il ne faut pas le renvoyer, et ce
     * n'est pas une erreur à afficher : la bulle dit déjà « envoyé ».
     */
    private suspend fun rienARelancer(messageId: Long): Outcome<Unit> {
        val statut = mirror.outgoingStatus(messageId) ?: return Outcome.Failure(AppError.NotFound("message"))
        // Relecture GPT du 2026-11-15 : de nouveau en échec à la relecture (une autre relance l'a rouvert puis
        // a échoué entre les deux requêtes). Ce n'est pas un succès : la bulle reste rouge, on le dit.
        if (statut == MessageStatus.FAILED) {
            Timber.w("Retry of message %d raced with another attempt; it is failed again", messageId)
            return Outcome.Failure(AppError.Cancelled("retry raced with another attempt"))
        }
        Timber.i("Retry of message %d skipped: it is no longer failed (%s)", messageId, statut)
        return Outcome.Success(Unit)
    }

    /**
     * Les deux refus qui précèdent toute écriture, regroupés en une décision — comme
     * `refusPrealable` dans les trois use cases d'envoi. Tous deux sont posés AVANT
     * `resetOutgoingForRetry` : rétrograder puis refuser laisserait la ligne en `PENDING`, ni
     * envoyée ni en échec.
     *
     * 1. **v1.28.3 (groupes) — l'écho d'un groupe** porte la liste des membres pour adresse : rien n'a jamais été
     *    envoyé à « a;b », et rien ne doit l'être.
     * 2. **v1.27.2 (audit de cohérence 2026-08-04) — la liste noire garde aussi le RENVOI.** Les
     *    trois chemins d'envoi la consultent ; ce quatrième ne le faisait pas : bloquer un
     *    correspondant puis toucher une bulle rouge antérieure ré-émettait vers le numéro tout
     *    juste bloqué. Inconditionnelle, comme l'est en pratique celle des trois jumeaux.
     *    v1.28.3 (F21) — erreur TYPÉE, pour que l'écran puisse dire pourquoi rien ne repart.
     */
    private suspend fun refusPrealable(msg: Message): AppError? {
        if (';' in msg.address) {
            Timber.i("Retry refused: message %d is the local copy kept in a group thread", msg.id)
            return AppError.GroupEchoRetryUnsupported
        }
        if (blockedRepo.isBlocked(msg.address)) {
            Timber.i("Retry refused: recipient is blocked")
            return AppError.RecipientBlocked
        }
        return null
    }

    private suspend fun dispatcher(msg: Message, messageId: Long, attempt: Int, mms: MmsARenvoyer?): Outcome<Unit> {
        // 2026-11-10 (v1.30.1) — la SIM du premier essai, tant qu'elle est là ; sinon celle d'Android, plutôt
        // qu'un renvoi voué à l'échec sur une carte retirée.
        val subId = simDEnvoi.valider(msg.subId)
        val issue = if (mms != null) {
            renvoyer(msg, mms, subId, attempt)
        } else {
            sender.send(messageId, msg.address, msg.body, subId, attempt = attempt)
        }
        return when (val r = issue) {
            is Outcome.Success -> Outcome.Success(Unit)
            is Outcome.Failure -> {
                // `attempt` explicite : cet échec-ci est bien celui de la tentative qu'on vient
                // d'ouvrir, et il ne doit pas s'appliquer si une relance l'a déjà remplacée.
                mirror.updateOutgoingStatus(
                    messageId,
                    MessageStatus.FAILED,
                    errorCode = SendErrorCode.SYNCHRONOUS,
                    attempt = attempt,
                )
                r
            }
        }
    }

    /**
     * 2026-12-23 (courriel de Santiago) — **le renvoi d'un MMS**, promis le 19-12 : la photo en échec repart d'un geste.
     *
     * v1.28.3 (audit global B-1) — ce chemin ne savait renvoyer qu'un SMS : la bulle rouge d'un MMS repartait par
     * `SmsManager` avec la seule légende, sans la pièce jointe, et la ligne pouvait passer « envoyé » sous une vignette
     * jamais partie. Il avait donc été fermé (`MmsRetryUnsupported`) en attendant les deux conditions d'un vrai renvoi,
     * réunies ici : la voie MMS ([MmsDispatcher.sendMediaMms], pièces relues par [LecteurDeMmsARenvoyer]), et un accusé
     * qui porte sa tentative ([attempt]), comme F23 côté SMS — sans lui, le résultat tardif de l'envoi précédent
     * réglait celui-ci.
     *
     * Un message vocal repart par la même voie : `MmsBuilder.buildVoiceSendReq` n'est que le message multimédia d'une
     * seule pièce audio, sans légende. L'accusé de remise suit le réglage d'aujourd'hui, comme un premier envoi ; un
     * MMS ne s'adresse qu'au destinataire de sa ligne (les groupes sont refusés plus haut).
     */
    private suspend fun renvoyer(msg: Message, mms: MmsARenvoyer, subId: Int?, attempt: Int): Outcome<Unit> {
        val accuseDeRemise = (settings.hydratedOrNull() ?: AppSettings()).sending.deliveryReports
        return mmsDispatcher.sendMediaMms(
            localMessageId = msg.id,
            recipients = listOf(msg.address),
            attachments = mms.pieces,
            textBody = mms.legende,
            subId = subId,
            requestDeliveryReport = accuseDeRemise,
            attempt = attempt,
        )
    }
}
