package com.filestech.sms.ui.screens.emergency

import android.content.Context
import android.content.res.Resources
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filestech.sms.system.settings.modeAvionActif
import com.filestech.sms.ui.screens.conversations.texteJeVaisBienSansEnvoi
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 2026-12-04 — **l'échec d'une alerte d'urgence dit le mode avion** (Patrice, 4-12), comme la notification d'un SMS
 * en échec depuis le 3-12. Avec les vraies ressources : le texte que la personne lira, au moment où elle en a le plus
 * besoin.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UrgenceEnModeAvionTest {

    private val contexte: Context = ApplicationProvider.getApplicationContext()
    private val res: Resources get() = contexte.resources

    private fun modeAvion(actif: Boolean) {
        Settings.Global.putInt(contexte.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (actif) 1 else 0)
    }

    @Test
    fun `le reglage d'Android est lu a chaque appel`() {
        modeAvion(true)
        assertThat(modeAvionActif(contexte)).isTrue()
        modeAvion(false)
        assertThat(modeAvionActif(contexte)).isFalse()
    }

    @Test
    fun `alerte sans aucun envoi, en mode avion - le dire, et la suite a donner`() {
        assertThat(texteAlerteSansEnvoi(res, avion = true, echecs = 2)).isEqualTo(
            "Emergency send failed (2): airplane mode is on. Turn it off, then hold the button again.",
        )
    }

    @Test
    fun `alerte sans aucun envoi, hors mode avion - le texte d'avant`() {
        assertThat(texteAlerteSansEnvoi(res, avion = false, echecs = 2))
            .isEqualTo("Emergency send failed (2). Check your default SMS app.")
    }

    @Test
    fun `« Je vais bien » sans aucun envoi - le mode avion se dit, sinon le texte d'avant`() {
        assertThat(texteJeVaisBienSansEnvoi(res, avion = true)).isEqualTo(
            "Cooldown reset, but no contact received the SMS: airplane mode is on. Turn it off, then contact them " +
                "manually.",
        )
        assertThat(texteJeVaisBienSansEnvoi(res, avion = false)).isEqualTo(
            "Cooldown reset, but no contact received the SMS. Try again or contact them manually.",
        )
    }
}
