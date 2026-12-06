package com.filestech.sms.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.domain.settings.ReponsesRapides
import com.filestech.sms.system.settings.phrasesDeReponse

/**
 * 2026-12-06 — **les réponses rapides**, dans Réglages → Envoi : la liste, une croix par phrase, un champ pour en
 * ajouter une, et « Rétablir » pour revenir aux phrases de l'application.
 *
 * [onEnregistrer] reçoit `null` tant que l'utilisateur garde les phrases de l'application (elles suivent alors la
 * langue de l'application), sinon sa liste rangée par [ReponsesRapides.normaliser]. Une phrase tapée mais pas encore
 * ajoutée est ajoutée à l'enregistrement : c'est ce que l'utilisateur attend en touchant « Enregistrer ».
 */
@Composable
internal fun ReponsesRapidesDialog(
    actuelles: List<String>?,
    onEnregistrer: (List<String>?) -> Unit,
    onFermer: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val parDefaut = remember(context) { phrasesDeReponse(context, null) }
    var phrases by remember { mutableStateOf(actuelles ?: parDefaut) }
    var cellesDeLApplication by remember { mutableStateOf(actuelles == null) }
    var nouvelle by remember { mutableStateOf("") }
    val ajouter = {
        ReponsesRapides.nettoyer(nouvelle)?.let { p ->
            if (p !in phrases) {
                phrases = phrases + p
                cellesDeLApplication = false
            }
        }
        nouvelle = ""
    }
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(stringResource(R.string.settings_quick_replies)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (phrases.isEmpty()) {
                    Text(
                        stringResource(R.string.quick_replies_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                phrases.forEach { phrase ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(phrase, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                phrases = phrases - phrase
                                cellesDeLApplication = false
                            },
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                }
                if (phrases.size < ReponsesRapides.MAX_PHRASES) {
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(
                        value = nouvelle,
                        onValueChange = { if (it.length <= ReponsesRapides.MAX_LONGUEUR) nouvelle = it },
                        placeholder = { Text(stringResource(R.string.quick_replies_new_hint)) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = ajouter, enabled = nouvelle.isNotBlank()) {
                                Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.action_add))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!cellesDeLApplication) {
                    TextButton(
                        onClick = {
                            phrases = parDefaut
                            cellesDeLApplication = true
                            nouvelle = ""
                        },
                    ) { Text(stringResource(R.string.quick_replies_reset)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (nouvelle.isNotBlank()) ajouter()
                    onEnregistrer(if (cellesDeLApplication) null else ReponsesRapides.normaliser(phrases))
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onFermer) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
