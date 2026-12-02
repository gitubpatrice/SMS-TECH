package com.filestech.sms.data.sync

import com.filestech.sms.core.ext.blockKey
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.SYSTEM_DATE_TOLERANCE_MS
import com.filestech.sms.data.sms.TelephonyReader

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
 *
 * Ce qui n'est pas couvert, écrit après la relecture GPT :
 *  - plus de [FENETRE] SMS récents supprimés PUIS autant d'arrivées, sans aucune passe entre les deux (une passe qui
 *    voit la suppression redescend le curseur, et tout ce qui arrive ensuite est lu) ;
 *  - un fournisseur entièrement vidé : le curseur ne redescend jamais à zéro (la première synchronisation se
 *    rouvrirait) et, si le rapprochement a déjà retiré nos lignes, le premier SMS suivant, d'identifiant 1, n'a plus
 *    de preuve ;
 *  - le travail de douze heures (`TelephonySyncWorker`) garde son propre import, hors du verrou de synchronisation,
 *    comme avant : il ne lit rien sous le curseur, et la passe suivante de ce gestionnaire répare ce qu'il a laissé.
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
     * Un AUTRE message sous la même adresse ? La négation exacte de l'identité que l'application exige déjà avant
     * d'effacer la copie système d'un message (`TelephonySystemCopyEraser.matchesSystemRow`, F12 et F14) : il faut
     * qu'un critère diffère NETTEMENT —
     *  - le sens ;
     *  - la date, au-delà de [SYSTEM_DATE_TOLERANCE_MS] (celle d'un envoi est réécrite quand il part, de quelques
     *    secondes) ;
     *  - le texte, seulement s'il décrit le message : une sentinelle de réaction ([MessageEntity.hidden]) porte un
     *    corps vide ici et le texte parti sur le réseau là-bas (relecture GPT : sans cela, la réaction était retirée
     *    puis réimportée en bulle) ;
     *  - le correspondant ([blockKey], la clé de la liste noire, comme le garde), quand les deux côtés en ont un.
     */
    fun estUnAutreMessage(local: MessageEntity, systeme: MessageEntity): Boolean =
        local.direction != systeme.direction ||
            datesEloignees(local.date, systeme.date) ||
            (!local.hidden && local.body != systeme.body) ||
            correspondantsDifferents(local.address, systeme.address)

    private fun datesEloignees(a: Long, b: Long): Boolean =
        runCatching { kotlin.math.abs(Math.subtractExact(a, b)) > SYSTEM_DATE_TOLERANCE_MS }.getOrDefault(false)

    private fun correspondantsDifferents(a: String, b: String): Boolean =
        a.isNotBlank() && b.isNotBlank() && a.blockKey() != b.blockKey()

    /**
     * @param examines les lignes du fournisseur relues ([FENETRE] sous le curseur et au-dessus), par identifiant.
     * @param locaux nos lignes qui portent leurs adresses.
     * @param curseur le curseur de l'import incrémental qui suit : au-dessus, il importe lui-même.
     */
    fun decide(
        examines: List<TelephonyReader.DeltaRow>,
        locaux: List<MessageEntity>,
        curseur: Long,
    ): Decision {
        val parAdresse = locaux.filter { it.telephonyUri != null }.associateBy { it.telephonyUri }
        val redonnees = examines.filter { ligne ->
            val local = ligne.entity.telephonyUri?.let { parAdresse[it] }
            local != null && estUnAutreMessage(local, ligne.entity)
        }
        return Decision(
            aRetirer = redonnees.mapNotNull { it.entity.telephonyUri },
            aImporter = redonnees.filter { it.telephonyId <= curseur }.map { it.entity },
        )
    }
}
