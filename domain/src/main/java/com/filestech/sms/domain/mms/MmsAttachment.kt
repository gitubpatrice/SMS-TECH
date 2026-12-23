package com.filestech.sms.domain.mms

import java.io.File

/**
 * Description typée d'une pièce jointe pour un MMS multipart (domaine). Les octets sont lus depuis
 * le disque par l'implémentation d'envoi ; ce type ne porte que le [File] (JDK), le type MIME et le
 * [Kind] présentationnel — `domain/` reste sans dépendance data/Android.
 */
data class MmsAttachment(
    val file: File,
    val mimeType: String,
    /** Kind drives the SMIL element used for presentation (audio/img/text/ref). */
    val kind: Kind,
) {
    enum class Kind {
        AUDIO, IMAGE, VIDEO, OTHER;

        companion object {
            /**
             * 2026-12-23 — le [Kind] d'un type MIME. Sorti de `SendMediaMmsUseCase` pour que le renvoi d'un MMS
             * (`ConversationRepository.findMmsForResend`) le décide de la même façon que le premier envoi.
             */
            fun duType(mimeType: String): Kind = when {
                mimeType.startsWith("image/", ignoreCase = true) -> IMAGE
                mimeType.startsWith("video/", ignoreCase = true) -> VIDEO
                mimeType.startsWith("audio/", ignoreCase = true) -> AUDIO
                else -> OTHER
            }
        }
    }
}
