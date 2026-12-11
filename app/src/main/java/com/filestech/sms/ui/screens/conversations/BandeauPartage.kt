package com.filestech.sms.ui.screens.conversations

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.filestech.sms.R

/**
 * 2026-12-11 (courriel : deux partages perdus, aucun moyen de partager vers un groupe) — **un partage venu d'une autre
 * application attend qu'on choisisse sa conversation.** Toucher une ligne de la liste le lui donne, « Nouveau
 * message » aussi ; [onAnnuler] l'efface. Cf. `AiguillagePartage`, qui ramène à la liste à l'arrivée d'un partage.
 *
 * Texte au-dessus, bouton dessous, comme le bandeau « application SMS par défaut » : à côté d'un texte en
 * `weight(1f)`, le bouton se mesurait en premier et écrasait le texte en grande police (v1.27.12, Redmi 9C).
 * Région annoncée par TalkBack : le bandeau paraît sans geste de l'utilisateur, au retour d'une autre application.
 *
 * 2026-12-11 — « Nouveau message » le montre aussi, avec son propre [texte] : le partage ira dans le message qu'il
 * prépare (cf. `ComposeViewModel.partageAChoisir`).
 */
@Composable
internal fun BandeauPartage(
    visible: Boolean,
    onAnnuler: () -> Unit,
    @StringRes texte: Int = R.string.share_choose_conversation,
) {
    if (!visible) return
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.secondaryContainer,
        contentColor = cs.onSecondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.size(12.dp))
                Text(
                    text = stringResource(texte),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            TextButton(onClick = onAnnuler, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}
