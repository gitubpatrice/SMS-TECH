package com.filestech.sms.ui.screens.conversations

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2027-01-01 (Santiago, Galaxy S25) — avec l'icône des bloquées, il reste peu de place au titre : « SMS Tech » passait
 * sur deux lignes. Il tient désormais sur une ligne, entier, en rétrécissant. Le titre est passé en clair : le nom de
 * la version de debug, « SMS Tech (debug) », est deux fois plus long que celui que l'on publie.
 */
class TitreDeLaListeTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun leTitreTientSurUneLigneAuReglageDeTexteNormal() = verifier(echelle = 1f)

    @Test
    fun leTitreTientSurUneLigneAvecUnTexteAgrandi() = verifier(echelle = 1.3f)

    private fun verifier(echelle: Float) {
        compose.setContent {
            val densite = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(densite, echelle),
                LocalTextStyle provides MaterialTheme.typography.titleLarge,
            ) {
                Box(Modifier.width(92.dp)) { TexteDuTitre("SMS Tech") }
            }
        }

        val mesures = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("SMS Tech")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(mesures) }

        val mesure = mesures.single()
        assertThat(mesure.lineCount).isEqualTo(1)
        assertThat(mesure.isLineEllipsized(0)).isFalse()
        assertThat(mesure.hasVisualOverflow).isFalse()
    }
}
