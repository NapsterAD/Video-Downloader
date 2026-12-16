package com.nova.downloader

import com.nova.downloader.core.common.BrowserRequestHeaders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The WebView request-header store is deliberately narrow: it carries the
 * browser's real Referer/Origin/User-Agent to the download engine and drops
 * everything else (cookies come from CookieManager; Authorization and
 * page-supplied headers must never become download headers).
 */
class BrowserRequestHeadersTest {

    @Before
    fun setUp() = BrowserRequestHeaders.clear()

    @After
    fun tearDown() = BrowserRequestHeaders.clear()

    @Test
    fun `referer origin and user agent are retained`() {
        BrowserRequestHeaders.record(
            "https://cdn.example.com/media/stream.mp4?sig=abc",
            mapOf(
                "Referer" to "https://embed.example.com/player",
                "Origin" to "https://embed.example.com",
                "User-Agent" to "NovaTest/1.0"
            )
        )

        val headers = BrowserRequestHeaders.headersFor(
            "https://cdn.example.com/media/stream.mp4?token=other"
        )
        assertEquals("https://embed.example.com/player", headers["Referer"])
        assertEquals("https://embed.example.com", headers["Origin"])
        assertEquals("NovaTest/1.0", headers["User-Agent"])
    }

    @Test
    fun `signed query differences share one entry`() {
        BrowserRequestHeaders.record(
            "https://cdn.example.com/v.mp4?expires=1&sig=a",
            mapOf("Referer" to "https://page.example.com/")
        )
        assertEquals(
            "https://page.example.com/",
            BrowserRequestHeaders.headersFor("https://cdn.example.com/v.mp4?sig=b")["Referer"]
        )
    }

    @Test
    fun `secret and arbitrary headers are dropped`() {
        BrowserRequestHeaders.record(
            "https://cdn.example.com/v.mp4",
            mapOf(
                "Authorization" to "Bearer secret",
                "Cookie" to "session=secret",
                "X-Forwarded-For" to "127.0.0.1",
                "Referer" to "https://page.example.com/"
            )
        )

        val headers = BrowserRequestHeaders.headersFor("https://cdn.example.com/v.mp4")
        assertEquals(setOf("Referer"), headers.keys)
        assertTrue(headers.values.none { it.contains("secret") })
    }

    @Test
    fun `unsafe referer is rejected`() {
        BrowserRequestHeaders.record(
            "https://cdn.example.com/v.mp4",
            mapOf("Referer" to "javascript:alert(1)")
        )
        assertTrue(BrowserRequestHeaders.headersFor("https://cdn.example.com/v.mp4").isEmpty())
    }

    @Test
    fun `non-http resource is ignored`() {
        BrowserRequestHeaders.record(
            "file:///sdcard/v.mp4",
            mapOf("Referer" to "https://page.example.com/")
        )
        assertTrue(BrowserRequestHeaders.headersFor("file:///sdcard/v.mp4").isEmpty())
    }

    @Test
    fun `clear removes every entry`() {
        BrowserRequestHeaders.record(
            "https://cdn.example.com/v.mp4",
            mapOf("Referer" to "https://page.example.com/")
        )
        BrowserRequestHeaders.clear()
        assertTrue(BrowserRequestHeaders.headersFor("https://cdn.example.com/v.mp4").isEmpty())
    }
}
