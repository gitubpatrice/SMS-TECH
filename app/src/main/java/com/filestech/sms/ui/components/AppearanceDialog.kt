package com.filestech.sms.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.filestech.sms.R
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.ui.theme.BrandBlue
import com.filestech.sms.ui.theme.BubbleColorPalette
import timber.log.Timber

/**
 * v1.11.0 — Sujet 5 apparence : dialog "Personnaliser l'apparence" pour
 * une conversation. Permet à l'utilisateur de :
 *  - choisir une couleur de bulle sortante parmi [BubbleColorPalette.OPTIONS]
 *    (palette WCAG-safe, pas de free picker pour garantir contraste blanc)
 *  - choisir un avatar custom via le `PickVisualMedia` système (galerie ou
 *    fichier image), persisté en `content://` URI via
 *    `takePersistableUriPermission`
 *  - réinitialiser (couleur = null + avatar = null) pour revenir au défaut
 *
 * **Politique d'URI persistante** : on demande `FLAG_GRANT_READ_URI_PERMISSION`
 * + `takePersistableUriPermission` lors du pick pour que l'URI reste lisible
 * après reboot device. Sinon Android révoque l'accès au prochain process
 * restart et l'avatar devient un `Icons.Outlined.BrokenImage` silencieux.
 *
 * **Limites acceptées** :
 *  - Si l'user déplace/supprime l'image source dans sa galerie, le rendu
 *    Coil échoue silencieusement → fallback au contact natif. Pas de copie
 *    en interne pour rester minimal et FLOSS-friendly (pas de FileProvider).
 *  - Pas de crop. L'image est rendue dans un cercle `CircleShape` avec
 *    `ContentScale.Crop` automatique par Coil.
 */
@Composable
fun AppearanceDialog(
    conversation: Conversation,
    /** 2027-01-02 — la couleur des réglages, montrée tant que la conversation n'a pas la sienne. `null` = le bleu. */
    defaultBubbleColorArgb: Int?,
    onDismiss: () -> Unit,
    onConfirm: (bubbleColorArgb: Int?, avatarUri: String?) -> Unit,
) {
    val ctx = LocalContext.current
    // 2027-01-02 — `null` = aucune couleur à elle : la conversation suit les réglages. Le bleu de l'application était
    // enregistré comme `null` ; avec une autre couleur dans les réglages, on n'aurait plus pu le choisir ici.
    val currentBubbleColorArgb = conversation.bubbleColorArgb?.let(BubbleColorPalette::actuelle)
    val currentAvatarUri = conversation.avatarUri
    var pickedColorArgb by remember(currentBubbleColorArgb) { mutableStateOf(currentBubbleColorArgb) }
    var pickedAvatarUri by remember(currentAvatarUri) {
        mutableStateOf(currentAvatarUri)
    }
    // v1.11.0 audit S6 — les accès durables pris ici et devenus inutiles sont rendus. 2027-01-02 — à la FERMETURE
    // seulement : rendu dès le choix, celui de l'avatar en place était perdu même après « Annuler », et l'image avec lui
    // au redémarrage. Celui de l'avatar remplacé est rendu après l'enregistrement : `ThreadViewModel.setAppearance`.
    val accesPrisIci = remember { mutableSetOf<String>() }
    val fermer: (avatarGarde: String?) -> Unit = { avatarGarde ->
        accesPrisIci.filter { it != avatarGarde }.forEach { uri ->
            runCatching {
                ctx.contentResolver.releasePersistableUriPermission(
                    uri.toUri(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
    }
    val annuler = {
        fermer(currentAvatarUri)
        onDismiss()
    }

    // Picker avatar : retourne Uri? (null si l'user annule).
    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            val newUriStr = uri.toString()
            // v1.11.0 audit SEC-V3 — persister la permission READ avant TOUT
            // changement d'état. Si le take échoue (provider révoqué entre
            // pick et take, PhotoPicker scope-restricted Android 14+), on
            // NE stocke PAS l'URI : sinon Room contient une URI invalide,
            // Coil échoue silencieusement, l'user croit avoir un avatar
            // configuré mais ne voit que le fallback. Mieux vaut signaler
            // l'échec en gardant l'ancien (ou null) que polluer la DB.
            // Un accès déjà détenu sert à une autre conversation : annuler ici ne doit pas le rendre.
            val dejaDetenu = ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            val takeResult = runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            if (takeResult.isFailure) {
                Timber.w(
                    takeResult.exceptionOrNull(),
                    "AppearanceDialog: takePersistableUriPermission failed for %s — keeping previous avatar",
                    uri,
                )
                return@rememberLauncherForActivityResult
            }
            if (!dejaDetenu) accesPrisIci += newUriStr
            pickedAvatarUri = newUriStr
        }
    }

    AlertDialog(
        onDismissRequest = annuler,
        title = { Text(stringResource(R.string.appearance_dialog_title)) },
        text = {
            // 2027-01-02 — défilable : sur un petit écran ou en grande police, les boutons de l'avatar étaient coupés.
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                // ─── Section couleur bulle ───
                Text(
                    text = stringResource(R.string.appearance_section_bubble_color),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                GrilleDeCouleurs(
                    selection = pickedColorArgb ?: defaultBubbleColorArgb ?: BubbleColorPalette.BRAND_BLUE.toArgb(),
                    onPick = { pickedColorArgb = it },
                )
                if (pickedColorArgb != null) {
                    TextButton(onClick = { pickedColorArgb = null }) {
                        Text(stringResource(R.string.appearance_reset_color))
                    }
                }
                Spacer(Modifier.height(20.dp))

                // ─── Section avatar ───
                Text(
                    text = stringResource(R.string.appearance_section_avatar),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 2027-01-02 — le même avatar que dans la liste : photo du contact, icône de groupe ou initiales.
                    // L'image que l'on choisit se voit même avec les avatars masqués.
                    CompositionLocalProvider(LocalPhotosDesAvatars provides true) {
                        Avatar(
                            label = conversation.title,
                            sizeDp = 56,
                            customUri = pickedAvatarUri,
                            isGroup = conversation.isGroup,
                            numero = conversation.numeroDuContact,
                        )
                    }
                    Spacer(Modifier.size(16.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                avatarPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.appearance_pick_avatar))
                        }
                        if (pickedAvatarUri != null) {
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { pickedAvatarUri = null }) {
                                Text(stringResource(R.string.appearance_reset_avatar))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    fermer(pickedAvatarUri)
                    onConfirm(pickedColorArgb, pickedAvatarUri)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandBlue,
                    contentColor = Color.White,
                ),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = annuler) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

