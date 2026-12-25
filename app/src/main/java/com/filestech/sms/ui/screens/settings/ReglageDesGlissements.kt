package com.filestech.sms.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import com.filestech.sms.R
import com.filestech.sms.domain.settings.SwipeAction

/**
 * 2026-12-18 (courriel du 2026-12-17, point 7) — « Glisser vers la droite » et « Glisser vers la gauche », dans la
 * section Conversations : chaque ligne ouvre le choix de son action.
 *
 * Les titres suivent le sens de l'écriture : `swipeTowardEnd` va vers la droite dans une langue écrite de gauche à
 * droite, vers la gauche sur un téléphone réglé en arabe ou en hébreu (l'appli s'y affiche en anglais, mais à
 * l'endroit de l'écriture du téléphone, `supportsRtl`).
 */
@Composable
internal fun ReglageDesGlissements(
    versLaFin: SwipeAction,
    versLeDebut: SwipeAction,
    onVersLaFin: (SwipeAction) -> Unit,
    onVersLeDebut: (SwipeAction) -> Unit,
) {
    val deDroiteAGauche = LocalLayoutDirection.current == LayoutDirection.Rtl
    val (idFin, idDebut) = if (deDroiteAGauche) {
        R.string.settings_swipe_left to R.string.settings_swipe_right
    } else {
        R.string.settings_swipe_right to R.string.settings_swipe_left
    }
    val titreFin = stringResource(idFin)
    val titreDebut = stringResource(idDebut)
    // `true` : le choix du sens vers la fin est ouvert ; `false` : celui vers le début ; `null` : aucun.
    var choixOuvert by remember { mutableStateOf<Boolean?>(null) }

    NavigationRow(title = titreFin, description = libelle(versLaFin), onClick = { choixOuvert = true })
    NavigationRow(title = titreDebut, description = libelle(versLeDebut), onClick = { choixOuvert = false })

    when (choixOuvert) {
        true -> ChoixDuGlissement(titreFin, versLaFin, onDismiss = { choixOuvert = null }) {
            onVersLaFin(it)
            choixOuvert = null
        }
        false -> ChoixDuGlissement(titreDebut, versLeDebut, onDismiss = { choixOuvert = null }) {
            onVersLeDebut(it)
            choixOuvert = null
        }
        null -> Unit
    }
}

@Composable
private fun ChoixDuGlissement(
    titre: String,
    actuelle: SwipeAction,
    onDismiss: () -> Unit,
    onChoix: (SwipeAction) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titre) },
        text = {
            Column {
                SwipeAction.entries.forEach { action ->
                    PreviewModeOption(
                        label = libelle(action),
                        hint = indication(action),
                        selected = action == actuelle,
                        onClick = { onChoix(action) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Le nom de l'action, repris des boutons qui la font ailleurs dans l'appli (« Répondre », « Supprimer »…). */
@Composable
private fun libelle(action: SwipeAction): String = stringResource(
    when (action) {
        SwipeAction.REPLY -> R.string.action_reply
        SwipeAction.DELETE -> R.string.action_delete
        SwipeAction.ARCHIVE -> R.string.action_archive
        SwipeAction.READ -> R.string.swipe_action_read
        SwipeAction.NONE -> R.string.swipe_action_none
    },
)

/** Ce que l'action fait vraiment, là où son nom ne le dit pas tout seul. */
@Composable
private fun indication(action: SwipeAction): String? = when (action) {
    SwipeAction.REPLY -> stringResource(R.string.settings_swipe_reply_hint)
    SwipeAction.DELETE -> stringResource(R.string.settings_swipe_delete_hint)
    SwipeAction.ARCHIVE -> stringResource(R.string.settings_swipe_archive_hint)
    SwipeAction.READ -> stringResource(R.string.settings_swipe_read_hint)
    SwipeAction.NONE -> null
}
