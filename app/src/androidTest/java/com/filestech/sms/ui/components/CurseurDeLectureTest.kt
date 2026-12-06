package com.filestech.sms.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-06 — le curseur des vocaux après le passage à `Slider(state = …)` (Material 3 1.5.0).
 *
 * La correction proposée par la bibliothèque, `rememberSliderState(value)`, ne lit la valeur qu'à la
 * création de l'état : pendant la lecture, le curseur serait resté au début. Ces tests tiennent les
 * deux comportements de l'ancienne surcharge `Slider(value = …)` : le curseur suit la position
 * venue de l'extérieur, et un geste passe par `onValueChange` sans le déplacer lui-même.
 */
class CurseurDeLectureTest {

    @get:Rule val compose = createComposeRule()

    private fun valeurAffichee(): Float =
        compose.onNodeWithTag(TAG).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    @Test
    fun le_curseur_suit_la_position_du_lecteur() {
        var progression by mutableFloatStateOf(0.1f)
        compose.setContent {
            CurseurDeLecture(progression = progression, onValueChange = {}, modifier = Modifier.testTag(TAG))
        }
        assertThat(valeurAffichee()).isWithin(EPSILON).of(0.1f)

        progression = 0.6f
        compose.waitForIdle()
        assertThat(valeurAffichee()).isWithin(EPSILON).of(0.6f)

        progression = 0.95f
        compose.waitForIdle()
        assertThat(valeurAffichee()).isWithin(EPSILON).of(0.95f)
    }

    @Test
    fun un_geste_passe_par_onValueChange_sans_deplacer_le_curseur_lui_meme() {
        val demandes = mutableListOf<Float>()
        compose.setContent {
            CurseurDeLecture(progression = 0.2f, onValueChange = { demandes += it }, modifier = Modifier.testTag(TAG))
        }
        val accepte = compose.runOnIdle {
            compose.onNodeWithTag(TAG).fetchSemanticsNode().config[SemanticsActions.SetProgress].action!!(0.7f)
        }

        assertThat(accepte).isTrue()
        assertThat(demandes).hasSize(1)
        assertThat(demandes.single()).isWithin(EPSILON).of(0.7f)
        // Personne n'a fait chercher le lecteur : la position affichée reste la sienne.
        compose.waitForIdle()
        assertThat(valeurAffichee()).isWithin(EPSILON).of(0.2f)
    }

    /** Vocal vide ou en cours d'envoi : `enabled = false` doit arriver jusqu'au curseur (TalkBack le dit inactif). */
    @Test
    fun desactive_le_curseur_est_annonce_inactif() {
        var actif by mutableStateOf(true)
        compose.setContent {
            CurseurDeLecture(progression = 0f, onValueChange = {}, enabled = actif, modifier = Modifier.testTag(TAG))
        }
        fun inactif() = compose.onNodeWithTag(TAG).fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        assertThat(inactif()).isFalse()

        actif = false
        compose.waitForIdle()
        assertThat(inactif()).isTrue()
    }

    private companion object {
        const val TAG = "curseur"
        const val EPSILON = 0.001f
    }
}
