package com.filestech.sms.ui.components

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.domain.model.Message
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-01 — l'avertissement « j'ai changé de numéro » sur l'écran : sous un message REÇU seulement, l'explication
 * au toucher, et « Signaler au 33700 » seulement quand le SMS est signalable. Rien n'est envoyé ici.
 */
class NouveauNumeroEcranTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun texte(id: Int) = context.getString(id)

    private fun message(direction: Message.Direction) = Message(
        id = 1L,
        conversationId = 1L,
        address = "+33712345678",
        body = "Coucou maman, c'est moi, j'ai changé de numéro",
        type = Message.Type.SMS,
        direction = direction,
        date = 0L,
        dateSent = null,
        read = true,
        starred = false,
        status = if (direction == Message.Direction.INCOMING) Message.Status.RECEIVED else Message.Status.SENT,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    @Test
    fun messageRecuSignale_leBandeauEstSousLaBulle() {
        compose.setContent {
            MessageBubble(onUrlClick = null, message = message(Message.Direction.INCOMING), showTimestamp = false, nouveauNumero = true)
        }
        compose.onNodeWithText(texte(R.string.new_number_banner_title)).assertIsDisplayed()
        compose.onNodeWithText(texte(R.string.new_number_banner_subtitle)).assertIsDisplayed()
    }

    @Test
    fun messageRecuNonSignale_pasDeBandeau() {
        compose.setContent {
            MessageBubble(onUrlClick = null, message = message(Message.Direction.INCOMING), showTimestamp = false)
        }
        compose.onNodeWithText(texte(R.string.new_number_banner_title)).assertDoesNotExist()
    }

    @Test
    fun messageEnvoye_jamaisDeBandeau() {
        compose.setContent {
            MessageBubble(onUrlClick = null, message = message(Message.Direction.OUTGOING), showTimestamp = false, nouveauNumero = true)
        }
        compose.onNodeWithText(texte(R.string.new_number_banner_title)).assertDoesNotExist()
    }

    @Test
    fun toucherLeBandeau_ouvreLeConseil_OKLeFerme() {
        compose.setContent { NouveauNumeroBanner() }
        compose.onNodeWithText(texte(R.string.new_number_banner_title)).performClick()
        compose.onNodeWithText(texte(R.string.new_number_dialog_body)).assertIsDisplayed()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertDoesNotExist()
        compose.onNodeWithText(texte(R.string.smishing_dialog_dismiss)).performClick()
        compose.onNodeWithText(texte(R.string.new_number_dialog_body)).assertDoesNotExist()
    }

    @Test
    fun smsSignalable_leConseilProposeLe33700() {
        var demandes = 0
        compose.setContent { NouveauNumeroBanner(onSignaler33700 = { demandes++ }) }
        compose.onNodeWithText(texte(R.string.new_number_banner_title)).performClick()
        compose.onNodeWithText(texte(R.string.report_33700_action)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertThat(demandes).isEqualTo(1)
        // La fenêtre se ferme : le geste a remplacé le conseil.
        compose.onNodeWithText(texte(R.string.new_number_dialog_body)).assertDoesNotExist()
    }
}
