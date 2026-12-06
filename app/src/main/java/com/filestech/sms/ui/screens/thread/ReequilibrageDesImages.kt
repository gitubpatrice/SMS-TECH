package com.filestech.sms.ui.screens.thread

import com.filestech.sms.ui.screens.thread.ThreadViewModel.PendingAttachment
import java.io.File

/**
 * 2026-12-06 — les images en attente qu'un ajout de pièce jointe fait recompresser à leur nouvelle [part] du plafond
 * MMS (cf. `MmsAttachmentBudget`), chacune associée à sa version réduite. Une image déjà sous sa part, une pièce qui
 * n'est pas une image, ou une compression qui échoue, restent telles quelles (absentes du résultat).
 *
 * Jamais une pièce d'un envoi commencé ([enVol]) : [compresser] SUPPRIME le fichier d'origine, que cet envoi lit
 * encore. Une image ajoutée pendant le décompte « Annuler l'envoi » (une copie lente depuis le nuage, par exemple)
 * effaçait ainsi la photo du MMS en partance (relecture GPT du 2026-12-06) ; avant le décompte, la fenêtre ne durait
 * que le temps de l'envoi.
 */
internal suspend fun reequilibrerLesImages(
    enAttente: List<PendingAttachment>,
    enVol: Set<PendingAttachment>,
    part: Long,
    compresser: suspend (File, Long) -> File?,
): Map<PendingAttachment, PendingAttachment> = buildMap {
    enAttente
        .filter { pj -> pj !in enVol && pj.mimeType.startsWith("image/") && pj.sizeBytes > part }
        .forEach { pj ->
            compresser(pj.file, part)?.let { reduite -> put(pj, pj.copy(file = reduite, sizeBytes = reduite.length())) }
        }
}
