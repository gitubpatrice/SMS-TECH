package com.filestech.sms.ui.components

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.domain.smishing.Signalement33700
import com.filestech.sms.domain.smishing.SmishingReason
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-01 — le signalement au 33700, sur l'écran : l'entrée du menu ⋮ (présente seulement quand le SMS est
 * signalable), le bouton de la fenêtre « Pourquoi cet avertissement ? », la confirmation, et les réponses prêtes du
 * fil du 33700. Rien n'est envoyé ici : les gestes sont des compteurs.
 */
class Signalement33700EcranTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun texte(id: Int, vararg args: Any) = context.getString(id, *args)

    @Test
    fun menuDUnSmsSignalable_proposeLeSignalement() {
        var demandes = 0
        compose.setContent { BubbleMenuTrigger(onDelete = {}, onSignaler33700 = { demandes++ }) }
        compose.onNodeWithContentDescription(texte(R.string.action_message_actions)).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertThat(demandes).isEqualTo(1)
    }

    @Test
    fun menuDUnSmsNonSignalable_neLeProposePas() {
        compose.setContent { BubbleMenuTrigger(onDelete = {}) }
        compose.onNodeWithContentDescription(texte(R.string.action_message_actions)).performClick()
        compose.onNodeWithText(texte(R.string.action_delete)).assertIsDisplayed()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertDoesNotExist()
    }

    @Test
    fun bandeauDArnaque_laFenetreDExplicationProposeLeSignalement() {
        var demandes = 0
        compose.setContent {
            SmishingBanner(reasons = listOf(SmishingReason.UrlShortener), onSignaler33700 = { demandes++ })
        }
        compose.onNodeWithText(texte(R.string.smishing_banner_title)).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertThat(demandes).isEqualTo(1)
        // La fenêtre se ferme : le geste a remplacé l'explication.
        compose.onNodeWithText(texte(R.string.smishing_dialog_title)).assertDoesNotExist()
    }

    @Test
    fun bandeauDArnaqueNonSignalable_sansBoutonDeSignalement() {
        compose.setContent { SmishingBanner(reasons = listOf(SmishingReason.UrlShortener)) }
        compose.onNodeWithText(texte(R.string.smishing_banner_title)).performClick()
        compose.onNodeWithText(texte(R.string.smishing_dialog_title)).assertIsDisplayed()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertDoesNotExist()
    }

    @Test
    fun confirmation_seulSignalerEnvoie() {
        var confirmes = 0
        var annules = 0
        compose.setContent { ConfirmationSignalement33700(onConfirmer = { confirmes++ }, onAnnuler = { annules++ }) }
        compose.onNodeWithText(texte(R.string.report_33700_confirm_title)).assertIsDisplayed()
        compose.onNodeWithText(texte(R.string.action_cancel)).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_confirm)).performClick()
        compose.waitForIdle()
        assertThat(annules).isEqualTo(1)
        assertThat(confirmes).isEqualTo(1)
    }

    @Test
    fun reponsesPretes_chaqueReponseVaDansLeChamp() {
        val utilisees = mutableListOf<String>()
        var termines = 0
        val reponses = Signalement33700.Reponses(numero = "0799999999", date = "2604", heure = "1210")
        compose.setContent {
            ReponsesAu33700(reponses = reponses, onUtiliser = { utilisees += it }, onTerminer = { termines++ })
        }
        compose.onNodeWithText(texte(R.string.report_33700_answer_number, "0799999999")).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_answer_date, "2604")).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_answer_time, "1210")).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_done)).performClick()
        compose.waitForIdle()
        assertThat(utilisees).containsExactly("0799999999", "2604", "1210").inOrder()
        assertThat(termines).isEqualTo(1)
    }
}
