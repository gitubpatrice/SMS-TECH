package com.filestech.sms.data.sync

import com.filestech.sms.core.ext.blockKey
import com.filestech.sms.data.local.db.entity.MessageEntity
import com.filestech.sms.data.sms.SYSTEM_DATE_TOLERANCE_MS
import com.filestech.sms.data.sms.TelephonyReader
import com.filestech.sms.domain.model.MessageDirection

/**
 * 2026-12-02 — **un identifiant de SMS redonné à un autre message.**
 *
 * La table `sms` d'AOSP est `_id INTEGER PRIMARY KEY`, sans `AUTOINCREMENT` : une insertion prend « plus grand
 * identifiant + 1 », et 1 dans une table vide. Supprimer le SMS le plus récent, puis en recevoir un autre, lui redonne
 * le MÊME identifiant (mesuré sur émulateur Android 16 : `essai-lu-02` supprimé sous l'identifiant 11, `essai-nonlu-02`
 * inséré sous le 11). Une restauration de sauvegarde peut aussi écrire l'identifiant elle-même. Notre base désigne un
 * SMS du système par son adresse `content://sms/<id>`, et deux choses cassaient :
 *  - le nouveau SMS est SOUS le curseur d'import (`_id > curseur`) : jamais importé, jamais notifié ;
 *  - l'ancien message, effacé du système, gardait l'adresse : le rapprochement des suppressions le croyait vivant
 *    (l'identifiant existe), et l'index unique de `telephony_uri` aurait de toute façon refusé le nouveau.
 * Dans un profil secondaire, où tout arrive par cet import, il suffisait de supprimer dans le profil principal le SMS
 * qu'on venait de recevoir pour perdre le suivant — et de supprimer TOUS les SMS pour perdre tous les suivants, jusqu'à
 * ce que leurs identifiants repassent l'ancien curseur.
 *
 * La preuve est POSITIVE : une adresse que notre base tient pour un message, et que le système donne pour un AUTRE ;
 * ou un fournisseur vu vide ([fournisseurVide]). On ne déduit rien d'une absence — une ligne du système sans
 * équivalent ici peut venir d'un numéro bloqué, ou d'un message supprimé ici, et n'est jamais importée par ce chemin.
 *
 * Ce qui n'est pas couvert, écrit après les deux relectures GPT :
 *  - deux messages que rien d'enregistré ne sépare : même correspondant, même sens, même texte, dates à moins d'une
 *    minute, et pour un SMS reçu pas d'heure réseau des deux côtés — deux « OK » envoyés à la même personne dans la
 *    minute. Le texte affiché reste juste ; l'heure peut l'être à moins d'une minute près, et le second n'est pas
 *    notifié ;
 *  - un brouillon du fournisseur, que l'import lit comme un message envoyé : envoyé dans la minute sous son
 *    identifiant, il reste affiché, avec le même texte, à la place du message parti ;
 *  - une réaction envoyée (corps vide ici) dont l'identifiant passe, dans la minute, à un autre envoi au même
 *    correspondant ;
 *  - plus de [FENETRE] SMS récents supprimés PUIS autant d'arrivées, sans aucune passe entre les deux (une passe qui
 *    voit la suppression redescend le curseur, et tout ce qui arrive ensuite est lu) ;
 *  - un fournisseur vidé, et un SMS arrivé avant que le rapprochement ait confirmé l'effacement : son identifiant
 *    n'est tenu par aucune ligne d'ici, il n'a pas de preuve ;
 *  - la première synchronisation, donc « Resynchroniser », qui relit tout sans ce rattrapage ;
 *  - une adresse recopiée d'un AUTRE téléphone par une restauration d'avant la 1.27.10 (`BackupService.toLocalRow`) :
 *    là où un message d'ici tient son identifiant, sa ligne est retirée, comme le rapprochement des suppressions
 *    retire déjà celles dont l'identifiant n'existe pas ici ;
 *  - une date posée APRÈS coup sur une ligne du fournisseur qui n'en avait pas : la ligne d'ici porte l'heure de son
 *    import, et sera réimportée une fois si l'écart dépasse la minute ;
 *  - le travail de douze heures (`TelephonySyncWorker`) garde son propre import, hors du verrou de synchronisation,
 *    comme avant : il ne lit rien sous le curseur, la passe suivante de ce gestionnaire répare ce qu'il a laissé, et il
 *    n'avance le curseur que si personne ne l'a déplacé depuis sa lecture (`curseurApresLImport`, relecture GPT : il
 *    réécrivait sinon l'ancien maximum par-dessus un curseur redescendu).
 */
internal object IdentifiantsRedonnes {

    /**
     * Les identifiants sous le curseur relus à chaque passe : les plus récents, les seuls que le fournisseur redonne.
     * Cinquante couvre la suppression d'un bloc de cinquante SMS récents suivie d'autant d'arrivées avant la passe ;
     * au-delà, le curseur rattrapé ([curseurRattrape]) suffit si une passe a vu la suppression avant les arrivées.
     */
    const val FENETRE = 50

    /**
     * Le curseur d'un fournisseur VIDÉ : sous tout identifiant, puisque le SMS suivant reprendra 1. Zéro ne convient
     * pas : il rouvrirait la première synchronisation, qui importe tout marqué lu (relecture GPT). Rien ne le traite à
     * part : une lecture `_id > -1` lit tout, [curseurRattrape] le garde, et `TelephonySyncWorker` n'écrit qu'un
     * curseur plus grand que celui qu'il a lu.
     */
    const val CURSEUR_FOURNISSEUR_VIDE = -1L

    /**
     * @param aRetirer adresses dont la ligne locale est un message effacé du système : à retirer par le chemin du
     *   rapprochement (qui épargne le Coffre dans sa requête même) ; celles qui restent sont au Coffre, à détacher.
     * @param aImporter les nouveaux messages sous le curseur, que l'import incrémental ne lira pas.
     */
    data class Decision(val aRetirer: List<String>, val aImporter: List<MessageEntity>)

    /**
     * Le curseur d'import, redescendu sous le plus grand identifiant du fournisseur s'il le dépasse : le haut de la
     * table a été supprimé, et les prochains SMS reprendront ces identifiants. Jamais à zéro : l'empreinte rend
     * `(0, 0)` pour un fournisseur vide comme pour une lecture impossible ; le fournisseur vide se prouve à part
     * ([fournisseurVide]).
     */
    fun curseurRattrape(curseur: Long, empreinte: TelephonyReader.SmsFingerprint): Long =
        if (empreinte.maxId in 1 until curseur) empreinte.maxId else curseur

    /**
     * Le fournisseur est-il VIDÉ, au point de poser [CURSEUR_FOURNISSEUR_VIDE] ? Sans cela, le curseur restait au plus
     * grand identifiant d'avant : le SMS suivant, d'identifiant 1, était sous lui, sans plus aucune ligne d'ici pour
     * prouver le remplacement — perdu, comme tous les suivants (relecture GPT).
     *
     * Deux preuves, parce qu'un curseur redescendu sur une lecture ratée ferait relire tout le fournisseur, et
     * réimporter chaque message supprimé ici seulement :
     *  - la liste complète des identifiants, vide (`null` = lecture impossible, cf. `TelephonyReader.readAllSmsIds`) ;
     *  - plus aucun SMS d'ici hors du Coffre n'en tient une adresse : le rapprochement des suppressions a confirmé
     *    l'effacement, en deux passes et adresse par adresse, ce qu'une lecture ratée ne fait pas.
     * Reste un profil qui n'a plus aucun SMS hors du Coffre : là, une liste vide à tort suffirait.
     */
    fun fournisseurVide(idsDuFournisseur: LongArray?, smsMiroites: Int): Boolean =
        idsDuFournisseur?.isEmpty() == true && smsMiroites == 0

    /**
     * Un AUTRE message sous la même adresse ? Seulement si diffère un champ que le fournisseur garde pour un même SMS :
     * un faux « autre » retirerait la ligne d'un message toujours là (son état local perdu ; au Coffre, détachée).
     *  - le sens ;
     *  - le correspondant ([blockKey], la clé de la liste noire), quand les deux côtés en ont un ;
     *  - le texte, seulement s'il décrit le message : une ligne [MessageEntity.hidden] (réaction reçue ou envoyée)
     *    porte un corps vide ici et le texte parti sur le réseau là-bas ;
     *  - la date, au-delà de [SYSTEM_DATE_TOLERANCE_MS], et seulement si le fournisseur en a une : sans elle, la
     *    lecture pose l'heure de la lecture ([TelephonyReader.DeltaRow.dateFournisseur]), et la ligne aurait changé de
     *    date à chaque passe (relecture GPT). Notre application écrit la même date des deux côtés ; la minute est la
     *    tolérance du garde de l'effaceur, et couvre une autre application qui retoucherait la sienne ;
     *  - pour un SMS reçu, l'heure réseau ([MessageEntity.dateSent]) quand les deux côtés l'ont : celle du centre SMS,
     *    que l'arrivée et l'import recopient tels quels. Elle sépare deux SMS identiques reçus dans la même minute
     *    (relecture GPT). Pas pour un envoi : rien ne garantit aux deux côtés une même origine.
     *
     * Ce n'est pas la négation de `TelephonySystemCopyEraser.matchesSystemRow` : avant une suppression chez Android,
     * l'effaceur exige une preuve d'identité ; ici, c'est la différence qui doit être prouvée.
     */
    fun estUnAutreMessage(local: MessageEntity, systeme: TelephonyReader.DeltaRow): Boolean {
        val ligne = systeme.entity
        val ecarts = listOf(
            local.direction != ligne.direction,
            correspondantsDifferents(local.address, ligne.address),
            !local.hidden && local.body != ligne.body,
            systeme.dateFournisseur > 0L && datesEloignees(local.date, systeme.dateFournisseur),
            local.direction == MessageDirection.INCOMING && heuresReseauDifferentes(local.dateSent, ligne.dateSent),
        )
        return ecarts.any { it }
    }

    private fun datesEloignees(a: Long, b: Long): Boolean =
        runCatching { kotlin.math.abs(Math.subtractExact(a, b)) > SYSTEM_DATE_TOLERANCE_MS }.getOrDefault(false)

    private fun correspondantsDifferents(a: String, b: String): Boolean =
        a.isNotBlank() && b.isNotBlank() && a.blockKey() != b.blockKey()

    private fun heuresReseauDifferentes(a: Long?, b: Long?): Boolean = a != null && b != null && a != b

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
            local != null && estUnAutreMessage(local, ligne)
        }
        return Decision(
            aRetirer = redonnees.mapNotNull { it.entity.telephonyUri },
            aImporter = redonnees.filter { it.telephonyId <= curseur }.map { it.entity },
        )
    }
}
