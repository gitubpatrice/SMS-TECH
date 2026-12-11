package com.filestech.sms.system.share

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v1.3.3 bug #4 — étape d'attente entre l'arrivée d'un contenu à écrire et la conversation où il doit l'être.
 * [MainActivity] y pose un partage venu d'une autre application (`ACTION_SEND`) ou le texte d'un lien `sms:` ; le
 * fil d'origine d'un transfert y pose le message transféré ; la conversation visée le reprend
 * ([consumePour]) et le met dans sa saisie.
 *
 * # Chaque dépôt a une CIBLE (2026-11-20)
 *
 * Le relais ne savait pas d'où venait ce qu'il portait. [com.filestech.sms.ui.AppRoot] traitait donc tout dépôt comme
 * un partage externe, et sa garde SEC-03 (v1.4.1 : un partage arrivé pendant qu'on est dans un fil est effacé, pour
 * qu'il ne tombe pas dans la mauvaise conversation) effaçait AUSSI les transferts, lancés justement depuis un fil :
 * « Transférer » ouvrait la conversation choisie, le champ de saisie restait vide (courriel du 2026-11-20, « same
 * problem on 1.30.1 »). Même sort pour le texte d'un lien `sms:` arrivé pendant qu'un fil était ouvert.
 *
 * Désormais ([Cible]) :
 * - un partage externe est [Cible.AChoisir] : AppRoot l'aiguillait vers « Nouveau message » (vers la liste depuis
 *   le 2026-12-11, cf. plus bas), et lui seul passait par SEC-03 ;
 * - un transfert vers une conversation existante, et le texte d'un lien `sms:` dont la conversation est résolue,
 *   sont [Cible.Conversation] ;
 * - un transfert vers un nouveau contact (ou le texte d'un lien `sms:` qui passe par « Nouveau message ») est
 *   [Cible.EnAttente] de la conversation que « Nouveau message » va créer.
 *
 * Seule la conversation CIBLÉE reprend un dépôt ([consumePour]), à son ouverture ; un dépôt « à choisir » ou « en
 * attente » est reciblé ([cibler]) quand « Nouveau message » crée ou retrouve sa conversation, et effacé si cet écran
 * se ferme sans (aujourd'hui [abandonnerEnAttente]). Un partage ou un transfert abandonné ne peut donc plus finir dans une autre
 * conversation — ce que SEC-03 ne garantissait qu'à l'arrivée. Le verrouillage efface les transferts en route
 * ([abandonnerTransferts]), la session leurre efface tout.
 *
 * # Un partage se choisit sur la liste des conversations (2026-12-11)
 *
 * Courriel du 2026-12-11 (Pixel 8, LineageOS, 1.33.0), deux pertes d'un partage. Un partage ouvrait « Nouveau
 * message », qui ne propose que des contacts : pour le mettre dans une conversation existante, de groupe surtout, on
 * revenait à la liste, et la fermeture de l'écran l'avait effacé (`abandonnerNonCible`, depuis la 1.31.0). Et
 * un partage arrivé pendant qu'un fil était ouvert était effacé sans un mot (SEC-03) : on retrouvait ce fil, la pièce
 * jointe en moins. Désormais un partage [Cible.AChoisir] ramène à la liste, qui affiche un bandeau (« choisissez la
 * conversation », Annuler) ; toucher une conversation le cible ([cibler]), « Nouveau message » aussi. Il attend donc
 * [TTL_EN_ATTENTE_MS], comme un dépôt en attente, et seul un dépôt [Cible.EnAttente] meurt avec « Nouveau message »
 * ([abandonnerEnAttente]) : le partage, lui, reste visible sur la liste, et Annuler l'efface. SEC-03 tient toujours,
 * autrement : un fil ne reprend qu'un dépôt qui le cible.
 *
 * Singleton du processus, en mémoire : un processus tué annule le dépôt (éphémère, l'utilisateur peut recommencer).
 */
@Singleton
class IncomingShareHolder @Inject constructor() {

    /** 2026-11-20 — la conversation à qui revient un dépôt, cf. le KDoc de la classe. */
    sealed interface Cible {
        /** Partage venu d'une autre application : l'utilisateur choisit la conversation sur la liste (2026-12-11). */
        data object AChoisir : Cible

        /** Conversation pas encore connue : transfert vers un nouveau contact, lien `sms:` en cours de résolution. */
        data object EnAttente : Cible

        data class Conversation(val id: Long) : Cible
    }

    /**
     * Un dépôt : une ou plusieurs URI, un type MIME indicatif, un texte optionnel, et sa [cible].
     *
     * v1.3.3 G2 audit fix — [postedAt] (epoch ms du dépôt) borne sa vie ([isExpired]) : partage oublié en arrière-plan,
     * tap sur une notification qui l'aurait collé à la mauvaise conversation.
     */
    data class Pending(
        val uris: List<Uri>,
        val mimeType: String?,
        val text: String?,
        val postedAt: Long = System.currentTimeMillis(),
        val cible: Cible = Cible.AChoisir,
    ) {
        val isEmpty: Boolean get() = uris.isEmpty() && text.isNullOrBlank()

        /**
         * Un dépôt destiné à une conversation vit [PENDING_TTL_MS] : elle s'ouvre aussitôt. Un dépôt qui attend la
         * sienne vit [TTL_EN_ATTENTE_MS] : taper ou chercher un nouveau contact dépasse souvent la minute, et choisir
         * une conversation sur la liste aussi (2026-12-11, partage [Cible.AChoisir]). Le reciblage ([cibler]) repart
         * de zéro.
         */
        fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now - postedAt > dureeDeVie

        /**
         * 2026-12-11 — le temps, en ms, avant que [isExpired] devienne vrai (0 s'il l'est déjà) : AppRoot efface le
         * partage à ce moment, pour que le bandeau de la liste ne reste pas affiché sur un partage mort.
         */
        fun expireDans(now: Long = System.currentTimeMillis()): Long =
            (dureeDeVie - (now - postedAt) + 1).coerceAtLeast(0L)

        private val dureeDeVie: Long get() = if (cible is Cible.Conversation) PENDING_TTL_MS else TTL_EN_ATTENTE_MS
    }

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    /** Pose un dépôt. Écrase silencieusement le précédent (rare). */
    fun set(pending: Pending) {
        if (pending.isEmpty) return
        _pending.value = pending
    }

    /**
     * 2026-11-20 — reprend le dépôt s'il revient à [conversationId], et seulement alors : `null` sinon, sans y toucher
     * (il attend sa conversation, ou son reciblage). Un dépôt expiré est effacé et n'est pas rendu.
     */
    fun consumePour(conversationId: Long, now: Long = System.currentTimeMillis()): Pending? {
        // Compare-and-set, et non `update` : le résultat ne doit venir que de la transition qui a RÉUSSI (relectures
        // Claude et GPT — une variable écrite dans le lambda rejouable de `update` pouvait rendre un dépôt déjà repris).
        while (true) {
            val courant = _pending.value ?: return null
            if (courant.isExpired(now)) {
                _pending.compareAndSet(courant, null)
                return null
            }
            if (courant.cible != Cible.Conversation(conversationId)) return null
            if (_pending.compareAndSet(courant, null)) return courant
        }
    }

    /**
     * 2026-11-20 — la conversation d'un dépôt « à choisir » ou « en attente » est connue : « Nouveau message » l'a
     * créée ou retrouvée. Un dépôt déjà destiné à une conversation n'est pas touché ; un dépôt expiré est effacé, et
     * non ranimé (relecture Claude : un partage expiré pendant le verrouillage serait reparti vers la conversation du
     * message suivant). Le délai repart de zéro : la conversation s'ouvre aussitôt.
     */
    fun cibler(conversationId: Long, now: Long = System.currentTimeMillis()) {
        _pending.update { courant -> reciblage(courant, conversationId, now) }
    }

    /**
     * 2026-12-11 — une conversation est touchée sur la liste : un partage [Cible.AChoisir] lui revient, comme par
     * [cibler]. Rien d'autre n'est reciblé ici : un transfert vers un nouveau contact attend « Nouveau message », pas
     * la ligne qu'on toucherait le temps que cet écran se ferme.
     */
    fun choisir(conversationId: Long, now: Long = System.currentTimeMillis()) {
        _pending.update { courant ->
            if (courant?.cible == Cible.AChoisir) reciblage(courant, conversationId, now) else courant
        }
    }

    /** 2026-12-11 — Annuler, sur le bandeau de la liste : le partage à choisir est effacé, et lui seul. */
    fun annulerPartage() {
        _pending.update { courant -> if (courant?.cible == Cible.AChoisir) null else courant }
    }

    /**
     * 2026-12-11 — efface [depot] s'il est toujours celui du relais (AppRoot, à son expiration) : un dépôt posé entre
     * la décision et l'effacement n'est pas touché.
     */
    fun effacer(depot: Pending) {
        _pending.compareAndSet(depot, null)
    }

    private fun reciblage(courant: Pending?, conversationId: Long, now: Long): Pending? = when {
        courant == null || courant.isExpired(now) -> null
        courant.cible is Cible.Conversation -> courant
        else -> courant.copy(cible = Cible.Conversation(conversationId), postedAt = now)
    }

    /**
     * 2026-11-20 — « Nouveau message », ouvert à [ouvertA], se ferme : un dépôt qui l'attendait (transfert vers un
     * nouveau contact, texte d'un lien `sms:`) et qu'il n'a pas reciblé est abandonné, et effacé. Sans quoi le
     * prochain « Nouveau message » le recevrait, pour un tout autre destinataire (relectures Claude et GPT). Un dépôt
     * posé APRÈS son ouverture appartient à un écran plus récent : il n'est pas touché.
     *
     * 2026-12-11 — un partage [Cible.AChoisir] n'est plus touché : il se choisit sur la liste, dont le bandeau le
     * montre et l'annule. L'effacer ici le perdait dès qu'on revenait de « Nouveau message » à la liste pour prendre
     * une conversation existante (courriel du 2026-12-11).
     */
    fun abandonnerEnAttente(ouvertA: Long) {
        _pending.update { courant ->
            if (courant != null && courant.cible == Cible.EnAttente && courant.postedAt <= ouvertA) null else courant
        }
    }

    /**
     * 2026-11-20 — l'application se verrouille : un transfert ou un texte en route vers une conversation est effacé
     * (relecture GPT). Un partage venu d'une autre application attend le déverrouillage, comme avant (délai).
     */
    fun abandonnerTransferts() {
        _pending.update { courant -> if (courant != null && courant.cible != Cible.AChoisir) null else courant }
    }

    /** 2026-11-20 — dépose le texte d'un lien `sms:` pour [cible] ; rien sans texte. Cf. `PendingNavHolder.Pending.smsBody`. */
    fun deposerTexte(texte: String?, cible: Cible) {
        if (texte.isNullOrBlank()) return
        set(Pending(uris = emptyList(), mimeType = null, text = texte, cible = cible))
    }

    /** 2026-11-20 — l'état du verrou ou de la session leurre change, cf. [abandonnerTransferts]. */
    fun surVerrouOuLeurre(verrouille: Boolean, leurre: Boolean) {
        if (leurre) clear() else if (verrouille) abandonnerTransferts()
    }

    /** Efface sans lire (l'utilisateur annule, ou un intent qui n'est pas un partage arrive). */
    fun clear() {
        _pending.value = null
    }

    companion object {
        /**
         * Durée de vie d'un dépôt destiné à une conversation ([Cible.Conversation]), qui s'ouvre aussitôt. Ce fut
         * celle d'un partage « à choisir » jusqu'au 2026-12-11, cf. [TTL_EN_ATTENTE_MS].
         */
        const val PENDING_TTL_MS: Long = 60_000L

        /**
         * 2026-11-20 — durée de vie d'un dépôt qui attend sa conversation, cf. [Pending.isExpired] : [Cible.EnAttente],
         * et depuis le 2026-12-11 [Cible.AChoisir], qui se choisit sur la liste. Assez pour chercher une conversation ou
         * un contact ; pas assez pour qu'un partage oublié la veille se montre encore aujourd'hui.
         */
        const val TTL_EN_ATTENTE_MS: Long = 10L * 60_000L

        /**
         * 2026-11-20 — la saisie après l'arrivée de [texte] : lui seul si elle est vide, sinon AJOUTÉ à la suite, sur
         * une nouvelle ligne. Il n'était écrit que dans une saisie vide : un transfert vers une conversation où un
         * message était commencé disparaissait sans rien dire.
         */
        fun saisieAvec(saisie: String, texte: String): String =
            if (saisie.isBlank()) texte else saisie.trimEnd() + "\n" + texte
    }
}
