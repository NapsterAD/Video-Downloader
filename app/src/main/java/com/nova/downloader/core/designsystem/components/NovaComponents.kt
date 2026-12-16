package com.nova.downloader.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaAccentText
import com.nova.downloader.core.designsystem.NovaAlert
import com.nova.downloader.core.designsystem.NovaAmber
import com.nova.downloader.core.designsystem.NovaAmberDark
import com.nova.downloader.core.designsystem.NovaOrange
import com.nova.downloader.core.designsystem.NovaOrangeDark
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaErrorInkLight
import com.nova.downloader.core.designsystem.NovaSuccess
import com.nova.downloader.core.designsystem.NovaWarningInk
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaAmber
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.WaitReason
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.engine.downloader.RetryBackoff

/** Consistent screen header used by secondary routes (settings, details, player). */
@Composable
fun NovaTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = NovaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.settings_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(NovaSpacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(content = actions)
    }
}

/** Primary call to action - fully rounded lime pill with on-accent ink. */
@Composable
fun NovaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    warmGlow: Boolean = false
) {
    val papaya = novaPapayaFill()
    val buttonModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .let { base ->
            if (warmGlow && enabled) {
                base.shadow(
                    elevation = 8.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = papaya.copy(alpha = 0.35f),
                    spotColor = papaya.copy(alpha = 0.35f)
                )
            } else {
                base
            }
        }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = buttonModifier,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = novaPapayaFill(),
            contentColor = novaPapayaInk(),
            disabledContainerColor = novaPapayaFill().copy(alpha = 0.45f),
            disabledContentColor = novaPapayaInk().copy(alpha = 0.72f)
        )
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(NovaSpacing.sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Quiet text action ("Cancel"), pill-shaped ripple with no container. */
@Composable
fun NovaGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .background(Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = NovaSpacing.lg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(NovaSpacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 48dp circular, icon-only floating download button (spec, no text). */
@Composable
fun NovaDownloadFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.size(56.dp),
        shape = CircleShape,
        containerColor = novaPapayaFill(),
        contentColor = novaPapayaInk()
    ) {
        Icon(
            imageVector = Icons.Rounded.FileDownload,
            contentDescription = stringResource(R.string.browser_fab_download),
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun NovaScreenTitle(title: String, subtitle: String? = null) {
    Column {
        Text(
            text = title,
            style = NovaSerifDisplay,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Pill filter chip: solid lime + on-accent ink when selected, quiet neutral
 * otherwise — no checkmark, animated colour transition.
 */
@Composable
fun NovaChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stateColors = novaChipStateColors(selected)
    val reduceMotion = LocalReduceMotion.current
    val background by animateColorAsState(
        targetValue = stateColors.container,
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "chipBackground"
    )
    val content by animateColorAsState(
        targetValue = stateColors.content,
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "chipContent"
    )
    Surface(
        onClick = onClick,
        shape = NovaChipBadgeStyle.shape,
        color = background,
        contentColor = content,
        modifier = modifier.heightIn(min = NovaChipBadgeStyle.minHeight)
    ) {
        Row(
            modifier = Modifier.padding(NovaChipBadgeStyle.contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (selected) {
                // Non-colour selected cue: check icon + semibold label.
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = if (selected) {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.labelLarge
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Tiny all-caps section label ("RECENT FILES", "FORMAT", "DOWNLOADS"). */
@Composable
fun NovaSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        // AA-safe accent ink: raw lime is only ~1.4:1 on the light canvas.
        color = if (accent) novaAccentText()
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

/** Pastel square thumbnail with a centered lime play glyph (media card). */
@Composable
fun NovaThumbnail(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    radius: Dp = 16.dp,
    icon: ImageVector = Icons.Rounded.PlayArrow,
    iconTint: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        shape = RoundedCornerShape(radius),
        color = tint,
        modifier = modifier.size(size)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(size / 3f)
            )
        }
    }
}

/** AA amber ink for paused-style labels (raw amber is only ~2:1 as text). */
private val NovaStatusAmberInk = NovaWarningInk

/**
 * Text-safe ink for a raw status tint. The raw tint is a FILL colour: lime on
 * the light canvas is ~1.4:1 and coral is ~2.6:1, so 11sp labels and glyphs
 * must use the darkened inks in light mode. After dark the lime/coral/amber
 * tints are already light-on-graphite and pass through unchanged.
 *
 * Keep using [NovaStatusColor] for dots and badge fills that carry on-accent
 * content; use this helper wherever the tint becomes text, an icon, or a thin
 * progress rail on a light surface (raw lime on the clay well is only ~1.1:1).
 */
@Composable
fun novaStatusInk(tint: Color): Color {
    if (LocalNovaDarkTheme.current) return tint
    return when (tint) {
        NovaAmber, NovaAmberDark -> NovaStatusAmberInk
        NovaOrange, NovaOrangeDark, NovaPapaya, NovaSuccess -> NovaAccentText
        NovaAlert -> NovaErrorInkLight
        else -> tint
    }
}

@Composable
fun NovaStatusPill(text: String, tint: Color) {
    Surface(
        shape = CircleShape,
        color = tint.copy(alpha = 0.12f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            // TEXT reads the darkened ink; the pale wash keeps the tint.
            color = novaStatusInk(tint),
            modifier = Modifier.padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.xs)
        )
    }
}

/**
 * The one status → colour mapping of the UI-revamp state language, shared by
 * download rows, status badges, the Downloads hero and the Home transfer
 * widget: DOWNLOADING/CONNECTING → lime primary, PAUSED → warning amber,
 * COMPLETED → success lime, FAILED/CANCELED → failure coral,
 * QUEUED/RETRY_WAIT → quiet neutral. These are FILL tints; pair them with
 * [novaStatusInk] for text and icons.
 */
@Composable
fun NovaStatusColor(status: DownloadStatus): Color = when (status) {
    DownloadStatus.DOWNLOADING, DownloadStatus.CONNECTING -> NovaPapaya
    DownloadStatus.PAUSED -> novaAmber()
    DownloadStatus.COMPLETED -> NovaSuccess
    DownloadStatus.FAILED, DownloadStatus.CANCELED -> NovaAlert
    DownloadStatus.QUEUED, DownloadStatus.RETRY_WAIT -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Short label for each transfer status, shared by every status badge. */
@Composable
fun NovaStatusLabel(status: DownloadStatus): String = stringResource(
    when (status) {
        DownloadStatus.QUEUED -> R.string.status_waiting
        DownloadStatus.CONNECTING -> R.string.status_connecting
        DownloadStatus.DOWNLOADING -> R.string.download_details_downloading
        DownloadStatus.PAUSED -> R.string.status_paused
        DownloadStatus.COMPLETED -> R.string.status_completed
        DownloadStatus.FAILED -> R.string.status_failed
        DownloadStatus.RETRY_WAIT -> R.string.status_retry_wait
        DownloadStatus.CANCELED -> R.string.status_canceled
    }
)

/**
 * Status label for a real task: when the scheduler supplied a reason a queued
 * transfer is not running, that reason replaces the generic wording, and a
 * retry backoff counts down from the task's own stored deadline.
 *
 * Only reasons the engine actually asserted are rendered — the UI never infers
 * "waiting for Wi-Fi" from a settings toggle alone.
 */
@Composable
fun NovaStatusLabel(task: DownloadTask): String {
    if (task.postProcessState == PostProcessState.SOURCE_READY &&
        task.status == DownloadStatus.DOWNLOADING
    ) {
        return stringResource(R.string.status_converting)
    }
    val backoffLabel = task.waitReason == WaitReason.RETRY_BACKOFF
    if (backoffLabel) {
        // The deadline is task.updatedAt + the engine's own backoff window; the
        // countdown is recomputed on every task emission, so it stays honest
        // without a ticking coroutine.
        val window = RetryBackoff.millisFor(task.retryCount)
        val remaining = (task.updatedAt + window) - System.currentTimeMillis()
        if (remaining > 0L) {
            return stringResource(
                R.string.status_retrying_in,
                NovaFormatters.shortCountdown(remaining)
            )
        }
        return stringResource(R.string.status_retry_wait)
    }
    if (task.waitReason == WaitReason.WIFI_REQUIRED && task.status == DownloadStatus.QUEUED) {
        return stringResource(R.string.status_waiting_for_wifi)
    }
    return NovaStatusLabel(task.status)
}

/**
 * Thin, confident progress bar (banking-card rigour): rounded caps, no gap,
 * animated toward the target fraction over a quiet container track.
 */
@Composable
fun NovaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val reduceMotion = LocalReduceMotion.current
    val animated by animateFloatAsState(
        targetValue = progress,
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Emphasis),
        label = "novaProgress"
    )
    LinearProgressIndicator(
        progress = { animated },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        // Non-interactive bars must not grow M3's stop-indicator dot; at 6dp
        // it reads as a draggable seek thumb.
        drawStopIndicator = {}
    )
}

/** Indeterminate counterpart to [NovaProgressBar] sharing its height and track contrast. */
@Composable
fun NovaIndeterminateProgressBar(
    modifier: Modifier = Modifier,
    color: Color = novaAccentText(),
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    LinearProgressIndicator(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round
    )
}
