package com.nova.downloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.SubtitleTrack
import com.nova.downloader.feature.download.DownloadOptionsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Redesigned sheet contract: poster + title hero, horizontal Audio and Video
 * tiles (format over size), one papaya CTA, no batch/checkbox/hint chrome.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadOptionsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val candidate = MediaCandidate(
        pageUrl = "https://example.com/watch",
        title = "Creative motion collection",
        formats = listOf(
            MediaFormat(
                "direct", "MP4 · Video", "video/mp4", "1080p",
                "https://example.com/v.mp4", 90_322_944L
            )
        )
    )

    private val videoA = MediaFormat(
        id = "v1", label = "1080p · MP4", mimeType = "video/mp4",
        quality = "1080p", url = "https://example.com/v1.mp4", contentLength = 120_000_000L
    )
    private val videoB = MediaFormat(
        id = "v2", label = "720p · MP4", mimeType = "video/mp4",
        quality = "720p", url = "https://example.com/v2.mp4", contentLength = 80_000_000L
    )
    private val audioOnly = MediaFormat(
        id = "a1", label = "Audio · 128K · AAC", mimeType = "audio/mp4",
        quality = "Audio", url = "https://example.com/a1.m4a", contentLength = 4_000_000L
    )
    private val multiStream = MediaCandidate(
        pageUrl = "https://example.com/watch",
        title = "Multi stream page",
        formats = listOf(videoA, videoB, audioOnly)
    )

    private fun tile(url: String) = "format-tile-${url.hashCode()}"

    @Test
    fun sheet_shows_the_hero_title_tile_and_size_cta() {
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(candidate) { _, _ -> } }
        }

        composeRule.onNodeWithTag("download-sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Creative motion collection").assertIsDisplayed()
        // Tile carries format over size; no checkbox and no extra hint copy.
        composeRule.onNodeWithText("1080p MP4").assertIsDisplayed()
        composeRule.onNodeWithText(NovaFormatters.bytes(90_322_944L)).assertIsDisplayed()
        val size = NovaFormatters.bytes(checkNotNull(candidate.formats.first().contentLength))
        composeRule.onNodeWithText("Download 1080p MP4 · $size").assertIsDisplayed()
    }

    @Test
    fun start_derives_format_and_quality_from_the_picked_stream() {
        var picked: Pair<String, String>? = null
        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(candidate) { format, quality -> picked = format to quality }
            }
        }

        composeRule.onNodeWithTag("download-start").performClick()
        assertEquals("MP4" to "1080p", picked)
    }

    @Test
    fun output_profile_selection_reaches_the_start_callback() {
        var selected: OutputProfile? = null
        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    candidate = candidate,
                    onStartFormatProfile = { _, _, _, profile -> selected = profile }
                )
            }
        }

        composeRule.onNodeWithTag("output-profile-AUDIO_M4A").performClick()
        composeRule.onNodeWithText("Download & convert to M4A")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("download-start")
            .assertIsDisplayed()
            .performClick()

        assertEquals(OutputProfile.AUDIO_M4A, selected)
    }

    @Test
    fun audio_section_sits_above_the_video_section() {
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(multiStream) { _, _ -> } }
        }

        val audioTop = composeRule.onNodeWithTag("download-section-audio")
            .fetchSemanticsNode().boundsInRoot.top
        val videoTop = composeRule.onNodeWithTag("download-section-video")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue("Audio must come before Video", audioTop < videoTop)
        composeRule.onNodeWithText("Fast M4A").assertIsDisplayed()
        // Audio tiles keep the size and now say the stream is copied, not
        // silently re-encoded by the "Original" output profile.
        composeRule.onNodeWithText(
            "${NovaFormatters.bytes(4_000_000L)} · Audio copy"
        ).assertIsDisplayed()
    }

    @Test
    fun tapping_a_video_tile_moves_the_cta_to_that_quality() {
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(multiStream) { _, _ -> } }
        }

        composeRule.onNodeWithTag(tile(videoB.url)).performClick()
        composeRule.onNodeWithText("Download 720p MP4 · 76.3 MB")
            .assertIsDisplayed()
    }

    @Test
    fun estimated_sizes_keep_the_tilde_in_tile_and_cta() {
        val estimated = MediaFormat(
            id = "e1", label = "1080p · HLS", mimeType = "application/x-mpegURL",
            quality = "1080p", url = "https://example.com/e1.m3u8",
            contentLength = 10_000_000L, isEstimate = true
        )
        val candidate = MediaCandidate(
            pageUrl = "https://example.com/watch",
            title = "Estimated",
            formats = listOf(estimated)
        )
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(candidate) { _, _ -> } }
        }

        composeRule.onNodeWithText("~9.5 MB").assertIsDisplayed()
        composeRule.onNodeWithText("Download 1080p HLS · ~9.5 MB").assertIsDisplayed()
    }

    @Test
    fun a_blocked_tile_cannot_be_selected_and_the_cta_uses_a_working_stream() {
        val blocked = videoA.copy(
            preflight = ManifestPreflight(ManifestPreflightState.DRM_PROTECTED, "DRM")
        )
        val candidate = MediaCandidate(
            pageUrl = "https://example.com/watch",
            title = "Blocked best",
            formats = listOf(blocked, videoB)
        )
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(candidate) { _, _ -> } }
        }

        // The best working stream is selected; tapping the DRM tile does
        // nothing (disabled semantics).
        composeRule.onNodeWithText("Download 720p MP4 · 76.3 MB").assertIsDisplayed()
        composeRule.onNodeWithTag(tile(blocked.url)).performTouchInput { click() }
        composeRule.onNodeWithText("Download 720p MP4 · 76.3 MB").assertIsDisplayed()
    }

    @Test
    fun stub_sized_formats_are_hidden_when_a_credible_stream_exists() {
        val junk = MediaFormat(
            id = "junk", label = "MP4 · Video", mimeType = "video/mp4",
            quality = "Original", url = "https://example.com/junk.mp4",
            contentLength = 842L
        )
        val implausibleForDuration = MediaFormat(
            id = "stub", label = "MP4 · Video", mimeType = "video/mp4",
            quality = "Original", url = "https://example.com/stub.mp4",
            contentLength = 81_900L
        )
        val real = MediaFormat(
            id = "real", label = "1080p · MP4", mimeType = "video/mp4",
            quality = "1080p", url = "https://example.com/real.mp4",
            contentLength = 120_000_000L
        )
        val candidate = MediaCandidate(
            pageUrl = "https://example.com/watch",
            title = "Vimeo-like",
            formats = listOf(junk, implausibleForDuration, real),
            durationSec = 62
        )
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(candidate) { _, _ -> } }
        }

        composeRule.onNodeWithText("842 B").assertDoesNotExist()
        composeRule.onNodeWithText("81.9 KB").assertDoesNotExist()
        composeRule.onNodeWithText("1080p MP4").assertIsDisplayed()
    }

    @Test
    fun unknown_size_is_explicit_and_cta_omits_the_size() {
        val unknown = MediaFormat(
            id = "u", label = "720p · HLS", mimeType = "application/x-mpegURL",
            quality = "720p", url = "https://example.com/u.m3u8"
        )
        val candidate = MediaCandidate(
            pageUrl = "https://example.com/watch",
            title = "Unknown size",
            formats = listOf(unknown)
        )
        composeRule.setContent {
            NovaTheme { DownloadOptionsContent(candidate) { _, _ -> } }
        }

        composeRule.onNodeWithText("Size unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Download 720p HLS").assertIsDisplayed()
    }

    @Test
    fun long_press_previews_the_tile_stream() {
        var previewed: String? = null
        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    multiStream,
                    onPreview = { previewed = it.url }
                ) { _, _ -> }
            }
        }

        composeRule.onNodeWithTag(tile(videoB.url)).performTouchInput { longClick() }
        assertEquals(videoB.url, previewed)
    }

    @Test
    fun mp3_and_bitrate_selection_reaches_start_options_callback() {
        var capturedProfile: OutputProfile? = null
        var capturedBitrate: Int? = null
        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    candidate = candidate,
                    onStartFormatOptions = { _, _, _, profile, bitrate, _, _ ->
                        capturedProfile = profile
                        capturedBitrate = bitrate
                    }
                )
            }
        }

        composeRule.onNodeWithTag("output-profile-AUDIO_MP3").performClick()
        composeRule.onNodeWithTag("audio-bitrate-320").performScrollTo().performClick()
        composeRule.onNodeWithText("Download & convert to MP3")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("download-start")
            .assertIsDisplayed()
            .performClick()

        assertEquals(OutputProfile.AUDIO_MP3, capturedProfile)
        assertEquals(320, capturedBitrate)
    }

    @Test
    fun subtitle_burn_toggle_routes_caption_burn_and_skips_sidecar_download() {
        val sub = SubtitleTrack(
            url = "https://example.com/captions.srt",
            languageTag = "en",
            displayLanguage = "English",
            extension = "srt",
            mimeType = "application/x-subrip"
        )
        val withSub = candidate.copy(subtitles = listOf(sub))
        var sidecarStarted = false
        var capturedSub: SubtitleTrack? = null
        var capturedBurn = false

        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    candidate = withSub,
                    onStartSubtitle = { _, _ -> sidecarStarted = true },
                    onStartFormatOptions = { _, _, _, _, _, pickedSub, burn ->
                        capturedSub = pickedSub
                        capturedBurn = burn
                    }
                )
            }
        }

        composeRule.onNodeWithTag("download-subtitle-en").performScrollTo().performClick()
        composeRule.onNodeWithTag("subtitle-mode-burn").performScrollTo().performClick()
        composeRule.onNodeWithText("Download & burn subtitles").assertIsDisplayed()
        composeRule.onNodeWithTag("download-start").assertIsDisplayed().performClick()

        assertEquals(false, sidecarStarted)
        assertEquals(sub, capturedSub)
        assertTrue(capturedBurn)
    }

    @Test
    fun music_site_defaults_to_highest_bitrate_audio_and_original_stream() {
        val musicCandidate = MediaCandidate(
            pageUrl = "https://music.youtube.com/watch?v=song1",
            title = "Song Title",
            formats = listOf(
                MediaFormat("np-m-mp4-1080", "1080p MP4", "video/mp4", "1080p", "https://example.com/v1080.mp4", 40_000_000L),
                MediaFormat("ytd-a-m4a-128", "Audio · 128 kbps · M4A", "audio/mp4", "Audio", "https://example.com/a128.m4a", 3_000_000L),
                MediaFormat("ytd-a-opus-160", "Audio · 160 kbps · OPUS", "audio/opus", "Audio", "https://example.com/a160.opus", 3_800_000L)
            )
        )
        var pickedUrl: String? = null
        var pickedProfile: OutputProfile? = null
        var pickedBitrate: Int? = null

        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    candidate = musicCandidate,
                    onStartFormatOptions = { media, _, _, profile, bitrate, _, _ ->
                        pickedUrl = media.url
                        pickedProfile = profile
                        pickedBitrate = bitrate
                    }
                )
            }
        }

        // Highest-bitrate audio tile is still preselected, but the output stays
        // Original: no MP3 transcode and no bitrate chips by default.
        composeRule.onNodeWithText("HQ Opus").assertIsDisplayed()
        composeRule.onNodeWithText("160 kbps").assertIsDisplayed()
        composeRule.onNodeWithTag("output-profile-ORIGINAL").assertIsSelected()
        composeRule.onNodeWithTag("download-bitrate-title").assertDoesNotExist()

        // Explicit MP3 + 256 kbps still reaches the callback unchanged.
        composeRule.onNodeWithTag("output-profile-AUDIO_MP3")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("download-bitrate-title").assertExists()
        composeRule.onNodeWithTag("audio-bitrate-256")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("download-start")
            .assertIsDisplayed()
            .performClick()

        assertEquals("https://example.com/a160.opus", pickedUrl)
        assertEquals(OutputProfile.AUDIO_MP3, pickedProfile)
        assertEquals(256, pickedBitrate)
    }

    @Test
    fun mp3_shows_vbr_chips_and_honest_upscale_warning_when_target_exceeds_source() {
        val musicCandidate = MediaCandidate(
            pageUrl = "https://music.youtube.com/watch?v=song2",
            title = "Studio Audio",
            formats = listOf(
                MediaFormat("ytd-a-opus-160", "Audio · 160 kbps · OPUS", "audio/opus", "Audio", "https://example.com/a160.opus", 3_800_000L)
            )
        )
        var pickedBitrate: Int? = null

        composeRule.setContent {
            NovaTheme {
                DownloadOptionsContent(
                    candidate = musicCandidate,
                    onStartFormatOptions = { _, _, _, _, bitrate, _, _ ->
                        pickedBitrate = bitrate
                    }
                )
            }
        }

        composeRule.onNodeWithTag("output-profile-AUDIO_MP3").performScrollTo().performClick()
        composeRule.onNodeWithTag("audio-bitrate-v0").assertExists()
        composeRule.onNodeWithTag("audio-bitrate-v2").assertExists()
        composeRule.onNodeWithTag("audio-bitrate-320").performScrollTo().performClick()
        composeRule.onNodeWithTag("download-bitrate-source-note")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("adds no audio detail", substring = true).assertExists()
        composeRule.onNodeWithTag("audio-bitrate-v0").performScrollTo().performClick()
        composeRule.onNodeWithTag("download-start").assertIsDisplayed().performClick()

        assertEquals(com.nova.downloader.engine.conversion.ConversionBitrates.VBR_V0, pickedBitrate)
    }
}
