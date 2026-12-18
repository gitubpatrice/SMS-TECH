package com.filestech.sms.ui.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-18 (essai de la 1.35.0 sur le S24) — en mode sélection, CHAQUE ligne porte une case ronde, vide ou cochée,
 * en tête de ligne. Avant, rien n'indiquait qu'une ligne pouvait être cochée, et la seule ligne sélectionnée recevait
 * une coche posée sur sa date.
 */
class ConversationRowCaseTest {

    @get:Rule val compose = createComposeRule()

    private val selectionnee =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.conversation_selected)

    private val nom = "Alice Martin"

    private fun afficher(coche: Boolean?) {
        compose.setContent {
            ConversationRow(
                conversation = Conversation(
                    id = 1L,
                    threadId = null,
                    addresses = listOf(PhoneAddress.of("+33612345678")),
                    displayName = nom,
                    lastMessageAt = System.currentTimeMillis(),
                    lastMessagePreview = "À bientôt",
                    unreadCount = 0,
                    pinned = false,
                    archived = false,
                    muted = false,
                    inVault = false,
                    draft = null,
                ),
                onClick = {},
                coche = coche,
            )
        }
    }

    @Test
    fun horsSelection_aucuneCase() {
        afficher(coche = null)
        compose.onAllNodesWithTag(TAG_CASE_SELECTION, useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription(selectionnee, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun nonCochee_caseVideVisibleEtMuette() {
        afficher(coche = false)
        compose.onNodeWithTag(TAG_CASE_SELECTION, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithContentDescription(selectionnee, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun cochee_caseVisibleEtAnnonceeParLaLigne() {
        afficher(coche = true)
        compose.onNodeWithTag(TAG_CASE_SELECTION, useUnmergedTree = true).assertIsDisplayed()
        // TalkBack lit la ligne fusionnée : « Sélectionnée » doit y être, avec le nom.
        compose.onNode(hasClickAction() and hasContentDescription(selectionnee)).assertExists()
    }

    @Test
    fun case_enTeteDeLigne_avantLeNom() {
        afficher(coche = true)
        val case = compose.onNodeWithTag(TAG_CASE_SELECTION, useUnmergedTree = true).getBoundsInRoot()
        val titre = compose.onNodeWithText(nom, useUnmergedTree = true).getBoundsInRoot()
        // À gauche du nom, donc loin de la date, qui suit le nom à droite.
        assertThat(case.right.value).isLessThan(titre.left.value)
    }
}
