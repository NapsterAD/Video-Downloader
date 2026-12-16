package com.nova.downloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nova.downloader.core.common.RecognizedSource
import com.nova.downloader.core.common.SourceHostRecognition
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.engine.conversion.ConversionBitrates
import com.nova.downloader.engine.extraction.PlaylistEntrySnapshot
import com.nova.downloader.engine.extraction.PlaylistSnapshot
import com.nova.downloader.feature.download.DownloadOptionsContent
import com.nova.downloader.feature.download.PlaylistOptionsContent
import com.nova.downloader.feature.player.NovaMiniPlayerContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UiUxUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun source_host_recognition_matches_major_platforms() {
        assertEquals(
            RecognizedSource.SPOTIFY,
            SourceHostRecognition.recognize("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC")
        )
        assertEquals(
            RecognizedSource.JIOSAAVN,
            SourceHostRecognition.recognize("https://www.jiosaavn.com/song/demo/abc")
        )
        assertEquals(
            RecognizedSource.YOUTUBE_MUSIC,
            SourceHostRecognition.recognize("https://music.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            RecognizedSource.YOUTUBE,
            SourceHostRecognition.recognize("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            RecognizedSource.DIRECT_STREAM,
            SourceHostRecognition.recognize("https://cdn.example.com/live/master.m3u8")
        )
        assertNull(SourceHostRecognition.recognize("https://example.org/article"))
    }

    @Test
    fun mini_player_bar_displays_metadata_and_handles_actions() {
        val item = LibraryItem(
            id = "track-1",
            title = "Midnight City",
            fileName = "midnight.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 4_200_000L,
            artist = "M83",
            album = "Hurry Up"
        )
        var opened = false
        var toggled = false
        var dismissed = false

        composeRule.setContent {
            NovaTheme {
                NovaMiniPlayerContent(
                    item = item,
                    isPlaying = true,
                    progressFraction = 0.45f,
                    onOpen = { opened = true },
                    onTogglePlayPause = { toggled = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("mini-player-bar").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight City").assertIsDisplayed()
        composeRule.onNodeWithText("M83 · Hurry Up").assertIsDisplayed()

        composeRule.onNodeWithTag("mini-player-toggle").performClick()
        assertTrue(toggled)

        composeRule.onNodeWithTag("mini-player-dismiss").performClick()
        assertTrue(dismissed)

        composeRule.onNodeWithTag("mini-player-bar").performClick()
        assertTrue(opened)
    }

    @Test
    fun playlist_options_supports_filtering_when_large_and_batch_mp3_vbr_v0() {
        val entries = (1..12).map { index ->
            PlaylistEntrySnapshot(
                title = if (index == 12) "Starlight Finale" else "Track $index",
                url = "https://example.com/track-$index",
                durationSec = 180L,
                uploader = if (index == 12) "Muse" else "Various Artist $index",
                album = "Collection"
            )
        }
        val playlist = PlaylistSnapshot(
            title = "Night Drive",
            pageUrl = "https://open.spotify.com/playlist/demo",
            entries = entries,
            artist = "Curator"
        )

        var queuedEntries: List<PlaylistEntrySnapshot> = emptyList()
        var queuedProfile: OutputProfile? = null
        var queuedBitrate: Int? = null

        composeRule.setContent {
            NovaTheme {
                PlaylistOptionsContent(
                    playlist = playlist,
                    onQueueSelected = { chosen, profile, bitrate ->
                        queuedEntries = chosen
                        queuedProfile = profile
                        queuedBitrate = bitrate
                    }
                )
            }
        }

        composeRule.onNodeWithText("Night Drive").assertIsDisplayed()
        composeRule.onNodeWithTag("playlist-filter-input").assertIsDisplayed()
        composeRule.onNodeWithTag("playlist-filter-input").performTextInput("Starlight")
        composeRule.onNodeWithText("1 tracks").assertIsDisplayed()

        composeRule.onNodeWithTag("playlist-output-AUDIO_MP3").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("playlist-bitrate-v0").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("playlist-queue-selected").assertIsDisplayed().performClick()

        assertEquals(12, queuedEntries.size)
        assertEquals(OutputProfile.AUDIO_MP3, queuedProfile)
        assertEquals(ConversionBitrates.VBR_V0, queuedBitrate)
    }

    @Test
    fun download_sheet_shows_artist_album_hero_metadata() {
        val richCandidate = MediaCandidate(
            pageUrl = "https://open.spotify.com/track/demo",
            title = "Bohemian Rhapsody",
            artist = "Queen",
            album = "A Night at the Opera",
            releaseYear = "1975",
            formats = listOf(
                MediaFormat(
                    id = "a1",
                    label = "Audio · 256 kbps · M4A",
                    mimeType = "audio/mp4",
                    quality = "Audio",
                    url = "https://example.com/a1.m4a",
                    contentLength = 5_000_000L
                )
            )
        )

        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(candidate = richCandidate)
            }
        }

        composeRule.onNodeWithTag("download-hero-meta").assertIsDisplayed()
        composeRule.onNodeWithText("Queen · A Night at the Opera · 1975").assertIsDisplayed()
        composeRule.onNodeWithTag("download-start").assertIsDisplayed()
    }
}
