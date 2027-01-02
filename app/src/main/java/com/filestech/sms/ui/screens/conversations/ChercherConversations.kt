package com.filestech.sms.ui.screens.conversations

import com.filestech.sms.core.ext.RechercheTolerante
import com.filestech.sms.core.ext.foldForSearch
import com.filestech.sms.core.ext.normalizePhone
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.settings.SortMode

/**
 * 2026-12-19 (courriel de Jovanna) — **la liste filtrée par la recherche, puis triée.**
 *
 * Le nom se cherche mot par mot et à une faute près ([RechercheTolerante]) ; l'aperçu et le numéro se cherchent comme
 * avant, et comptent comme exacts. Les conversations trouvées exactement viennent d'abord, puis les proches, chaque
 * groupe dans l'ordre de la liste ([trierConversations]) : trier le tout à la fin rangerait une conversation proche
 * mais récente devant la bonne (relecture du 19-12). Sans requête, la liste entière, triée.
 */
internal fun chercherConversations(rows: List<Conversation>, q: String, mode: SortMode): List<Conversation> {
    if (q.isBlank()) return trierConversations(rows, mode)
    // Repli insensible casse + accents (« maite » trouve « Maïté ») calculé une fois pour la requête ; le repli par
    // ligne se fait à la volée. `trim()` pour qu'un espace en tête ou en fin ne casse pas la recherche.
    val recherche = RechercheTolerante(q)
    val needle = q.trim().foldForSearch()
    val needleDigits = q.normalizePhone()
    val exactes = ArrayList<Conversation>()
    val proches = ArrayList<Conversation>()
    for (c in rows) {
        // 2027-01-02 — le nom donné au groupe ou celui de ses membres, le meilleur des deux (EXACTE vient en premier).
        val parLeNom = listOfNotNull(c.customName, c.displayName)
            .minOfOrNull { recherche.evaluer(it.foldForSearch()) }
            ?: RechercheTolerante.Pertinence.AUCUNE
        // `when` s'arrête au premier cas vrai : le repli (coûteux) de l'aperçu n'est fait que si le nom ne répond pas
        // exactement, et la recherche du numéro que si des chiffres ont été tapés.
        val pertinence = when {
            parLeNom == RechercheTolerante.Pertinence.EXACTE -> parLeNom
            c.lastMessagePreview?.foldForSearch()?.contains(needle) == true -> RechercheTolerante.Pertinence.EXACTE
            needleDigits.isNotBlank() && c.addresses.any { it.normalized.contains(needleDigits) } ->
                RechercheTolerante.Pertinence.EXACTE
            else -> parLeNom
        }
        when (pertinence) {
            RechercheTolerante.Pertinence.EXACTE -> exactes += c
            RechercheTolerante.Pertinence.PROCHE -> proches += c
            RechercheTolerante.Pertinence.AUCUNE -> Unit
        }
    }
    return trierConversations(exactes, mode) + trierConversations(proches, mode)
}
