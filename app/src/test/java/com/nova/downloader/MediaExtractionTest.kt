package com.nova.downloader

import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.DirectMediaExtractor
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaExtractionTest {

    @Test
    fun classifier_recognises_media_and_rejects_pages() {
        assertNotNull(MediaUrlClassifier.classify("https://cdn.example.com/clip.MP4?token=1"))
        assertNotNull(MediaUrlClassifier.classify("https://cdn.example.com/live.m3u8"))
        assertNotNull(MediaUrlClassifier.classify("https://cdn.example.com/stream.mpd"))
        assertEquals("video/x-msvideo", MediaUrlClassifier.classify("https://cdn.example.com/archive.AVI")?.mimeType)
        assertEquals("video/mpeg", MediaUrlClassifier.classify("https://cdn.example.com/archive.mpg")?.mimeType)
        assertEquals("audio/flac", MediaUrlClassifier.classify("https://cdn.example.com/lossless.flac")?.mimeType)
        assertEquals("audio/wav", MediaUrlClassifier.classify("https://cdn.example.com/master.wav")?.mimeType)
        assertEquals("audio/opus", MediaUrlClassifier.classify("https://cdn.example.com/voice.opus")?.mimeType)
        val hls = MediaUrlClassifier.classify("https://cdn.example.com/live.m3u8")
        assertTrue(hls!!.isManifest)
        assertEquals("application/x-mpegURL", hls.mimeType)
        assertNull(MediaUrlClassifier.classify("https://example.com/page.html"))
        assertNull(MediaUrlClassifier.classify("javascript:alert(1)"))
        assertNull(MediaUrlClassifier.classify(null))
    }

    @Test
    fun classifier_by_mime_handles_webview_hints() {
        assertEquals("video/mp4", MediaUrlClassifier.classifyByMime("video/mp4; codecs=avc1")!!.mimeType)
        assertTrue(MediaUrlClassifier.classifyByMime("application/vnd.apple.mpegurl")!!.isManifest)
        assertTrue(MediaUrlClassifier.classifyByMime("application/dash+xml")!!.isManifest)
        assertNull(MediaUrlClassifier.classifyByMime("text/html"))
    }

    @Test
    fun normalize_deduplicates_fragments_and_host_case() {
        assertEquals(
            "https://cdn.example.com/a.mp4?x=1",
            MediaUrlClassifier.normalize("https://CDN.Example.com:443/a.mp4?x=1#t=2")
        )
        assertTrue(
            MediaUrlClassifier.normalize("https://a.com/v.mp4#one") ==
                MediaUrlClassifier.normalize("https://a.com/v.mp4#two")
        )
    }

    @Test
    fun direct_extractor_reads_dom_observations_and_html() {
        val formats = DirectMediaExtractor().extract(
            ExtractionContext(
                pageUrl = "https://example.com/watch",
                observedUrls = listOf("https://cdn.example.com/video.mp4", "javascript:alert(1)"),
                html = """<video src="https://cdn.example.com/other.webm"></video>"""
            )
        )
        assertEquals(2, formats.size)
        assertTrue(formats.all { it.url.startsWith("https://") })
    }

    @Test
    fun registry_deduplicates_and_sorts_by_preference() {
        val registry = ExtractorRegistry(listOf(DirectMediaExtractor()))
        val candidate = registry.extract(
            ExtractionContext(
                pageUrl = "https://example.com/watch",
                title = "Demo",
                observedUrls = listOf(
                    "https://cdn.example.com/stream.m3u8",
                    "https://cdn.example.com/video.mp4",
                    "https://cdn.example.com/video.mp4#fragment",
                    "https://cdn.example.com/audio.mp3"
                )
            )
        )
        assertNotNull(candidate)
        assertEquals(3, candidate!!.formats.size)
        assertEquals("video/mp4", candidate.formats.first().mimeType)
        assertEquals("Demo", candidate.title)
    }

    @Test
    fun registry_returns_null_when_no_valid_media() {
        val candidate = ExtractorRegistry.default().extract(
            ExtractionContext(pageUrl = "https://example.com", observedUrls = listOf("https://example.com/a.js"))
        )
        assertNull(candidate)
    }

    @Test
    fun sort_weight_prefers_direct_mp4_over_manifest() {
        val mp4 = MediaFormat("1", "MP4", "video/mp4", "Original", "https://a.com/a.mp4")
        val hls = MediaFormat("2", "HLS", "application/x-mpegURL", "Adaptive", "https://a.com/a.m3u8")
        assertTrue(
            MediaUrlClassifier.sortWeight(MediaUrlClassifier.classify(mp4.url)!!) <
                MediaUrlClassifier.sortWeight(MediaUrlClassifier.classify(hls.url)!!)
        )
    }
}
