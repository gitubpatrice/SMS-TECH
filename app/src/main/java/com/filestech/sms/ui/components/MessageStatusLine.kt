package com.filestech.sms.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.filestech.sms.R
import com.filestech.sms.domain.model.Message
import com.filestech.sms.ui.theme.LocalDateDesMessages
import com.filestech.sms.ui.theme.starColor
import com.filestech.sms.ui.util.heureDuMessage
import com.filestech.sms.ui.util.rememberChatFormatters

/**
 * 2026-10-29 (issue #53) — la ligne « heure • statut » sous une bulle, écrite UNE fois pour les
 * trois bulles (texte, vocale, photo). Le libellé vient de [libelleDeStatut].
 *
 * Avant : deux copies identiques (texte, vocale) et RIEN sous une photo — `MediaAttachmentBubble`
 * recevait `showTimestamp` sans jamais l'utiliser. Un MMS photo en échec était donc indiscernable
 * d'un MMS parti : c'est exactement ce que décrit l'issue #53.
 *
 * Affichée si [showTimestamp] (début d'une rafale) ou si l'envoi a échoué — un échec se dit
 * toujours. [modifier] porte les marges propres à chaque bulle.
 *
 * 2026-12-23 (courriel de Santiago) — [relance] : sous une photo ou un vocal en échec, la ligne fait ce qu'elle dit
 * (« appuyer pour réessayer ») — le toucher de la bulle ouvre la pièce ou lance la lecture. Touchée seulement sur un
 * échec, à la taille minimale d'une cible tactile, et annoncée comme un bouton par TalkBack. Cf. [actionDUneBulleAPiece].
 *
 * 2026-12-24 (courriel d'une utilisatrice) — un message étoilé porte ici une petite étoile dorée, toujours : l'état ne se
 * voyait que dans le menu ⋮ du message. Sans heure à montrer, la ligne ne porte que l'étoile.
 */
@Composable
internal fun MessageStatusLine(
    message: Message,
    isOut: Boolean,
    showTimestamp: Boolean,
    modifier: Modifier = Modifier,
    relance: ActionHeure? = null,
) {
    val heureVisible = showTimestamp || message.status == Message.Status.FAILED
    if (!heureVisible && !message.starred) return
    val toucher = relance?.takeIf { message.status == Message.Status.FAILED }?.let { action ->
        val libelleAction = stringResource(action.libelle)
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClickLabel = libelleAction, role = Role.Button, onClick = action.basculer)
    } ?: Modifier
    val cs = MaterialTheme.colorScheme
    val label = libelleDeStatut(message)?.let { statut ->
        statut.codeOperateur?.let { stringResource(statut.res, it) } ?: stringResource(statut.res)
    }
    val formatters = rememberChatFormatters()
    // Audit P-Q7 (v1.2.0) : l'heure formatée est mise en cache, pas recalculée à chaque recomposition.
    // 2027-01-02 — les formateurs sont une clé : ils changent avec le fuseau et le réglage 12/24 h, et l'heure
    // affichée gardait l'ancienne forme.
    val avecDate = LocalDateDesMessages.current
    val time = remember(message.date, formatters, avecDate) { formatters.heureDuMessage(message.date, avecDate) }
    Row(
        modifier = Modifier.fillMaxWidth().then(modifier),
        horizontalArrangement = Arrangement.spacedBy(4.dp, if (isOut) Alignment.End else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (message.starred) {
            Icon(
                imageVector = Icons.Outlined.Star,
                contentDescription = stringResource(R.string.message_starred_cd),
                tint = starColor(cs),
                modifier = Modifier.size(14.dp),
            )
        }
        if (heureVisible) {
            Text(
                text = if (label != null) "$time • $label" else time,
                color = if (message.status == Message.Status.FAILED) cs.error else cs.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                modifier = toucher,
            )
        }
    }
}
