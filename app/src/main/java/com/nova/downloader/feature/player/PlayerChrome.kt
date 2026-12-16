@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nova.downloader.feature.player

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.ui.AspectRatioFrameLayout
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaDarkTextSecondary
import com.nova.downloader.core.designsystem.NovaMediaDivider
import com.nova.downloader.core.designsystem.NovaMediaGlass
import com.nova.downloader.core.designsystem.NovaMediaGlassBorder
import com.nova.downloader.core.designsystem.NovaMediaInk
import com.nova.downloader.core.designsystem.NovaMediaStage
import com.nova.downloader.core.designsystem.NovaMediaTrack
import com.nova.downloader.core.designsystem.NovaPlayerErrorInk
import com.nova.downloader.core.designsystem.NovaPlayerSheet
import com.nova.downloader.core.designsystem.NovaPlayerTextMuted
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.model.LibraryItem
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One selectable audio or subtitle rendition exposed by the current media.
 * [group] is the Media3 track group the override is built from; [id] is only
 * stable for the lifetime of that track list and is used by the UI.
 */
internal data class PlayerTrackOption(
    val id: String,
    val group: TrackGroup,
    val trackIndex: Int,
    val label: String
)

/** How the video surface maps the frame into the player window. */
internal enum class PlayerAspectMode(@param:StringRes val labelRes: Int, val resizeMode: Int) {
    FIT(R.string.player_aspect_fit, AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL(R.string.player_aspect_fill, AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM(R.string.player_aspect_zoom, AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

    fun next(): PlayerAspectMode = values()[(ordinal + 1) % values().size]
}

/** The queue slice around the currently open item. */
internal data class PlayerQueueWindow(
    val previous: LibraryItem?,
    val next: LibraryItem?,
    val upNext: List<LibraryItem>
)

/**
 * Pure queue projection: previous/next and Up next always come from the same
 * recent-first list the Library renders, and an item that is not in the list
 * (a preview or a Vault row) gets no neighbours at all.
 */
internal fun queueWindow(queue: List<LibraryItem>, currentId: String): PlayerQueueWindow {
    val index = queue.indexOfFirst { it.id == currentId }
    if (index < 0) return PlayerQueueWindow(null, null, emptyList())
    return PlayerQueueWindow(
        previous = queue.getOrNull(index - 1),
        next = queue.getOrNull(index + 1),
        upNext = queue.drop(index + 1)
    )
}

/**
 * Display label for a Media3 rendition. Prefer the container's label, then the
 * language tag, and only then a positional fallback so an unlabeled track is
 * still selectable instead of being an empty row.
 */
internal fun trackOptionLabel(format: Format, index: Int): String {
    val label = format.label?.trim().orEmpty()
    if (label.isNotEmpty()) return label
    val language = format.language?.trim().orEmpty()
    if (language.isNotEmpty()) return language.uppercase()
    return "Track ${index + 1}"
}

/**
 * Flattens the supported Media3 renditions of [type] into stable UI options.
 * The id combines the track group id and the track index, so the selected row
 * survives the ordinary `onTracksChanged` re-emission that follows a bind.
 */
internal fun trackOptions(tracks: Tracks, type: Int): List<PlayerTrackOption> {
    val options = mutableListOf<PlayerTrackOption>()
    tracks.groups.forEach { group ->
        if (group.type != type || !group.isSupported) return@forEach
        for (index in 0 until group.length) {
            val format = group.getTrackFormat(index)
            val groupId = group.mediaTrackGroup.id ?: group.mediaTrackGroup.hashCode().toString()
            options += PlayerTrackOption(
                id = "$groupId:$index",
                group = group.mediaTrackGroup,
                trackIndex = index,
                label = trackOptionLabel(format, index)
            )
        }
    }
    return options
}

/**
 * Resolves the UI option id for an explicitly overridden track of [type], or
 * null when the track type is disabled or left on automatic selection.
 */
internal fun selectedTrackOptionId(
    tracks: Tracks,
    parameters: TrackSelectionParameters,
    type: Int
): String? {
    if (parameters.disabledTrackTypes.contains(type)) return null
    val hasOverride = parameters.overrides.values.any { it.type == type }
    if (!hasOverride) return null
    tracks.groups.forEach { group ->
        if (group.type != type || !group.isSupported) return@forEach
        for (index in 0 until group.length) {
            if (group.isTrackSelected(index)) {
                val groupId = group.mediaTrackGroup.id ?: group.mediaTrackGroup.hashCode().toString()
                return "$groupId:$index"
            }
        }
    }
    return null
}

private val PlayerTopScrim = Brush.verticalGradient(
    listOf(NovaMediaStage.copy(alpha = 0.78f), Color.Transparent)
)
private val PlayerBottomScrim = Brush.verticalGradient(
    listOf(Color.Transparent, NovaMediaStage.copy(alpha = 0.92f))
)
internal val PlayerGlass = NovaMediaGlass
internal val PlayerGlassBorder = NovaMediaGlassBorder
private val PlayerTextMuted = NovaPlayerTextMuted
internal val PlayerTextSecondary = NovaDarkTextSecondary
internal val PlayerSheet = NovaPlayerSheet
private val PlayerSheetDivider = NovaMediaDivider
internal val PlayerErrorInk = NovaPlayerErrorInk

/**
 * The full transport overlay used over a full-bleed video surface (landscape
 * on phones, and any window where the video owns the screen).
 *
 * The new controls are opt-in through defaults so the screen's Robolectric
 * chrome tests keep exercising the stable core: play, seek, speed, audio-only,
 * rotate and the overflow actions. [showAdvancedActions] adds the design-pass
 * controls (aspect, PiP, lock, brightness/volume rails, previous/next).
 */
@Composable
internal fun PlayerControlsOverlay(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    isVideo: Boolean,
    audioOnly: Boolean,
    isPrivate: Boolean,
    showTransport: Boolean,
    canShare: Boolean,
    canRename: Boolean,
    canDelete: Boolean,
    visible: Boolean,
    interactionTick: Int,
    onInteraction: () -> Unit,
    onHide: () -> Unit,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onToggleAudioOnly: () -> Unit,
    onRotate: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    aspectMode: PlayerAspectMode = PlayerAspectMode.FIT,
    loopEnabled: Boolean = false,
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    brightness: Float = 0.5f,
    volume: Float = 0.5f,
    showAdvancedActions: Boolean = false,
    canPictureInPicture: Boolean = false,
    queueCount: Int = 0,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onOpenOptions: () -> Unit = {},
    onOpenQueue: () -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onCycleAspect: () -> Unit = {},
    onPictureInPicture: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    val seekLabel = stringResource(R.string.player_seek)
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(
        visible,
        isPlaying,
        scrubMs,
        overflowOpen,
        speedOpen,
        interactionTick
    ) {
        if (!visible || !isPlaying || scrubMs != null || overflowOpen || speedOpen) {
            return@LaunchedEffect
        }
        delayChromeAutoHide()
        onHide()
    }

    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(160)),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(220)),
        modifier = modifier.fillMaxSize()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compactWidth = maxWidth < 480.dp
            val railHeight = (maxHeight * 0.34f).coerceIn(104.dp, 180.dp)
            val topActionGap = if (compactWidth) NovaSpacing.xs else NovaSpacing.sm
            val transportGap = if (compactWidth) 10.dp else 18.dp
            val transportButtonSize = if (compactWidth) 48.dp else 52.dp
            val transportIconSize = if (compactWidth) 24.dp else 28.dp
            val playButtonSize = if (compactWidth) 64.dp else 76.dp
            val playIconSize = if (compactWidth) 32.dp else 38.dp
            // The audio stage renders its own artwork/title block. A centered
            // transport row used to sit on top of that title on 640-800dp
            // phones, so for audio the transport joins the bottom cluster
            // above the seek bar and the header keeps only navigation/actions.
            val audioStage = !isVideo || audioOnly

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .align(Alignment.TopCenter)
                    .background(PlayerTopScrim)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .align(Alignment.BottomCenter)
                    .background(PlayerBottomScrim)
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tag = "player-back",
                    onClick = {
                        onInteraction()
                        onBack()
                    }
                )
                if (!audioStage) {
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(horizontal = NovaSpacing.md)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = NovaMediaInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = PlayerTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (isPrivate) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.vault_title),
                        tint = PlayerTextSecondary,
                        modifier = Modifier
                            .padding(horizontal = NovaSpacing.xs)
                            .size(18.dp)
                    )
                }
                if (queueCount > 0) {
                    PlayerGlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = stringResource(R.string.player_queue),
                        tag = "player-queue",
                        onClick = {
                            onInteraction()
                            onOpenQueue()
                        }
                    )
                    Spacer(Modifier.width(topActionGap))
                }
                if (showAdvancedActions) {
                    PlayerGlassIconButton(
                        icon = Icons.Rounded.Subtitles,
                        contentDescription = stringResource(R.string.player_subtitles),
                        tag = "player-subtitles",
                        onClick = {
                            onInteraction()
                            onOpenOptions()
                        }
                    )
                    Spacer(Modifier.width(topActionGap))
                    PlayerGlassIconButton(
                        icon = Icons.Rounded.Audiotrack,
                        contentDescription = stringResource(R.string.player_audio_track),
                        tag = "player-audio-tracks",
                        onClick = {
                            onInteraction()
                            onOpenOptions()
                        }
                    )
                    Spacer(Modifier.width(topActionGap))
                }
                PlayerOverflowButton(
                    canShare = canShare,
                    canRename = canRename,
                    canDelete = canDelete,
                    onInteraction = onInteraction,
                    onShare = onShare,
                    onRename = onRename,
                    onDelete = onDelete,
                    onMenuOpenChange = { overflowOpen = it }
                )
            }

            if (showTransport) {
                if (showAdvancedActions && !compactWidth) {
                    if (isVideo) {
                        PlayerSideRail(
                            icon = Icons.Rounded.Brightness6,
                            contentDescription = stringResource(R.string.player_brightness),
                            level = brightness,
                            tag = "player-brightness",
                            railHeight = railHeight,
                            onInteraction = onInteraction,
                            onLevelChange = onBrightnessChange,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                                )
                                .padding(start = NovaSpacing.sm)
                        )
                    }
                    PlayerSideRail(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(R.string.player_volume),
                        level = volume,
                        tag = "player-volume",
                        railHeight = railHeight,
                        onInteraction = onInteraction,
                        onLevelChange = onVolumeChange,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                            .padding(end = NovaSpacing.sm)
                    )
                }

                val transportRow: @Composable () -> Unit = {
                    Row(
                        modifier = if (audioStage) {
                            Modifier
                        } else {
                            Modifier.align(Alignment.Center)
                        },
                        horizontalArrangement = Arrangement.spacedBy(transportGap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrevious) {
                            PlayerTransportButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.player_previous),
                                tag = "player-prev",
                                size = transportButtonSize,
                                iconSize = transportIconSize,
                                onClick = {
                                    onInteraction()
                                    onPrevious()
                                }
                            )
                        }
                        PlayerTransportButton(
                            icon = Icons.Rounded.Replay10,
                            contentDescription = stringResource(R.string.player_rewind_10),
                            tag = "player-rewind",
                            size = transportButtonSize,
                            iconSize = transportIconSize,
                            onClick = {
                                onInteraction()
                                onSeekBy(-SEEK_STEP_MS)
                            }
                        )
                        PlayerPlayPauseButton(
                            isPlaying = isPlaying,
                            isBuffering = isBuffering,
                            size = playButtonSize,
                            iconSize = playIconSize,
                            onClick = {
                                onInteraction()
                                onTogglePlay()
                            }
                        )
                        PlayerTransportButton(
                            icon = Icons.Rounded.Forward10,
                            contentDescription = stringResource(R.string.player_forward_10),
                            tag = "player-forward",
                            size = transportButtonSize,
                            iconSize = transportIconSize,
                            onClick = {
                                onInteraction()
                                onSeekBy(SEEK_STEP_MS)
                            }
                        )
                        if (hasNext) {
                            PlayerTransportButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.player_next),
                                tag = "player-next",
                                size = transportButtonSize,
                                iconSize = transportIconSize,
                                onClick = {
                                    onInteraction()
                                    onNext()
                                }
                            )
                        }
                    }
                }
                if (!audioStage) {
                    transportRow()
                }

                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = NovaSpacing.lg, vertical = NovaSpacing.sm)
                ) {
                    if (audioStage) {
                        // Audio keeps the transport in the bottom cluster so
                        // the stage title is never covered by centered chrome.
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            transportRow()
                        }
                        Spacer(Modifier.height(NovaSpacing.xs))
                    }
                    if (durationMs > 0L) {
                        val shownMs = scrubMs ?: positionMs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = playerClock(shownMs),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = NovaMediaInk.copy(alpha = 0.86f),
                                maxLines = 1
                            )
                            Spacer(Modifier.width(NovaSpacing.md))
                            NovaSeekBar(
                                value = shownMs.toFloat()
                                    .coerceIn(0f, durationMs.toFloat()),
                                valueRange = 0f..durationMs.toFloat(),
                                onValueChange = { value ->
                                    scrubMs = value.toLong()
                                    onInteraction()
                                },
                                onValueChangeFinished = {
                                    val target = scrubMs ?: positionMs
                                    scrubMs = null
                                    onSeekTo(target)
                                    onInteraction()
                                },
                                modifier = Modifier.weight(1f),
                                tag = "player-seek",
                                description = seekLabel
                            )
                            Spacer(Modifier.width(NovaSpacing.md))
                            Text(
                                text = playerClock(durationMs),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = PlayerTextMuted,
                                maxLines = 1
                            )
                        }
                    } else if (positionMs > 0L) {
                        Text(
                            text = playerClock(positionMs),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = NovaMediaInk.copy(alpha = 0.86f),
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = NovaSpacing.xs)
                        )
                    }

                    PlayerBottomControlsRow(
                        compactWidth = compactWidth,
                        speed = speed,
                        speedOpen = speedOpen,
                        onSpeedOpenChange = { speedOpen = it },
                        onSpeedSelected = onSpeedSelected,
                        showAdvancedActions = showAdvancedActions,
                        isVideo = isVideo,
                        audioOnly = audioOnly,
                        aspectMode = aspectMode,
                        canPictureInPicture = canPictureInPicture,
                        onInteraction = onInteraction,
                        onCycleAspect = onCycleAspect,
                        onToggleAudioOnly = onToggleAudioOnly,
                        onRotate = onRotate,
                        onPictureInPicture = onPictureInPicture,
                        onToggleLock = onToggleLock
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerBottomControlsRow(
    compactWidth: Boolean,
    speed: Float,
    speedOpen: Boolean,
    onSpeedOpenChange: (Boolean) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    showAdvancedActions: Boolean,
    isVideo: Boolean,
    audioOnly: Boolean,
    aspectMode: PlayerAspectMode,
    canPictureInPicture: Boolean,
    onInteraction: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onRotate: () -> Unit,
    onPictureInPicture: () -> Unit,
    onToggleLock: () -> Unit
) {
    val rowModifier = if (compactWidth) {
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = if (compactWidth) Arrangement.spacedBy(NovaSpacing.sm) else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerSpeedPill(
            speed = speed,
            speedOpen = speedOpen,
            onOpenChange = onSpeedOpenChange,
            onSpeedSelected = onSpeedSelected,
            onInteraction = onInteraction
        )
        if (showAdvancedActions && isVideo) {
            if (!compactWidth) Spacer(Modifier.width(NovaSpacing.sm))
            PlayerGlassChip(
                text = stringResource(aspectMode.labelRes),
                tag = "player-aspect",
                selected = aspectMode != PlayerAspectMode.FIT,
                onClick = {
                    onInteraction()
                    onCycleAspect()
                }
            )
        }
        if (!compactWidth) Spacer(Modifier.weight(1f))
        if (isVideo) {
            PlayerGlassIconButton(
                icon = if (audioOnly) {
                    Icons.Rounded.Videocam
                } else {
                    Icons.Rounded.Headphones
                },
                contentDescription = stringResource(
                    if (audioOnly) R.string.player_watch_video
                    else R.string.player_audio_only
                ),
                tag = "player-audio-mode",
                tint = if (audioOnly) NovaPapaya else NovaMediaInk,
                onClick = {
                    onInteraction()
                    onToggleAudioOnly()
                }
            )
            if (!compactWidth) Spacer(Modifier.width(NovaSpacing.sm))
        }
        PlayerGlassIconButton(
            icon = Icons.Rounded.ScreenRotation,
            contentDescription = stringResource(R.string.player_rotate),
            tag = "player-rotate",
            onClick = {
                onInteraction()
                onRotate()
            }
        )
        if (showAdvancedActions) {
            if (isVideo && !audioOnly) {
                if (!compactWidth) Spacer(Modifier.width(NovaSpacing.sm))
                PlayerGlassIconButton(
                    icon = Icons.Rounded.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.player_pip),
                    tag = "player-pip",
                    enabled = canPictureInPicture,
                    onClick = {
                        onInteraction()
                        onPictureInPicture()
                    }
                )
            }
            if (!compactWidth) Spacer(Modifier.width(NovaSpacing.sm))
            PlayerGlassIconButton(
                icon = Icons.Rounded.Lock,
                contentDescription = stringResource(R.string.player_lock),
                tag = "player-lock",
                onClick = {
                    onInteraction()
                    onToggleLock()
                }
            )
        }
    }
}

/**
 * Portrait playback stage: the video sits in a 16:9 box at the top and the
 * information/queue panel scrolls underneath it. This overlay only owns the
 * chrome drawn on the video itself.
 */
@Composable
internal fun PlayerPortraitVideoChrome(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPrivate: Boolean,
    canShare: Boolean,
    canRename: Boolean,
    canDelete: Boolean,
    visible: Boolean,
    interactionTick: Int,
    onInteraction: () -> Unit,
    onHide: () -> Unit,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onRotate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    val seekLabel = stringResource(R.string.player_seek)
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(visible, isPlaying, scrubMs, overflowOpen, interactionTick) {
        if (!visible || !isPlaying || scrubMs != null || overflowOpen) {
            return@LaunchedEffect
        }
        delayChromeAutoHide()
        onHide()
    }

    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(160)),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(220)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .align(Alignment.TopCenter)
                    .background(PlayerTopScrim)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .align(Alignment.BottomCenter)
                    .background(PlayerBottomScrim)
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tag = "portrait-back",
                    onClick = {
                        onInteraction()
                        onBack()
                    }
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = NovaSpacing.md)
                ) {
                    Text(
                        text = stringResource(R.string.player_title),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = NovaMediaInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isPrivate) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.vault_title),
                        tint = PlayerTextSecondary,
                        modifier = Modifier
                            .padding(horizontal = NovaSpacing.xs)
                            .size(18.dp)
                    )
                }
                PlayerOverflowButton(
                    canShare = canShare,
                    canRename = canRename,
                    canDelete = canDelete,
                    onInteraction = onInteraction,
                    onShare = onShare,
                    onRename = onRename,
                    onDelete = onDelete,
                    onMenuOpenChange = { overflowOpen = it }
                )
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerTransportButton(
                    icon = Icons.Rounded.Replay10,
                    contentDescription = stringResource(R.string.player_rewind_10),
                    tag = "portrait-rewind",
                    size = 48.dp,
                    iconSize = 24.dp,
                    onClick = {
                        onInteraction()
                        onSeekBy(-SEEK_STEP_MS)
                    }
                )
                PlayerPlayPauseButton(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    size = 56.dp,
                    iconSize = 30.dp,
                    onClick = {
                        onInteraction()
                        onTogglePlay()
                    },
                    tag = "portrait-play-pause"
                )
                PlayerTransportButton(
                    icon = Icons.Rounded.Forward10,
                    contentDescription = stringResource(R.string.player_forward_10),
                    tag = "portrait-forward",
                    size = 48.dp,
                    iconSize = 24.dp,
                    onClick = {
                        onInteraction()
                        onSeekBy(SEEK_STEP_MS)
                    }
                )
            }

            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (durationMs > 0L) {
                    val shownMs = scrubMs ?: positionMs
                    Text(
                        text = playerClock(shownMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = NovaMediaInk.copy(alpha = 0.86f),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(NovaSpacing.md))
                    NovaSeekBar(
                        value = shownMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                        valueRange = 0f..durationMs.toFloat(),
                        onValueChange = { value ->
                            scrubMs = value.toLong()
                            onInteraction()
                        },
                        onValueChangeFinished = {
                            val target = scrubMs ?: positionMs
                            scrubMs = null
                            onSeekTo(target)
                            onInteraction()
                        },
                        modifier = Modifier.weight(1f),
                        tag = "portrait-seek",
                        description = seekLabel
                    )
                    Spacer(Modifier.width(NovaSpacing.md))
                    Text(
                        text = playerClock(durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = PlayerTextMuted,
                        maxLines = 1
                    )
                } else {
                    if (positionMs > 0L) {
                        Text(
                            text = playerClock(positionMs),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = NovaMediaInk.copy(alpha = 0.86f),
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(NovaSpacing.sm))
                PlayerGlassIconButton(
                    icon = Icons.Rounded.Fullscreen,
                    contentDescription = stringResource(R.string.player_rotate),
                    tag = "portrait-rotate",
                    onClick = {
                        onInteraction()
                        onRotate()
                    }
                )
            }
        }
    }
}

/**
 * The information panel below the portrait video: title, four quick actions
 * and the Library's upcoming rows. It stays outside the auto-hiding video
 * chrome so a paused viewer can still read what is next.
 */
@Composable
internal fun PlayerPortraitInfo(
    title: String,
    subtitle: String,
    speed: Float,
    loopEnabled: Boolean,
    subtitleValue: String,
    audioValue: String,
    upNext: List<LibraryItem>,
    showQueue: Boolean,
    onOpenOptions: () -> Unit,
    onToggleLoop: () -> Unit,
    onPlayItem: (LibraryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale
    val quickActions = listOf(
        QuickActionSpec(
            icon = Icons.Rounded.Speed,
            label = stringResource(R.string.player_quick_speed),
            value = stringResource(R.string.player_speed_x, speedLabel(speed)),
            tag = "portrait-speed",
            selected = false,
            onClick = onOpenOptions
        ),
        QuickActionSpec(
            icon = Icons.Rounded.Subtitles,
            label = stringResource(R.string.player_quick_subtitles),
            value = subtitleValue,
            tag = "portrait-subtitles",
            selected = false,
            onClick = onOpenOptions
        ),
        QuickActionSpec(
            icon = Icons.Rounded.Audiotrack,
            label = stringResource(R.string.player_quick_audio),
            value = audioValue,
            tag = "portrait-audio",
            selected = false,
            onClick = onOpenOptions
        ),
        QuickActionSpec(
            icon = Icons.Rounded.Repeat,
            label = stringResource(R.string.player_quick_loop),
            value = stringResource(
                if (loopEnabled) R.string.player_on else R.string.player_off
            ),
            tag = "portrait-loop",
            selected = loopEnabled,
            onClick = onToggleLoop
        )
    )
    val columns = if (fontScale >= 1.5f) 2 else 4
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                )
            )
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.lg, bottom = NovaSpacing.sectionGap)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = NovaMediaInk,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(NovaSpacing.xs))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = PlayerTextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(NovaSpacing.xl))

        Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
            quickActions.chunked(columns).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    rowActions.forEach { action ->
                        PlayerQuickAction(
                            icon = action.icon,
                            label = action.label,
                            value = action.value,
                            tag = action.tag,
                            modifier = Modifier.weight(1f),
                            selected = action.selected,
                            onClick = action.onClick
                        )
                    }
                }
            }
        }

        if (showQueue) {
            Spacer(Modifier.height(NovaSpacing.sectionGap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_up_next),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = NovaMediaInk,
                    modifier = Modifier.weight(1f)
                )
                if (upNext.isNotEmpty()) {
                    Text(
                        text = upNext.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = PlayerTextMuted
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            if (upNext.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_up_next_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayerTextMuted
                )
            } else {
                upNext.take(8).forEach { queued ->
                    PlayerQueueRow(item = queued, onClick = { onPlayItem(queued) })
                    Spacer(Modifier.height(NovaSpacing.sm))
                }
            }
        }
    }
}

@Composable
private fun PlayerQueueRow(
    item: LibraryItem,
    selected: Boolean = false,
    tag: String = "portrait-up-next-row",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) NovaPapaya.copy(alpha = 0.14f)
                else NovaMediaInk.copy(alpha = 0.06f)
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) NovaPapaya.copy(alpha = 0.6f) else PlayerSheetDivider,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(NovaSpacing.md)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Same neutral media-well language as the Library: the artwork slot
        // never competes with the one lime marker on the selected row.
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (selected) NovaPapaya.copy(alpha = 0.10f)
                    else NovaMediaInk.copy(alpha = 0.08f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.isAudio) {
                    Icons.Rounded.Audiotrack
                } else {
                    Icons.Rounded.PlayArrow
                },
                contentDescription = null,
                tint = if (selected) NovaPapaya else PlayerTextMuted,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(NovaSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = NovaMediaInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    R.string.player_meta_line,
                    stringResource(
                        when {
                            selected -> R.string.player_queue_now_playing
                            item.isAudio -> R.string.filter_audio
                            else -> R.string.label_video
                        }
                    ),
                    NovaFormatters.bytes(item.sizeBytes)
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) NovaPapaya else PlayerTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (selected) NovaPapaya else PlayerTextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

private data class QuickActionSpec(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val tag: String,
    val selected: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun PlayerQuickAction(
    icon: ImageVector,
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) NovaPapaya.copy(alpha = 0.16f)
                else NovaMediaInk.copy(alpha = 0.06f)
            )
            .border(
                width = 1.dp,
                color = if (selected) NovaPapaya.copy(alpha = 0.55f) else PlayerSheetDivider,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = NovaSpacing.md, horizontal = NovaSpacing.xs)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) NovaPapaya else PlayerTextSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(NovaSpacing.sm))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PlayerTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = NovaMediaInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Full queue for the immersive player: the same recent-first Library order the
 * queue window and portrait Up next use, with the currently playing row pinned
 * in lime and scrolled into view. This is the queue access that the
 * full-bleed/audio chrome previously lacked.
 */
@Composable
internal fun PlayerQueueSheet(
    queue: List<LibraryItem>,
    currentId: String,
    onSelect: (LibraryItem) -> Unit,
    onDismiss: () -> Unit
) {
    val currentIndex = remember(queue, currentId) {
        queue.indexOfFirst { it.id == currentId }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex) {
        if (currentIndex > 2) listState.scrollToItem(currentIndex - 2)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PlayerSheet,
        contentColor = NovaMediaInk,
        shape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = ZeroCornerSize,
            bottomEnd = ZeroCornerSize
        ),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = NovaMediaInk.copy(alpha = 0.28f))
        },
        modifier = Modifier.testTag("player-queue-sheet")
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.xl)
                    .padding(bottom = NovaSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_queue),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = NovaMediaInk
                )
                Spacer(Modifier.width(NovaSpacing.sm))
                Text(
                    text = queue.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = PlayerTextMuted,
                    modifier = Modifier.weight(1f)
                )
                PlayerGlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tag = "player-queue-close",
                    onClick = onDismiss
                )
            }
            if (queue.isEmpty()) {
                PlayerSheetHint(stringResource(R.string.player_queue_empty))
                Spacer(Modifier.height(NovaSpacing.lg))
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp),
                    contentPadding = PaddingValues(
                        start = NovaSpacing.xl,
                        end = NovaSpacing.xl,
                        bottom = NovaSpacing.sectionGap
                    ),
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    itemsIndexed(queue, key = { _, item -> item.id }) { _, queued ->
                        val isCurrent = queued.id == currentId
                        PlayerQueueRow(
                            item = queued,
                            selected = isCurrent,
                            tag = "player-queue-row",
                            onClick = {
                                if (isCurrent) onDismiss() else onSelect(queued)
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dark playback-options sheet matching the supplied design: speed pills,
 * Fit/Fill/Zoom, embedded subtitle and audio choices, and the loop switch.
 */
@Composable
internal fun PlaybackOptionsSheet(
    speed: Float,
    aspectMode: PlayerAspectMode,
    textTracks: List<PlayerTrackOption>,
    audioTracks: List<PlayerTrackOption>,
    selectedTextId: String?,
    selectedAudioId: String?,
    loopEnabled: Boolean,
    onSpeedSelected: (Float) -> Unit,
    onAspectSelected: (PlayerAspectMode) -> Unit,
    onTextSelected: (PlayerTrackOption?) -> Unit,
    onAudioSelected: (PlayerTrackOption?) -> Unit,
    onLoopChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PlayerSheet,
        contentColor = NovaMediaInk,
        shape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = ZeroCornerSize,
            bottomEnd = ZeroCornerSize
        ),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = NovaMediaInk.copy(alpha = 0.28f))
        },
        modifier = Modifier.testTag("player-options-sheet")
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.xl)
                    .padding(bottom = NovaSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.player_options),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = NovaMediaInk,
                    modifier = Modifier.weight(1f)
                )
                PlayerGlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tag = "player-options-close",
                    onClick = onDismiss
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NovaSpacing.xl)
                    .padding(bottom = NovaSpacing.sectionGap)
            ) {
                PlayerSheetLabel(stringResource(R.string.player_speed))
            Spacer(Modifier.height(NovaSpacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
            ) {
                PLAYBACK_SPEEDS.forEach { option ->
                    PlayerOptionPill(
                        text = stringResource(R.string.player_speed_x, speedLabel(option)),
                        selected = abs(speed - option) < 0.01f,
                        tag = "player-option-speed-$option",
                        onClick = { onSpeedSelected(option) }
                    )
                }
            }

            Spacer(Modifier.height(NovaSpacing.xl))
            PlayerSheetLabel(stringResource(R.string.player_aspect_ratio))
            Spacer(Modifier.height(NovaSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
            ) {
                PlayerAspectMode.values().forEach { mode ->
                    PlayerOptionPill(
                        text = stringResource(mode.labelRes),
                        selected = mode == aspectMode,
                        tag = "player-option-aspect-${mode.name.lowercase()}",
                        modifier = Modifier.weight(1f),
                        onClick = { onAspectSelected(mode) }
                    )
                }
            }

            Spacer(Modifier.height(NovaSpacing.xl))
            PlayerSheetLabel(stringResource(R.string.player_subtitles))
            Spacer(Modifier.height(NovaSpacing.sm))
            PlayerTrackRow(
                label = stringResource(R.string.player_off),
                selected = selectedTextId == null,
                tag = "player-option-subtitle-off",
                showDivider = textTracks.isNotEmpty(),
                onClick = { onTextSelected(null) }
            )
            if (textTracks.isEmpty()) {
                PlayerSheetHint(stringResource(R.string.player_no_subtitles))
            } else {
                textTracks.forEachIndexed { index, option ->
                    PlayerTrackRow(
                        label = option.label,
                        selected = option.id == selectedTextId,
                        tag = "player-option-subtitle-${option.id}",
                        showDivider = index < textTracks.lastIndex,
                        onClick = { onTextSelected(option) }
                    )
                }
            }

            Spacer(Modifier.height(NovaSpacing.xl))
            PlayerSheetLabel(stringResource(R.string.player_audio_track))
            Spacer(Modifier.height(NovaSpacing.sm))
            PlayerTrackRow(
                label = stringResource(R.string.player_auto),
                selected = selectedAudioId == null,
                tag = "player-option-audio-auto",
                showDivider = audioTracks.isNotEmpty(),
                onClick = { onAudioSelected(null) }
            )
            if (audioTracks.isEmpty()) {
                PlayerSheetHint(stringResource(R.string.player_no_audio_tracks))
            } else {
                audioTracks.forEachIndexed { index, option ->
                    PlayerTrackRow(
                        label = option.label,
                        selected = option.id == selectedAudioId,
                        tag = "player-option-audio-${option.id}",
                        showDivider = index < audioTracks.lastIndex,
                        onClick = { onAudioSelected(option) }
                    )
                }
            }

            Spacer(Modifier.height(NovaSpacing.xl))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NovaMediaInk.copy(alpha = 0.05f))
                    .clickable(role = Role.Switch) {
                        onLoopChanged(!loopEnabled)
                    }
                    .padding(horizontal = NovaSpacing.lg, vertical = NovaSpacing.md)
                    .testTag("player-option-loop"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = if (loopEnabled) NovaPapaya else PlayerTextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(NovaSpacing.md))
                Text(
                    text = stringResource(R.string.player_loop_this_video),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NovaMediaInk,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = loopEnabled,
                    onCheckedChange = onLoopChanged,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = novaPapayaInk(),
                        checkedTrackColor = novaPapayaFill(),
                        uncheckedThumbColor = NovaMediaInk.copy(alpha = 0.72f),
                        uncheckedTrackColor = NovaMediaTrack,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            }
        }
    }
}

@Composable
private fun PlayerSheetLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = PlayerTextSecondary
    )
}

@Composable
private fun PlayerSheetHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = PlayerTextMuted,
        modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm)
    )
}

@Composable
private fun PlayerOptionPill(
    text: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(
                if (selected) novaPapayaFill() else NovaMediaInk.copy(alpha = 0.10f)
            )
            .border(
                width = 1.dp,
                color = if (selected) Color.Transparent else PlayerGlassBorder,
                shape = CircleShape
            )
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = NovaSpacing.lg, vertical = NovaSpacing.sm)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = if (selected) novaPapayaInk() else NovaMediaInk,
            maxLines = 1
        )
    }
}

@Composable
private fun PlayerTrackRow(
    label: String,
    selected: Boolean,
    tag: String,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.md)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) NovaMediaInk else PlayerTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = NovaPapaya,
                modifier = Modifier.size(20.dp)
            )
        }
    }
    if (showDivider) {
        HorizontalDivider(color = PlayerSheetDivider)
    }
}

@Composable
private fun PlayerSpeedPill(
    speed: Float,
    speedOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onInteraction: () -> Unit
) {
    Box {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .background(PlayerGlass)
                .border(1.dp, PlayerGlassBorder, CircleShape)
                .clickable(role = Role.Button) {
                    onInteraction()
                    onOpenChange(true)
                }
                .padding(horizontal = NovaSpacing.lg, vertical = NovaSpacing.sm)
                .testTag("player-speed"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.player_speed_value, speedLabel(speed)),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = NovaMediaInk,
                maxLines = 1
            )
        }
        DropdownMenu(
            expanded = speedOpen,
            onDismissRequest = { onOpenChange(false) },
            containerColor = PlayerSheet
        ) {
            val menuColors = MenuDefaults.itemColors(
                textColor = NovaMediaInk,
                trailingIconColor = NovaPapaya
            )
            PLAYBACK_SPEEDS.forEach { option ->
                val selected = abs(speed - option) < 0.01f
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                R.string.player_speed_value,
                                speedLabel(option)
                            )
                        )
                    },
                    trailingIcon = {
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        }
                    },
                    colors = menuColors,
                    onClick = {
                        onOpenChange(false)
                        onInteraction()
                        onSpeedSelected(option)
                    },
                    modifier = Modifier.testTag("player-speed-$option")
                )
            }
        }
    }
}

@Composable
private fun PlayerSideRail(
    icon: ImageVector,
    contentDescription: String,
    level: Float,
    tag: String,
    railHeight: Dp = 180.dp,
    onInteraction: () -> Unit = {},
    onLevelChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val current by rememberUpdatedState(level)
    val clampedLevel = level.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .width(48.dp)
            .height(railHeight)
            .clip(RoundedCornerShape(24.dp))
            .background(NovaMediaStage.copy(alpha = 0.44f))
            .border(1.dp, PlayerGlassBorder, RoundedCornerShape(24.dp))
            .focusable()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { onInteraction() }
                ) { change, dragAmount ->
                    change.consume()
                    onInteraction()
                    onLevelChange((current - dragAmount / 360f).coerceIn(0f, 1f))
                }
            }
            .testTag(tag)
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(clampedLevel, 0f..1f)
                stateDescription = "${(clampedLevel * 100f).roundToInt()}%"
                setProgress { target ->
                    onInteraction()
                    onLevelChange(target.coerceIn(0f, 1f))
                    true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = NovaSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NovaMediaInk.copy(alpha = 0.86f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(NovaSpacing.sm))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .width(4.dp)
                    .clip(CircleShape)
                    .background(NovaMediaInk.copy(alpha = 0.22f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(clampedLevel)
                        .align(Alignment.BottomCenter)
                        .background(NovaPapaya)
                )
            }
        }
    }
}

@Composable
private fun PlayerPlayPauseButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    onClick: () -> Unit,
    size: Dp = 76.dp,
    iconSize: Dp = 38.dp,
    tag: String = "player-play-pause"
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(novaPapayaFill())
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        if (isBuffering && isPlaying) {
            CircularProgressIndicator(
                color = novaPapayaInk(),
                strokeWidth = 3.dp,
                modifier = Modifier.size((iconSize * 0.78f))
            )
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.action_pause else R.string.action_play
                ),
                tint = novaPapayaInk(),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun PlayerTransportButton(
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    size: Dp = 52.dp,
    iconSize: Dp = 28.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(PlayerGlass)
            .border(1.dp, PlayerGlassBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = NovaMediaInk,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun PlayerGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    tint: Color = NovaMediaInk,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(PlayerGlass)
            .border(1.dp, PlayerGlassBorder, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.36f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PlayerGlassChip(
    text: String,
    tag: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(
                if (selected) NovaPapaya.copy(alpha = 0.20f) else PlayerGlass
            )
            .border(
                1.dp,
                if (selected) NovaPapaya.copy(alpha = 0.64f) else PlayerGlassBorder,
                CircleShape
            )
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = NovaSpacing.lg)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) NovaPapaya else NovaMediaInk,
            maxLines = 1
        )
    }
}

@Composable
private fun PlayerOverflowButton(
    canShare: Boolean,
    canRename: Boolean,
    canDelete: Boolean,
    onInteraction: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMenuOpenChange: (Boolean) -> Unit
) {
    var open by remember { mutableStateOf(false) }

    fun setOpen(value: Boolean) {
        open = value
        onMenuOpenChange(value)
    }

    if (canShare || canRename || canDelete) {
        Box {
            PlayerGlassIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.action_more),
                tag = "player-overflow",
                onClick = {
                    onInteraction()
                    setOpen(true)
                }
            )
            DropdownMenu(
                expanded = open,
                onDismissRequest = { setOpen(false) },
                containerColor = PlayerSheet
            ) {
                val standardColors = MenuDefaults.itemColors(
                    textColor = NovaMediaInk,
                    leadingIconColor = PlayerTextSecondary
                )
                val deleteColors = MenuDefaults.itemColors(
                    textColor = PlayerErrorInk,
                    leadingIconColor = PlayerErrorInk
                )
                if (canShare) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_share)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Share, contentDescription = null)
                        },
                        colors = standardColors,
                        onClick = {
                            setOpen(false)
                            onInteraction()
                            onShare()
                        },
                        modifier = Modifier.testTag("player-share")
                    )
                }
                if (canRename) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                        },
                        colors = standardColors,
                        onClick = {
                            setOpen(false)
                            onInteraction()
                            onRename()
                        },
                        modifier = Modifier.testTag("player-rename")
                    )
                }
                if (canDelete) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null
                            )
                        },
                        colors = deleteColors,
                        onClick = {
                            setOpen(false)
                            onInteraction()
                            onDelete()
                        },
                        modifier = Modifier.testTag("player-delete")
                    )
                }
            }
        }
    }
}

/**
 * The auto-hide delay is owned by the screen; keeping the suspend call in one
 * place lets both the landscape and portrait chrome use the same interval.
 */
private suspend fun delayChromeAutoHide() {
    kotlinx.coroutines.delay(CONTROLS_AUTO_HIDE_MS)
}

/** Unlock affordance shown while the transport is locked. */
@Composable
internal fun PlayerUnlockChip(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onUnlock,
        shape = CircleShape,
        color = NovaMediaStage.copy(alpha = 0.62f),
        border = androidx.compose.foundation.BorderStroke(1.dp, PlayerGlassBorder),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("player-unlock")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.LockOpen,
                contentDescription = null,
                tint = NovaMediaInk,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(NovaSpacing.sm))
            Text(
                text = stringResource(R.string.player_unlock),
                style = MaterialTheme.typography.labelMedium,
                color = NovaMediaInk
            )
        }
    }
}

/**
 * Player scrubber: a slim rail with a lime played segment, a soft lime bloom
 * while pressed/dragged and an on-accent capsule thumb with a white hairline.
 * The stock Slider keeps the drag, keyboard and accessibility semantics; only
 * the visuals are replaced.
 */
@Composable
private fun NovaSeekBar(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String,
    description: String
) {
    val papaya = NovaPapaya
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragging by interactionSource.collectIsDraggedAsState()
    val active by animateFloatAsState(
        targetValue = if (pressed || dragging) 1f else 0f,
        animationSpec = reduceAwareSpec(reduceMotion, durationMillis = 140),
        label = "seekActive"
    )
    // Notched scrub feedback: one tick per 5% of the rail instead of a buzz
    // on every pixel. The bucket resets when the drag ends so the next drag
    // starts ticking again from its first notch.
    val haptic = LocalHapticFeedback.current
    var tickBucket by remember { mutableIntStateOf(-1) }
    val onScrub: (Float) -> Unit = { next ->
        val span = valueRange.endInclusive - valueRange.start
        val bucket = if (span <= 0f) {
            0
        } else {
            (((next - valueRange.start) / span).coerceIn(0f, 1f) * 20f).toInt()
        }
        if (bucket != tickBucket) {
            tickBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        onValueChange(next)
    }

    Slider(
        value = value,
        onValueChange = onScrub,
        modifier = modifier
            .height(48.dp)
            .testTag(tag)
            .semantics { contentDescription = description },
        valueRange = valueRange,
        onValueChangeFinished = {
            tickBucket = -1
            onValueChangeFinished()
        },
        interactionSource = interactionSource,
        colors = SliderDefaults.colors(
            thumbColor = Color.Transparent,
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent
        ),
        thumb = {
            Box(
                Modifier
                    .width(5.dp)
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(5.dp)
                        .height((24 + 4 * active).dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(novaPapayaInk())
                        .border(
                            1.dp,
                            NovaMediaInk.copy(alpha = 0.9f),
                            RoundedCornerShape(percent = 50)
                        )
                )
            }
        },
        track = { state ->
            val span = state.valueRange.endInclusive - state.valueRange.start
            val fraction = if (span <= 0f) {
                0f
            } else {
                ((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                val centerY = size.height / 2f
                val railHeight = (4.dp + 2.dp * active).toPx()
                val bloomHeight = railHeight + 10.dp.toPx()
                val activeWidth = size.width * fraction
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = papaya.copy(alpha = 0.12f + 0.12f * active),
                        topLeft = Offset(0f, centerY - bloomHeight / 2f),
                        size = Size(activeWidth, bloomHeight),
                        cornerRadius = CornerRadius(bloomHeight / 2f)
                    )
                }
                drawRoundRect(
                    color = NovaMediaInk.copy(alpha = 0.22f),
                    topLeft = Offset(0f, centerY - railHeight / 2f),
                    size = Size(size.width, railHeight),
                    cornerRadius = CornerRadius(railHeight / 2f)
                )
                if (activeWidth > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                papaya.copy(alpha = 0.78f),
                                papaya
                            ),
                            endX = activeWidth
                        ),
                        topLeft = Offset(0f, centerY - railHeight / 2f),
                        size = Size(activeWidth, railHeight),
                        cornerRadius = CornerRadius(railHeight / 2f)
                    )
                }
            }
        }
    )
}
