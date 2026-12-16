package com.nova.downloader.core.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaOnBrandInk
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaSectionHeadingInk
import com.nova.downloader.core.designsystem.novaTextSecondary

/**
 * Three small, reusable pieces shared by the 7-screen redesign. Every colour
 * comes from [MaterialTheme.colorScheme] (the NovaTheme tokens), every corner
 * from [MaterialTheme.shapes], every type style from [MaterialTheme.typography]
 * and every gap from [NovaSpacing] — no new palette entries or dependencies.
 */

/**
 * The single shape / padding / touch-height language shared by [NovaBadge] and
 * every NovaChip-derived filter chip. Selected and unselected states MUST read
 * these same values, so toggling a chip never shifts its shape or padding —
 * only its colours change. Only the touch heights differ: the clickable chip
 * states take the 48dp minimum, the non-clickable badge is a compact tag.
 */
object NovaChipBadgeStyle {
    /** Pill shape used by badges and both chip states. */
    val shape: Shape = CircleShape

    /** Identical content padding for selected, unselected and badge states. */
    val contentPadding: PaddingValues = PaddingValues(
        horizontal = NovaSpacing.sm,
        vertical = NovaSpacing.xs
    )

    /**
     * Shared minimum touch height for the clickable [NovaChip] states — the
     * 48dp Material touch minimum (the old 40dp was below it).
     */
    val minHeight: Dp = 48.dp

    /**
     * A quality/container tag is a label, not a button: 20dp tall with a tight
     * 8×2dp inset. The old 40dp minimum turned "MP4" into a brick-sized pill
     * that dominated the Library row.
     */
    val badgeMinHeight: Dp = 20.dp
    val badgeContentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
}

/** Resolved container/content colours for one filter-chip state. */
data class NovaChipStateColors(val container: Color, val content: Color)

/**
 * The one selected/unselected chip colour contract: brand primary when
 * selected, quiet neutral surface when not. Shape and padding never change.
 */
@Composable
fun novaChipStateColors(selected: Boolean): NovaChipStateColors = if (selected) {
    NovaChipStateColors(
        container = novaPapayaFill(),
        // AA-safe on-accent ink on lime (white-on-lime is only ~1.4:1).
        content = novaOnBrandInk()
    )
} else {
    NovaChipStateColors(
        container = MaterialTheme.colorScheme.surfaceContainer,
        content = MaterialTheme.colorScheme.onSurface
    )
}

/**
 * The single section-heading type style for all screens. Derived from the
 * theme's `titleMedium` so it tracks [MaterialTheme.typography], with warm ink
 * instead of near-black. Section titles are passed as written — this style
 * deliberately applies no forced uppercase, giving one casing rule across the
 * app: human-cased titles, never ALL CAPS.
 */
@Composable
fun novaSectionHeadingStyle(): TextStyle = MaterialTheme.typography.titleMedium.copy(
    fontWeight = FontWeight.SemiBold,
    color = novaSectionHeadingInk()
)

/**
 * Compact statistic tile used in the three-up metric row on Discover & Grab
 * and in the Downloads dashboard: a tinted icon + small label, a bold value,
 * and a quiet caption ("AVAILABLE", "ACTIVE TASKS", ...).
 */
@Composable
fun NovaMetricCard(label: String, value: String, caption: String, icon: ImageVector) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.padding(NovaSpacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = novaAccentText(),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.width(NovaSpacing.xs))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(NovaSpacing.sm))
            Text(
                text = value,
                // Numeric readout: tabular figures keep digits aligned.
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Pale peach pill for quality/status markers ("7 Day Saver", "4K UHD",
 * "TURBO", "Ready"). The surface is the existing primaryContainer token —
 * lime wash with deep-lime on-primaryContainer in light - so it follows the
 * theme and never hardcodes a new accent.
 */
/**
 * Compact non-interactive tag for a container/quality label ("MP4", "MP3",
 * "HLS"). A label, not a control: 20dp tall with a tight inset, so it sits
 * quietly beside the Library title/meta line. Neutral ink: a format tag is
 * metadata, not the screen accent.
 */
@Composable
fun NovaBadge(text: String) {
    Surface(
        shape = NovaChipBadgeStyle.shape,
        color = novaClayWell(),
        contentColor = novaTextSecondary(),
        modifier = Modifier.heightIn(min = NovaChipBadgeStyle.badgeMinHeight)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(NovaChipBadgeStyle.badgeContentPadding)
        )
    }
}

/**
 * Section title with a trailing text action ("Manage", "Pause All",
 * "Clear All", "Recent"). The action is a 48dp-tall TextButton so it keeps a
 * comfortable touch target while staying visually lightweight.
 */
@Composable
fun NovaSectionHeader(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(NovaSpacing.sm))
        TextButton(
            onClick = onAction,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(
                contentColor = novaAccentText()
            )
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
