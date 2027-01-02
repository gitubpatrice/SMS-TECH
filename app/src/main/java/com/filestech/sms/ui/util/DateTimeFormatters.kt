package com.filestech.sms.ui.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.text.DateFormat
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Audit P5/P6: a single set of locale-aware [DateFormat] formatters scoped to a Composable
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
 * maintenant d'un SQUELETTE (les champs voulus, sans ordre ni ponctuation) dont ICU tire le motif de la langue
 * et le formateur qui va avec ([DateFormat.getInstanceForSkeleton], données CLDR) ; l'heure suit le réglage 12/24 h
 * du téléphone, que l'appelant passe dans [heureSur24] (`android.text.format.DateFormat.is24HourFormat`). Le
 * portugais (« d 'de' MMM 'de' y ») et le néerlandais (« d MMM y ») en sortent déjà justes.
 *
 * Le calendrier reste GRÉGORIEN dans toutes les langues ([gregorienne]). Un formateur d'ICU prend sinon celui de
 * la langue : bouddhiste en thaï (« 2567 » pour 2024), persan, hégirien en arabe d'Arabie saoudite. Les dates
 * changeaient alors de calendrier avec ce correctif, et la règle « l'année seulement hors de l'année en cours »
 * ([relativeRowLabel], [daySeparatorLabel]) comparait des années grégoriennes (`java.util.Calendar`) à des années
 * affichées dans un autre calendrier (relevé par la relecture externe).
 *
 * 2026-12-01 (relecture externe du correctif des dates, laissée pour plus tard à la 1.32.0) — le FUSEAU est porté
 * explicitement ([fuseau]), par les formateurs comme par les calendriers de [relativeRowLabel] et
 * [daySeparatorLabel]. Gardés par `remember` sur la langue et le réglage 12/24 h seulement, les formateurs restaient
 * sur l'ancien fuseau après un changement d'heure locale (un voyage) tant que le processus vivait : les heures et
 * les « aujourd'hui / hier » d'un écran ouvert étaient calculés dans le fuseau de départ. [rememberChatFormatters]
 * écoute désormais le changement de fuseau.
 */
class ChatFormatters(
    val locale: Locale,
    heureSur24: Boolean,
    val fuseau: TimeZone = TimeZone.getDefault(),
) {
    private val langueIcu: ULocale = gregorienne(locale)
    private val fuseauIcu: android.icu.util.TimeZone = android.icu.util.TimeZone.getTimeZone(fuseau.id)

    private val squeletteHeure = if (heureSur24) SQUELETTE_HEURE_24 else SQUELETTE_HEURE_12

    val time: DateFormat = formateur(squeletteHeure)
    val dayLabel: DateFormat = formateur(SQUELETTE_JOUR_ABREGE)
    val weekdayFull: DateFormat = formateur(SQUELETTE_JOUR)
    val dateMedium: DateFormat = formateur(SQUELETTE_JOUR_MOIS)
    val dateMediumWithYear: DateFormat = formateur(SQUELETTE_JOUR_MOIS_ANNEE)
    val fullDay: DateFormat = formateur(SQUELETTE_JOUR_COMPLET)

    /** 2027-01-02 — la date ET l'heure, sans puis avec l'année ; `lazy` : un réglage désactivé par défaut. */
    val dateEtHeure: DateFormat by lazy { formateur(SQUELETTE_JOUR_MOIS + squeletteHeure) }
    val dateEtHeureAvecAnnee: DateFormat by lazy { formateur(SQUELETTE_JOUR_MOIS_ANNEE + squeletteHeure) }

    /** Un calendrier dans la langue ET le fuseau de ces formateurs : c'est lui que comparent les libellés relatifs. */
    fun calendrier(): Calendar = Calendar.getInstance(fuseau, locale)

    private fun formateur(squelette: String): DateFormat =
        DateFormat.getInstanceForSkeleton(squelette, langueIcu).apply { timeZone = fuseauIcu }
}

/** Heure et minute, sur 24 h (« 23:45 ») puis sur 12 h (« 11:45 PM ») : la forme vient de la langue. */
internal const val SQUELETTE_HEURE_24 = "Hm"
internal const val SQUELETTE_HEURE_12 = "hm"

/** Jour de la semaine, abrégé (« mer. ») puis entier (« mercredi ») : un seul champ, sans ordre. */
internal const val SQUELETTE_JOUR_ABREGE = "EEE"
internal const val SQUELETTE_JOUR = "EEEE"

/** Jour et mois abrégé : « 27 mars », « 27. März », « Mar 27 ». */
internal const val SQUELETTE_JOUR_MOIS = "dMMM"

/** Jour, mois abrégé et année : « 27 mars 2024 », « 27. März 2024 », « Mar 27, 2024 ». */
internal const val SQUELETTE_JOUR_MOIS_ANNEE = "dMMMy"

/** Jour de la semaine, jour, mois et année : « mercredi 27 mars 2024 », « Mittwoch, 27. März 2024 ». */
internal const val SQUELETTE_JOUR_COMPLET = "EEEEdMMMMy"

/** [locale] pour ICU, au calendrier grégorien quelle que soit la langue (cf. [ChatFormatters]). */
internal fun gregorienne(locale: Locale): ULocale = ULocale.forLocale(locale).setKeywordValue("calendar", "gregorian")

@Composable
fun rememberChatFormatters(): ChatFormatters {
    val locales = LocalConfiguration.current.locales
    val locale: Locale = remember(locales) { if (locales.isEmpty) Locale.getDefault() else locales.get(0) }
    // Lu à chaque composition, et non gardé : un passage du téléphone de 24 h à 12 h se voit à la composition
    // suivante. La lecture est celle d'un réglage système, mis en cache par Android dans le processus.
    val heureSur24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val fuseau = fuseauHoraireCourant()
    return remember(locale, heureSur24, fuseau) { ChatFormatters(locale, heureSur24, TimeZone.getTimeZone(fuseau)) }
}

/**
 * 2026-12-01 — l'identifiant du fuseau horaire, tenu à jour par `ACTION_TIMEZONE_CHANGED` tant que l'écran est composé.
 * Rien ne recomposait un écran ouvert au changement de fuseau : la clé de `remember` n'y suffisait pas seule.
 */
@Composable
private fun fuseauHoraireCourant(): String {
    val context = LocalContext.current
    var fuseau by remember { mutableStateOf(TimeZone.getDefault().id) }
    DisposableEffect(context) {
        val recepteur = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                fuseau = fuseauDuSignal(intent)
            }
        }
        ContextCompat.registerReceiver(
            context,
            recepteur,
            IntentFilter(Intent.ACTION_TIMEZONE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Un changement survenu pendant que l'écran n'était pas composé.
        fuseau = TimeZone.getDefault().id
        onDispose { runCatching { context.unregisterReceiver(recepteur) } }
    }
    return fuseau
}

/**
 * Le nouveau fuseau, lu dans le signal lui-même (`Intent.EXTRA_TIMEZONE`) : Android met à jour le fuseau par défaut du
 * processus par un autre chemin que cette diffusion, et rien ne garantit qu'il l'ait déjà fait quand elle arrive. Le
 * fuseau par défaut sert de repli quand l'extra manque.
 *
 * `InlinedApi` : la constante n'est publique que depuis Android 11, mais sa valeur (`"time-zone"`) est copiée à la
 * compilation, et Android met cet extra dans `ACTION_TIMEZONE_CHANGED` depuis toujours (documenté dès l'API 1).
 */
@android.annotation.SuppressLint("InlinedApi")
internal fun fuseauDuSignal(intent: Intent): String =
    intent.getStringExtra(Intent.EXTRA_TIMEZONE)?.takeIf { it.isNotBlank() } ?: TimeZone.getDefault().id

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
    now: Calendar = calendrier(),
): String {
    val then = calendrier().apply { timeInMillis = timestampMillis }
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
 * 2027-01-02 — ce qu'écrit la ligne sous un message : l'heure, ou la date et l'heure ([avecDate]), avec l'année
 * seulement hors de l'année en cours, comme [relativeRowLabel].
 */
fun ChatFormatters.heureDuMessage(
    timestampMillis: Long,
    avecDate: Boolean,
    now: Calendar = calendrier(),
): String {
    val date = Date(timestampMillis)
    if (!avecDate) return time.format(date)
    val annee = calendrier().apply { timeInMillis = timestampMillis }.get(Calendar.YEAR)
    return (if (annee == now.get(Calendar.YEAR)) dateEtHeure else dateEtHeureAvecAnnee).format(date)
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
    now: Calendar = calendrier(),
): String {
    val then = calendrier().apply { timeInMillis = timestampMillis }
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
