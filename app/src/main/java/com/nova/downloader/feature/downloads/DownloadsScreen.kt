package com.nova.downloader.feature.downloads

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.DownloadStoragePaths
import com.nova.downloader.core.common.FileSharing
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.common.deviceStorageInfo
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricSmall
import com.nova.downloader.core.designsystem.NovaSuccess
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaAnimatedPercent
import com.nova.downloader.core.designsystem.components.NovaBadge
import com.nova.downloader.core.designsystem.components.NovaEmptyArtKind
import com.nova.downloader.core.designsystem.components.NovaEmptyNote
import com.nova.downloader.core.designsystem.components.NovaEmptyState
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaIndeterminateProgressBar
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.NovaPrimaryButton
import com.nova.downloader.core.designsystem.components.NovaProgressBar
import com.nova.downloader.core.designsystem.components.NovaScreenTitle
import com.nova.downloader.core.designsystem.components.NovaStatusColor
import com.nova.downloader.core.designsystem.components.NovaStatusLabel
import com.nova.downloader.core.designsystem.components.novaStatusInk
import com.nova.downloader.core.designsystem.components.NovaThumbnail
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPressScale
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.novaShimmer
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.core.model.DownloadFilter
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.FailureKind
import com.nova.downloader.core.model.WaitReason
import kotlinx.coroutines.flow.first
import java.util.Locale

internal fun downloadTaskContainerLabel(task: DownloadTask): String {
    val publishedExtension = task.destinationPath
        .substringAfterLast('.', "")
        .takeIf { it.length in 2..5 }
    if (task.status == DownloadStatus.COMPLETED && publishedExtension != null) {
        return publishedExtension.uppercase(Locale.ROOT)
    }
    task.adaptiveStreamKind?.let { return it.name }
    if (task.mimeType.contains("mp2t", ignoreCase = true)) return "HLS"
    return task.format.ifBlank { "FILE" }.uppercase(Locale.ROOT)
}

@Composable
private fun downloadsScrim(): Color = novaPrimaryInk().copy(alpha = 0.08f)

private val downloadsListBottomInset = NovaSpacing.bottomBarClearance

/**
 * Downloads dashboard, Graphite + Lime restyle (spec:
 * docs/NEO_LUXE_REVAMP_SPEC.md; mockup: nova_downloads_manager). Graphite
 * canvas, graphite module cards with ghost borders, pill filter chips with
 * inline counts, a compact three-metric stat strip, a hairline ledger for
 * completed rows and lime actions set in on-accent ink. Every number still
 * comes from Room / SettingsDataStore / StatFs / the shared speed tracker —
 * there is no demo state here.
 */
@Composable
fun DownloadsScreen(
    onOpenDetails: (String) -> Unit = {},
    /** One-tap playback for a completed file (the host routes to the player). */
    onPlay: (DownloadTask) -> Unit = {},
    /** Wi-Fi policy now lives in Settings → Downloads; the status chip links there. */
    onOpenSettings: () -> Unit = {},
    /** Empty state: the browser is where the first download starts. */
    onBrowse: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = hiltViewModel()
) {
    val tasksFlow = remember(viewModel) { viewModel.tasks }
    val tasks by tasksFlow.collectAsStateWithLifecycle(emptyList())
    // The initial `emptyList()` is indistinguishable from a real empty queue,
    // so the zero state waits for the first Room emission instead of flashing
    // over it (same contract as Library and Download details).
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(tasksFlow) {
        tasksFlow.first()
        loaded = true
    }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val storedBytes by viewModel.storedBytes.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // The shared ViewModel owns now-playing, so a completed row hands its task
    // over there and the host navigates — the row itself knows nothing about
    // navigation.
    val onPlayTask: (DownloadTask) -> Unit = onPlay

    LaunchedEffect(Unit) { viewModel.start() }

    val speeds = rememberTaskSpeeds(tasks)
    // tasks ticks with every DB progress emission, so the five bucket lists are
    // derived once per tasks value instead of on every recomposition.
    val activeTasks = remember(tasks) { tasks.filter { isActiveBucket(it) } }
    val runningTasks = remember(tasks) {
        tasks.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.CONNECTING
        }
    }
    val completedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadStatus.COMPLETED }
            .sortedByDescending { it.updatedAt }
    }
    val queuedTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.QUEUED } }
    val failedTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.FAILED } }
    val pausedTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.PAUSED } }
    val storage = remember(storedBytes) { deviceStorageInfo(storedBytes) }

    // ALL is the honest ViewModel default (a fresh grab must never be hidden);
    // the dashboard surfaces it as the Active tab until the user picks another.
    val selectedTab = when (filter) {
        DownloadFilter.COMPLETED -> DownloadFilter.COMPLETED
        DownloadFilter.QUEUED -> DownloadFilter.QUEUED
        else -> DownloadFilter.ACTIVE
    }

    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    var clearAll by remember { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.md)
    ) {
        NovaScreenTitle(
            title = stringResource(R.string.downloads_title)
        )
        Spacer(Modifier.height(NovaSpacing.sm))
        if (!loaded) {
            DownloadsLoadingSkeleton(Modifier.weight(1f))
            return@Column
        }
        if (tasks.isEmpty()) {
            NovaEmptyState(
                icon = Icons.Rounded.Download,
                title = stringResource(R.string.downloads_empty_title),
                subtitle = stringResource(R.string.downloads_empty_subtitle),
                art = NovaEmptyArtKind.Downloads,
                modifier = Modifier.weight(1f),
                action = {
                    NovaPrimaryButton(
                        text = stringResource(R.string.downloads_empty_action),
                        onClick = onBrowse
                    )
                }
            )
            return@Column
        }
        // Compact, real-data state line: free space, live transfers and bytes
        // NOVA owns. The old KDoc promised this strip but the screen never had it.
        DownloadsStatStrip(
            freeBytes = storage.free,
            activeCount = activeTasks.size,
            storedBytes = storedBytes
        )
        if (wifiOnly) {
            Spacer(Modifier.height(NovaSpacing.xs))
            WiFiStatusChip(onClick = onOpenSettings)
        }
        Spacer(Modifier.height(NovaSpacing.md))
        CountTabs(
            activeCount = activeTasks.size,
            completedCount = completedTasks.size,
            queuedCount = queuedTasks.size,
            selected = selectedTab,
            onSelect = { viewModel.setFilter(it) }
        )
        Spacer(Modifier.height(NovaSpacing.md))

        var inspectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
        val visibleForInspect = remember(selectedTab, activeTasks, failedTasks, completedTasks, queuedTasks) {
            when (selectedTab) {
                DownloadFilter.COMPLETED -> completedTasks
                DownloadFilter.QUEUED -> queuedTasks
                else -> activeTasks + failedTasks + completedTasks.take(3)
            }
        }
        val inspectedTask = visibleForInspect.firstOrNull { it.id == inspectedTaskId }
            ?: visibleForInspect.firstOrNull()

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widePane = maxWidth >= 840.dp
            val openTaskRow: (DownloadTask) -> Unit = { task ->
                if (widePane) {
                    inspectedTaskId = task.id
                } else {
                    onOpenDetails(task.id)
                }
            }
            @Composable
            fun renderList(listModifier: Modifier) {
                LazyColumn(
                    modifier = listModifier,
                    contentPadding = PaddingValues(bottom = downloadsListBottomInset),
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)
                ) {
                    when (selectedTab) {
                        DownloadFilter.COMPLETED -> {
                            item {
                                SectionHeader(
                                    title = stringResource(R.string.downloads_recently_completed),
                                    count = null,
                                    actionLabel = stringResource(R.string.downloads_clear_all),
                                    onAction = { clearAll = true }
                                )
                            }
                            if (completedTasks.isEmpty()) {
                                item {
                                    EmptyNote(
                                        message = stringResource(R.string.downloads_empty_completed_subtitle),
                                        kind = NovaEmptyArtKind.Library
                                    )
                                }
                            } else {
                                item(key = "done-ledger") {
                                    CompletedLedger(
                                        tasks = completedTasks,
                                        onPlay = onPlayTask,
                                        onOpen = openTaskRow,
                                        onShare = { task ->
                                            FileSharing.shareIntent(
                                                context, task.destinationPath, task.mimeType
                                            )?.let(context::startActivity)
                                        },
                                        onRemove = { task -> pending = task.id to "remove" }
                                    )
                                }
                            }
                        }

                        DownloadFilter.QUEUED -> {
                            item {
                                SectionHeader(
                                    title = stringResource(R.string.downloads_queued_now),
                                    count = queuedTasks.size,
                                    actionLabel = null,
                                    onAction = {}
                                )
                            }
                            if (queuedTasks.isEmpty()) {
                                item { EmptyNote(stringResource(R.string.downloads_empty_queued_subtitle)) }
                            } else {
                                items(queuedTasks, key = { "queue-${it.id}" }) { task ->
                                    TransferCard(
                                        task = task,
                                        speed = 0f,
                                        onOpen = { openTaskRow(task) },
                                        onPrimary = { viewModel.resume(task.id) },
                                        onCancel = { pending = task.id to "cancel" }
                                    )
                                }
                            }
                        }

                        else -> {
                            // Batch groups first: a multi-stream grab is one decision
                            // with one aggregate progress line, not N unrelated rows.
                            if (batches.isNotEmpty()) {
                                item {
                                    SectionHeader(
                                        title = stringResource(R.string.downloads_batches),
                                        count = batches.size,
                                        actionLabel = null,
                                        onAction = {}
                                    )
                                }
                                items(batches, key = { "batch-${it.pageUrl}" }) { batch ->
                                    BatchCard(
                                        batch = batch,
                                        onRetryFailed = { viewModel.retryFailed(batch) }
                                    )
                                }
                            }
                            if (activeTasks.isNotEmpty()) {
                                item {
                                    SectionHeader(
                                        title = stringResource(R.string.downloads_downloading_now),
                                        count = activeTasks.size,
                                        // Pause-all when something runs; Resume-all when the
                                        // queue is paused. A dead "Pause all" over zero
                                        // transfers is never rendered.
                                        actionLabel = when {
                                            runningTasks.isNotEmpty() ->
                                                stringResource(R.string.downloads_pause_all)
                                            pausedTasks.isNotEmpty() ->
                                                stringResource(R.string.downloads_resume_all)
                                            else -> null
                                        },
                                        onAction = {
                                            if (runningTasks.isNotEmpty()) {
                                                runningTasks.forEach { viewModel.pause(it.id) }
                                            } else {
                                                pausedTasks.forEach { viewModel.resume(it.id) }
                                            }
                                        }
                                    )
                                }
                            }
                            if (failedTasks.isNotEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.downloads_needs_attention),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = novaStatusInk(NovaStatusColor(DownloadStatus.FAILED))
                                    )
                                }
                                items(failedTasks, key = { "failed-${it.id}" }) { task ->
                                    FailedTaskCard(
                                        task = task,
                                        kind = FailureKind.from(task),
                                        onOpen = { openTaskRow(task) },
                                        onRetry = { viewModel.retry(task.id) },
                                        onRemove = { pending = task.id to "remove" },
                                        onFreeSpace = { openStorageSettings(context) }
                                    )
                                }
                            }
                            if (activeTasks.isNotEmpty()) {
                                items(activeTasks, key = { "active-${it.id}" }) { task ->
                                    TransferCard(
                                        task = task,
                                        speed = speeds[task.id] ?: 0f,
                                        onOpen = { openTaskRow(task) },
                                        onPrimary = {
                                            if (task.isActive) viewModel.pause(task.id)
                                            else viewModel.resume(task.id)
                                        },
                                        onCancel = { pending = task.id to "cancel" }
                                    )
                                }
                            }
                        }
                    }

                    if (selectedTab != DownloadFilter.COMPLETED) {
                        item {
                            SectionHeader(
                                title = stringResource(R.string.downloads_recently_completed),
                                count = null,
                                actionLabel = stringResource(R.string.downloads_clear_all),
                                onAction = { clearAll = true }
                            )
                        }
                        if (completedTasks.isEmpty()) {
                            item {
                                EmptyNote(
                                    message = stringResource(R.string.downloads_empty_completed_subtitle),
                                    kind = NovaEmptyArtKind.Library
                                )
                            }
                        } else {
                            item(key = "recent-ledger") {
                                CompletedLedger(
                                    tasks = completedTasks.take(3),
                                    onPlay = onPlayTask,
                                    onOpen = openTaskRow,
                                    onShare = { task ->
                                        FileSharing.shareIntent(
                                            context, task.destinationPath, task.mimeType
                                        )?.let(context::startActivity)
                                    },
                                    onRemove = { task -> pending = task.id to "remove" }
                                )
                            }
                        }
                    }
                }
            }

            if (widePane) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.lg)
                ) {
                    renderList(Modifier.weight(1.1f).fillMaxHeight())
                    DownloadsSplitInspectorPane(
                        task = inspectedTask,
                        speed = inspectedTask?.let { speeds[it.id] ?: 0f } ?: 0f,
                        onOpenFullDetails = { onOpenDetails(it.id) },
                        onPlay = onPlayTask,
                        onShare = { task ->
                            FileSharing.shareIntent(context, task.destinationPath, task.mimeType)
                                ?.let(context::startActivity)
                        },
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                            .padding(bottom = downloadsListBottomInset)
                    )
                }
            } else {
                renderList(Modifier.fillMaxSize())
            }
        }
    }

    // Destructive actions keep their confirmation dialogs, screen-level so
    // they survive list recomposition / scroll.
    val pendingTask = tasks.firstOrNull { it.id == pending?.first }
    when (pending?.second) {
        "cancel" -> if (pendingTask != null) {
            NovaAlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(stringResource(R.string.downloads_cancel_title)) },
                text = { Text(stringResource(R.string.downloads_cancel_text)) },
                confirmButton = {
                    TextButton(
                        colors = novaDialogButtonColors(destructive = true),
                        onClick = {
                            viewModel.cancel(pendingTask.id)
                            pending = null
                        }
                    ) { Text(stringResource(R.string.action_cancel)) }
                },
                dismissButton = {
                    TextButton(
                        colors = novaDialogButtonColors(),
                        onClick = { pending = null }
                    ) {
                        Text(stringResource(R.string.action_keep))
                    }
                }
            )
        }

        "remove" -> if (pendingTask != null) {
            NovaAlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(stringResource(R.string.downloads_remove_title)) },
                text = { Text(stringResource(R.string.downloads_remove_text)) },
                confirmButton = {
                    TextButton(
                        colors = novaDialogButtonColors(destructive = true),
                        onClick = {
                            viewModel.remove(pendingTask.id)
                            pending = null
                        }
                    ) { Text(stringResource(R.string.action_remove)) }
                },
                dismissButton = {
                    TextButton(
                        colors = novaDialogButtonColors(),
                        onClick = { pending = null }
                    ) {
                        Text(stringResource(R.string.action_keep))
                    }
                }
            )
        }
    }
    if (clearAll) {
        NovaAlertDialog(
            onDismissRequest = { clearAll = false },
            title = { Text(stringResource(R.string.downloads_clear_all_title)) },
            text = { Text(stringResource(R.string.downloads_clear_all_text)) },
            confirmButton = {
                TextButton(
                    colors = novaDialogButtonColors(destructive = true),
                    onClick = {
                        viewModel.clearFinished()
                        clearAll = false
                    }
                ) { Text(stringResource(R.string.action_clear)) }
            },
            dismissButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = { clearAll = false }
                ) {
                    Text(stringResource(R.string.action_keep))
                }
            }
        )
    }
}

@Composable
private fun WiFiStatusChip(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = novaClayWell(),
        contentColor = novaTextSecondary(),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Wifi,
                contentDescription = null,
                tint = novaAccentText(),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.settings_wifi_only),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // The chip is a route to Settings → Downloads, not a static status
            // readout. The chevron is the affordance that says so.
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Compact three-metric dashboard strip: free space on the shared volume,
 * live transfer count and bytes NOVA owns. These are utility numbers, not an
 * obsidian hero; the value is the real StatFs/Room state they expose.
 */
@Composable
private fun DownloadsStatStrip(
    freeBytes: Long,
    activeCount: Int,
    storedBytes: Long
) {
    // Three 15sp metrics fit a phone row at the default scale. At 200% they
    // would ellipsize a byte figure, so the strip stacks into label/value
    // lines that keep every digit readable.
    val largeText = LocalDensity.current.fontScale > 1.5f
    NovaGhostCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("downloads-stat-strip")
    ) {
        if (largeText) {
            Column(
                modifier = Modifier.padding(NovaSpacing.modulePadding),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
            ) {
                StatLine(
                    label = stringResource(R.string.design_metric_available),
                    value = NovaFormatters.bytes(freeBytes)
                )
                StatLine(
                    label = stringResource(R.string.design_metric_active_tasks),
                    value = activeCount.toString()
                )
                StatLine(
                    label = stringResource(R.string.downloads_hero_stored),
                    value = NovaFormatters.bytes(storedBytes)
                )
            }
        } else {
            Row(
                modifier = Modifier.padding(NovaSpacing.modulePadding),
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.md)
            ) {
                StatMetric(
                    label = stringResource(R.string.design_metric_available),
                    value = NovaFormatters.bytes(freeBytes),
                    modifier = Modifier.weight(1f)
                )
                StatMetric(
                    label = stringResource(R.string.design_metric_active_tasks),
                    value = activeCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatMetric(
                    label = stringResource(R.string.downloads_hero_stored),
                    value = NovaFormatters.bytes(storedBytes),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        NovaMicroCaptionText(text = label)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = NovaStatMetricSmall,
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NovaMicroCaptionText(text = label, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(NovaSpacing.sm))
        Text(
            text = value,
            style = NovaStatMetricSmall,
            color = novaPrimaryInk(),
            maxLines = 1
        )
    }
}

/**
 * Active / Queued / Done pill chips riding inline counts — all three
 * counts are real. The segments sit in one recessed clay field; the selected
 * pill takes the lime fill with on-accent ink (white-on-lime is unreadable).
 */
@Composable
private fun CountTabs(
    activeCount: Int,
    completedCount: Int,
    queuedCount: Int,
    selected: DownloadFilter,
    onSelect: (DownloadFilter) -> Unit
) {
    // At 200% font three equal-width chips cannot hold a word: "Active"
    // broke as "Activ/e". A stacked, full-width list keeps whole words and
    // every count reachable; the normal scale keeps the compact segmented row.
    val stacked = LocalDensity.current.fontScale > 1.5f
    // Segment tick only when the selection actually changes; re-tapping the
    // active filter should not buzz.
    val haptic = LocalHapticFeedback.current
    val select: (DownloadFilter) -> Unit = { filter ->
        if (filter != selected) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(filter)
        }
    }
    Surface(
        shape = if (stacked) RoundedCornerShape(24.dp) else CircleShape,
        color = novaClayWell(),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (stacked) {
            Column(
                Modifier.padding(NovaSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
            ) {
                CountTab(
                    label = stringResource(R.string.filter_active),
                    count = activeCount,
                    selected = selected == DownloadFilter.ACTIVE,
                    onClick = { select(DownloadFilter.ACTIVE) },
                    modifier = Modifier.fillMaxWidth()
                )
                CountTab(
                    label = stringResource(R.string.filter_queued),
                    count = queuedCount,
                    selected = selected == DownloadFilter.QUEUED,
                    onClick = { select(DownloadFilter.QUEUED) },
                    modifier = Modifier.fillMaxWidth()
                )
                CountTab(
                    label = stringResource(R.string.filter_completed),
                    count = completedCount,
                    selected = selected == DownloadFilter.COMPLETED,
                    onClick = { select(DownloadFilter.COMPLETED) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(Modifier.padding(NovaSpacing.xs)) {
                CountTab(
                    label = stringResource(R.string.filter_active),
                    count = activeCount,
                    selected = selected == DownloadFilter.ACTIVE,
                    onClick = { select(DownloadFilter.ACTIVE) },
                    modifier = Modifier.weight(1f)
                )
                CountTab(
                    label = stringResource(R.string.filter_queued),
                    count = queuedCount,
                    selected = selected == DownloadFilter.QUEUED,
                    onClick = { select(DownloadFilter.QUEUED) },
                    modifier = Modifier.weight(1f)
                )
                CountTab(
                    label = stringResource(R.string.filter_completed),
                    count = completedCount,
                    selected = selected == DownloadFilter.COMPLETED,
                    onClick = { select(DownloadFilter.COMPLETED) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CountTab(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Three equal-width chips share one row. At the default font scale the
    // label must stay on ONE line ("Complete / d" is not a word); only a
    // user-chosen large font may wrap it, where two lines are the accessible
    // choice. The count pill keeps its own single line either way.
    val allowWrap = LocalDensity.current.fontScale > 1.15f
    val reduceMotion = LocalReduceMotion.current
    // The filter is navigation, not the screen's primary action. The old lime
    // fill made the tab louder than every row's Play button; an inverted
    // neutral pill keeps the segmented control legible without spending the
    // accent three times above the content.
    val container by animateColorAsState(
        targetValue = if (selected) novaPrimaryInk() else Color.Transparent,
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "countTabContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.surface
        } else {
            novaTextSecondary()
        },
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "countTabContent"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        modifier = modifier
            .heightIn(min = 48.dp)
            .novaPressScale()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NovaSpacing.xs)
                // The selected chip is also the selected tab for TalkBack;
                // without this the fill colour was the only state cue.
                .semantics { this.selected = selected },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = content,
                textAlign = TextAlign.Center,
                maxLines = if (allowWrap) 2 else 1,
                softWrap = allowWrap,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(2.dp))
            // Inline count pill — the real number rides inside the chip. The
            // selected chip inverts to a surface well; the count never looks
            // like a separate notification badge.
            Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.surface else downloadsScrim()
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (selected) novaPrimaryInk() else novaTextSecondary(),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int?,
    actionLabel: String?,
    onAction: () -> Unit
) {
    // Title + count + text action cannot share one row at 200%: "Downloading"
    // broke mid-word. Stack the action under a full-width title when the user
    // has chosen a large font.
    val stacked = LocalDensity.current.fontScale > 1.5f
    if (stacked) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionHeaderTitle(title)
                SectionCountPill(count)
            }
            if (actionLabel != null) SectionHeaderAction(actionLabel, onAction)
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionHeaderTitle(title)
            SectionCountPill(count)
            if (actionLabel != null) {
                Spacer(Modifier.width(NovaSpacing.sm))
                SectionHeaderAction(actionLabel, onAction)
            }
        }
    }
}

@Composable
private fun RowScope.SectionHeaderTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.SemiBold
        ),
        color = novaPrimaryInk(),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun SectionCountPill(count: Int?) {
    if (count == null) return
    Spacer(Modifier.width(NovaSpacing.sm))
    Surface(shape = CircleShape, color = downloadsScrim()) {
        Box(
            modifier = Modifier.padding(
                horizontal = NovaSpacing.sm, vertical = 2.dp
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = novaTextSecondary(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SectionHeaderAction(label: String, onAction: () -> Unit) {
    TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold
            ),
            // Section actions are text, not lime fills: ink keeps the accent
            // budget for the progress rails and the primary CTA.
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DownloadsLoadingSkeleton(modifier: Modifier = Modifier) {
    // Same shimmer contract as the Library and Download details skeletons:
    // structure only, real data never replaced by placeholder copy.
    Column(
        modifier = modifier
            .fillMaxSize()
            .novaShimmer(),
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(novaClayWell())
        )
        repeat(3) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(novaClayWell())
            )
        }
    }
}

@Composable
private fun EmptyNote(
    message: String,
    kind: NovaEmptyArtKind = NovaEmptyArtKind.Downloads
) {
    // Recessed clay well with a compact geometric vignette — emptiness is a
    // composed state, not a blank paragraph.
    NovaEmptyNote(kind = kind, message = message)
}

/**
 * Live transfer module card: thumbnail, title with a clay format pill,
 * honest bytes and live speed, a clay-track progress ledger with percent and
 * ETA lines, and ghost micro controls (lime primary, clay cancel).
 */
@Composable
private fun TransferCard(
    task: DownloadTask,
    speed: Float,
    onOpen: () -> Unit,
    onPrimary: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val running = task.isActive
    val primaryIcon = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
    val primaryLabel = if (running) stringResource(R.string.action_pause)
    else if (task.status == DownloadStatus.QUEUED) stringResource(R.string.action_start_now)
    else stringResource(R.string.action_resume)
    // A merged tier can already have more bytes than its video-only total by
    // the time audio starts: "0s left" next to "Finishing…" is noise.
    val etaText = if (speed > 1024f && task.totalBytes > task.downloadedBytes) {
        NovaFormatters.remainingTime(
            ((task.totalBytes - task.downloadedBytes) / speed).toLong().coerceAtLeast(0L),
            context
        )
    } else ""
    // Large text: the format tag leaves the title line, metadata wraps, and
    // the progress row stacks instead of squeezing two half-width labels.
    val largeText = LocalDensity.current.fontScale > 1.5f
    val reduceMotion = LocalReduceMotion.current

    NovaGhostCard(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .novaPressScale()
            .animateContentSize(
                animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Standard)
            )
    ) {
        Column(Modifier.padding(NovaSpacing.modulePadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NovaThumbnail(
                    tint = novaThumbContainer(task.id),
                    size = 48.dp,
                    radius = 12.dp,
                    iconTint = novaPapaya(),
                    modifier = Modifier.padding(end = NovaSpacing.sm)
                )
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = novaPrimaryInk(),
                            maxLines = if (largeText) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!largeText) {
                            Spacer(Modifier.width(NovaSpacing.xs))
                            Surface(shape = CircleShape, color = novaClayWell()) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    NovaMicroCaptionText(
                                        text = downloadTaskContainerLabel(task),
                                        color = novaTextSecondary()
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(NovaSpacing.xs))
                    val progressBytes = if (task.totalBytes > 0L) {
                        stringResource(
                            R.string.downloads_progress_bytes,
                            NovaFormatters.bytes(task.downloadedBytes),
                            NovaFormatters.bytes(task.totalBytes)
                        )
                    } else {
                        NovaFormatters.bytes(task.downloadedBytes)
                    }
                    val metaText = stringResource(
                        R.string.download_meta_join,
                        metaLine(task),
                        progressBytes
                    )
                    Column {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = novaTextSecondary(),
                            maxLines = if (largeText) 3 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (speed > 0f) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = NovaFormatters.speed(speed.toLong()),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = novaAccentText(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val finishing = task.totalBytes > 0L && task.progress >= 1f &&
                (task.status == DownloadStatus.DOWNLOADING ||
                    task.status == DownloadStatus.CONNECTING)
            if (task.totalBytes > 0L || task.isActive) {
                Spacer(Modifier.height(NovaSpacing.sm))
                if (task.totalBytes > 0L) {
                    NovaProgressBar(
                        progress = task.progress,
                        // Thin rail: use the text-safe ink so lime stays visible
                        // on the light clay track; dark mode passes lime through.
                        color = novaStatusInk(NovaStatusColor(task.status)),
                        trackColor = novaClayWell(),
                        modifier = Modifier.novaShimmer(active = task.isActive && task.progress < 1f)
                    )
                } else {
                    NovaIndeterminateProgressBar(
                        color = novaStatusInk(NovaStatusColor(task.status)),
                        trackColor = novaClayWell()
                    )
                }
                Spacer(Modifier.height(NovaSpacing.xs))
                val statusLabel = when (task.waitReason) {
                    WaitReason.WIFI_REQUIRED -> stringResource(R.string.downloads_waiting_wifi)
                    WaitReason.RETRY_BACKOFF -> NovaStatusLabel(task)
                    null -> if (etaText.isNotBlank()) {
                        stringResource(R.string.neo_downloads_time_remaining, etaText)
                    } else {
                        NovaStatusLabel(task)
                    }
                }
                if (largeText) {
                    Column(Modifier.fillMaxWidth()) {
                        if (finishing) {
                            Text(
                                text = stringResource(R.string.neo_downloads_finishing),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = novaPrimaryInk(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (task.totalBytes > 0L) {
                            NovaAnimatedPercent(
                                progress = task.progress,
                                text = { stringResource(R.string.neo_downloads_percent_completed, it) },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = novaPrimaryInk(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (etaText.isNotBlank()) novaTextSecondary()
                            else novaStatusInk(NovaStatusColor(task.status)),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (finishing) {
                            Text(
                                text = stringResource(R.string.neo_downloads_finishing),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = novaPrimaryInk(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else if (task.totalBytes > 0L) {
                            NovaAnimatedPercent(
                                progress = task.progress,
                                text = { stringResource(R.string.neo_downloads_percent_completed, it) },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = novaPrimaryInk(),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (etaText.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = novaTextSecondary(),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(NovaSpacing.xs))
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = novaTextSecondary(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = novaStatusInk(NovaStatusColor(task.status)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (task.isActive || finishing || task.status == DownloadStatus.QUEUED) {
                Spacer(Modifier.height(NovaSpacing.sm))
                DownloadStageStepper(
                    active = task.isActive,
                    finishing = finishing,
                    queued = task.status == DownloadStatus.QUEUED
                )
            }

            // Ghost micro controls — right aligned, 48dp targets kept.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPrimary,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(novaPapayaFill())
                ) {
                    Icon(
                        imageVector = primaryIcon,
                        contentDescription = primaryLabel,
                        tint = novaPapayaInk(),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(NovaSpacing.xs))
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(novaClayWell())
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = novaTextSecondary(),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadStageStepper(
    active: Boolean,
    finishing: Boolean,
    queued: Boolean
) {
    // 3-step micro progress indicator: Download -> Process -> Save.
    val stepIndex = when {
        finishing -> 1
        active -> 0
        queued -> -1
        else -> 0
    }
    val labels = listOf(
        stringResource(R.string.downloads_step_fetch),
        stringResource(R.string.downloads_step_process),
        stringResource(R.string.downloads_step_save)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download-stage-stepper"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
    ) {
        labels.forEachIndexed { idx, label ->
            val completed = idx < stepIndex
            val current = idx == stepIndex
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                completed -> NovaSuccess
                                current -> novaPapaya()
                                else -> novaClayWell()
                            }
                        )
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (current || completed) novaPrimaryInk() else novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (idx < labels.lastIndex) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(novaGhostBorderColor())
                )
            }
        }
    }
}

@Composable
private fun DownloadsSplitInspectorPane(
    task: DownloadTask?,
    speed: Float,
    onOpenFullDetails: (DownloadTask) -> Unit,
    onPlay: (DownloadTask) -> Unit,
    onShare: (DownloadTask) -> Unit,
    modifier: Modifier = Modifier
) {
    NovaGhostCard(
        modifier = modifier.testTag("downloads-tablet-detail-pane")
    ) {
        if (task == null) {
            Box(Modifier.fillMaxSize().padding(NovaSpacing.lg), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.downloads_details_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaTextSecondary(),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(NovaSpacing.modulePadding),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    NovaBadge(text = downloadTaskContainerLabel(task))
                    Text(
                        text = NovaStatusLabel(task),
                        style = MaterialTheme.typography.labelMedium,
                        color = novaStatusInk(NovaStatusColor(task.status)),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (task.artist.isNotBlank() || task.album.isNotBlank()) {
                    Text(
                        text = listOfNotNull(
                            task.artist.takeIf { it.isNotBlank() },
                            task.album.takeIf { it.isNotBlank() },
                            task.releaseYear.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                }
                if (task.totalBytes > 0L || task.isActive) {
                    NovaProgressBar(
                        progress = task.progress,
                        color = novaStatusInk(NovaStatusColor(task.status)),
                        trackColor = novaClayWell()
                    )
                }
                val bytesText = if (task.totalBytes > 0L) {
                    stringResource(
                        R.string.downloads_progress_bytes,
                        NovaFormatters.bytes(task.downloadedBytes),
                        NovaFormatters.bytes(task.totalBytes)
                    )
                } else {
                    NovaFormatters.bytes(task.downloadedBytes)
                }
                Text(
                    text = if (speed > 0f) {
                        "$bytesText · ${NovaFormatters.speed(speed.toLong())}"
                    } else {
                        bytesText
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary()
                )
                if (task.destinationPath.isNotBlank()) {
                    Text(
                        text = task.destinationPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = novaTextSecondary(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(NovaSpacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
                    if (task.status == DownloadStatus.COMPLETED) {
                        Button(
                            onClick = { onPlay(task) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = novaPapayaFill(),
                                contentColor = novaPapayaInk()
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_play))
                        }
                        TextButton(
                            onClick = { onShare(task) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_share))
                        }
                    }
                    TextButton(
                        onClick = { onOpenFullDetails(task) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.download_details_title))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedLedger(
    tasks: List<DownloadTask>,
    onPlay: (DownloadTask) -> Unit,
    onOpen: (DownloadTask) -> Unit,
    onShare: (DownloadTask) -> Unit,
    onRemove: (DownloadTask) -> Unit
) {
    NovaGhostCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            tasks.forEachIndexed { index, task ->
                if (index > 0) {
                    HorizontalDivider(color = novaGhostBorderColor(), thickness = 1.dp)
                }
                CompletedTaskRow(
                    task = task,
                    onPlay = { onPlay(task) },
                    onOpen = { onOpen(task) },
                    onShare = { onShare(task) },
                    onRemove = { onRemove(task) }
                )
            }
        }
    }
}

/**
 * Completed ledger row. Tapping it (or the lime play beacon) opens the file
 * in the player in ONE tap — it used to open the details screen while being
 * labelled "Play", which was the report's complaint. Details and share stay
 * as quiet secondary actions; the destructive Remove moved into the row's
 * overflow menu so it is never adjacent to Play.
 */
@Composable
private fun CompletedTaskRow(
    task: DownloadTask,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit
) {
    var menuOpen by remember(task.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val fileExists = remember(task.destinationPath) {
        DownloadStoragePaths.exists(context, task.destinationPath)
    }
    // At 200% the two side beacons leave a narrow text column; allow the
    // title and the size · format · time line to wrap instead of truncating
    // the format/time away.
    val largeText = LocalDensity.current.fontScale > 1.5f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .novaPressScale(enabled = fileExists)
            .clickable(enabled = fileExists, onClick = onPlay)
            .padding(NovaSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            NovaThumbnail(
                tint = novaThumbContainer(task.id),
                size = 48.dp,
                radius = 12.dp,
                iconTint = novaTextSecondary()
            )
            // Completed rows already read as complete through the ledger and
            // the enabled play beacon; only the exceptional missing-file state
            // gets a badge. This removes one repeated lime mark per download.
            if (!fileExists) {
                Surface(
                    shape = CircleShape,
                    color = NovaStatusColor(DownloadStatus.FAILED),
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.BottomEnd)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = novaPapayaInk(),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(NovaSpacing.sm))
        Column(Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = novaPrimaryInk(),
                maxLines = if (largeText) 3 else 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = if (fileExists) {
                    stringResource(
                        R.string.download_meta_join,
                        stringResource(
                            R.string.download_meta_join,
                            NovaFormatters.bytes(task.totalBytes),
                            downloadTaskContainerLabel(task)
                        ),
                        relativeTime(task.updatedAt)
                    )
                } else {
                    // The row cannot play: say so where the user taps, and
                    // the overflow still offers the details screen.
                    stringResource(R.string.downloads_file_missing)
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = if (fileExists) novaTextSecondary()
                else novaStatusInk(NovaStatusColor(DownloadStatus.FAILED)),
                // Two lines at normal scale: "946.5 KB · MP4 · Yesterday" is
                // wider than the space left by the Play/menu beacons and used
                // to clip the timestamp to "Yester…". At 200% it needs a third
                // line or "Just now" is cut to "Just …".
                maxLines = if (largeText) 3 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Neutral play beacon: the row action stays obvious at 48dp but the
        // accent is no longer repeated on every completed download. Lime is
        // reserved for the one primary signal on the screen.
        IconButton(
            onClick = onPlay,
            enabled = fileExists,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(novaClayWell())
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.action_play),
                tint = if (fileExists) novaPrimaryInk() else novaTextSecondary(),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(NovaSpacing.xs))
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(novaClayWell())
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.action_more),
                    tint = novaTextSecondary(),
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.download_details_title)) },
                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onOpen()
                    }
                )
                if (fileExists) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_share)) },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        }
                    )
                }
                HorizontalDivider(color = novaGhostBorderColor())
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_remove)) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    }
                )
            }
        }
    }
}

@Composable
private fun BatchCard(
    batch: DownloadBatch,
    onRetryFailed: () -> Unit
) {
    NovaGhostCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch-card")
    ) {
        Column(Modifier.padding(NovaSpacing.modulePadding)) {
            Text(
                text = batch.title.ifBlank { batch.pageUrl },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = novaPrimaryInk(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NovaSpacing.xs))
            // Honest aggregate: "3 of 5 finished · 62%" or, while work remains,
            // the byte-weighted fraction. Never a fake per-item average.
            Text(
                text = stringResource(
                    R.string.downloads_batch_progress,
                    batch.completedCount,
                    batch.size,
                    (batch.progress * 100).toInt()
                ),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = novaTextSecondary(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NovaSpacing.sm))
            NovaProgressBar(
                progress = batch.progress,
                color = novaStatusInk(
                    NovaStatusColor(
                        if (batch.activeCount > 0) DownloadStatus.DOWNLOADING
                        else DownloadStatus.COMPLETED
                    )
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (batch.canRetryFailed) {
                Spacer(Modifier.height(NovaSpacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(
                            R.string.downloads_batch_failed,
                            batch.failedMembers.size
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaStatusInk(NovaStatusColor(DownloadStatus.FAILED)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRetryFailed,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("batch-retry-failed")
                    ) {
                        Text(
                            text = stringResource(R.string.downloads_batch_retry),
                            color = novaAccentText()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FailedTaskCard(
    task: DownloadTask,
    kind: FailureKind,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onFreeSpace: () -> Unit
) {
    NovaGhostCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(NovaSpacing.modulePadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Clay icon well carrying the failure glyph.
                Box(
                    Modifier
                        .padding(end = NovaSpacing.sm)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(novaClayWell()),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = novaStatusInk(NovaStatusColor(DownloadStatus.FAILED)),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = novaPrimaryInk(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(NovaSpacing.xs))
                    Text(
                        text = metaLine(task),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Primary action follows the failure kind: retry for transient
                // failures, free space for a full disk, remove for junk media.
                val primaryIcon = when (kind) {
                    FailureKind.STORAGE -> Icons.Rounded.Storage
                    FailureKind.JUNK -> Icons.Rounded.DeleteOutline
                    else -> Icons.Rounded.Replay
                }
                val primaryLabel = when (kind) {
                    FailureKind.STORAGE -> stringResource(R.string.action_free_space)
                    FailureKind.JUNK -> stringResource(R.string.action_remove)
                    else -> stringResource(R.string.action_retry)
                }
                IconButton(
                    onClick = when (kind) {
                        FailureKind.STORAGE -> onFreeSpace
                        FailureKind.JUNK -> onRemove
                        else -> onRetry
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(novaPapayaFill())
                ) {
                    Icon(
                        imageVector = primaryIcon,
                        contentDescription = primaryLabel,
                        tint = novaPapayaInk(),
                        modifier = Modifier.size(20.dp)
                    )
                }
                // A junk row's primary action already removes it; a second
                // remove beacon next to it would be a duplicate control.
                if (kind != FailureKind.JUNK) {
                    Spacer(Modifier.width(NovaSpacing.xs))
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(novaClayWell())
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_remove),
                            tint = novaTextSecondary(),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(NovaSpacing.sm))
            val detail = task.error?.takeIf { it.isNotBlank() }?.let { error -> friendlyError(error) }
            Text(
                text = if (detail != null) {
                    "${failureKindLabel(kind)} · $detail"
                } else {
                    failureKindLabel(kind)
                },
                style = MaterialTheme.typography.bodySmall,
                color = novaStatusInk(NovaStatusColor(DownloadStatus.FAILED))
            )
        }
    }
}

/** Identity + honest size math; the state itself lives in the status badge. */
@Composable
private fun metaLine(task: DownloadTask): String {
    val container = downloadTaskContainerLabel(task)
    val quality = if (task.quality.isBlank()) container else "${task.quality} $container"
    val size = NovaFormatters.bytes(task.totalBytes)
    return if (task.totalBytes > 0L) {
        stringResource(R.string.download_meta_join, quality, size)
    } else quality
}

@Composable
private fun relativeTime(timestamp: Long): String {
    val context = LocalContext.current
    val minutes = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L) / 60_000L
    return when {
        minutes < 1L -> stringResource(R.string.downloads_time_just_now)
        minutes < 60L -> stringResource(R.string.downloads_time_minutes_ago, minutes.toInt())
        minutes < 1440L -> stringResource(
            R.string.downloads_time_hours_ago, (minutes / 60L).toInt()
        )
        else -> NovaFormatters.relativeDay(timestamp, context)
    }
}

private fun isActiveBucket(task: DownloadTask): Boolean = when (task.status) {
    DownloadStatus.QUEUED, DownloadStatus.COMPLETED, DownloadStatus.CANCELED,
    DownloadStatus.FAILED -> false
    else -> true
}

/** Plain-language failure copy; raw diagnostics stay on the details screen. */
@Composable
private fun friendlyError(error: String?): String {
    val raw = error.orEmpty()
    return when {
        raw.contains("DRM", true) || raw.contains("protected", true) ->
            stringResource(R.string.download_preflight_drm)
        raw.contains("Live", true) && raw.contains("not supported", true) ->
            stringResource(R.string.download_preflight_live)
        raw.contains("SAMPLE-AES", true) || raw.contains("key method", true) || raw.contains("encryption", true) ->
            stringResource(R.string.download_preflight_unsupported_encryption)
        raw.contains("403", true) -> stringResource(R.string.p2_downloads_error_denied)
        raw.contains("404", true) -> stringResource(R.string.p2_downloads_error_not_found)
        raw.contains("timed out", true) || raw.contains("timeout", true) ->
            stringResource(R.string.p2_downloads_error_timeout)
        raw.contains("connect", true) || raw.contains("host", true) ->
            stringResource(R.string.p2_downloads_error_connect)
        else -> stringResource(R.string.p2_downloads_error_generic)
    }
}
