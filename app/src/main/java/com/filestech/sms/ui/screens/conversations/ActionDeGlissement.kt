package com.filestech.sms.ui.screens.conversations

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.filestech.sms.domain.settings.SwipeAction
import com.filestech.sms.ui.theme.BrandDanger

/**
 * 2026-12-18 (courriel du 2026-12-17, point 7) — ce que fait un sens du glissement : le réglage, croisé avec ce que
 * la ligne permet. « Archiver » et « Marquer comme lu ou non lu » restent immobiles ([SwipeAction.NONE]) là où la
 * ligne ne se modifie pas (session leurre : l'agresseur ne doit pas réorganiser la liste, cf.
 * `ConversationRowActions`), plutôt que de faire autre chose que ce que l'utilisateur a choisi.
 */
internal fun actionEffective(reglee: SwipeAction, modifiable: Boolean): SwipeAction =
    if (!modifiable && (reglee == SwipeAction.ARCHIVE || reglee == SwipeAction.READ)) SwipeAction.NONE else reglee

/**
 * Le geste que lance [action] ; `null` pour [SwipeAction.NONE], que `LigneGlissable` rend immobile dans ce sens.
 * [supprimer] ne supprime pas : il ouvre la confirmation, comme le glissement l'a toujours fait.
 */
internal fun rappelDuGlissement(
    action: SwipeAction,
    repondre: () -> Unit,
    supprimer: () -> Unit,
    archiver: (() -> Unit)?,
    basculerLu: (() -> Unit)?,
): (() -> Unit)? = when (action) {
    SwipeAction.REPLY -> repondre
    SwipeAction.DELETE -> supprimer
    SwipeAction.ARCHIVE -> archiver
    SwipeAction.READ -> basculerLu
    SwipeAction.NONE -> null
}

/**
 * Le fond qui apparaît sous la ligne glissée, aux couleurs du thème (v1.2.3, audit U6 : des couleurs en dur
 * cassaient le thème Dark Tech). Supprimer et Répondre gardent le rouge et le bleu d'avant ; Archiver prend la paire
 * `tertiary` / `onTertiary`, lisible par construction. [archivee] : une conversation archivée se désarchive, avec
 * l'icône du bandeau des actions groupées. [nonLue] : l'icône montre ce que le geste va faire, marquer lue ou non lue.
 */
@Composable
internal fun FondDeGlissement(action: SwipeAction, archivee: Boolean, nonLue: Boolean, alignement: Alignment) {
    val cs = MaterialTheme.colorScheme
    val (fond, icone, teinte) = when (action) {
        SwipeAction.REPLY -> Triple(cs.primary, Icons.AutoMirrored.Outlined.Reply, cs.onPrimary)
        SwipeAction.DELETE -> Triple(BrandDanger, Icons.Outlined.Delete, Color.White)
        SwipeAction.ARCHIVE ->
            Triple(cs.tertiary, if (archivee) Icons.Outlined.Unarchive else Icons.Outlined.Inventory2, cs.onTertiary)
        SwipeAction.READ -> Triple(
            cs.secondary,
            if (nonLue) Icons.Outlined.MarkChatRead else Icons.Outlined.MarkChatUnread,
            cs.onSecondary,
        )
        SwipeAction.NONE -> Triple(cs.surface, null, cs.onSurface)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(fond)
            .padding(horizontal = 24.dp),
        contentAlignment = alignement,
    ) {
        if (icone != null) Icon(imageVector = icone, contentDescription = null, tint = teinte)
    }
}
