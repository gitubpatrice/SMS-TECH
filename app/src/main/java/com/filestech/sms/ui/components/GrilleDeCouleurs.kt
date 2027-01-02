package com.filestech.sms.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filestech.sms.ui.theme.BubbleColorPalette

/**
 * Les couleurs de bulle au choix, en pastilles, celle de [selection] cochée. Sortie de [AppearanceDialog] le 2027-01-02 :
 * la couleur par défaut des réglages se choisit dans la même grille que celle d'une conversation.
 *
 * v1.11.0 audit U3 — `FlowRow` : sur un petit écran (320 dp), les pastilles débordaient de la fenêtre.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrilleDeCouleurs(selection: Int, onPick: (Int) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BubbleColorPalette.OPTIONS.forEach { option ->
            val argb = option.color.toArgb()
            ColorChip(
                color = option.color,
                selected = argb == selection,
                contentName = stringResource(option.nameRes),
                onClick = { onPick(argb) },
            )
        }
    }
}

@Composable
private fun ColorChip(
    color: Color,
    selected: Boolean,
    contentName: String,
    onClick: () -> Unit,
) {
    val borderColor = MaterialTheme.colorScheme.onSurface
    // v1.11.0 audit U1 — a11y TalkBack : un Box cliquable sans nom n'est pas
    // accessible aux malvoyants. On pose un contentDescription explicite +
    // role + selected pour que TalkBack annonce "Bleu marque, sélectionnée"
    // au lieu de "non étiqueté".
    val selectedSuffix = if (selected) {
        " " + stringResource(com.filestech.sms.R.string.appearance_color_selected)
    } else {
        ""
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .semantics {
                contentDescription = contentName + selectedSuffix
                this.selected = selected
                role = Role.RadioButton
            }
            .background(color, CircleShape)
            .then(
                if (selected) {
                    Modifier.border(width = 2.dp, color = borderColor, shape = CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
