package com.filestech.sms.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.ui.theme.BrandBlocked
import com.filestech.sms.ui.theme.BrandDanger
import com.filestech.sms.ui.theme.MessageTextSize
import com.filestech.sms.ui.util.relativeRowLabel
import com.filestech.sms.ui.util.rememberChatFormatters

/**
 * One row of the main conversations list. Designed to stand out from stock Android SMS apps:
 *
 *  - **Accent rail** on the leading edge whenever the conversation has unread messages — a thin
 *    vertical bar in the brand primary that turns the whole row into a single glance signal.
 *  - **Two-tone typography**: title in semibold + on-surface when unread, regular + variant when
 *    read; preview line shrinks from `bodyMedium` to a slightly lighter shade once read so the
 *    eye is drawn to fresh conversations first.
 *  - **Circular unread chip** in the brand primary, replaces the default Material `Badge` for a
 *    larger touch target and cleaner geometry. Counts are clamped to "99+" for over-99 unreads.
 *  - **Pinned / muted** show as tiny outline icons inline next to the title so they don't fight
 *    the avatar for attention.
 *
 * The component is stateless: tap opens the thread, long-press triggers [onLongClick] (used by
 * [SwipeableConversationRow] to surface the delete confirmation without forcing the user to do
 * a precise drag-to-dismiss gesture).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationRow(
    conversation: Conversation,
    onClick: () -> Unit,
    showAvatars: Boolean = true,
    previewLines: Int = 1,
    /**
     * v1.23.x — numéro affiché sous le nom UNIQUEMENT pour lever l'ambiguïté quand plusieurs
     * conversations partagent le même nom de contact (ex. un contact avec un numéro FR et un
     * numéro étranger). `null` = rien affiché (cas normal). Calculé par l'écran liste.
     */
    subtitleNumber: String? = null,
    onLongClick: (() -> Unit)? = null,
    /**
     * v1.25.3 — corbeille de fin de ligne, affichée **uniquement** sur une conversation bloquée.
     * Les conversations bloquées restent désormais dans la liste au lieu d'être supprimées : c'est
     * là, et seulement là, qu'un accès direct à la suppression a du sens. Ailleurs, l'appui long
     * et le balayage l'offrent déjà, et un troisième chemin alourdirait chaque ligne pour rien.
     */
    onDelete: (() -> Unit)? = null,
    /**
     * 2026-12-18 — case ronde de tête en mode sélection ([CaseRonde]) : `null` hors sélection (rien
     * n'est dessiné), sinon son état. Chaque ligne montre ainsi ce qu'un toucher fera, cochée ou
     * vide ; la coche posée depuis la v1.13.0 à droite de la seule ligne sélectionnée couvrait la date.
     * Simple témoin : c'est le toucher de la ligne qui coche.
     */
    coche: Boolean? = null,
) {
    val cs = MaterialTheme.colorScheme
    // v1.28.3 — la règle de titre vit sur le modèle (nom choisi > nom résolu > numéros).
    val title = conversation.title
    val unread = conversation.unreadCount > 0

    // v1.25.3 — mise en évidence des conversations bloquées : fond rouge très pâle + bordure.
    // Les modificateurs ne sont composés que dans ce cas, pour ne rien coûter aux lignes
    // normales, qui sont l'écrasante majorité d'une liste.
    val blockedDecoration = if (conversation.blocked) {
        Modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(BrandBlocked.copy(alpha = 0.08f))
            .border(1.dp, BrandBlocked.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
    } else {
        Modifier
    }

    val formatters = rememberChatFormatters()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(blockedDecoration)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Leading accent rail — only painted when the conversation has unread messages. Uses
        // the theme primary so it adapts to Light / Dark / Dark Tech palettes automatically
        // (Light = BrandBlue, Dark = BrandBlueDark, Dark Tech = electric blue).
        Box(
            modifier = Modifier
                .width(if (unread) 4.dp else 0.dp)
                .height(56.dp)
                .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                .background(if (unread) cs.primary else cs.surface),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (coche != null) {
                CaseRonde(coche)
                Spacer(Modifier.width(12.dp))
            }
            if (showAvatars) {
                // v1.11.0 — Sujet 5 : avatar custom optionnel posé via
                // AppearanceDialog ; sinon la photo du contact, sinon initiales + gradient marque.
                Avatar(
                    label = title,
                    customUri = conversation.avatarUri,
                    isGroup = conversation.isGroup,
                    numero = conversation.numeroDuContact,
                )
                Spacer(Modifier.width(12.dp))
            }
            // Taille du texte des messages : la colonne de texte seulement — l'avatar écrit ses
            // initiales dans un cercle de taille fixe, qu'un texte agrandi déborderait.
            MessageTextSize {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (conversation.pinned) {
                            Icon(
                                imageVector = Icons.Outlined.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        // v1.28.3 — le nombre de membres, discret, à côté du titre d'un groupe.
                        if (conversation.isGroup) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "· ${conversation.addresses.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (conversation.muted) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.VolumeOff,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        // v1.6.1 (audit PERF-03) — `relativeRowLabel` alloue 2 Calendar
                        // par appel ; sur liste de 50 conversations qui recompose lors d'une
                        // arrivée SMS, c'est 100 allocations Calendar inutiles. La clef
                        // `lastMessageAt` garantit le recalcul si la date change réellement.
                        // 2026-12-23 (Santiago) — pas de date pour une conversation sans aucun message (gardée par un
                        // brouillon, un envoi programmé ou ses réglages) : `0` s'affichait « 1 janv. 1970 », « Dec 31,
                        // 1969 » aux États-Unis.
                        val dateLabel = remember(conversation.lastMessageAt) {
                            if (conversation.lastMessageAt > 0L) {
                                formatters.relativeRowLabel(conversation.lastMessageAt)
                            } else {
                                ""
                            }
                        }
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (unread) cs.primary else cs.onSurfaceVariant,
                        )
                    }
                    if (!subtitleNumber.isNullOrBlank()) {
                        // v1.23.x — numéro sous le nom pour distinguer deux conversations du même
                        // contact (noms identiques, numéros différents).
                        Text(
                            text = subtitleNumber,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // v1.25.3 — « Bloqué » sur la ligne d'aperçu et non sur celle du titre : cette
                        // dernière se termine par l'horodatage relatif (« jeu. », « 14:32 »), et le
                        // titre prenant toute la largeur restante, le libellé s'y retrouvait collé à
                        // la date, les deux se lisant comme un seul bloc.
                        //
                        // Il double le fond et la bordure : la couleur seule ne doit jamais porter une
                        // information (daltonisme, contraste réduit), et TalkBack n'annonce pas un
                        // fond coloré.
                        if (conversation.blocked) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(
                                    id = com.filestech.sms.R.string.conversation_blocked_label,
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = BrandBlocked,
                                maxLines = 1,
                            )
                            Text(
                                text = " · ",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        val draftText = conversation.draft
                        Text(
                            text = if (!draftText.isNullOrBlank()) {
                                androidx.compose.ui.res.stringResource(
                                    id = com.filestech.sms.R.string.conversations_draft_prefix,
                                    draftText,
                                )
                            } else {
                                // v1.27.2 (relecture Codex 2026-08-04) — repli quand l'aperçu est
                                // vide alors qu'un dernier message existe.
                                //
                                // `conversations.last_message_preview` se reconstruit depuis
                                // `messages.body`, or le corps d'un MMS SANS LÉGENDE est vide : son
                                // libellé utile (« 🖼️ … », sujet) n'est posé qu'à l'insertion et
                                // aucune colonne ne le porte par message. Tout recalcul d'aperçu le
                                // perd donc — à la suppression d'un message, à la purge d'historique
                                // comme à la réconciliation de synchro. La ligne devenait alors
                                // MUETTE, sans rien dire de ce qu'elle contenait.
                                //
                                // Corrigé ici plutôt qu'en base : une colonne supplémentaire
                                // imposerait une migration Room sur une base chiffrée contenant tous
                                // les messages, pour un défaut d'affichage. Le repli couvre les
                                // trois chemins d'un coup.
                                //
                                // `lastMessageAt > 0` distingue « message sans texte » de
                                // « conversation sans aucun message » — cette dernière reste muette,
                                // ce qui est exact.
                                val preview = conversation.lastMessagePreview.orEmpty()
                                if (preview.isBlank() && conversation.lastMessageAt > 0L) {
                                    androidx.compose.ui.res.stringResource(
                                        id = com.filestech.sms.R.string.conversations_preview_attachment,
                                    )
                                } else {
                                    preview
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (unread) cs.onSurface else cs.onSurfaceVariant,
                            maxLines = previewLines,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (unread) {
                            Spacer(Modifier.width(8.dp))
                            UnreadChip(count = conversation.unreadCount)
                        }
                    }
                }
            }
            if (conversation.blocked && onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = androidx.compose.ui.res.stringResource(
                            id = com.filestech.sms.R.string.action_delete,
                        ),
                        tint = BrandDanger,
                    )
                }
            }
        }
    }
}

/**
 * 2026-12-18 — case ronde du mode sélection (Patrice : « une case à cocher ronde ce serait plus
 * joli ») : cercle vide bordé quand la ligne n'est pas cochée, disque plein à coche quand elle
 * l'est, aux couleurs du thème. TalkBack dit « Sélectionnée » sur une ligne cochée, comme la coche
 * d'avant ; la ligne, cliquable, fusionne cette description avec son texte.
 */
internal const val TAG_CASE_SELECTION = "conversation_case_selection"

@Composable
private fun CaseRonde(coche: Boolean) {
    val cs = MaterialTheme.colorScheme
    val libelle = androidx.compose.ui.res.stringResource(id = com.filestech.sms.R.string.conversation_selected)
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .then(if (coche) Modifier.background(cs.primary) else Modifier.border(2.dp, cs.outline, CircleShape))
            .semantics { if (coche) contentDescription = libelle }
            .testTag(TAG_CASE_SELECTION),
        contentAlignment = Alignment.Center,
    ) {
        if (coche) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = cs.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Circular pill showing the unread count. Larger than Material's stock `Badge` so the digits
 * are legible without zooming, and shaped so a single digit produces a perfect circle while
 * two-digit values expand into a pill. "99+" is the cap to avoid ridiculous widths.
 */
@Composable
private fun UnreadChip(count: Int) {
    val cs = MaterialTheme.colorScheme
    val label = if (count > 99) "99+" else count.toString()
    // 2026-10-29 — hauteur MINIMALE et non plus fixe : la pastille suit la taille du texte des
    // messages ([MessageTextSize]) et la police d'Android, qui coupait déjà le chiffre au-delà de
    // 22 dp. Coins gardés à 11 dp : à police normale, rendu identique au pixel près (mesuré ;
    // un arrondi à 50 % différait de quelques pixels d'anticrénelage).
    Box(
        modifier = Modifier
            .heightIn(min = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(cs.primary)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onPrimary,
            maxLines = 1,
        )
    }
}
