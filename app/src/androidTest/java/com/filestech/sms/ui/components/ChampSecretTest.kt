package com.filestech.sms.ui.components

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.then
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-06 — le champ des secrets (code de l'application, PIN du coffre, phrase d'une sauvegarde)
 * après le passage de `PasswordVisualTransformation` (déprécié) à `OutlinedSecureTextField`.
 *
 * Ce que l'ancien champ garantissait et que ces tests tiennent : rien en clair, pas même le dernier
 * caractère tapé ; ni copier ni couper ; les mêmes refus (longueur, chiffres) ; le message d'erreur
 * retiré par une frappe, pas par l'écran qui vide le champ. Et deux garanties propres à la nouvelle
 * API : le champ vidé ne garde rien dans son historique « annuler ».
 */
class ChampSecretTest {

    @get:Rule val compose = createComposeRule()

    private fun noeud() = compose.onNodeWithTag(TAG)

    /** Ce qu'un service d'accessibilité lit dans le champ (le texte « éditable » du nœud). */
    private fun texteLuParLAccessibilite(): String =
        noeud().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    /** Ce qui est dessiné à l'écran : le texte de la dernière mise en page du champ. */
    private fun texteDessine(): String {
        val resultats = mutableListOf<TextLayoutResult>()
        noeud().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(resultats)
        return resultats.single().layoutInput.text.text
    }

    @Test
    fun rien_en_clair_a_l_ecran_pas_meme_le_dernier_caractere_tape() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(etat = etat, label = "PIN", clavier = KeyboardType.NumberPassword, modifier = Modifier.testTag(TAG))
        }

        // Horloge arrêtée : un caractère révélé le reste 1,5 s (un `delay`), que l'horloge de test,
        // si elle avançait seule, sauterait avant qu'on regarde. Avec l'option Android « Afficher
        // les mots de passe » (active par défaut), le mode `System` dessinerait chaque chiffre tapé.
        compose.mainClock.autoAdvance = false
        for ((tape, attendu) in listOf("7" to "•", "3" to "••", "1" to "•••")) {
            noeud().performTextInput(tape)
            compose.mainClock.advanceTimeByFrame()
            assertThat(texteDessine()).isEqualTo(attendu)
        }
        assertThat(etat.text.toString()).isEqualTo("731")
        assertThat(noeud().fetchSemanticsNode().config.contains(SemanticsProperties.Password)).isTrue()
    }

    /**
     * Ce que reçoit VRAIMENT un service d'accessibilité : le texte de chaque nœud d'accessibilité
     * Android que la vue Compose fabrique, un par nœud sémantique (arbre non fusionné, celui que lit
     * le pont `AndroidComposeViewAccessibilityDelegateCompat`).
     */
    private fun textesDesNoeudsDAccessibilite(): List<String> {
        val textes = mutableListOf<String>()
        val noeuds = compose.onAllNodes(SemanticsMatcher("tout nœud") { true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
        compose.runOnUiThread {
            val vue = (noeuds.first().root as ViewRootForTest).view
            val fournisseur = checkNotNull(vue.accessibilityNodeProvider)
            for (noeud in noeuds) {
                if (noeud.parent == null) continue
                val info = fournisseur.createAccessibilityNodeInfo(noeud.id) ?: continue
                info.text?.let { textes += it.toString() }
                info.contentDescription?.let { textes += it.toString() }
            }
        }
        return textes
    }

    /**
     * Le défaut du champ sécurisé de Compose 1.13 : il donne le texte en clair à l'accessibilité
     * (le nœud, et l'événement envoyé à chaque frappe, qui porte l'ancien et le nouveau texte).
     */
    @Test
    fun rien_en_clair_dans_les_noeuds_d_accessibilite_android() {
        val etat = TextFieldState()
        var enClair by mutableStateOf(false)
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "PIN",
                clavier = KeyboardType.NumberPassword,
                enClair = enClair,
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("4821")
        compose.waitForIdle()

        val masques = textesDesNoeudsDAccessibilite()
        assertThat(masques).contains("••••")
        assertThat(masques.filter { "4821" in it }).isEmpty()

        // Témoin : la méthode voit bien le texte du champ quand il est affiché.
        enClair = true
        compose.waitForIdle()
        assertThat(textesDesNoeudsDAccessibilite().filter { "4821" in it }).isNotEmpty()
    }

    @Test
    fun rien_en_clair_pour_l_accessibilite() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(etat = etat, label = "PIN", clavier = KeyboardType.NumberPassword, modifier = Modifier.testTag(TAG))
        }
        noeud().performTextInput("4821")

        assertThat(texteLuParLAccessibilite()).isEqualTo("••••")
        compose.runOnIdle { etat.effacerLeSecret() }
        compose.waitForIdle()
        assertThat(texteLuParLAccessibilite()).isEmpty()
    }

    @Test
    fun en_clair_sur_demande_seulement() {
        val etat = TextFieldState()
        var enClair by mutableStateOf(false)
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "Phrase",
                clavier = KeyboardType.Password,
                enClair = enClair,
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("abc")
        assertThat(texteDessine()).isEqualTo("•••")
        assertThat(texteLuParLAccessibilite()).isEqualTo("•••")

        enClair = true
        compose.waitForIdle()
        assertThat(texteDessine()).isEqualTo("abc")
        assertThat(texteLuParLAccessibilite()).isEqualTo("abc")

        enClair = false
        compose.waitForIdle()
        assertThat(texteDessine()).isEqualTo("•••")
        assertThat(texteLuParLAccessibilite()).isEqualTo("•••")
    }

    @Test
    fun ni_copier_ni_couper() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(etat = etat, label = "PIN", clavier = KeyboardType.Password, modifier = Modifier.testTag(TAG))
        }
        noeud().performTextInput("secret")
        val config = noeud().fetchSemanticsNode().config
        assertThat(config.contains(SemanticsActions.CopyText)).isFalse()
        assertThat(config.contains(SemanticsActions.CutText)).isFalse()
    }

    /** L'écran de verrouillage : 12 chiffres au plus, et une frappe refusée l'est en entier. */
    @Test
    fun chiffres_seulement_et_longueur_refusee() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "PIN",
                clavier = KeyboardType.NumberPassword,
                filtre = InputTransformation.maxLengthReject(12).then(ChiffresSeulement),
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("12a")
        assertThat(etat.text.toString()).isEmpty()
        noeud().performTextInput("1234567890")
        noeud().performTextInput("123")
        assertThat(etat.text.toString()).isEqualTo("1234567890")
        noeud().performTextInput("12")
        assertThat(etat.text.toString()).isEqualTo("123456789012")
    }

    /** Le PIN du coffre : 64 caractères, un collage trop long est coupé comme le faisait `take(64)`. */
    @Test
    fun longueur_coupee() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "PIN",
                clavier = KeyboardType.Password,
                filtre = InputTransformation.maxLengthTrim(64),
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("x".repeat(70))
        assertThat(etat.text.toString()).isEqualTo("x".repeat(64))
    }

    @Test
    fun le_message_part_a_la_frappe_pas_quand_l_ecran_vide_le_champ() {
        val etat = TextFieldState()
        var frappes = 0
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "PIN",
                clavier = KeyboardType.NumberPassword,
                filtre = InputTransformation.maxLengthReject(12).then(ChiffresSeulement),
                onSaisie = { frappes++ },
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("12")
        assertThat(frappes).isEqualTo(1)

        compose.runOnIdle { etat.effacerLeSecret() }
        compose.waitForIdle()
        assertThat(frappes).isEqualTo(1)

        // Une frappe refusée ne compte pas : l'ancien `onValueChange` ne l'aurait pas acceptée non plus.
        noeud().performTextInput("a")
        assertThat(frappes).isEqualTo(1)
        noeud().performTextInput("3")
        assertThat(frappes).isEqualTo(2)
    }

    @Test
    fun le_secret_copie_puis_efface_ne_reste_ni_dans_le_champ_ni_dans_l_historique() {
        val etat = TextFieldState()
        compose.setContent {
            ChampSecret(etat = etat, label = "PIN", clavier = KeyboardType.Password, modifier = Modifier.testTag(TAG))
        }
        noeud().performTextInput("4821")

        val copie = compose.runOnIdle { etat.copierLeSecret() }
        assertThat(copie.concatToString()).isEqualTo("4821")

        compose.runOnIdle {
            etat.effacerLeSecret()
            assertThat(etat.text.toString()).isEmpty()
            assertThat(etat.undoState.canUndo).isFalse()
            etat.undoState.undo()
            assertThat(etat.text.toString()).isEmpty()
        }
    }

    @Test
    fun la_touche_du_clavier_declenche_l_action() {
        val etat = TextFieldState()
        var actions = 0
        compose.setContent {
            ChampSecret(
                etat = etat,
                label = "Phrase",
                clavier = KeyboardType.Password,
                imeAction = ImeAction.Done,
                onAction = { actions++ },
                modifier = Modifier.testTag(TAG),
            )
        }
        noeud().performTextInput("abcdefgh")
        noeud().performImeAction()
        assertThat(actions).isEqualTo(1)
    }

    private companion object {
        const val TAG = "champ_secret"
    }
}
