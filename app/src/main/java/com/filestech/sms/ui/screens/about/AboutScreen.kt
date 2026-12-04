package com.filestech.sms.ui.screens.about

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.filestech.sms.BuildConfig
import com.filestech.sms.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v1.2.6: re-skinned to mirror the PDF Tech About screen design — centered icon header with a
 * version pill, a privacy "badges card", grouped Material cards for features, an author card,
 * help recipes, then the SMS-Tech-specific permissions list and the legal/credits block at
 * the bottom. Visual identity unified across the Files Tech apps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit, isPanicDecoy: Boolean) {
    val context = LocalContext.current
    var tapCount by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            HeaderBlock(
                onCheckUpdate = {
                    safeStartActivity(
                        context,
                        Intent(Intent.ACTION_VIEW, RELEASES_URL.toUri()),
                    )
                },
                onVersionTap = { tapCount++ },
                tapCount = tapCount,
            )

            Spacer(Modifier.size(28.dp))
            SectionTitle(stringResource(R.string.about_section_privacy))
            Spacer(Modifier.size(8.dp))
            PrivacyCard()

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_section_features))
            Spacer(Modifier.size(8.dp))
            features(isPanicDecoy).forEach { f ->
                FeatureRow(icon = f.icon, label = f.label, desc = f.desc)
            }

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_section_author))
            Spacer(Modifier.size(8.dp))
            AuthorCard()

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_section_help))
            Spacer(Modifier.size(8.dp))
            helpRecipes(isPanicDecoy).forEach { h -> HelpCard(title = h.title, steps = h.steps) }

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_security_title))
            Spacer(Modifier.size(8.dp))
            SecurityCard()

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_permissions_title))
            Spacer(Modifier.size(8.dp))
            permissions(isPanicDecoy).forEach { p -> PermissionLine(name = p.name, why = p.why) }

            Spacer(Modifier.size(24.dp))
            SectionTitle(stringResource(R.string.about_section_links))
            Spacer(Modifier.size(8.dp))
            LinkItem(
                icon = Icons.Outlined.Code,
                label = stringResource(R.string.about_source_code),
                trailing = Icons.Outlined.Public,
                onClick = { safeStartActivity(context, Intent(Intent.ACTION_VIEW, REPO_URL.toUri())) },
            )
            LinkItem(
                icon = Icons.Outlined.BugReport,
                label = stringResource(R.string.about_report_issue),
                onClick = {
                    val intent = Intent(Intent.ACTION_SENDTO, "mailto:contact@files-tech.com".toUri()).apply {
                        putExtra(Intent.EXTRA_SUBJECT, "SMS Tech ${BuildConfig.VERSION_NAME}")
                    }
                    safeStartActivity(context, intent)
                },
            )
            LinkItem(
                icon = Icons.Outlined.Language,
                label = stringResource(R.string.about_website),
                supporting = WEBSITE_URL,
                onClick = { safeStartActivity(context, Intent(Intent.ACTION_VIEW, WEBSITE_URL.toUri())) },
            )
            LinkItem(
                icon = Icons.Outlined.Gavel,
                label = stringResource(R.string.about_license),
                supporting = "Apache License 2.0",
                onClick = { safeStartActivity(context, Intent(Intent.ACTION_VIEW, LICENSE_URL.toUri())) },
            )
            // v1.28.13 — la politique et les conditions existent dans les cinq langues de
            // l'application : le lien ouvre celle de la langue AFFICHÉE, l'anglais à défaut.
            // Masqués en session leurre (revue de sécurité de la 1.28.13) : ces deux documents
            // décrivent le mode urgence et le Safety call, que le reste de cet écran tait en leurre
            // (fonctions, aide, permissions). Un agresseur ne peut pas savoir qu'ils manquent.
            val langue = LocalConfiguration.current.locales[0].language
            if (!isPanicDecoy) {
                LinkItem(
                    icon = Icons.Outlined.PrivacyTip,
                    label = stringResource(R.string.about_privacy),
                    onClick = { ouvrirTexteJuridique(context, "PRIVACY", langue) },
                )
                LinkItem(
                    icon = Icons.Outlined.Description,
                    label = stringResource(R.string.about_terms),
                    onClick = { ouvrirTexteJuridique(context, "TERMS", langue) },
                )
            }
            // 2026-10-29 — soutenir le projet : la page de dons du site, ouverte dans le navigateur
            // comme les autres liens (l'application n'a toujours pas la permission Internet).
            // Visible aussi en session leurre : une page publique de dons ne révèle rien.
            LinkItem(
                icon = Icons.Outlined.VolunteerActivism,
                label = stringResource(R.string.about_support),
                supporting = stringResource(R.string.about_support_desc),
                onClick = { safeStartActivity(context, Intent(Intent.ACTION_VIEW, urlPageDeDons(langue).toUri())) },
            )

            Spacer(Modifier.size(24.dp))
            // 2026-11-14 (Patrice) — un merci à celles et ceux qui signalent, testent et proposent, juste au-dessus
            // de « Créée par ». Sans nom (cf. le commentaire de `about_thanks_body`). Visible aussi en session leurre :
            // il ne dit rien de l'application.
            Remerciement()
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.about_credits_body, AUTHOR_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.about_legal_body, "2026", AUTHOR_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(24.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Header
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HeaderBlock(
    onCheckUpdate: () -> Unit,
    onVersionTap: () -> Unit,
    tapCount: Int,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(id = R.drawable.sms_tech_icon),
            contentDescription = null,
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(20.dp)),
        )
        Spacer(Modifier.size(14.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.size(4.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(cs.primaryContainer)
                .clickable { onVersionTap() }
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                color = cs.primary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
            )
        }
        if (tapCount >= 7) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.about_easter_egg),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.about_tagline_short),
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(14.dp))
        FilledTonalButton(onClick = onCheckUpdate) {
            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.about_check_updates))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Privacy card with coloured badges
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun PrivacyCard() {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = Color(0xFF43A047),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.about_privacy_headline),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = cs.onSurface,
                )
            }
            Spacer(Modifier.size(12.dp))
            BadgesFlow(
                badges = privacyBadges(),
            )
        }
    }
}

/**
 * 2026-11-15 (Patrice) — le remerciement, encadré d'une bordure gris clair pour le séparer de « Créée par » et des
 * mentions qui suivent, et précédé de mains jointes.
 *
 * Les mains jointes sont l'émoji U+1F64F (Unicode 6.0, présent sur toutes les versions d'Android visées) : la
 * bibliothèque d'icônes Material n'en a pas. Il est décoratif — un lecteur d'écran ne lit que le texte. La bordure
 * suit le thème (`outlineVariant` : gris clair en clair, discret en sombre), comme les séparateurs de cet écran.
 */
@Composable
private fun Remerciement() {
    val forme = RoundedCornerShape(16.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant, shape = forme)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Un émoji garde ses couleurs quelle que soit la couleur du texte. 2026-12-04 (Patrice), comme dans Notes
        // Tech : des mains EN OR (« remplace le gris par la couleur or », « les mains couleur OR pas blanche ») — elles
        // étaient blanches au contour gris depuis le 2026-11-18. Trois calques :
        // - la silhouette presque noire, dessinée tout autour d'elle-même : le contour ;
        // - l'émoji ramené à l'or, son relief gardé en ors plus clairs et plus sombres (cf. [versLaTeinte]) ;
        // - la jointure des mains : un trait presque noir au milieu, limité à la forme de l'émoji (`DstIn`).
        //   Toutes les polices dessinent 🙏 symétrique, les mains jointes au centre.
        // Un or par fond, choisi sur la luminance de la surface réelle (comme `SemanticColors` de Notes Tech) : sur
        // fond clair un or clair se fondrait dans le fond, sur fond sombre l'or foncé tournerait au brun.
        val or = if (MaterialTheme.colorScheme.surface.luminance() < SEUIL_DE_FOND_SOMBRE) OR_SUR_SOMBRE else OR_SUR_CLAIR
        val contour = lerp(or, Color.Black, ASSOMBRISSEMENT_DU_CONTOUR)
        Text(
            text = MAINS_JOINTES,
            fontSize = 22.sp,
            modifier = Modifier
                .clearAndSetSemantics {}
                .drawWithCache {
                    val epaisseur = EPAISSEUR_DU_CONTOUR.toPx()
                    val zone = Rect(-epaisseur, -epaisseur, size.width + epaisseur, size.height + epaisseur)
                    val pinceauDuContour = Paint().apply { colorFilter = ColorFilter.tint(contour, BlendMode.SrcIn) }
                    val pinceauDuFond = Paint().apply { colorFilter = ColorFilter.colorMatrix(versLaTeinte(or, PLANCHER)) }
                    val pinceauDuMasque = Paint().apply { blendMode = BlendMode.DstIn }
                    val milieu = size.width / 2
                    val decalages = (0 until DIRECTIONS).map { i ->
                        val angle = 2 * PI * i / DIRECTIONS
                        Offset((cos(angle) * epaisseur).toFloat(), (sin(angle) * epaisseur).toFloat())
                    }
                    onDrawWithContent {
                        drawIntoCanvas { canvas ->
                            decalages.forEach { decalage ->
                                canvas.saveLayer(zone, pinceauDuContour)
                                translate(decalage.x, decalage.y) { this@onDrawWithContent.drawContent() }
                                canvas.restore()
                            }
                            canvas.saveLayer(zone, pinceauDuFond)
                            drawContent()
                            canvas.restore()
                            canvas.saveLayer(zone, Paint())
                            drawLine(contour, Offset(milieu, 0f), Offset(milieu, size.height), SEPARATION.toPx())
                            canvas.saveLayer(zone, pinceauDuMasque)
                            drawContent()
                            canvas.restore()
                            canvas.restore()
                        }
                    }
                },
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = stringResource(R.string.about_thanks_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Mains jointes, U+1F64F (source en UTF-8). */
private const val MAINS_JOINTES = "🙏"

/** Le contour : épaisseur, et directions dans lesquelles il est dessiné autour de l'émoji. */
private val EPAISSEUR_DU_CONTOUR = 1.5.dp
private const val DIRECTIONS = 12

/** De combien le contour et le trait sont plus sombres que l'or des mains : 0 le même or, 1 le noir — presque noir
 * (Patrice, 2026-12-04 : « met le contour presque noir plutôt que or foncé »). */
private const val ASSOMBRISSEMENT_DU_CONTOUR = 0.85f

/** La largeur du trait entre les deux mains, de l'or du contour. */
private val SEPARATION = 1.dp

/** La part d'or la plus sombre que garde le fond — ses traits intérieurs : 0 garderait le noir, 1 un or uni. */
private const val PLANCHER = 0.65f

/** Les deux ors des mains, les mêmes que Notes Tech : or vif (goldenrod, éclairci le 2026-12-04) sur fond clair, or clair sur sombre. */
private val OR_SUR_CLAIR = Color(0xFFDAA520)
private val OR_SUR_SOMBRE = Color(0xFFE0B84A)

/** Le seuil de luminance sous lequel la surface est sombre — celui de Notes Tech (0,5 serait le milieu arithmétique). */
private const val SEUIL_DE_FOND_SOMBRE = 0.35f

/**
 * Matrice qui ramène une image à [teinte] en gardant son relief : chaque pixel prend sa luminance (poids de
 * `ColorMatrix.setToSaturation(0)`), resserrée dans [[plancher], 1], multipliée par la teinte — le clair devient la
 * teinte elle-même, les traits sombres une teinte plus sombre. Le blanc pour teinte redonne les mains du 2026-11-18,
 * blanches aux traits gris pâle. L'alpha est gardé : la forme reste celle de l'émoji.
 *
 * ⚠️ La colonne de décalage est en unités 0-255, comme la lit la `ColorMatrix` d'Android (Compose transmet les valeurs
 * telles quelles).
 */
internal fun versLaTeinte(teinte: Color, plancher: Float): ColorMatrix {
    val etendue = 1f - plancher
    val valeurs = FloatArray(COLONNES * LIGNES)
    val canaux = floatArrayOf(teinte.red, teinte.green, teinte.blue)
    for (ligne in 0 until LIGNE_ALPHA) {
        val canal = canaux[ligne]
        valeurs[ligne * COLONNES] = LUM_R * etendue * canal
        valeurs[ligne * COLONNES + 1] = LUM_G * etendue * canal
        valeurs[ligne * COLONNES + 2] = LUM_B * etendue * canal
        valeurs[ligne * COLONNES + COLONNE_DECALAGE] = plancher * MAX_8_BITS * canal
    }
    // Ligne A : l'alpha d'entrée, inchangé.
    valeurs[LIGNE_ALPHA * COLONNES + LIGNE_ALPHA] = 1f
    return ColorMatrix(valeurs)
}

// Poids de luminance d'Android (`ColorMatrix.setSaturation(0)`), et forme d'une matrice de couleur 4 × 5.
private const val LUM_R = 0.213f
private const val LUM_G = 0.715f
private const val LUM_B = 0.072f
private const val LIGNES = 4
private const val COLONNES = 5
private const val LIGNE_ALPHA = 3
private const val COLONNE_DECALAGE = 4
private const val MAX_8_BITS = 255f

@Composable
private fun BadgesFlow(badges: List<PrivacyBadge>) {
    // Compose's FlowRow is in foundation since 1.4 — use a manual two-row layout that splits
    // the badges roughly evenly. Keeps the dependency surface flat (no new artifact).
    val mid = (badges.size + 1) / 2
    val rows = listOf(badges.take(mid), badges.drop(mid))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { b -> Badge(icon = b.icon, label = b.label, color = b.color) }
            }
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, label: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.copy(alpha = 0.12f))
            .border(width = 1.dp, color = color.copy(alpha = 0.3f), shape = RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.size(5.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Features
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun FeatureRow(icon: ImageVector, label: String, desc: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
    ) {
        ListItem(
            leadingContent = {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            },
            headlineContent = {
                Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
            },
            supportingContent = {
                Text(desc, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.padding(horizontal = 0.dp),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Author card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AuthorCard() {
    val cs = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            leadingContent = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Contactless,
                        contentDescription = null,
                        tint = cs.primary,
                    )
                }
            },
            headlineContent = { Text(AUTHOR_NAME) },
            supportingContent = { Text(stringResource(R.string.about_author_role)) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Help recipes
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HelpCard(title: String, steps: List<String>) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(PaddingValues(horizontal = 14.dp, vertical = 12.dp))) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = cs.onSurface,
            )
            Spacer(Modifier.size(6.dp))
            steps.forEachIndexed { i, step ->
                Row(
                    modifier = Modifier.padding(bottom = 3.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = "${i + 1}. ",
                        fontSize = 12.sp,
                        color = cs.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = step,
                        fontSize = 12.sp,
                        color = cs.onSurface,
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Security card (SMS / MMS unencrypted at the protocol level)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SecurityCard() {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Warning,
                    contentDescription = null,
                    tint = cs.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = stringResource(R.string.about_security_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = cs.onSurface,
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.about_security_body),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Permissions list
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun PermissionLine(name: String, why: String) {
    ListItem(
        headlineContent = { Text(name, style = MaterialTheme.typography.bodyMedium) },
        supportingContent = { Text(why, style = MaterialTheme.typography.bodySmall) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}

// ─────────────────────────────────────────────────────────────────────────────
//  Links (Source / Issue / Website / License / Privacy)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun LinkItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    supporting: String? = null,
    trailing: ImageVector? = null,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(label) },
        supportingContent = supporting?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        trailingContent = trailing?.let { { Icon(it, contentDescription = null) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  Helpers
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SectionTitle(text: String) {
    // v1.2.6 polish : aligné sur les titres de Réglages (titleMedium SemiBold + primary blue).
    // Visuellement le même style entre les deux écrans, ce qui donne une identité Files Tech
    // cohérente.
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 2.dp),
    )
}

/** Audit U4: never crash if no Activity is registered for the intent. */
private fun safeStartActivity(context: android.content.Context, intent: android.content.Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure { timber.log.Timber.w(it, "safeStartActivity: no handler for %s", intent.action) }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Static data
// ─────────────────────────────────────────────────────────────────────────────

private const val AUTHOR_NAME = "Patrice Haltaya"

// v1.27.10 (revue externe GitLab !38458) — le depot s'appelle `SMS-TECH`, pas `sms_tech` :
// ces deux liens rendaient 404 depuis toujours. Ce n'est pas une affaire de casse (GitHub
// l'ignore) mais de separateur, tiret contre soulignement. Seul RELEASES_URL etait juste, ce
// qui a masque le defaut : une des trois surfaces marchait.
private const val REPO_URL = "https://github.com/gitubpatrice/SMS-TECH"
private const val RELEASES_URL = "https://github.com/gitubpatrice/SMS-TECH/releases/latest"
private const val WEBSITE_URL = "https://files-tech.com"
private const val LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
private const val LEGAL_BASE_URL = "https://github.com/gitubpatrice/SMS-TECH/blob/main/"

/** Langues dans lesquelles PRIVACY et TERMS ont une traduction ; l'anglais est `PRIVACY.md`. */
private val LANGUES_DES_TEXTES_JURIDIQUES = setOf("fr", "de", "it", "es")

/**
 * v1.28.13 — `PRIVACY.md` / `TERMS.md` en anglais, `PRIVACY.fr.md`… pour les autres langues de
 * l'application. Les versions anglaise et française font foi ; les autres sont des traductions.
 */
internal fun urlTexteJuridique(document: String, langue: String): String {
    val suffixe = if (langue in LANGUES_DES_TEXTES_JURIDIQUES) ".$langue" else ""
    return "$LEGAL_BASE_URL$document$suffixe.md"
}

/** Langues dans lesquelles files-tech.com publie sa page de dons ; l'anglais à défaut. */
private val LANGUES_DE_LA_PAGE_DE_DONS = mapOf(
    "fr" to "https://www.files-tech.com/soutenir.php",
    "de" to "https://www.files-tech.com/de/soutenir.php",
)
private const val PAGE_DE_DONS_EN = "https://www.files-tech.com/en/soutenir.php"

/** 2026-10-29 — la page de dons dans la langue affichée si le site la publie, l'anglaise sinon. */
internal fun urlPageDeDons(langue: String): String = LANGUES_DE_LA_PAGE_DE_DONS[langue] ?: PAGE_DE_DONS_EN

private fun ouvrirTexteJuridique(context: android.content.Context, document: String, langue: String) {
    safeStartActivity(context, Intent(Intent.ACTION_VIEW, urlTexteJuridique(document, langue).toUri()))
}

private data class PrivacyBadge(val icon: ImageVector, val label: String, val color: Color)

// v1.14.9 audit I18N-M3 — Conversion vers factory @Composable. Avant : `val PRIVACY_BADGES =
// listOf(...)` top-level avec strings FR hardcodées → un user EN voyait du français dans
// AboutScreen alors que tout le reste de l'app était en EN. Désormais : factory function
// qui résout chaque label via [stringResource], parité FR↔EN complète.
@androidx.compose.runtime.Composable
private fun privacyBadges(): List<PrivacyBadge> = listOf(
    PrivacyBadge(Icons.Outlined.Block, stringResource(R.string.about_badge_no_ads), Color(0xFFE53935)),
    PrivacyBadge(Icons.Outlined.VisibilityOff, stringResource(R.string.about_badge_no_tracker), Color(0xFFFF7043)),
    PrivacyBadge(Icons.Outlined.Security, stringResource(R.string.about_badge_no_collection), Color(0xFF1976D2)),
    PrivacyBadge(Icons.Outlined.PrivacyTip, stringResource(R.string.about_badge_no_sharing), Color(0xFF7B1FA2)),
)

/**
 * @param sensitive v1.26.1 (audit C4) — la fonctionnalité ne doit PAS être nommée en session
 *   leurre. Marquer plutôt que filtrer à la main : une fonctionnalité de sécurité ajoutée
 *   plus tard hérite du bon comportement en posant un seul drapeau, au lieu d'être oubliée
 *   dans une liste d'exclusion tenue ailleurs.
 */
private data class Feature(
    val icon: ImageVector,
    val label: String,
    val desc: String,
    val sensitive: Boolean = false,
)

/**
 * v1.26.1 (audit C4) — en session leurre, on retire les fonctionnalités marquées `sensitive`.
 *
 * Cet écran était le dernier à décrire en clair ce que tout le reste du mode leurre s'emploie
 * à nier. Le texte du code panique dit mot pour mot « Second code qui ouvre l'app en mode
 * leurre — coffre invisible et inaccessible » : un agresseur qui ouvrait À propos apprenait
 * donc à la fois qu'un coffre existe et qu'un second code le lui cache. Le leurre désignait
 * ce qu'il cachait.
 *
 * On filtre les entrées plutôt que de masquer l'écran entier : une application SMS ordinaire
 * a un écran « À propos », et le faire disparaître serait en soi une anomalie visible.
 */
@androidx.compose.runtime.Composable
private fun features(isPanicDecoy: Boolean): List<Feature> = listOf(
    Feature(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.about_feat_sms_label), stringResource(R.string.about_feat_sms_desc)),
    Feature(Icons.Outlined.Mic, stringResource(R.string.about_feat_voice_label), stringResource(R.string.about_feat_voice_desc)),
    // 2026-11-06 (v1.30.0) — visionneuse dans l'app et galerie de la conversation.
    Feature(
        Icons.Outlined.PhotoLibrary,
        stringResource(R.string.about_feat_media_label),
        stringResource(R.string.about_feat_media_desc),
    ),
    Feature(
        Icons.Outlined.Security,
        stringResource(R.string.about_feat_vault_label),
        stringResource(R.string.about_feat_vault_desc),
        sensitive = true,
    ),
    Feature(
        Icons.Outlined.Shield,
        stringResource(R.string.about_feat_panic_label),
        stringResource(R.string.about_feat_panic_desc),
        sensitive = true,
    ),
    Feature(
        Icons.Outlined.Warning,
        stringResource(R.string.about_feat_emergency_label),
        stringResource(R.string.about_feat_emergency_desc),
        sensitive = true,
    ),
    Feature(Icons.Outlined.Fingerprint, stringResource(R.string.about_feat_biometric_label), stringResource(R.string.about_feat_biometric_desc)),
    Feature(Icons.AutoMirrored.Outlined.Reply, stringResource(R.string.about_feat_reply_label), stringResource(R.string.about_feat_reply_desc)),
    // 2026-11-06 (v1.30.0) — destinataires d'un MMS de groupe, membres dans les détails.
    Feature(
        Icons.Outlined.Group,
        stringResource(R.string.about_feat_groups_label),
        stringResource(R.string.about_feat_groups_desc),
    ),
    Feature(Icons.Outlined.Translate, stringResource(R.string.about_feat_translate_label), stringResource(R.string.about_feat_translate_desc)),
    Feature(Icons.Outlined.Block, stringResource(R.string.about_feat_block_label), stringResource(R.string.about_feat_block_desc)),
    Feature(Icons.Outlined.Search, stringResource(R.string.about_feat_search_label), stringResource(R.string.about_feat_search_desc)),
    Feature(Icons.Outlined.PictureAsPdf, stringResource(R.string.about_feat_pdf_label), stringResource(R.string.about_feat_pdf_desc)),
    Feature(Icons.Outlined.Backup, stringResource(R.string.about_feat_backup_label), stringResource(R.string.about_feat_backup_desc)),
    Feature(Icons.Outlined.DarkMode, stringResource(R.string.about_feat_themes_label), stringResource(R.string.about_feat_themes_desc)),
    Feature(Icons.Outlined.GraphicEq, stringResource(R.string.about_feat_ui_label), stringResource(R.string.about_feat_ui_desc)),
    Feature(Icons.Outlined.QuestionAnswer, stringResource(R.string.about_feat_noads_label), stringResource(R.string.about_feat_noads_desc)),
).filterNot { isPanicDecoy && it.sensitive }

/**
 * @property sensitive v1.28.13 — la ligne nomme le mode urgence : masquée en session leurre, comme
 *   les fonctions et l'aide du même écran (cf. [features], [helpRecipes]).
 */
private data class Permission(val name: String, val why: String, val sensitive: Boolean = false)

/**
 * v1.25.3 (audit H20) — les justificatifs de permissions étaient des littéraux **anglais** dans
 * le corps de l'écran : un utilisateur francophone lisait « Required for any SMS app. » au milieu
 * d'une page en français. Même patron de factory `@Composable` que [features] et [helpRecipes].
 *
 * Les noms de permissions restent des littéraux : ce sont les identifiants Android exacts, et les
 * traduire les rendrait invérifiables face à l'écran système des autorisations.
 */
@androidx.compose.runtime.Composable
private fun permissions(isPanicDecoy: Boolean): List<Permission> = listOf(
    Permission("SEND_SMS / RECEIVE_SMS / READ_SMS / WRITE_SMS", stringResource(R.string.about_perm_sms)),
    Permission("RECEIVE_MMS / RECEIVE_WAP_PUSH", stringResource(R.string.about_perm_mms)),
    Permission("READ_CONTACTS", stringResource(R.string.about_perm_contacts)),
    Permission("READ_PHONE_STATE / READ_PHONE_NUMBERS", stringResource(R.string.about_perm_phone_state)),
    Permission("POST_NOTIFICATIONS", stringResource(R.string.about_perm_notifications)),
    Permission("USE_BIOMETRIC", stringResource(R.string.about_perm_biometric)),
    // v1.3.5 G3 + audit F1 — SCHEDULE_EXACT_ALARM retiré du manifest (envoi planifié via
    // WorkManager.enqueueUniqueWork, pas AlarmManager.setExact*).
    // v1.28.13 — INTERNET retirée du manifeste : le MMS passe par le service MMS d'Android.
    Permission("RECORD_AUDIO", stringResource(R.string.about_perm_record_audio)),
    // v1.28.13 — les deux permissions « dangereuses » du mode urgence manquaient à cette liste,
    // intitulée « Permissions utilisées » : précisément les plus sensibles. Masquées en leurre.
    Permission(
        "ACCESS_FINE_LOCATION / ACCESS_COARSE_LOCATION",
        stringResource(R.string.about_perm_location),
        sensitive = true,
    ),
    Permission("CALL_PHONE", stringResource(R.string.about_perm_call_phone), sensitive = true),
    Permission("FOREGROUND_SERVICE", stringResource(R.string.about_perm_foreground_service)),
).filterNot { isPanicDecoy && it.sensitive }

private data class HelpRecipe(
    val title: String,
    val steps: List<String>,
    val sensitive: Boolean = false,
)

/**
 * v1.27.13 (audit de coherence) — **meme filtre que [features]**, qui manquait ici.
 *
 * L'audit C4 de la v1.26.1 avait retire du bloc « Fonctionnalites » les entrees qui nomment le
 * coffre et le mode urgence, parce que cet ecran etait le dernier a decrire en clair ce que tout
 * le reste du mode leurre s'emploie a nier. Le bloc « Aide », vingt lignes plus bas dans le meme
 * fichier, n'avait pas ete traite : en session leurre, il affichait encore une fiche intitulee
 * « Mettre une conversation au coffre » avec son mode d'emploi complet, jusqu'a
 * « Reglages -> Securite pour configurer le coffre ».
 *
 * Une correction qui ne traite qu'une des deux listes d'un meme ecran laisse le defaut entier :
 * ce n'est pas la liste qui trahissait, c'est le sujet.
 */
@androidx.compose.runtime.Composable
private fun helpRecipes(isPanicDecoy: Boolean): List<HelpRecipe> = listOf(
    HelpRecipe(
        title = stringResource(R.string.about_help_default_title),
        steps = listOf(
            stringResource(R.string.about_help_default_step1),
            stringResource(R.string.about_help_default_step2),
        ),
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_voice_title),
        steps = listOf(
            stringResource(R.string.about_help_voice_step1),
            stringResource(R.string.about_help_voice_step2),
            stringResource(R.string.about_help_voice_step3),
        ),
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_vault_title),
        steps = listOf(
            stringResource(R.string.about_help_vault_step1),
            stringResource(R.string.about_help_vault_step2),
            stringResource(R.string.about_help_vault_step3),
        ),
        sensitive = true,
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_block_title),
        steps = listOf(
            stringResource(R.string.about_help_block_step1),
            stringResource(R.string.about_help_block_step2),
            stringResource(R.string.about_help_block_step3),
        ),
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_translate_title),
        steps = listOf(
            stringResource(R.string.about_help_translate_step1),
            stringResource(R.string.about_help_translate_step2),
            stringResource(R.string.about_help_translate_step3),
            stringResource(R.string.about_help_translate_step4),
        ),
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_emergency_title),
        steps = listOf(
            stringResource(R.string.about_help_emergency_step1),
            stringResource(R.string.about_help_emergency_step2),
            stringResource(R.string.about_help_emergency_step3),
            stringResource(R.string.about_help_emergency_step4),
        ),
        sensitive = true,
    ),
    HelpRecipe(
        title = stringResource(R.string.about_help_update_title),
        steps = listOf(
            stringResource(R.string.about_help_update_step1),
            stringResource(R.string.about_help_update_step2),
            stringResource(R.string.about_help_update_step3),
        ),
    ),
).filterNot { isPanicDecoy && it.sensitive }
