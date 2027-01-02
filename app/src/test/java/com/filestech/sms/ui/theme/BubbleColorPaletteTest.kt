package com.filestech.sms.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/** 2027-01-02 — la palette promettait 4,5:1 contre le texte blanc dans un commentaire ; l'orange n'atteignait que 3,79. */
class BubbleColorPaletteTest {

    private fun contrasteDuBlanc(fond: Color) = contrastRatioAgainst(Color.White, fond)

    private val couleurs = BubbleColorPalette.OPTIONS.map { it.color.toArgb() }

    @Test
    fun `le texte blanc est lisible sur chaque couleur`() {
        BubbleColorPalette.OPTIONS.forEach { option ->
            val nom = "#%08X".format(option.color.toArgb())
            assertWithMessage(nom).that(contrasteDuBlanc(option.color)).isAtLeast(4.5)
        }
        // Le calcul sait dire non : l'ancien orange.
        assertThat(contrasteDuBlanc(Color(ANCIEN_ORANGE))).isLessThan(4.5)
    }

    @Test
    fun `l'ancien orange enregistre devient une couleur de la palette`() {
        val ancien = ANCIEN_ORANGE.toInt()
        assertThat(couleurs).doesNotContain(ancien)
        assertThat(couleurs).contains(BubbleColorPalette.actuelle(ancien))
    }

    @Test
    fun `toute autre couleur est rendue telle quelle`() {
        couleurs.forEach { assertThat(BubbleColorPalette.actuelle(it)).isEqualTo(it) }
        // Une teinte retirée de la palette en 1.19.0 reste celle que l'utilisateur avait choisie.
        val vertRetire = 0xFF2E7D32.toInt()
        assertThat(BubbleColorPalette.actuelle(vertRetire)).isEqualTo(vertRetire)
    }

    @Test
    fun `le contour d'un vocal se voit sur tous les fonds`() {
        val fonds = listOf(Color.White, Color(0xFFF6F7FB), Color(0xFF1B1B1F), Color(0xFF0B1220), Color.Black)
        for (fond in fonds) {
            for (option in BubbleColorPalette.OPTIONS) {
                assertThat(contrastRatioAgainst(contourLisible(option.color, fond), fond)).isAtLeast(3.0)
            }
        }
        // Témoin : sans correction, l'indigo ne se voyait pas sur le fond sombre ; sur le clair, rien ne bouge.
        val indigo = Color(0xFF4527A0)
        assertThat(contrastRatioAgainst(indigo, Color(0xFF1B1B1F))).isLessThan(3.0)
        assertThat(contourLisible(indigo, Color.White)).isEqualTo(indigo)
    }

    @Test
    fun `sans couleur choisie, toutes les bulles ont le bleu de l'application`() {
        assertThat(fondDeBulleEnvoyee(null)).isEqualTo(BubbleColorPalette.BRAND_BLUE)
    }

    private companion object {
        const val ANCIEN_ORANGE = 0xFFE65100
    }
}
