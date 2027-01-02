package com.filestech.sms.ui.components

import com.filestech.sms.domain.model.Conversation
import com.filestech.sms.domain.model.PhoneAddress
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 2027-01-02 — la recherche de « Transférer » ignorait le nom donné à un groupe, et les accents. */
class ConversationsPourTransfererTest {

    private fun conversation(id: Long, nom: String?, vararg numeros: String, nomChoisi: String? = null) = Conversation(
        id = id,
        threadId = null,
        addresses = numeros.map { PhoneAddress.of(it) },
        displayName = nom,
        lastMessageAt = 0L,
        lastMessagePreview = null,
        unreadCount = 0,
        pinned = false,
        archived = false,
        muted = false,
        inVault = false,
        draft = null,
        customName = nomChoisi,
    )

    private val toutes = listOf(
        conversation(1L, "Zoé Martin", "+33612345678"),
        conversation(2L, "Alice, Bruno", "+33600000001", "+33600000002", nomChoisi = "Randonnée"),
        conversation(3L, null, "+33699887766"),
    )

    private fun trouvees(requete: String) = conversationsPourTransferer(toutes, requete).map { it.id }

    @Test
    fun `une recherche vide les rend toutes`() {
        assertThat(trouvees("")).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test
    fun `un groupe se trouve par le nom choisi et par ses membres`() {
        assertThat(trouvees("rando")).containsExactly(2L)
        assertThat(trouvees("bruno")).containsExactly(2L)
    }

    @Test
    fun `les accents ne comptent pas`() {
        assertThat(trouvees("zoe")).containsExactly(1L)
        assertThat(trouvees("RANDONNEE")).containsExactly(2L)
    }

    @Test
    fun `un morceau de numero suffit`() {
        assertThat(trouvees("998877")).containsExactly(3L)
        assertThat(trouvees("+336")).containsExactly(1L, 2L, 3L)
        assertThat(trouvees("absent")).isEmpty()
    }
}
