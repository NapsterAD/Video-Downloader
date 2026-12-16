package com.nova.downloader.core.designsystem.figma

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.NovaFontFamily

// WCAG-tuned Lime Paper palette: lime fills carry dark FigInk labels,
// #4D6B00 passes 5.72:1 as small text on the paper canvas, #64695D passes
// 5.26:1 on #F7F7F3 (and 4.91:1 on the #EEEFE8 well).
val FigOrange = Color(0xFFCEEB48)        // lime accent - icons, decorations, progress
val FigCtaOrange = Color(0xFFCEEB48)     // buttons/selected fills (labels read dark FigInk)
val FigOrangeDeep = Color(0xFF4D6B00)    // small lime text on light (5.72:1)
val FigInk = Color(0xFF0E100C)
val FigMuted = Color(0xFF64695D)         // 5.26:1 on the paper canvas
val FigMutedDisabled = Color(0xFF8A9182)
val FigSurface = Color(0xFFF7F7F3)
val FigMutedOnDark = Color(0xFFA3AAB3)   // 7.5:1 on #171A1D

// AMOLED true-black extension. Canvas/surface/well mirror NovaAmoled*.
val FigAmoledCanvas = Color(0xFF000000)
val FigAmoledSurface = Color(0xFF0A0A0A)
val FigAmoledWell = Color(0xFF141414)
val FigAmoledWash = Color(0xFF1A2010)
val FigAmoledObsidian = Color(0xFF121212)

// Media stage: the player and Vault photo viewer stay black in every theme.
val FigMediaStage = Color(0xFF000000)
val FigMediaInk = Color(0xFFFFFFFF)
val FigMediaGlass = Color.Black.copy(alpha = 0.44f)
val FigMediaGlassBorder = Color.White.copy(alpha = 0.16f)
val FigMediaTrack = Color.White.copy(alpha = 0.16f)
val FigMediaDivider = Color.White.copy(alpha = 0.08f)
val FigPlayerSheet = Color(0xFF171A1D)
val FigPlayerTextMuted = Color(0xFF8E959D)

// Sheet scrim and skeleton highlight.
val FigScrim = Color.Black.copy(alpha = 0.52f)
val FigShimmerHighlight = Color.White.copy(alpha = 0.22f)

// Bottom-nav theme pairs (FBox/FText take raw ARGB longs). The selected state
// is a lime wash behind an ink glyph, mirroring NovaBottomBar; the night
// counterparts keep every raw hex legible on the graphite surface.
private const val FigNavFillLight = 0xFFFFFFFF        // NovaLightSurface
private const val FigNavFillDark = 0xFF171A1D         // NovaGraphiteSurface
private const val FigNavHairlineLight = 0xFFE1E2D8    // NovaLightOutline
private const val FigNavHairlineDark = 0xFF2C3138     // NovaGraphiteOutline
private const val FigNavWashLight = 0xFFEAF4C6         // NovaLimeWashLight
private const val FigNavWashDark = 0xFF26301A          // NovaLimeWashDark
private const val FigNavSelectedLight = 0xFF0E100C    // NovaLightText
private const val FigNavSelectedDark = 0xFFEDEFF1     // NovaDarkText
private const val FigNavMutedLight = 0xFF64695D       // NovaTextSecondary
private const val FigNavMutedDark = 0xFFA3AAB3        // NovaDarkTextSecondary

@Composable
fun FBox(
    x: Int, y: Int, w: Int, h: Int,
    fill: Long? = null,
    radius: Int = 0,
    stroke: Long? = null,
    strokeWidth: Int = 1,
    alpha: Float = 1f,
    shadow: Int = 0,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit = {}
) {
    var m = Modifier.offset(x.dp, y.dp).width(w.dp)
    if (h > 0) m = m.height(h.dp)
    if (alpha != 1f) m = m.alpha(alpha)
    if (shadow > 0) m = m.shadow(shadow.dp, RoundedCornerShape(radius.dp))
    if (fill != null) {
        m = if (radius > 0) m.clip(RoundedCornerShape(radius.dp)).background(Color(fill))
        else m.background(Color(fill))
    }
    if (stroke != null) m = m.border(strokeWidth.dp, Color(stroke), RoundedCornerShape(radius.dp))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Box(m) { content() }
}

/** Width fixed, height wraps, font padding off: no clipped glyphs. */
@Composable
fun FText(
    x: Int, y: Int, w: Int,
    text: String,
    color: Long,
    size: Int,
    weight: Int = 400,
    align: Int = 0,
    lineHeight: Float = 0f,
    maxLines: Int = Int.MAX_VALUE
) {
    Text(
        text = text,
        modifier = Modifier.offset(x.dp, y.dp).width(w.dp).wrapContentHeight(unbounded = true),
        color = Color(color),
        fontFamily = NovaFontFamily,
        fontSize = size.sp,
        fontWeight = FontWeight(weight),
        lineHeight = if (lineHeight > 0f) lineHeight.sp else TextUnit.Unspecified,
        textAlign = when (align) { 1 -> TextAlign.Center; 2 -> TextAlign.End; else -> TextAlign.Start },
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Visible,
        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
    )
}

/** Figma pill chip with a 48dp invisible hit area (Material touch minimum). */
@Composable
fun FChip(
    x: Int, y: Int, w: Int, h: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .offset(x.dp, y.dp)
            .width(w.dp)
            .height(h.dp)
            .clip(RoundedCornerShape((h / 2).dp))
            .background(if (selected) FigCtaOrange else FigSurface),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            // AA: on-accent dark ink on the lime fill (white on lime is only
            // ~1.4:1 at any size, so the label never follows Theme.onPrimary).
            color = FigInk,
            fontFamily = NovaFontFamily,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
        )
    }
    // 48dp hit area centred on the chip
    Box(
        Modifier
            .offset((x + w / 2 - 24).dp, (y + h / 2 - 24).dp)
            .size(48.dp, 48.dp)
            .clickable(onClick = onClick)
    )
}

/** Exact Figma bottom navigation; [active] 0..3. */
@Composable
fun FBottomNav(active: Int) {
    // Theme-aware nav palette: the selected glyph + label use ink over a lime
    // wash capsule, with lifted night counterparts for the fill / hairline /
    // inks instead of raw light-mode hex.
    val dark = LocalNovaDarkTheme.current
    val barFill = if (dark) FigNavFillDark else FigNavFillLight
    val hairline = if (dark) FigNavHairlineDark else FigNavHairlineLight
    val wash = if (dark) FigNavWashDark else FigNavWashLight
    val selectedInk = if (dark) FigNavSelectedDark else FigNavSelectedLight
    val mutedInk = if (dark) FigNavMutedDark else FigNavMutedLight
    val labels = listOf("Home", "Browser", "Downloads", "Library")
    val glyphs = listOf("⌂", "◎", "↓", "▤")
    val iconX = listOf(42, 136, 230, 324)
    val labelX = listOf(29, 123, 217, 311)
    val labelW = listOf(32, 44, 60, 38)
    FBox(0, 762, 390, 82, fill = barFill) {
        FBox(0, 0, 390, 1, fill = hairline) {}
        for (i in 0..3) {
            val selected = i == active
            if (selected) {
                FBox(
                    x = iconX[i] - 9, y = 10, w = 44, h = 28,
                    fill = wash, radius = 14
                ) {}
            }
            FText(
                x = iconX[i], y = 13, w = 26,
                text = glyphs[i],
                color = if (selected) selectedInk else mutedInk,
                size = 23, weight = 400
            )
            FText(
                x = labelX[i], y = 49, w = labelW[i],
                text = labels[i],
                color = if (selected) selectedInk else mutedInk,
                size = 11,
                weight = if (selected) 600 else 400,
                maxLines = 1
            )
        }
    }
}
