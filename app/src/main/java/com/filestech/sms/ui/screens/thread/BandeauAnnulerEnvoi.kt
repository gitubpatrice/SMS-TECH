package com.filestech.sms.ui.screens.thread

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filestech.sms.R

/**
 * 2026-12-06 — « Annuler l'envoi » : au-dessus du composeur, « Envoi dans 4 s · Annuler » pendant le décompte que
 * le réglage du même nom ajoute après « Envoyer » (cf. `ThreadViewModel.laisserLeTempsDAnnuler`). Le composeur est
 * figé pendant ce temps : le texte affiché est celui qui va partir.
 */
@Composable
internal fun BandeauAnnulerEnvoi(
    secondes: Int,
    onAnnuler: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.secondaryContainer, modifier = modifier.fillMaxWidth().testTag(TAG_BANDEAU_ANNULER_ENVOI)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Le texte prend la place qui reste ; le bouton garde la sienne (un `Row` sans poids rognait le bouton).
            Text(
                text = stringResource(R.string.thread_undo_send_countdown, secondes),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAnnuler) {
                Text(stringResource(R.string.thread_undo_send_action))
            }
        }
    }
}

/** L'étiquette de test du bandeau. */
internal const val TAG_BANDEAU_ANNULER_ENVOI: String = "bandeau_annuler_envoi"
