package com.filestech.sms.ui.screens.thread

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.filestech.sms.R
import timber.log.Timber

/**
 * La fenêtre « Sonnerie » du menu ⋮ : elle dit ce qui va se passer AVANT d'ouvrir la page d'Android, où l'utilisateur
 * quitte l'application. [onMessage] reçoit un texte à montrer en bas de l'écran, et s'il s'agit d'un échec.
 */
@Composable
internal fun SonnerieDeLaConversation(
    onDismiss: () -> Unit,
    onMessage: (texte: Int, echec: Boolean) -> Unit,
    viewModel: SonnerieViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    // Lu à chaque ouverture : gardé par le ViewModel, qui vit autant que le fil, il montrerait un instant l'état d'avant.
    val aUneSonnerie by produceState<Boolean?>(initialValue = null, viewModel) { value = viewModel.aUneSonnerie() }
    aUneSonnerie?.let { propre ->
        FenetreSonnerie(
            propre = propre,
            onChoisir = {
                viewModel.choisir { canal ->
                    if (canal == null || !context.ouvrirLeCanal(canal)) onMessage(R.string.thread_sound_failed, true)
                    onDismiss()
                }
            },
            onRetirer = {
                viewModel.retirer { fait ->
                    val texte = if (fait) R.string.thread_sound_reset_done else R.string.thread_sound_failed
                    onMessage(texte, !fait)
                    onDismiss()
                }
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun FenetreSonnerie(
    propre: Boolean,
    onChoisir: () -> Unit,
    onRetirer: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.thread_sound_title)) },
        text = {
            val corps = if (propre) R.string.thread_sound_body_own else R.string.thread_sound_body_default
            Text(
                text = stringResource(corps),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onChoisir) { Text(stringResource(R.string.thread_sound_choose)) }
                if (propre) {
                    TextButton(onClick = onRetirer) { Text(stringResource(R.string.thread_sound_reset)) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** La page d'Android où se choisit le son de [canal] ; `false` si le téléphone n'en a pas. */
private fun Context.ouvrirLeCanal(canal: String): Boolean = try {
    startActivity(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, canal),
    )
    true
} catch (e: ActivityNotFoundException) {
    Timber.w(e, "Reglages du canal introuvables")
    false
}
