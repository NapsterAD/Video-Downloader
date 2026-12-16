package com.nova.downloader.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/**
 * Light scheme: paper canvas, white pedestals, lime action fill with
 * on-accent graphite ink. Material's `primary` role is used for default text,
 * icons and control states, so it carries the AA-safe [NovaLightAccentText]
 * here; actual lime fills use [NovaPapayaFill] explicitly. White is the
 * content colour for the rare default filled control on that deep lime.
 */
private val NovaLightColors = lightColorScheme(
    primary = NovaLightAccentText,
    onPrimary = NovaWhite,
    primaryContainer = NovaLimeWashLight,
    onPrimaryContainer = NovaLightAccentText,
    secondary = NovaMutedInk,
    onSecondary = NovaWhite,
    secondaryContainer = NovaLightSurfaceHigh,
    onSecondaryContainer = NovaLightText,
    tertiary = NovaLightAccentText,
    onTertiary = NovaWhite,
    background = NovaLightCanvas,
    onBackground = NovaLightText,
    surface = NovaLightSurface,
    onSurface = NovaLightText,
    surfaceVariant = NovaLightSurfaceHigh,
    onSurfaceVariant = NovaMutedInk,
    // Failure roles keep the deep red ink for text and the pale container for
    // filled error surfaces; the coral fill is reserved for dark mode, where
    // it clears AA against the graphite canvas.
    error = NovaErrorInkLight,
    onError = NovaWhite,
    errorContainer = NovaErrorContainerLight,
    onErrorContainer = NovaOnErrorContainerLight,
    // Visible mid neutral for input/button outlines (outlineVariant stays the
    // faint divider tone).
    outline = NovaLightControlOutline,
    outlineVariant = NovaLightOutline,
    // Keep elevation neutral: a lime surface tint would turn every raised card
    // green. Ink-based tint reads as a quiet graphite shadow instead.
    surfaceTint = NovaLightText,
    inverseSurface = NovaGraphite,
    inverseOnSurface = NovaDarkText,
    inversePrimary = NovaLime,
    surfaceContainerLowest = NovaWhite,
    surfaceContainerLow = NovaLightSurface,
    surfaceContainer = NovaLightSurfaceHigh,
    surfaceContainerHigh = NovaLightSurfaceHighest,
    surfaceContainerHighest = NovaLightOutline
)

/**
 * Dark scheme (the app default): graphite canvas, graphite surface, lime
 * action fill with on-accent ink. Small lime text is legible directly on
 * graphite, so the lime itself is the accent ink here.
 */
private val NovaDarkColors = darkColorScheme(
    primary = NovaLime,
    onPrimary = NovaOnAccent,
    primaryContainer = NovaLimeContainerDark,
    onPrimaryContainer = NovaLime,
    secondary = NovaDarkTextSecondary,
    onSecondary = NovaGraphite,
    secondaryContainer = NovaGraphiteHigh,
    onSecondaryContainer = NovaDarkText,
    tertiary = NovaLime,
    onTertiary = NovaOnAccent,
    background = NovaGraphite,
    onBackground = NovaDarkText,
    surface = NovaGraphiteSurface,
    onSurface = NovaDarkText,
    surfaceVariant = NovaGraphiteHigh,
    onSurfaceVariant = NovaDarkTextSecondary,
    // Coral is a fill and a large-text tint on graphite; filled error buttons
    // use the on-accent ink so the label never sits in white on coral.
    error = NovaError,
    onError = NovaOnAccent,
    errorContainer = NovaErrorContainerDark,
    onErrorContainer = NovaOnErrorContainerDark,
    // Visible neutral for input/button outlines (outlineVariant stays the
    // faint divider tone).
    outline = NovaDarkControlOutline,
    outlineVariant = NovaGraphiteOutline,
    surfaceTint = NovaDarkText,
    inverseSurface = NovaDarkText,
    inverseOnSurface = NovaGraphite,
    inversePrimary = NovaLightAccentText,
    surfaceContainerLowest = NovaGraphite,
    surfaceContainerLow = NovaGraphiteSurface,
    surfaceContainer = NovaGraphiteHigh,
    surfaceContainerHigh = Color(0xFF262B31),
    surfaceContainerHighest = NovaGraphiteOutline
)

/**
 * The app's *effective* dark flag. The Settings screen can force Light/Dark
 * regardless of the system theme, so `isSystemInDarkTheme()` is the wrong
 * signal for any token helper that must follow the rendered scheme (the
 * amber paused-accent, the thumbnail palettes). [NovaTheme] provides this
 * local; static previews default to light.
 */
val LocalNovaDarkTheme = compositionLocalOf { false }

/**
 * True when the pure-black (AMOLED) scheme is active. Provided by [NovaTheme]
 * only for the dark+AMOLED combination; static previews default to false.
 */
val LocalNovaAmoled = compositionLocalOf { false }

/**
 * NOVA theme: Graphite + Lime, dark-first. The app defaults to dark (see
 * `SettingsDataStore`); Light and AMOLED remain selectable in Settings.
 *
 * @param amoled when true together with [darkTheme], neutral backgrounds and
 *   surfaces become true black / near-black for OLED panels; primary, accent
 *   and error roles are untouched.
 */
@Composable
fun NovaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    content: @Composable () -> Unit
) {
    val useAmoled = amoled && darkTheme
    val darkColors = if (useAmoled) {
        NovaDarkColors.copy(
            background = NovaAmoledCanvas,
            surface = NovaAmoledCanvas,
            surfaceVariant = NovaAmoledSurface,
            surfaceContainerLowest = NovaAmoledCanvas,
            surfaceContainerLow = NovaAmoledSurface,
            surfaceContainer = NovaAmoledSurface,
            surfaceContainerHigh = NovaAmoledSurface,
            surfaceContainerHighest = NovaAmoledSurface
        )
    } else {
        NovaDarkColors
    }
    CompositionLocalProvider(
        LocalNovaDarkTheme provides darkTheme,
        LocalNovaAmoled provides useAmoled
    ) {
        // One platform-motion reading for the whole app; screens and shared
        // components read LocalReduceMotion instead of querying Settings.
        NovaMotionProvider {
            MaterialTheme(
                colorScheme = if (darkTheme) darkColors else NovaLightColors,
                typography = NovaTypography,
                shapes = NovaShapes,
                content = content
            )
        }
    }
}
