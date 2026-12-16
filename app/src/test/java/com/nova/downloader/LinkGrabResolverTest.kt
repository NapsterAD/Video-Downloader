package com.nova.downloader

import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.LinkGrabResolver
import com.nova.downloader.engine.extraction.MediaExtractor
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import com.nova.downloader.engine.extraction.PlaylistEntrySnapshot
import com.nova.downloader.engine.extraction.PlaylistResolver
import com.nova.downloader.engine.extraction.PlaylistSnapshot
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Routing contract of the "give a link, get a download" resolver — the
 * pre-WebView path every paste / share / clipboard grab funnels through.
 * No network: the probe is scripted and the page extractor is a fake.
 */
class LinkGrabResolverTest {

    /** Scripted [CandidateProber]: counts calls, returns the scripted result. */
    private class ScriptedProber(var result: CandidateProber.ProbeResult) :
        CandidateProber(OkHttpClient()) {
        var calls = 0
        override suspend fun probe(url: String, referer: String?): CandidateProber.ProbeResult {
            calls++
            return result
        }
    }

    /** Fake site extractor: returns scripted formats for any page URL. */
    private class FakePageExtractor(private val formats: List<MediaFormat>) : MediaExtractor {
        override val name = "fake"
        override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()
        override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> = formats
    }

    private fun resolver(
        probe: CandidateProber.ProbeResult = CandidateProber.ProbeResult.Unverified,
        pageFormats: List<MediaFormat> = emptyList(),
        prober: ScriptedProber? = null
    ): Pair<LinkGrabResolver, ScriptedProber> {
        val scripted = prober ?: ScriptedProber(probe)
        return LinkGrabResolver(
            ExtractorRegistry(listOf(FakePageExtractor(pageFormats))),
            scripted
        ) to scripted
    }

    @Test
    fun `verified direct media becomes an immediate download with the server total`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(123_456L))

        val outcome = grab.resolve("https://cdn.example.com/big_buck_bunny.mp4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        val format = (outcome as LinkGrabResolver.Outcome.Direct).format
        assertEquals("https://cdn.example.com/big_buck_bunny.mp4", format.url)
        assertEquals("video/mp4", format.mimeType)
        assertEquals(123_456L, format.contentLength)
        // The URL's last segment becomes the human title.
        assertEquals("Big buck bunny", format.label)
        // One prove, one byte — the probe runs exactly once.
        assertEquals(1, prober.calls)
    }

    @Test
    fun `junk answer reroutes to the browser`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Junk)

        val outcome = grab.resolve("https://cdn.example.com/expired.mp4")

        // The server answered with a page (login wall / dead link): the
        // browser may still get the user past it.
        assertTrue(outcome is LinkGrabResolver.Outcome.Browser)
        assertEquals(1, prober.calls)
    }

    @Test
    fun `unprovable media still starts the transfer`() = runTest {
        val (grab, _) = resolver(probe = CandidateProber.ProbeResult.Unverified)

        val outcome = grab.resolve("https://cdn.example.com/clip.mp4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        assertNull((outcome as LinkGrabResolver.Outcome.Direct).format.contentLength)
    }

    @Test
    fun `definitive rejection reports unavailable instead of queueing a doomed task`() = runTest {
        val (grab, _) = resolver(probe = CandidateProber.ProbeResult.Rejected(403))

        val outcome = grab.resolve("https://cdn.example.com/dead.mp4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Unavailable)
        assertEquals(403, (outcome as LinkGrabResolver.Outcome.Unavailable).code)
    }

    @Test
    fun `hls manifest opens preflight format without a byte probe`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Junk)

        val outcome = grab.resolve("https://stream.example.com/live/playlist.m3u8")

        // A range request against a playlist proves nothing. It enters the
        // format sheet so manifest preflight, not a byte probe, owns the gate.
        assertTrue(outcome is LinkGrabResolver.Outcome.Formats)
        assertEquals(
            "application/x-mpegURL",
            (outcome as LinkGrabResolver.Outcome.Formats).candidate.formats.single().mimeType
        )
        assertEquals(0, prober.calls)
    }

    @Test
    fun `supported page formats surface as the options sheet candidate`() = runTest {
        val formats = listOf(
            MediaFormat(
                id = "np-1", label = "1080p", mimeType = "video/mp4",
                quality = "1080p", url = "https://cdn.example.com/v1080.mp4"
            ),
            MediaFormat(
                id = "np-2", label = "720p", mimeType = "video/mp4",
                quality = "720p", url = "https://cdn.example.com/v720.mp4"
            )
        )
        val (grab, _) = resolver(pageFormats = formats)

        val outcome = grab.resolve("https://www.youtube.com/watch?v=abc123")

        assertTrue(outcome is LinkGrabResolver.Outcome.Formats)
        val candidate = (outcome as LinkGrabResolver.Outcome.Formats).candidate
        assertEquals(2, candidate.formats.size)
        assertEquals("https://www.youtube.com/watch?v=abc123", candidate.pageUrl)
    }

    @Test
    fun `pages without formats fall back to the browser`() = runTest {
        val (grab, _) = resolver(pageFormats = emptyList())

        val outcome = grab.resolve("https://www.youtube.com/watch?v=abc123")

        assertTrue(outcome is LinkGrabResolver.Outcome.Browser)
    }

    @Test
    fun `scheme-less host input is still resolvable as a url`() = runTest {
        val (grab, _) = resolver(probe = CandidateProber.ProbeResult.Verified(10L))

        val outcome = grab.resolve("cdn.example.com/clip.mp4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        assertEquals("https://cdn.example.com/clip.mp4", (outcome as LinkGrabResolver.Outcome.Direct).format.url)
    }

    @Test
    fun `plain search text goes straight to the browser`() = runTest {
        val (grab, _) = resolver(pageFormats = emptyList())

        val outcome = grab.resolve("hello world video")

        // resolve() turns plain text into a search URL; nothing about it is
        // downloadable, so the browser owns it — same as the old address bar.
        assertTrue(outcome is LinkGrabResolver.Outcome.Browser)
    }

    @Test
    fun `classification by extension and by content type is host agnostic`() {
        // The pure classifier keys off the path and the MIME type, never the
        // host's reputation — a neutral fixture host classifies identically.
        assertEquals(
            "video/mp4",
            MediaUrlClassifier.classify("https://fixture.invalid/a/b.CLIP.MP4")?.mimeType
        )
        assertEquals(
            "video/mp4",
            MediaUrlClassifier.classifyByMime("VIDEO/MP4; charset=utf-8")?.mimeType
        )
        assertEquals(
            true,
            MediaUrlClassifier.classifyByMime("application/dash+xml")?.isManifest
        )
        assertNull(MediaUrlClassifier.classifyByMime("text/html"))
    }

    @Test
    fun `uppercase direct media extension still becomes a direct download`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(64L))

        val outcome = grab.resolve("https://cdn.example.com/CLIP.MP4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        assertEquals("video/mp4", (outcome as LinkGrabResolver.Outcome.Direct).format.mimeType)
        assertEquals(64L, outcome.format.contentLength)
        assertEquals(1, prober.calls)
    }

    @Test
    fun `dash manifest opens preflight format without a probe`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Junk)

        val outcome = grab.resolve("https://stream.example.test/live/manifest.mpd")

        assertTrue(outcome is LinkGrabResolver.Outcome.Formats)
        assertEquals(
            "application/dash+xml",
            (outcome as LinkGrabResolver.Outcome.Formats).candidate.formats.single().mimeType
        )
        assertEquals(0, prober.calls)
    }

    @Test
    fun `unknown host falls back to the browser`() = runTest {
        val (grab, prober) = resolver(pageFormats = emptyList())

        val outcome = grab.resolve("https://unknown.fixture.invalid/watch/42")

        assertTrue(outcome is LinkGrabResolver.Outcome.Browser)
        assertEquals(0, prober.calls)
    }

    @Test
    fun `malformed and unsafe input falls back safely without throwing`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(10L))

        assertTrue(grab.resolve("ht!tp://%%%") is LinkGrabResolver.Outcome.Browser)
        assertTrue(grab.resolve("ftp://fixture.invalid/clip.mp4") is LinkGrabResolver.Outcome.Browser)
        assertTrue(grab.resolve("javascript:alert(1)") is LinkGrabResolver.Outcome.Browser)
        assertEquals(0, prober.calls)
    }

    @Test
    fun `resolving the same synthetic url twice is idempotent`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(777L))
        val url = "https://cdn.example.com/opaque-id/clip.mp4"

        val first = grab.resolve(url)
        val second = grab.resolve(url)

        assertTrue(first is LinkGrabResolver.Outcome.Direct)
        assertTrue(second is LinkGrabResolver.Outcome.Direct)
        assertEquals(first, second)
        assertEquals(2, prober.calls) // one independent probe per resolve call
    }

    // ---- synthetic URL-shape tests ----

    @Test
    fun `synthetic video id path becomes a direct download`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(99L))

        val outcome = grab.resolve("https://fixture.invalid/video.12345/clip-trailer.mp4?token=abc&expires=123")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        assertEquals(1, prober.calls)
    }

    @Test
    fun `synthetic unknown host falls back to browser without throwing`() = runTest {
        val (grab, prober) = resolver(pageFormats = emptyList())

        val outcome = grab.resolve("https://unknown.fixture.invalid/watch/42")

        assertTrue(outcome is LinkGrabResolver.Outcome.Browser)
        assertEquals(0, prober.calls)
    }

    @Test
    fun `synthetic alphanumeric id path becomes a direct download`() = runTest {
        val (grab, prober) = resolver(probe = CandidateProber.ProbeResult.Verified(10L))

        val outcome = grab.resolve("https://media.example.test/video.aB9z/clip-trailer.mp4")

        assertTrue(outcome is LinkGrabResolver.Outcome.Direct)
        assertEquals(1, prober.calls)
    }

    @Test
    fun `playlist extractor outcome surfaces playlist before single format fallback`() = runTest {
        val playlist = PlaylistSnapshot(
            title = "Roadtrip Mix",
            pageUrl = "https://www.youtube.com/playlist?list=PL123",
            entries = listOf(
                PlaylistEntrySnapshot("Track 1", "https://www.youtube.com/watch?v=111", 180L),
                PlaylistEntrySnapshot("Track 2", "https://www.youtube.com/watch?v=222", 210L)
            )
        )
        val grab = LinkGrabResolver(
            registry = ExtractorRegistry(emptyList()),
            prober = ScriptedProber(CandidateProber.ProbeResult.Unverified),
            playlistExtractor = PlaylistResolver { playlist }
        )

        val outcome = grab.resolve("https://www.youtube.com/playlist?list=PL123")

        assertTrue(outcome is LinkGrabResolver.Outcome.Playlist)
        assertEquals(playlist, (outcome as LinkGrabResolver.Outcome.Playlist).playlist)
    }
}
