package com.filestech.sms.ui.screens.thread

/**
 * 2026-12-09 (courriel d'un utilisateur, Galaxy S26 sous Android 17) — **ce que l'écran du fil montre est lu.**
 *
 * Depuis la v1.2.0, le fil ne marquait sa conversation lue qu'une fois, à sa création. Or son ViewModel survit à
 * l'écran éteint et à une autre application au premier plan. Un message arrivé pendant que le fil était affiché, ou
 * pendant que le téléphone était en veille sur ce fil, restait donc non lu : rallumé, le téléphone montrait le message
 * dans le fil, l'utilisateur y répondait, et la liste gardait sa pastille de non-lu.
 *
 * Règle, tant que l'écran est visible (de ON_START à ON_STOP) et l'application ouverte (cf.
 * `AppLockManager.isOpenForUi`) :
 * - **chaque fois que le fil redevient visible**, ouverture comprise : la conversation est marquée lue et ses
 *   notifications sont retirées — elles annoncent ce que l'utilisateur a maintenant sous les yeux. C'est ce que
 *   faisait l'ouverture, sans condition sur le compteur (il peut être à zéro alors que des drapeaux de lecture ne le
 *   sont pas) ;
 * - **un non-lu qui arrive pendant qu'il est visible** : marqué lu, notifications LAISSÉES. Celle du message vient
 *   d'être posée avec une fin courte (`IncomingMessageNotifier`, conversation active) pour que le son joue ; la
 *   retirer le couperait ;
 * - **application verrouillée : rien.** Le fil peut être composé un instant avant que l'écran de verrouillage ne le
 *   remplace (retour au premier plan, état de navigation restauré) ; personne ne l'a lu. Le déverrouillage, s'il
 *   laisse le fil visible, compte comme un retour.
 *
 * Une instance par ViewModel ; [decider] est appelée par un seul collecteur, dans l'ordre des changements.
 */
internal class LectureALEcran {

    enum class Marquage { AVEC_NOTIFICATIONS, SANS_NOTIFICATIONS }

    private var affiche = false

    /**
     * @param nonLus le compteur de non-lus de la conversation.
     * @return le marquage à faire, ou `null`.
     */
    fun decider(visible: Boolean, appOuverte: Boolean, nonLus: Int): Marquage? {
        val maintenant = visible && appOuverte
        val revient = maintenant && !affiche
        affiche = maintenant
        return when {
            revient -> Marquage.AVEC_NOTIFICATIONS
            maintenant && nonLus > 0 -> Marquage.SANS_NOTIFICATIONS
            else -> null
        }
    }
}
