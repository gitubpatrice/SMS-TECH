package com.filestech.sms.ui.components

import androidx.annotation.StringRes
import com.filestech.sms.R
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.SendErrorCode
import java.util.Locale

/**
 * 2026-10-29 (issue #53) — ce que dit la ligne sous une bulle ([MessageStatusLine]) : un libellé,
 * et le statut de l'opérateur (« 0x87 ») s'il a refusé le message.
 *
 * Un MMS en échec disait « Non envoyé », sans promettre « appuyer pour réessayer » : `RetrySendUseCase` refusait de
 * relancer un MMS. 2026-12-23 (courriel de Santiago) — il le relance désormais ([mmsRelancable]) et dit donc, comme un
 * SMS, « appuyer pour réessayer ». Seul un MMS de groupe, que la relance refuse toujours, garde « Non envoyé ».
 */
internal data class LibelleDeStatut(@StringRes val res: Int, val codeOperateur: String? = null)

internal fun libelleDeStatut(message: Message): LibelleDeStatut? = when (message.status) {
    Message.Status.FAILED -> {
        val refus = SendErrorCode.mmscRefusalStatus(message.errorCode)
        when {
            // Locale.ROOT : le code se lit tel qu'un opérateur l'écrit, quelle que soit la langue.
            refus != null -> LibelleDeStatut(
                R.string.thread_status_refused_by_carrier,
                "0x%02X".format(Locale.ROOT, refus),
            )
            message.type == Message.Type.MMS && !mmsRelancable(message) ->
                LibelleDeStatut(R.string.thread_status_failed_mms)
            else -> LibelleDeStatut(R.string.thread_status_failed)
        }
    }
    Message.Status.DELIVERED -> LibelleDeStatut(R.string.thread_status_delivered)
    Message.Status.SENT -> LibelleDeStatut(R.string.thread_status_sent)
    Message.Status.PENDING -> LibelleDeStatut(R.string.thread_status_pending)
    else -> null
}

/**
 * 2026-12-23 (courriel de Santiago) — **un MMS envoyé en échec que la relance sait refaire** : adressé à une seule
 * personne. Un MMS de groupe porte la liste des membres pour adresse (« a;b ») et `RetrySendUseCase` le refuse, comme
 * l'écho d'un groupe.
 *
 * 2026-12-24 (audit de la 1.36.0) — et dont les pièces sont à nous : la relance refuse un MMS restauré d'une sauvegarde
 * (elle ne porte pas les pièces) et un MMS importé d'Android (pièces en `content://`, pas des fichiers d'ici). L'inviter
 * à « appuyer pour réessayer » ne menait qu'à ce refus.
 */
internal fun mmsRelancable(message: Message): Boolean =
    message.type == Message.Type.MMS &&
        message.isOutgoing &&
        message.status == Message.Status.FAILED &&
        ';' !in message.address &&
        message.attachments.isNotEmpty() &&
        message.attachments.none { it.localUri.startsWith("content://") }

/**
 * 2026-12-23 — l'action d'une bulle à pièce jointe (photo, vocal), dont le toucher ouvre la pièce ou lance la lecture :
 * pour un MMS en échec relançable, la RELANCE — portée par l'entrée du menu ⋮ et par la ligne d'état, qui la dit
 * (« appuyer pour réessayer ») et la fait d'un toucher ([MessageStatusLine]). Sinon l'action d'heure, inchangée (nulle
 * sur un échec : sa ligne s'affiche d'office).
 *
 * Le même emplacement que l'action d'heure, et non un paramètre de plus : `MediaAttachmentBubble` est à 19 paramètres
 * sur un plafond detekt de 20, et les deux ne coexistent jamais — un échec n'a pas d'heure à basculer.
 */
internal fun actionDUneBulleAPiece(message: Message, actionHeure: ActionHeure?, relancer: () -> Unit): ActionHeure? =
    if (mmsRelancable(message)) ActionHeure(R.string.action_retry, relancer) else actionHeure
