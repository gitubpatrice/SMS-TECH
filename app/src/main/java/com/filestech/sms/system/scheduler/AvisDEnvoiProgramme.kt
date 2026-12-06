package com.filestech.sms.system.scheduler

/**
 * 2026-12-06 (courriel de Nicole) — **dire qu'un envoi programmé n'est pas parti**, ou pas à tout le monde.
 *
 * Un échec SYNCHRONE (la pile téléphonie refuse sur-le-champ) n'est pas notifié, parce que l'utilisateur est devant
 * l'écran qui vient de l'envoyer. C'est faux pour un envoi programmé : personne n'est là. [ScheduledSendAttempt]
 * retentait cinq fois puis abandonnait en silence ; un envoi partiel était seulement journalisé, et un envoi
 * interrompu (issue inconnue) attendait qu'on ouvre la liste des programmés. Nicole l'a vécu : « je ne le vois qu'en
 * revenant dans la conversation ».
 *
 * Interface, pour que [ScheduledSendAttempt] reste testable sans Android ; implémentée par
 * `OutgoingFailureNotifier`.
 */
interface AvisDEnvoiProgramme {

    /**
     * @param programmeId la ligne de `scheduled_messages`.
     * @param destinataires numéros bruts de ceux que le message n'a pas atteints.
     * @param conversationId la conversation où il a été programmé, quand on la connaît : le tap l'ouvre.
     * @param incertain l'envoi a été interrompu en cours de route : il est PEUT-ÊTRE parti.
     */
    suspend fun nonEnvoye(programmeId: Long, destinataires: List<String>, conversationId: Long?, incertain: Boolean)

    /** Retire l'avis de [programmeId] : relancé depuis sa liste, il est parti à tous ses destinataires. */
    fun retirerProgramme(programmeId: Long)
}
