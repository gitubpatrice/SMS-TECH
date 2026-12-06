package com.filestech.sms.ui.screens.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.filestech.sms.R

/**
 * 2026-12-06 — ce que le composeur offre en plus de la frappe : figé pendant le décompte « Annuler l'envoi »
 * ([fige]), et les réponses rapides ([reponses], [onReponse]). Un seul paramètre pour le composeur, qui en compte
 * déjà dix-huit.
 */
internal data class AidesDeSaisie(
    val fige: Boolean = false,
    val reponses: List<String> = emptyList(),
    val onReponse: (String) -> Unit = {},
)

/**
 * 2026-12-06 — l'éclair au bout du champ de saisie : un appui ouvre la liste des réponses rapides, et la phrase
 * choisie entre dans le brouillon (cf. `ThreadViewModel.insererReponseRapide`) ; elle ne part pas d'elle-même.
 */
@Composable
internal fun BoutonReponsesRapides(phrases: List<String>, onChoisir: (String) -> Unit) {
    var ouvert by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { ouvert = true }, modifier = Modifier.testTag(TAG_REPONSES_RAPIDES)) {
            Icon(Icons.Outlined.Bolt, contentDescription = stringResource(R.string.settings_quick_replies))
        }
        DropdownMenu(expanded = ouvert, onDismissRequest = { ouvert = false }) {
            phrases.forEach { phrase ->
                DropdownMenuItem(
                    text = { Text(phrase, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        ouvert = false
                        onChoisir(phrase)
                    },
                )
            }
        }
    }
}

/** L'étiquette de test du bouton des réponses rapides. */
internal const val TAG_REPONSES_RAPIDES: String = "reponses_rapides"
