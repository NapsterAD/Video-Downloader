package com.nova.downloader

import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.model.MediaRequestData
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaRequestReplayTest {

    @Test
    fun same_origin_post_replays_body_and_safe_headers_only() {
        val builder = Request.Builder()
            .url("https://media.example.com/play")
            .header("User-Agent", "Nova")
            .header("Range", "bytes=0-0")
        val data = MediaRequestData(
            method = "POST",
            body = "asset=42",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Authorization" to "Bearer test",
                "X-Playback-Id" to "abc",
                "Cookie" to "must-not-replay",
                "Range" to "bytes=99-"
            )
        )

        val request = MediaRequestReplay.apply(
            builder,
            requestUrl = "https://media.example.com/play",
            sourceUrl = "https://media.example.com/watch",
            data = data,
            includeMethodAndBody = true
        ).build()

        assertEquals("POST", request.method)
        assertEquals("asset=42", request.body?.let { body ->
            okio.Buffer().also(body::writeTo).readUtf8()
        })
        assertEquals("Bearer test", request.header("Authorization"))
        assertEquals("abc", request.header("X-Playback-Id"))
        assertEquals("Nova", request.header("User-Agent"))
        assertEquals("bytes=0-0", request.header("Range"))
        assertNull(request.header("Cookie"))
    }

    @Test
    fun cross_origin_request_does_not_receive_credentials_or_method() {
        val data = MediaRequestData("POST", "secret", mapOf("Authorization" to "Bearer test"))

        val request = MediaRequestReplay.apply(
            Request.Builder().url("https://cdn.example.net/segment"),
            requestUrl = "https://cdn.example.net/segment",
            sourceUrl = "https://media.example.com/manifest",
            data = data,
            includeMethodAndBody = true
        ).build()

        assertEquals("GET", request.method)
        assertNull(request.header("Authorization"))
        assertNull(request.body)
    }

    @Test
    fun sanitizer_bounds_page_input_and_drops_transport_owned_headers() {
        val sanitized = requireNotNull(
            MediaRequestReplay.sanitize(
                MediaRequestData(
                    method = "TRACE",
                    body = "x".repeat(MediaRequestReplay.MAX_BODY_CHARS + 10),
                    headers = mapOf(
                        "Host" to "attacker.example",
                        "Cookie" to "secret",
                        "X-Nova" to "ok"
                    )
                )
            )
        )

        assertEquals("GET", sanitized.method)
        assertEquals(MediaRequestReplay.MAX_BODY_CHARS, sanitized.body?.length)
        assertEquals(mapOf("X-Nova" to "ok"), sanitized.headers)
        assertTrue(MediaRequestReplay.sameOrigin("https://a.example/x", "https://a.example:443/y"))
        assertFalse(MediaRequestReplay.sameOrigin("https://a.example", "http://a.example"))
    }
}
