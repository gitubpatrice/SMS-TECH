package com.filestech.sms.ui.util

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 2026-11-30 (avant la 1.32.0) — chaque date de l'application suit l'ordre et la ponctuation de sa langue, et
 * l'heure le réglage 12/24 h du téléphone. Les motifs étaient écrits dans l'ordre français pour toutes les langues :
 * « 27 März 2024 » en allemand (il y faut « 27. März »), « 27 Mar 2024 » en anglais américain (« Mar 27, 2024 »),
 * et « 23:45 » sur un téléphone réglé sur 12 h.
 *
 * Les valeurs attendues sont celles de chaque langue, pas une recopie de ce que rend le code : l'ordre allemand,
 * américain, espagnol et français est vérifiable dans n'importe quel journal de ces pays. Les formes françaises
 * restent celles d'avant le correctif. JUnit 4 sous Robolectric (le motif vient d'ICU), exécuté par le moteur
 * vintage.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class OrdreDesDatesParLangueTest {

    /** Mercredi 27 mars 2024, 23 h 45. */
    private val instant: Date = Calendar.getInstance(Locale.ROOT).apply {
        clear()
        set(2024, Calendar.MARCH, 27, 23, 45)
    }.time

    private fun formats(locale: Locale, heureSur24: Boolean = true) = ChatFormatters(locale, heureSur24)

    @Test
    fun francais_inchange() {
        val f = formats(Locale.FRENCH)
        assertThat(f.dateMedium.format(instant)).isEqualTo("27 mars")
        assertThat(f.dateMediumWithYear.format(instant)).isEqualTo("27 mars 2024")
        assertThat(f.fullDay.format(instant)).isEqualTo("mercredi 27 mars 2024")
        assertThat(f.time.format(instant)).isEqualTo("23:45")
    }

    @Test
    fun allemand_lePointApresLeJour() {
        val f = formats(Locale.GERMAN)
        assertThat(f.dateMedium.format(instant)).isEqualTo("27. März")
        assertThat(f.dateMediumWithYear.format(instant)).isEqualTo("27. März 2024")
        assertThat(f.fullDay.format(instant)).isEqualTo("Mittwoch, 27. März 2024")
        assertThat(f.time.format(instant)).isEqualTo("23:45")
    }

    @Test
    fun anglaisAmericain_leMoisAvantLeJour() {
        val f = formats(Locale.US, heureSur24 = false)
        assertThat(f.dateMedium.format(instant)).isEqualTo("Mar 27")
        assertThat(f.dateMediumWithYear.format(instant)).isEqualTo("Mar 27, 2024")
        assertThat(f.fullDay.format(instant)).isEqualTo("Wednesday, March 27, 2024")
        assertThat(f.time.format(instant)).matches(HEURE_DU_SOIR_SUR_12)
    }

    @Test
    fun anglaisBritannique_leJourAvantLeMois() {
        val f = formats(Locale.UK)
        assertThat(f.dateMedium.format(instant)).isEqualTo("27 Mar")
        assertThat(f.dateMediumWithYear.format(instant)).isEqualTo("27 Mar 2024")
    }

    @Test
    fun espagnol_laDateCompleteAvecDe() {
        val f = formats(Locale.forLanguageTag("es"))
        assertThat(f.dateMediumWithYear.format(instant)).startsWith("27 mar")
        assertThat(f.dateMediumWithYear.format(instant)).endsWith("2024")
        assertThat(f.fullDay.format(instant)).isEqualTo("miércoles, 27 de marzo de 2024")
    }

    @Test
    fun italien_leJourAvantLeMois() {
        val f = formats(Locale.ITALIAN)
        assertThat(f.dateMediumWithYear.format(instant)).isEqualTo("27 mar 2024")
        assertThat(f.fullDay.format(instant)).isEqualTo("mercoledì 27 marzo 2024")
    }

    @Test
    fun lHeureSuitLeReglageDuTelephone_pasLaLangue() {
        assertThat(formats(Locale.FRENCH, heureSur24 = false).time.format(instant)).matches(HEURE_DU_SOIR_SUR_12)
        assertThat(formats(Locale.US, heureSur24 = true).time.format(instant)).isEqualTo("23:45")
    }

    @Test
    fun chinoisSur12h_laPeriodeDuJourAvantLHeure() {
        // « 下午11:45 » : en chinois, la période du jour précède l'heure (l'anglais la met après, « 11:45 PM »).
        val f = formats(Locale.TRADITIONAL_CHINESE, heureSur24 = false)
        assertThat(f.time.format(instant)).endsWith("11:45")
        assertThat(f.time.format(instant)).isNotEqualTo("11:45")
    }

    /**
     * Le calendrier reste grégorien, celui des comparaisons d'années de la liste, même quand la langue en demande
     * un autre par son extension (« -u-ca- ») : bouddhiste, où 2024 est l'an 2567, ou impérial japonais.
     * Sans extension, `th-TH` donne déjà le grégorien sous Robolectric (SDK 33) : un test sans elle ne pourrait
     * pas échouer.
     */
    @Test
    fun calendrierBouddhisteDemande_laDateResteGregorienne() {
        val f = formats(Locale.forLanguageTag("th-TH-u-ca-buddhist"))
        assertThat(f.dateMediumWithYear.format(instant)).contains("2024")
        assertThat(f.fullDay.format(instant)).contains("2024")
        assertThat(f.dateMediumWithYear.format(instant)).doesNotContain("2567")
    }

    @Test
    fun calendrierImperialJaponaisDemande_laDateResteGregorienne() {
        val f = formats(Locale.forLanguageTag("ja-JP-u-ca-japanese"))
        assertThat(f.dateMediumWithYear.format(instant)).contains("2024")
    }

    private companion object {
        /** 23 h 45 sur 12 h. Selon la version d'ICU, l'espace avant PM est ordinaire, insécable ou fine insécable. */
        const val HEURE_DU_SOIR_SUR_12 = "11:45[ \u00a0\u202f]PM"
    }
}
