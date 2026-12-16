package com.nova.downloader

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.feature.player.NovaHttpDataSource
import com.nova.downloader.feature.player.PreviewHeaderContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Header-replay evidence for preview playback: MockWebServer records every
 * request [NovaHttpDataSource] makes, so the browser User-Agent and the page
 * context (Referer + cookies) the download engine already replays can be
 * asserted byte-for-byte. Robolectric supplies android.net.Uri, which
 * Media3's [DataSpec] is built on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NovaHttpDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var previewContext: PreviewHeaderContext

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        previewContext = PreviewHeaderContext()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    /** Page context that mirrors AndroidPageContextHeaders: Referer + cookies. */
    private val pageContext = PageContextHeaders { _, referer ->
        buildMap {
            if (!referer.isNullOrBlank()) put("Referer", referer)
            put("Cookie", "nova_cookie=1")
        }
    }

    private fun spec(url: String, position: Long = 0L) =
        DataSpec.Builder().setUri(url).setPosition(position).build()

    /** Runs [block] on a fresh source and releases it afterwards. */
    private fun withSource(block: (NovaHttpDataSource) -> Unit) {
        val source = NovaHttpDataSource(OkHttpClient(), pageContext, previewContext)
        try {
            block(source)
        } finally {
            source.close()
        }
    }

    @Test
    fun `open replays browser user agent referer and cookies`() {
        previewContext.referer = "https://www.example.com/watch?v=1"
        server.enqueue(MockResponse().setBody("hello"))
        val url = server.url("/videoplayback/stream.mp4").toString()

        withSource { it.open(spec(url)) }

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals(HttpUserAgent.BROWSER, recorded.getHeader("User-Agent"))
        assertEquals("https://www.example.com/watch?v=1", recorded.getHeader("Referer"))
        assertEquals("nova_cookie=1", recorded.getHeader("Cookie"))
    }

    @Test
    fun `open without a preview referer sends cookies but no referer`() {
        server.enqueue(MockResponse().setBody("hello"))
        val url = server.url("/stream.mp4").toString()

        withSource { it.open(spec(url)) }

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Referer"))
        assertEquals("nova_cookie=1", recorded.getHeader("Cookie"))
        assertEquals(HttpUserAgent.BROWSER, recorded.getHeader("User-Agent"))
    }

    @Test
    fun `open serves the body bytes and reports the content length`() {
        server.enqueue(MockResponse().setBody("hello"))
        val url = server.url("/stream.m4a").toString()

        withSource { source ->
            assertEquals(5L, source.open(spec(url)))
            val buffer = ByteArray(16)
            assertEquals(5, source.read(buffer, 0, buffer.size))
            assertEquals("hello", String(buffer, 0, 5))
            assertEquals(C.RESULT_END_OF_INPUT, source.read(buffer, 0, buffer.size))
        }
    }

    @Test
    fun `open rejects non-2xx responses`() {
        server.enqueue(MockResponse().setResponseCode(403))
        val url = server.url("/private/stream.mp4").toString()

        withSource { source ->
            try {
                source.open(spec(url))
                fail("Expected the 403 to fail the open")
            } catch (expected: DataSourceException) {
                assertEquals(
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    expected.reason
                )
            }
        }
    }

    @Test
    fun `byte positions become Range requests served by 206 responses`() {
        server.enqueue(
            MockResponse().setResponseCode(206).setBody("AB")
        )
        val url = server.url("/videoplayback").toString()

        withSource { source ->
            assertEquals(2L, source.open(spec(url, position = 3)))
            val buffer = ByteArray(8)
            assertEquals(2, source.read(buffer, 0, buffer.size))
            assertEquals("AB", String(buffer, 0, 2))
        }

        val recorded = server.takeRequest()
        assertEquals("bytes=3-", recorded.getHeader("Range"))
    }

    @Test
    fun `a 200 answer to a range request skips to the requested position`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("hello"))
        val url = server.url("/videoplayback").toString()

        withSource { source ->
            assertEquals(2L, source.open(spec(url, position = 3)))
            val buffer = ByteArray(8)
            assertEquals(2, source.read(buffer, 0, buffer.size))
            assertEquals("lo", String(buffer, 0, 2))
        }
    }

    @Test
    fun `close releases the request and is idempotent`() {
        server.enqueue(MockResponse().setBody("hello"))
        val url = server.url("/stream.mp4").toString()

        val source = NovaHttpDataSource(OkHttpClient(), pageContext, previewContext)
        source.open(spec(url))
        assertNotNull(source.uri)
        source.close()
        source.close()
        assertNull(source.uri)
        assertEquals(1, server.requestCount)
    }
}
