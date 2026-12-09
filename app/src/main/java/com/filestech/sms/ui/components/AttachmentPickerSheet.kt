package com.filestech.sms.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import timber.log.Timber

/**
 * Compose-side picker for "compose with an attachment" (#2). Hosted by the thread's composer:
 * tapping the paperclip opens this modal sheet, picking an option launches the appropriate
 * system contract (photo, video, file, contact), the contract emits a [Uri] that is forwarded
 * to the parent via [onAttachmentPicked].
 *
 * Each tile is wired to its **own** [rememberLauncherForActivityResult] so the contracts are
 * registered at composition time — required by the new ActivityResultRegistry API. Cancelling
 * a system picker dismisses gracefully (null uri ignored).
 *
 * UX choices:
 *  - 4 round tiles in a single row, evenly spaced. Each tile is large enough (56 dp icon target)
 *    to meet WCAG 2.5.5 (44×44 dp minimum).
 *  - The sheet auto-dismisses after a successful pick to avoid double-taps that would launch
 *    two contracts back-to-back.
 *  - Subtitle "Envoyé comme MMS" sets honest expectations — the user knows their carrier will
 *    charge MMS rates if they don't have an unlimited bundle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPickerSheet(
    onDismiss: () -> Unit,
    onAttachmentPicked: (uri: Uri, kind: AttachmentKind) -> Unit,
    /** 2026-12-09 — le fichier où l'appareil photo écrira, cf. `ThreadViewModel.preparerPriseDeVue`. */
    onPreparerPriseDeVue: () -> Uri?,
    onPriseDeVueTerminee: (reussie: Boolean) -> Unit,
    onAppareilPhotoIntrouvable: () -> Unit,
) {
    val sheetState = rememberFeuilleDepliee()

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onAttachmentPicked(uri, AttachmentKind.PHOTO)
        onDismiss()
    }
    // 2026-12-09 (1.34.0) — l'application appareil photo prend la photo et l'écrit dans le fichier qu'on lui confie ;
    // SMS Tech ne déclare pas la permission CAMERA (Android exigerait sinon qu'elle soit accordée pour ce geste).
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { reussie ->
        onPriseDeVueTerminee(reussie)
        onDismiss()
    }
    val videoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onAttachmentPicked(uri, AttachmentKind.VIDEO)
        onDismiss()
    }
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onAttachmentPicked(uri, AttachmentKind.FILE)
        onDismiss()
    }
    val contactLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickContact(),
    ) { uri ->
        if (uri != null) onAttachmentPicked(uri, AttachmentKind.CONTACT)
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.attach_sheet_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.attach_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 16.dp),
            )
            // 2026-12-09 — cinq tuiles de même largeur : à leur largeur minimale (64 dp), elles débordaient d'un écran
            // de 360 dp. Le libellé passe sur deux lignes plutôt que de pousser la dernière tuile hors de l'écran.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                AttachmentTile(
                    icon = Icons.Outlined.Image,
                    label = stringResource(R.string.attach_photo),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        photoLauncher.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    },
                )
                AttachmentTile(
                    icon = Icons.Outlined.PhotoCamera,
                    label = stringResource(R.string.attach_camera),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        // `null` : le fichier n'a pas pu être préparé, et le ViewModel l'a déjà dit.
                        val uri = onPreparerPriseDeVue()
                        if (uri != null) {
                            try {
                                cameraLauncher.launch(uri)
                            } catch (e: ActivityNotFoundException) {
                                Timber.w(e, "no camera app")
                                onAppareilPhotoIntrouvable()
                            }
                        }
                    },
                )
                AttachmentTile(
                    icon = Icons.Outlined.Videocam,
                    label = stringResource(R.string.attach_video),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        videoLauncher.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.VideoOnly,
                            ),
                        )
                    },
                )
                AttachmentTile(
                    icon = Icons.Outlined.Description,
                    label = stringResource(R.string.attach_file),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        // v1.3.10 — accepter N'IMPORTE QUEL fichier au niveau du file picker
                        // système. Le cap de taille MMS (280 KB pratique chez les MMSCs FR)
                        // filtrera de toute façon les fichiers trop gros à l'envoi, et le MIME
                        // réel sera détecté + transmis par `MmsBuilder` au moment de la
                        // construction du PDU. Élargir le picker à `*/*` débloque tous les
                        // formats bureautiques (.docx, .xlsx, .pptx, .odt, .ods, .odp, .pdf,
                        // .zip, .epub, .json, .csv, .xml…) que les utilisateurs s'attendent
                        // à pouvoir joindre, sans avoir à maintenir une whitelist exhaustive
                        // qui dévie inévitablement avec les nouveaux formats.
                        fileLauncher.launch(arrayOf("*/*"))
                    },
                )
                AttachmentTile(
                    icon = Icons.Outlined.PersonOutline,
                    label = stringResource(R.string.attach_contact),
                    modifier = Modifier.weight(1f),
                    onClick = { contactLauncher.launch(null) },
                )
            }
        }
    }
}

/**
 * High-level taxonomy reported back to the parent. The parent maps this to the concrete
 * [com.filestech.sms.domain.mms.MmsAttachment.Kind] at send time — keeping the UI
 * layer independent of the MMS PDU types.
 *
 * 2026-12-09 — [CAMERA] : une photo que l'appareil photo vient de prendre, traitée comme [PHOTO] ; son fichier est
 * supprimé une fois copié.
 */
enum class AttachmentKind { PHOTO, CAMERA, VIDEO, FILE, CONTACT }

@Composable
private fun AttachmentTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // v1.2.3 audit U8: hit area widened to ≥64 dp so the touch target meets WCAG 2.5.5 even
    // for the "Contact" tile (~60 dp wide label). Semantics expose the role + the label so
    // TalkBack announces "Photo, bouton" instead of just "Photo".
    // 2026-12-09 — la largeur vient du parent (cinq parts égales, 65 dp sur un écran de 360 dp, marges de la feuille
    // ramenées à 16 dp) : la cible reste au-dessus des 44 dp de WCAG 2.5.5, et avec 4 dp de marge latérale le disque
    // de 56 dp reste entier.
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .clickable(
                onClickLabel = label,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    onClick()
                },
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            color = cs.onSurface,
        )
    }
}
