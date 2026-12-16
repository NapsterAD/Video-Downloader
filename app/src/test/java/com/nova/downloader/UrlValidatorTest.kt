package com.nova.downloader

import com.nova.downloader.core.common.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun `plain domain becomes https url`() {
        assertEquals("https://youtube.com", UrlValidator.resolve("youtube.com"))
        assertEquals("https://example.com/path?q=1", UrlValidator.resolve("https://example.com/path?q=1"))
    }

    @Test
    fun `unsafe schemes are rejected`() {
        assertNull(UrlValidator.resolve("javascript:alert(1)"))
        assertNull(UrlValidator.resolve("file:///etc/passwd"))
        assertNull(UrlValidator.resolve("data:text/html,<script>"))
        assertNull(UrlValidator.resolve("intent://example.com"))
        assertNull(UrlValidator.resolve("   "))
    }

    @Test
    fun `plain text becomes a search`() {
        val url = UrlValidator.resolve("creative motion videos")
        assertTrue(url!!.startsWith("https://duckduckgo.com/?q="))
        assertTrue(url.contains("creative+motion+videos"))
    }

    @Test
    fun `isSafe only accepts http and https`() {
        assertTrue(UrlValidator.isSafe("https://example.com/a"))
        assertTrue(UrlValidator.isSafe("http://example.com"))
        assertFalse(UrlValidator.isSafe("javascript:alert(1)"))
        assertFalse(UrlValidator.isSafe("file:///tmp/a.mp4"))
        assertFalse(UrlValidator.isSafe(null))
        assertFalse(UrlValidator.isSafe(""))
    }

    @Test
    fun `download filenames cannot escape destination`() {
        assertEquals("video.mp4", UrlValidator.safeFileName("../../etc/passwd/video.mp4"))
        assertEquals("my video _1_.mp4", UrlValidator.safeFileName("my video (1).mp4"))
        assertEquals("nova-download", UrlValidator.safeFileName("../../../"))
    }

    @Test
    fun `synthetic host with explicit port encoded path and token is preserved`() {
        val url = "https://fixture.invalid:8443/a%20b/c%2Fd.mp4?token=opaque123"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `subdomain hosts and uppercase schemes remain navigable`() {
        val withPort = "http://sub.domain.example.test:8080/path"
        assertEquals(withPort, UrlValidator.resolve(withPort))
        assertEquals("HTTPS://cdn.example.com/x", UrlValidator.resolve("HTTPS://cdn.example.com/x"))
    }

    @Test
    fun `query only differences and trailing fragments are kept distinct`() {
        val base = "https://cdn.example.com/asset"
        val first = "$base?id=opaque1"
        val second = "$base?id=opaque2"
        assertTrue(first != second)
        assertEquals(first, UrlValidator.resolve(first))
        assertEquals(second, UrlValidator.resolve(second))
        val withFragment = "$base?id=opaque1#section-2"
        assertEquals(withFragment, UrlValidator.resolve(withFragment))
    }

    @Test
    fun `path traversal in a safe url is not normalized by resolve`() {
        val url = "https://cdn.example.com/a/../b/file.mp4"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `unsafe and malformed synthetic inputs resolve to null`() {
        assertNull(UrlValidator.resolve("javascript:alert(1)"))
        assertNull(UrlValidator.resolve("file:///fixture.invalid/a.mp4"))
        assertNull(UrlValidator.resolve("data:text/plain,opaque"))
        assertNull(UrlValidator.resolve("vbscript:msgbox"))
        assertNull(UrlValidator.resolve("ht!tp://%%%"))
        assertFalse(UrlValidator.isSafe("ftp://fixture.invalid/a.mp4"))
        assertFalse(UrlValidator.isSafe("ht!tp://%%%"))
    }

    // ---- synthetic URL-shape tests ----

    @Test
    fun `synthetic numeric id video path resolves and is safe`() {
        val url = "https://fixture.invalid/video.12345/clip-trailer"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `synthetic alphanumeric id and hyphenated slug resolve`() {
        val url = "https://example.test/video.aB9z/long-form-trailer-final"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `synthetic video path with trailing slash resolves`() {
        val url = "https://host.test/video.999/slug/"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `synthetic video path with signed token query resolves`() {
        val url = "https://cdn.example.test/video.42/slug?token=abc&expires=123"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `synthetic video path with fragment resolves`() {
        val url = "https://media.example.test/video.7/slug#section-2"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `safeFileName on slug handles traversal and reserved names`() {
        assertEquals("nova-download", UrlValidator.safeFileName("../"))
        assertEquals("_2F", UrlValidator.safeFileName("..%2F"))
        assertEquals("slug_.mp4", UrlValidator.safeFileName("slug\u0000.mp4"))
        assertEquals("CON.mp4", UrlValidator.safeFileName("CON.mp4"))
        assertEquals("PRN", UrlValidator.safeFileName("PRN"))
        assertTrue(UrlValidator.safeFileName("a/b\\c.mp4").isNotEmpty())
    }

    // ---- neutral domain robustness ----

    @Test
    fun `mixed case scheme and host remain navigable`() {
        val url = "HtTpS://ExAmPlE.TeSt/Path"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `ipv6 style hostnames resolve and are safe`() {
        val url = "https://[::1]/a"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
        val url2 = "http://[2001:db8::1]:8080/path"
        assertEquals(url2, UrlValidator.resolve(url2))
        assertTrue(UrlValidator.isSafe(url2))
    }

    @Test
    fun `very long url near 2000 chars resolves and is safe`() {
        val long = "https://example.test/" + "a".repeat(1980)
        assertEquals(long, UrlValidator.resolve(long))
        assertTrue(UrlValidator.isSafe(long))
    }

    @Test
    fun `null blank and whitespace inputs are rejected`() {
        assertEquals(null, UrlValidator.resolve(""))
        assertEquals(null, UrlValidator.resolve("   "))
        assertFalse(UrlValidator.isSafe(null))
        assertFalse(UrlValidator.isSafe(""))
        assertFalse(UrlValidator.isSafe("   "))
    }

    @Test
    fun `control characters do not crash resolve or isSafe`() {
        val url = "https://example.test/a\tb"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `url with embedded newline is preserved by resolve`() {
        val url = "https://example.test/a\nb"
        assertEquals(url, UrlValidator.resolve(url))
        assertTrue(UrlValidator.isSafe(url))
    }

    @Test
    fun `non http schemes are rejected by resolve and isSafe`() {
        assertNull(UrlValidator.resolve("ftp://fixture.invalid/a.mp4"))
        assertNull(UrlValidator.resolve("intent://example.com"))
        assertNull(UrlValidator.resolve("javascript:alert(1)"))
        assertNull(UrlValidator.resolve("data:text/plain,opaque"))
        assertNull(UrlValidator.resolve("file:///fixture.invalid/a.mp4"))
        assertNull(UrlValidator.resolve("vbscript:msgbox"))
        assertFalse(UrlValidator.isSafe("ftp://fixture.invalid/a.mp4"))
        assertFalse(UrlValidator.isSafe("intent://example.com"))
        assertFalse(UrlValidator.isSafe("javascript:alert(1)"))
        assertFalse(UrlValidator.isSafe("data:text/plain,opaque"))
        assertFalse(UrlValidator.isSafe("file:///fixture.invalid/a.mp4"))
        assertFalse(UrlValidator.isSafe("vbscript:msgbox"))
    }

    @Test
    fun `scheme less input is treated as search or https url`() {
        assertEquals("https://example.com/clip.mp4", UrlValidator.resolve("example.com/clip.mp4"))
        val search = UrlValidator.resolve("hello world video")
        assertTrue(search!!.startsWith("https://duckduckgo.com/?q="))
    }

    @Test
    fun `search engine preference selects the address bar search endpoint`() {
        val query = "creative motion videos"
        assertTrue(UrlValidator.resolve(query, "duckduckgo")!!.startsWith("https://duckduckgo.com/?q="))
        assertTrue(UrlValidator.resolve(query, "google")!!.startsWith("https://www.google.com/search?q="))
        assertTrue(UrlValidator.resolve(query, "bing")!!.startsWith("https://www.bing.com/search?q="))
        // Unknown values fall back to the private-by-default engine.
        assertTrue(UrlValidator.resolve(query, "unknown")!!.startsWith("https://duckduckgo.com/?q="))
        // Engine choice never affects explicit URLs or scheme safety.
        assertEquals(
            "https://example.com/a.mp4",
            UrlValidator.resolve("example.com/a.mp4", "google")
        )
        assertNull(UrlValidator.resolve("javascript:alert(1)", "google"))
    }
}
