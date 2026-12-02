package com.filestech.sms.data.sync

import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.TelephonyReader
import com.filestech.sms.domain.model.MessageDirection

/**
 * 2026-12-02 — **un identifiant de SMS redonné à un autre message.**
 *
 * La table `sms` d'AOSP est `_id INTEGER PRIMARY KEY`, sans `AUTOINCREMENT` : une insertion prend « plus grand
 * identifiant + 1 ». Supprimer le SMS le plus récent, puis en recevoir un autre, lui redonne le MÊME identifiant
 * (mesuré sur émulateur Android 16 : `essai-lu-02` supprimé sous l'identifiant 11, `essai-nonlu-02` inséré sous le 11).
 * Une restauration de sauvegarde peut aussi écrire l'identifiant elle-même. Notre base désigne un SMS du système par
 * son adresse `content://sms/<id>`, et deux choses cassaient :
 *  - le nouveau SMS est SOUS le curseur d'import (`_id > curseur`) : jamais importé, jamais notifié ;
 *  - l'ancien message, effacé du système, gardait l'adresse : le rapprochement des suppressions le croyait vivant
 *    (l'identifiant existe), et l'index unique de `telephony_uri` aurait de toute façon refusé le nouveau.
 * Dans un profil secondaire, où tout arrive par cet import, il suffisait de supprimer dans le profil principal le SMS
 * qu'on venait de recevoir pour perdre le suivant.
 *
 * La preuve est POSITIVE : une adresse que notre base tient pour un message, et que le système donne pour un AUTRE.
 * On ne déduit rien d'une absence — une ligne du système sans équivalent ici peut venir d'un numéro bloqué, ou d'un
 * message supprimé ici, et n'est jamais importée par ce chemin.
 */
internal object IdentifiantsRedonnes {

    /**
     * Les identifiants sous le curseur relus à chaque passe : les plus récents, les seuls que le fournisseur redonne.
     * Cinquante couvre la suppression d'un bloc de cinquante SMS récents suivie d'autant d'arrivées avant la passe ;
     * au-delà, le curseur rattrapé ([curseurRattrape]) suffit si une passe a vu la suppression avant les arrivées.
     */
    const val FENETRE = 50

    /**
     * @param aRetirer adresses dont la ligne locale est un message effacé du système : à retirer par le chemin du
     *   rapprochement (qui épargne le Coffre dans sa requête même) ; celles qui restent sont au Coffre, à détacher.
     * @param aImporter les nouveaux messages sous le curseur, que l'import incrémental ne lira pas.
     */
    data class Decision(val aRetirer: List<String>, val aImporter: List<MessageEntity>)

    /**
     * Le curseur d'import, redescendu sous le plus grand identifiant du fournisseur s'il le dépasse : le haut de la
     * table a été supprimé, et les prochains SMS reprendront ces identifiants. Jamais à zéro : une empreinte vide ou
     * illisible vaut `(0, 0)`, et un curseur à zéro rouvrirait la première synchronisation.
     */
    fun curseurRattrape(curseur: Long, empreinte: TelephonyReader.SmsFingerprint): Long =
        if (empreinte.maxId in 1 until curseur) empreinte.maxId else curseur

    /**
     * Le même message, ou un autre arrivé sous la même adresse ? Même correspondant ([cle], la clé de numéro de
     * l'application : la chaîne brute peut différer d'un formatage à l'autre), même texte, même sens ; et, pour un
     * message REÇU, la même date — celle d'un envoi peut être réécrite quand il part.
     */
    fun estUnAutreMessage(local: MessageEntity, systeme: MessageEntity, cle: (String) -> String): Boolean =
        cle(local.address) != cle(systeme.address) ||
            local.body != systeme.body ||
            local.direction != systeme.direction ||
            (systeme.direction == MessageDirection.INCOMING && local.date != systeme.date)

    /**
     * @param examines les lignes du fournisseur relues ([FENETRE] sous le curseur et au-dessus), par identifiant.
     * @param locaux nos lignes qui portent leurs adresses.
     * @param curseur le curseur de l'import incrémental qui suit : au-dessus, il importe lui-même.
     */
    fun decide(
        examines: List<TelephonyReader.DeltaRow>,
        locaux: List<MessageEntity>,
        curseur: Long,
        cle: (String) -> String,
    ): Decision {
        val parAdresse = locaux.filter { it.telephonyUri != null }.associateBy { it.telephonyUri }
        val aRetirer = ArrayList<String>()
        val aImporter = ArrayList<MessageEntity>()
        for (ligne in examines) {
            val adresse = ligne.entity.telephonyUri ?: continue
            val local = parAdresse[adresse] ?: continue
            if (!estUnAutreMessage(local, ligne.entity, cle)) continue
            aRetirer += adresse
            if (ligne.telephonyId <= curseur) aImporter += ligne.entity
        }
        return Decision(aRetirer, aImporter)
    }
}
