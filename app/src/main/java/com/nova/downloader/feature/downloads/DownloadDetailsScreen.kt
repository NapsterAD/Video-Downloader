package com.nova.downloader.feature.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.FileSharing
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricLarge
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.novaShimmer
import com.nova.downloader.core.designsystem.components.NovaIndeterminateProgressBar
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.NovaProgressBar
import com.nova.downloader.core.designsystem.components.NovaStatusColor
import com.nova.downloader.core.designsystem.components.NovaStatusLabel
import com.nova.downloader.core.designsystem.components.NovaThumbnail
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.NovaMediaTrack
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.FailureKind
import com.nova.downloader.core.model.DownloadTask

/**
 * Download details / progress (Figma frame 09), Graphite + Lime restyle
 * (docs/NEO_LUXE_REST_SPEC.md): graphite canvas, a theme-aware ghost-border
 * media card, an inverted status card, lime action pills set in on-accent ink,
 * and a clean full-path ledger with a real copy affordance.
 *
 * Everything on screen is still the real task: status, bytes, speed, ETA,
 * container/quality, destination path and source are read from Room / the
 * shared speed tracker. The source stays display-sanitized — the engine's
 * real URL is never rendered as a raw internal host:port or query string.
 */
@Composable
fun DownloadDetailsScreen(
    taskId: String,
    onBack: () -> Unit,
    onPlay: (DownloadTask) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    // The task list is the Room truth: before its first emission this screen
    // cannot tell "missing" from "loading", so the note waits for real data.
    // The initial `emptyList()` placeholder is indistinguishable from a real
    // empty result, so the flag is driven by an effect on the flow's values
    // rather than a flow operator applied inside composition
    // (lint: FlowOperatorInvokedInComposition).
    var loaded by remember { mutableStateOf(false) }
    val tasksFlow = remember(viewModel) { viewModel.tasks }
    val tasks by tasksFlow.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(tasksFlow) {
        tasksFlow.collect { loaded = true }
    }
    val task = tasks.firstOrNull { it.id == taskId }
    val context = LocalContext.current
    val speeds = rememberTaskSpeeds(tasks)

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .verticalScroll(rememberScrollState())
    ) {
        NovaEditorialHeader(
            eyebrow = stringResource(R.string.download_details_title),
            title = task?.title ?: stringResource(R.string.download_details_title),
            onBack = onBack
        )
        Spacer(Modifier.height(NovaSpacing.sectionGap))
        Column(Modifier.padding(horizontal = NovaSpacing.screenMargin)) {
            if (!loaded) {
                DetailsLoadingSkeleton()
                return@Column
            }
            if (task == null) {
                NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.download_details_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = novaTextSecondary(),
                        modifier = Modifier.padding(NovaSpacing.modulePadding)
                    )
                }
                return@Column
            }
            val failureKind = FailureKind.from(task)
            val largeText = LocalDensity.current.fontScale > 1.5f

            val sourceName = safeSourceFilename(task.sourceUrl)

            // Media summary — theme-aware ghost pedestal with a clay-framed glyph.
            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(NovaSpacing.modulePadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NovaThumbnail(
                        tint = novaThumbContainer(task.id),
                        size = if (largeText) 56.dp else 72.dp,
                        radius = 16.dp,
                        iconTint = novaPapaya()
                    )
                    Spacer(Modifier.width(NovaSpacing.lg))
                    Column(Modifier.weight(1f)) {
                        NovaMicroCaptionText(
                            text = stringResource(R.string.neo_rest_details_media_caption)
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        val containerText = downloadTaskContainerLabel(task)
                        val qualityText = task.quality.takeIf { it.isNotBlank() }
                        val containerMeta = when {
                            containerText.isNotBlank() && qualityText != null ->
                                stringResource(R.string.download_meta_join, containerText, qualityText)
                            containerText.isNotBlank() -> containerText
                            else -> qualityText.orEmpty()
                        }
                        Text(
                            text = containerMeta,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = novaPrimaryInk(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        // An unknown total is no "0 B": the byte count joins
                        // the source only when the size is real.
                        val sourceLabel = if (sourceName != null) {
                            stringResource(R.string.p1_downloads_source_file, sourceName)
                        } else {
                            stringResource(R.string.p1_downloads_source_remote)
                        }
                        val sizeAndSource = if (task.totalBytes > 0L) {
                            stringResource(
                                R.string.download_meta_join,
                                NovaFormatters.bytes(task.totalBytes),
                                sourceLabel
                            )
                        } else sourceLabel
                        Text(
                            text = sizeAndSource,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = novaTextSecondary(),
                            // 200%: the source filename is long; four lines
                            // keep the real ".mp4" instead of "mp…".
                            maxLines = if (largeText) 4 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(NovaSpacing.md))

            if (task.status == DownloadStatus.FAILED && !task.error.isNullOrBlank()) {
                NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(NovaSpacing.modulePadding)) {
                        NovaMicroCaptionText(
                            text = "${failureKindLabel(failureKind)} · " +
                                stringResource(R.string.download_failed_details)
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = task.error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                    }
                }
                Spacer(Modifier.height(NovaSpacing.md))
            }

            // Obsidian status card — the one inverted focal module on the page.
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = novaObsidian(),
                border = BorderStroke(1.dp, novaGhostBorderColor()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(NovaSpacing.modulePadding)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor(task.status))
                        )
                        Spacer(Modifier.width(NovaSpacing.sm))
                        NovaMicroCaptionText(
                            text = stringResource(R.string.neo_rest_details_status_caption),
                            color = novaOnObsidian().copy(alpha = 0.72f)
                        )
                    }
                    Spacer(Modifier.height(NovaSpacing.sm))
                    Text(
                        text = statusLabel(task),
                        style = MaterialTheme.typography.headlineSmall,
                        color = novaOnObsidian()
                    )
                    if (task.status != DownloadStatus.COMPLETED &&
                        task.status != DownloadStatus.CANCELED &&
                        task.status != DownloadStatus.QUEUED &&
                        // Unknown totals have no honest percent to show.
                        task.totalBytes > 0L
                    ) {
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(
                                R.string.progress_percent,
                                (task.progress * 100).toInt()
                            ),
                            style = NovaStatMetricLarge.copy(fontFeatureSettings = "tnum"),
                            // This card stays obsidian in both themes, so use the
                            // theme-stable lime rather than the light-mode ink.
                            color = NovaPapaya
                        )
                    }
                    if (task.status != DownloadStatus.QUEUED) {
                        Spacer(Modifier.height(NovaSpacing.sm))
                        if (task.totalBytes > 0L) {
                            NovaProgressBar(
                                progress = task.progress,
                                color = NovaPapaya,
                                trackColor = NovaMediaTrack
                            )
                        } else if (task.isActive) {
                            NovaIndeterminateProgressBar(
                                color = NovaPapaya,
                                trackColor = NovaMediaTrack
                            )
                        }
                        Spacer(Modifier.height(NovaSpacing.sm))
                        val progressCopy = if (task.totalBytes > 0L) {
                            stringResource(
                                R.string.download_details_progress_of,
                                NovaFormatters.bytes(task.downloadedBytes),
                                NovaFormatters.bytes(task.totalBytes)
                            )
                        } else {
                            NovaFormatters.bytes(task.downloadedBytes)
                        }
                        Text(
                            text = progressCopy,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = novaOnObsidian().copy(alpha = 0.82f)
                        )
                    }
                    if (task.status == DownloadStatus.DOWNLOADING ||
                        task.status == DownloadStatus.CONNECTING
                    ) {
                        Spacer(Modifier.height(NovaSpacing.md))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val speed = speeds[task.id] ?: 0f
                            Text(
                                text = if (speed > 0f) {
                                    stringResource(
                                        R.string.download_details_speed,
                                        NovaFormatters.bytes(speed.toLong())
                                    )
                                } else "",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = novaOnObsidian(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (speed > 1024f && task.totalBytes > 0L) {
                                val seconds = ((task.totalBytes - task.downloadedBytes) / speed)
                                    .toLong().coerceAtLeast(0L)
                                Text(
                                    text = stringResource(
                                        R.string.download_details_remaining,
                                        NovaFormatters.remainingTime(seconds, context)
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = novaOnObsidian().copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(NovaSpacing.lg))
            // Lime primary / quiet clay ghosts — every action and its
            // real callback is preserved from the original details screen.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
            ) {
                when (task.status) {
                    DownloadStatus.COMPLETED, DownloadStatus.CANCELED -> {
                        if (task.status == DownloadStatus.COMPLETED) {
                            // A finished file is played/opened, not "resumed" —
                            // Resume stays exclusive to PAUSED (below).
                            DetailsActionPill(
                                text = stringResource(R.string.action_play),
                                icon = Icons.Rounded.PlayArrow,
                                primary = true,
                                onClick = { onPlay(task) }
                            )
                            DetailsActionPill(
                                text = stringResource(R.string.notif_action_share),
                                icon = Icons.Rounded.Share,
                                primary = false,
                                onClick = {
                                    FileSharing.shareIntent(
                                        context, task.destinationPath, task.mimeType
                                    )?.let {
                                        runCatching {
                                            context.startActivity(
                                                it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                        DetailsActionPill(
                            text = stringResource(R.string.action_remove),
                            icon = Icons.Rounded.Close,
                            primary = false,
                            onClick = { viewModel.remove(task.id); onBack() },
                            destructive = true
                        )
                    }
                    DownloadStatus.FAILED -> {
                        // The primary action follows the failure kind:
                        // - storage: free space (retry cannot succeed while full)
                        // - junk: remove the non-media response
                        // - everything else: re-resolve the (often expired) link
                        when (failureKind) {
                            FailureKind.STORAGE -> DetailsActionPill(
                                text = stringResource(R.string.action_free_space),
                                icon = Icons.Rounded.Storage,
                                primary = true,
                                onClick = { openStorageSettings(context) }
                            )
                            FailureKind.JUNK -> DetailsActionPill(
                                text = stringResource(R.string.action_remove),
                                icon = Icons.Rounded.DeleteOutline,
                                primary = true,
                                onClick = { viewModel.remove(task.id); onBack() },
                                destructive = true
                            )
                            else -> DetailsActionPill(
                                text = stringResource(R.string.action_refresh_link),
                                icon = Icons.Rounded.Refresh,
                                primary = true,
                                onClick = { viewModel.refreshLink(task.id) }
                            )
                        }
                        if (failureKind.retryable) {
                            DetailsActionPill(
                                text = stringResource(R.string.action_retry),
                                icon = Icons.Rounded.Replay,
                                primary = false,
                                onClick = { viewModel.retry(task.id) }
                            )
                        }
                        DetailsActionPill(
                            text = stringResource(R.string.action_cancel),
                            icon = Icons.Rounded.Close,
                            primary = false,
                            onClick = { viewModel.cancel(task.id); onBack() }
                        )
                    }
                    DownloadStatus.QUEUED -> {
                        DetailsActionPill(
                            text = stringResource(R.string.action_start_now),
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = { viewModel.resume(task.id) }
                        )
                        DetailsActionPill(
                            text = stringResource(R.string.action_cancel),
                            icon = Icons.Rounded.Close,
                            primary = false,
                            onClick = { viewModel.cancel(task.id); onBack() }
                        )
                    }
                    DownloadStatus.PAUSED -> {
                        DetailsActionPill(
                            text = stringResource(R.string.action_resume),
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = { viewModel.resume(task.id) }
                        )
                        DetailsActionPill(
                            text = stringResource(R.string.action_cancel),
                            icon = Icons.Rounded.Close,
                            primary = false,
                            onClick = { viewModel.cancel(task.id); onBack() }
                        )
                    }
                    else -> {
                        DetailsActionPill(
                            text = stringResource(R.string.action_pause),
                            icon = Icons.Rounded.Pause,
                            primary = true,
                            onClick = { viewModel.pause(task.id) }
                        )
                        DetailsActionPill(
                            text = stringResource(R.string.action_cancel),
                            icon = Icons.Rounded.Close,
                            primary = false,
                            onClick = { viewModel.cancel(task.id); onBack() }
                        )
                    }
                }
            }

            Spacer(Modifier.height(NovaSpacing.sectionGap))
            NovaMicroCaptionText(text = stringResource(R.string.download_details_location))
            Spacer(Modifier.height(NovaSpacing.sm))
            // Full local path, never ellipsized — it wraps inside the card so
            // the whole destination stays readable, with a 48dp copy target.
            NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(NovaSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = task.destinationPath,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = novaPrimaryInk(),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(NovaSpacing.sm))
                    IconButton(
                        onClick = { copyPath(context, task.destinationPath) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(novaClayWell())
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(
                                R.string.neo_rest_details_copy_path
                            ),
                            tint = novaAccentText(),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(NovaSpacing.lg))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = novaClayWell(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        if (task.status == DownloadStatus.COMPLETED)
                            R.string.download_details_saved_note
                        else R.string.download_details_background_note
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    modifier = Modifier.padding(NovaSpacing.md)
                )
            }
            Spacer(Modifier.height(NovaSpacing.bottomBarClearance))
        }
    }
}

/**
 * Skeleton blocks for the initial Room emission on Download details.
 */
@Composable
private fun DetailsLoadingSkeleton() {
    Column(
        Modifier
            .fillMaxWidth()
            .novaShimmer(),
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(MaterialTheme.shapes.large)
                .background(novaClayWell())
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(MaterialTheme.shapes.large)
                .background(novaClayWell())
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(MaterialTheme.shapes.large)
                .background(novaClayWell())
        )
    }
}

/** Lime primary pill (#11140A ink) or quiet clay ghost - 48dp touch target. */
@Composable
private fun DetailsActionPill(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = when {
            destructive -> MaterialTheme.colorScheme.errorContainer
            primary -> novaPapayaFill()
            else -> novaClayWell()
        },
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            Modifier.padding(horizontal = NovaSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    destructive -> MaterialTheme.colorScheme.onErrorContainer
                    primary -> novaPapayaInk()
                    else -> novaAccentText()
                },
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(NovaSpacing.xs))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = when {
                    destructive -> MaterialTheme.colorScheme.onErrorContainer
                    primary -> novaPapayaInk()
                    else -> novaPrimaryInk()
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

/** Copies the REAL full destination path — nothing is shortened or masked. */
private fun copyPath(context: Context, path: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return
    runCatching {
        manager.setPrimaryClip(ClipData.newPlainText("NOVA download path", path))
        Toast.makeText(context, R.string.neo_rest_details_path_copied, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun statusLabel(task: DownloadTask): String = NovaStatusLabel(task)

@Composable
private fun statusColor(status: DownloadStatus) = NovaStatusColor(status)

/**
 * Display-only sanitizer for the source URL. The real URL is untouched in
 * Room for the engine; this never surfaces an internal host:port, query
 * string or token. Only a filename-looking path segment is shown, with a
 * neutral "remote source" label when there is nothing safe to show.
 */
private fun safeSourceFilename(sourceUrl: String): String? {
    val withoutQuery = sourceUrl.substringBefore('?').substringBefore('#')
    val candidate = withoutQuery.substringAfterLast('/', "")
    if (candidate.isBlank() || candidate.contains(':')) return null
    val dot = candidate.lastIndexOf('.')
    if (dot <= 0 || dot == candidate.length - 1) return null
    val stem = candidate.substring(0, dot)
    // Reject IP-like stems (e.g. 10.0.2.2) so no bare host leaks either.
    if (stem.all { it.isDigit() || it == '.' } && stem.count { it == '.' } >= 2) {
        return null
    }
    return candidate
}
