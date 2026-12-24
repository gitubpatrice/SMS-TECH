package com.filestech.sms.data.repository

import com.filestech.sms.data.local.db.dao.ConversationDao
import com.filestech.sms.data.mms.LecteurRetrieveConf

/**
 * 2026-12-19 (Santiago, Galaxy S25, 1.34.0) — **l'aperçu d'un MMS sans texte ne montre pas de nom de fichier.**
 *
 * Dans la liste des conversations, un MMS reçu sans texte se lisait « 🖼️ » ([LecteurRetrieveConf.libelleParDefaut]),
 * un MMS ENVOYÉ sans texte « 🖼️ out-1797647140292-1941ab2c.jpg » : le libellé, suivi du nom que l'appli donne au
 * fichier en le rangeant (`OutgoingAttachmentStoreImpl.promoteToDurable`). Ce nom ne dit rien à personne, et il
 * restait affiché jusqu'au message suivant de la conversation. Les envois n'écrivent plus que le libellé
 * (`ConversationMirror.mediaPreviewLabel`) ; [sansNomDeFichier] rattrape une fois les aperçus déjà écrits
 * (`StartupMigrations`).
 */
object ApercuDeMedia {

    /**
     * Les libellés qu'un aperçu de média a portés devant un nom de fichier, octet pour octet : 🖼️ et 🎞️ avec leur
     * sélecteur de variante (U+FE0F), comme les écrivait `ConversationMirror`.
     */
    private val LIBELLES = setOf("🖼️", "🎞️", "🎤", "👤", "📎")

    /**
     * Un nom de fichier fabriqué par l'appli, et seulement lui : `out-` (pièce rangée pour l'envoi), `voice-` (message
     * vocal), `in-` (pièce reçue) ou aucun préfixe (pièce préparée, quand le rangement a échoué), puis l'heure en
     * millisecondes, les 8 premiers caractères d'un UUID, `-compressed` pour une photo compressée avant l'envoi
     * (`ThreadViewModel` ; le nom de toute photo compressée jusqu'à la 1.23.2) et l'extension.
     */
    private val NOM_FABRIQUE = Regex("""(?:(?:out|voice|in)-)?\d{12,}-[0-9a-f]{8}(?:-compressed)?\.[A-Za-z0-9]{1,10}""")

    /**
     * Le libellé seul si [apercu] est exactement « libellé, espace, nom fabriqué par l'appli », sinon `null`.
     *
     * Un texte que quelqu'un a écrit n'a jamais cette forme : « 📎 files-tech.com », « 🖼️ IMG_1234.jpg » ou « 🎤 » seul
     * ne sont pas touchés.
     */
    fun sansNomDeFichier(apercu: String): String? {
        val espace = apercu.indexOf(' ')
        if (espace <= 0) return null
        val libelle = apercu.substring(0, espace)
        if (libelle !in LIBELLES) return null
        return libelle.takeIf { NOM_FABRIQUE.matches(apercu.substring(espace + 1)) }
    }

    /**
     * Ramène au seul libellé chaque aperçu de conversation qui finit par un nom fabriqué, Coffre et Archives compris ;
     * rend le nombre de conversations réécrites. Une ligne dont l'aperçu a changé depuis la lecture (un message vient
     * d'arriver) n'est pas touchée ([ConversationDao.remplacerApercu]).
     */
    suspend fun retirerLesNomsDeFichier(dao: ConversationDao): Int {
        var reecrites = 0
        for (ligne in dao.findApercusANettoyer()) {
            val libelle = sansNomDeFichier(ligne.apercu) ?: continue
            reecrites += dao.remplacerApercu(ligne.id, ligne.apercu, libelle)
        }
        return reecrites
    }
}
