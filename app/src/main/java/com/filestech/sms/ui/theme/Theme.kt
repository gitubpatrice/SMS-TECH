package com.filestech.sms.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.filestech.sms.domain.settings.Appearance
import com.filestech.sms.domain.settings.ThemeMode

@Composable
fun SmsTechTheme(
    appearance: Appearance,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDarkTech = appearance.themeMode == ThemeMode.DARK_TECH
    val useDark = when (appearance.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.DARK_TECH -> true
    }
    val ctx = LocalContext.current
    // Dark Tech is an opinionated, fixed palette: ignore dynamic colors and AMOLED override.
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        appearance.dynamicColors && !isDarkTech

    val scheme = colorSchemeFor(
        appearance = appearance,
        useDark = useDark,
        dynamic = if (dynamicAvailable) {
            { dark -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx) }
        } else {
            null
        },
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            // `Window.statusBarColor` is deprecated on API 35+ (Android 15) — the new
            // edge-to-edge model paints the system bars transparently by default once
            // `enableEdgeToEdge()` is called on the Activity. Until we migrate the whole app
            // to edge-to-edge (separate chantier — needs Scaffold inset handling audit), we
            // keep the explicit transparent assignment so the bar stays correct on API < 35.
            // The `@Suppress` is scoped to this single line on purpose.
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDark
        }
    }

    // La typographie de l'appli reste AppTypography ; le coefficient n'agit que dans les
    // périmètres [MessageTextSize] (messages, saisie, listes de conversations).
    CompositionLocalProvider(
        LocalMessageTextFactor provides appearance.textScale.factor(),
        LocalDateDesMessages provides appearance.showMessageDate,
        LocalCouleurDesBulles provides appearance.defaultBubbleColorArgb,
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

/**
 * The app's colour scheme. [dynamic] gives the phone's Material You scheme (light or dark), or is `null` when dynamic
 * colours are off, unavailable (Android 11 and older) or overridden by Dark Tech.
 */
internal fun colorSchemeFor(
    appearance: Appearance,
    useDark: Boolean,
    dynamic: ((dark: Boolean) -> ColorScheme)?,
): ColorScheme {
    val isDarkTech = appearance.themeMode == ThemeMode.DARK_TECH
    val baseScheme: ColorScheme = when {
        isDarkTech -> darkTechScheme()
        dynamic != null && useDark -> dynamic(true).maybeAmoled(appearance.amoledTrueBlack)
            .withBrandSnackbar().withSurfaceBackground()
        dynamic != null -> dynamic(false).withBrandSnackbar().withSurfaceBackground()
        useDark -> darkScheme(appearance.amoledTrueBlack)
        else -> lightScheme()
    }
    // The custom accent doesn't make sense over the Dark Tech palette (which is the whole point).
    return appearance.customAccentArgb
        ?.takeIf { !isDarkTech }
        ?.let { argb -> baseScheme.copy(primary = Color(argb)) }
        ?: baseScheme
}

/**
 * 2026-12-19 (Patrice, S24 FE) — **one background behind the whole screen, as in the app's own palettes.**
 *
 * The screen ([MaterialTheme]'s `background`, under every `Scaffold`) and its rows, bars and cards (`surface`) share
 * one colour in all four palettes of [Color.kt][lightScheme]. Material You does not promise it: on Samsung One UI the
 * light dynamic `background` is a light grey while `surface` stays white, and the conversation list showed a grey strip
 * around the search field, between a white top bar and white rows. Bubbles and settings cards are chosen against
 * `surface` ([bubbleIncomingColor], [settingsBlockColor]), so the screen takes its colour, and its text colour too.
 */
private fun ColorScheme.withSurfaceBackground(): ColorScheme =
    copy(background = surface, onBackground = onSurface)

private fun ColorScheme.maybeAmoled(amoled: Boolean): ColorScheme =
    if (amoled) copy(background = Color.Black, surface = Color.Black) else this

/**
 * Forces our brand slate-blue `Snackbar` palette onto a Material You / dynamic-color scheme.
 * Without this, `dynamicDarkColorScheme` / `dynamicLightColorScheme` derive `inverseSurface`
 * from the wallpaper, which on Samsung One UI commonly resolves to near-black — turning what
 * should be a brand-coloured slate-blue toast into a "black Material 3 default" indistinguishable
 * from the OS shell. Reported as v1.2.2 UX regression.
 */
private fun ColorScheme.withBrandSnackbar(): ColorScheme =
    copy(inverseSurface = SnackbarBg, inverseOnSurface = SnackbarOn)
