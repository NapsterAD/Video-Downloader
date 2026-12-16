package com.nova.downloader

import com.nova.downloader.engine.hls.HlsManifestInspector
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * HLS master inspection at the engine seam: variants become quality rows,
 * relative URIs resolve against the manifest, page-context headers are
 * replayed, and a non-playlist/404 never invents a result.
 */
class HlsManifestInspectorTest {

    private lateinit var server: MockWebServer
    private lateinit var inspector: HlsManifestInspector

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1920x1080
        https://cdn.example.com/1080p/index.m3u8
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        inspector = HlsManifestInspector(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `master playlist expands into height-sorted variants`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody(master)
        )

        val inspection = inspector.inspect(server.url("/master.m3u8").toString())

        assertTrue(inspection?.isMaster == true)
        assertEquals(2, inspection?.variants?.size)
        assertEquals(1080, inspection?.variants?.get(0)?.height)
        assertEquals(720, inspection?.variants?.get(1)?.height)
        assertTrue(inspection?.variants?.get(1)?.url.orEmpty().endsWith("/720p/index.m3u8"))
        assertFalse(inspection?.hasKey == true)
    }

    @Test
    fun `page-context headers are replayed`() = runBlocking {
        server.enqueue(MockResponse().setBody(master))

        inspector.inspect(
            server.url("/master.m3u8").toString(),
            mapOf(
                "Referer" to "https://page.example.com/watch",
                "Cookie" to "session=abc",
                "Origin" to "https://page.example.com"
            )
        )

        val request = server.takeRequest()
        assertEquals("https://page.example.com/watch", request.getHeader("Referer"))
        assertEquals("session=abc", request.getHeader("Cookie"))
        assertEquals("https://page.example.com", request.getHeader("Origin"))
    }

    @Test
    fun `media playlist is not a master and has no variants`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """
                #EXTM3U
                #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
                #EXTINF:4.0,
                seg0.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            )
        )

        val inspection = inspector.inspect(server.url("/media.m3u8").toString())

        assertEquals(false, inspection?.isMaster)
        assertEquals(0, inspection?.variants?.size)
        assertTrue(inspection?.hasKey == true)
    }

    @Test
    fun `html body is not parsed as a playlist`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html><body>login</body></html>"))
        assertNull(inspector.inspect(server.url("/not-a-playlist").toString()))
    }

    @Test
    fun `http error returns null`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(inspector.inspect(server.url("/gone.m3u8").toString()))
    }

    @Test
    fun `second inspection of the same url is served from cache`() = runBlocking {
        server.enqueue(MockResponse().setBody(master))
        val url = server.url("/cached.m3u8").toString()

        inspector.inspect(url)
        inspector.inspect(url)

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `relative variants resolve from the redirected master and are cached for the original request`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(302).setHeader("Location", "/cdn/session/master.m3u8?sig=a%2Fb")
        )
        server.enqueue(MockResponse().setBody(master.replace("720p/index.m3u8", "720p/index.m3u8?sig=x%2By")))
        val original = server.url("/watch/playlist.m3u8").toString()

        val first = inspector.inspect(original)
        val second = inspector.inspect(original)

        assertEquals(
            server.url("/cdn/session/720p/index.m3u8?sig=x%2By").toString(),
            first?.variants?.single { it.height == 720 }?.url
        )
        assertEquals(first, second)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `same manifest url with different request headers gets a fresh inspection`() = runBlocking {
        server.enqueue(MockResponse().setBody(master))
        server.enqueue(MockResponse().setBody(master.replace("/1080p/", "/alternate/")))
        val url = server.url("/session-master.m3u8").toString()
        val firstSession = mapOf("Cookie" to "session=first")
        val secondSession = mapOf("Cookie" to "session=second")

        val first = inspector.inspect(url, firstSession)
        val second = inspector.inspect(url, secondSession)

        assertEquals("https://cdn.example.com/1080p/index.m3u8", first?.variants?.first()?.url)
        assertEquals("https://cdn.example.com/alternate/index.m3u8", second?.variants?.first()?.url)
        assertEquals(second, inspector.inspect(url, secondSession))
        assertEquals(2, server.requestCount)
    }
}
