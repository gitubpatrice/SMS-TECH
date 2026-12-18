package com.filestech.sms.ui.screens.conversations

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-06 — le glissement d'une ligne de la liste après le retrait de `confirmValueChange`
 * (Material 3 1.5.0) : à gauche, le fil s'ouvre UNE fois ; à droite, la suppression est demandée
 * UNE fois ; la ligne revient en place ; un petit geste ne fait rien ; en mode sélection, rien.
 *
 * `une_ouverture_par_geste_meme_si_le_rappel_change` tient le bug de la v1.23.2 (un geste ouvrait
 * le fil trois ou quatre fois) ; `la_ligne_sauvegardee_est_en_place` tient le piège propre à la
 * nouvelle API : une ligne sauvegardée « glissée » rouvrirait le fil au retour sur la liste.
 */
class LigneGlissableTest {

    @get:Rule val compose = createComposeRule()

    private var versLaFin = 0
    private var versLeDebut = 0

    private fun decalageDeLaLigne() = compose.onNodeWithTag(LIGNE).getBoundsInRoot().left

    @Composable
    private fun Ligne(actif: Boolean = true, onDebut: (() -> Unit)? = { versLeDebut++ }) {
        LigneGlissable(
            actif = actif,
            onGlisseVersLaFin = { versLaFin++ },
            onGlisseVersLeDebut = onDebut,
            fond = {},
            modifier = Modifier.testTag(CADRE),
        ) {
            Box(Modifier.fillMaxWidth().height(72.dp).testTag(LIGNE)) { Text("Alice") }
        }
    }

    @Test
    fun glisser_a_gauche_ouvre_le_fil_une_fois_et_la_ligne_revient() {
        compose.setContent { Ligne() }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(1)
        assertThat(versLaFin).isEqualTo(0)
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
    }

    @Test
    fun glisser_a_droite_demande_la_suppression_une_fois_et_la_ligne_revient() {
        compose.setContent { Ligne() }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertThat(versLaFin).isEqualTo(1)
        assertThat(versLeDebut).isEqualTo(0)
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
    }

    /** Un geste lent : l'ancienne API rappelait à chaque image du glissement, d'où le verrou de la v1.23.2. */
    @Test
    fun un_geste_lent_n_ouvre_le_fil_qu_une_fois() {
        compose.setContent { Ligne() }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft(durationMillis = 1_500) }
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(1)
    }

    /** Le parent recompose avec un rappel neuf dès que le fil s'ouvre : il ne doit pas le rouvrir. */
    @Test
    fun une_ouverture_par_geste_meme_si_le_rappel_change() {
        var generation by mutableIntStateOf(0)
        compose.setContent {
            val vue = generation
            Ligne(onDebut = { versLeDebut++; generation = vue + 1 })
        }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(versLeDebut).isEqualTo(1)
        assertThat(generation).isEqualTo(1)

        // Un second geste ouvre encore, une fois : la ligne n'est pas restée bloquée au bord.
        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(versLeDebut).isEqualTo(2)
    }

    @Test
    fun un_petit_geste_ne_fait_rien() {
        compose.setContent { Ligne() }

        // Lent : un coup RAPIDE, même court, passe le seuil de vitesse de la bibliothèque (125 dp/s)
        // et glisse la ligne jusqu'au bout — avant la migration comme après.
        compose.onNodeWithTag(CADRE).performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - width * 0.15f, durationMillis = 1_500)
        }
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(0)
        assertThat(versLaFin).isEqualTo(0)
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
    }

    @Test
    fun en_mode_selection_aucun_glissement() {
        compose.setContent { Ligne(actif = false) }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft() }
        compose.onNodeWithTag(CADRE).performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(0)
        assertThat(versLaFin).isEqualTo(0)
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
    }

    /**
     * 2026-12-18 (courriel du 2026-12-17) — un sens réglé sur « Aucune action » : la ligne ne suit pas le doigt.
     * Mesuré doigt posé : une fois relâchée, la ligne revient en place dans les deux cas, et un test qui ne
     * regarderait qu'après ne pourrait pas échouer. L'autre sens sert de témoin : là, la ligne suit le doigt.
     */
    @Test
    fun un_sens_sans_action_ne_suit_pas_le_doigt() {
        compose.setContent { Ligne(onDebut = null) }

        compose.onNodeWithTag(CADRE).performTouchInput { down(center); moveBy(Offset(width * 0.25f, 0f)) }
        assertThat(decalageDeLaLigne()).isGreaterThan(0.dp)
        compose.onNodeWithTag(CADRE).performTouchInput { up() }
        compose.waitForIdle()

        compose.onNodeWithTag(CADRE).performTouchInput { down(center); moveBy(Offset(-width * 0.25f, 0f)) }
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
        compose.onNodeWithTag(CADRE).performTouchInput { up() }
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(0)
    }

    /**
     * Ouvrir le fil retire la liste de l'écran et sauvegarde l'état de la ligne. Il doit l'être « en
     * place » : restaurée « glissée », la ligne rappellerait `onDismiss` et rouvrirait le fil.
     */
    @Test
    fun la_ligne_sauvegardee_est_en_place() {
        val restauration = StateRestorationTester(compose)
        restauration.setContent { Ligne() }

        compose.onNodeWithTag(CADRE).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertThat(versLeDebut).isEqualTo(1)

        restauration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertThat(versLeDebut).isEqualTo(1)
        assertThat(decalageDeLaLigne()).isEqualTo(0.dp)
    }

    private companion object {
        const val CADRE = "cadre"
        const val LIGNE = "ligne"
    }
}
