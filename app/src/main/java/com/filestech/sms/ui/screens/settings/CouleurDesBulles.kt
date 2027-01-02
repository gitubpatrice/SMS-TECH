package com.filestech.sms.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.ui.components.GrilleDeCouleurs
import com.filestech.sms.ui.theme.BubbleColorPalette

/**
 * 2027-01-02 (demande d'un utilisateur) — la couleur des bulles envoyées, pour toute conversation qui n'a pas la sienne
 * (Réglages → Apparence). Le bleu de l'application est rendu comme `null` : un réglage laissé tel quel suivra ce bleu.
 */
@Composable
internal fun CouleurDesBullesDialog(current: Int?, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    val bleu = BubbleColorPalette.BRAND_BLUE.toArgb()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_bubble_color)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.settings_bubble_color_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(16.dp))
                GrilleDeCouleurs(selection = current ?: bleu, onPick = { argb -> onPick(argb.takeIf { it != bleu }) })
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Le nom de la couleur [argb] ; `null`, ou une couleur absente de la palette : celui du bleu de l'application. */
@Composable
internal fun nomDeLaCouleur(argb: Int?): String {
    val options = BubbleColorPalette.OPTIONS
    return stringResource((options.firstOrNull { it.color.toArgb() == argb } ?: options.first()).nameRes)
}
