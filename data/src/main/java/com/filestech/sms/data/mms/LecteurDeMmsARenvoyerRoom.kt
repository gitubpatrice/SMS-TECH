package com.filestech.sms.data.mms

import com.filestech.sms.data.local.db.dao.AttachmentDao
import com.filestech.sms.data.local.db.dao.MessageDao
import com.filestech.sms.data.local.db.entity.AttachmentEntity
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.repository.ApercuVocal
import com.filestech.sms.di.IoDispatcher
import com.filestech.sms.domain.mms.LecteurDeMmsARenvoyer
import com.filestech.sms.domain.mms.MmsARenvoyer
import com.filestech.sms.domain.mms.MmsAttachment
import com.filestech.sms.domain.model.MessageType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 2026-12-23 (courriel de Santiago) — relit un MMS en échec pour le renvoyer : ses pièces depuis la table `attachments`,
 * dont les fichiers vivent dans le stockage durable de l'appli (`OutgoingAttachmentStoreImpl`), et sa légende. Cf.
 * [LecteurDeMmsARenvoyer].
 */
@Singleton
class LecteurDeMmsARenvoyerRoom @Inject constructor(
    private val messageDao: MessageDao,
    private val attachmentDao: AttachmentDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) : LecteurDeMmsARenvoyer {

    override suspend fun lire(messageId: Long): MmsARenvoyer? = withContext(io) {
        val ligne = messageDao.findById(messageId) ?: return@withContext null
        mmsARenvoyer(ligne, attachmentDao.findForMessage(messageId))
    }
}

/**
 * Le MMS [ligne] tel qu'il était parti, à partir de ses [pieces] en base ; `null` s'il ne peut pas être refait à
 * l'identique (cf. [LecteurDeMmsARenvoyer.lire]). Pure, hors de la classe, pour être mesurée sans base.
 *
 * - Au moins une pièce, et toutes celles que la ligne annonce (`attachments_count`), chaque fichier existant sans être
 *   vide : il en manque une, rien ne repart. « Au moins une » (relecture data-room du 2026-12-23) : une restauration
 *   remet `attachments_count` à 0 sans rendre les pièces, que la sauvegarde ne porte pas ; le compte « juste » d'un MMS
 *   restauré faisait repartir la légende seule, ou l'aperçu « 🎤 0:12 » d'un vocal, en texte. Un MMS envoyé d'ici à une
 *   seule personne a toujours une pièce (`ConversationMirror.upsertOutgoingMediaMms`, le vocal) : rien de légitime
 *   n'est refusé.
 * - Les pièces gardent leur ordre d'insertion (identifiant croissant), celui du premier envoi.
 * - La légende repart telle qu'elle est partie : le premier envoi ne la rogne pas (`SendMediaMmsUseCase`, `ifBlank`).
 * - Un message VOCAL (une seule pièce audio, corps en forme de [ApercuVocal]) repart sans légende, comme la première
 *   fois : ce corps n'est que l'aperçu écrit pour la liste des conversations. Limite acceptée (relecture GPT) : un
 *   fichier audio joint avec, pour légende, exactement « 🎤 1:23 » repartirait sans elle ; rien en base ne distingue
 *   cette légende de l'aperçu.
 */
internal fun mmsARenvoyer(ligne: MessageEntity, pieces: List<AttachmentEntity>): MmsARenvoyer? {
    if (ligne.type != MessageType.MMS || pieces.isEmpty() || pieces.size != ligne.attachmentsCount) return null
    val enOrdre = pieces.sortedBy { it.id }
    val mms = enOrdre.map { piece ->
        val f = File(piece.localUri)
        if (!f.isFile || f.length() == 0L) return null
        MmsAttachment(file = f, mimeType = piece.mimeType, kind = MmsAttachment.Kind.duType(piece.mimeType))
    }
    val vocal = mms.size == 1 && mms.single().kind == MmsAttachment.Kind.AUDIO && ApercuVocal.est(ligne.body)
    return MmsARenvoyer(pieces = mms, legende = ligne.body.takeUnless { vocal }?.ifBlank { null })
}
