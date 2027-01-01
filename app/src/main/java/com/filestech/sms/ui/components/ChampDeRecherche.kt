package com.filestech.sms.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.filestech.sms.R

/**
 * 2026-12-18 (courriel du 2026-12-17) — **un champ de recherche compact** : 48 dp de haut au lieu de 56, moins de
 * marge autour, des bords arrondis, et un indice court. Les 48 dp sont la taille minimale des icônes tactiles : le
 * champ ne descend pas en dessous, même avec un grand texte. Seule la version à état de l'`OutlinedTextField` règle
 * ses marges intérieures ; `heightIn` lève son minimum de 56 dp.
 *
 * 2027-01-01 (Santiago) — sorti de la liste des conversations pour servir aussi à « Nouveau message », qui avait gardé
 * le grand champ.
 *
 * @param etat le texte du champ. Il ne se relit jamais depuis un `StateFlow` : une valeur rendue une image plus tard
 *   réinsérait les lettres dans le désordre (v1.27.9).
 * @param onEffacer appelé après le bouton qui vide le champ, pour un appelant qui garde la recherche ailleurs.
 */
@Composable
internal fun ChampDeRecherche(
    etat: TextFieldState,
    indice: String,
    modifier: Modifier = Modifier,
    onEffacer: () -> Unit = {},
) {
    OutlinedTextField(
        state = etat,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).heightIn(min = 48.dp),
        placeholder = { Text(indice) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            BoutonEffacerLaRecherche(visible = etat.text.isNotEmpty()) {
                etat.clearText()
                onEffacer()
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun BoutonEffacerLaRecherche(visible: Boolean, onClear: () -> Unit) {
    if (!visible) return
    IconButton(onClick = onClear) {
        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
    }
}
