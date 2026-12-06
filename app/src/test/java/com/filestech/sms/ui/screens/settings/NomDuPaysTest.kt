package com.filestech.sms.ui.screens.settings

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * 2026-12-06 — le nom du pays de l'indicatif par défaut, après le passage de `Locale("", iso)`
 * (déprécié) à `Locale.Builder`. Le Builder lève une exception sur un code mal formé, que le
 * constructeur acceptait sans rien dire : le code peut venir d'une sauvegarde restaurée, l'écran des
 * réglages ne doit pas planter pour autant.
 */
class NomDuPaysTest {

    @Test
    fun `un code valide donne le nom du pays, dans la langue du telephone`() {
        assertThat(regionDisplayName("FR")).isEqualTo(Locale.FRANCE.displayCountry)
        assertThat(regionDisplayName("DE")).isEqualTo(Locale.GERMANY.displayCountry)
        assertThat(regionDisplayName("FR")).isNotEqualTo("FR")
    }

    @Test
    fun `la casse du code ne change rien`() {
        assertThat(regionDisplayName("lu")).isEqualTo(regionDisplayName("LU"))
    }

    @Test
    fun `un code mal forme retombe sur le code brut, sans exception`() {
        assertThat(regionDisplayName("F")).isEqualTo("F")
        assertThat(regionDisplayName("FRA")).isEqualTo("FRA")
        assertThat(regionDisplayName("F-R")).isEqualTo("F-R")
    }

    @Test
    fun `un code bien forme mais inconnu retombe aussi sur le code brut`() {
        // « 999 » a la forme d'une région (trois chiffres) sans nom connu.
        assertThat(regionDisplayName("999")).isEqualTo("999")
    }
}
