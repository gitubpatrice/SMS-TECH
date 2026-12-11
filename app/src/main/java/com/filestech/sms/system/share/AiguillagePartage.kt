package com.filestech.sms.system.share

import com.filestech.sms.security.AppLockManager
import com.filestech.sms.system.share.IncomingShareHolder.Cible
import com.filestech.sms.system.share.IncomingShareHolder.Pending
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * 2026-11-20 — **ce que [com.filestech.sms.ui.AppRoot] fait d'un dépôt du relais de partage** ([IncomingShareHolder]).
 *
 * Extrait d'AppRoot pour être testé sans écran (`AiguillagePartageTest`) : c'est ici que vivait le défaut. La garde
 * SEC-03 (v1.4.1) effaçait tout dépôt arrivé pendant qu'un fil ou « Nouveau message » était ouvert — transferts
 * compris, lancés justement depuis un fil : le message transféré n'arrivait jamais dans la conversation choisie.
 *
 * Seul un partage venu d'une autre application ([Cible.AChoisir]) est aiguillé ici. Un transfert ou le texte d'un
 * lien `sms:` mène lui-même à sa conversation, qui le reprend ([IncomingShareHolder.consumePour]).
 *
 * # Vers la liste des conversations (2026-12-11)
 *
 * Un partage ouvrait « Nouveau message », qui ne propose que des contacts ; arrivé pendant qu'un fil était ouvert, il
 * était effacé sans un mot (SEC-03). Courriel du 2026-12-11 : deux pièces jointes perdues, et aucun moyen de partager
 * vers un groupe existant. Désormais il mène à la liste, qui montre un bandeau ; toucher une conversation le lui
 * donne ([IncomingShareHolder.choisir]). Ce que SEC-03 protégeait tient sans elle : un fil ne reprend qu'un dépôt qui
 * le cible, et rien ne cible un partage sans un geste sur la liste ou dans « Nouveau message ».
 *
 * # Sauf pendant « Nouveau message » (2026-12-11, Patrice)
 *
 * Revenir à la liste dépilait « Nouveau message », et avec lui les destinataires déjà choisis et la saisie en cours :
 * à la différence d'un fil, dont le brouillon est enregistré avec la conversation, rien ne les garde. L'écran reste
 * donc affiché, avec le même bandeau ; la conversation qu'il crée reçoit le partage (`AppRoot`,
 * `onConversationCreated` → [IncomingShareHolder.cibler]), et Retour mène à la liste, où le partage attend toujours.
 */
internal object AiguillagePartage {

    enum class Decision {
        /**
         * Ne rien faire : pas de dépôt, verrou, dépôt qui n'est pas un partage à choisir, ou liste ou « Nouveau
         * message » déjà affichés (leur bandeau montre le partage).
         */
        RIEN,

        /**
         * Dépôt expiré (relecture Claude) : il n'irait plus nulle part, il ne doit pas rester dans le relais. Et partage
         * arrivé en session leurre (2026-12-11), cf. [decider].
         */
        EFFACER,

        /**
         * Un fil ou ses médias sont ouverts : revenir à la liste, en dépilant. Le brouillon d'un fil est enregistré
         * avec la conversation, il n'est pas perdu.
         */
        REVENIR_A_LA_LISTE,

        /**
         * Un autre écran (réglages, sauvegarde, coffre…) : poser la liste par-dessus, sans rien dépiler — une
         * restauration ou une migration en cours n'est pas interrompue.
         */
        OUVRIR_LA_LISTE,
    }

    /**
     * Décide et agit (cf. [decider]), puis, si un dépôt reste, attend son expiration et l'efface : le bandeau de la
     * liste ne survit pas au partage qu'il annonce. AppRoot relance cet appel à chaque changement du dépôt, du verrou
     * ou du leurre, ce qui annule l'attente en cours. Hors d'AppRoot, dont la complexité est bornée par detekt.
     */
    suspend fun suivre(
        relais: IncomingShareHolder,
        route: () -> String?,
        verrouille: Boolean,
        leurre: Boolean,
        revenirALaListe: () -> Unit,
        ouvrirLaListe: () -> Unit,
    ) {
        val depot = relais.pending.value ?: return
        when (decider(depot, route(), verrouille, leurre, System.currentTimeMillis())) {
            Decision.RIEN -> Unit
            Decision.EFFACER -> relais.effacer(depot)
            Decision.REVENIR_A_LA_LISTE -> revenirALaListe()
            Decision.OUVRIR_LA_LISTE -> ouvrirLaListe()
        }
        delay(depot.expireDans())
        relais.effacer(depot)
    }

    fun decider(pending: Pending?, route: String?, verrouille: Boolean, leurre: Boolean, maintenant: Long): Decision =
        when {
            pending == null -> Decision.RIEN
            pending.isExpired(maintenant) -> Decision.EFFACER
            pending.cible != Cible.AChoisir -> Decision.RIEN
            // Session leurre : aucun partage n'y entre — les vraies conversations n'y sont pas, celles du leurre ne le
            // reçoivent pas, et il ne doit pas attendre la session suivante. Il attendait sans bandeau jusqu'ici ; la
            // liste le proposant désormais, il est effacé (la liste le cache aussi, cf. `ConversationsViewModel`).
            leurre -> Decision.EFFACER
            verrouille -> Decision.RIEN
            else -> pourLaRoute(route)
        }

    /** Les routes typées s'écrivent `com.filestech.sms.ui.navigation.<Écran>…` ; cf. `Routes.kt`. */
    private fun pourLaRoute(route: String?): Decision = when {
        // Graphe pas encore posé : il s'ouvre sur la liste (`startDestination`).
        route == null -> Decision.RIEN
        route.contains("Conversations") -> Decision.RIEN
        // Le verrou vient de se lever et son écran n'est pas encore dépilé : AppRoot a tout dépilé jusqu'à la liste
        // en le posant, c'est donc elle qui reparaît.
        route.contains("Lock") -> Decision.RIEN
        // Ses destinataires et sa saisie ne sont gardés nulle part : dépilé, il les perdait (cf. l'en-tête).
        route.contains("Compose") -> Decision.RIEN
        route.contains("Thread") || route.contains("MediaGallery") -> Decision.REVENIR_A_LA_LISTE
        else -> Decision.OUVRIR_LA_LISTE
    }

    /**
     * 2026-12-11 — **le bandeau d'un partage à choisir**, sur la liste et dans « Nouveau message » : un partage venu
     * d'une autre application l'attend, et jamais en session leurre (le relais y est vidé, cf. [decider] ; le bandeau
     * ne l'annonce pas non plus le temps que ce soit fait). Une seule définition pour les deux écrans.
     */
    fun bandeau(
        relais: IncomingShareHolder,
        verrou: StateFlow<AppLockManager.LockState>,
        scope: CoroutineScope,
    ): StateFlow<Boolean> =
        combine(relais.pending, verrou) { depot, etat -> bandeauVisible(depot, etat) }
            .stateIn(scope, SharingStarted.Eagerly, bandeauVisible(relais.pending.value, verrou.value))

    fun bandeauVisible(depot: Pending?, verrou: AppLockManager.LockState): Boolean =
        depot?.cible == Cible.AChoisir && verrou !is AppLockManager.LockState.PanicDecoy
}
