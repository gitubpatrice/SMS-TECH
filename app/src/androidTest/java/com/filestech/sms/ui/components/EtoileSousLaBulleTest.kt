package com.filestech.sms.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.data.voice.VoicePlaybackController
import com.filestech.sms.domain.model.Attachment
import com.filestech.sms.domain.model.Message
import org.junit.Rule
import org.junit.Test

/**
 * 2026-12-24 (courriel d'une utilisatrice) — un message étoilé montre son étoile sous la bulle, sur les TROIS bulles
 * (texte, photo, vocal), même quand sa ligne d'heure ne s'affiche pas.
 */
class EtoileSousLaBulleTest {

    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun etoiles(n: Int) = compose
        .onAllNodesWithContentDescription(context.getString(R.string.message_starred_cd))
        .assertCountEquals(n)

    private fun heures(n: Int) = compose
        .onAllNodesWithText(context.getString(R.string.thread_status_delivered), substring = true)
        .assertCountEquals(n)

    @Test
    fun texte_etoileSansHeure() {
        compose.setContent { Texte(starred = true, heure = false) }
        etoiles(1)
        heures(0)
    }

    @Test
    fun texte_etoileAvecHeure() {
        compose.setContent { Texte(starred = true, heure = true) }
        etoiles(1)
        heures(1)
    }

    @Test
    fun texte_nonEtoile_aucuneEtoile() {
        compose.setContent { Texte(starred = false, heure = true) }
        etoiles(0)
        heures(1)
    }

    @Test
    fun photo_etoileSansHeure() {
        compose.setContent {
            MediaAttachmentBubble(
                message = message(starred = true),
                attachment = piece("image/jpeg"),
                showTimestamp = false,
                onUrlClick = null,
                onOuvrirPieceJointe = {},
                onDelete = {},
                onReply = {},
                onReact = null,
                onRemoveReaction = {},
            )
        }
        etoiles(1)
    }

    @Test
    fun vocal_etoileSansHeure() {
        compose.setContent {
            AudioMessageBubble(
                message = message(starred = true),
                audio = piece("audio/mp4"),
                playbackProvider = { VoicePlaybackController.PlaybackState() },
                onTogglePlay = {},
                onSeekTo = {},
            )
        }
        etoiles(1)
    }

    @Composable
    private fun Texte(starred: Boolean, heure: Boolean) =
        MessageBubble(onUrlClick = null, message = message(starred), showTimestamp = heure)

    private fun message(starred: Boolean) = Message(
        id = 7L,
        conversationId = 1L,
        address = "+33612345678",
        body = "Bonjour",
        type = Message.Type.SMS,
        direction = Message.Direction.OUTGOING,
        date = 1_794_393_840_000L,
        dateSent = null,
        read = true,
        starred = starred,
        status = Message.Status.DELIVERED,
        errorCode = null,
        attachmentsCount = 0,
        subId = null,
        scheduledAt = null,
    )

    private fun piece(type: String) = Attachment(10L, 7L, type, "piece", 1_000L, "/inexistant/piece", null, null, 3_000L)
}
