package com.filestech.sms.ui.util

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * 2026-12-01 — le FUSEAU des dates (relecture externe du correctif des dates de la 1.32.0, laissée pour plus tard).
 *
 * Les formateurs étaient gardés par `remember(langue, 12/24 h)` et prenaient le fuseau du processus à leur création :
 * après un changement de fuseau, un écran ouvert affichait les heures du fuseau de départ. Le fuseau est désormais
 * porté par [ChatFormatters], par ses formateurs comme par ses calendriers, et lu dans le signal de changement.
 * JUnit 4 sous Robolectric (ICU), exécuté par le moteur vintage.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class FuseauDesDatesTest {

    /** Mercredi 27 mars 2024, 22 h 30 UTC : 23 h 30 à Paris, 7 h 30 le jeudi à Tokyo. */
    private val instant = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply {
        clear()
        set(2024, Calendar.MARCH, 27, 22, 30)
    }.time

    private fun formats(fuseau: String) = ChatFormatters(Locale.FRENCH, heureSur24 = true, TimeZone.getTimeZone(fuseau))

    @Test
    fun lHeureSuitLeFuseauDesFormateurs() {
        assertThat(formats("UTC").time.format(instant)).isEqualTo("22:30")
        assertThat(formats("Europe/Paris").time.format(instant)).isEqualTo("23:30")
        assertThat(formats("Asia/Tokyo").time.format(instant)).isEqualTo("07:30")
    }

    @Test
    fun leJourSuitLeFuseauDesFormateurs() {
        assertThat(formats("Europe/Paris").weekdayFull.format(instant)).isEqualTo("mercredi")
        assertThat(formats("Asia/Tokyo").weekdayFull.format(instant)).isEqualTo("jeudi")
    }

    /** Les libellés relatifs (« aujourd'hui », même semaine…) comparent dans le fuseau des formateurs. */
    @Test
    fun lesCalendriersPortentLeMemeFuseau() {
        val f = formats("Asia/Tokyo")
        assertThat(f.calendrier().timeZone.id).isEqualTo("Asia/Tokyo")
        val maintenantATokyo = f.calendrier().apply { timeInMillis = instant.time + HEURE }
        // 8 h 30 à Tokyo, jeudi : le message de 7 h 30 est du jour même, donc affiché à l'heure.
        assertThat(f.relativeRowLabel(instant.time, now = maintenantATokyo)).isEqualTo("07:30")
    }

    @Test
    fun leFuseauEstLuDansLeSignal() {
        val signal = Intent(Intent.ACTION_TIMEZONE_CHANGED).putExtra(Intent.EXTRA_TIMEZONE, "Asia/Tokyo")
        assertThat(fuseauDuSignal(signal)).isEqualTo("Asia/Tokyo")
        assertThat(fuseauDuSignal(Intent(Intent.ACTION_TIMEZONE_CHANGED))).isEqualTo(TimeZone.getDefault().id)
    }

    private companion object {
        const val HEURE = 3_600_000L
    }
}
