package com.nova.downloader

import androidx.compose.ui.graphics.Color
import com.nova.downloader.core.designsystem.NovaAccentText
import com.nova.downloader.core.designsystem.NovaAmoledCanvas
import com.nova.downloader.core.designsystem.NovaAmoledSurface
import com.nova.downloader.core.designsystem.NovaAmoledWell
import com.nova.downloader.core.designsystem.NovaClayWell
import com.nova.downloader.core.designsystem.NovaDarkText
import com.nova.downloader.core.designsystem.NovaDarkTextSecondary
import com.nova.downloader.core.designsystem.NovaErrorInkLight
import com.nova.downloader.core.designsystem.NovaGraphite
import com.nova.downloader.core.designsystem.NovaGraphiteSurface
import com.nova.downloader.core.designsystem.NovaLightCanvas
import com.nova.downloader.core.designsystem.NovaLightSurface
import com.nova.downloader.core.designsystem.NovaLightSurfaceHigh
import com.nova.downloader.core.designsystem.NovaLightSurfaceHighest
import com.nova.downloader.core.designsystem.NovaLime
import com.nova.downloader.core.designsystem.NovaMediaInk
import com.nova.downloader.core.designsystem.NovaMediaStage
import com.nova.downloader.core.designsystem.NovaMutedInk
import com.nova.downloader.core.designsystem.NovaOnAccent
import com.nova.downloader.core.designsystem.NovaOrange
import com.nova.downloader.core.designsystem.NovaPapayaFill
import com.nova.downloader.core.designsystem.NovaPapayaInk
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaWarningInk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Locks the Lime Paper (Graphite + Lime) contract and its WCAG maths. Colour
 * regressions are silent in screenshots, so the palette itself is asserted:
 * lime is a fill with dark ink, and every small-text token clears 4.5:1 on its
 * intended surface, including the light wells behind grouped rows.
 */
class NovaDesignSystemTest {

    @Test
    fun brand_primary_is_approved_lime() {
        assertEquals(Color(0xFFCEEB48), NovaLime)
        assertEquals(NovaLime, NovaOrange)
        assertEquals(NovaLime, NovaPapayaFill)
        assertEquals(Color(0xFF11140A), NovaPapayaInk)
    }

    @Test
    fun lime_fill_carries_dark_ink_not_white() {
        // 13.83:1 - the on-accent ink is deliberately near-black.
        assertContrastAtLeast(7.0, NovaOnAccent, NovaLime, "on-accent ink on lime")
        assertTrue(
            "On-accent ink must be darker than the lime fill",
            relativeLuminance(NovaOnAccent) < relativeLuminance(NovaLime)
        )
    }

    @Test
    fun lime_reads_as_accent_text_on_graphite() {
        assertContrastAtLeast(7.0, NovaLime, NovaGraphite, "lime on graphite canvas")
        assertContrastAtLeast(7.0, NovaLime, NovaGraphiteSurface, "lime on graphite surface")
        assertContrastAtLeast(7.0, NovaDarkText, NovaGraphite, "body ink on graphite")
    }

    @Test
    fun light_theme_text_tokens_clear_aa() {
        assertContrastAtLeast(4.5, NovaAccentText, NovaLightCanvas, "accent ink on light canvas")
        assertContrastAtLeast(4.5, NovaAccentText, NovaLightSurface, "accent ink on light surface")
        assertContrastAtLeast(4.5, NovaErrorInkLight, NovaLightCanvas, "error ink on light canvas")
        assertContrastAtLeast(4.5, NovaWarningInk, NovaLightCanvas, "warning ink on light canvas")
        assertContrastAtLeast(4.5, NovaMutedInk, NovaLightCanvas, "secondary ink on light canvas")
        assertContrastAtLeast(4.5, NovaMutedInk, NovaLightSurfaceHigh, "secondary ink on light well")
        assertContrastAtLeast(4.5, NovaMutedInk, NovaLightSurfaceHighest, "secondary ink on highest neutral")
    }

    @Test
    fun light_progress_inks_clear_non_text_contrast_on_clay() {
        // Thin rails use the darkened status inks in light mode; raw lime on
        // the clay well is only ~1.1:1 and would be invisible.
        assertContrastAtLeast(3.0, NovaAccentText, NovaClayWell, "lime progress ink on clay well")
        assertContrastAtLeast(3.0, NovaWarningInk, NovaClayWell, "warning progress ink on clay well")
        assertContrastAtLeast(3.0, NovaErrorInkLight, NovaClayWell, "error progress ink on clay well")
    }

    @Test
    fun dark_secondary_text_clears_aa_on_surface() {
        assertContrastAtLeast(
            4.5,
            NovaDarkTextSecondary,
            NovaGraphiteSurface,
            "secondary ink on graphite surface"
        )
    }

    @Test
    fun amoled_extends_dark_with_true_black_but_keeps_contrast() {
        assertEquals(Color(0xFF000000), NovaAmoledCanvas)
        assertEquals(Color(0xFF0A0A0A), NovaAmoledSurface)
        assertEquals(Color(0xFF141414), NovaAmoledWell)
        assertContrastAtLeast(15.0, NovaDarkText, NovaAmoledCanvas, "body ink on AMOLED canvas")
        assertContrastAtLeast(15.0, NovaDarkText, NovaAmoledSurface, "body ink on AMOLED surface")
        assertContrastAtLeast(7.0, NovaLime, NovaAmoledCanvas, "lime on AMOLED canvas")
    }

    @Test
    fun media_stage_is_theme_invariant_white_on_black() {
        // The player and Vault photo viewer keep a black stage in Light, Dark
        // and AMOLED. These tokens must never pick up the app theme.
        assertEquals(Color(0xFF000000), NovaMediaStage)
        assertEquals(Color(0xFFFFFFFF), NovaMediaInk)
        assertContrastAtLeast(15.0, NovaMediaInk, NovaMediaStage, "media ink on media stage")
        assertContrastAtLeast(7.0, NovaLime, NovaMediaStage, "lime on media stage")
        assertContrastAtLeast(7.0, NovaOnAccent, NovaLime, "on-accent ink on lime")
    }

    @Test
    fun spacing_follows_4dp_grid() {
        listOf(
            NovaSpacing.xs,
            NovaSpacing.sm,
            NovaSpacing.md,
            NovaSpacing.lg,
            NovaSpacing.screenMargin,
            NovaSpacing.xl
        ).forEach { dp ->
            assertEquals("Expected $dp to sit on the 4dp grid", 0f, dp.value % 4f, 0.0001f)
        }
    }

    private fun assertContrastAtLeast(minimum: Double, foreground: Color, background: Color, label: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            "$label must be >= $minimum:1 but was ${"%.2f".format(ratio)}:1",
            ratio >= minimum
        )
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val lighter = max(relativeLuminance(a), relativeLuminance(b))
        val darker = min(relativeLuminance(a), relativeLuminance(b))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
