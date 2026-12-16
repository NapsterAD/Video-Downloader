package com.nova.downloader.core.designsystem

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 4dp grid. Primary screens carry a 20dp horizontal margin.
 */
object NovaSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val screenMargin: Dp = 20.dp
    val xl: Dp = 24.dp

    /**
     * Neo-Luxe editorial section gap (28dp) — the generous screen-level
     * breathing room between modules (kit DESIGN.md `space-xl`).
     */
    val sectionGap: Dp = 28.dp

    /**
     * Neo-Luxe module interior padding (20dp) — the uniform card padding
     * (kit DESIGN.md `space-lg`).
     */
    val modulePadding: Dp = 20.dp

    /**
     * Shared clearance for the floating bottom bar. The bar reserves this
     * height [androidx.compose.foundation.layout.heightIn] in the Scaffold and
     * every scrollable screen uses the same value as its bottom content
     * padding, so the last row can always be scrolled clear of the bar.
     * Replaces the per-screen 96.dp magic numbers.
     */
    val bottomBarClearance: Dp = 96.dp
}
