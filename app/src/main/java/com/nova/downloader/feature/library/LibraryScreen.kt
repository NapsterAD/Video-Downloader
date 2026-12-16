package com.nova.downloader.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.FileSharing
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaBadge
import com.nova.downloader.core.designsystem.components.NovaEmptyArtKind
import com.nova.downloader.core.designsystem.components.NovaEmptyState
import com.nova.downloader.core.designsystem.components.NovaGhostButton
import com.nova.downloader.core.designsystem.components.NovaPrimaryButton
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaShimmer
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPressScale
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricSmall
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaPapayaWash
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.feature.download.AudioBitrateChipFlow
import com.nova.downloader.feature.download.RemoteThumbnail
import com.nova.downloader.core.model.LibraryFilter
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.LibrarySort
import com.nova.downloader.core.model.OutputProfile
import kotlinx.coroutines.delay

/*
 * Neo-Luxe Editorial library (docs/NEO_LUXE_REVAMP_SPEC.md, mockup
 * nova_media_library/code.html).
 */

/** Offline files with search, type filters and file actions (Neo-Luxe library). */
@Composable
fun LibraryScreen(
    onPlay: (LibraryItem) -> Unit,
    onOpenVault: () -> Unit = {},
    onBrowse: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val items by viewModel.visibleItems.collectAsStateWithLifecycle(emptyList())
    val allItems by viewModel.allItems.collectAsStateWithLifecycle(emptyList())
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val vaulted by viewModel.vaulted.collectAsStateWithLifecycle(emptyList())
    val resumePositions by viewModel.resumePositions.collectAsStateWithLifecycle(emptyMap())
    // Position saves are not Room rows; re-read when this destination comes
    // back into composition after playback.
    LaunchedEffect(Unit) { viewModel.refreshResumePositions() }
    val extractingIds by viewModel.extractingIds.collectAsStateWithLifecycle()
    val extractionMessage by viewModel.extractionMessage.collectAsStateWithLifecycle()
    val extractionMessageStamp by viewModel.extractionMessageStamp.collectAsStateWithLifecycle()
    val vaultingIds by viewModel.vaultingIds.collectAsStateWithLifecycle()
    val vaultMessage by viewModel.vaultMessage.collectAsStateWithLifecycle()
    val vaultMessageStamp by viewModel.vaultMessageStamp.collectAsStateWithLifecycle()
    val vaultNavigation by viewModel.vaultNavigation.collectAsStateWithLifecycle()
    LaunchedEffect(vaultNavigation) {
        if (vaultNavigation) {
            viewModel.consumeVaultNavigation()
            onOpenVault()
        }
    }
    // List is the default (dense ledger); grid is a user choice that survives
    // configuration changes. The brief's default is the two-up media grid; at
    // 200% text it collapses to one column.
    var gridView by rememberSaveable { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<LibraryItem?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var pendingConvert by remember { mutableStateOf<LibraryItem?>(null) }
    var pendingBurnVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(items) {
        val visibleIds = items.map { it.id }.toSet()
        val pruned = selectedIds.intersect(visibleIds)
        if (pruned != selectedIds) selectedIds = pruned
    }
    val supportedAudioProfiles = remember(viewModel) {
        viewModel.supportedAudioConversionProfiles()
    }
    val canBurnSubtitles = remember(viewModel) { viewModel.isSubtitleBurningSupported() }
    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val videoId = pendingBurnVideoId
        pendingBurnVideoId = null
        if (uri != null && videoId != null) {
            viewModel.burnSubtitleIntoVideo(videoId, uri.toString())
        }
    }

    pendingConvert?.let { target ->
        val profiles = supportedAudioProfiles.ifEmpty { setOf(OutputProfile.AUDIO_M4A) }
        var selectedProfile by remember(target.id) {
            mutableStateOf(
                if (OutputProfile.AUDIO_MP3 in profiles) OutputProfile.AUDIO_MP3
                else profiles.first()
            )
        }
        var selectedBitrate by remember(target.id) { mutableStateOf<Int?>(null) }
        NovaAlertDialog(
            onDismissRequest = { pendingConvert = null },
            title = { Text(stringResource(R.string.library_convert_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
                    ) {
                        profiles.forEach { profile ->
                            val selected = profile == selectedProfile
                            Surface(
                                onClick = { selectedProfile = profile },
                                shape = CircleShape,
                                color = if (selected) novaPapayaFill() else novaClayWell(),
                                contentColor = if (selected) novaPapayaInk() else novaPrimaryInk(),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) novaPapaya() else novaGhostBorderColor()
                                ),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text(
                                    text = when (profile) {
                                        OutputProfile.AUDIO_M4A -> stringResource(R.string.download_output_audio)
                                        OutputProfile.AUDIO_MP3 -> stringResource(R.string.download_output_mp3)
                                        OutputProfile.AUDIO_OPUS -> stringResource(R.string.download_output_opus)
                                        else -> profile.name
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs)
                                )
                            }
                        }
                    }
                    NovaMicroCaptionText(text = stringResource(R.string.download_bitrate_title))
                    AudioBitrateChipFlow(
                        profile = selectedProfile,
                        selectedKbps = selectedBitrate,
                        onSelect = { selectedBitrate = it },
                        chipMinHeight = 40.dp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = {
                        viewModel.convertToAudioProfile(target.id, selectedProfile, selectedBitrate)
                        pendingConvert = null
                    }
                ) { Text(stringResource(R.string.library_convert_action)) }
            },
            dismissButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = { pendingConvert = null }
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    pendingDelete?.let { target ->
        NovaAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.player_delete_title)) },
            text = { Text(stringResource(R.string.player_delete_text)) },
            confirmButton = {
                TextButton(
                    colors = novaDialogButtonColors(destructive = true),
                    onClick = {
                        viewModel.delete(target.id)
                        pendingDelete = null
                    }
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(
                    colors = novaDialogButtonColors(),
                    onClick = { pendingDelete = null }
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Theme canvas (Graphite + Lime editorial); one module rhythm per the mockup.
    Column(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .imePadding()
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.md)
    ) {
        // Editorial header: page title with the compact vault entry on
        // the same row. The old full-width vault card pushed the media list a
        // whole module down for one action.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryHeader(
                title = stringResource(R.string.library_title),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(NovaSpacing.sm))
            LibraryVaultPill(count = vaulted.size, onClick = onOpenVault)
        }
        // One honest summary line: the authored `library_stats` string was
        // never wired. Counts and bytes are derived from the same allItems
        // projection the filter chips use, so they cannot drift.
        val libraryStats = remember(allItems) {
            val videos = allItems.count { !it.isAudio }
            val audio = allItems.count { it.isAudio }
            val bytes = allItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            Triple(videos, audio, bytes)
        }
        if (allItems.isNotEmpty()) {
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = stringResource(
                    R.string.library_stats,
                    libraryStats.first,
                    libraryStats.second,
                    NovaFormatters.bytes(libraryStats.third)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = novaTextSecondary()
            )
        }
        Spacer(Modifier.height(NovaSpacing.lg))

        // Clay search well: recessed field, lime cursor, no indicator line.
        TextField(
            value = query,
            onValueChange = viewModel::setQuery,
            placeholder = {
                Text(
                    text = stringResource(R.string.library_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    // Field label, not decoration: keep it at AA body contrast.
                    color = novaTextSecondary()
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = novaTextSecondary(),
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { viewModel.setQuery("") },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_clear),
                            tint = novaTextSecondary()
                        )
                    }
                }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                cursorColor = novaPapaya(),
                focusedTextColor = novaPrimaryInk(),
                unfocusedTextColor = novaPrimaryInk(),
                focusedContainerColor = novaClayWell(),
                unfocusedContainerColor = novaClayWell(),
                disabledContainerColor = novaClayWell(),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        )
        Spacer(Modifier.height(NovaSpacing.lg))

        // Filter pills with the real per-type counts inlined as count chips.
        // Counts are a pure function of the item list; recomputing four
        // filter passes on every recomposition (search typing, scroll) was
        // wasted work. Keyed to the list alone.
        val filterCounts = remember(allItems) {
            LibraryFilter.entries.associateWith { value ->
                allItems.count { viewModel.matchesFilter(it, value) }
            }
        }
        // One segment tick per real selection change; re-tapping the active
        // filter should stay silent.
        val haptic = LocalHapticFeedback.current
        val selectFilter: (LibraryFilter) -> Unit = { value ->
            if (value != filter) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                viewModel.setFilter(value)
            }
        }
        if (LocalDensity.current.fontScale > 1.5f) {
            // Large text: wrap instead of clipping the last chip at the edge.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                modifier = Modifier.fillMaxWidth()
            ) {
                LibraryFilter.entries.forEach { value ->
                    LibraryFilterChip(
                        label = labelFor(value),
                        count = filterCounts[value] ?: 0,
                        selected = filter == value,
                        onClick = { selectFilter(value) }
                    )
                }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                LibraryFilter.entries.forEach { value ->
                    // Counted with the exact predicate the filter applies, so
                    // the chip number and the rows it reveals can never disagree.
                    LibraryFilterChip(
                        label = labelFor(value),
                        count = filterCounts[value] ?: 0,
                        selected = filter == value,
                        onClick = { selectFilter(value) }
                    )
                }
            }
        }
        Spacer(Modifier.height(NovaSpacing.lg))

        OneShotStatusBanner(
            message = extractionMessage,
            stamp = extractionMessageStamp,
            isFailure = {
                it == R.string.library_extract_failed ||
                    it == R.string.library_convert_failed ||
                    it == R.string.library_burn_subtitles_failed ||
                    it == R.string.library_delete_failed
            },
            onConsume = viewModel::consumeExtractionMessage
        )
        OneShotStatusBanner(
            message = vaultMessage,
            stamp = vaultMessageStamp,
            isFailure = {
                it == R.string.vault_move_failed || it == R.string.vault_restore_failed
            },
            onConsume = viewModel::consumeVaultMessage
        )

        if (selectedIds.isNotEmpty()) {
            LibrarySelectionBar(
                selectedCount = selectedIds.size,
                canBatchConvertMp3 = OutputProfile.AUDIO_MP3 in supportedAudioProfiles,
                onClear = { selectedIds = emptySet() },
                onConvertMp3 = {
                    viewModel.convertSelectedToMp3(selectedIds)
                    selectedIds = emptySet()
                },
                onMoveToVault = {
                    viewModel.moveSelectedToVault(selectedIds)
                    selectedIds = emptySet()
                },
                onDelete = { confirmBatchDelete = true }
            )
            Spacer(Modifier.height(NovaSpacing.sm))
        }

        if (confirmBatchDelete && selectedIds.isNotEmpty()) {
            NovaAlertDialog(
                onDismissRequest = { confirmBatchDelete = false },
                title = {
                    Text(stringResource(R.string.library_delete_selected_title, selectedIds.size))
                },
                text = { Text(stringResource(R.string.library_delete_selected_body)) },
                confirmButton = {
                    TextButton(
                        colors = novaDialogButtonColors(),
                        onClick = {
                            viewModel.deleteSelected(selectedIds)
                            selectedIds = emptySet()
                            confirmBatchDelete = false
                        }
                    ) { Text(stringResource(R.string.action_delete)) }
                },
                dismissButton = {
                    TextButton(
                        colors = novaDialogButtonColors(),
                        onClick = { confirmBatchDelete = false }
                    ) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }

        // "Empty" is only true when the library itself holds nothing; a search
        // or filter with no matches is its own (temporary) state, and neither
        // may flash over the initial database-load frame.
        if (isLoading) {
            LibraryLoadingSkeleton()
        } else when (libraryEmptyState(allItems.size, items.size, query, filter)) {
            LibraryEmptyState.LIBRARY -> NovaEmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = stringResource(R.string.library_empty_title),
                subtitle = stringResource(R.string.library_empty_subtitle),
                art = NovaEmptyArtKind.Library,
                action = {
                    NovaPrimaryButton(
                        text = stringResource(R.string.library_empty_action),
                        onClick = onBrowse
                    )
                }
            )
            LibraryEmptyState.SEARCH -> NovaEmptyState(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.search_no_results, query),
                subtitle = "",
                art = NovaEmptyArtKind.Search,
                action = {
                    NovaGhostButton(
                        text = stringResource(R.string.library_search_clear),
                        onClick = { viewModel.setQuery("") }
                    )
                }
            )
            LibraryEmptyState.FILTER_VIDEOS -> NovaEmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = stringResource(R.string.library_filter_empty_videos_title),
                subtitle = stringResource(R.string.library_filter_empty_subtitle),
                art = NovaEmptyArtKind.Library,
                action = {
                    NovaPrimaryButton(
                        text = stringResource(R.string.library_empty_action),
                        onClick = onBrowse
                    )
                }
            )
            LibraryEmptyState.FILTER_AUDIO -> NovaEmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = stringResource(R.string.library_filter_empty_audio_title),
                subtitle = stringResource(R.string.library_filter_empty_subtitle),
                art = NovaEmptyArtKind.Library,
                action = {
                    NovaPrimaryButton(
                        text = stringResource(R.string.library_empty_action),
                        onClick = onBrowse
                    )
                }
            )
            LibraryEmptyState.NONE -> {
                val largeText = LocalDensity.current.fontScale > 1.5f
                var inspectedItemId by rememberSaveable { mutableStateOf<String?>(null) }
                val inspectedItem = items.firstOrNull { it.id == inspectedItemId }
                    ?: items.firstOrNull()

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val widePane = maxWidth >= 840.dp
                    val onOpenOrInspect: (LibraryItem) -> Unit = { item ->
                        if (widePane) inspectedItemId = item.id else onPlay(item)
                    }

                    @Composable
                    fun renderCollection(collectionModifier: Modifier) {
                        if (gridView) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (largeText) 1 else 2),
                                modifier = collectionModifier,
                                contentPadding = PaddingValues(bottom = NovaSpacing.bottomBarClearance),
                                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                            ) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LibrarySectionHeader(
                                        sort = sort,
                                        onSort = viewModel::setSort,
                                        gridView = gridView,
                                        onToggleView = { gridView = !gridView }
                                    )
                                }
                                gridItems(items, key = { it.id }) { item ->
                                    val selectionMode = selectedIds.isNotEmpty()
                                    val isSelected = item.id in selectedIds
                                    LibraryGridCard(
                                        item = item,
                                        selected = isSelected,
                                        selectionMode = selectionMode,
                                        extracting = item.id in extractingIds,
                                        vaulting = item.id in vaultingIds,
                                        resumeMs = resumePositions[item.localPath] ?: 0L,
                                        onPlay = {
                                            if (selectionMode) {
                                                selectedIds = if (isSelected) selectedIds - item.id
                                                else selectedIds + item.id
                                            } else {
                                                onOpenOrInspect(item)
                                            }
                                        },
                                        onLongClick = {
                                            selectedIds = if (isSelected) selectedIds - item.id
                                            else selectedIds + item.id
                                        },
                                        onShare = {
                                            FileSharing.shareIntent(context, item.localPath, item.mimeType)
                                                ?.let(context::startActivity)
                                        },
                                        onExtractAudio = { viewModel.extractAudio(item.id) },
                                        onConvertAudio = if (supportedAudioProfiles.size > 1 || item.isAudio) {
                                            { pendingConvert = item }
                                        } else null,
                                        onBurnSubtitles = if (!item.isAudio && canBurnSubtitles) {
                                            {
                                                pendingBurnVideoId = item.id
                                                subtitlePicker.launch(arrayOf("*/*"))
                                            }
                                        } else null,
                                        onMoveToVault = { viewModel.moveToVault(item.id) },
                                        onDelete = { pendingDelete = item }
                                    )
                                }
                            }
                        } else {
                            // Ledger list: rows carry their own vertical rhythm and
                            // close with a hairline rule, so no extra arrangement
                            // spacing is needed.
                            LazyColumn(modifier = collectionModifier) {
                                item {
                                    LibrarySectionHeader(
                                        sort = sort,
                                        onSort = viewModel::setSort,
                                        gridView = gridView,
                                        onToggleView = { gridView = !gridView }
                                    )
                                }
                                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                                    val selectionMode = selectedIds.isNotEmpty()
                                    val isSelected = item.id in selectedIds
                                    Box(if (LocalReduceMotion.current) Modifier else Modifier.animateItem()) {
                                        LibraryRow(
                                            item = item,
                                            selected = isSelected,
                                            selectionMode = selectionMode,
                                            extracting = item.id in extractingIds,
                                            vaulting = item.id in vaultingIds,
                                            showDivider = index < items.lastIndex,
                                            resumeMs = resumePositions[item.localPath] ?: 0L,
                                            onPlay = {
                                                if (selectionMode) {
                                                    selectedIds = if (isSelected) selectedIds - item.id
                                                    else selectedIds + item.id
                                                } else {
                                                    onOpenOrInspect(item)
                                                }
                                            },
                                            onLongClick = {
                                                selectedIds = if (isSelected) selectedIds - item.id
                                                else selectedIds + item.id
                                            },
                                            onShare = {
                                                FileSharing.shareIntent(context, item.localPath, item.mimeType)
                                                    ?.let(context::startActivity)
                                            },
                                            onExtractAudio = { viewModel.extractAudio(item.id) },
                                            onConvertAudio = if (supportedAudioProfiles.size > 1 || item.isAudio) {
                                                { pendingConvert = item }
                                            } else null,
                                            onBurnSubtitles = if (!item.isAudio && canBurnSubtitles) {
                                                {
                                                    pendingBurnVideoId = item.id
                                                    subtitlePicker.launch(arrayOf("*/*"))
                                                }
                                            } else null,
                                            onMoveToVault = { viewModel.moveToVault(item.id) },
                                            onDelete = { pendingDelete = item }
                                        )
                                    }
                                }
                                item {
                                    // Storage lives only in Settings (one setting, one home).
                                    Spacer(Modifier.height(NovaSpacing.bottomBarClearance))
                                }
                            }
                        }
                    }

                    if (widePane) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.lg)
                        ) {
                            renderCollection(Modifier.weight(1.15f).fillMaxHeight())
                            LibrarySplitInspectorPane(
                                item = inspectedItem,
                                onPlay = onPlay,
                                onConvertAudio = if (inspectedItem != null && (supportedAudioProfiles.size > 1 || inspectedItem.isAudio)) {
                                    { pendingConvert = inspectedItem }
                                } else null,
                                onExtractAudio = { viewModel.extractAudio(it.id) },
                                onShare = {
                                    FileSharing.shareIntent(context, it.localPath, it.mimeType)
                                        ?.let(context::startActivity)
                                },
                                onMoveToVault = { viewModel.moveToVault(it.id) },
                                onDelete = { pendingDelete = it },
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .padding(bottom = NovaSpacing.bottomBarClearance)
                            )
                        }
                    } else {
                        renderCollection(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/** Display title with the quiet secondary subtitle (Neo-Luxe header). */
@Composable
private fun LibraryHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = title,
            style = NovaSerifDisplay,
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Media list section header with view toggle and sort menu. */
@Composable
private fun LibrarySectionHeader(
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
    gridView: Boolean,
    onToggleView: () -> Unit
) {
    // Stack the title above its controls from 120% text: at 130% the single
    // row ellipsized "Downloaded Media" even though the controls still fit.
    val stacked = LocalDensity.current.fontScale > 1.2f
    Column {
        if (stacked) {
            Text(
                text = stringResource(R.string.library_downloaded_media),
                style = MaterialTheme.typography.titleMedium,
                color = novaPrimaryInk(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                LibraryViewToggle(gridView = gridView, onToggle = onToggleView)
                LibrarySortControl(sort = sort, onSort = onSort)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.library_downloaded_media),
                    style = MaterialTheme.typography.titleMedium,
                    color = novaPrimaryInk(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                LibraryViewToggle(gridView = gridView, onToggle = onToggleView)
                LibrarySortControl(sort = sort, onSort = onSort)
            }
        }
        Spacer(Modifier.height(NovaSpacing.sm))
    }
}

/** List/grid switch: one 48dp icon slot, state exposed to TalkBack. */
@Composable
private fun LibraryViewToggle(gridView: Boolean, onToggle: () -> Unit) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            imageVector = if (gridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
            contentDescription = stringResource(
                if (gridView) R.string.library_view_list else R.string.library_view_grid
            ),
            tint = novaTextSecondary(),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun LibrarySortControl(sort: LibrarySort, onSort: (LibrarySort) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        TextButton(
            // Keep a 48dp touch target even when the sort label wraps
            // at large font scales.
            modifier = Modifier.heightIn(min = 48.dp),
            onClick = { menuOpen = true },
            // Sort is a secondary text action: ink, not lime. The Resume chip
            // stays the only lime signal in the media list.
            colors = ButtonDefaults.textButtonColors(contentColor = novaPrimaryInk())
        ) {
            Icon(
                Icons.Rounded.SwapVert,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(
                    when (sort) {
                        LibrarySort.LARGEST -> R.string.library_sort_largest
                        LibrarySort.NAME -> R.string.library_sort_name
                        else -> R.string.library_sort_recent
                    }
                ),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            listOf(
                LibrarySort.RECENT to R.string.library_sort_recent,
                LibrarySort.LARGEST to R.string.library_sort_largest,
                LibrarySort.NAME to R.string.library_sort_name
            ).forEach { (option, labelRes) ->
                DropdownMenuItem(
                    text = { Text(stringResource(labelRes)) },
                    leadingIcon = if (sort == option) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else null,
                    onClick = {
                        onSort(option)
                        menuOpen = false
                    }
                )
            }
        }
    }
}

/**
 * Filter capsule: card pedestal with a ghost border and an inline count chip;
 * the selected filter flips to the inverted neutral ink well, matching the
 * Downloads segmented control. Lime is reserved for the resume/current-media
 * signal in the list itself.
 * Identical capsule shape, padding and a 48dp touch target in both states so
 * the filter row reads as one chip language on the canvas.
 */
@Composable
private fun LibraryFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val container by animateColorAsState(
        targetValue = if (selected) novaPrimaryInk() else novaCardPedestal(),
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "libraryFilterContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surface else novaTextSecondary(),
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "libraryFilterContent"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        // Inverted neutral label on the selected well; never white on lime.
        contentColor = content,
        border = if (selected) null else BorderStroke(1.dp, novaGhostBorderColor()),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .novaPressScale()
    ) {
        Box(
            Modifier
                .padding(horizontal = NovaSpacing.md)
                // Selected is a real state, not only the ink well; expose it
                // so TalkBack does not rely on colour.
                .semantics { this.selected = selected },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .background(
                            color = if (selected) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                novaClayWell()
                            },
                            shape = CircleShape
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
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

/**
 * Compact vault entry in the Library title bar: obsidian pill with the
 * fingerprint glyph and the live hidden-file count. Opens the real Vault.
 */
@Composable
private fun LibraryVaultPill(count: Int, onClick: () -> Unit) {
    // At 200% the pill keeps only the glyph + count so the display "Library"
    // title never ellipsizes in the same row.
    val compact = LocalDensity.current.fontScale > 1.5f
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = novaObsidian(),
        contentColor = novaOnObsidian(),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .novaPressScale()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = NovaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = if (compact) stringResource(R.string.vault_title) else null,
                tint = novaPapaya(),
                modifier = Modifier.size(16.dp)
            )
            if (!compact) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.vault_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            }
            if (count > 0) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = novaPapaya(),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Resume affordance for a completed file with a saved position past the
 * five-second threshold. The clock is the same duration formatter the player
 * uses, never a fake progress bar: LibraryItem carries no duration.
 */
@Composable
private fun LibraryResumeChip(positionMs: Long) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(novaPapayaWash())
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag("library-resume-chip"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = novaAccentText(),
            modifier = Modifier.size(12.dp)
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = stringResource(
                R.string.library_resume_at,
                NovaFormatters.duration(positionMs / 1000L)
            ),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold
            ),
            color = novaAccentText(),
            maxLines = 1
        )
    }
}

/**
 * Skeleton rows for the first database frame. Matches the completed ledger's
 * 44dp thumbnail + two-line rhythm, so the load state no longer flashes a
 * bare spinner while every other surface uses the calm shimmer language.
 */
@Composable
private fun LibraryLoadingSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NovaSpacing.screenMargin)
            .novaShimmer(),
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.lg)
    ) {
        Spacer(Modifier.height(NovaSpacing.md))
        repeat(6) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(novaClayWell())
                )
                Spacer(Modifier.width(NovaSpacing.md))
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.78f)
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(novaClayWell())
                    )
                    Spacer(Modifier.height(NovaSpacing.sm))
                    Box(
                        Modifier
                            .fillMaxWidth(0.46f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(novaClayWell())
                    )
                }
            }
        }
    }
}

/**
 * Ledger-style media row: 44dp clay icon well (the real decoded frame when one
 * exists, clay + lime glyph otherwise), double-tier title with the neutral
 * quality badge, and a right-aligned size stat over its timestamp,
 * closed by a 1dp hairline rule. All real Room data, the 48dp action menu and
 * the busy spinner slot are preserved untouched.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryRow(
    item: LibraryItem,
    selected: Boolean,
    selectionMode: Boolean,
    extracting: Boolean,
    vaulting: Boolean,
    showDivider: Boolean,
    resumeMs: Long = 0L,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onExtractAudio: () -> Unit,
    onConvertAudio: (() -> Unit)? = null,
    onBurnSubtitles: (() -> Unit)? = null,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val busyLabel = stringResource(
        if (extracting) R.string.library_extract_busy else R.string.vault_busy
    )
    val subtitleMeta = remember(item.artist, item.album, item.releaseYear) {
        listOfNotNull(
            item.artist.takeIf { it.isNotBlank() },
            item.album.takeIf { it.isNotBlank() },
            item.releaseYear.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
    }
    // Above 120% the row stacks its size/date under the title instead of
    // squeezing title + meta + size + timestamp onto one line. At 130% the
    // trailing stat column was clipping the resume chip's time.
    val stacked = LocalDensity.current.fontScale > 1.2f
    Surface(
        color = if (selected) novaPapayaWash().copy(alpha = 0.45f) else Color.Transparent,
        shape = if (selected) RoundedCornerShape(16.dp) else RoundedCornerShape(0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .novaPressScale()
            .clip(if (selected) RoundedCornerShape(16.dp) else RoundedCornerShape(0.dp))
            .combinedClickable(
                onClick = onPlay,
                onLongClick = onLongClick
            )
    ) {
        Column(Modifier.padding(horizontal = if (selected) NovaSpacing.xs else 0.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 44dp ledger well: real frame crop, remote cover, or clay + lime glyph.
                Box {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = novaClayWell(),
                        modifier = Modifier.size(44.dp)
                    ) {
                        LibraryItemThumbnail(
                            item = item,
                            iconSize = 20.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (selectionMode) {
                        Surface(
                            shape = CircleShape,
                            color = if (selected) novaPapayaFill() else novaCardPedestal(),
                            border = BorderStroke(
                                1.5.dp,
                                if (selected) novaPapaya() else novaGhostBorderColor()
                            ),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                        ) {
                            if (selected) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = novaPapayaInk(),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.width(NovaSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = novaPrimaryInk(),
                        maxLines = if (stacked) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitleMeta.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitleMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = novaTextSecondary(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("library-item-artist")
                        )
                    }
                    Spacer(Modifier.height(NovaSpacing.xs))
                    // One quiet metadata badge. "Ready" was tautological in a
                    // library of completed files and added a second accent
                    // marker to every row.
                    NovaBadge(text = containerLabel(item))
                    if (resumeMs > 0L) {
                        // A third line instead of squeezing the chip into the
                        // badge row, which already clips at 200% text.
                        Spacer(Modifier.height(NovaSpacing.xs))
                        LibraryResumeChip(positionMs = resumeMs)
                    }
                    if (stacked) {
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(
                                R.string.download_meta_join,
                                NovaFormatters.bytes(item.sizeBytes),
                                NovaFormatters.relativeDay(item.addedAt, context)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = novaTextSecondary(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!stacked) {
                    Spacer(Modifier.width(NovaSpacing.md))
                    // Right-aligned stat value (size) with its timestamp below.
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = NovaFormatters.bytes(item.sizeBytes),
                            style = NovaStatMetricSmall,
                            color = novaPrimaryInk(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = NovaFormatters.relativeDay(item.addedAt, context),
                            style = MaterialTheme.typography.labelSmall,
                            color = novaTextSecondary(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // 48dp action slot: overflow menu, or the busy spinner until
                // the extracted audio row lands (or the vault move completes).
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (extracting || vaulting) {
                        CircularProgressIndicator(
                            color = novaAccentText(),
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .size(20.dp)
                                .semantics { contentDescription = busyLabel }
                        )
                    } else {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.action_more),
                                tint = novaTextSecondary()
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            LibraryActionsMenu(
                                item = item,
                                onDismiss = { menuOpen = false },
                                onPlay = onPlay,
                                onShare = onShare,
                                onExtractAudio = onExtractAudio,
                                onConvertAudio = onConvertAudio,
                                onBurnSubtitles = onBurnSubtitles,
                                onMoveToVault = onMoveToVault,
                                onDelete = onDelete
                            )
                        }
                    }
                }
            }
            if (showDivider) {
                HorizontalDivider(thickness = 1.dp, color = novaGhostBorderColor())
            }
        }
    }
}

/** Shared file actions for the ledger row and the grid card. */
@Composable
private fun LibraryActionsMenu(
    item: LibraryItem,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onExtractAudio: () -> Unit,
    onConvertAudio: (() -> Unit)? = null,
    onBurnSubtitles: (() -> Unit)? = null,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_play)) },
        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
        onClick = { onDismiss(); onPlay() }
    )
    if (!item.isAudio) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_extract_audio)) },
            leadingIcon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
            onClick = { onDismiss(); onExtractAudio() }
        )
    }
    if (onConvertAudio != null && !item.isImage) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_convert_audio)) },
            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
            onClick = { onDismiss(); onConvertAudio() }
        )
    }
    if (onBurnSubtitles != null && !item.isAudio && !item.isImage) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_burn_subtitles)) },
            leadingIcon = { Icon(Icons.Rounded.Subtitles, contentDescription = null) },
            onClick = { onDismiss(); onBurnSubtitles() }
        )
    }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_share)) },
        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
        onClick = { onDismiss(); onShare() }
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.vault_move)) },
        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        onClick = { onDismiss(); onMoveToVault() }
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.action_delete)) },
        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
        onClick = { onDismiss(); onDelete() }
    )
}

/**
 * Grid card: the same real frame + file identity as the ledger row, sized for
 * two-up browsing. The overflow keeps every action reachable without opening
 * the player first.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridCard(
    item: LibraryItem,
    selected: Boolean,
    selectionMode: Boolean,
    extracting: Boolean,
    vaulting: Boolean,
    resumeMs: Long = 0L,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onExtractAudio: () -> Unit,
    onConvertAudio: (() -> Unit)? = null,
    onBurnSubtitles: (() -> Unit)? = null,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val busyLabel = stringResource(
        if (extracting) R.string.library_extract_busy else R.string.vault_busy
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) novaPapayaWash().copy(alpha = 0.45f) else novaCardPedestal(),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) novaPapaya() else novaGhostBorderColor()
        ),
        modifier = Modifier
            .fillMaxWidth()
            .novaPressScale()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onPlay,
                onLongClick = onLongClick
            )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .background(novaClayWell())
            ) {
                LibraryItemThumbnail(
                    item = item,
                    iconSize = 28.dp,
                    modifier = Modifier.fillMaxSize()
                )
                if (selectionMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) novaPapayaFill() else novaCardPedestal().copy(alpha = 0.92f),
                        border = BorderStroke(
                            1.5.dp,
                            if (selected) novaPapaya() else novaGhostBorderColor()
                        ),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(NovaSpacing.xs)
                            .size(24.dp)
                    ) {
                        if (selected) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = novaPapayaInk(),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                // File-type tag over the frame, in the same clay pill language
                // as the ledger row.
                Surface(
                    shape = CircleShape,
                    color = novaCardPedestal().copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(NovaSpacing.xs)
                ) {
                    Text(
                        text = containerLabel(item),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = novaPrimaryInk(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (extracting || vaulting) {
                    CircularProgressIndicator(
                        color = novaAccentText(),
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(22.dp)
                            .semantics { contentDescription = busyLabel }
                    )
                }
            }
            Column(
                Modifier.padding(
                    start = NovaSpacing.sm,
                    end = NovaSpacing.sm,
                    top = 2.dp,
                    bottom = NovaSpacing.sm
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = novaPrimaryInk(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // The overflow left its white floating disc on the artwork:
                    // a 48dp secondary-tint target in the title row keeps every
                    // action reachable without competing with the thumbnail.
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("library-grid-more")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.action_more),
                                tint = novaTextSecondary(),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            LibraryActionsMenu(
                                item = item,
                                onDismiss = { menuOpen = false },
                                onPlay = onPlay,
                                onShare = onShare,
                                onExtractAudio = onExtractAudio,
                                onConvertAudio = onConvertAudio,
                                onBurnSubtitles = onBurnSubtitles,
                                onMoveToVault = onMoveToVault,
                                onDelete = onDelete
                            )
                        }
                    }
                }
                if (item.artist.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("library-item-artist")
                    )
                }
                // A completed file needs no "Ready" caption; the type badge
                // above is the only status marker.
                if (resumeMs > 0L) {
                    Spacer(Modifier.height(NovaSpacing.xs))
                    LibraryResumeChip(positionMs = resumeMs)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.download_meta_join,
                        NovaFormatters.bytes(item.sizeBytes),
                        NovaFormatters.relativeDay(item.addedAt, context)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** How long a one-shot status banner stays visible before auto-hiding. */
private const val STATUS_BANNER_MILLIS = 4_000L

/**
 * Slim one-shot status banner above the list: primaryContainer when the
 * operation succeeded, errorContainer when it failed ([isFailure] decides
 * by message id so the exit fade keeps its colour). Auto-dismisses via the
 * matching consume callback after [STATUS_BANNER_MILLIS]; the timer keys on
 * the incrementing [stamp] so a message id that repeats before the timer
 * fires still gets its own full window.
 */
@Composable
private fun OneShotStatusBanner(
    message: Int?,
    stamp: Int,
    isFailure: (Int) -> Boolean,
    onConsume: () -> Unit
) {
    // Hold the last non-null id so the exit fade keeps its success/error colour.
    var lastMessage by remember { mutableIntStateOf(R.string.library_extract_done) }
    LaunchedEffect(message, stamp) {
        if (message != null) {
            lastMessage = message
            delay(STATUS_BANNER_MILLIS)
            onConsume()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = if (LocalReduceMotion.current) EnterTransition.None else fadeIn() + expandVertically(),
        exit = if (LocalReduceMotion.current) ExitTransition.None else fadeOut() + shrinkVertically()
    ) {
        val shownMessage = message ?: lastMessage
        val failed = isFailure(shownMessage)
        val colors = MaterialTheme.colorScheme
        Column {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (failed) colors.errorContainer else colors.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = NovaSpacing.md,
                        vertical = NovaSpacing.sm
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    Icon(
                        imageVector = if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(shownMessage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
        }
    }
}

@Composable
private fun labelFor(filter: LibraryFilter) = when (filter) {
    LibraryFilter.ALL -> stringResource(R.string.filter_all)
    LibraryFilter.VIDEOS -> stringResource(R.string.filter_videos)
    LibraryFilter.AUDIO -> stringResource(R.string.filter_audio)
}

/**
 * Which empty state the Library owns for the current query and filter.
 * A blank query with an empty type filter is a filter state, not a search
 * miss; showing `No results for ""` there was the old bug.
 */
internal enum class LibraryEmptyState { LIBRARY, SEARCH, FILTER_VIDEOS, FILTER_AUDIO, NONE }

internal fun libraryEmptyState(
    allCount: Int,
    visibleCount: Int,
    query: String,
    filter: LibraryFilter
): LibraryEmptyState = when {
    visibleCount > 0 -> LibraryEmptyState.NONE
    allCount == 0 -> LibraryEmptyState.LIBRARY
    query.isNotBlank() -> LibraryEmptyState.SEARCH
    filter == LibraryFilter.VIDEOS -> LibraryEmptyState.FILTER_VIDEOS
    filter == LibraryFilter.AUDIO -> LibraryEmptyState.FILTER_AUDIO
    // Unreachable: ALL with a blank query cannot hide every row. A search
    // state is still the safer visual fallback than a blank pane.
    else -> LibraryEmptyState.SEARCH
}

/**
 * Short container badge for the metadata line (HLS files are MPEG-TS). The
 * technical container names are locale-neutral; anything without a known
 * container falls back to the localized video/audio label.
 */
@Composable
private fun containerLabel(item: LibraryItem): String = when {
    item.mimeType.contains("mp2t") -> "HLS"
    item.mimeType.contains("webm") -> "WebM"
    item.mimeType.contains("matroska") -> "MKV"
    item.mimeType.startsWith("audio/mp4") -> "M4A"
    item.mimeType.startsWith("audio/mpeg") || item.mimeType.startsWith("audio/mp3") -> "MP3"
    item.mimeType.contains("opus", ignoreCase = true) ||
        item.mimeType.startsWith("audio/ogg", ignoreCase = true) ||
        item.fileName.endsWith(".opus", ignoreCase = true) -> "OPUS"
    item.mimeType.contains("mp4") -> "MP4"
    item.isAudio -> stringResource(R.string.stream_audio)
    else -> stringResource(R.string.label_video)
}

@Composable
private fun LibrarySelectionBar(
    selectedCount: Int,
    canBatchConvertMp3: Boolean,
    onClear: () -> Unit,
    onConvertMp3: () -> Unit,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = novaObsidian(),
        contentColor = novaOnObsidian(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("library-selection-bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.library_select_cancel_cd),
                    tint = novaOnObsidian()
                )
            }
            Text(
                text = stringResource(R.string.library_selected_count, selectedCount),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = novaOnObsidian(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (canBatchConvertMp3) {
                IconButton(
                    onClick = onConvertMp3,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("library-batch-mp3")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = stringResource(R.string.library_action_convert_mp3),
                        tint = novaPapaya()
                    )
                }
            }
            IconButton(
                onClick = onMoveToVault,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("library-batch-vault")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = stringResource(R.string.library_action_vault_move),
                    tint = novaOnObsidian()
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("library-batch-delete")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.library_action_delete_selected),
                    tint = novaOnObsidian()
                )
            }
        }
    }
}

@Composable
private fun LibrarySplitInspectorPane(
    item: LibraryItem?,
    onPlay: (LibraryItem) -> Unit,
    onConvertAudio: (() -> Unit)?,
    onExtractAudio: (LibraryItem) -> Unit,
    onShare: (LibraryItem) -> Unit,
    onMoveToVault: (LibraryItem) -> Unit,
    onDelete: (LibraryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    NovaGhostCard(
        modifier = modifier.testTag("library-tablet-detail-pane")
    ) {
        if (item == null) {
            Box(Modifier.fillMaxSize().padding(NovaSpacing.lg), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.library_details_empty),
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
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = novaClayWell(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.6f)
                ) {
                    LibraryItemThumbnail(
                        item = item,
                        iconSize = 36.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                NovaBadge(text = containerLabel(item))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                val artistMeta = listOfNotNull(
                    item.artist.takeIf { it.isNotBlank() },
                    item.album.takeIf { it.isNotBlank() },
                    item.releaseYear.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (artistMeta.isNotBlank()) {
                    Text(
                        text = artistMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary()
                    )
                }
                Text(
                    text = stringResource(
                        R.string.download_meta_join,
                        NovaFormatters.bytes(item.sizeBytes),
                        NovaFormatters.relativeDay(item.addedAt, context)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = novaTextSecondary()
                )
                Button(
                    onClick = { onPlay(item) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = novaPapayaFill(),
                        contentColor = novaPapayaInk()
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.action_play))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
                ) {
                    if (onConvertAudio != null && !item.isImage) {
                        TextButton(onClick = onConvertAudio, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.library_convert_audio))
                        }
                    } else if (!item.isAudio) {
                        TextButton(onClick = { onExtractAudio(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.library_extract_audio))
                        }
                    }
                    TextButton(onClick = { onShare(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_share))
                    }
                    TextButton(onClick = { onMoveToVault(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.vault_move))
                    }
                    TextButton(onClick = { onDelete(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        }
    }
}

/** Shared artwork/thumbnail surface for Library list rows, grid cards, and inspector pane. */
@Composable
private fun LibraryItemThumbnail(
    item: LibraryItem,
    iconSize: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var thumbnail by remember(item.localPath, item.mimeType) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(item.localPath, item.mimeType) {
        thumbnail = loadThumbnail(item.localPath, item.mimeType, context)
    }
    val fallbackIcon = if (item.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow
    val bitmap = thumbnail
    when {
        bitmap != null -> Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
        !item.thumbUrl.isNullOrBlank() -> RemoteThumbnail(
            url = item.thumbUrl,
            fallbackSeed = item.id,
            fallbackIcon = fallbackIcon,
            modifier = modifier
        )
        else -> Box(modifier, contentAlignment = Alignment.Center) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = novaTextSecondary(),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
