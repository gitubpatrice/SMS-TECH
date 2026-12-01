package com.filestech.sms.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.ui.theme.BrandWarning

/**
 * 2026-12-01 — l'avertissement « j'ai changé de numéro », sous un message reçu que
 * [com.filestech.sms.domain.smishing.NouveauNumero] désigne.
 *
 * **Orange, pas rouge** : c'est un conseil (vérifier par un appel au numéro habituel), pas le « Possiblement
 * frauduleux » de [SmishingBanner]. Un vrai proche qui change de numéro le déclenche aussi, et le conseil vaut pour lui.
 * Premier plan NOIR sur [BrandWarning] : le blanc n'y atteint que 3,79:1 (cf. sa documentation).
 *
 * Le toucher ouvre l'explication, avec « Signaler au 33700 » quand le message est signalable ([onSignaler33700]).
 */
@Composable
fun NouveauNumeroBanner(
    modifier: Modifier = Modifier,
    /** « Signaler au 33700 » dans l'explication ; `null` quand le SMS n'est pas signalable. */
    onSignaler33700: (() -> Unit)? = null,
) {
    var explicationOuverte by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .background(BrandWarning, shape = RoundedCornerShape(8.dp))
            .clickable(
                onClickLabel = stringResource(R.string.new_number_banner_open),
                role = Role.Button,
            ) { explicationOuverte = true }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.ContactPhone,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.new_number_banner_title),
                color = Color.Black,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = stringResource(R.string.new_number_banner_subtitle),
                color = Color.Black,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (explicationOuverte) {
        AlertDialog(
            onDismissRequest = { explicationOuverte = false },
            title = { Text(stringResource(R.string.new_number_dialog_title)) },
            text = {
                // Défilable, comme l'explication du bandeau d'arnaque : grande police, deux paragraphes.
                Text(
                    text = stringResource(R.string.new_number_dialog_body),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { explicationOuverte = false }) {
                    Text(stringResource(R.string.smishing_dialog_dismiss))
                }
            },
            dismissButton = onSignaler33700?.let { signaler ->
                {
                    TextButton(
                        onClick = {
                            explicationOuverte = false
                            signaler()
                        },
                    ) {
                        Text(stringResource(R.string.report_33700_action))
                    }
                }
            },
        )
    }
}
