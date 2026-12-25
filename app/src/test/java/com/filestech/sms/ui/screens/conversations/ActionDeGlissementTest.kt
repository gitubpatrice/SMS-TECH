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
    private val basculerLu = { faits += "basculerLu" }

    @Test
    fun `chaque action lance son geste`() {
        rappelDuGlissement(SwipeAction.REPLY, repondre, supprimer, archiver, basculerLu)?.invoke()
        rappelDuGlissement(SwipeAction.DELETE, repondre, supprimer, archiver, basculerLu)?.invoke()
        rappelDuGlissement(SwipeAction.ARCHIVE, repondre, supprimer, archiver, basculerLu)?.invoke()
        rappelDuGlissement(SwipeAction.READ, repondre, supprimer, archiver, basculerLu)?.invoke()

        assertThat(faits).containsExactly("repondre", "supprimer", "archiver", "basculerLu").inOrder()
    }

    @Test
    fun `aucune action laisse la ligne immobile`() {
        assertThat(rappelDuGlissement(SwipeAction.NONE, repondre, supprimer, archiver, basculerLu)).isNull()
    }

    @Test
    fun `archiver reste immobile la ou la ligne ne peut pas s'archiver`() {
        assertThat(actionEffective(SwipeAction.ARCHIVE, modifiable = false)).isEqualTo(SwipeAction.NONE)
        assertThat(actionEffective(SwipeAction.ARCHIVE, modifiable = true)).isEqualTo(SwipeAction.ARCHIVE)
    }

    @Test
    fun `marquer lu ou non lu reste immobile la ou la ligne ne se modifie pas`() {
        assertThat(actionEffective(SwipeAction.READ, modifiable = false)).isEqualTo(SwipeAction.NONE)
        assertThat(actionEffective(SwipeAction.READ, modifiable = true)).isEqualTo(SwipeAction.READ)
    }

    @Test
    fun `les autres actions restent en session leurre`() {
        for (action in listOf(SwipeAction.REPLY, SwipeAction.DELETE, SwipeAction.NONE)) {
            assertThat(actionEffective(action, modifiable = false)).isEqualTo(action)
            assertThat(actionEffective(action, modifiable = true)).isEqualTo(action)
        }
    }
}
