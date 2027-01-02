package com.filestech.sms.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.filestech.sms.core.ext.avatarInitials
import com.filestech.sms.core.ext.deterministicHue

/**
 * Circular avatar with a subtle two-tone diagonal gradient.
 *
 * Hue is **constrained to the brand-blue family** (slate → navy → cyan → teal → indigo): each
 * contact still gets a deterministic, stable color for at-a-glance recognition, but the whole
 * conversations list reads as one harmonious wash of blues instead of the rainbow you get from
 * a full HSV roll. This is what visually ties the screen back to the app's brand palette.
 *
 *  - Audit P4: initials + brush cached via `remember(label)` — no allocation per recompose.
 *  - Audit U11: every palette stop keeps WCAG AA 4.5:1 contrast against the white initials.
 */
@Composable
fun Avatar(
    label: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    /**
     * v1.11.0 — Sujet 5 apparence : URI `content://` d'un avatar custom posé
     * par l'user via [com.filestech.sms.ui.components.AppearanceDialog]. Si
     * non-null, AsyncImage Coil rend l'image au lieu du gradient initiales.
     * 2027-01-02 — si l'image est illisible (accès révoqué, fichier supprimé), on
     * montre la photo du contact, sinon les initiales ; il ne restait jusque-là
     * qu'un disque vide.
     */
    customUri: String? = null,
    /**
     * v1.28.3 — un groupe se reconnaît à son avatar : l'icône « groupe » remplace les initiales
     * sur le même disque coloré. Un avatar personnalisé garde la priorité.
     */
    isGroup: Boolean = false,
    /**
     * 2027-01-02 — le numéro du contact, dont la photo du carnet est montrée à défaut de [customUri]. `null` pour un
     * groupe (cf. `Conversation.numeroDuContact`).
     */
    numero: String? = null,
) {
    val photosMontrees = LocalPhotosDesAvatars.current
    val photoDuCarnet = photoDuContact(numero.takeIf { photosMontrees })
    var illisibles by remember(customUri, photoDuCarnet) { mutableStateOf(emptySet<String>()) }
    val photo = listOfNotNull(customUri, photoDuCarnet).firstOrNull { photosMontrees && it !in illisibles }
    val initials = remember(label) { label.avatarInitials() }
    val brush = remember(label) {
        // Map the deterministic 0-360 hue onto our curated brand-compatible buckets. Modulo
        // against the palette size so different contacts spread evenly while every color
        // stays within the family.
        val slot = ((label.deterministicHue() % BRAND_PALETTE.size) + BRAND_PALETTE.size) %
            BRAND_PALETTE.size
        val (light, dark) = BRAND_PALETTE[slot]
        Brush.linearGradient(
            colors = listOf(light, dark),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
        )
    }
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .drawBehind { drawRect(brush) },
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            // L'image couvre le gradient en CircleShape + crop ; le gradient reste
            // en filet pendant le chargement Coil.
            coil.compose.AsyncImage(
                model = photo,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                onError = { illisibles = illisibles + photo },
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(CircleShape),
            )
        } else if (isGroup) {
            Icon(
                imageVector = Icons.Outlined.Group,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size((sizeDp * 0.55f).dp),
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/**
 * Gradient stops brand-aligned, distribués pour offrir un maximum de
 * variations visuelles tout en restant strictement dans la famille bleue
 * de l'identité de marque. Chaque pair `(light, dark)` — `light` lu en
 * premier (haut-gauche de l'avatar), `dark` donne la profondeur sans
 * casser la palette.
 *
 * v1.13.1 — palette **purement bleue, 9 nuances**. Les 2 dernières entrées
 * blue-grey de v1.13.0 (slate `0xFF546E7A` G≈B et gunmetal `0xFF455A64`
 * G≈B) ont été retirées sur demande user : elles peuvent apparaître
 * verdâtres selon la calibration écran. Reste donc 4 royal/electric/
 * cobalt + 3 sky/periwinkle/azure + 2 navy/cool-steel + indigo deep
 * pour compenser le retrait. Tous strictement R<G<B (composante bleu
 * dominante), donc aucun risque de tilt vert.
 *
 * Historique :
 *  - v1.10.x = 7 nuances (palette d'origine)
 *  - v1.11.0 = 14 nuances (5 rouges + 1 plum + 8 bleu/teal — retiré v1.12)
 *  - v1.12.0 = 14 nuances pure blue/teal/cyan/navy (rouges retirés)
 *  - v1.13.0 = 11 nuances bleu strict + 2 blue-grey (retiré v1.13.1)
 *  - v1.13.1 = 9 nuances **purement bleues** (retrait slate + gunmetal)
 *
 * Toutes les couleurs vérifiées WCAG AA (ratio ≥ 4.5:1) contre `Color.White`
 * pour le texte initiales. Hash déterministe via `deterministicHue` modulo
 * `BRAND_PALETTE.size` → chaque contact garde toujours la même couleur,
 * mais répartition globale homogène.
 */
private val BRAND_PALETTE: List<Pair<Color, Color>> = listOf(
    // ── Bleus royaux & électriques (4) ──
    Color(0xFF3870BC) to Color(0xFF1F4E8F), // royal blue
    Color(0xFF4C6FCB) to Color(0xFF2E4FA6), // electric blue
    Color(0xFF3F6BAA) to Color(0xFF1A4078), // deep cobalt
    Color(0xFF1976D2) to Color(0xFF0D47A1), // brand blue strong
    // ── Bleus doux & ciel (3) ──
    Color(0xFF2E7DA0) to Color(0xFF1F6C8B), // sky
    Color(0xFF4C6FA8) to Color(0xFF3A579E), // periwinkle
    Color(0xFF1A75C8) to Color(0xFF1565C0), // azure
    // ── Navy & deep indigo (2) ──
    Color(0xFF4A6090) to Color(0xFF2E3F6E), // navy
    Color(0xFF3949AB) to Color(0xFF1A237E), // indigo deep (Material Indigo 600→900)
)
