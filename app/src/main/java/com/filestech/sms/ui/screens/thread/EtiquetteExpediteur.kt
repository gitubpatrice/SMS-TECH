package com.filestech.sms.ui.screens.thread

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 2026-12-18 (courriel du 2026-12-17) — **l'étiquette au-dessus de la première bulle d'une rafale.**
 *
 * Dans une conversation à deux, « Vous » et le nom du contact répétaient ce que dit déjà le haut de l'écran : ils n'y
 * sont plus. Dans un groupe, ils disent qui a écrit : ils restent. Avec TalkBack, ils restent aussi, à deux comme en
 * groupe : la place de la bulle, à gauche ou à droite, ne s'entend pas, et c'est l'étiquette qui dit qui parle.
 * La SIM d'arrivée (double SIM) reste dans tous les cas : elle ne répète rien.
 *
 * @param enTeteDeRafale la bulle ouvre une rafale (seule, ou première d'une suite du même expéditeur).
 * @param nom « Vous » pour un message envoyé, sinon le nom ou le numéro de l'expéditeur ; `null` quand la bulle ne
 *   nomme pas son expéditeur.
 * @param sim le libellé de la SIM d'arrivée, `null` hors double SIM.
 */
internal fun etiquetteDExpediteur(enTeteDeRafale: Boolean, nom: String?, sim: String?): String? {
    if (!enTeteDeRafale) return null
    val simLisible = sim?.takeIf { it.isNotBlank() }
    return when {
        nom == null -> simLisible
        simLisible == null -> nom
        else -> "$nom · $simLisible"
    }
}

/**
 * 2026-12-18 — `true` tant que TalkBack (l'exploration au toucher) est actif ; suit ses changements pendant que l'écran
 * est ouvert.
 */
@Composable
internal fun talkBackActif(): Boolean {
    val context = LocalContext.current
    val gestionnaire = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var actif by remember(gestionnaire) { mutableStateOf(gestionnaire?.isTouchExplorationEnabled == true) }
    DisposableEffect(gestionnaire) {
        val ecoute = AccessibilityManager.TouchExplorationStateChangeListener { actif = it }
        gestionnaire?.addTouchExplorationStateChangeListener(ecoute)
        onDispose { gestionnaire?.removeTouchExplorationStateChangeListener(ecoute) }
    }
    return actif
}
