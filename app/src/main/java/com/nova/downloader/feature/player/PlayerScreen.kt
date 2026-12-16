@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nova.downloader.feature.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMediaInk
import com.nova.downloader.core.designsystem.NovaMediaStage
import com.nova.downloader.core.designsystem.NovaSecureWindowEffect
import com.nova.downloader.core.designsystem.NovaSerifDisplay
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.NovaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.core.designsystem.components.NovaBadge
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.vault.VaultSessionState
import com.nova.downloader.feature.download.RemoteThumbnail
import com.nova.downloader.feature.library.loadThumbnail
import com.nova.downloader.navigation.NovaSharedViewModel
import com.nova.downloader.navigation.PreviewStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-screen playback over a [MediaController] bound to [PlaybackService]:
 * audio continues with notification controls after the screen is left.
 *
 * The screen follows the interaction model people expect from a video player
 * rather than the app's scrolling detail pages: the video owns the window,
 * system bars are hidden, and the transport lives in an auto-hiding overlay.
 * One tap toggles the chrome; double-tapping the left or right half seeks
 * -/+10 s. Audio files get a now-playing stage instead of a black surface.
 *
 * [isPreview] switches the screen to play-before-download mode: the media
 * item comes from the shared view model's [PreviewStream] instead of a local
 * file, and the service-side player fetches it through
 * [NovaHttpDataSource], which replays the page context (Referer + cookies)
 * the detection engine already uses. A preview has no local file, so share,
 * rename and delete are hidden.
 *
 * Vault playback still registers the ciphertext + plaintext length with
 * [com.nova.downloader.core.vault.VaultSession] immediately before the opaque
 * `nova-vault://` item is set; [VaultDataSource] decrypts on the playback
 * thread and never writes plaintext to disk. [LibraryItem.inVault] covers
 * legacy PLAIN_V1 vault rows as well as ENC_V1, so private media never offers
 * share/rename or drops the FLAG_SECURE window.
 */
@Composable
fun PlayerScreen(
    item: LibraryItem,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onRename: ((String) -> Unit)? = null,
    onPlayItem: ((LibraryItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findPlayerActivity() }
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var confirmDelete by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var bindAttempt by remember { mutableIntStateOf(0) }
    var retryTick by remember { mutableIntStateOf(0) }

    val isContentUri = remember(item.localPath) {
        item.localPath.startsWith("content://")
    }
    val file = remember(item.localPath, isContentUri) {
        if (isContentUri) null else runCatching { File(item.localPath).canonicalFile }.getOrNull()
    }
    val encryptedVaultItem = item.isEncryptedVaultItem
    // Legacy PLAIN_V1 vault rows are private even though their storage
    // format matches a public library file, so privacy UI keys off both.
    val vaultItem = item.inVault || encryptedVaultItem
    // Encrypted vault rows point at the ciphertext; playable only when the
    // row carries the plaintext length the decrypting source needs.
    val playable = remember(item.localPath, isContentUri, file, encryptedVaultItem, item.plaintextSize) {
        if (isContentUri) {
            com.nova.downloader.core.common.DownloadStoragePaths.exists(context, item.localPath)
        } else {
            file != null && file.exists() && (!encryptedVaultItem || item.plaintextSize > 0L)
        }
    }
    // Decrypted frames and their metadata must never reach screenshots or the
    // recent-apps preview. This also covers legacy plaintext vault rows.
    if (vaultItem) NovaSecureWindowEffect()

    val playerViewModel: PlayerViewModel = hiltViewModel()

    // Play-before-download: the shared VM holds the stream request the
    // options sheet published (URL + title). It is activity-scoped â€” the
    // same instance NovaNavHost binds â€” which is why the owner is the
    // activity, not the navigation back-stack entry this screen lives in.
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
    }

    // Previous/next and the portrait Up-next list share the Library's
    // completed-row projection. The flow stays cold until the screen subscribes.
    val queue by playerViewModel.queue.collectAsStateWithLifecycle()
    val vaultState by playerViewModel.vaultState.collectAsStateWithLifecycle()

    val previewStream: PreviewStream? = if (isPreview) {
        (context as? ComponentActivity)
            ?.let { hiltViewModel<NovaSharedViewModel>(it) }
            ?.previewStream
            ?.collectAsStateWithLifecycle()
            ?.value
    } else null
    val previewUrl = previewStream?.url
    val hasVideo = !item.isAudio
    val hasMedia = (isPreview && !previewUrl.isNullOrBlank()) || playable
    val mediaUri: Uri? = when {
        isPreview -> previewUrl?.let { Uri.parse(it) }
        encryptedVaultItem -> VaultDataSource.contentUri(item.id)
        isContentUri -> Uri.parse(item.localPath)
        file != null -> Uri.fromFile(file)
        else -> null
    }
    val mediaKey = when {
        isPreview -> "preview:${previewUrl.orEmpty()}"
        encryptedVaultItem -> "vault:${item.id}"
        isContentUri -> "uri:${item.localPath}"
        else -> "file:${file?.absolutePath.orEmpty()}"
    }
    val resumeKey = previewUrl ?: item.localPath.takeIf { !isPreview && it.isNotBlank() }

    // Screen-local mirror of the service player.
    var isPlaying by remember { mutableStateOf(false) }
    var hasStarted by remember { mutableStateOf(false) }
    // Play intent, not rendered frames: playWhenReady is what the transport
    // control toggles, so its glyph tracks that â€” isPlaying lags mid-buffer
    // and would show a Play tap that pauses.
    var wantsPlaying by remember { mutableStateOf(false) }
    var playbackEnded by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    // One honest failure state: a bind that never completed, a bind timeout,
    // or a dead stream (onPlayerError) all land here instead of an endless
    // spinner or a live-looking play button.
    var playbackError by remember { mutableStateOf(false) }
    var playbackDurationMs by remember { mutableStateOf(0L) }
    var playbackPositionMs by remember { mutableStateOf(0L) }
    var playbackSpeed by remember { mutableStateOf(1f) }
    var audioOnlyMode by remember { mutableStateOf(false) }
    var mediaLoaded by remember { mutableStateOf(false) }
    var poster by remember(item.localPath, item.mimeType) {
        mutableStateOf<ImageBitmap?>(null)
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var seekFeedbackTick by remember { mutableIntStateOf(0) }
    var aspectMode by remember { mutableStateOf(PlayerAspectMode.FIT) }
    var loopEnabled by remember { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var textTracks by remember { mutableStateOf<List<PlayerTrackOption>>(emptyList()) }
    var audioTracks by remember { mutableStateOf<List<PlayerTrackOption>>(emptyList()) }
    var selectedTextId by remember { mutableStateOf<String?>(null) }
    var selectedAudioId by remember { mutableStateOf<String?>(null) }
    var brightnessLevel by remember {
        mutableStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        )
    }
    var volumeLevel by remember {
        mutableStateOf(
            if (audioManager != null) {
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            } else {
                0.5f
            }
        )
    }
    val canPictureInPicture = remember(context, vaultItem) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !vaultItem &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    var inPictureInPicture by remember(activity) {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                activity?.isInPictureInPictureMode == true
        )
    }
    val reduceMotion = LocalReduceMotion.current

    val keepControlsVisible: () -> Unit = {
        if (!inPictureInPicture) {
            controlsVisible = true
            interactionTick += 1
        }
    }

    DisposableEffect(activity) {
        val componentActivity = activity as? ComponentActivity
        if (componentActivity == null) {
            onDispose { }
        } else {
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                inPictureInPicture = info.isInPictureInPictureMode
                if (info.isInPictureInPictureMode) {
                    controlsVisible = false
                    optionsOpen = false
                    queueOpen = false
                    confirmDelete = false
                    showRename = false
                    seekFeedback = null
                }
            }
            componentActivity.addOnPictureInPictureModeChangedListener(listener)
            onDispose {
                componentActivity.removeOnPictureInPictureModeChangedListener(listener)
            }
        }
    }

    // Bind to the playback service; the service owns the player so it
    // survives this screen leaving composition.
    DisposableEffect(bindAttempt) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            // A failed service bind completes the future exceptionally:
            // get() throws on this thread, which used to take the app down.
            // Answer with the shared error state instead.
            runCatching { future.get() }
                .onSuccess {
                    controller = it
                    playbackError = false
                }
                .onFailure {
                    playbackError = true
                    controlsVisible = true
                }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            MediaController.releaseFuture(future)
            controller = null
        }
    }

    // A bind that never completes must not spin forever: past the deadline
    // the screen switches to the error state in place of the spinner.
    LaunchedEffect(controller, hasMedia, bindAttempt) {
        if (hasMedia && controller == null && !playbackError) {
            delay(CONTROLLER_BIND_TIMEOUT_MS)
            if (controller == null) {
                playbackError = true
                controlsVisible = true
            }
        }
    }

    LaunchedEffect(controller, mediaKey, retryTick) {
        val session = controller ?: return@LaunchedEffect
        val uri = mediaUri ?: return@LaunchedEffect
        playbackError = false
        val currentUri = session.currentMediaItem?.localConfiguration?.uri?.toString()
        // Re-entering the same item must not reset the service player. This is
        // also what keeps a background-audio position stable when the screen
        // is re-created.
        if (currentUri == uri.toString() && session.playerError == null) {
            if (session.playbackState == Player.STATE_IDLE) {
                session.prepare()
                session.playWhenReady = true
            }
            mediaLoaded = session.mediaItemCount > 0
            return@LaunchedEffect
        }

        playerViewModel.clearVaultPlayback()
        if (encryptedVaultItem && !playerViewModel.registerVaultPlayback(item)) {
            // Locked vault or missing ciphertext: say so instead of setting a
            // URI the data source cannot resolve.
            playbackError = true
            controlsVisible = true
            return@LaunchedEffect
        }

        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist.takeIf { it.isNotBlank() })
                    .build()
            )
        // A preview URL carries no MIME in PreviewStream and may be HLS/DASH;
        // let Media3 infer those from the URL. Local files and vault rows do
        // know their MIME, and the opaque vault URI has no extension.
        if (!isPreview) {
            item.mimeType.takeIf { it.isNotBlank() }?.let(builder::setMimeType)
        }
        // A new item starts with the video track enabled; the audio-only mode
        // is a per-item choice, not a sticky trap.
        session.trackSelectionParameters = TrackSelectionParameters.Builder().build()
        audioOnlyMode = false
        session.setMediaItem(builder.build())
        // Resume-restore: a re-opened item continues where the session left
        // it. Only a position past the threshold is worth a visible jump.
        val saved = resumeKey?.let { playerViewModel.resumePositionFor(it) } ?: 0L
        if (saved > RESUME_MIN_POSITION_MS) session.seekTo(saved)
        session.prepare()
        // MX-style: tapping play on a library/vault item starts it. The
        // service keeps playing if the screen is left (background audio).
        session.playWhenReady = true
        mediaLoaded = true
    }

    // Observe the real player state so the chrome tracks the session player.
    DisposableEffect(controller) {
        val session = controller
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                wantsPlaying = playWhenReady
                // A pause from the notification, a headset or audio focus
                // must not leave an invisible transport over a frozen frame.
                if (!playWhenReady && !inPictureInPicture) controlsVisible = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                playbackEnded = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY &&
                    (session?.currentPosition ?: 0L) > 0L
                ) {
                    hasStarted = true
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    if (!inPictureInPicture) controlsVisible = true
                }
            }

            override fun onRenderedFirstFrame() {
                hasStarted = true
            }

            override fun onPlayerError(error: PlaybackException) {
                // A dead stream must not leave an idle poster behind a
                // live-looking play button with no message.
                playbackError = true
                if (!inPictureInPicture) controlsVisible = true
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                // The service owns the player: reopening this screen used to
                // paint 1x while the session still played at 1.5x.
                playbackSpeed = playbackParameters.speed
            }

            override fun onTracksChanged(tracks: Tracks) {
                textTracks = trackOptions(tracks, C.TRACK_TYPE_TEXT)
                audioTracks = trackOptions(tracks, C.TRACK_TYPE_AUDIO)
                session?.trackSelectionParameters?.let { params ->
                    selectedTextId = selectedTrackOptionId(tracks, params, C.TRACK_TYPE_TEXT)
                    selectedAudioId = selectedTrackOptionId(tracks, params, C.TRACK_TYPE_AUDIO)
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                loopEnabled = repeatMode == Player.REPEAT_MODE_ONE
            }
        }
        session?.addListener(listener)
        isPlaying = session?.isPlaying == true
        wantsPlaying = session?.playWhenReady == true
        playbackEnded = session?.playbackState == Player.STATE_ENDED
        isBuffering = session?.playbackState == Player.STATE_BUFFERING
        hasStarted = session?.currentPosition?.let { it > 0L } == true
        playbackSpeed = session?.playbackParameters?.speed ?: playbackSpeed
        audioOnlyMode = session?.trackSelectionParameters
            ?.disabledTrackTypes?.contains(C.TRACK_TYPE_VIDEO) == true
        playbackDurationMs = session?.duration?.takeIf { it > 0L } ?: 0L
        playbackPositionMs = session?.currentPosition?.coerceAtLeast(0L) ?: 0L
        mediaLoaded = session?.mediaItemCount != 0
        loopEnabled = session?.repeatMode == Player.REPEAT_MODE_ONE
        session?.currentTracks?.let { tracks ->
            textTracks = trackOptions(tracks, C.TRACK_TYPE_TEXT)
            audioTracks = trackOptions(tracks, C.TRACK_TYPE_AUDIO)
            selectedTextId = selectedTrackOptionId(
                tracks,
                session.trackSelectionParameters,
                C.TRACK_TYPE_TEXT
            )
            selectedAudioId = selectedTrackOptionId(
                tracks,
                session.trackSelectionParameters,
                C.TRACK_TYPE_AUDIO
            )
        }
        onDispose { session?.removeListener(listener) }
    }

    // The service owns the player, so the screen samples the live position on
    // a timer. Only the current position/duration are mirrored here; this is
    // display state, not the resume store.
    LaunchedEffect(controller) {
        val session = controller ?: return@LaunchedEffect
        while (isActive) {
            playbackPositionMs = session.currentPosition.coerceAtLeast(0L)
            playbackDurationMs = session.duration.takeIf { it > 0L } ?: 0L
            if (playbackPositionMs > 0L) hasStarted = true
            // The vault lock observer (or a service restart) clears the media
            // item out from under a still-composed screen. A stopped video
            // must not keep looking alive.
            if (mediaLoaded && session.mediaItemCount == 0) {
                playbackError = true
                controlsVisible = true
            }
            delay(PLAYBACK_UI_POLL_MS)
        }
    }

    // A new item starts clean even when the route is reused.
    LaunchedEffect(mediaKey) {
        isPlaying = false
        hasStarted = false
        playbackEnded = false
        playbackDurationMs = 0L
        playbackPositionMs = 0L
        playbackError = false
        isBuffering = false
        controlsVisible = true
        wantsPlaying = false
        mediaLoaded = false
        seekFeedback = null
        optionsOpen = false
        locked = false
        selectedTextId = null
        selectedAudioId = null
        textTracks = emptyList()
        audioTracks = emptyList()
    }

    // Local frame for the video stage; previews and encrypted vault items
    // have no readable video file to sample here. Legacy plaintext vault
    // rows are readable in-process and stay behind the secure window.
    LaunchedEffect(item.localPath, item.mimeType, isPreview, encryptedVaultItem) {
        poster = if (isPreview || encryptedVaultItem) null
        else loadThumbnail(item.localPath, item.mimeType, context)
    }

    // A stale seek burst never survives an item change.
    LaunchedEffect(seekFeedbackTick) {
        if (seekFeedbackTick == 0) return@LaunchedEffect
        delay(SEEK_FEEDBACK_MS)
        seekFeedback = null
    }

    // Immersive, edge-to-edge playback: the player route is the only screen
    // that owns the whole window. The bars come back when the screen leaves.
    // Portrait keeps the status bar (light icons sit on the top scrim);
    // landscape is fullscreen. The navigation bar stays transient in both
    // orientations so its 3-button scrim never shows as a white strip.
    val playerLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val currentPlayerLandscape = rememberUpdatedState(playerLandscape)
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val window = activity?.window
        if (window == null) {
            onDispose { }
        } else {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            val previousBehavior = bars.systemBarsBehavior
            val previousLightStatus = bars.isAppearanceLightStatusBars
            val previousLightNav = bars.isAppearanceLightNavigationBars
            val previousBrightness = window.attributes.screenBrightness
            @Suppress("DEPRECATION")
            val previousStatusBarColor = window.statusBarColor
            @Suppress("DEPRECATION")
            val previousNavigationBarColor = window.navigationBarColor
            val previousStatusContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced
            } else {
                true
            }
            val previousNavContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced
            } else {
                true
            }

            // `enableEdgeToEdge()` leaves the 3-button navigation bar with a
            // light scrim. On a dark player that reads as a white strip, and a
            // rotation/focus change can re-show the bars after the one-shot
            // hide. Force transparent bars and re-apply on every focus gain.
            @Suppress("DEPRECATION")
            fun applyImmersiveBars() {
                bars.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars.isAppearanceLightStatusBars = false
                bars.isAppearanceLightNavigationBars = false
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isStatusBarContrastEnforced = false
                    window.isNavigationBarContrastEnforced = false
                }
                // Nav bar: always transient (no white strip at the bottom).
                // Status bar: visible in portrait, hidden with the rest in
                // landscape.
                bars.hide(WindowInsetsCompat.Type.navigationBars())
                if (currentPlayerLandscape.value) {
                    bars.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    bars.show(WindowInsetsCompat.Type.statusBars())
                }
            }

            applyImmersiveBars()
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus) applyImmersiveBars()
            }
            view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose {
                view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                bars.show(WindowInsetsCompat.Type.systemBars())
                bars.systemBarsBehavior = previousBehavior
                bars.isAppearanceLightStatusBars = previousLightStatus
                bars.isAppearanceLightNavigationBars = previousLightNav
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                @Suppress("DEPRECATION")
                run {
                    window.statusBarColor = previousStatusBarColor
                    window.navigationBarColor = previousNavigationBarColor
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isStatusBarContrastEnforced = previousStatusContrast
                    window.isNavigationBarContrastEnforced = previousNavContrast
                }
                // Brightness was only lifted for this player window.
                val attributes = window.attributes
                attributes.screenBrightness = previousBrightness
                window.attributes = attributes
                // A rotate toggle is screen-local; hand orientation back to
                // the system when the player closes.
                activity?.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Re-apply the orientation policy when the device rotates. The focus
    // listener covers the shade, PiP and other windows; this covers the case
    // where the activity handles the configuration change in place.
    LaunchedEffect(playerLandscape) {
        val window = activity?.window ?: return@LaunchedEffect
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (playerLandscape) {
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.hide(WindowInsetsCompat.Type.navigationBars())
            bars.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    // Resume positions, writer side: while preview or local media plays, the
    // live controller position is persisted every few seconds and once more
    // when the item ends (or switches). Local files use their canonical
    // app-owned path; previews use the remote URL.
    val liveController by rememberUpdatedState(controller)
    DisposableEffect(resumeKey) {
        val key = resumeKey
        if (key == null) {
            onDispose { }
        } else {
            // Poll instead of player events: the service owns the player, so
            // the screen can only read the controller's position on a timer.
            // The scope's job is never cancelled outright â€” the final-save
            // coroutine below must outlive this effect's disposal to reach
            // DataStore.
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val job = scope.launch {
                while (isActive) {
                    delay(RESUME_SAVE_PERIOD_MS)
                    liveController?.let { session ->
                        val position = session.currentPosition
                        // Only a real position is ever written: a preview that
                        // failed to load reports 0 with no duration, and a 0
                        // must never clobber a previously saved spot.
                        if (position > 0L &&
                            session.duration > 0L &&
                            session.playerError == null
                        ) {
                            playerViewModel.saveResumePosition(key, position)
                        }
                    }
                }
            }
            onDispose {
                job.cancel()
                // Final snapshot: leaving within one poll interval still
                // persists where the preview actually stopped â€” under the
                // same honest guard as the poller above.
                liveController?.let { session ->
                    val lastPosition = session.currentPosition
                    if (lastPosition > 0L &&
                        session.duration > 0L &&
                        session.playerError == null
                    ) {
                        scope.launch {
                            playerViewModel.saveResumePosition(key, lastPosition)
                        }
                    }
                }
            }
        }
    }

    val typeLabel = stringResource(
        if (item.isAudio) R.string.filter_audio else R.string.label_video
    )
    val subtitle = when {
        isPreview -> stringResource(R.string.player_preview_badge)
        vaultItem -> stringResource(
            R.string.player_meta_line,
            typeLabel,
            stringResource(R.string.vault_title)
        )
        else -> stringResource(
            R.string.player_meta_line,
            typeLabel,
            NovaFormatters.bytes(item.sizeBytes)
        )
    }
    val seekBackLabel = stringResource(R.string.player_seek_back_feedback, SEEK_STEP_SECONDS)
    val seekForwardLabel = stringResource(R.string.player_seek_forward_feedback, SEEK_STEP_SECONDS)

    val togglePlay: () -> Unit = {
        val session = controller
        if (session != null) {
            when {
                session.playbackState == Player.STATE_ENDED -> {
                    session.seekTo(0L)
                    session.play()
                }
                session.playWhenReady -> session.pause()
                else -> session.play()
            }
        }
        keepControlsVisible()
    }
    val seekToPosition: (Long) -> Unit = { targetMs ->
        val clamped = targetMs.coerceAtLeast(0L)
        controller?.seekTo(clamped)
        // Mirror the target immediately so the scrubber does not snap back while
        // waiting for the next 500 ms position poll.
        playbackPositionMs = clamped
        keepControlsVisible()
    }
    val seekBy: (Long) -> Unit = { deltaMs ->
        val session = controller
        val duration = session?.duration ?: 0L
        if (session != null && duration > 0L) {
            seekToPosition(
                clampedSeekPosition(session.currentPosition, deltaMs, duration)
            )
        } else {
            keepControlsVisible()
        }
    }
    val selectSpeed: (Float) -> Unit = { speed ->
        playbackSpeed = speed
        controller?.setPlaybackSpeed(speed)
        keepControlsVisible()
    }
    val toggleAudioOnly: () -> Unit = {
        val enabled = !audioOnlyMode
        audioOnlyMode = enabled
        controller?.let { session ->
            session.trackSelectionParameters = session.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
                .build()
        }
        keepControlsVisible()
    }
    val rotate: () -> Unit = {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        keepControlsVisible()
    }
    val retry: () -> Unit = {
        playbackError = false
        hasStarted = false
        controlsVisible = true
        if (controller == null) {
            bindAttempt += 1
        } else {
            retryTick += 1
        }
    }

    val queueSlice = remember(queue, item.id, vaultItem, isPreview, hasMedia) {
        if (vaultItem || isPreview || !hasMedia) {
            PlayerQueueWindow(null, null, emptyList())
        } else {
            queueWindow(queue, item.id)
        }
    }
    val previousItem = queueSlice.previous.takeIf { onPlayItem != null }
    val nextItem = queueSlice.next.takeIf { onPlayItem != null }
    val selectedTextOption = textTracks.firstOrNull { it.id == selectedTextId }
    val selectedAudioOption = audioTracks.firstOrNull { it.id == selectedAudioId }
    val subtitleValue = selectedTextOption?.label ?: stringResource(R.string.player_off)
    val audioValue = selectedAudioOption?.label ?: stringResource(R.string.player_auto)

    val selectTextTrack: (PlayerTrackOption?) -> Unit = { option ->
        controller?.let { session ->
            val builder = session.trackSelectionParameters.buildUpon()
            if (option == null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            } else {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                builder.setOverrideForType(
                    TrackSelectionOverride(option.group, option.trackIndex)
                )
            }
            session.trackSelectionParameters = builder.build()
        }
        selectedTextId = option?.id
        keepControlsVisible()
    }
    val selectAudioTrack: (PlayerTrackOption?) -> Unit = { option ->
        controller?.let { session ->
            val builder = session.trackSelectionParameters.buildUpon()
            if (option == null) {
                builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            } else {
                builder.setOverrideForType(
                    TrackSelectionOverride(option.group, option.trackIndex)
                )
            }
            session.trackSelectionParameters = builder.build()
        }
        selectedAudioId = option?.id
        keepControlsVisible()
    }
    val toggleLoop: () -> Unit = {
        val enabled = !loopEnabled
        loopEnabled = enabled
        controller?.repeatMode =
            if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        keepControlsVisible()
    }
    val selectAspect: (PlayerAspectMode) -> Unit = { mode ->
        aspectMode = mode
        keepControlsVisible()
    }
    val cycleAspect: () -> Unit = {
        aspectMode = aspectMode.next()
        keepControlsVisible()
    }
    val enterPip: () -> Unit = {
        val host = activity
        if (!canPictureInPicture || audioOnlyMode || host == null ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O
        ) {
            Unit
        } else {
            optionsOpen = false
            queueOpen = false
            confirmDelete = false
            showRename = false
            seekFeedback = null
            controlsVisible = false
            val size = controller?.videoSize
            val ratio = if (size != null && size.width > 0 && size.height > 0) {
                val aspect = size.width.toFloat() / size.height.toFloat()
                if (aspect in 0.42f..2.39f) {
                    Rational(size.width, size.height)
                } else {
                    Rational(16, 9)
                }
            } else {
                Rational(16, 9)
            }
            val entered = runCatching {
                host.enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(ratio)
                        .build()
                )
            }.getOrDefault(false)
            if (!entered) controlsVisible = true
        }
    }
    val applyBrightness: (Float) -> Unit = { value ->
        val level = value.coerceIn(0.05f, 1f)
        brightnessLevel = level
        val window = activity?.window
        if (window != null) {
            val attributes = window.attributes
            attributes.screenBrightness = level
            window.attributes = attributes
        }
        keepControlsVisible()
    }
    val applyVolume: (Float) -> Unit = { value ->
        val level = value.coerceIn(0f, 1f)
        volumeLevel = level
        audioManager?.let { manager ->
            runCatching {
                manager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (level * maxVolume).roundToInt(),
                    0
                )
            }
        }
        keepControlsVisible()
    }

    // Portrait video uses the design's 16:9 stage with the information sheet
    // underneath; every other case (landscape, audio, PiP) keeps the stage
    // edge-to-edge.
    val portraitVideoStage =
        !landscape && !inPictureInPicture && hasVideo && !audioOnlyMode && hasMedia
    val vaultLockedFailure = encryptedVaultItem && vaultState == VaultSessionState.LOCKED
    val displayTitle = item.title.ifBlank { stringResource(R.string.player_title) }

    Box(
        modifier
            .fillMaxSize()
            .background(novaObsidian())
    ) {
        if (portraitVideoStage) {
            Column(Modifier.fillMaxSize()) {
                // Keep the portrait status bar and camera punch-hole above the
                // 16:9 picture rather than covering the video and colliding
                // with the overlay controls.
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .background(NovaMediaStage)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(NovaMediaStage)
                ) {
                    if (!playbackError) {
                        PlayerVideoSurface(
                            controller = controller,
                            aspectMode = aspectMode,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (!hasStarted && !playbackError) {
                        val bitmap = poster
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(Modifier.fillMaxSize().background(PlayerPosterScrim))
                        }
                    }
                    if (!playbackError) {
                        PlayerTapLayer(
                            controller = controller,
                            locked = locked,
                            onTap = {
                                controlsVisible = !controlsVisible
                                if (controlsVisible) interactionTick += 1
                            },
                            onSeekTo = seekToPosition,
                            onSeekFeedback = { forward ->
                                seekFeedback = if (forward) {
                                    seekForwardLabel
                                } else {
                                    seekBackLabel
                                }
                                seekFeedbackTick += 1
                                controlsVisible = true
                                interactionTick += 1
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (!playbackError && controller == null) {
                        CircularProgressIndicator(
                            color = NovaPapaya,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    if (!playbackError && controller != null && !locked) {
                        key(mediaKey) {
                            PlayerPortraitVideoChrome(
                                isPlaying = wantsPlaying && !playbackEnded,
                                isBuffering = isBuffering,
                                positionMs = playbackPositionMs,
                                durationMs = playbackDurationMs,
                                isPrivate = vaultItem,
                                canShare = hasMedia && !isPreview && !vaultItem,
                                canRename = hasMedia && onRename != null &&
                                    !isPreview && !vaultItem,
                                canDelete = hasMedia && !isPreview && !vaultItem,
                                visible = controlsVisible,
                                interactionTick = interactionTick,
                                onInteraction = keepControlsVisible,
                                onHide = { controlsVisible = false },
                                onBack = onBack,
                                onTogglePlay = togglePlay,
                                onSeekBy = seekBy,
                                onSeekTo = seekToPosition,
                                onShare = onShare,
                                onRename = {
                                    renameDraft = item.title
                                    showRename = true
                                    keepControlsVisible()
                                },
                                onDelete = {
                                    confirmDelete = true
                                    keepControlsVisible()
                                },
                                onRotate = rotate
                            )
                        }
                    }
                }
                if (locked || playbackError) {
                    Spacer(Modifier.weight(1f))
                } else {
                    PlayerPortraitInfo(
                        title = displayTitle,
                        subtitle = subtitle,
                        speed = playbackSpeed,
                        loopEnabled = loopEnabled,
                        subtitleValue = subtitleValue,
                        audioValue = audioValue,
                        upNext = queueSlice.upNext,
                        showQueue = !vaultItem && !isPreview,
                        onOpenOptions = {
                            optionsOpen = true
                            keepControlsVisible()
                        },
                        onToggleLoop = toggleLoop,
                        onPlayItem = { next -> onPlayItem?.invoke(next) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            if (hasMedia && hasVideo && !audioOnlyMode && !playbackError) {
                PlayerVideoSurface(
                    controller = controller,
                    aspectMode = aspectMode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (hasMedia && hasVideo && !audioOnlyMode && !hasStarted && !playbackError) {
                val bitmap = poster
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.fillMaxSize().background(PlayerPosterScrim))
                }
            }

            if (hasMedia && (!hasVideo || audioOnlyMode) && !playbackError) {
                AudioStage(
                    item = item,
                    poster = poster,
                    audioOnly = audioOnlyMode,
                    landscape = landscape,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (hasMedia && !playbackError && !inPictureInPicture) {
                // The gesture layer sits above the video and below the chrome,
                // so a tap on empty video toggles controls while buttons win.
                PlayerTapLayer(
                    controller = controller,
                    locked = locked,
                    onTap = {
                        controlsVisible = !controlsVisible
                        if (controlsVisible) interactionTick += 1
                    },
                    onSeekTo = seekToPosition,
                    onSeekFeedback = { forward ->
                        seekFeedback = if (forward) seekForwardLabel else seekBackLabel
                        seekFeedbackTick += 1
                        controlsVisible = true
                        interactionTick += 1
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (hasMedia && controller != null && !playbackError && !locked && !inPictureInPicture) {
                key(mediaKey) {
                    PlayerControlsOverlay(
                        title = displayTitle,
                        subtitle = subtitle,
                        isPlaying = wantsPlaying && !playbackEnded,
                        isBuffering = isBuffering,
                        positionMs = playbackPositionMs,
                        durationMs = playbackDurationMs,
                        speed = playbackSpeed,
                        isVideo = hasVideo,
                        audioOnly = audioOnlyMode,
                        isPrivate = vaultItem,
                        showTransport = hasMedia && !playbackError,
                        canShare = hasMedia && !isPreview && !vaultItem,
                        canRename = hasMedia && onRename != null && !isPreview && !vaultItem,
                        canDelete = hasMedia && !isPreview && !vaultItem,
                        visible = controlsVisible,
                        interactionTick = interactionTick,
                        onInteraction = keepControlsVisible,
                        onHide = { controlsVisible = false },
                        onBack = onBack,
                        onTogglePlay = togglePlay,
                        onSeekBy = seekBy,
                        onSeekTo = seekToPosition,
                        onSpeedSelected = selectSpeed,
                        onToggleAudioOnly = toggleAudioOnly,
                        onRotate = rotate,
                        onShare = onShare,
                        onRename = {
                            renameDraft = item.title
                            showRename = true
                            keepControlsVisible()
                        },
                        onDelete = {
                            confirmDelete = true
                            keepControlsVisible()
                        },
                        aspectMode = aspectMode,
                        loopEnabled = loopEnabled,
                        hasPrevious = previousItem != null,
                        hasNext = nextItem != null,
                        brightness = brightnessLevel,
                        volume = volumeLevel,
                        showAdvancedActions = true,
                        canPictureInPicture = canPictureInPicture && !audioOnlyMode,
                        queueCount = if (onPlayItem != null && !vaultItem && !isPreview && hasMedia) {
                            queue.size
                        } else {
                            0
                        },
                        onPrevious = { previousItem?.let { onPlayItem?.invoke(it) } },
                        onNext = { nextItem?.let { onPlayItem?.invoke(it) } },
                        onOpenOptions = {
                            optionsOpen = true
                            keepControlsVisible()
                        },
                        onOpenQueue = {
                            queueOpen = true
                            keepControlsVisible()
                        },
                        onToggleLoop = toggleLoop,
                        onCycleAspect = cycleAspect,
                        onPictureInPicture = enterPip,
                        onToggleLock = {
                            locked = true
                            optionsOpen = false
                            controlsVisible = false
                        },
                        onBrightnessChange = applyBrightness,
                        onVolumeChange = applyVolume
                    )
                }
            }
        }

        if (!inPictureInPicture && (!hasMedia || playbackError || controller == null)) {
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
                    onClick = onBack
                )
                Spacer(Modifier.width(NovaSpacing.md))
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = NovaMediaInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!hasMedia) {
            PlayerCenterMessage(
                icon = Icons.Rounded.ErrorOutline,
                title = stringResource(R.string.player_missing_file),
                body = null,
                actionLabel = stringResource(R.string.settings_back),
                onAction = onBack,
                modifier = Modifier.align(Alignment.Center)
            )
        } else if (playbackError && vaultLockedFailure) {
            PlayerCenterMessage(
                icon = Icons.Rounded.Lock,
                title = stringResource(R.string.vault_locked_title),
                body = stringResource(R.string.vault_locked_subtitle),
                actionLabel = stringResource(R.string.settings_back),
                onAction = onBack,
                modifier = Modifier.align(Alignment.Center)
            )
        } else if (playbackError) {
            PlayerCenterMessage(
                icon = Icons.Rounded.ErrorOutline,
                title = stringResource(R.string.player_playback_failed_title),
                body = stringResource(R.string.player_playback_failed_text),
                actionLabel = stringResource(R.string.action_retry),
                onAction = retry,
                modifier = Modifier.align(Alignment.Center)
            )
        } else if (controller == null && !portraitVideoStage) {
            CircularProgressIndicator(
                color = NovaPapaya,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        AnimatedVisibility(
            visible = seekFeedback != null && !inPictureInPicture,
            enter = if (reduceMotion) EnterTransition.None else fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 96.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = NovaMediaStage.copy(alpha = 0.74f)
            ) {
                Text(
                    text = seekFeedback.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = NovaMediaInk,
                    modifier = Modifier.padding(
                        horizontal = NovaSpacing.lg,
                        vertical = NovaSpacing.sm
                    )
                )
            }
        }

        if (locked && hasMedia && !playbackError && !inPictureInPicture) {
            PlayerUnlockChip(
                onUnlock = {
                    locked = false
                    controlsVisible = true
                    interactionTick += 1
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(NovaSpacing.md)
            )
        }
    }

    if (optionsOpen && !inPictureInPicture) {
        PlaybackOptionsSheet(
            speed = playbackSpeed,
            aspectMode = aspectMode,
            textTracks = textTracks,
            audioTracks = audioTracks,
            selectedTextId = selectedTextId,
            selectedAudioId = selectedAudioId,
            loopEnabled = loopEnabled,
            onSpeedSelected = selectSpeed,
            onAspectSelected = selectAspect,
            onTextSelected = selectTextTrack,
            onAudioSelected = selectAudioTrack,
            onLoopChanged = { enabled ->
                if (enabled != loopEnabled) toggleLoop()
            },
            onDismiss = { optionsOpen = false }
        )
    }

    if (queueOpen && !inPictureInPicture) {
        PlayerQueueSheet(
            queue = queue,
            currentId = item.id,
            onSelect = { queued ->
                queueOpen = false
                onPlayItem?.invoke(queued)
            },
            onDismiss = { queueOpen = false }
        )
    }

    if (confirmDelete && !inPictureInPicture) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = PlayerSheet,
            titleContentColor = NovaMediaInk,
            textContentColor = PlayerTextSecondary,
            title = {
                Text(
                    stringResource(
                        if (vaultItem) R.string.vault_delete_title
                        else R.string.player_delete_title
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (vaultItem) R.string.vault_delete_text
                        else R.string.player_delete_text
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    // Release the service player's file handle before removing
                    // the file and Room owner.
                    controller?.stop()
                    controller?.clearMediaItems()
                    playerViewModel.clearVaultPlayback()
                    onDelete()
                }) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = PlayerErrorInk
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = PlayerTextSecondary
                    )
                }
            }
        )
    }

    // In-screen rename: the button above opens this dialog, and the host route
    // supplies the persistence callback (NovaSharedViewModel.renameCurrent).
    if (showRename && !inPictureInPicture) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = PlayerSheet,
            titleContentColor = NovaMediaInk,
            textContentColor = PlayerTextSecondary,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text(stringResource(R.string.sort_name)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = NovaMediaInk,
                        unfocusedTextColor = NovaMediaInk,
                        cursorColor = NovaPapaya,
                        focusedBorderColor = NovaPapaya,
                        unfocusedBorderColor = NovaMediaInk.copy(alpha = 0.28f),
                        focusedLabelColor = NovaPapaya,
                        unfocusedLabelColor = PlayerTextSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newTitle = renameDraft.trim()
                    if (newTitle.isNotEmpty()) onRename?.invoke(newTitle)
                    showRename = false
                }) {
                    Text(
                        text = stringResource(R.string.action_rename),
                        color = NovaPapaya
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = PlayerTextSecondary
                    )
                }
            }
        )
    }
}

/**
 * One Media3 surface shared by the full-bleed and portrait stages. The mode is
 * read on every update so Fit/Fill/Zoom changes apply without re-creating the
 * view (and without interrupting playback).
 */
@Composable
private fun PlayerVideoSurface(
    controller: MediaController?,
    aspectMode: PlayerAspectMode,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                // Compose owns the transport; the stock controller would add a
                // second Play and a second 00:00 pair.
                useController = false
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = { view ->
            view.player = controller
            view.resizeMode = aspectMode.resizeMode
        },
        onRelease = { view -> view.player = null }
    )
}

/**
 * Tap layer above the video and below the chrome. A single tap toggles the
 * chrome; a double tap on the left/right half seeks by ten seconds. While the
 * controls are locked the layer swallows input so a pocket tap cannot seek or
 * pause.
 */
@Composable
private fun PlayerTapLayer(
    controller: MediaController?,
    locked: Boolean,
    onTap: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekFeedback: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentOnSeekFeedback by rememberUpdatedState(onSeekFeedback)
    Box(
        modifier.pointerInput(controller, locked) {
            if (locked) return@pointerInput
            detectTapGestures(
                onTap = { currentOnTap() },
                onDoubleTap = { offset ->
                    val session = controller ?: return@detectTapGestures
                    val duration = session.duration
                    if (duration <= 0L) return@detectTapGestures
                    val forward = isForwardSeekTap(offset.x, size.width)
                    val delta = if (forward) SEEK_STEP_MS else -SEEK_STEP_MS
                    currentOnSeekTo(
                        clampedSeekPosition(session.currentPosition, delta, duration)
                    )
                    currentOnSeekFeedback(forward)
                }
            )
        }
    )
}

@Composable
private fun AudioStage(
    item: LibraryItem,
    poster: ImageBitmap?,
    audioOnly: Boolean,
    landscape: Boolean,
    modifier: Modifier = Modifier
) {
    val stageSubtitle = listOfNotNull(
        item.artist.takeIf { it.isNotBlank() },
        item.album.takeIf { it.isNotBlank() },
        item.releaseYear.takeIf { it.isNotBlank() }
    ).joinToString(" · ").ifBlank {
        stringResource(if (item.isAudio) R.string.filter_audio else R.string.player_audio_only)
    }
    // Stable per-item tint from the same seeded palette the artwork fallback
    // uses, so the stage halo belongs to the track instead of being the same
    // lime for every audio item. No Palette dependency.
    val artTint = novaThumbContainer(item.id)
    BoxWithConstraints(
        modifier
            .background(novaObsidian())
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(
                            artTint.copy(alpha = 0.30f),
                            Color.Transparent
                        )
                    )
                )
        )
        if (landscape) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(top = 68.dp, start = 72.dp, end = 72.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AudioStageArtwork(
                    item = item,
                    poster = poster,
                    audioOnly = audioOnly,
                    size = 64.dp,
                    iconSize = 28.dp,
                    cornerRadius = 16.dp
                )
                Spacer(Modifier.width(NovaSpacing.md))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = NovaMediaInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stageSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = NovaMediaInk.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            val artwork = minOf(maxWidth * 0.56f, maxHeight * 0.30f).coerceIn(140.dp, 264.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(
                        top = 72.dp,
                        // Clear the bottom cluster: transport + seek + utility
                        // row now share this edge for audio, so the old
                        // 188dp would have let long titles slide underneath.
                        bottom = 216.dp,
                        start = NovaSpacing.xl,
                        end = NovaSpacing.xl
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NovaBadge(text = stringResource(R.string.player_audio_badge))
                Spacer(Modifier.height(NovaSpacing.md))
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.Transparent,
                    shadowElevation = 18.dp,
                    border = BorderStroke(1.dp, NovaMediaInk.copy(alpha = 0.14f))
                ) {
                    AudioStageArtwork(
                        item = item,
                        poster = poster,
                        audioOnly = audioOnly,
                        size = artwork,
                        iconSize = 68.dp,
                        cornerRadius = 28.dp
                    )
                }
                Spacer(Modifier.height(NovaSpacing.xl))
                Text(
                    text = item.title,
                    style = NovaSerifDisplay,
                    color = NovaMediaInk,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stageSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NovaMediaInk.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AudioStageArtwork(
    item: LibraryItem,
    poster: ImageBitmap?,
    audioOnly: Boolean,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    cornerRadius: androidx.compose.ui.unit.Dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    listOf(
                        NovaPapaya.copy(alpha = 0.90f),
                        novaPapayaFill()
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (poster != null) {
            Image(
                bitmap = poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (!item.thumbUrl.isNullOrBlank()) {
            RemoteThumbnail(
                url = item.thumbUrl,
                fallbackSeed = item.id,
                fallbackIcon = if (audioOnly) Icons.Rounded.Headphones else Icons.Rounded.MusicNote,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (audioOnly) {
                    Icons.Rounded.Headphones
                } else {
                    Icons.Rounded.MusicNote
                },
                contentDescription = null,
                tint = novaPapayaInk(),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun PlayerCenterMessage(
    icon: ImageVector,
    title: String,
    body: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = NovaSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = NovaMediaInk.copy(alpha = 0.64f),
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(NovaSpacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = NovaMediaInk,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (body != null) {
            Spacer(Modifier.height(NovaSpacing.xs))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = NovaMediaInk.copy(alpha = 0.66f),
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(NovaSpacing.lg))
            Button(
                onClick = onAction,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = novaPapayaFill(),
                    contentColor = novaPapayaInk()
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("player-retry")
            ) {
                Text(actionLabel)
            }
        }
    }
}

/** Elapsed/duration text shared by the seek row; zero renders as 0:00. */
internal fun playerClock(ms: Long): String {
    if (ms <= 0L) return "0:00"
    return NovaFormatters.duration(ms / 1000L)
}

/**
 * Double-tapping the right half seeks forward; the left half rewinds. Kept
 * separate from the gesture block so the hit-split is unit-testable.
 */
internal fun isForwardSeekTap(x: Float, width: Int): Boolean =
    width > 0 && x > width / 2f

/**
 * The Â±10 s buttons, double-tap seek and scrub release all clamp into the
 * clip. A zero duration means "unknown", which can never produce a position:
 * callers guard that case before seeking, but the helper stays total.
 */
internal fun clampedSeekPosition(positionMs: Long, deltaMs: Long, durationMs: Long): Long {
    val duration = durationMs.coerceAtLeast(0L)
    return (positionMs + deltaMs).coerceIn(0L, duration)
}

/** Compact speed label: 1, 1.25, 1.5, 2. */
internal fun speedLabel(speed: Float): String =
    speed.toString().removeSuffix(".0")

private tailrec fun Context.findPlayerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findPlayerActivity()
    else -> null
}

/**
 * Light-on-obsidian player treatment. These are deliberately local: the rest
 * of the app follows the theme canvas, while video playback is always a dark room.
 */
private val PlayerPosterScrim = Brush.verticalGradient(
    listOf(NovaMediaStage.copy(alpha = 0.12f), NovaMediaStage.copy(alpha = 0.55f))
)

/**
 * Preview resume thresholds (docs/SNAPTUBE_SNIFFER_DECODE.md, adoptable 2).
 * A saved position must be meaningfully past the start before restoring it
 * is worth a visible seek; the writer side samples the live position on
 * this period, so leaving a preview loses at most one interval of progress.
 */
private const val RESUME_MIN_POSITION_MS = 5_000L
private const val RESUME_SAVE_PERIOD_MS = 5_000L
/** How often the screen refreshes its single elapsed/duration display. */
private const val PLAYBACK_UI_POLL_MS = 500L
/** How long the service bind may take before the screen shows the error state. */
private const val CONTROLLER_BIND_TIMEOUT_MS = 10_000L
/** How long the chrome stays up while playback runs without interaction. */
internal const val CONTROLS_AUTO_HIDE_MS = 3_500L
/** Double-tap and Â±10 s seek step. */
internal const val SEEK_STEP_MS = 10_000L
private const val SEEK_STEP_SECONDS = 10
/** How long the +10 s / -10 s burst remains visible. */
private const val SEEK_FEEDBACK_MS = 700L

/**
 * Playback speeds offered by the transport. Deliberately short: these are the
 * rates people actually use for speech, and every one is a real
 * `setPlaybackSpeed` value on the session player.
 */
internal val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
