package com.nova.downloader.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.NovaCardShape
import com.nova.downloader.core.designsystem.NovaMicroCaption
import com.nova.downloader.core.designsystem.NovaNightInk
import com.nova.downloader.core.designsystem.NovaObsidian
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaWarmShadowSoft
import com.nova.downloader.core.designsystem.NovaWarmShadowTight
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaErrorInk
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary

/**
 * Neo-Luxe Editorial surface helpers (docs/NEO_LUXE_REVAMP_SPEC.md):
 * the ghost-border card pedestal and the micro-caption label. Additive —
 * every existing component keeps its signature and behaviour.
 */

/**
 * The one Neo-Luxe card surface: a white pedestal ([novaCardPedestal]) with a
 * 1dp ghost hairline ([novaGhostBorderColor]) and the kit's soft warm
 * two-step shadow (tight 4dp contact step + wide 16dp ambient step, warm
 * `rgba(60,40,20)` tints via [NovaWarmShadowTight]/[NovaWarmShadowSoft]).
 * Default radius is the kit's 20dp standard card; pass 24dp for hero
 * containers. In dark mode the same recipe reads the warm dark card with the
 * white-10% hairline, so the existing dark scheme keeps working.
 *
 * Content is clipped to [shape]; pass [onClick] to get a bounded ripple
 * inside the card instead of wiring your own clickable.
 */
@Composable
fun NovaGhostCard(
    modifier: Modifier = Modifier,
    shape: Shape = NovaCardShape,
    containerColor: Color = novaCardPedestal(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val borderColor = novaGhostBorderColor()
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                // Soft warm DOUBLE shadow: both steps unclipped so each stays
                // visible outside the pedestal; content clip comes below.
                .shadow(
                    elevation = 4.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = NovaWarmShadowTight,
                    spotColor = NovaWarmShadowTight
                )
                .shadow(
                    elevation = 16.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = NovaWarmShadowSoft,
                    spotColor = NovaWarmShadowSoft
                )
                .clip(shape)
                .background(containerColor, shape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .border(1.dp, borderColor, shape)
        ) {
            content()
        }
    }
}

/**
 * Micro-caption label (kit `micro-caption`): 10sp / 600 / UPPERCASE / 0.06em
 * tracking in the quiet secondary ink (AA at 10sp — the tertiary grey is
 * decorative-only 2.9:1, and real labels consume this helper). Compose has no
 * text-transform, so the label is uppercased here — pass strings in sentence
 * case.
 */
@Composable
fun NovaMicroCaptionText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = novaTextSecondary()
) {
    Text(
        text = text.uppercase(),
        style = NovaMicroCaption,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Shared Neo-Luxe primary text ink on bone/pedestal surfaces. */
@Composable
fun novaPrimaryInk(): Color =
    if (LocalNovaDarkTheme.current) NovaNightInk else NovaObsidian

/** Unified [Switch] styling shared by Settings, Notification, and Browser settings. */
@Composable
fun novaSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = novaPapayaInk(),
    checkedTrackColor = novaPapayaFill(),
    checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = novaTextSecondary(),
    uncheckedTrackColor = novaClayWell(),
    uncheckedBorderColor = novaGhostBorderColor()
)

/** Unified AA-safe colors for [androidx.compose.material3.TextButton] inside warm dialogs. */
@Composable
fun novaDialogButtonColors(destructive: Boolean = false): ButtonColors =
    ButtonDefaults.textButtonColors(
        contentColor = if (destructive) novaErrorInk() else novaAccentText()
    )

/**
 * Shared warm Neo-Luxe dialog shell matching [NovaGhostCard] / [novaCardPedestal]
 * instead of M3's default cool slate `surfaceContainerHigh`.
 */
@Composable
fun NovaAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable (() -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        containerColor = novaCardPedestal(),
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = novaTextSecondary(),
        shape = MaterialTheme.shapes.extraLarge,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton
    )
}

/**
 * Shared editorial header for drill-down / secondary screens: top 48dp Back
 * icon (aligned flush to [NovaSpacing.screenMargin]) + optional trailing actions,
 * then an optional eyebrow caption, display heading (`maxLines = 2`), and
 * optional subtitle. Leaves consistent breathing room below.
 */
@Composable
fun NovaEditorialHeader(
    eyebrow: String?,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable (RowScope.() -> Unit)? = null
) {
    val ink = novaPrimaryInk()
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .offset(x = -NovaSpacing.md)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = ink
                )
            }
            Spacer(Modifier.weight(1f))
            if (actions != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset(x = NovaSpacing.md),
                    content = actions
                )
            }
        }
        Spacer(Modifier.height(NovaSpacing.xs))
        if (eyebrow != null) {
            NovaMicroCaptionText(
                text = eyebrow,
                color = novaAccentText()
            )
            Spacer(Modifier.height(NovaSpacing.xs))
        }
        Text(
            text = title,
            style = NovaSerifDisplay,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = novaTextSecondary()
            )
        }
    }
}
