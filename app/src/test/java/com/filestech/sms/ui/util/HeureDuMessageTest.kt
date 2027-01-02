package com.filestech.sms.ui.util

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

/**
 * 2027-01-02 — la ligne sous un message : l'heure seule par défaut, la date et l'heure quand le réglage le demande, et
 * l'année seulement hors de l'année en cours. JUnit 4 sous Robolectric (le motif vient d'ICU), moteur vintage.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HeureDuMessageTest {

    private fun le(annee: Int, mois: Int, jour: Int): Calendar = Calendar.getInstance(Locale.ROOT).apply {
        clear()
        set(annee, mois, jour, 19, 42)
    }

    private val message = le(2027, Calendar.JANUARY, 1).timeInMillis

    private fun ligne(locale: Locale, heureSur24: Boolean, avecDate: Boolean, maintenant: Calendar) =
        ChatFormatters(locale, heureSur24).heureDuMessage(message, avecDate, maintenant)
            // Android 14 sépare l'heure de « PM » par une espace fine insécable.
            .replace('\u202F', ' ')

    @Test
    fun sansLeReglage_lHeureSeule() {
        assertThat(ligne(Locale.FRENCH, true, avecDate = false, le(2027, Calendar.JUNE, 1))).isEqualTo("19:42")
    }

    @Test
    fun laMemeAnnee_leJourLeMoisEtLHeure() {
        val juin = le(2027, Calendar.JUNE, 1)
        assertThat(ligne(Locale.US, false, avecDate = true, juin)).isEqualTo("Jan 1, 7:42 PM")
        val francais = ligne(Locale.FRENCH, true, avecDate = true, juin)
        assertThat(francais).startsWith("1 janv.")
        assertThat(francais).endsWith("19:42")
        assertThat(francais).doesNotContain("2027")
    }

    @Test
    fun uneAutreAnnee_lAnneeAussi() {
        val unAnApres = le(2028, Calendar.JANUARY, 1)
        assertThat(ligne(Locale.US, false, avecDate = true, unAnApres)).isEqualTo("Jan 1, 2027, 7:42 PM")
        assertThat(ligne(Locale.GERMAN, true, avecDate = true, unAnApres)).startsWith("1. Jan. 2027")
    }
}
