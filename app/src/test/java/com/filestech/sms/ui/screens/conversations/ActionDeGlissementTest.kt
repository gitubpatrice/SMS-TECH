package com.filestech.sms.ui.screens.conversations

import com.filestech.sms.domain.settings.SwipeAction
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 2026-12-18 (courriel du 2026-12-17, point 7) — ce que fait chaque sens du glissement, d'après les Réglages. */
class ActionDeGlissementTest {

    private val faits = mutableListOf<String>()
    private val repondre = { faits += "repondre" }
    private val supprimer = { faits += "supprimer" }
    private val archiver = { faits += "archiver" }

    @Test
    fun `chaque action lance son geste`() {
        rappelDuGlissement(SwipeAction.REPLY, repondre, supprimer, archiver)?.invoke()
        rappelDuGlissement(SwipeAction.DELETE, repondre, supprimer, archiver)?.invoke()
        rappelDuGlissement(SwipeAction.ARCHIVE, repondre, supprimer, archiver)?.invoke()

        assertThat(faits).containsExactly("repondre", "supprimer", "archiver").inOrder()
    }

    @Test
    fun `aucune action laisse la ligne immobile`() {
        assertThat(rappelDuGlissement(SwipeAction.NONE, repondre, supprimer, archiver)).isNull()
    }

    @Test
    fun `archiver reste immobile la ou la ligne ne peut pas s'archiver`() {
        assertThat(actionEffective(SwipeAction.ARCHIVE, archivable = false)).isEqualTo(SwipeAction.NONE)
        assertThat(actionEffective(SwipeAction.ARCHIVE, archivable = true)).isEqualTo(SwipeAction.ARCHIVE)
    }

    @Test
    fun `les autres actions ne dependent pas de l'archivage`() {
        for (action in listOf(SwipeAction.REPLY, SwipeAction.DELETE, SwipeAction.NONE)) {
            assertThat(actionEffective(action, archivable = false)).isEqualTo(action)
            assertThat(actionEffective(action, archivable = true)).isEqualTo(action)
        }
    }
}
