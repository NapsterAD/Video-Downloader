package com.nova.downloader.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * NOVA brand palette - Lime Paper / Graphite + Lime (2026-12-06).
 *
 * Graphite is the default surface family; lime is the single action/signal
 * accent. Lime is a FILL colour: dark ink sits on it. Small lime-coloured text
 * or glyphs on a light canvas use the darker [NovaAccentText] instead.
 *
 * Light mode is paper and white cards, not a second accent family. The muted
 * ink is deliberately dark enough to clear AA on every light neutral,
 * including the surface-high wells (4.5:1+, not just on the canvas).
 *
 * The legacy orange/papaya/warm/Neo-Luxe names below are retained for source
 * compatibility; every value resolves to this system. New code should prefer
 * the neutral aliases ([NovaLime], [NovaOnAccent], [NovaGraphite], ...).
 */
val NovaLime = Color(0xFFCEEB48)
val NovaOnAccent = Color(0xFF11140A)

val NovaGraphite = Color(0xFF0F1113)
val NovaGraphiteSurface = Color(0xFF171A1D)
val NovaGraphiteHigh = Color(0xFF20242A)
val NovaGraphiteOutline = Color(0xFF2C3138)

val NovaLightCanvas = Color(0xFFF7F7F3)
val NovaLightSurface = Color(0xFFFFFFFF)
val NovaLightText = Color(0xFF0E100C)
val NovaLightAccentText = Color(0xFF4D6B00)
val NovaLightOutline = Color(0xFFE1E2D8)
val NovaLightSurfaceHigh = Color(0xFFEEEFE8)
val NovaLightSurfaceHighest = Color(0xFFE5E8DC)
val NovaLightControlOutline = Color(0xFF828A7A)

/*
 * ===================== AMOLED =====================
 * True-black extension of the dark scheme. Helpers, the Material scheme and
 * the Appearance preview all read these names so the OLED palette has one
 * definition.
 */
val NovaAmoledCanvas = Color(0xFF000000)
val NovaAmoledSurface = Color(0xFF0A0A0A)
val NovaAmoledWell = Color(0xFF141414)
val NovaAmoledWash = Color(0xFF1A2010)
val NovaAmoledObsidian = Color(0xFF121212)

val NovaDarkText = Color(0xFFEDEFF1)
val NovaDarkTextSecondary = Color(0xFFA3AAB3)
val NovaDarkControlOutline = Color(0xFF626B74)

val NovaLimeWashLight = Color(0xFFEAF4C6)
val NovaLimeWashDark = Color(0xFF26301A)
val NovaLimeContainerDark = Color(0xFF2A331A)

/** Warning fill; small warning text uses [NovaWarningInk] on light. */
val NovaWarning = Color(0xFFF5B94A)
val NovaWarningInk = Color(0xFF8A5A00)

/** Error fill; small error text uses [NovaErrorInkLight] on light. */
val NovaError = Color(0xFFFF6B6B)
val NovaErrorInkLight = Color(0xFFB3261E)
val NovaErrorContainerLight = Color(0xFFFFE1E1)
val NovaOnErrorContainerLight = Color(0xFF8C1D18)
val NovaErrorContainerDark = Color(0xFF3A1D1D)
val NovaOnErrorContainerDark = Color(0xFFFFB4AB)

/*
 * ===================== Media surfaces =====================
 * The player and the Vault photo viewer keep a dark stage in every app theme,
 * so these tokens are theme-invariant by design: white ink on black, lime fill.
 * Light/AMOLED parity must never repaint the stage.
 */
val NovaMediaStage = Color(0xFF000000)
val NovaMediaInk = Color(0xFFFFFFFF)
val NovaPlayerSheet = NovaGraphiteSurface
val NovaPlayerTextMuted = Color(0xFF8E959D)
val NovaPlayerErrorInk = NovaError

/** Translucent chrome used over [NovaMediaStage]. */
val NovaMediaGlass = Color.Black.copy(alpha = 0.44f)
val NovaMediaGlassBorder = Color.White.copy(alpha = 0.16f)
val NovaMediaTrack = Color.White.copy(alpha = 0.16f)
val NovaMediaDivider = Color.White.copy(alpha = 0.08f)

/** Dim behind bottom sheets. */
val NovaScrim = Color.Black.copy(alpha = 0.52f)

/** Highlight band for skeleton/progress shimmer. */
val NovaShimmerHighlight = Color.White.copy(alpha = 0.22f)

/**
 * Legacy brand aliases. [NovaOrange] is now the lime accent; [NovaOrangeDeep]
 * is the AA-safe accent ink used on light surfaces.
 */
val NovaOrange = NovaLime
val NovaOrangeDeep = NovaLightAccentText

/**
 * AA-safe muted ink for small metadata. 5.26:1 on the paper canvas, 5.01:1 on
 * white, 4.91:1 on the light well and 4.54:1 on the highest neutral, so the
 * same grey is safe inside cards and grouped rows.
 */
val NovaMutedInk = Color(0xFF64695D)

/** P1 contrast: AA-safe ink for semi-bold section labels. */
val NovaSectionInk = Color(0xFF3A3F37)
val NovaWhite = Color(0xFFFFFFFF)
val NovaSurfaceGray = NovaLightSurfaceHigh
val NovaInk = NovaLightText
val NovaInkSecondary = NovaMutedInk
val NovaAccentSurface = NovaLimeWashLight
val NovaOutline = NovaLightOutline

/**
 * AA-safe ACCENT TEXT for lime-on-light labels. Lime itself is a fill; this
 * darker lime ink is 5.72:1 on the paper canvas and 6.14:1 on a white card.
 * [NovaAccentTextDark] is the light-on-dark counterpart. Read the pair through
 * [novaAccentText] so a forced Light/Dark setting stays truthful.
 */
val NovaAccentText = NovaLightAccentText
val NovaAccentTextDark = NovaLime

/** Alias for [NovaAccentText] for callers that think in "orange text". */
val NovaOrangeText = NovaAccentText

@Composable
fun novaAccentText(): Color =
    if (LocalNovaDarkTheme.current) NovaAccentTextDark else NovaAccentText

/**
 * Ink for content ON the lime action fill: the palette's on-accent
 * `#11140A`, which is 13.83:1 on lime. Never white on lime.
 */
val NovaOnBrandInk = NovaOnAccent

/** Alias for [NovaOnBrandInk]. */
val NovaOnOrangeText = NovaOnBrandInk

@Composable
fun novaOnBrandInk(): Color = NovaOnBrandInk

/** Dark-theme counterparts. */
val NovaOrangeDark = NovaLime
val NovaNightBackground = NovaGraphite
val NovaNightSurface = NovaGraphiteSurface
val NovaNightSurfaceVariant = NovaGraphiteHigh
val NovaNightInk = NovaDarkText
val NovaNightInkSecondary = NovaDarkTextSecondary

/**
 * Success is lime in the status language. Small success text on light uses
 * [novaSuccessText] (the darker lime ink) instead of the raw fill.
 */
val NovaSuccess = NovaLime

/**
 * Warning amber. The fill is [NovaWarning]; the theme-aware [novaAmber] is the
 * text-safe signal (dark amber ink on light, amber on dark).
 */
val NovaAmber = NovaWarning
val NovaAmberDark = NovaWarning

/**
 * Failure coral. It is a fill/status tint; small error text on light uses
 * [novaErrorInk] (the darker red) instead.
 */
val NovaAlert = NovaError

/** Theme-aware PAUSED accent: text-safe amber ink in light, amber in dark. */
@Composable
fun novaAmber(): Color =
    if (LocalNovaDarkTheme.current) NovaAmber else NovaWarningInk

/**
 * Muted editorial thumbnail tints used by media cards. The palette is now
 * graphite/sage rather than warm stone so thumbnails sit inside the same
 * neutral family as the canvas. Chosen per item through
 * [novaThumbTint]/[novaThumbContainer] so the same media always gets the same
 * colour.
 */
private val NovaThumbPalette = listOf(
    Color(0xFFDDE3D2),
    Color(0xFFD6DDD2),
    Color(0xFFD9DED6),
    Color(0xFFDCE1D5),
    Color(0xFFD4DBD1),
    Color(0xFFE1E5DA),
    Color(0xFFD8DED3),
    Color(0xFFD5DAD3),
    Color(0xFFE3E7DC)
)

/**
 * Dark counterpart of [NovaThumbPalette] - muted olive/graphite containers
 * (#252B26-#2D3428) so thumbnails stay quiet after dark. Per-index identity is
 * preserved between the two palettes.
 */
private val NovaThumbDarkPalette = listOf(
    Color(0xFF2A3024),
    Color(0xFF262C2A),
    Color(0xFF2B3128),
    Color(0xFF252B26),
    Color(0xFF29302B),
    Color(0xFF2C3329),
    Color(0xFF262D25),
    Color(0xFF2A312E),
    Color(0xFF2D3428)
)

/** Stable per-key palette slot so the same media always gets the same colour. */
private fun novaThumbIndex(key: String): Int =
    (key.hashCode().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) }) % NovaThumbPalette.size

/** Stable per-key tint so lists keep a consistent card colour. */
fun novaThumbTint(key: String): Color = NovaThumbPalette[novaThumbIndex(key)]

/**
 * Theme-aware thumbnail container: the muted light palette in light mode, the
 * muted night palette in dark mode. Reads [LocalNovaDarkTheme] so an in-app
 * forced theme picks the right palette, not just the system one. Hashes `key`
 * exactly like [novaThumbTint], so a given item keeps its slot in both themes.
 */
@Composable
fun novaThumbContainer(key: String): Color =
    (if (LocalNovaDarkTheme.current) NovaThumbDarkPalette else NovaThumbPalette)[novaThumbIndex(key)]

/*
 * ===================== Canvas / card / well =====================
 * The light canvas is a warm-neutral paper, the dark canvas graphite. The
 * legacy "warm" names are retained; the values are the Graphite + Lime system.
 */

/** Light app canvas `#F7F7F3`. */
val NovaWarmCanvasLight = NovaLightCanvas

/** Dark app canvas `#0F1113`. */
val NovaWarmCanvasDark = NovaGraphite

/** Dark card surface `#171A1D`. */
val NovaWarmCardDark = NovaGraphiteSurface

/**
 * Theme-aware canvas. Reads [LocalNovaDarkTheme], not the system flag, so an
 * in-app forced Light/Dark setting stays truthful. AMOLED uses true black.
 */
@Composable
fun novaWarmCanvas(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledCanvas
    LocalNovaDarkTheme.current -> NovaWarmCanvasDark
    else -> NovaWarmCanvasLight
}

/** Light card surface `#FFFFFF`. */
val NovaWarmCardLight = NovaLightSurface

/**
 * Theme-aware card surface. Cards that must remain dark in *both* themes use
 * [NovaWarmCardDark] directly.
 */
@Composable
fun novaWarmCardSurface(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledSurface
    LocalNovaDarkTheme.current -> NovaWarmCardDark
    else -> NovaWarmCardLight
}

/** Near-black heading ink on the light canvas. */
val NovaWarmInk = NovaLightText

/** Section-heading ink: [NovaWarmInk] in light, [NovaNightInk] in dark. */
@Composable
fun novaSectionHeadingInk(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInk else NovaWarmInk

/*
 * ===================== Graphite + Lime surface tokens =====================
 * These are the tokens the screens actually read. Legacy Neo-Luxe names are
 * kept so call sites do not need a repo-wide rename.
 */

/** Light canvas `#F7F7F3`. */
val NovaBoneCanvas = NovaLightCanvas

/** Light card pedestal `#FFFFFF`. */
val NovaCardPedestal = NovaLightSurface

/** Recessed light well `#EEEFE8`. */
val NovaClayWell = NovaLightSurfaceHigh

/**
 * Lime accent fill `#CEEB48` for icons, dots, borders and decorative fills.
 * Small accent TEXT on light reads [NovaAccentText] instead. The composable
 * [novaPapaya] chooses the correct ink for the active theme.
 */
val NovaPapaya = NovaLime

/** Lime action fill for buttons, selected pills and switch tracks. */
val NovaPapayaFill = NovaLime

/** Content on [NovaPapayaFill]: on-accent ink, never white. */
val NovaPapayaInk = NovaOnAccent

/** Graphite anchor for inverted hero cards. */
val NovaObsidian = NovaGraphite

/** Text secondary `#64695D` - 5.26:1 on paper (AA body grey). */
val NovaTextSecondary = NovaMutedInk

/**
 * Text tertiary `#7C8277` - decorative only (3.7:1 on the light canvas):
 * micro-captions, placeholders, quiet glyph tints. Never body copy.
 */
val NovaTextTertiary = Color(0xFF7C8277)

/** Ghost hairline `#E1E2D8` - 1dp card borders and dividers in light mode. */
val NovaGhostBorder = NovaLightOutline

/** Ghost hairline for dark containers - the palette outline `#2C3138`. */
val NovaGhostBorderDark = NovaGraphiteOutline

/** Status success fill = lime. */
val NovaLuxeSuccess = NovaLime

/** Status warning fill = amber. */
val NovaLuxeWarning = NovaWarning

/**
 * Soft graphite shadows for the ghost-border card helper. The old warm brown
 * tint would read as dirt against the neutral canvas.
 */
val NovaWarmShadowTight = Color(0x240E100C)
val NovaWarmShadowSoft = Color(0x120E100C)

/** Theme-aware canvas: light `#F7F7F3`, dark `#0F1113`, AMOLED true black. */
@Composable
fun novaBoneCanvas(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledCanvas
    LocalNovaDarkTheme.current -> NovaWarmCanvasDark
    else -> NovaBoneCanvas
}

/** Theme-aware card pedestal: `#FFFFFF` light, `#171A1D` dark, near-black AMOLED. */
@Composable
fun novaCardPedestal(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledSurface
    LocalNovaDarkTheme.current -> NovaWarmCardDark
    else -> NovaCardPedestal
}

/** Theme-aware clay well: `#EEEFE8` light, `#20242A` dark, `#141414` AMOLED. */
@Composable
fun novaClayWell(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledWell
    LocalNovaDarkTheme.current -> NovaNightSurfaceVariant
    else -> NovaClayWell
}

/**
 * Theme-aware accent ink for icons, dots and small labels. On dark it is the
 * lime fill; on light it is the darker lime ink because raw lime on a light
 * surface is only ~1.5:1. Action FILLS still use [novaPapayaFill].
 */
@Composable
fun novaPapaya(): Color =
    if (LocalNovaDarkTheme.current) NovaPapaya else NovaAccentText

/** Lime action fill - theme-stable `#CEEB48`, on-accent ink content. */
@Composable
fun novaPapayaFill(): Color = NovaPapayaFill

/**
 * Soft lime wash for selected bottom-nav pills and the Home hero well:
 * `#EAF4C6` in light, `#26301A` in dark. Never carries small text; selected
 * labels use [novaAccentText] on top.
 */
@Composable
fun novaPapayaWash(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledWash
    LocalNovaDarkTheme.current -> NovaLimeWashDark
    else -> NovaLimeWashLight
}

/** Content on the action fill - on-accent ink in both schemes. */
@Composable
fun novaPapayaInk(): Color = NovaPapayaInk

/** Obsidian anchor: graphite in light, surface-high in dark, `#121212` AMOLED. */
@Composable
fun novaObsidian(): Color = when {
    LocalNovaAmoled.current -> NovaAmoledObsidian
    LocalNovaDarkTheme.current -> NovaNightSurfaceVariant
    else -> NovaObsidian
}

/** Ink on obsidian: light canvas in light, night ink in dark. */
@Composable
fun novaOnObsidian(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInk else NovaLightCanvas

/** Secondary text: `#64695D` in light, `#A3AAB3` in dark. */
@Composable
fun novaTextSecondary(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInkSecondary else NovaTextSecondary

/** Tertiary text: `#7C8277` in light, `#A3AAB3` in dark (decorative only). */
@Composable
fun novaTextTertiary(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInkSecondary else NovaTextTertiary

/** Theme-aware ghost hairline for 1dp borders and dividers. */
@Composable
fun novaGhostBorderColor(): Color =
    if (LocalNovaDarkTheme.current) NovaGhostBorderDark else NovaGhostBorder

/** AA-safe error/destructive text ink on both light and dark surfaces. */
@Composable
fun novaErrorInk(): Color =
    if (LocalNovaDarkTheme.current) NovaError else NovaErrorInkLight

/** AA-safe success text ink on light white/bone and dark surfaces. */
@Composable
fun novaSuccessText(): Color =
    if (LocalNovaDarkTheme.current) NovaLime else NovaLightAccentText
