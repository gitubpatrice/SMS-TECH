package com.filestech.sms.ui.components

import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import com.filestech.sms.domain.model.Message
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/**
 * 2027-01-02 — **une adresse postale du message mène à la carte** : reconnue par `AdressesPostales`, soulignée par
 * `buildLinkifiedText` à côté des liens et des numéros (repérés, eux, par `android.util.Patterns`, d'où ces tests
 * instrumentés), elle appelle `onAddressClick` depuis la bulle, puis part dans une intention `geo:`.
 */
class AdresseDansLaBulleTest {

    @get:Rule val compose = createComposeRule()

    private fun message(corps: String) = Message(
        id = 1L,
        conversationId = 1L,
        address = "+15125551234",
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
    fun toucherLAdresseDuCorpsAppelleLeRappelAvecLAdresseSurUneLigne() {
        val touches = mutableListOf<String>()
        compose.setContent {
            MessageBubble(
                onUrlClick = null,
                onAddressClick = { touches += it },
                message = message("We are at\n123 Main St\nAustin, TX 78701"),
                showTimestamp = false,
            )
        }

        compose.onNodeWithText("We are at", substring = true).performFirstLinkClick()
        compose.waitForIdle()

        assertThat(touches).containsExactly("123 Main St, Austin, TX 78701")
    }

    /** Les passages cliquables, dans l'ordre : le texte souligné. */
    private fun soulignes(annote: AnnotatedString): List<String> =
        annote.getLinkAnnotations(0, annote.length).sortedBy { it.start }
            .map { annote.text.substring(it.start, it.end).trim() }

    @Test
    fun leTelephoneLeLienEtLAdresseDUnMemeMessageRestentTousLesTrois() {
        val texte = "Call (512) 555-1234, 123 Main St, Austin, TX 78701-1234, see example.com"

        val annote = buildLinkifiedText(texte, onAddressClick = {})

        assertThat(annote.text).isEqualTo(texte)
        assertThat(soulignes(annote))
            .containsExactly("(512) 555-1234", "123 Main St, Austin, TX 78701-1234", "example.com")
            .inOrder()
    }

    @Test
    fun uneAdresseDansUnLienResteLeLien() {
        val annote = buildLinkifiedText("https://maps.example.com/?q=12/rue/des,Lilas,75011,Paris", onAddressClick = {})

        assertThat(annote.getLinkAnnotations(0, annote.length).single().item)
            .isInstanceOf(LinkAnnotation.Url::class.java)
    }

    @Test
    fun sansRappelLAdresseResteDuTexte() {
        val annote = buildLinkifiedText("12 rue des Lilas, 75011 Paris")

        assertThat(annote.getLinkAnnotations(0, annote.length)).isEmpty()
    }

    @Test
    fun lIntentionPorteLAdresseEntiereEncodee() {
        val intention = intentionDeCarte("12 rue de l'Église #3 & co, 75011 Paris")

        assertThat(intention.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(intention.data.toString())
            .isEqualTo("geo:0,0?q=12%20rue%20de%20l'%C3%89glise%20%233%20%26%20co%2C%2075011%20Paris")
    }
}
