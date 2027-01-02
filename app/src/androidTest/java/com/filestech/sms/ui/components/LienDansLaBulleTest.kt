package com.filestech.sms.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import com.filestech.sms.domain.model.Message
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-01 — **le garde-fou au toucher d'un lien, dans la bulle** : toucher un lien du corps appelle `onUrlClick`
 * avec sa cible sûre, au lieu d'ouvrir le navigateur — c'est `ThreadScreen` qui décide ensuite (`LienTouche`).
 * Contrôle négatif de `LiensDecidesTest` côté écran : retirer `onUrlClick = onUrlClick` de [MessageBubble] le fait
 * échouer.
 */
class LienDansLaBulleTest {

    @get:Rule val compose = createComposeRule()

    private fun message(corps: String) = Message(
        id = 1L,
        conversationId = 1L,
        address = "38000",
        body = corps,
        type = Message.Type.SMS,
        direction = Message.Direction.INCOMING,
        date = 1_700_000_000_000L,
        dateSent = null,
        read = true,
        starred = false,
        status = Message.Status.RECEIVED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    @Test
    fun toucherLeLienDuCorpsAppelleLeRappelAvecSaCibleSure() {
        val touches = mutableListOf<String>()
        compose.setContent {
            MessageBubble(
                onUrlClick = { touches += it },
                message = message("Votre colis est en attente : ameli.fr/suivi merci"),
                showTimestamp = false,
            )
        }

        compose.onNodeWithText("Votre colis", substring = true).performFirstLinkClick()
        compose.waitForIdle()

        // Le domaine nu a reçu « https:// » : c'est cette cible-là que `LienTouche` jugera, puis qu'on ouvrira.
        assertThat(touches).containsExactly("https://ameli.fr/suivi")
    }

    /** Audit de la 1.37.0 : un accent sans lettre après un nombre faisait planter l'ouverture de la conversation. */
    @Test
    fun unSigneSansLettreApresUnNombreSAffiche() {
        compose.setContent {
            MessageBubble(
                onUrlClick = {},
                onAddressClick = {},
                message = message("Total 1 " + Char(0x301)),
                showTimestamp = false,
            )
        }

        compose.onNodeWithText("Total 1", substring = true).assertIsDisplayed()
    }
}
