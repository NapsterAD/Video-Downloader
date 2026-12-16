package com.nova.downloader

import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.MediaSizeEstimator
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pre-download size estimation contract: HLS (variant bandwidth × playlist
 * duration, exact when every segment declares a byte range), DASH (MPD
 * duration × representation bandwidth) and direct files (Range 0-0).
 * The bug this suite pins: a manifest used to show the playlist's own size
 * (250 B) instead of the video's estimated size.
 */
class MediaSizeEstimatorTest {

    private fun estimator() = MediaSizeEstimator(OkHttpClient())

    private fun format(url: String, mime: String, quality: String = "1080p") = MediaFormat(
        id = "f", label = "$quality · video", mimeType = mime, quality = quality, url = url
    )

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:PROGRAM-ID=1,BANDWIDTH=2500000,RESOLUTION=1280x720
        720/index.m3u8
        #EXT-X-STREAM-INF:PROGRAM-ID=1,BANDWIDTH=5000000,RESOLUTION=1920x1080
        1080/index.m3u8
    """.trimIndent()

    private val mediaPlaylist = """
        #EXTM3U
        #EXT-X-TARGETDURATION:10
        #EXTINF:10.0,
        0.ts
        #EXTINF:10.0,
        1.ts
        #EXTINF:10.0,
        2.ts
        #EXT-X-ENDLIST
    """.trimIndent()

    @Test
    fun `hls master picks the matching variant and estimates from bandwidth x duration`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(master))
        server.enqueue(MockResponse().setBody(mediaPlaylist))
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/master.m3u8").toString(), "application/x-mpegURL", "1080p")
            )
            // 30 s × 5,000,000 bps ÷ 8 = 18,750,000 bytes — flagged as estimate.
            assertEquals(18_750_000L, result?.bytes)
            assertFalse(result!!.exact)
            assertEquals(30L, result.durationSec)
            // The parser variant fetched the 1080 playlist (second request).
            assertEquals("/master.m3u8", server.takeRequest().path)
            assertEquals("/1080/index.m3u8", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `hls byte ranges are summed for an exact size`() = runBlocking {
        val ranged = """
            #EXTM3U
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            #EXT-X-BYTERANGE:1000000@0
            0.ts
            #EXTINF:10.0,
            #EXT-X-BYTERANGE:2000000@1000000
            1.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(ranged))
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/playlist.m3u8").toString(), "application/x-mpegURL")
            )
            assertEquals(3_000_000L, result?.bytes)
            assertTrue(result!!.exact)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `dash mpd estimates duration x representation bandwidth`() = runBlocking {
        val mpd = """
            <MPD mediaPresentationDuration="PT30S">
              <Period><AdaptationSet>
                <Representation height="720" bandwidth="2500000"/>
                <Representation height="1080" bandwidth="5000000"/>
              </AdaptationSet></Period>
            </MPD>
        """.trimIndent()
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(mpd))
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/stream.mpd").toString(), "application/dash+xml", "1080p")
            )
            assertEquals(18_750_000L, result?.bytes)
            assertFalse(result!!.exact)
            assertEquals(30L, result.durationSec)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `direct file range probe returns the exact total`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-0/987654321")
                .setBody("x")
        )
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/v.mp4").toString(), "video/mp4", "Original")
            )
            assertEquals(987_654_321L, result?.bytes)
            assertTrue(result!!.exact)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `direct file 200 content length is accepted`() = runBlocking {
        val server = MockWebServer()
        // MockWebServer derives Content-Length from the body, so the body IS
        // the stated size here (8 KiB — above the 4 KiB stub floor).
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("x".repeat(8 * 1024))
        )
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/v.mp4").toString(), "video/mp4", "Original")
            )
            assertEquals(8_192L, result?.bytes)
            assertTrue(result!!.exact)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `an html error page with a 200 is never reported as the video size`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>403 Forbidden</html>")
        )
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/v.mp4").toString(), "video/mp4", "Original")
            )
            assertNull(result)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `a stub-sized direct response is not reported as a size`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("x".repeat(842)))
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/v.mp4").toString(), "video/mp4", "Original")
            )
            assertNull(result)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `missing manifest yields null, never a wrong number`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        try {
            val result = estimator().estimate(
                format(server.url("/gone.m3u8").toString(), "application/x-mpegURL")
            )
            assertNull(result)
        } finally {
            server.shutdown()
        }
    }
}
