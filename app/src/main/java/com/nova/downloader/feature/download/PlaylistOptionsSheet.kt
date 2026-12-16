package com.nova.downloader.feature.download

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.NovaScrim
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.engine.extraction.PlaylistEntrySnapshot
import com.nova.downloader.engine.extraction.PlaylistSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistOptionsSheet(
    playlist: PlaylistSnapshot,
    onDismiss: () -> Unit,
    onQueueSelected: (List<PlaylistEntrySnapshot>) -> Unit = {},
    supportedOutputProfiles: Set<OutputProfile> = OutputProfile.entries.toSet(),
    onQueueSelectedWithOptions: ((List<PlaylistEntrySnapshot>, OutputProfile, Int?) -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp)
        ),
        containerColor = novaCardPedestal(),
        scrimColor = NovaScrim
    ) {
        PlaylistOptionsContent(
            playlist = playlist,
            supportedOutputProfiles = supportedOutputProfiles,
            onQueueSelected = { entries, profile, bitrate ->
                if (onQueueSelectedWithOptions != null) {
                    onQueueSelectedWithOptions(entries, profile, bitrate)
                } else {
                    onQueueSelected(entries)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaylistOptionsContent(
    playlist: PlaylistSnapshot,
    supportedOutputProfiles: Set<OutputProfile> = OutputProfile.entries.toSet(),
    onQueueSelected: (List<PlaylistEntrySnapshot>, OutputProfile, Int?) -> Unit
) {
    var selectedUrls by remember(playlist.pageUrl, playlist.entries.size) {
        mutableStateOf(playlist.entries.map { it.url }.toSet())
    }
    var filterQuery by remember(playlist.pageUrl) { mutableStateOf("") }
    var selectedProfile by remember(playlist.pageUrl) { mutableStateOf(OutputProfile.ORIGINAL) }
    var selectedBitrateKbps by remember(playlist.pageUrl) { mutableStateOf<Int?>(null) }

    val visibleEntries = remember(playlist.entries, filterQuery) {
        val trimmed = filterQuery.trim()
        if (trimmed.isEmpty()) playlist.entries
        else playlist.entries.filter { entry ->
            entry.title.contains(trimmed, ignoreCase = true) ||
                entry.uploader.contains(trimmed, ignoreCase = true) ||
                entry.album.contains(trimmed, ignoreCase = true)
        }
    }
    val visibleUrls = remember(visibleEntries) { visibleEntries.map { it.url }.toSet() }
    val allVisibleSelected = visibleUrls.isNotEmpty() && visibleUrls.all { it in selectedUrls }
    val chosenEntries = remember(playlist.entries, selectedUrls) {
        playlist.entries.filter { it.url in selectedUrls }
    }
    val batchProfiles = remember(supportedOutputProfiles) {
        listOf(
            OutputProfile.ORIGINAL,
            OutputProfile.AUDIO_MP3,
            OutputProfile.AUDIO_M4A,
            OutputProfile.AUDIO_OPUS
        ).filter { it == OutputProfile.ORIGINAL || it in supportedOutputProfiles }
    }
    val heroThumb = remember(playlist) {
        playlist.thumbUrl ?: playlist.entries.firstNotNullOfOrNull { it.thumbUrl }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playlist-sheet")
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(bottom = NovaSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = novaClayWell(),
                modifier = Modifier.size(56.dp)
            ) {
                RemoteThumbnail(
                    url = heroThumb,
                    fallbackSeed = playlist.pageUrl.ifBlank { playlist.title },
                    fallbackIcon = Icons.Rounded.MusicNote,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(NovaSpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOfNotNull(
                    playlist.artist.takeIf { it.isNotBlank() },
                    stringResource(R.string.playlist_sheet_tracks, playlist.entries.size)
                ).joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (playlist.entries.size > 10) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = novaClayWell(),
                border = BorderStroke(1.dp, novaGhostBorderColor()),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.playlist_filter_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = novaTextSecondary(),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (filterQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { filterQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.playlist_filter_clear),
                                    tint = novaTextSecondary(),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = novaPapaya()
                    ),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = novaPrimaryInk()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playlist-filter-input")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.playlist_sheet_tracks, visibleEntries.size),
                style = MaterialTheme.typography.bodySmall,
                color = novaTextSecondary()
            )
            TextButton(
                onClick = {
                    selectedUrls = if (allVisibleSelected) {
                        selectedUrls - visibleUrls
                    } else {
                        selectedUrls + visibleUrls
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("playlist-toggle-all")
            ) {
                Text(
                    text = stringResource(
                        if (allVisibleSelected) R.string.playlist_clear_all
                        else R.string.playlist_select_all
                    )
                )
            }
        }

        if (visibleEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.playlist_filtered_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaTextSecondary()
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 100.dp, max = 220.dp)
            ) {
                items(visibleEntries, key = { it.url }) { entry ->
                    val checked = entry.url in selectedUrls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedUrls = if (checked) {
                                    selectedUrls - entry.url
                                } else {
                                    selectedUrls + entry.url
                                }
                            }
                            .padding(vertical = NovaSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { nowChecked ->
                                selectedUrls = if (nowChecked) {
                                    selectedUrls + entry.url
                                } else {
                                    selectedUrls - entry.url
                                }
                            }
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = novaClayWell(),
                            modifier = Modifier.size(40.dp)
                        ) {
                            RemoteThumbnail(
                                url = entry.thumbUrl ?: playlist.thumbUrl,
                                fallbackSeed = entry.url,
                                fallbackIcon = Icons.Rounded.MusicNote,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.width(NovaSpacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOfNotNull(
                                entry.uploader.takeIf { it.isNotBlank() },
                                entry.album.takeIf { it.isNotBlank() },
                                entry.durationSec.takeIf { it > 0L }?.let { NovaFormatters.duration(it) }
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = novaTextSecondary(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (batchProfiles.size > 1) {
            NovaMicroCaptionText(text = stringResource(R.string.playlist_output_title))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
            ) {
                batchProfiles.forEach { profile ->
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
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("playlist-output-${profile.name}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                            modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs)
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = outputProfileLabel(profile),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        if (selectedProfile.isAudioOnly) {
            AudioBitrateChipFlow(
                profile = selectedProfile,
                selectedKbps = selectedBitrateKbps,
                onSelect = { selectedBitrateKbps = it },
                chipMinHeight = 40.dp,
                tagPrefix = "playlist-bitrate-"
            )
        }

        Button(
            onClick = {
                onQueueSelected(
                    chosenEntries,
                    selectedProfile,
                    selectedBitrateKbps.takeIf { selectedProfile.isAudioOnly }
                )
            },
            enabled = chosenEntries.isNotEmpty(),
            modifier = Modifier
                .testTag("playlist-queue-selected")
                .fillMaxWidth()
                .heightIn(min = 54.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = novaPapayaFill(),
                contentColor = novaPapayaInk()
            )
        ) {
            Text(
                text = stringResource(R.string.playlist_queue_selected, chosenEntries.size),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
