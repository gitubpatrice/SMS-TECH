package com.filestech.sms.ui.screens.thread

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * 2026-12-18 (courriel du 2026-12-17) — **l'étiquette au-dessus d'une bulle** : la première d'une rafale seulement ; le
 * nom quand la bulle doit dire qui l'a écrite (groupe, TalkBack) ; la SIM d'arrivée toujours, car elle ne répète rien.
 */
class EtiquetteExpediteurTest {

    @Test
    fun `dans un groupe, la premiere bulle nomme son expediteur`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = "Marie", sim = null)).isEqualTo("Marie")
    }

    @Test
    fun `la suite d'une rafale n'a pas d'etiquette`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = false, nom = "Marie", sim = "SIM 2")).isNull()
    }

    @Test
    fun `a deux, sans TalkBack, la bulle ne repete pas le nom`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = null, sim = null)).isNull()
    }

    @Test
    fun `a deux, la SIM d'arrivee reste`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = null, sim = "SIM 2")).isEqualTo("SIM 2")
    }

    @Test
    fun `le nom et la SIM se suivent`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = "Marie", sim = "SIM 2")).isEqualTo("Marie · SIM 2")
    }

    @Test
    fun `une SIM sans libelle ne laisse pas de separateur`() {
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = "Marie", sim = " ")).isEqualTo("Marie")
        assertThat(etiquetteDExpediteur(enTeteDeRafale = true, nom = null, sim = "")).isNull()
    }
}
