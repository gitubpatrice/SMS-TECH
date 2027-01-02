package com.filestech.sms.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.filestech.sms.R
import com.filestech.sms.data.voice.VoicePlaybackController
import com.filestech.sms.domain.model.Attachment
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.Message
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.ui.theme.BubbleColorPalette
import com.filestech.sms.ui.theme.LocalDateDesMessages
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2027-01-02 (demande d'un utilisateur) — la couleur d'une conversation face à celle des réglages, sur les bulles qui
 * l'ignoraient, et la date à côté de l'heure.
 */
class CouleurEtDateDesBullesTest {

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val bleu = BubbleColorPalette.BRAND_BLUE.toArgb()

    private var enregistree: Int? = JAMAIS

    private fun fenetre(actuelle: Int?, reglages: Int?) = compose.setContent {
        AppearanceDialog(
            conversation = conversation(actuelle),
            defaultBubbleColorArgb = reglages,
            onDismiss = {},
            onConfirm = { couleur, _ -> enregistree = couleur },
        )
    }

    private fun conversation(couleur: Int?) = Conversation(
        id = 1L,
        threadId = null,
        addresses = listOf(PhoneAddress.of("+33612345678")),
        displayName = "Zoé Martin",
        lastMessageAt = UN_JOUR_DE_2024,
        lastMessagePreview = "ok",
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
        bubbleColorArgb = couleur,
    )

    private fun toucher(texte: Int) = compose.onNodeWithText(context.getString(texte)).performClick()

    @Test
    fun enregistrerSansRienChoisir_laConversationSuitLesReglages() {
        fenetre(actuelle = null, reglages = ROUGE)
        // La couleur des réglages est cochée, et rien n'est à « remettre par défaut ».
        compose.onAllNodesWithText(context.getString(R.string.appearance_reset_color)).assertCountEquals(0)
        toucher(R.string.action_save)
        assertThat(enregistree).isNull()
    }

    @Test
    fun leBleuSeChoisitMemeQuandLesReglagesSontRouges() {
        fenetre(actuelle = null, reglages = ROUGE)
        compose.onNodeWithContentDescription(context.getString(R.string.appearance_color_brand_blue)).performClick()
        toucher(R.string.action_save)
        assertThat(enregistree).isEqualTo(bleu)
    }

    @Test
    fun revenirALaCouleurParDefaut() {
        fenetre(actuelle = ROUGE, reglages = null)
        toucher(R.string.appearance_reset_color)
        toucher(R.string.action_save)
        assertThat(enregistree).isNull()
    }

    private fun message(date: Long = UN_JOUR_DE_2024) = Message(
        id = 1L,
        conversationId = 1L,
        address = "+33612345678",
        body = "",
        type = Message.Type.MMS,
        direction = Message.Direction.OUTGOING,
        date = date,
        dateSent = date,
        read = true,
        starred = false,
        status = Message.Status.SENT,
        errorCode = null,
        attachmentsCount = 1,
        subId = null,
        scheduledAt = null,
    )

    private fun piece(type: String) = Attachment(
        id = 1L,
        messageId = 1L,
        mimeType = type,
        fileName = "f",
        sizeBytes = 10L,
        localUri = "",
        width = null,
        height = null,
        durationMs = 1_000L,
    )

    private fun montre(argb: Int): Boolean {
        val pixels = compose.onNodeWithTag(BULLE).captureToImage().toPixelMap()
        return (0 until pixels.height step 3).any { y -> (0 until pixels.width step 3).any { x -> pixels[x, y] == Color(argb) } }
    }

    private fun montreLeRouge() = montre(ROUGE)

    private fun fichier(couleur: Int?) = compose.setContent {
        Box(Modifier.testTag(BULLE)) {
            MediaAttachmentBubble(
                message = message(),
                attachment = piece("application/pdf"),
                onUrlClick = null,
                onOuvrirPieceJointe = {},
                showTimestamp = true,
                onDelete = {},
                onReply = {},
                onReact = null,
                onRemoveReaction = {},
                customBubbleColorArgb = couleur,
            )
        }
    }

    @Test
    fun unFichierPrendLaCouleurChoisie() {
        fichier(ROUGE)
        assertThat(montreLeRouge()).isTrue()
    }

    @Test
    fun sansCouleurChoisie_unFichierPrendLeBleuDeLApplication() {
        fichier(null)
        assertThat(montreLeRouge()).isFalse()
        assertThat(montre(bleu)).isTrue()
    }

    @Test
    fun unVocalPrendLaCouleurChoisie() {
        compose.setContent {
            Box(Modifier.testTag(BULLE)) {
                AudioMessageBubble(
                    message = message(),
                    audio = piece("audio/mp4"),
                    playbackProvider = { VoicePlaybackController.PlaybackState() },
                    onTogglePlay = {},
                    onSeekTo = {},
                    customBubbleColorArgb = ROUGE,
                )
            }
        }
        assertThat(montreLeRouge()).isTrue()
    }

    private fun ligne(avecDate: Boolean) = compose.setContent {
        CompositionLocalProvider(LocalDateDesMessages provides avecDate) {
            MessageStatusLine(message = message(), isOut = true, showTimestamp = true)
        }
    }

    @Test
    fun laDateAccompagneLHeure_avecSonAnnee() {
        ligne(avecDate = true)
        compose.onAllNodesWithText("2024", substring = true).assertCountEquals(1)
    }

    @Test
    fun sansLeReglage_pasDeDate() {
        ligne(avecDate = false)
        compose.onAllNodesWithText("2024", substring = true).assertCountEquals(0)
    }

    private companion object {
        val ROUGE = 0xFFC62828.toInt()
        const val JAMAIS = 42
        const val BULLE = "bulle"

        /** Le 27 mars 2024, à midi UTC. */
        const val UN_JOUR_DE_2024 = 1_711_540_800_000L
    }
}
