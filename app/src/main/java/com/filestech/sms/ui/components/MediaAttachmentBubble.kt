package com.filestech.sms.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.filestech.sms.R
import com.filestech.sms.domain.model.Attachment
import com.filestech.sms.domain.model.Message
import com.filestech.sms.ui.theme.bubbleIncomingColor
import com.filestech.sms.ui.theme.fondDeBulleEnvoyee
import timber.log.Timber
import java.io.File

/**
 * v1.3.3 bug #2 — bulle dédiée aux pièces jointes **non-audio** (image / vidéo /
 * fichier). Le tap ouvre la PJ via [Intent.ACTION_VIEW] + FileProvider URI dans
 * l'app système associée au MIME type (lecteur vidéo, etc.). 2026-11-06 (issue #76) — une IMAGE
 * s'ouvre dans l'app ([VisionneuseImage]) : la Galerie de GrapheneOS restait noire.
 *
 * Architecture :
 *
 *   - **Image** : thumbnail rendu par Coil ([AsyncImage]) avec contentScale = Crop,
 *     max 240×320 dp pour cohérence avec [MessageBubble]. Tap → [VisionneuseImage].
 *   - **Vidéo** : icône play + nom de fichier (pas de preview frame extraite pour
 *     éviter la dépendance MediaMetadataRetriever — overkill pour v1.3.3). Tap →
 *     `ACTION_VIEW` ouvre le player système.
 *   - **Autre fichier** : icône doc + nom + taille. Tap → `ACTION_VIEW` (chooser).
 *
 * Sécurité : URI émise via [FileProvider.getUriForFile] avec
 * `FLAG_GRANT_READ_URI_PERMISSION` strict — l'app cible ne peut PAS lire d'autre
 * fichier que celui partagé. Cohérent avec l'audit F1 PDF Tech (allowed roots).
 *
 * Cohérence visuelle : reuse [outgoingBubbleColor] / [bubbleIncomingColor] et le
 * [BubbleMenuTrigger] (delete/reply/react) du pattern existant — l'utilisateur a
 * les mêmes actions que sur les bulles texte/audio.
 */
@Suppress("LongParameterList")
@Composable
fun MediaAttachmentBubble(
    message: Message,
    attachment: Attachment,
    /**
     * v1.28.3 (audit global, X-04 — mesuré sur le S9) — **les autres pièces jointes du même
     * message**, affichées sous la première. F16 avait appris au receveur à garder toutes les
     * parties d'un MMS ; l'écran, lui, continuait de n'en montrer qu'une — trois photos reçues,
     * trois fichiers écrits, une seule bulle. Le correctif de données n'avait pas son jumeau
     * d'affichage.
     */
    autres: List<Attachment> = emptyList(),
    /** 2026-11-06 (issue #76) — ouvrir une pièce jointe : fourni par l'écran, qui tient la visionneuse. */
    onOuvrirPieceJointe: (Attachment) -> Unit,
    showTimestamp: Boolean,
    onDelete: () -> Unit,
    onReply: () -> Unit,
    onReact: (() -> Unit)?,
    /**
     * v1.3.11 (F3) — copy the caption (`message.body`) to the clipboard. Caller passes
     * `null` when the message has no caption to avoid an inert "Copier" menu entry.
     */
    onCopy: (() -> Unit)? = null,
    /** v1.28.6 — sélection libre d'un extrait de la légende ; même disponibilité que [onCopy]. */
    onSelectText: (() -> Unit)? = null,
    /** v1.3.11 (F5) — forward the attachment (+ caption if any) to another conversation. */
    onForward: (() -> Unit)? = null,
    /** v1.26.1 (audit F2) — bascule « favori » ; l'état est lu sur [message]. */
    onToggleStar: (() -> Unit)? = null,
    /**
     * v1.3.11 (F4) — invoked when the user taps a phone number rendered inside the
     * caption block. Forwarded to [MessageTextWithLinks]; the host (`ThreadScreen`)
     * surfaces a [PhoneActionsDialog] in response.
     */
    onPhoneClick: (String) -> Unit = {},
    /** 2027-01-02 — le toucher d'une adresse postale, cf. `MessageTextWithLinks` ; `null` : elle reste du texte. */
    onAddressClick: ((String) -> Unit)? = null,
    /**
     * 2026-12-01 — le toucher d'un lien de la légende, cf. `MessageTextWithLinks` ; `null` : il s'ouvre aussitôt. Sans
     * valeur par défaut : chaque appelant décide (garde-fou au toucher d'un lien).
     */
    onUrlClick: ((String) -> Unit)?,
    onRemoveReaction: () -> Unit,
    repliedToPreview: com.filestech.sms.ui.components.ReplyQuotePreview? = null,
    /** v1.3.3 #7 — étiquette d'expéditeur ; voir [MessageBubble] pour la sémantique. */
    senderLabel: String? = null,
    /**
     * 2026-11-12 (issue #87) — l'heure et l'état à la demande, par le menu ⋮ seul : le toucher ouvre la pièce.
     * 2026-12-23 — sur une photo en échec, la relance, par le menu et par la ligne d'état (cf. `actionDUneBulleAPiece`).
     */
    actionHeure: ActionHeure? = null,
    /** 2026-11-30 — ouvrir dans une autre application, partager, enregistrer ([attachment] et [autres]). */
    actionsPieceJointe: ActionsPieceJointe? = null,
    /** 2027-01-02 — la couleur choisie pour les bulles envoyées, cf. [fondDeBulleEnvoyee]. */
    customBubbleColorArgb: Int? = null,
) {
    val isOut = message.isOutgoing
    val cs = MaterialTheme.colorScheme
    // Outgoing : la couleur choisie, sinon primary ; Incoming : slate-blue d'app (cohérent
    // avec MessageBubble / AudioMessageBubble).
    val bgColor = if (isOut) fondDeBulleEnvoyee(customBubbleColorArgb) else bubbleIncomingColor(cs)
    val textColor = if (isOut) androidx.compose.ui.graphics.Color.White else cs.onSurface
    val shape = RoundedCornerShape(18.dp)

    // X-04 — une seule fonction d'ouverture, paramétrée par la pièce jointe touchée. 2026-11-06 (issue #76) —
    // fournie par l'écran : une photo dans sa visionneuse, le reste dans l'app du système.
    val ouvrir: (Attachment) -> Unit = onOuvrirPieceJointe

    Row(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .heightIn(min = 32.dp),
        horizontalArrangement = if (isOut) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isOut) {
            BubbleMenuTrigger(
                onCopy = onCopy,
                onSelectText = onSelectText,
                onForward = onForward,
                onReply = onReply,
                onReact = onReact,
                starred = message.starred,
                onToggleStar = onToggleStar,
                actionHeure = actionHeure,
                actionsPieceJointe = actionsPieceJointe,
                onDelete = onDelete,
            )
        }
        Column(
            horizontalAlignment = if (isOut) Alignment.End else Alignment.Start,
        ) {
            if (repliedToPreview != null) {
                ReplyQuoteCard(
                    preview = repliedToPreview,
                    isOutgoingHost = isOut,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            if (!senderLabel.isNullOrBlank()) {
                Text(
                    text = senderLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurface,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    modifier = Modifier.padding(
                        start = if (isOut) 0.dp else 4.dp,
                        end = if (isOut) 4.dp else 0.dp,
                        bottom = 2.dp,
                    ),
                )
            }
            BubbleReactionOverlay(
                reactionEmoji = message.combinedReactions,
                isOutgoing = isOut,
                onRemoveReaction = onRemoveReaction.takeIf { message.myReaction != null },
            ) {
                MediaPreview(attachment, shape, bgColor, textColor) { ouvrir(attachment) }
            }
            // X-04 — les pièces jointes suivantes, empilées sous la première, chacune avec son
            // propre tap-to-view. La réaction et la légende restent celles du message.
            autres.forEach { autre ->
                Spacer(Modifier.size(4.dp))
                MediaPreview(autre, shape, bgColor, textColor) { ouvrir(autre) }
            }
            // v1.3.10 — caption text affiché EN DESSOUS de l'image / icône quand
            // l'utilisateur a saisi du texte avant d'envoyer un MMS image / vidéo /
            // fichier. Avant ce fix, MediaAttachmentBubble ignorait silencieusement
            // `message.body` au rendu — le texte était bien envoyé dans le PDU MMS
            // (donc visible côté destinataire) mais invisible localement, ce qui
            // donnait l'impression à l'utilisateur que son texte avait disparu.
            // Pattern WhatsApp / Google Messages : image en haut + caption en bas
            // dans la même bulle, mêmes couleurs (cohérence visuelle).
            if (message.body.isNotBlank()) {
                Spacer(Modifier.size(4.dp))
                // v1.3.11 (F4) — linkify the caption so phone numbers + URLs inside an
                // image / file / video caption are tappable just like in a plain SMS body.
                MessageTextWithLinks(
                    text = message.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                    onPhoneClick = onPhoneClick,
                    onAddressClick = onAddressClick,
                    onUrlClick = onUrlClick,
                    modifier = Modifier
                        .widthIn(max = 240.dp)
                        .clip(shape)
                        .background(bgColor)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        if (!isOut) {
            BubbleMenuTrigger(
                onCopy = onCopy,
                onSelectText = onSelectText,
                onForward = onForward,
                onReply = onReply,
                onReact = onReact,
                starred = message.starred,
                onToggleStar = onToggleStar,
                actionHeure = actionHeure,
                actionsPieceJointe = actionsPieceJointe,
                onDelete = onDelete,
            )
        }
    }
    // 2026-10-29 (issue #53) — une photo n'affichait AUCUN statut : `showTimestamp` était reçu et
    // jamais lu, et un envoi en échec ne se distinguait pas d'un envoi parti. Mêmes marges que la
    // bulle texte.
    MessageStatusLine(
        message = message,
        isOut = isOut,
        showTimestamp = showTimestamp,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
        // 2026-12-23 — sur un échec, l'écran y met la relance (cf. `actionDUneBulleAPiece`).
        relance = actionHeure,
    )
}

/** Une pièce jointe, selon son type : vignette, icône vidéo ou icône de fichier. */
@Composable
private fun MediaPreview(
    attachment: Attachment,
    shape: androidx.compose.ui.graphics.Shape,
    bgColor: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    when {
        attachment.isImage -> ImagePreview(
            attachment = attachment,
            shape = shape,
            bgColor = bgColor,
            onClick = onClick,
        )
        attachment.mimeType.startsWith("video/", ignoreCase = true) ->
            IconAttachment(
                attachment = attachment,
                icon = Icons.Outlined.PlayCircleOutline,
                iconLabelRes = R.string.attachment_video_label,
                shape = shape,
                bgColor = bgColor,
                textColor = textColor,
                onClick = onClick,
            )
        else -> IconAttachment(
            attachment = attachment,
            icon = if (attachment.mimeType.startsWith("text/")) Icons.Outlined.Description else Icons.Outlined.AttachFile,
            iconLabelRes = R.string.attachment_file_label,
            shape = shape,
            bgColor = bgColor,
            textColor = textColor,
            onClick = onClick,
        )
    }
}

/** Thumbnail image via Coil. Tap = la visionneuse de l'écran ([VisionneuseImage]). */
@Composable
private fun ImagePreview(
    attachment: Attachment,
    shape: androidx.compose.ui.graphics.Shape,
    bgColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .widthIn(min = 80.dp, max = 240.dp)
            .heightIn(min = 80.dp, max = 320.dp)
            .clip(shape)
            .border(width = 1.dp, color = bgColor, shape = shape)
            .clickable(onClick = onClick),
    ) {
        // v1.3.10 (P5) — Coil `.size(px)` cap so multi-megapixel incoming MMS images (2048×1536
        // iPhone shots are routine) are downsampled at decode time instead of decoding the full
        // bitmap and scaling on the GPU. Without the cap, a thread with 10 photo MMS easily
        // allocates 120 MiB of Bitmap on the Java heap → OOM on Android Go (Redmi 9A, 2 GiB RAM).
        // 480 px ≈ 240 dp × 2 density factor (xxhdpi) — sharp on every device, ~230 KiB per image.
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(attachment.modeleImage())
                .size(THUMBNAIL_PX)
                .crossfade(true)
                .build(),
            contentDescription = attachment.fileName ?: stringResource(R.string.attachment_image_label),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 240.dp, height = 240.dp),
            // F-11 — les MMS importés du système stockent `content://mms/part/N` sans copie
            // locale (contrairement aux MMS temps réel copiés dans filesDir). Si le provider
            // Telephony est purgé (réinstallation, changement temporaire d'app SMS par défaut,
            // suppression cross-app), l'URI devient invalide → Coil échoue. On rend alors un
            // tile neutre (au lieu d'un trou blanc) et on logue pour diagnostic.
            error = ColorPainter(bgColor),
            fallback = ColorPainter(bgColor),
            onError = {
                Timber.w("MMS thumbnail load failed for attachment %d", attachment.id)
            },
        )
    }
}

/**
 * v1.3.3 Z1 — ce que Coil doit charger. Il accepte File OU Uri ; on évite File("content://...") qui
 * échoue en silence à l'affichage.
 */
internal fun Attachment.modeleImage(): Any =
    if (localUri.startsWith("content://")) localUri.toUri() else File(localUri)

/**
 * Ouvre une pièce jointe dans l'application du système associée à son type.
 *
 * v1.3.3 Z1 audit fix — `localUri` peut être :
 *   (1) un absolute file path (cache MMS, voice_mms, vault decrypt — fichiers app)
 *   (2) une `content://mms/part/N` URI (MMS importés du système Android via
 *       TelephonyReader → ConversationMirror.bulkImportMmsFromTelephony)
 * L'ancien code wrappait aveuglément `File(localUri)` → FileProvider throw sur (2)
 * = aucun MMS image historique ne pouvait s'ouvrir. On détecte le scheme avant.
 *
 * 2026-11-30 — rend `true` si une application a été proposée, `false` si le fichier n'existe plus : le geste
 * « Ouvrir avec » du menu ⋮ ([SortieDesPiecesJointes]) le dit alors à l'utilisateur.
 */
internal fun ouvrirPieceJointe(context: android.content.Context, cible: Attachment): Boolean {
    val targetUri = cible.toShareableUri(context)
    if (targetUri == null) {
        Timber.w("ouvrirPieceJointe: cannot resolve URI for %s", cible.localUri)
        return false
    }
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(targetUri, cible.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, cible.fileName ?: ""))
    }.onFailure { Timber.w(it, "Failed to open attachment %d", cible.id) }.isSuccess
}

/**
 * v1.3.3 Z1 — résout `localUri` en une [Uri] partageable via Intent. Pour les paths
 * `content://...` (MMS importés du système), on retourne l'URI tel quel ; pour les
 * fichiers locaux app (cache / files), on encapsule dans FileProvider pour ne pas
 * exposer un `file://` direct (Android 7+ refuse).
 *
 * Retourne `null` si le fichier n'existe pas (cas path stale après nettoyage cache).
 *
 * 2026-11-30 — partagée avec « Partager » et « Enregistrer » ([SortieDesPiecesJointes]) ; le contrôle du chemin
 * est passé dans [fichierDeLApplication], sans changement. Une adresse `content://` n'est rendue que si c'est une
 * partie de MMS (`content://mms/part/…`), la seule que l'application écrive (`ConversationMirror`) : une autre,
 * quelle que soit son origine, ne sortirait pas par ce chemin (relecture externe du 2026-11-30).
 */
internal fun com.filestech.sms.domain.model.Attachment.toShareableUri(
    context: android.content.Context,
): Uri? = when {
    localUri.isBlank() -> null
    localUri.startsWith("content://") -> localUri.toUri().takeIf(::estUnePartieDeMms)
    else -> fichierDeLApplication(context, localUri)?.let { fichier ->
        runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fichier)
        }.getOrNull()
    }
}

/** `content://mms/part/<n>` : une partie du stockage des MMS d'Android. */
private fun estUnePartieDeMms(uri: Uri): Boolean =
    uri.authority == "mms" && uri.pathSegments.size == 2 && uri.pathSegments[0] == "part"

/**
 * v1.6.1 (audit SEC-09) — canonicalFile + whitelist filesDir/cacheDir defense-in-depth.
 * FileProvider.getUriForFile() throw IllegalArgumentException si le path est hors des
 * répertoires déclarés dans file_provider_paths.xml — c'est la protection effective —
 * mais le whitelist explicite ici garantit qu'un `localUri` traversant (`../` injecté
 * via PDU MMS corrompu ou migration DB) est rejeté AVANT même de toucher FileProvider.
 */
private fun fichierDeLApplication(context: android.content.Context, chemin: String): File? {
    val canonicalFile = runCatching { File(chemin).canonicalFile }.getOrNull()
    if (canonicalFile == null || !canonicalFile.exists()) {
        Timber.w("Attachment.toShareableUri: file not found or unresolvable")
        return null
    }
    val allowedPrefixes = listOf(
        runCatching { context.filesDir.canonicalPath }.getOrNull(),
        runCatching { context.cacheDir.canonicalPath }.getOrNull(),
    ).filterNotNull()
    val absolutePath = canonicalFile.absolutePath
    if (allowedPrefixes.none { absolutePath.startsWith(it + File.separator) || absolutePath == it }) {
        Timber.w("Attachment.toShareableUri: path outside app sandbox, refusing")
        return null
    }
    return canonicalFile
}

/** Icône + nom + taille pour vidéo / fichier. Tap = ACTION_VIEW. */
@Composable
private fun IconAttachment(
    attachment: Attachment,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconLabelRes: Int,
    shape: androidx.compose.ui.graphics.Shape,
    bgColor: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    // v1.3.10 — fill the bubble for BOTH directions. Before, outgoing got only a 1.5 dp
    // border around a transparent interior; that pattern relied on the body placeholder text
    // ("📎 filename.pdf") underneath to fill the visual space. With the v1.3.10 body /
    // previewLabel decoupling, outgoing files without a user caption have body = "" → the
    // bordered shell looks like a hollow white blob. Aligning with [MessageBubble] +
    // [AudioMessageBubble] (always filled with the brand-primary background, text in
    // onPrimary) restores visual coherence across all outgoing bubble types.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .widthIn(min = 160.dp, max = 280.dp)
            .clip(shape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(imageVector = icon, contentDescription = stringResource(iconLabelRes), tint = textColor)
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = attachment.fileName ?: stringResource(iconLabelRes),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (attachment.sizeBytes > 0) {
                // v1.28.12 — la taille passe par le formateur de la PLATEFORME, qui lit la
                // configuration du contexte : il écrit donc l'unité dans la langue de
                // l'application, et le séparateur décimal avec.
                //
                // ⚠️ Elle était écrite à la main, en français : « 1,2 Mo » s'affichait sous
                // CHAQUE pièce jointe, y compris pour un lecteur allemand, italien, espagnol
                // ou anglais. Aucun contrôle ne pouvait le voir — ce texte n'était pas dans
                // `strings.xml`, et c'est exactement le motif des SMS de sécurité partis en
                // français à tout le monde. Relevé par deux audits indépendants le
                // 2026-09-17, chacun de son côté.
                Text(
                    text = android.text.format.Formatter.formatShortFileSize(
                        LocalContext.current,
                        attachment.sizeBytes,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.7f),
                )
            }
        }
    }
}

/**
 * Coil downsample target for MMS image previews. 480 px ≈ 240 dp × 2× density factor (xxhdpi),
 * which is the actual upper bound used by [ImagePreview]'s 240 dp thumbnail box. Capping the
 * decode here keeps a 12 MiB photo at ~230 KiB of bitmap memory — critical on Android Go.
 */
private const val THUMBNAIL_PX: Int = 480
