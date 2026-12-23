package com.filestech.sms.domain.mms

/**
 * 2026-12-23 (courriel de Santiago du 19-12) — port domaine : le **chien de garde d'un envoi MMS**, armé dès
 * qu'Android a pris le message en charge.
 *
 * Un MMS dont Android ne rend jamais le résultat (service MMS du système bloqué, redémarrage avant le verdict)
 * restait « Envoi… » : le seul chien de garde, celui de `TelephonySyncWorker`, ne passe qu'à l'ouverture de
 * l'appli, au démarrage du téléphone ou toutes les 12 h. Celui-ci est propre à chaque envoi et tourne appli fermée.
 *
 * L'implémentation `com.filestech.sms.system.scheduler.ChienDeGardeMmsWorker` s'appuie sur WorkManager, hors du
 * port, qui ne manipule que des primitives.
 */
interface SurveillanceDesEnvoisMms {

    /**
     * Arme (ou réarme) le chien de garde du message [messageId], pour la tentative [tentative] : `null`, quelle que
     * soit la tentative en cours. Au plus un par message : un renvoi remplace celui de la tentative précédente.
     *
     * @param creeLe la date de création de la ligne (`date`, jamais réécrite), qui avec [messageId] désigne CE message :
     *   un identifiant peut être redonné après l'effacement d'urgence, qui détruit la base et sa numérotation. `null` :
     *   non vérifiée.
     */
    fun surveiller(messageId: Long, tentative: Int?, creeLe: Long?)
}
