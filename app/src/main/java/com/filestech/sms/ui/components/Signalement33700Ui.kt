package com.filestech.sms.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.domain.smishing.Signalement33700

/**
 * 2026-12-01 — la confirmation d'un signalement au 33700 : rien ne part sans elle. Elle dit ce qui part (le texte du
 * SMS), où (le 33700, service des opérateurs), et la suite (les questions du 33700, aux réponses prêtes).
 */
@Composable
fun ConfirmationSignalement33700(onConfirmer: () -> Unit, onAnnuler: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnuler,
        title = { Text(stringResource(R.string.report_33700_confirm_title)) },
        text = { Text(stringResource(R.string.report_33700_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirmer) {
                Text(stringResource(R.string.report_33700_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onAnnuler) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * 2026-12-01 — dans le fil du 33700, au-dessus du champ de saisie : les trois réponses que le robot du 33700 demande
 * l'une après l'autre. Toucher une réponse la place dans le champ ; l'utilisateur l'envoie lui-même, quand la question
 * arrive. Rien n'est envoyé d'office : l'ordre et le texte des questions ne sont publiés nulle part.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReponsesAu33700(
    reponses: Signalement33700.Reponses,
    onUtiliser: (String) -> Unit,
    onTerminer: () -> Unit,
) {
    val titre = stringResource(R.string.report_33700_answers_title)
    val termine = stringResource(R.string.report_33700_done)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        // La carte apparaît d'elle-même à l'ouverture du fil : TalkBack l'annonce.
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titre,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.report_33700_answers_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                // « Terminé » seul est ambigu hors de la carte : TalkBack lit « Réponses pour le 33700, Terminé ».
                TextButton(
                    onClick = onTerminer,
                    modifier = Modifier.semantics { contentDescription = "$titre, $termine" },
                ) { Text(termine) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = { onUtiliser(reponses.numero) },
                    label = { Text(stringResource(R.string.report_33700_answer_number, reponses.numero)) },
                )
                AssistChip(
                    onClick = { onUtiliser(reponses.date) },
                    label = { Text(stringResource(R.string.report_33700_answer_date, reponses.date)) },
                )
                AssistChip(
                    onClick = { onUtiliser(reponses.heure) },
                    label = { Text(stringResource(R.string.report_33700_answer_time, reponses.heure)) },
                )
            }
        }
    }
}
