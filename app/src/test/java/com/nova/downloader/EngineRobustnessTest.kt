package com.nova.downloader

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.engine.browser.MediaSniffer
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic fixtures only — no real site is contacted; engine robustness is domain-agnostic.
 *
 * These tests exercise the pure, host-independent seams of the engine with
 * opaque IDs and neutral fixture hosts. Nothing here resolves DNS or opens a
 * socket: the engine's decisions must never depend on which domain a URL names.
 */
class EngineRobustnessTest {

    @Test
    fun `synthetic http and https hosts validate while unsafe schemes are rejected`() {
        val safe = listOf(
            "https://fixture.invalid/a",
            "http://example.test:8080/b",
            "https://sub.cdn.example.com/opaque-id/c?token=1",
            "https://127.0.0.1:9/d" // literal IP is still an http(s) URL
        )
        safe.forEach { url ->
            assertTrue("expected safe: $url", UrlValidator.isSafe(url))
            assertNotNull("expected resolvable: $url", UrlValidator.resolve(url))
        }

        val unsafe = listOf(
            "javascript:alert(1)",
            "file:///fixture.invalid/a.mp4",
            "data:text/plain,opaque",
            "ftp://example.test/a.mp4"
        )
        unsafe.forEach { value ->
            assertFalse("expected unsafe: $value", UrlValidator.isSafe(value))
            assertNull("expected rejected: $value", UrlValidator.resolve(value))
        }
    }

    @Test
    fun `sniffer and classifier agree on a neutral media url`() {
        val url = "https://cdn.example.com/opaque-id/clip.mp4"
        val sniffed = MediaSniffer.sniff(url)
        assertNotNull(sniffed)
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("video/mp4", MediaUrlClassifier.classify(url)?.mimeType)
    }

    @Test
    fun `extensionless synthetic streams are inferred from hints on any neutral host`() {
        val hosts = listOf("fixture.invalid", "example.test", "cdn.example.com")
        hosts.forEach { host ->
            assertEquals(
                "video/mp4",
                MediaSniffer.sniff("https://$host/stream?mime=video%2Fmp4")?.mimeType
            )
            assertEquals(
                "audio/opus",
                MediaSniffer.sniff("https://$host/stream?type=audio%2Fopus")?.mimeType
            )
        }
    }

    @Test
    fun `normalization folds equivalent synthetic urls for deduplication`() {
        val canonical = MediaUrlClassifier.normalize(
            "HTTPS://CDN.Example.com:443/a/b?token=opaque#fragment"
        )
        assertEquals("https://cdn.example.com/a/b?token=opaque", canonical)
        assertEquals(
            canonical,
            MediaUrlClassifier.normalize("https://cdn.example.com/a/b?token=opaque")
        )
        // Non-default ports and signed-query differences stay distinct.
        assertFalse(
            canonical == MediaUrlClassifier.normalize("https://cdn.example.com:8443/a/b?token=opaque")
        )
        assertFalse(
            canonical == MediaUrlClassifier.normalize("https://cdn.example.com/a/b?token=other")
        )
    }
}
