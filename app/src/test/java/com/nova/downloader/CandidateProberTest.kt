package com.nova.downloader

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.extraction.CandidateProber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * "Prove before you show" (docs/SNAPTUBE_SNIFFER_DECODE.md, adoptable 1):
 * the prober must turn a server's own range/length answer into a candidate
 * verdict using the exact request contract the download engine uses, and
 * never throw.
 */
class CandidateProberTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun prober(context: PageContextHeaders = PageContextHeaders.NONE) =
        CandidateProber(OkHttpClient(), context)

    private fun mediaUrl() = server.url("/clip.mp4").toString()

    @Test
    fun trusted_extensionless_media_is_verified_by_content_type() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "video/mp4")
                .setBody(Buffer().write(ByteArray(128)))
        )

        val result = prober().probeMedia(server.url("/play?id=42").toString(), null)

        assertEquals(CandidateProber.MediaProbeResult.Verified("video/mp4", 128L), result)
        assertEquals("bytes=0-4095", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun trusted_extensionless_octet_stream_is_verified_by_magic_bytes() = runBlocking {
        val mp4 = ByteArray(24).also {
            "ftyp".encodeToByteArray().copyInto(it, destinationOffset = 4)
        }
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "application/octet-stream")
                .setBody(Buffer().write(mp4))
        )

        assertEquals(
            CandidateProber.MediaProbeResult.Verified("video/mp4", 24L),
            prober().probeMedia(server.url("/binary").toString(), null)
        )
    }

    @Test
    fun trusted_extensionless_formats_are_classified_by_container_signatures() = runBlocking {
        val fixtures = listOf(
            "audio/flac" to "fLaC".encodeToByteArray(),
            "video/x-flv" to "FLV\u0001".encodeToByteArray(),
            "audio/opus" to ("OggS" + "\u0000".repeat(24) + "OpusHead").encodeToByteArray(),
            "video/mpeg" to byteArrayOf(0x00, 0x00, 0x01, 0xBA.toByte()),
            "audio/aac" to byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte())
        )

        fixtures.forEachIndexed { index, (mime, signature) ->
            server.enqueue(
                MockResponse().setResponseCode(200)
                    .addHeader("Content-Type", "application/octet-stream")
                    .setBody(Buffer().write(signature))
            )
            assertEquals(
                CandidateProber.MediaProbeResult.Verified(mime, signature.size.toLong()),
                prober().probeMedia(server.url("/binary-$index").toString(), null)
            )
        }
    }

    @Test
    fun trusted_post_candidate_replays_body_and_custom_headers() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody("#EXTM3U\n#EXT-X-ENDLIST")
        )
        val requestData = MediaRequestData(
            method = "POST",
            body = "asset=42",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Authorization" to "Bearer test"
            )
        )

        val result = prober().probeMedia(server.url("/session-stream").toString(), null, requestData)

        assertTrue(result is CandidateProber.MediaProbeResult.Verified)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("asset=42", request.body.readUtf8())
        assertEquals("Bearer test", request.getHeader("Authorization"))
        assertEquals(null, request.getHeader("Range"))
    }

    @Test
    fun range_proved_206_with_content_range_yields_the_authoritative_total() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-0/123456")
                .setBody("x")
        )

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Verified(123456L), result)
        val recorded = server.takeRequest()
        assertEquals("bytes=0-0", recorded.getHeader("Range"))
        assertEquals(HttpUserAgent.BROWSER, recorded.getHeader("User-Agent"))
    }

    @Test
    fun range_ignoring_200_with_content_length_yields_the_stated_total() = runBlocking {
        // MockWebServer derives Content-Length from the body, so a 5000-byte
        // body is a server that states a 5000-byte total.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(ByteArray(5000)))
        )

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Verified(5000L), result)
        // The probe still *asks* for the range; the server simply ignored it.
        assertEquals("bytes=0-0", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun document_content_type_on_a_plain_response_is_junk() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>please log in</html>")
        )

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Junk, result)
    }

    @Test
    fun document_content_type_on_a_range_response_is_junk() = runBlocking {
        // Login walls can answer the range request itself; the junk check
        // must win over the 206 (same shape HttpDownloadWorker rejects).
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-0/123456")
                .addHeader("Content-Type", "text/html")
                .setBody("<html/>")
        )

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Junk, result)
    }

    @Test
    fun forbidden_is_a_definitive_rejection() = runBlocking {
        // 403/404/410 mean the same request the download worker would send
        // already failed — retrying cannot help, so the pipeline reports the
        // code instead of queueing a doomed task (live 2026-11-20 case).
        server.enqueue(MockResponse().setResponseCode(403).setBody("denied"))

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Rejected(403), result)
    }

    @Test
    fun gone_is_a_definitive_rejection_too() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        val result = prober().probe(mediaUrl(), referer = null)

        assertEquals(CandidateProber.ProbeResult.Rejected(404), result)
    }

    @Test
    fun range_without_content_range_or_length_is_unverified() = runBlocking {
        // 206 with no Content-Range, then a 200 with a chunked body (no
        // Content-Length header at all): nothing the probe can prove.
        server.enqueue(MockResponse().setResponseCode(206).setBody("x"))
        server.enqueue(MockResponse().setResponseCode(200).setChunkedBody("media", 5))

        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
        server.takeRequest()
        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }

    @Test
    fun page_context_headers_follow_the_download_engine_contract() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(206).addHeader("Content-Range", "bytes 0-0/10"))
        val pageUrl = "https://watch.example.com/videos/42"
        val target = mediaUrl()
        val context = PageContextHeaders { url, referer ->
            mapOf(
                "Referer" to (referer ?: ""),
                "X-Nova-Page" to pageUrl,
                "X-Nova-Target" to url
            )
        }

        prober(context).probe(target, referer = pageUrl)

        val recorded = server.takeRequest()
        assertEquals(pageUrl, recorded.getHeader("Referer"))
        assertEquals(pageUrl, recorded.getHeader("X-Nova-Page"))
        assertEquals(target, recorded.getHeader("X-Nova-Target"))
    }

    @Test
    fun cancelling_the_caller_aborts_the_in_flight_probe_call() = runBlocking {
        // The server accepts the connection but never answers; only the
        // probe's own cancellation wiring can end the call.
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val callCanceled = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .readTimeout(5, TimeUnit.SECONDS)
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    callCanceled.countDown()
                }
            })
            .build()
        val prober = CandidateProber(client)
        val url = mediaUrl()

        val job = launch(Dispatchers.IO) { prober.probe(url, referer = null) }
        // Give the probe a moment to reach the server, then cancel mid-flight.
        delay(250)
        job.cancelAndJoin()

        assertTrue("probe call was not cancelled with its coroutine", callCanceled.await(2, TimeUnit.SECONDS))
    }

    @Test
    fun uppercase_document_content_type_with_charset_is_still_junk() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "Text/HTML; Charset=UTF-8")
                .setBody("<html/>")
        )

        assertEquals(CandidateProber.ProbeResult.Junk, prober().probe(mediaUrl(), null))
    }

    @Test
    fun json_document_content_type_is_junk() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "APPLICATION/JSON")
                .setBody("{}")
        )

        assertEquals(CandidateProber.ProbeResult.Junk, prober().probe(mediaUrl(), null))
    }

    @Test
    fun zero_length_body_yields_unverified() = runBlocking {
        // A stated length of 0 proves nothing, so the candidate stays size-less
        // instead of misleading the sheet with a 0-byte total.
        server.enqueue(
            MockResponse().setResponseCode(200).addHeader("Content-Length", "0").setBody("")
        )

        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }

    @Test
    fun uppercase_content_range_keyword_is_accepted() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "BYTES 0-0/2048")
                .setBody("x")
        )

        assertEquals(CandidateProber.ProbeResult.Verified(2048L), prober().probe(mediaUrl(), null))
    }

    @Test
    fun wildcard_or_nonzero_start_content_range_is_unverified() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-0/*")
                .setBody("x")
        )
        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
        server.takeRequest()

        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 5-5/100")
                .setBody("x")
        )
        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }

    @Test
    fun connection_failure_is_unverified_and_never_throws() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }

    // ---- neutral domain robustness ----

    @Test
    fun charset_on_206_range_is_still_verified() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-0/123456")
                .addHeader("Content-Type", "video/mp4; charset=utf-8")
                .setBody("x")
        )
        assertEquals(CandidateProber.ProbeResult.Verified(123456L), prober().probe(mediaUrl(), null))
    }

    @Test
    fun charset_on_200_response_is_still_verified() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "video/mp4; charset=UTF-8")
                .setBody(Buffer().write(ByteArray(5000)))
        )
        assertEquals(CandidateProber.ProbeResult.Verified(5000L), prober().probe(mediaUrl(), null))
    }

    @Test
    fun uppercase_media_content_type_is_not_junk() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "VIDEO/MP4; charset=UTF-8")
                .addHeader("Content-Length", "5000")
                .setBody(Buffer().write(ByteArray(5000)))
        )
        assertEquals(CandidateProber.ProbeResult.Verified(5000L), prober().probe(mediaUrl(), null))
    }

    @Test
    fun no_content_range_on_204_is_unverified() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204).setBody(""))
        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }

    @Test
    fun no_content_range_on_206_is_unverified() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(206).setBody("x"))
        assertEquals(CandidateProber.ProbeResult.Unverified, prober().probe(mediaUrl(), null))
    }
}
