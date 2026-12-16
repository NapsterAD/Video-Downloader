package com.nova.downloader.feature.download

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.downloader.R
import com.nova.downloader.core.common.DownloadFormats
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.common.UrlValidator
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
import com.nova.downloader.core.designsystem.novaTextTertiary
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.SubtitleTrack
import com.nova.downloader.engine.conversion.ConversionBitrates
import com.nova.downloader.engine.extraction.MediaNames
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import java.util.Locale

/**
 * Sheet selection, hoisted out of the sheet's own composition.
 *
 * The sheet is removed from the tree while a stream preview owns the screen
 * (the player must not open behind a modal). Plain in-sheet `remember` state
 * would be discarded with it — the owner keeps this holder alive and hands it
 * back when the sheet returns.
 */
@Stable
class DownloadSheetSelection(
    initialIndex: Int = 0,
    initialUrls: Set<String> = emptySet(),
    initialShowAll: Boolean = false,
    initialOutputProfile: OutputProfile = OutputProfile.ORIGINAL,
    initialSubtitleUrl: String? = null,
    initialAudioBitrateKbps: Int? = null,
    initialBurnSubtitles: Boolean = false
) {
    var streamIndex by mutableIntStateOf(initialIndex)
    var selectedUrls by mutableStateOf(initialUrls)
    var showAll by mutableStateOf(initialShowAll)
    var outputProfileName by mutableStateOf(initialOutputProfile.name)
    var selectedSubtitleUrl by mutableStateOf(initialSubtitleUrl)
    var audioBitrateKbps by mutableStateOf(initialAudioBitrateKbps)
    var burnSubtitles by mutableStateOf(initialBurnSubtitles)
}

/** Structure-preserving saver for the hoisted selection. */
val DownloadSheetSelectionSaver = listSaver<DownloadSheetSelection, Any>(
    save = {
        listOf(
            it.streamIndex,
            it.selectedUrls.toList(),
            it.showAll,
            it.outputProfileName,
            it.selectedSubtitleUrl.orEmpty(),
            it.audioBitrateKbps ?: 0,
            it.burnSubtitles
        )
    },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        DownloadSheetSelection(
            initialIndex = saved[0] as Int,
            initialUrls = (saved[1] as List<String>).toSet(),
            initialShowAll = saved[2] as Boolean,
            initialOutputProfile = saved.getOrNull(3)?.toString()?.let { name ->
                runCatching { OutputProfile.valueOf(name) }.getOrNull()
            } ?: OutputProfile.ORIGINAL,
            initialSubtitleUrl = saved.getOrNull(4)?.toString()?.takeIf { it.isNotBlank() },
            initialAudioBitrateKbps = (saved.getOrNull(5) as? Int)?.takeIf { it != 0 },
            initialBurnSubtitles = (saved.getOrNull(6) as? Boolean) ?: false
        )
    }
)

/**
 * Redesigned download sheet: a media hero (poster + title), then horizontal
 * Audio and Video format tiles (format above, size below) and one lime CTA.
 *
 * No select-all / batch / hint copy: the sheet is a picker, not a dashboard.
 * Long-press a tile to preview that stream in the player (the preview
 * round-trip is preserved without adding an icon or a line of text).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadOptionsSheet(
    candidate: MediaCandidate,
    onDismiss: () -> Unit,
    onStart: (format: String, quality: String) -> Unit,
    onStartFormat: ((MediaFormat, String, String) -> Unit)? = null,
    onStartFormatProfile: ((MediaFormat, String, String, OutputProfile) -> Unit)? = null,
    onStartFormatOptions: ((MediaFormat, String, String, OutputProfile, Int?, SubtitleTrack?, Boolean) -> Unit)? = null,
    supportedOutputProfiles: Set<OutputProfile> = OutputProfile.entries.toSet(),
    onPreview: (MediaFormat) -> Unit = {},
    /** Hoisted selection, so a preview round-trip restores the full state. */
    selection: DownloadSheetSelection? = null,
    onStartSubtitle: ((SubtitleTrack, MediaCandidate) -> Unit)? = null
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
        DownloadOptionsContent(
            onStartFormat = onStartFormat,
            onStartFormatProfile = onStartFormatProfile,
            onStartFormatOptions = onStartFormatOptions,
            supportedOutputProfiles = supportedOutputProfiles,
            onPreview = onPreview,
            selection = selection,
            onStartSubtitle = onStartSubtitle,
            candidate = candidate,
            onStart = onStart
        )
    }
}

@Composable
fun DownloadOptionsContent(
    candidate: MediaCandidate,
    onStartFormat: ((MediaFormat, String, String) -> Unit)? = null,
    onStartFormatProfile: ((MediaFormat, String, String, OutputProfile) -> Unit)? = null,
    onStartFormatOptions: ((MediaFormat, String, String, OutputProfile, Int?, SubtitleTrack?, Boolean) -> Unit)? = null,
    supportedOutputProfiles: Set<OutputProfile> = OutputProfile.entries.toSet(),
    onPreview: (MediaFormat) -> Unit = {},
    /** Hoisted selection (see [DownloadSheetSelection]); created locally when null. */
    selection: DownloadSheetSelection? = null,
    onStartSubtitle: ((SubtitleTrack, MediaCandidate) -> Unit)? = null,
    /** Kept last so a trailing lambda still means "start this download". */
    onStart: (format: String, quality: String) -> Unit = { _, _ -> }
) {
    // Downloadable first, then best resolution, then highest audio bitrate.
    val streams = remember(candidate.formats, candidate.durationSec) {
        val sorted = candidate.formats.sortedWith(
            compareBy<MediaFormat> { it.isBlocked() }
                .thenByDescending { streamHeight(it) }
                .thenByDescending { streamBitrateKbps(it) }
                .thenBy { it.id }
        )
        val credible = sorted.filter { it.hasPlausibleSize(candidate.durationSec) }
        if (credible.isNotEmpty()) credible else sorted
    }
    val audioStreams = remember(streams) { streams.filter { isAudioStream(it) } }
    val videoStreams = remember(streams) { streams.filterNot { isAudioStream(it) } }
    val preferMusicDefault = remember(candidate.pageUrl, audioStreams, videoStreams) {
        (MediaUrlClassifier.isMusicSite(candidate.pageUrl) && audioStreams.any { !it.isBlocked() }) ||
            (videoStreams.isEmpty() && audioStreams.any { !it.isBlocked() })
    }
    val defaultBestStream = remember(streams, audioStreams, preferMusicDefault) {
        if (preferMusicDefault) {
            audioStreams.firstOrNull { !it.isBlocked() } ?: streams.firstOrNull { !it.isBlocked() }
        } else {
            streams.firstOrNull { !it.isBlocked() && it.hasPlausibleSize(candidate.durationSec) }
                ?: streams.firstOrNull { !it.isBlocked() }
        }
    }

    // Single-selection state. Music-site/audio-only links default to highest-bitrate audio;
    // video links default to highest resolution.
    val owned = remember(candidate.pageUrl) {
        DownloadSheetSelection(
            initialUrls = defaultBestStream?.url?.let { setOf(it) } ?: emptySet()
        )
    }
    val state = selection ?: owned
    val selectedUrl = state.selectedUrls.firstOrNull { url ->
        streams.any { it.url == url && !it.isBlocked() }
    }
    val chosenStream = streams.firstOrNull { it.url == selectedUrl && !it.isBlocked() }
        ?: defaultBestStream
        ?: streams.firstOrNull()

    val chosenContainer = chosenStream?.let {
        if (isHlsOrDash(it)) "HLS" else DownloadFormats.containerFor(it.mimeType)
    }
    val chosenQuality = chosenStream?.quality?.ifBlank { null }
        ?: stringResource(R.string.download_quality_original)
    val chosenTitle = chosenStream?.let { formatTitle(it) }
    val sizeLabel = chosenStream?.let(::sizeText)
    val displayTitle = candidate.title.trim().ifBlank {
        chosenStream?.pageTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: chosenStream?.url?.let(MediaNames::prettyName)?.takeIf { it.isNotBlank() }
            ?: UrlValidator.displayUrl(candidate.pageUrl)
    }
    val outputProfiles = remember(chosenStream?.mimeType, supportedOutputProfiles) {
        val candidates = if (chosenStream?.let(::isAudioStream) == true) {
            listOf(
                OutputProfile.ORIGINAL,
                OutputProfile.AUDIO_M4A,
                OutputProfile.AUDIO_MP3,
                OutputProfile.AUDIO_OPUS
            )
        } else {
            listOf(
                OutputProfile.ORIGINAL,
                OutputProfile.COMPATIBLE_MP4,
                OutputProfile.EFFICIENT_MP4,
                OutputProfile.AUDIO_M4A,
                OutputProfile.AUDIO_MP3,
                OutputProfile.AUDIO_OPUS
            )
        }
        candidates.filter { it == OutputProfile.ORIGINAL || it in supportedOutputProfiles }
    }
    val chosenOutputProfile = outputProfiles.firstOrNull {
        it.name == state.outputProfileName
    } ?: OutputProfile.ORIGINAL
    val effectiveSelectedBitrate = state.audioBitrateKbps
    val availableSubtitles = remember(candidate.subtitles, chosenStream?.subtitles) {
        (chosenStream?.subtitles.orEmpty() + candidate.subtitles)
            .distinctBy { it.url }
    }
    val chosenSubtitle = availableSubtitles.firstOrNull { it.url == state.selectedSubtitleUrl }
    val effectiveAudioBitrate = if (chosenOutputProfile.isAudioOnly) effectiveSelectedBitrate else null
    val effectiveBurnSubtitles = chosenSubtitle != null &&
        state.burnSubtitles &&
        !chosenOutputProfile.isAudioOnly
    // Large text: the CTA wraps to two lines instead of "Download Classic M…".
    val largeText = LocalDensity.current.fontScale > 1.5f

    fun select(format: MediaFormat) {
        state.selectedUrls = setOf(format.url)
        state.streamIndex = streams.indexOf(format)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .testTag("download-sheet")
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NovaSpacing.screenMargin)
                .padding(bottom = NovaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(NovaSpacing.lg)
        ) {
            MediaHero(candidate = candidate, displayTitle = displayTitle)

            if (audioStreams.isNotEmpty()) {
                FormatSection(
                    title = stringResource(R.string.download_section_audio),
                    testTag = "download-section-audio",
                    formats = audioStreams,
                    selectedUrl = chosenStream?.url,
                    onSelect = ::select,
                    onPreview = onPreview
                )
            }
            if (videoStreams.isNotEmpty()) {
                FormatSection(
                    title = stringResource(R.string.download_section_video),
                    testTag = "download-section-video",
                    formats = videoStreams,
                    selectedUrl = chosenStream?.url,
                    onSelect = ::select,
                    onPreview = onPreview
                )
            }

            OutputProfileSection(
                profiles = outputProfiles,
                selected = chosenOutputProfile,
                onSelect = { state.outputProfileName = it.name }
            )

            if (chosenOutputProfile.isAudioOnly) {
                AudioBitrateSection(
                    profile = chosenOutputProfile,
                    selectedKbps = effectiveSelectedBitrate,
                    sourceBitrateKbps = chosenStream?.let(::streamBitrateKbps) ?: 0,
                    onSelect = {
                        state.outputProfileName = chosenOutputProfile.name
                        state.audioBitrateKbps = it
                    }
                )
            }

            if (availableSubtitles.isNotEmpty()) {
                SubtitleSection(
                    subtitles = availableSubtitles,
                    selectedUrl = chosenSubtitle?.url,
                    allowBurnMode = !chosenOutputProfile.isAudioOnly,
                    burnIntoVideo = effectiveBurnSubtitles,
                    onSelect = { url -> state.selectedSubtitleUrl = url },
                    onToggleBurn = { burn -> state.burnSubtitles = burn }
                )
            }
        }

        Surface(
            color = novaCardPedestal(),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, novaGhostBorderColor()),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.md)
            ) {
                Button(
                    onClick = {
                        val picked = chosenStream ?: return@Button
                        if (picked.isBlocked()) return@Button
                        val format = chosenContainer ?: DownloadFormats.containerFor(picked.mimeType)
                        if (chosenSubtitle != null && !effectiveBurnSubtitles) {
                            onStartSubtitle?.invoke(chosenSubtitle, candidate)
                        }
                        when {
                            onStartFormatOptions != null -> onStartFormatOptions(
                                picked,
                                format,
                                chosenQuality,
                                chosenOutputProfile,
                                effectiveAudioBitrate,
                                chosenSubtitle,
                                effectiveBurnSubtitles
                            )
                            onStartFormatProfile != null -> onStartFormatProfile(
                                picked, format, chosenQuality, chosenOutputProfile
                            )
                            onStartFormat != null -> onStartFormat(picked, format, chosenQuality)
                            else -> onStart(format, chosenQuality)
                        }
                    },
                    enabled = chosenStream?.isBlocked() != true,
                    modifier = Modifier
                        .testTag("download-start")
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = novaPapayaFill(),
                        contentColor = novaPapayaInk()
                    )
                ) {
                    Text(
                        text = when {
                            chosenStream == null -> stringResource(R.string.download_cta_no_size)
                            chosenStream.isBlocked() -> preflightMessage(chosenStream.preflight!!.state)
                            effectiveBurnSubtitles -> stringResource(R.string.download_cta_burn_subtitles)
                            chosenOutputProfile == OutputProfile.AUDIO_M4A ->
                                stringResource(R.string.download_cta_convert_audio)
                            chosenOutputProfile == OutputProfile.AUDIO_MP3 ->
                                stringResource(R.string.download_cta_convert_mp3)
                            chosenOutputProfile == OutputProfile.AUDIO_OPUS ->
                                stringResource(R.string.download_cta_convert_opus)
                            chosenOutputProfile == OutputProfile.COMPATIBLE_MP4 ->
                                stringResource(R.string.download_cta_convert_compatible)
                            chosenOutputProfile == OutputProfile.EFFICIENT_MP4 ->
                                stringResource(R.string.download_cta_convert_efficient)
                            sizeLabel == null -> stringResource(
                                R.string.download_cta_title, chosenTitle.orEmpty()
                            )
                            else -> stringResource(
                                R.string.download_cta_title_size, chosenTitle.orEmpty(), sizeLabel
                            )
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun OutputProfileSection(
    profiles: List<OutputProfile>,
    selected: OutputProfile,
    onSelect: (OutputProfile) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
        NovaMicroCaptionText(
            text = stringResource(R.string.download_output_title),
            modifier = Modifier.testTag("download-output-title")
        )
        // The source tile and "Original" used to look like the same choice as
        // an "Audio MP3" re-encode. State the consequence once, plainly.
        Text(
            text = stringResource(R.string.download_output_help),
            style = MaterialTheme.typography.bodySmall,
            color = novaTextSecondary()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
        ) {
            profiles.forEach { profile ->
                OutputProfileChip(
                    profile = profile,
                    selected = profile == selected,
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun OutputProfileChip(
    profile: OutputProfile,
    selected: Boolean,
    onSelect: (OutputProfile) -> Unit
) {
    Surface(
        onClick = { onSelect(profile) },
        shape = CircleShape,
        color = if (selected) novaPapayaFill() else novaClayWell(),
        contentColor = if (selected) novaPapayaInk() else novaPrimaryInk(),
        border = BorderStroke(
            1.dp,
            if (selected) novaPapaya() else novaGhostBorderColor()
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .testTag("output-profile-${profile.name}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
            modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm)
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = when (profile) {
                    OutputProfile.ORIGINAL -> stringResource(R.string.download_output_original)
                    OutputProfile.COMPATIBLE_MP4 -> stringResource(R.string.download_output_compatible)
                    OutputProfile.EFFICIENT_MP4 -> stringResource(R.string.download_output_efficient)
                    OutputProfile.AUDIO_M4A -> stringResource(R.string.download_output_audio)
                    OutputProfile.AUDIO_MP3 -> stringResource(R.string.download_output_mp3)
                    OutputProfile.AUDIO_OPUS -> stringResource(R.string.download_output_opus)
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            if (profile == OutputProfile.ORIGINAL) {
                Text(
                    text = stringResource(R.string.download_output_no_reencode),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) novaPapayaInk() else novaTextTertiary()
                )
            }
        }
    }
}

@Composable
private fun AudioBitrateSection(
    profile: OutputProfile,
    selectedKbps: Int?,
    sourceBitrateKbps: Int,
    onSelect: (Int?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
        NovaMicroCaptionText(
            text = stringResource(R.string.download_bitrate_title),
            modifier = Modifier.testTag("download-bitrate-title")
        )
        AudioBitrateChipFlow(
            profile = profile,
            selectedKbps = selectedKbps,
            onSelect = onSelect
        )
        val targetKbps = selectedKbps?.takeIf { it > 0 }
        if (sourceBitrateKbps > 0) {
            val noteText = if (targetKbps != null && targetKbps > sourceBitrateKbps) {
                stringResource(
                    R.string.download_bitrate_upscale_note,
                    sourceBitrateKbps,
                    targetKbps
                )
            } else {
                stringResource(R.string.download_bitrate_source_note, sourceBitrateKbps)
            }
            Text(
                text = noteText,
                style = MaterialTheme.typography.labelSmall,
                color = novaTextSecondary(),
                modifier = Modifier.testTag("download-bitrate-source-note")
            )
        }
    }
}

@Composable
private fun SubtitleSection(
    subtitles: List<SubtitleTrack>,
    selectedUrl: String?,
    allowBurnMode: Boolean,
    burnIntoVideo: Boolean,
    onSelect: (String?) -> Unit,
    onToggleBurn: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
        NovaMicroCaptionText(
            text = stringResource(R.string.download_subtitles_title),
            modifier = Modifier.testTag("download-subtitles-title")
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
        ) {
            val noneSelected = selectedUrl == null
            Surface(
                onClick = { onSelect(null) },
                shape = CircleShape,
                color = if (noneSelected) novaPapayaFill() else novaClayWell(),
                contentColor = if (noneSelected) novaPapayaInk() else novaPrimaryInk(),
                border = BorderStroke(
                    1.dp,
                    if (noneSelected) novaPapaya() else novaGhostBorderColor()
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("download-subtitle-none")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm)
                ) {
                    Text(
                        text = stringResource(R.string.download_subtitles_none),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (noneSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
            subtitles.forEach { track ->
                val selected = selectedUrl == track.url
                Surface(
                    onClick = { onSelect(track.url) },
                    shape = CircleShape,
                    color = if (selected) novaPapayaFill() else novaClayWell(),
                    contentColor = if (selected) novaPapayaInk() else novaPrimaryInk(),
                    border = BorderStroke(
                        1.dp,
                        if (selected) novaPapaya() else novaGhostBorderColor()
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("download-subtitle-${track.languageTag.ifBlank { track.extension }}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                        modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm)
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = "${track.displayLanguage.ifBlank { track.languageTag }} · ${track.extension.uppercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
        if (selectedUrl != null && allowBurnMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
                listOf(false to R.string.download_subtitles_sidecar, true to R.string.download_subtitles_burn)
                    .forEach { (isBurn, labelRes) ->
                        val active = burnIntoVideo == isBurn
                        Surface(
                            onClick = { onToggleBurn(isBurn) },
                            shape = CircleShape,
                            color = if (active) novaPapayaFill() else novaClayWell(),
                            contentColor = if (active) novaPapayaInk() else novaPrimaryInk(),
                            border = BorderStroke(
                                1.dp,
                                if (active) novaPapaya() else novaGhostBorderColor()
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag(if (isBurn) "subtitle-mode-burn" else "subtitle-mode-sidecar")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                                modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs)
                            ) {
                                if (active) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
            }
        }
    }
}

/** Poster + real title. No metadata line: the sheet is a picker, not a spec sheet. */
@Composable
private fun MediaHero(candidate: MediaCandidate, displayTitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = NovaSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = novaClayWell(),
            modifier = Modifier.size(64.dp)
        ) {
            RemoteThumbnail(
                url = candidate.thumbUrl,
                fallbackSeed = candidate.pageUrl.ifBlank { candidate.title },
                fallbackIcon = if (
                    candidate.formats.isNotEmpty() &&
                    candidate.formats.all { isAudioStream(it) }
                ) {
                    Icons.Rounded.MusicNote
                } else {
                    Icons.Rounded.PlayArrow
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(NovaSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = displayTitle.ifBlank { stringResource(R.string.label_video) },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = novaPrimaryInk(),
                // Long real titles ("Big Buck Bunny 60fps 4K - Official …") get
                // five lines at large text; four still clipped "Short Film".
                maxLines = if (LocalDensity.current.fontScale > 1.5f) 5 else 2,
                overflow = TextOverflow.Ellipsis
            )
            val heroMeta = listOfNotNull(
                candidate.artist.takeIf { it.isNotBlank() },
                candidate.album.takeIf { it.isNotBlank() },
                candidate.releaseYear.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (heroMeta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = heroMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = novaTextSecondary(),
                    maxLines = if (LocalDensity.current.fontScale > 1.5f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("download-hero-meta")
                )
            }
        }
    }
}

/** One horizontal tier: micro-caption + scrollable format tiles. */
@Composable
private fun FormatSection(
    title: String,
    testTag: String,
    formats: List<MediaFormat>,
    selectedUrl: String?,
    onSelect: (MediaFormat) -> Unit,
    onPreview: (MediaFormat) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
        NovaMicroCaptionText(
            text = title,
            modifier = Modifier.testTag(testTag)
        )
        // At 200% text a horizontal row leaves the next tile half off-screen
        // ("720p M…"), which reads as clipped. Wrap every tile instead; the
        // sheet already scrolls vertically. Normal scale keeps the carousel
        // and starts it on the selected format.
        if (LocalDensity.current.fontScale > 1.5f) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
            ) {
                formats.forEach { format ->
                    FormatTile(
                        format = format,
                        selected = format.url == selectedUrl,
                        onClick = { onSelect(format) },
                        onPreview = { onPreview(format) }
                    )
                }
            }
        } else {
            val initialIndex = formats
                .indexOfFirst { it.url == selectedUrl }
                .coerceAtLeast(0)
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = initialIndex
            )
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                contentPadding = PaddingValues(end = NovaSpacing.xs)
            ) {
                items(formats, key = { "${it.id}|${it.url}" }) { format ->
                    FormatTile(
                        format = format,
                        selected = format.url == selectedUrl,
                        onClick = { onSelect(format) },
                        onPreview = { onPreview(format) }
                    )
                }
            }
        }
    }
}

/**
 * Small selectable tile: format above, size below. A selected tile gets the
 * lime border + wash and a check; a blocked (DRM/live) tile is dimmed, shows
 * a lock, and cannot be picked. Long-press previews the stream.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FormatTile(
    format: MediaFormat,
    selected: Boolean,
    onClick: () -> Unit,
    onPreview: () -> Unit
) {
    val blocked = format.isBlocked()
    val title = formatTitle(format)
    val size = sizeText(format)
    // Tiles grow with the user's text scale so "1080p MP4" + its size never
    // ellipsize; capped so a 2× scale does not turn the row into one tile.
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) novaPapaya().copy(alpha = 0.12f) else novaClayWell(),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) novaPapaya() else novaGhostBorderColor()
        ),
        modifier = Modifier
            .width((124 * scale).dp)
            .heightIn(min = (78 * scale).dp)
            .alpha(if (blocked) 0.55f else 1f)
            .testTag("format-tile-${format.url.hashCode()}")
            .combinedClickable(
                enabled = !blocked,
                onClick = onClick,
                onLongClick = onPreview
            )
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = novaPrimaryInk(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = when {
                        size == null && isAudioStream(format) ->
                            stringResource(R.string.download_format_audio_copy)
                        size == null -> stringResource(R.string.download_size_unknown)
                        isAudioStream(format) -> stringResource(
                            R.string.download_meta_join,
                            size,
                            stringResource(R.string.download_format_audio_copy)
                        )
                        else -> size
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = novaTextSecondary(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isAudioStream(format)) {
                    val kbps = streamBitrateKbps(format)
                    if (kbps > 0) {
                        Text(
                            text = stringResource(R.string.download_bitrate_kbps, kbps),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = novaTextTertiary(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (selected && !blocked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = novaPapaya(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(NovaSpacing.xs)
                        .size(14.dp)
                )
            }
            if (blocked) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = novaTextTertiary(),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(NovaSpacing.xs)
                        .size(12.dp)
                )
            }
        }
    }
}

/** Format label for a tile: "1080p MP4", "Adaptive HLS", "Classic MP3". */
@Composable
private fun formatTitle(format: MediaFormat): String {
    if (isAudioStream(format)) return audioTierTitle(format)
    val container = when {
        format.mimeType.contains("dash", ignoreCase = true) -> "DASH"
        isHlsOrDash(format) -> "HLS"
        else -> DownloadFormats.containerFor(format.mimeType)
    }
    val quality = format.quality.ifBlank { stringResource(R.string.download_quality_original) }
    return "$quality $container"
}

@Composable
private fun preflightMessage(state: ManifestPreflightState): String = when (state) {
    ManifestPreflightState.PENDING -> stringResource(R.string.download_preflight_checking)
    ManifestPreflightState.DRM_PROTECTED -> stringResource(R.string.download_preflight_drm)
    ManifestPreflightState.LIVE_STREAM -> stringResource(R.string.download_preflight_live)
    ManifestPreflightState.UNSUPPORTED_ENCRYPTION -> stringResource(R.string.download_preflight_unsupported_encryption)
    ManifestPreflightState.MALFORMED -> stringResource(R.string.download_preflight_malformed)
    ManifestPreflightState.EXTERNAL_AUDIO_REQUIRED -> stringResource(R.string.download_preflight_external_audio)
    ManifestPreflightState.DOWNLOADABLE_VOD -> ""
}

private fun MediaFormat.isBlocked(): Boolean = preflight?.isBlocked == true

/** Audio tier label ("Classic MP3", "HQ Opus", "Lossless FLAC", "Fast M4A"). */
@Composable
private fun audioTierTitle(format: MediaFormat): String {
    val mime = format.mimeType.lowercase(Locale.ROOT)
    val res = when {
        mime.contains("mpeg") || mime.contains("mp3") -> R.string.download_tier_mp3
        mime.contains("opus") || mime.contains("webm") -> R.string.download_tier_opus
        mime.contains("flac") -> R.string.download_tier_flac
        mime.contains("ogg") || mime.contains("vorbis") -> R.string.download_tier_ogg
        else -> R.string.download_tier_m4a
    }
    return stringResource(res)
}

private fun isHlsOrDash(format: MediaFormat): Boolean =
    format.mimeType.contains("mpegurl", true) || format.mimeType.contains("dash", true)

/**
 * Minimum believable size for a media file: a 842-byte "MP4" is a server
 * error body or a redirect stub. When the candidate's duration is known, a
 * size that implies under [MIN_BYTES_PER_SECOND] is also impossible (Vimeo's
 * 81.9 KB "original" for a 1:02 video). These formats are never chosen and
 * are hidden unless every format is that implausible.
 */
private const val MIN_PLAUSIBLE_MEDIA_BYTES = 4_096L
private const val MIN_BYTES_PER_SECOND = 2_048L

private fun MediaFormat.hasPlausibleSize(durationSec: Long): Boolean {
    val size = contentLength ?: return true
    if (size <= 0L) return true
    if (size < MIN_PLAUSIBLE_MEDIA_BYTES) return false
    return durationSec <= 0L || size / durationSec >= MIN_BYTES_PER_SECOND
}

/** Sizes with "~" for manifest estimates — never false precision. */
private fun sizeText(format: MediaFormat): String? =
    format.contentLength?.takeIf { it > 0 }?.let { size ->
        (if (format.isEstimate) "~" else "") + NovaFormatters.bytes(size)
    }

private fun isAudioStream(format: MediaFormat): Boolean =
    format.mimeType.trim().lowercase(Locale.ROOT).startsWith("audio/")

private val QUALITY_HEIGHT_PATTERN = Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE)
private val AUDIO_BITRATE_PATTERN = Regex("""(\d{2,4})\s*k(?:bps)?""", RegexOption.IGNORE_CASE)

private fun streamHeight(format: MediaFormat): Int =
    QUALITY_HEIGHT_PATTERN.find(format.quality)?.groupValues?.get(1)?.toIntOrNull() ?: 0

private fun streamBitrateKbps(format: MediaFormat): Int =
    AUDIO_BITRATE_PATTERN.find(format.label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
