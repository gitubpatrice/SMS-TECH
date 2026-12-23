package com.filestech.sms.ui.components

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import org.junit.Rule
import org.junit.Test
import java.util.Calendar
import java.util.Locale

/**
 * 2026-12-23 (Santiago) — **une conversation sans aucun message n'a pas de date.** Gardée par un brouillon, un envoi
 * programmé ou ses réglages, elle s'affichait « Dec 31, 1969 » aux États-Unis (« 1 janv. 1970 » en France) : la date
 * `0`. [uneDateReelleResteAffichee] est le témoin : une vraie date garde son année.
 */
class ConversationRowSansMessageTest {

    @get:Rule val compose = createComposeRule()

    private fun afficher(date: Long) {
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.US) }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                ConversationRow(conversation = conversation(date), onClick = {})
            }
        }
    }

    @Test
    fun aucuneDatePourUneConversationSansMessage() {
        afficher(date = 0L)

        compose.onNodeWithText(NOM, useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodesWithText("1969", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithText("1970", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun uneDateReelleResteAffichee() {
        val ilYADeuxAns = Calendar.getInstance().apply { add(Calendar.YEAR, -2) }
        afficher(date = ilYADeuxAns.timeInMillis)

        val annee = ilYADeuxAns.get(Calendar.YEAR).toString()
        compose.onAllNodesWithText(annee, substring = true, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun conversation(date: Long) = Conversation(
        id = 1L,
        threadId = null,
        addresses = listOf(PhoneAddress.of("+16415550123")),
        displayName = NOM,
        lastMessageAt = date,
        lastMessagePreview = null,
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = "See you",
    )

    private companion object {
        const val NOM = "Kim S"
    }
}
