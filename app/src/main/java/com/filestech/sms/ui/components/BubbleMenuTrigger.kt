package com.filestech.sms.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.ui.theme.starColor

/**
 * Accessible fallback for the long-press "delete" gesture on chat bubbles. Some users do not
 * discover the long-press (or the gesture is captured by other interactions on the bubble —
 * tap-to-retry on FAILED messages, slider on audio bubbles), so every bubble exposes a small
 * three-dot trigger that opens a one-item menu. The menu reuses the same delete pipeline as
 * the long-press (`onDelete()` → `pendingDelete = msg` in `ThreadScreen`), so the destructive
 * confirmation dialog still runs.
 *
 * Visually low-key by design: 32 dp icon button + 0.55 alpha tint so it does not compete with
 * the bubble content. Sits in the row gutter opposite the speaker side, where the layout was
 * already reserving 40 dp of breathing room.
 */
/**
 * Overflow menu attached to a chat bubble — surfaces Reply / Translate / **Delete** (in that
 * order, with Delete rendered in red at the bottom of the list as the destructive action).
 *
 * Reply and Translate are optional (a row with neither, e.g. a system status message, still
 * renders the menu just for the Delete action).
 */
@Composable
fun BubbleMenuTrigger(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onReply: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null,
    onReact: (() -> Unit)? = null,
    /**
     * v1.3.11 (F3) — copy the bubble's text payload to the system clipboard. Caller passes
     * `null` for bubbles where copy makes no sense (audio MMS, attachment without caption).
     */
    onCopy: (() -> Unit)? = null,
    /**
     * v1.28.6 — ouvre la sélection libre d'un extrait ([MessageTextSelectionDialog]). Même
     * disponibilité que [onCopy] : `null` sans corps de texte.
     */
    onSelectText: (() -> Unit)? = null,
    /**
     * v1.3.11 (F5) — forward the message to another conversation or new recipient. Caller
     * passes `null` for bubbles where forwarding is not yet supported.
     */
    onForward: (() -> Unit)? = null,
    /**
     * v1.26.1 (audit F2) — bascule « favori ». `starred` porte l'état courant pour choisir le
     * libellé. `null` désactive l'entrée (mode leurre).
     */
    starred: Boolean = false,
    onToggleStar: (() -> Unit)? = null,
    /** 2026-11-12 (issue #87) — afficher ou masquer l'heure et l'état ; `null` quand ils s'affichent d'office. */
    actionHeure: ActionHeure? = null,
    /**
     * 2026-11-30 — ouvrir, partager ou enregistrer la pièce jointe ([SortieDesPiecesJointes]) ; `null` pour une
     * bulle sans pièce jointe.
     */
    actionsPieceJointe: ActionsPieceJointe? = null,
    /**
     * 2026-12-01 — signaler le SMS au 33700 (`Signalement33700`) ; `null` quand il n'est pas signalable (SIM non
     * française, message envoyé, Coffre, session leurre…).
     */
    onSignaler33700: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier = modifier) {
        // v1.2.3 audit U5: 40 dp touch target (WCAG 2.5.5) and 0.75 alpha tint
        // (previously 0.55 ≈ 2.3:1 — failed WCAG 3:1 for icons). The trigger sits in the row
        // gutter beside the bubble, so it renders against `surface`, not the bubble fill.
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.action_message_actions),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            // v1.3.11 (F3) — Copy ranked first because it's the most-requested action
            // (clipboard fed by long-press is the iMessage / Google Messages convention).
            if (onCopy != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_copy)) },
                    onClick = {
                        expanded = false
                        onCopy()
                    },
                )
            }
            // v1.28.6 — « Sélectionner le texte » juste sous Copier : même intention, la
            // partie au lieu du tout. Aussi joignable par appui long sur la bulle, qui ne copie
            // plus le message entier (doublon de Copier).
            if (onSelectText != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.SelectAll,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_select_text)) },
                    onClick = {
                        expanded = false
                        onSelectText()
                    },
                )
            }
            // v1.3.11 (F5) — Forward right under Copy: same "I want to do something with
            // this content" intent group, before per-message actions (Reply / React).
            if (onForward != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_forward)) },
                    onClick = {
                        expanded = false
                        onForward()
                    },
                )
            }
            // 2026-11-30 — la pièce jointe hors de SMS Tech, dans le même groupe que Transférer : faire quelque
            // chose de ce contenu, avant les actions propres au message.
            if (actionsPieceJointe != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(imageVector = Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                    },
                    text = { Text(stringResource(R.string.image_viewer_open_with)) },
                    onClick = {
                        expanded = false
                        actionsPieceJointe.onOuvrirAvec()
                    },
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.Share, contentDescription = null)
                    },
                    text = { Text(stringResource(R.string.action_share)) },
                    onClick = {
                        expanded = false
                        actionsPieceJointe.onPartager()
                    },
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.Download, contentDescription = null)
                    },
                    text = { Text(stringResource(R.string.action_save)) },
                    onClick = {
                        expanded = false
                        actionsPieceJointe.onEnregistrer()
                    },
                )
            }
            if (onReply != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Reply,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_reply)) },
                    onClick = {
                        expanded = false
                        onReply()
                    },
                )
            }
            if (onTranslate != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Translate,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_translate)) },
                    onClick = {
                        expanded = false
                        onTranslate()
                    },
                )
            }
            // v1.3.0 — entrée "Réagir" : ouvre le picker emoji côté ThreadScreen. Placée
            // avant Delete pour respecter le pattern "destructive en dernier".
            if (onReact != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.EmojiEmotions,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.action_react)) },
                    onClick = {
                        expanded = false
                        onReact()
                    },
                )
            }
            // 2026-11-12 (issue #87) — l'heure et l'état d'un message que la ligne ne montre pas d'office. Seul
            // chemin pour une photo ou un message vocal, dont le toucher ouvre la visionneuse ou lance la lecture.
            if (actionHeure != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(actionHeure.libelle)) },
                    onClick = {
                        expanded = false
                        actionHeure.basculer()
                    },
                )
            }
            // v1.26.1 (audit F2) — « Favori ». `MessageDao.setStarred` existait avec ZÉRO
            // appelant, alors que trois chaînes promettaient à l'utilisateur que « les messages
            // favoris ne sont jamais supprimés » et que la purge automatique s'appuie réellement
            // sur le drapeau (`DELETE … AND starred = 0`). La promesse ne protégeait donc rien :
            // aucun message ne POUVAIT être mis en favori. Placé juste avant la suppression,
            // parce que c'est précisément ce dont il protège.
            if (onToggleStar != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = if (starred) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                            contentDescription = null,
                            // v1.27.0 — l'étoile PLEINE porte l'or ; la creuse garde la couleur
                            // d'icône du menu. Teinter les deux ferait de l'or une décoration au
                            // lieu d'un état, et l'utilisateur ne lirait plus la différence.
                            tint = if (starred) {
                                starColor(MaterialTheme.colorScheme)
                            } else {
                                LocalContentColor.current
                            },
                        )
                    },
                    text = {
                        Text(
                            stringResource(
                                if (starred) R.string.action_unstar else R.string.action_star,
                            ),
                        )
                    },
                    onClick = {
                        expanded = false
                        onToggleStar()
                    },
                )
            }
            // 2026-12-01 — juste au-dessus de Supprimer : signaler, puis supprimer, comme le conseille le 33700.
            if (onSignaler33700 != null) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Report,
                            contentDescription = null,
                        )
                    },
                    text = { Text(stringResource(R.string.report_33700_action)) },
                    onClick = {
                        expanded = false
                        onSignaler33700()
                    },
                )
            }
            // Destructive action always at the bottom, painted in error red.
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                text = {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}
