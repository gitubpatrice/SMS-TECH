package com.filestech.sms.ui.components

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.security.PinVerdict
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-06 — la fenêtre de saisie du PIN du coffre après le passage à [ChampSecret]. Elle n'était
 * couverte par aucun test : le comportement qu'elle avait avec l'ancien champ est fixé ici.
 *
 * Le secret part en `CharArray` (le texte exact tapé), le champ est vidé avant la vérification, un
 * code refusé affiche le message et une frappe le retire. Et le PIN tapé ne survit pas à la
 * recréation de l'activité : l'état n'est pas « saveable » (il finirait dans l'état sauvegardé que
 * le système garde hors de l'application).
 */
class PinEntryDialogTest {

    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    // Pas `hasSetTextAction()` : un champ désactivé (pendant la vérification) n'a plus cette action.
    private fun champ() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))

    private fun valider() = compose.onNodeWithText(VALIDER)

    private fun texteDuChamp(): String =
        champ().fetchSemanticsNode().config.getOrNull(SemanticsProperties.InputText)?.text.orEmpty()

    @Test
    fun le_secret_tape_part_tel_quel_et_le_champ_est_vide_avant_la_verification() {
        val recus = mutableListOf<String>()
        var verifie = 0
        // La vérification attend le feu vert du test : on regarde le champ PENDANT qu'elle tourne.
        val feuVert = CompletableDeferred<Unit>()
        compose.setContent {
            PinEntryDialog(
                title = "Coffre",
                confirmLabel = VALIDER,
                onVerify = { pin ->
                    recus += pin.concatToString()
                    feuVert.await()
                    PinVerdict.Ok
                },
                onVerified = { verifie++ },
                onCancel = {},
            )
        }
        valider().assertIsNotEnabled()
        champ().performTextInput("4821")
        valider().assertIsEnabled()

        valider().performClick()
        compose.waitForIdle()
        assertThat(recus).containsExactly("4821")
        assertThat(texteDuChamp()).isEmpty()
        assertThat(verifie).isEqualTo(0)

        feuVert.complete(Unit)
        compose.waitForIdle()
        assertThat(verifie).isEqualTo(1)
    }

    @Test
    fun un_code_refuse_affiche_le_message_et_une_frappe_le_retire() {
        val message = context.getString(R.string.pin_error_invalid)
        compose.setContent {
            PinEntryDialog(
                title = "Coffre",
                confirmLabel = VALIDER,
                onVerify = { PinVerdict.Invalid },
                onVerified = {},
                onCancel = {},
            )
        }
        champ().performTextInput("0000")
        valider().performClick()
        compose.waitForIdle()
        assertThat(compose.onAllNodesWithText(message).fetchSemanticsNodes()).hasSize(1)
        assertThat(texteDuChamp()).isEmpty()

        champ().performTextInput("1")
        compose.waitForIdle()
        assertThat(compose.onAllNodesWithText(message).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun le_pin_tape_ne_survit_pas_a_la_recreation() {
        val restauration = StateRestorationTester(compose)
        restauration.setContent {
            PinEntryDialog(
                title = "Coffre",
                confirmLabel = VALIDER,
                onVerify = { PinVerdict.Ok },
                onVerified = {},
                onCancel = {},
            )
        }
        champ().performTextInput("4821")
        assertThat(texteDuChamp()).isEqualTo("4821")

        restauration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertThat(texteDuChamp()).isEmpty()
        valider().assertIsNotEnabled()
    }

    private companion object {
        const val VALIDER = "Déverrouiller"
    }
}
