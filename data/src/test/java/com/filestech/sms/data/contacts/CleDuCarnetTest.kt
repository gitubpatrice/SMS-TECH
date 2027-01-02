package com.filestech.sms.data.contacts

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** 2027-01-02 — un expéditeur ne prend ni le nom ni la photo d'un autre. Cf. [cleDuCarnet] et [daterLaPhoto]. */
class CleDuCarnetTest {

    @Test
    fun `deux expediteurs a lettres ont chacun leur cle`() {
        val cles = listOf("ORANGE", "PayPal", "INFO", "SFR 123", "123", "").map(::cleDuCarnet)
        assertThat(cles).containsNoDuplicates()
    }

    @Test
    fun `le meme expediteur garde la sienne`() {
        assertThat(cleDuCarnet(" PayPal ")).isEqualTo(cleDuCarnet("PAYPAL"))
    }

    @Test
    fun `un numero se reconnait dans toutes ses ecritures`() {
        assertThat(cleDuCarnet("+33 6 12-34.56(78)")).isEqualTo("+33612345678")
        assertThat(cleDuCarnet("+33612345678")).isEqualTo("+33612345678")
    }

    @Test
    fun `seule l'adresse fixe d'une vignette porte les changements du carnet`() {
        val vignette = "content://com.android.contacts/contacts/7/photo"
        assertThat(daterLaPhoto(vignette, 1)).isNotEqualTo(daterLaPhoto(vignette, 2))
        assertThat(daterLaPhoto(vignette, 1)).startsWith(vignette)

        val grande = "content://com.android.contacts/display_photo/12"
        assertThat(daterLaPhoto(grande, 1)).isEqualTo(grande)
    }
}
