package com.filestech.sms.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.filestech.sms.domain.settings.Appearance
import com.filestech.sms.domain.settings.ThemeMode
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-19 (Patrice, S24 FE) — avec les couleurs dynamiques de One UI, le fond de l'écran était gris clair et les
 * lignes blanches : une bande grise autour du champ de recherche de la liste. Le schéma de l'appli garde un seul fond,
 * celui des lignes, comme ses quatre palettes. Les couleurs dynamiques sont simulées ici « à la Samsung » : fond et
 * surface différents, en clair comme en sombre.
 */
class ColorSchemeForTest {

    private companion object {
        val GRIS_DU_FOND = Color(0xFFF2F2F7)
        val BLANC = Color(0xFFFFFFFF)
        val TEXTE_DU_FOND = Color(0xFF303036)
        val TEXTE_DES_LIGNES = Color(0xFF1A1A1C)
        val FOND_SOMBRE = Color(0xFF0E0E10)
        val LIGNES_SOMBRES = Color(0xFF1E1E22)
        val TEXTE_SOMBRE_DU_FOND = Color(0xFFD0D0D6)
        val TEXTE_SOMBRE_DES_LIGNES = Color(0xFFE6E6EA)
        val ACCENT_ARGB = 0xFF00AA44.toInt()

        val SAMSUNG: (Boolean) -> ColorScheme = { dark ->
            if (dark) {
                darkColorScheme(
                    background = FOND_SOMBRE,
                    onBackground = TEXTE_SOMBRE_DU_FOND,
                    surface = LIGNES_SOMBRES,
                    onSurface = TEXTE_SOMBRE_DES_LIGNES,
                )
            } else {
                lightColorScheme(
                    background = GRIS_DU_FOND,
                    onBackground = TEXTE_DU_FOND,
                    surface = BLANC,
                    onSurface = TEXTE_DES_LIGNES,
                )
            }
        }
    }

    @Test
    fun couleursDynamiquesClaires_lEcranALeFondDesLignes() {
        val schema = colorSchemeFor(Appearance(themeMode = ThemeMode.LIGHT), useDark = false, dynamic = SAMSUNG)

        assertThat(schema.background).isEqualTo(BLANC)
        assertThat(schema.onBackground).isEqualTo(TEXTE_DES_LIGNES)
        assertThat(schema.surface).isEqualTo(BLANC)
        // Ce que l'appli ajustait déjà : la barre de message aux couleurs de la marque.
        assertThat(schema.inverseSurface).isEqualTo(SnackbarBg)
    }

    @Test
    fun couleursDynamiquesSombres_lEcranALeFondDesLignes() {
        val schema = colorSchemeFor(Appearance(themeMode = ThemeMode.DARK), useDark = true, dynamic = SAMSUNG)

        assertThat(schema.background).isEqualTo(LIGNES_SOMBRES)
        assertThat(schema.onBackground).isEqualTo(TEXTE_SOMBRE_DES_LIGNES)
        assertThat(schema.inverseSurface).isEqualTo(SnackbarBg)
    }

    @Test
    fun couleursDynamiquesSombresEnNoirPur_toutEstNoir() {
        val appearance = Appearance(themeMode = ThemeMode.DARK, amoledTrueBlack = true)

        val schema = colorSchemeFor(appearance, useDark = true, dynamic = SAMSUNG)

        assertThat(schema.background).isEqualTo(Color.Black)
        assertThat(schema.surface).isEqualTo(Color.Black)
    }

    @Test
    fun couleurPersonnalisee_gardeeAvecLesCouleursDynamiques() {
        val appearance = Appearance(themeMode = ThemeMode.LIGHT, customAccentArgb = ACCENT_ARGB)

        val schema = colorSchemeFor(appearance, useDark = false, dynamic = SAMSUNG)

        assertThat(schema.primary).isEqualTo(Color(ACCENT_ARGB))
        assertThat(schema.background).isEqualTo(BLANC)
    }

    @Test
    fun darkTech_neSuitPasLesCouleursDynamiques() {
        val schema = colorSchemeFor(Appearance(themeMode = ThemeMode.DARK_TECH), useDark = true, dynamic = SAMSUNG)

        assertThat(schema.background).isEqualTo(darkTechScheme().background)
        assertThat(schema.primary).isEqualTo(darkTechScheme().primary)
    }

    /** Ce que le correctif recopie : dans les palettes de l'appli, l'écran et les lignes n'ont qu'un fond. */
    @Test
    fun palettesDeLAppli_unSeulFond() {
        val reglages = listOf(
            Appearance(themeMode = ThemeMode.LIGHT) to false,
            Appearance(themeMode = ThemeMode.DARK) to true,
            Appearance(themeMode = ThemeMode.DARK, amoledTrueBlack = true) to true,
            Appearance(themeMode = ThemeMode.DARK_TECH) to true,
        )

        reglages.forEach { (appearance, dark) ->
            val schema = colorSchemeFor(appearance, useDark = dark, dynamic = null)

            assertThat(schema.background).isEqualTo(schema.surface)
            assertThat(schema.onBackground).isEqualTo(schema.onSurface)
        }
    }
}
