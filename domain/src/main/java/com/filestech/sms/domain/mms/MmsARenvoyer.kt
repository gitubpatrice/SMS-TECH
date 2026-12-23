package com.filestech.sms.domain.mms

/**
 * 2026-12-23 (courriel de Santiago) — **ce qu'il faut pour renvoyer un MMS en échec** : ses pièces, telles qu'elles sont
 * gardées sur le téléphone, et sa légende.
 *
 * @property pieces les pièces dans leur ordre d'origine, une au moins ; chaque fichier existe et n'est pas vide.
 * @property legende le texte écrit avec les pièces, tel quel, ou `null` : aucun, ou un message vocal, dont le corps n'est que
 *   l'aperçu « 🎤 0:12 » que l'appli lui donne et que le premier envoi ne portait pas.
 */
data class MmsARenvoyer(
    val pieces: List<MmsAttachment>,
    val legende: String?,
)

/**
 * 2026-12-23 — relit ce qu'il faut pour renvoyer un MMS ([MmsARenvoyer]). Même portée que
 * `ConversationRepository.findMessageForResend` : coffre compris, et jamais pour un affichage.
 */
interface LecteurDeMmsARenvoyer {

    /**
     * `null` si le message [messageId] ne peut pas être refait tel qu'il était parti : il n'existe plus, ce n'est pas un
     * MMS, une pièce manque à la base, ou son fichier n'est plus sur le téléphone (supprimé, ou message restauré d'une
     * sauvegarde, qui ne porte pas les pièces). Renvoyer un message amputé serait pire que de ne pas le renvoyer.
     */
    suspend fun lire(messageId: Long): MmsARenvoyer?
}
