package com.nova.downloader.feature.player

import android.content.ComponentName
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.feature.download.RemoteThumbnail
import com.nova.downloader.feature.library.loadThumbnail
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Live floating mini-player bound to [PlaybackService] so background audio
 * (and paused/active tracks) stay one tap away across top-level tabs.
 * Never displays encrypted or unlocked Vault media outside the Vault/Player.
 */
@Composable
fun NovaMiniPlayerHost(
    item: LibraryItem?,
    visible: Boolean,
    onOpenPlayer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val eligibleItem = item?.takeIf { visible && !it.inVault && !it.isImage }
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val shouldBind = eligibleItem != null
    DisposableEffect(shouldBind, context) {
        if (!shouldBind) {
            onDispose { }
        } else {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { controller = it }
            }, ContextCompat.getMainExecutor(context))
            onDispose {
                MediaController.releaseFuture(future)
                controller = null
            }
        }
    }

    DisposableEffect(controller) {
        val session = controller
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isPlaying = session?.isPlaying == true
                positionMs = session?.currentPosition?.coerceAtLeast(0L) ?: 0L
                durationMs = session?.duration?.takeIf { it > 0L } ?: 0L
            }
        }
        session?.addListener(listener)
        isPlaying = session?.isPlaying == true
        positionMs = session?.currentPosition?.coerceAtLeast(0L) ?: 0L
        durationMs = session?.duration?.takeIf { it > 0L } ?: 0L
        onDispose { session?.removeListener(listener) }
    }

    LaunchedEffect(controller, isPlaying) {
        val session = controller ?: return@LaunchedEffect
        while (isActive && isPlaying) {
            positionMs = session.currentPosition.coerceAtLeast(0L)
            durationMs = session.duration.takeIf { it > 0L } ?: 0L
            delay(500L)
        }
    }

    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(
        visible = eligibleItem != null,
        enter = slideInVertically(animationSpec = reduceAwareSpec<IntOffset>(reduceMotion, NovaMotion.Fast)) { it / 2 } +
            fadeIn(animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast)),
        exit = slideOutVertically(animationSpec = reduceAwareSpec<IntOffset>(reduceMotion, NovaMotion.Fast)) { it / 2 } +
            fadeOut(animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast)),
        modifier = modifier
    ) {
        eligibleItem?.let { current ->
            val progressFraction = if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            NovaMiniPlayerContent(
                item = current,
                isPlaying = isPlaying,
                progressFraction = progressFraction,
                onOpen = onOpenPlayer,
                onTogglePlayPause = {
                    val session = controller
                    if (session == null || session.mediaItemCount == 0) {
                        onOpenPlayer()
                    } else if (session.isPlaying) {
                        session.pause()
                    } else {
                        if (session.playbackState == Player.STATE_ENDED) {
                            session.seekTo(0L)
                        }
                        session.play()
                    }
                },
                onDismiss = {
                    runCatching {
                        controller?.pause()
                        controller?.clearMediaItems()
                    }
                    onDismiss()
                }
            )
        }
    }
}

@Composable
fun NovaMiniPlayerContent(
    item: LibraryItem,
    isPlaying: Boolean,
    progressFraction: Float,
    onOpen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var localThumb by remember(item.localPath, item.mimeType) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(item.localPath, item.mimeType) {
        localThumb = loadThumbnail(item.localPath, item.mimeType, context)
    }

    val openLabel = stringResource(R.string.mini_player_open_cd)
    val dragThresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
    val haptic = LocalHapticFeedback.current
    val subtitle = listOfNotNull(
        item.artist.takeIf { it.isNotBlank() },
        item.album.takeIf { it.isNotBlank() }
    ).joinToString(" · ")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NovaSpacing.lg)
            .padding(top = NovaSpacing.xs)
    ) {
        Surface(
            onClick = onOpen,
            shape = RoundedCornerShape(24.dp),
            color = novaCardPedestal(),
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, novaGhostBorderColor()),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(dragThresholdPx) {
                    // Drag up anywhere on the bar to expand; a tap still opens
                    // via the Surface click, and the X remains the explicit
                    // dismiss. The 48dp threshold keeps a sloppy tap from
                    // launching the player.
                    var dragTotal = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            dragTotal += dragAmount
                            change.consume()
                        },
                        onDragEnd = {
                            if (dragTotal <= -dragThresholdPx) onOpen()
                            dragTotal = 0f
                        },
                        onDragCancel = { dragTotal = 0f }
                    )
                }
                .semantics { contentDescription = "$openLabel: ${item.title}" }
                .testTag("mini-player-bar")
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NovaSpacing.sm, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = novaClayWell(),
                        modifier = Modifier.size(42.dp)
                    ) {
                        val bitmap = localThumb
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (!item.thumbUrl.isNullOrBlank()) {
                            RemoteThumbnail(
                                url = item.thumbUrl,
                                fallbackSeed = item.id,
                                fallbackIcon = if (item.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (item.isAudio) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = novaPapaya(),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(NovaSpacing.md))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = novaPrimaryInk(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = novaTextSecondary(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTogglePlayPause()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini-player-toggle")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (isPlaying) R.string.mini_player_pause_cd else R.string.mini_player_play_cd
                            ),
                            tint = novaPapaya(),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini-player-dismiss")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.mini_player_dismiss_cd),
                            tint = novaTextSecondary(),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (progressFraction > 0f) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)),
                        color = novaPapaya(),
                        trackColor = novaClayWell(),
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
            }
        }
    }
}
