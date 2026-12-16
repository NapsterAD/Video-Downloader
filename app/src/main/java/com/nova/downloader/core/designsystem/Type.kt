package com.nova.downloader.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nova.downloader.R

/**
 * App-wide Google Sans (Google Fonts, SIL OFL 1.1 — licence in docs/licenses).
 * Static TTFs for 400 / 500 / 600 / 700 are bundled so typography works offline.
 */
val NovaFontFamily = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold)
)

val NovaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = NovaFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

/*
 * ===================== Neo-Luxe Editorial typography =====================
 * docs/NEO_LUXE_REVAMP_SPEC.md -> kit DESIGN.md. Display roles use the same
 * Google Sans family as the rest of the app, with tight tracking; the serif
 * experiment was superseded by the owner decision to keep one sans voice.
 * The token names retain the historical `Serif` prefix to avoid a repo-wide
 * rename. No serif font file is bundled.
 * These are additive: [NovaTypography] above stays the Material baseline.
 */

/**
 * Editorial display (kit `headline-lg`): 28sp / Bold / tight
 * -0.02em tracking in Google Sans. Screen titles and featured statements.
 * The historical `Serif` name is kept for source compatibility only.
 */
val NovaSerifDisplay = TextStyle(
    fontFamily = NovaFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 28.sp,
    lineHeight = 31.sp,
    letterSpacing = (-0.56).sp
)

/** Wide display — the 32sp end of the spec's 28–32sp display range. */
val NovaSerifDisplayLarge = TextStyle(
    fontFamily = NovaFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 32.sp,
    lineHeight = 36.sp,
    letterSpacing = (-0.64).sp
)

/**
 * Micro-caption (kit `micro-caption`): 12sp / 600 / UPPERCASE / 0.033em
 * (0.4sp) tracking. The 12sp floor keeps eyebrows readable at 200% font
 * scale. Compose has no text-transform, so uppercase the string — the
 * [com.nova.downloader.core.designsystem.components.NovaMicroCaptionText]
 * helper does it for you. Pair with [novaTextSecondary] ink.
 */
val NovaMicroCaption = TextStyle(
    fontFamily = NovaFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.4.sp
)

/** Stat metric, large (kit `stat-metric-lg`): 24sp / 800 / -0.02em. Render maxLines = 1. */
val NovaStatMetricLarge = TextStyle(
    fontFamily = NovaFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 24.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.48).sp
)

/** Stat metric, small (kit `stat-metric-sm`): 15sp / 700 / -0.01em. Render maxLines = 1. */
val NovaStatMetricSmall = TextStyle(
    fontFamily = NovaFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 15.sp,
    lineHeight = 18.sp,
    letterSpacing = (-0.15).sp
)
