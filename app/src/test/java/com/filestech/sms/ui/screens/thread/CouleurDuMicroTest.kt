package com.filestech.sms.ui.screens.thread

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-24 (user screenshots) — the microphone was white on a white button: the button follows the theme's `primary`,
 * white with Android's monochrome dynamic colours, and the icon did not follow it.
 */
class CouleurDuMicroTest {

    private val monochrome = darkColorScheme(primary = Color.White, onPrimary = Color(0xFF1B1B1B))

    @Test
    fun auRepos_leMicroSuitLeTheme() {
        assertThat(couleurDuMicro(monochrome, enregistre = false)).isEqualTo(monochrome.onPrimary)
        assertThat(couleurDuMicro(monochrome, enregistre = false)).isNotEqualTo(monochrome.primary)
    }

    /** Pendant l'enregistrement, le bouton est rouge quel que soit le thème : le micro y reste blanc. */
    @Test
    fun enEnregistrement_leMicroResteBlancSurLeRouge() {
        assertThat(couleurDuMicro(monochrome, enregistre = true)).isEqualTo(Color.White)
    }
}
