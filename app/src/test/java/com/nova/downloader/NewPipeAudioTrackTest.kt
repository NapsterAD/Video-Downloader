package com.nova.downloader

import com.nova.downloader.engine.extraction.NewPipeFormatMapper
import com.nova.downloader.engine.extraction.NewPipeStreamsSnapshot
import com.nova.downloader.engine.extraction.SnapshotAudio
import com.nova.downloader.engine.extraction.SnapshotVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Default-language selection: YouTube lists every dub as an AudioStream, and
 * the first one is often a dub rather than the video's own language. The
 * mapper must follow NewPipe's ORIGINAL track marker, not list order.
 */
class NewPipeAudioTrackTest {

    private val originalUrl = "https://cdn.example.com/audio-hi.m4a"
    private val dubbedUrl = "https://cdn.example.com/audio-en.m4a"

    @Test
    fun `original track wins over a dub listed first`() {
        val snapshot = snapshot(
            dubbed(type = "DUBBED", id = "en"),
            original(type = "ORIGINAL", id = "hi")
        )

        val formats = NewPipeFormatMapper.map(snapshot, "g")

        val merged = formats.first { it.audioUrl != null }
        assertEquals(originalUrl, merged.audioUrl)
        val audioOnly = formats.first { it.mimeType.startsWith("audio/") }
        assertEquals(originalUrl, audioOnly.url)
    }

    @Test
    fun `untagged default track still wins when no ORIGINAL marker exists`() {
        val snapshot = snapshot(
            dubbed(type = null, id = "en"),
            audio(url = originalUrl, type = null, id = null)
        )

        val formats = NewPipeFormatMapper.map(snapshot, "g")

        assertEquals(originalUrl, formats.first { it.audioUrl != null }.audioUrl)
    }

    @Test
    fun `first track is the last resort when every track has an id`() {
        val snapshot = snapshot(
            dubbed(type = "DUBBED", id = "en"),
            dubbed(type = "SECONDARY", id = "hi")
        )

        val formats = NewPipeFormatMapper.map(snapshot, "g")

        assertEquals(dubbedUrl, formats.first { it.audioUrl != null }.audioUrl)
    }

    @Test
    fun `map never advertises more than one language per tier`() {
        val snapshot = snapshot(
            dubbed(type = "DUBBED", id = "en"),
            original(type = "ORIGINAL", id = "hi"),
            dubbed(type = "DESCRIPTIVE", id = "en-desc")
        )

        val formats = NewPipeFormatMapper.map(snapshot, "g")

        val merged = formats.filter { it.audioUrl != null }
        assertEquals(1, merged.size)
        assertTrue(merged.all { it.audioUrl == originalUrl })
    }

    private fun snapshot(vararg audio: SnapshotAudio) = NewPipeStreamsSnapshot(
        pageTitle = "Test video",
        uploader = "NOVA",
        durationSec = 60,
        thumbUrl = null,
        videoStreams = listOf(
            SnapshotVideo(
                url = "https://cdn.example.com/video-720.mp4",
                containerSuffix = "mp4",
                isVideoOnly = true,
                height = 720,
                codec = "avc1.64001f"
            )
        ),
        audioStreams = audio.toList()
    )

    private fun dubbed(type: String?, id: String?): SnapshotAudio =
        audio(url = dubbedUrl, type = type, id = id)

    private fun original(type: String?, id: String?): SnapshotAudio =
        audio(url = originalUrl, type = type, id = id)

    private fun audio(url: String, type: String?, id: String?) = SnapshotAudio(
        url = url,
        containerSuffix = "m4a",
        averageBitrate = 128,
        codec = "mp4a.40.2",
        audioTrackId = id,
        audioTrackType = type,
        audioLocale = if (url == originalUrl) "hi" else "en"
    )

    @Test
    fun `subtitle sidecars are mapped onto formats and deduplicated`() {
        val snapshot = snapshot(original(type = "ORIGINAL", id = "hi")).copy(
            subtitles = listOf(
                com.nova.downloader.engine.extraction.SnapshotSubtitle(
                    url = "https://cdn.example.com/en.vtt",
                    languageTag = "en",
                    displayLanguage = "English",
                    extension = "vtt",
                    mimeType = "text/vtt"
                ),
                com.nova.downloader.engine.extraction.SnapshotSubtitle(
                    url = "https://cdn.example.com/en-dup.vtt",
                    languageTag = "EN",
                    displayLanguage = "English",
                    extension = "vtt",
                    mimeType = "text/vtt"
                ),
                com.nova.downloader.engine.extraction.SnapshotSubtitle(
                    url = "ftp://unsafe.example.com/bad.srt",
                    languageTag = "bad",
                    displayLanguage = "Bad",
                    extension = "srt",
                    mimeType = "application/x-subrip"
                )
            )
        )
        val formats = NewPipeFormatMapper.map(snapshot, "g")
        val subs = formats.first().subtitles
        assertEquals(1, subs.size)
        assertEquals("https://cdn.example.com/en.vtt", subs.single().url)
        assertEquals("text/vtt", subs.single().mimeType)
    }

    @Test
    fun `keeps 4K webm video and picks highest audio bitrate per container for ORIGINAL language`() {
        val snapshot = NewPipeStreamsSnapshot(
            pageTitle = "4K Music Video",
            uploader = "NOVA",
            durationSec = 180,
            thumbUrl = null,
            videoStreams = listOf(
                SnapshotVideo(
                    url = "https://cdn.example.com/video-2160.webm",
                    containerSuffix = "webm",
                    isVideoOnly = true,
                    height = 2160,
                    codec = "vp09.00"
                ),
                SnapshotVideo(
                    url = "https://cdn.example.com/video-1080.mp4",
                    containerSuffix = "mp4",
                    isVideoOnly = true,
                    height = 1080,
                    codec = "avc1.640028"
                )
            ),
            audioStreams = listOf(
                // M4A 48k listed BEFORE M4A 256k and Opus 160k!
                SnapshotAudio("https://cdn.example.com/dub.m4a", "m4a", 256, "mp4a.40.2", "en", "DUBBED"),
                SnapshotAudio("https://cdn.example.com/orig-48.m4a", "m4a", 48, "mp4a.40.2", "hi", "ORIGINAL"),
                SnapshotAudio("https://cdn.example.com/orig-256.m4a", "m4a", 256, "mp4a.40.2", "hi", "ORIGINAL"),
                SnapshotAudio("https://cdn.example.com/orig-160.webm", "webm", 160, "opus", "hi", "ORIGINAL")
            )
        )

        val formats = NewPipeFormatMapper.map(snapshot, "yt4k")
        val video4k = formats.firstOrNull { it.quality == "2160p" }
        assertEquals("https://cdn.example.com/video-2160.webm", video4k?.url)
        assertEquals("https://cdn.example.com/orig-160.webm", video4k?.audioUrl)

        val audioOnly = formats.filter { it.mimeType.startsWith("audio/") }
        assertEquals(2, audioOnly.size)
        assertTrue(audioOnly.any { it.url == "https://cdn.example.com/orig-256.m4a" })
        assertTrue(audioOnly.any { it.url == "https://cdn.example.com/orig-160.webm" && it.mimeType == "audio/opus" })
        assertTrue(audioOnly.none { it.url == "https://cdn.example.com/orig-48.m4a" || it.url == "https://cdn.example.com/dub.m4a" })
    }
}
