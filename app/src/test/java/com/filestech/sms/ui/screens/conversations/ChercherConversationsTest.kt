package com.filestech.sms.ui.screens.conversations

import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.filestech.sms.domain.settings.SortMode
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-19 (courriel de Jovanna) — la recherche de la liste des conversations : exactes d'abord, puis proches,
 * chaque groupe dans l'ordre du tri choisi.
 */
class ChercherConversationsTest {

    private fun conv(
        id: Long,
        nom: String?,
        at: Long,
        apercu: String? = null,
        numero: String = "06123456$id",
        pinned: Boolean = false,
    ) = Conversation(
        id = id,
        threadId = id,
        addresses = listOf(PhoneAddress.of(numero)),
        displayName = nom,
        lastMessageAt = at,
        lastMessagePreview = apercu,
        unreadCount = 0,
        pinned = pinned,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
    )

    @Test
    fun `un groupe se trouve par le nom qu'on lui a donne et par ses membres`() {
        val rows = listOf(
            conv(1, "Alice, Bruno", at = 100).copy(customName = "Randonnée"),
            conv(2, "Zoé", at = 200),
        )

        for (requete in listOf("randonnee", "bruno")) {
            assertThat(chercherConversations(rows, requete, SortMode.DATE).map { it.id }).containsExactly(1L)
        }
    }

    @Test
    fun `une conversation proche et recente reste derriere la bonne`() {
        // Relecture du 19-12 : le tri par date, appliqué au tout, mettait « Jovana Petrovic » (proche, d'aujourd'hui)
        // devant « Jovanna » (exacte, de la semaine dernière).
        val rows = listOf(
            conv(1, "Jovana Petrovic", at = 300),
            conv(2, "Jovanna", at = 100),
            conv(3, "Bruno", at = 200),
        )

        assertThat(chercherConversations(rows, "jovanna", SortMode.DATE).map { it.id })
            .containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun `chaque groupe garde l'ordre du tri, epinglees en tete`() {
        val rows = listOf(
            conv(1, "Anna Karlsson", at = 100),
            conv(2, "Anna", at = 400),
            conv(3, "Karlsson", at = 300, pinned = true),
            conv(4, "Anna Karlsson (travail)", at = 200),
            conv(5, "Annika", at = 500),
        )

        assertThat(chercherConversations(rows, "karlsson anna", SortMode.DATE).map { it.id })
            .containsExactly(4L, 1L, 3L, 2L).inOrder()
    }

    @Test
    fun `l'apercu et le numero comptent comme exacts`() {
        val rows = listOf(
            conv(1, "Jovana", at = 300),
            conv(2, "Bruno", at = 100, apercu = "Jovanna arrive demain"),
            conv(3, null, at = 200, numero = "0699887766"),
        )

        assertThat(chercherConversations(rows, "jovanna", SortMode.DATE).map { it.id })
            .containsExactly(2L, 1L).inOrder()
        assertThat(chercherConversations(rows, "998877", SortMode.DATE).map { it.id })
            .containsExactly(3L)
    }

    @Test
    fun `sans requete la liste entiere est triee`() {
        val rows = listOf(conv(1, "A", at = 100), conv(2, "B", at = 300), conv(3, "C", at = 200, pinned = true))

        assertThat(chercherConversations(rows, "  ", SortMode.DATE).map { it.id })
            .containsExactly(3L, 2L, 1L).inOrder()
    }
}
