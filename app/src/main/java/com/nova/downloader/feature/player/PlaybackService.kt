@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nova.downloader.feature.player

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.core.vault.VaultSessionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Hosts the player and its media session so audio keeps playing (with
 * notification controls) when the player screen is left. The session is
 * controlled from the UI through a [androidx.media3.session.MediaController];
 * the service itself holds no UI logic.
 *
 * The player loads every media item through [NovaDataSourceFactory]: local
 * files keep using the platform file sources (unchanged behavior), while
 * http(s) preview streams are fetched by [NovaHttpDataSource], which
 * replays the page context (browser User-Agent, Referer + cookies) the
 * download engine already attaches — so a CDN that serves downloads also
 * serves the play-before-download preview.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var pageContext: PageContextHeaders
    @Inject lateinit var previewContext: PreviewHeaderContext
    @Inject lateinit var vaultSession: VaultSession

    private var mediaSession: MediaSession? = null
    private var vaultObserver: Job? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    NovaDataSourceFactory(this, okHttpClient, pageContext, previewContext, vaultSession)
                )
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        mediaSession = MediaSession.Builder(this, player).build()

        // Locking the vault must also stop a player that is still reading
        // through a decrypting channel. The service owns the player, so it is
        // the one place that can guarantee the handle is closed before the
        // keyset reference is dropped.
        vaultObserver = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            vaultSession.state.collect { state ->
                if (state == VaultSessionState.LOCKED) {
                    player.stop()
                    player.clearMediaItems()
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Stop the service when the app is swiped away and nothing is playing;
        // an active playback continues by design (background audio).
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        vaultObserver?.cancel()
        vaultObserver = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
