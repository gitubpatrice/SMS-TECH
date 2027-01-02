package com.filestech.sms.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 2027-01-02 (demande d'un utilisateur) — la ligne sous une bulle donne-t-elle la date avec l'heure
 * (`Appearance.showMessageDate`) ? Posé par [SmsTechTheme], comme [LocalMessageTextFactor] : les trois bulles (texte,
 * photo, vocal) le lisent sans qu'un paramètre de plus les traverse. `false` hors thème (aperçus, tests).
 */
internal val LocalDateDesMessages = staticCompositionLocalOf { false }

/**
 * 2027-01-02 (demande d'un utilisateur) — la couleur des bulles envoyées d'une conversation qui n'a pas la sienne
 * (`Appearance.defaultBubbleColorArgb`) ; `null` = le bleu de l'application.
 */
internal val LocalCouleurDesBulles = staticCompositionLocalOf<Int?> { null }

/**
 * La couleur d'une bulle envoyée, texte, photo, fichier ou vocal : [choisie] pour la conversation ou par défaut, sinon
 * le bleu de l'application. Son texte est toujours blanc, contre lequel la palette est contrôlée ([BubbleColorPalette]).
 *
 * Les photos, les fichiers et les vocaux ignoraient la couleur choisie et prenaient celle du thème : bleu clair en
 * thème sombre, ou tirée du fond d'écran, à côté de bulles de texte au bleu fixe.
 */
internal fun fondDeBulleEnvoyee(choisie: Int?): Color = choisie?.let { Color(it) } ?: BrandBlue

/**
 * [couleur], éclaircie (ou foncée) juste assez pour se voir en contour sur [fond]. Un vocal envoyé n'a pas de fond : le
 * bleu marine ou l'indigo, choisis contre du texte blanc, n'y faisaient que 2:1 en thème sombre.
 */
internal fun contourLisible(couleur: Color, fond: Color): Color {
    val vers = onBrandContainer(fond)
    return (0..PAS_DU_CONTOUR).asSequence()
        .map { lerp(couleur, vers, it.toFloat() / PAS_DU_CONTOUR) }
        .firstOrNull { contrastRatioAgainst(it, fond) >= CONTRASTE_D_UN_TRAIT }
        ?: vers
}

/** WCAG 1.4.11 : un élément graphique, et non du texte. */
private const val CONTRASTE_D_UN_TRAIT = 3.0
private const val PAS_DU_CONTOUR = 20
