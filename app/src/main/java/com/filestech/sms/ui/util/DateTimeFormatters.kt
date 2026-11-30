package com.filestech.sms.ui.util

import android.icu.text.SimpleDateFormat
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Audit P5/P6: a single set of locale-aware [SimpleDateFormat] formatters scoped to a Composable
 * so we no longer pay the cost of allocating one per row / per message bubble on every
 * recomposition.
 *
 * Why `SimpleDateFormat` and not `java.time` ? min SDK is 26, so `java.time` is available — but
 * `SimpleDateFormat` is still cheaper for the trivial patterns we use here and stays consistent
 * with the OS calendar / numbering chosen by `Locale`. Both APIs are equally NOT thread-safe, so
 * we scope the instance to the composition (single-threaded by definition).
 *
 * 2026-11-30 (avant la 1.32.0) — l'ORDRE de chaque date suit la langue. Les motifs étaient écrits dans l'ordre
 * français (« d MMM », « HH:mm »…) quelle que soit la langue : en allemand il manquait le point après le jour
 * (« 27 März » au lieu de « 27. März »), en anglais américain le jour passait avant le mois (« 27 Mar 2024 » au
 * lieu de « Mar 27, 2024 »), et l'heure restait sur 24 h sur un téléphone réglé sur 12 h. Chaque date part
 * maintenant d'un SQUELETTE (les champs voulus, sans ordre ni ponctuation) dont Android tire le motif de la langue
 * ([motifDeLaLangue], données CLDR) ; l'heure suit le réglage 12/24 h du téléphone, que l'appelant passe dans
 * [heureSur24] ([DateFormat.is24HourFormat]). Le jour de la semaine seul (« EEE », « EEEE ») n'a pas d'ordre.
 * Les formateurs sont ceux d'ICU (`android.icu.text`) : la bibliothèque qui écrit ces motifs est aussi celle qui
 * les lit. Le portugais (« d 'de' MMM 'de' y ») et le néerlandais (« d MMM y ») en sortent déjà justes.
 */
class ChatFormatters(val locale: Locale, heureSur24: Boolean) {
    val time: SimpleDateFormat = formateur(if (heureSur24) SQUELETTE_HEURE_24 else SQUELETTE_HEURE_12)
    val dayLabel: SimpleDateFormat = SimpleDateFormat("EEE", locale)
    val weekdayFull: SimpleDateFormat = SimpleDateFormat("EEEE", locale)
    val dateMedium: SimpleDateFormat = formateur(SQUELETTE_JOUR_MOIS)
    val dateMediumWithYear: SimpleDateFormat = formateur(SQUELETTE_JOUR_MOIS_ANNEE)
    val fullDay: SimpleDateFormat = formateur(SQUELETTE_JOUR_COMPLET)

    private fun formateur(squelette: String) = SimpleDateFormat(motifDeLaLangue(locale, squelette), locale)
}

/** Heure et minute, sur 24 h (« 23:45 ») puis sur 12 h (« 11:45 PM ») : la forme vient de la langue. */
internal const val SQUELETTE_HEURE_24 = "Hm"
internal const val SQUELETTE_HEURE_12 = "hm"

/** Jour et mois abrégé : « 27 mars », « 27. März », « Mar 27 ». */
internal const val SQUELETTE_JOUR_MOIS = "dMMM"

/** Jour, mois abrégé et année : « 27 mars 2024 », « 27. März 2024 », « Mar 27, 2024 ». */
internal const val SQUELETTE_JOUR_MOIS_ANNEE = "dMMMy"

/** Jour de la semaine, jour, mois et année : « mercredi 27 mars 2024 », « Mittwoch, 27. März 2024 ». */
internal const val SQUELETTE_JOUR_COMPLET = "EEEEdMMMMy"

private val motifsConnus = ConcurrentHashMap<Pair<Locale, String>, String>()

/**
 * Le motif de [squelette] dans [locale] (CLDR, par Android). Gardé pour la durée du processus : ICU n'est
 * consulté qu'une fois par langue et par squelette, pas à chaque ligne de la liste qui se compose.
 */
fun motifDeLaLangue(locale: Locale, squelette: String): String =
    motifsConnus.getOrPut(locale to squelette) { DateFormat.getBestDateTimePattern(locale, squelette) }

@Composable
fun rememberChatFormatters(): ChatFormatters {
    val locales = LocalConfiguration.current.locales
    val locale: Locale = remember(locales) { if (locales.isEmpty) Locale.getDefault() else locales.get(0) }
    // Lu à chaque composition, et non gardé : un passage du téléphone de 24 h à 12 h se voit à la composition
    // suivante. La lecture est celle d'un réglage système, mis en cache par Android dans le processus.
    val heureSur24 = DateFormat.is24HourFormat(LocalContext.current)
    return remember(locale, heureSur24) { ChatFormatters(locale, heureSur24) }
}

/**
 * Returns a label suitable for the conversation row:
 *  - same day     → time of day
 *  - same week    → short day name
 *  - same year    → day + month
 *  - earlier year → day + month + year
 *
 * 2026-11-27 (suggestion d'un utilisateur, par courriel) — l'année manquait aux dates d'une année antérieure : une
 * conversation de mars 2024 affichait « 27 mars », comme une de mars dernier. Le séparateur de jours d'une
 * conversation, [daySeparatorLabel], la donnait déjà ; la ligne de la liste la donne maintenant aussi, et
 * seulement hors de l'année en cours.
 */
fun ChatFormatters.relativeRowLabel(
    timestampMillis: Long,
    // v1.28.12 — le `Calendar` prend la MÊME locale que les formateurs. Il prenait celle du
    // PROCESSUS (`Calendar.getInstance()` sans argument) tandis que les formateurs prennent
    // celle de la CONFIGURATION, c'est-à-dire la langue de l'application. Or un `Calendar`
    // porte `firstDayOfWeek` et `minimalDaysInFirstWeek`, et la comparaison ci-dessous se
    // fait sur `WEEK_OF_YEAR` : samedi et dimanche tombent dans la même semaine en
    // fr/de/it/es et dans DEUX semaines en `en`. Une Italienne voyait « sab » ; en basculant
    // l'application en anglais, la même ligne affichait « 12 Sept ». Relevé le 2026-09-17.
    now: Calendar = Calendar.getInstance(locale),
): String {
    val then = Calendar.getInstance(locale).apply { timeInMillis = timestampMillis }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    return when {
        sameYear &&
            now.get(Calendar.MONTH) == then.get(Calendar.MONTH) &&
            now.get(Calendar.DATE) == then.get(Calendar.DATE) -> time.format(Date(timestampMillis))
        sameYear &&
            now.get(Calendar.WEEK_OF_YEAR) == then.get(Calendar.WEEK_OF_YEAR) -> dayLabel.format(Date(timestampMillis))
        sameYear -> dateMedium.format(Date(timestampMillis))
        else -> dateMediumWithYear.format(Date(timestampMillis))
    }
}

/**
 * Returns a long-form, human label for a day divider rendered between message bursts.
 *
 *  - Today → caller-supplied [todayLabel] (i.e. "Aujourd'hui" / "Today")
 *  - Yesterday → caller-supplied [yesterdayLabel]
 *  - This week → full weekday name (Lundi, Tuesday)
 *  - This year → day + month ("27 mars", "Mar 27")
 *  - Earlier → full date ("mercredi 27 mars 2024", "Wednesday, March 27, 2024")
 *
 * The "today" / "yesterday" labels are injected so the call-site uses translated resources
 * (`stringResource(R.string.date_today)` etc.) — this keeps the helper free of Android deps.
 */
fun ChatFormatters.daySeparatorLabel(
    timestampMillis: Long,
    todayLabel: String,
    yesterdayLabel: String,
    // v1.28.12 — même locale que les formateurs, pour la même raison que
    // [relativeRowLabel] : `WEEK_OF_YEAR` dépend de `firstDayOfWeek`, qui vient du
    // `Calendar`. Le correctif est posé sur les DEUX fonctions jumelles à la fois : c'est
    // de les avoir corrigées une à une que sont nés plusieurs défauts de ce dépôt.
    now: Calendar = Calendar.getInstance(locale),
): String {
    val then = Calendar.getInstance(locale).apply { timeInMillis = timestampMillis }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val sameMonth = sameYear && now.get(Calendar.MONTH) == then.get(Calendar.MONTH)
    val sameDay = sameMonth && now.get(Calendar.DATE) == then.get(Calendar.DATE)
    if (sameDay) return todayLabel
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DATE, -1) }
    if (yesterday.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        yesterday.get(Calendar.MONTH) == then.get(Calendar.MONTH) &&
        yesterday.get(Calendar.DATE) == then.get(Calendar.DATE)
    ) return yesterdayLabel
    val sameWeek = sameYear &&
        now.get(Calendar.WEEK_OF_YEAR) == then.get(Calendar.WEEK_OF_YEAR)
    return when {
        sameWeek -> weekdayFull.format(Date(timestampMillis))
        sameYear -> dateMedium.format(Date(timestampMillis))
        else -> fullDay.format(Date(timestampMillis))
    }
}
