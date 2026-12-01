package com.filestech.sms.system.notifications

import com.filestech.sms.core.result.runCatchingCancellable
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.repository.MessagesRecusRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * 2026-12-01 — **le garde-fou « code reçu ailleurs »** : le message que l'utilisateur s'apprête à envoyer reprend-il un
 * code de vérification reçu il y a peu dans une AUTRE conversation ?
 *
 * C'est l'arnaque la plus directe au compte (WhatsApp, messagerie, banque) et au paiement : l'escroc fait envoyer un
 * code au téléphone de sa victime, puis lui écrit (« je me suis trompé de numéro, renvoie-moi le code », « c'est
 * maman, mon téléphone est cassé, envoie-moi le code que tu viens de recevoir »). Le code ne sert qu'à prouver que
 * c'est bien le titulaire : qui l'obtient prend le compte ou valide le paiement.
 *
 * - **Le code** : celui que [CodeDeVerification] retient (un seul nombre possible, sinon rien), dans un message reçu
 *   depuis [FENETRE_MS], hors Coffre, dans une autre conversation que celle de l'envoi. Le renvoyer à son expéditeur
 *   même (« répondez avec le code reçu ») n'est pas l'arnaque.
 * - **La reprise** : le message envoyé écrit ce nombre, d'un seul tenant ou en groupes séparés d'une espace, d'un
 *   tiret ou d'un point (« 482 913 », « 482-913 »). Tous les regroupements de groupes voisins sont essayés : « rdv à
 *   14 30, code 4821 » reprend 4821.
 *
 * Ce n'est qu'une confirmation, jamais un refus définitif : un code de retrait de colis se confie légitimement.
 */
internal object CodeRecuAilleurs {

    /** Trente minutes : un code de vérification vaut de 5 à 15 minutes, et l'escroc le demande aussitôt envoyé. */
    const val FENETRE_MS: Long = 30L * 60L * 1000L

    /** Les messages reçus lus au plus : une demi-heure de SMS, même chargée (relecture : 50 se noyait trop vite). */
    const val MESSAGES_LUS = 100

    /** Entre deux groupes d'un code écrit à la main, trois séparateurs au plus (« 482 - 913 »). */
    private const val ECART_MAX = 3

    /** Un code a de 4 à 8 chiffres (cf. [CodeDeVerification]) : un nombre plus long ne peut pas en être un. */
    private const val CHIFFRES_MIN = 4
    private const val CHIFFRES_MAX = 8

    /** Au-delà, le texte envoyé n'est pas lu : un SMS de code tient en quelques mots. */
    private const val LONGUEUR_MAX = 2_000

    /**
     * Ce qui peut séparer les groupes d'un code écrit à la main : espaces (insécables et fine comprises), tirets
     * (trait d'union, insécable, demi-cadratin, signe moins), point.
     */
    private const val SEPARATEURS = " \u00A0\u202F\u2009-\u2010\u2011\u2013\u2212."

    private val GROUPE = Regex("[0-9]+")

    /** Un code de vérification reçu : le nombre, la conversation et l'adresse de qui l'a envoyé, l'heure. */
    data class CodeRecu(val code: String, val conversationId: Long, val expediteur: String, val date: Long)

    /**
     * Le code reçu depuis [FENETRE_MS] ailleurs que dans [conversationCible] que [texte] reprend, ou `null`. Sans
     * nombre de 4 à 8 chiffres dans [texte] (presque tous les messages), la base n'est pas lue. L'analyse des messages
     * lus (jusqu'à [MESSAGES_LUS] passages de [CodeDeVerification]) tourne sur [calcul], pas sur le fil principal.
     */
    suspend fun chercher(
        repo: MessagesRecusRepository,
        texte: String,
        conversationCible: Long,
        maintenant: Long,
        calcul: CoroutineDispatcher,
    ): CodeRecu? {
        val nombres = nombresEcrits(texte)
        if (nombres.none { it.length >= CHIFFRES_MIN }) return null
        val recus = repo.recusAilleursDepuis(maintenant - FENETRE_MS, conversationCible, MESSAGES_LUS)
        return withContext(calcul) { codesDe(recus).firstOrNull { it.code in nombres } }
    }

    /**
     * La réponse tapée dans une NOTIFICATION est-elle retenue ? Là, rien ne peut dire pourquoi ni faire confirmer :
     * une réponse qui reprend un code reçu ailleurs ne part pas (`NotificationActionReceiver`). [detectionActive] :
     * le réglage « Détection des arnaques », `null` s'il est illisible — on le tient alors pour ACTIF (un garde de
     * trop vaut mieux qu'un code donné). Une lecture impossible des messages, elle, laisse partir la réponse.
     */
    suspend fun retenirLaReponse(
        texte: String,
        conversationId: Long?,
        detectionActive: Boolean?,
        repo: MessagesRecusRepository,
        maintenant: Long,
        calcul: CoroutineDispatcher,
    ): Boolean {
        if (detectionActive == false) return false
        return runCatchingCancellable { chercher(repo, texte, conversationId ?: -1L, maintenant, calcul) }
            .onFailure { Timber.w(it, "Codes recus illisibles : la reponse part") }
            .getOrNull() != null
    }

    /** Les codes de vérification des messages [recus], dans leur ordre. */
    fun codesDe(recus: List<Message>): List<CodeRecu> = recus.mapNotNull { m ->
        CodeDeVerification.dans(m.body)?.let { CodeRecu(it, m.conversationId, m.address, m.date) }
    }

    /**
     * Tous les nombres de 8 chiffres au plus que [texte] écrit : chaque suite de groupes de chiffres voisins, séparés
     * de 1 à [ECART_MAX] caractères de [SEPARATEURS], recollés de toutes les façons contiguës (« 14 30 4821 » → 14,
     * 30, 4821, 1430, 304821, 14304821).
     */
    fun nombresEcrits(texte: String): Set<String> {
        val borne = texte.take(LONGUEUR_MAX)
        val suites = mutableListOf<MutableList<String>>()
        var precedent: MatchResult? = null
        for (groupe in GROUPE.findAll(borne)) {
            val ecart = precedent?.let { borne.substring(it.range.last + 1, groupe.range.first) }
            val voisin = ecart != null && ecart.length <= ECART_MAX && ecart.all { it in SEPARATEURS }
            if (voisin) suites.last() += groupe.value else suites += mutableListOf(groupe.value)
            precedent = groupe
        }
        val nombres = HashSet<String>()
        for (suite in suites) {
            for (debut in suite.indices) {
                val nombre = StringBuilder()
                for (fin in debut until suite.size) {
                    nombre.append(suite[fin])
                    if (nombre.length > CHIFFRES_MAX) break
                    nombres += nombre.toString()
                }
            }
        }
        return nombres
    }
}
