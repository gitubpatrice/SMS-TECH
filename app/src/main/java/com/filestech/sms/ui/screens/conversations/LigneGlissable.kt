package com.filestech.sms.ui.screens.conversations

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/** Part de la largeur à dépasser pour qu'un glissement compte (35 %, inchangé depuis la v1.23.2). */
private const val SEUIL_DE_GLISSEMENT = 0.35f

/**
 * Ligne de la liste qu'on fait glisser, vers la fin (à droite en français) ou vers le début. La ligne
 * revient toujours en place. 2026-12-18 (courriel du 2026-12-17) — ce que fait chaque sens se règle
 * (`ConversationSettings.swipeTowardEnd`, `swipeTowardStart`) : un rappel `null` laisse la ligne
 * immobile dans ce sens.
 *
 * 2026-12-06 — Material 3 1.5.0 déprécie, sans remplaçant, le `confirmValueChange` qui refusait
 * jusqu'ici l'arrivée de la ligne au bord. La ligne va maintenant au bout de son geste, puis
 * [SwipeToDismissBox] appelle `onDismiss` une seule fois, quand elle s'y est posée.
 *
 * La ligne est ramenée en place AVANT l'action, jamais après : son état est sauvegardé
 * (`rememberSaveable`) quand l'ouverture du fil retire la liste de l'écran. Ramenée après, elle
 * aurait pu être sauvegardée « glissée », et `onDismiss` aurait rouvert le fil au retour.
 *
 * Le rappel passé à [SwipeToDismissBox] est gardé tel quel d'une composition à l'autre : son
 * `LaunchedEffect` le prend pour clé, et un rappel neuf à chaque composition l'aurait relancé.
 * C'est la cause du bug de la v1.23.2 (un seul geste ouvrait le fil trois ou quatre fois) que ce
 * composant ne doit pas faire revenir.
 *
 * @param actif `false` en mode sélection : aucun glissement.
 * @param fond ce qui apparaît derrière la ligne, selon le sens du glissement en cours.
 */
@Composable
internal fun LigneGlissable(
    actif: Boolean,
    onGlisseVersLaFin: (() -> Unit)?,
    onGlisseVersLeDebut: (() -> Unit)?,
    fond: @Composable RowScope.(sens: SwipeToDismissBoxValue) -> Unit,
    modifier: Modifier = Modifier,
    contenu: @Composable RowScope.() -> Unit,
) {
    val etat = rememberSwipeToDismissBoxState(positionalThreshold = { distance -> distance * SEUIL_DE_GLISSEMENT })
    val scope = rememberCoroutineScope()
    val versLaFin by rememberUpdatedState(onGlisseVersLaFin)
    val versLeDebut by rememberUpdatedState(onGlisseVersLeDebut)
    val surGlissement = remember(etat, scope) {
        fun(sens: SwipeToDismissBoxValue) {
            scope.launch {
                etat.snapTo(SwipeToDismissBoxValue.Settled)
                when (sens) {
                    SwipeToDismissBoxValue.StartToEnd -> versLaFin?.invoke()
                    SwipeToDismissBoxValue.EndToStart -> versLeDebut?.invoke()
                    SwipeToDismissBoxValue.Settled -> Unit
                }
            }
        }
    }
    SwipeToDismissBox(
        state = etat,
        backgroundContent = { fond(etat.dismissDirection) },
        modifier = modifier,
        enableDismissFromStartToEnd = actif && onGlisseVersLaFin != null,
        enableDismissFromEndToStart = actif && onGlisseVersLeDebut != null,
        onDismiss = surGlissement,
        content = contenu,
    )
}
