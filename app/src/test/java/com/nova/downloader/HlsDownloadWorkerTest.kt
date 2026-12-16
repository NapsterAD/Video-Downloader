package com.nova.downloader

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.MediaResponseGuard
import com.nova.downloader.engine.hls.HlsCipher
import com.nova.downloader.engine.hls.HlsDownloadWorker
import com.nova.downloader.engine.muxer.AvMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class HlsDownloadWorkerTest {

    private fun task(url: String) = DownloadTask(
        id = "hls-test",
        title = "stream",
        sourceUrl = url,
        resolvedUrl = url,
        format = "MP4",
        quality = "Adaptive",
        totalBytes = 0L,
        downloadedBytes = 0L,
        status = DownloadStatus.QUEUED
    )

    /** The classic deliverable: remux fails, the honest .ts file is kept. */
    private fun worker(): HlsDownloadWorker =
        HlsDownloadWorker(OkHttpClient(), PageContextHeaders.NONE, FakeAvMuxer(remuxResult = false))

    private fun worker(muxer: AvMuxer, context: PageContextHeaders = PageContextHeaders.NONE) =
        HlsDownloadWorker(OkHttpClient(), context, muxer)

    @Test
    fun master_playlist_downloads_best_variant_segments_in_order() = runTest {
        val server = MockWebServer()
        val low = "LOW".toByteArray()
        val highA = "HIGH-A".toByteArray()
        val highB = "HIGH-B".toByteArray()

        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=400000
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000
            high/index.m3u8
        """.trimIndent()
        val highPlaylist = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:4.0,
            a.ts
            #EXTINF:4.0,
            b.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val init = "INIT".toByteArray()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when (request.path) {
                    "/master.m3u8" -> master.toByteArray()
                    "/high/index.m3u8" -> highPlaylist.toByteArray()
                    "/high/init.mp4" -> init
                    "/high/a.ts" -> highA
                    "/high/b.ts" -> highB
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(Buffer().write(body))
            }
        }
        server.start()

        val dir = Files.createTempDirectory("nova-hls").toFile()
        val destination = File(dir, "video.ts")
        val progress = mutableListOf<Pair<Long, Long>>()

        val result = worker().download(
            task = task(server.url("/master.m3u8").toString()),
            destination = destination,
            allowedRoot = dir,
            onProgress = { bytes, total -> progress.add(bytes to total) }
        )

        assertTrue(result.completed)
        assertEquals(null, result.fileName)
        val expected = init + highA + highB
        assertArrayEquals(expected, destination.readBytes())
        assertEquals(expected.size.toLong(), result.downloadedBytes)
        // Completed size must be the real file size, not the bandwidth estimate.
        assertEquals(expected.size.toLong(), result.totalBytes)
        assertEquals(5, server.requestCount)
        assertEquals("/master.m3u8", server.takeRequest().path)
        // Highest-bandwidth variant wins.
        assertEquals("/high/index.m3u8", server.takeRequest().path)
        assertEquals("/high/init.mp4", server.takeRequest().path)
        assertEquals(
            setOf("/high/a.ts", "/high/b.ts"),
            setOf(server.takeRequest().path, server.takeRequest().path)
        )
        assertTrue(progress.isNotEmpty())
        server.shutdown()
    }

    @Test
    fun segment_fetches_are_bounded_concurrent_and_appended_in_playlist_order() = runTest {
        val server = MockWebServer()
        val payloads = linkedMapOf(
            "/s1.ts" to "one".toByteArray(),
            "/s2.ts" to "two".toByteArray(),
            "/s3.ts" to "three".toByteArray(),
            "/s4.ts" to "four".toByteArray()
        )
        val playlist = buildString {
            appendLine("#EXTM3U")
            payloads.keys.forEach { path ->
                appendLine("#EXTINF:2.0,")
                appendLine(path.removePrefix("/"))
            }
            appendLine("#EXT-X-ENDLIST")
        }
        val active = AtomicInteger(0)
        val maximum = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/media.m3u8") {
                    return MockResponse().setBody(playlist)
                }
                val bytes = payloads[request.path]
                    ?: return MockResponse().setResponseCode(404)
                val inFlight = active.incrementAndGet()
                maximum.updateAndGet { current -> maxOf(current, inFlight) }
                Thread.sleep(150)
                active.decrementAndGet()
                return MockResponse().setBody(Buffer().write(bytes))
            }
        }
        server.start()
        val dir = Files.createTempDirectory("nova-hls-concurrency").toFile()
        val destination = File(dir, "ordered.ts")

        worker().download(
            task(server.url("/media.m3u8").toString()),
            destination,
            dir,
            onProgress = { _, _ -> }
        )

        assertArrayEquals(
            payloads.values.reduce { acc, bytes -> acc + bytes },
            destination.readBytes()
        )
        assertTrue("segment requests were serial: max=$maximum", maximum.get() > 1)
        assertTrue("unbounded segment concurrency: max=$maximum", maximum.get() <= 4)
        server.shutdown()
    }

    @Test
    fun media_playlist_url_is_accepted_directly() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            only.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(MockResponse().setBody(Buffer().write("DATA".toByteArray())))
        server.start()

        val dir = Files.createTempDirectory("nova-hls-media").toFile()
        val destination = File(dir, "only.ts")

        worker().download(
            task = task(server.url("/media.m3u8").toString()),
            destination = destination,
            allowedRoot = dir,
            onProgress = { _, _ -> }
        )

        assertArrayEquals("DATA".toByteArray(), destination.readBytes())
        assertEquals(2, server.requestCount)
        server.shutdown()
    }

    @Test
    fun redirected_media_playlist_resolves_segments_from_the_final_url() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", "/cdn/session/index.m3u8?sig=a%2Fb")
        )
        server.enqueue(
            MockResponse().setBody(
                """
                #EXTM3U
                #EXTINF:2.0,
                segments/only.ts?sig=x%2By
                #EXT-X-ENDLIST
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setBody("DATA"))
        server.start()

        val dir = Files.createTempDirectory("nova-hls-redirect").toFile()
        val destination = File(dir, "redirected.ts")
        worker().download(
            task(server.url("/watch/playlist").toString()),
            destination,
            dir,
            onProgress = { _, _ -> }
        )

        assertEquals("/watch/playlist", server.takeRequest().path)
        assertEquals("/cdn/session/index.m3u8?sig=a%2Fb", server.takeRequest().path)
        assertEquals("/cdn/session/segments/only.ts?sig=x%2By", server.takeRequest().path)
        assertArrayEquals("DATA".toByteArray(), destination.readBytes())
        server.shutdown()
    }

    @Test
    fun failing_segment_propagates_error_without_final_file() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            missing.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()

        val dir = Files.createTempDirectory("nova-hls-error").toFile()
        val destination = File(dir, "broken.ts")

        val error = runCatching {
            worker().download(
                task = task(server.url("/media.m3u8").toString()),
                destination = destination,
                allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message?.contains("404") == true)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun html_segment_response_fails_the_task_instead_of_corrupting_the_stream() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            login-wall.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>sign in to watch</html>")
        )
        server.start()

        val dir = Files.createTempDirectory("nova-hls-junk").toFile()
        val destination = File(dir, "walled.ts")

        val error = runCatching {
            worker().download(
                task = task(server.url("/media.m3u8").toString()),
                destination = destination,
                allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertEquals(MediaResponseGuard.JUNK_MESSAGE, error?.message)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun page_context_headers_are_sent_on_manifest_and_segment_requests() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            only.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(MockResponse().setBody(Buffer().write("DATA".toByteArray())))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-headers").toFile()
        val destination = File(dir, "only.ts")
        val pageUrl = "https://watch.example.com/watch/7"
        val context = PageContextHeaders { _, referer -> mapOf("Referer" to (referer ?: "none")) }
        val mediaUrl = server.url("/media.m3u8").toString()

        worker(FakeAvMuxer(remuxResult = false), context).download(
            task(mediaUrl).copy(pageUrl = pageUrl), destination, dir, onProgress = { _, _ -> })

        repeat(2) {
            val recorded = server.takeRequest()
            assertEquals(pageUrl, recorded.getHeader("Referer"))
            assertEquals(HttpUserAgent.BROWSER, recorded.getHeader("User-Agent"))
        }
        assertArrayEquals("DATA".toByteArray(), destination.readBytes())
        server.shutdown()
    }

    @Test
    fun successful_remux_replaces_the_ts_deliverable_with_mp4() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            a.ts
            #EXTINF:2.0,
            b.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val a = "AAAA".toByteArray()
        val b = "BBBB".toByteArray()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/media.m3u8" -> MockResponse().setBody(playlist)
                "/a.ts" -> MockResponse().setBody(Buffer().write(a))
                "/b.ts" -> MockResponse().setBody(Buffer().write(b))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()

        val dir = Files.createTempDirectory("nova-hls-remux").toFile()
        val destination = File(dir, "stream.ts")

        val result = worker(FakeAvMuxer()).download(
            task(server.url("/media.m3u8").toString()), destination, dir, onProgress = { _, _ -> })

        val mp4 = File(dir, "stream.mp4")
        assertTrue(result.completed)
        assertTrue(mp4.exists())
        assertArrayEquals(a + b, mp4.readBytes())
        // The .ts deliverable and the temporary part are both gone.
        assertTrue(!destination.exists())
        assertTrue(!File(dir, "stream.ts.part").exists())
        assertEquals("stream.mp4", result.fileName)
        assertEquals("video/mp4", result.mimeType)
        server.shutdown()
    }

    @Test
    fun remux_is_skipped_when_the_muxer_refuses_the_codec_set() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXTINF:2.0,
            only.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(MockResponse().setBody(Buffer().write("DATA".toByteArray())))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-ts").toFile()
        val destination = File(dir, "stream.ts")

        val result = worker(FakeAvMuxer(remuxResult = false)).download(
            task(server.url("/media.m3u8").toString()), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertEquals(null, result.fileName)
        assertArrayEquals("DATA".toByteArray(), destination.readBytes())
        server.shutdown()
    }

    @Test
    fun legacy_hls_row_with_mp4_destination_publishes_an_honest_ts_fallback() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                #EXTM3U
                #EXTINF:2.0,
                only.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setBody("DATA"))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-legacy-name").toFile()
        val legacyDestination = File(dir, "legacy.mp4")

        val result = worker(FakeAvMuxer(remuxResult = false)).download(
            task(server.url("/manifest").toString()),
            legacyDestination,
            dir,
            onProgress = { _, _ -> }
        )

        val ts = File(dir, "legacy.ts")
        assertEquals("legacy.ts", result.fileName)
        assertEquals("video/mp2t", result.mimeType)
        assertTrue(ts.exists())
        assertArrayEquals("DATA".toByteArray(), ts.readBytes())
        assertTrue(!legacyDestination.exists())
        server.shutdown()
    }

    /**
     * An EXT-X-BYTERANGE slice that does not arrive at its declared length
     * would leave a hole in the stream; the ranged answer is therefore proven
     * before any byte is written, and the task fails honestly.
     */
    @Test
    fun a_ranged_segment_of_the_wrong_length_fails_before_publishing() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:6@0
            media.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        // Declared 6 bytes, served 3: the range contract was not honoured.
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-5/6")
                .setBody("abc")
        )
        server.start()
        val dir = Files.createTempDirectory("nova-hls-short").toFile()
        val destination = File(dir, "short.ts")

        val error = runCatching {
            worker().download(
                task = task(server.url("/media.m3u8").toString()),
                destination = destination,
                allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message?.contains("range mismatch", true) == true)
        assertTrue(!destination.exists())
        // The ranged request really was ranged.
        server.takeRequest()
        assertEquals("bytes=0-5", server.takeRequest().getHeader("Range"))
        server.shutdown()
    }

    @Test
    fun a_ranged_segment_answered_from_the_wrong_offset_fails() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:6@0
            media.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        // Correct byte count, wrong window: a length-only check would accept
        // these foreign bytes into the stream.
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 1-6/10")
                .setBody("abcdef")
        )
        server.start()
        val dir = Files.createTempDirectory("nova-hls-shift").toFile()
        val destination = File(dir, "shift.ts")

        val error = runCatching {
            worker().download(
                task = task(server.url("/media.m3u8").toString()),
                destination = destination,
                allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message?.contains("range", true) == true)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun init_segment_byte_range_is_requested_and_proven() = runTest {
        val server = MockWebServer()
        val playlist = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="4@0"
            #EXTINF:2.0,
            only.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setBody(playlist))
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-3/4")
                .setBody("INIT")
        )
        server.enqueue(MockResponse().setBody(Buffer().write("DATA".toByteArray())))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-init-range").toFile()
        val destination = File(dir, "init-range.ts")

        val result = worker().download(
            task(server.url("/media.m3u8").toString()), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals("INIT".toByteArray() + "DATA".toByteArray(), destination.readBytes())
        server.takeRequest()
        assertEquals("bytes=0-3", server.takeRequest().getHeader("Range"))
        server.shutdown()
    }

    private fun encrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plain)
    }

    @Test
    fun aes128_segments_are_decrypted_with_explicit_and_sequence_ivs() = runTest {
        val server = MockWebServer()
        val key = ByteArray(16) { (it * 7 + 3).toByte() }
        val plainA = "alpha plaintext segment".toByteArray()
        val plainB = "beta plaintext segment, a bit longer".toByteArray()
        // First segment: explicit IV from the playlist; second: sequence IV (0 + 1).
        val cipherA = encrypt(plainA, key, HlsCipher.parseIvHex("0x0000000000000000000000000000000a"))
        val cipherB = encrypt(plainB, key, HlsCipher.sequenceIv(1L))
        val playlist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="secret.key",IV=0x0000000000000000000000000000000a
            #EXTINF:2.0,
            a.ts
            #EXT-X-KEY:METHOD=AES-128,URI="secret.key"
            #EXTINF:2.0,
            b.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when (request.path) {
                    "/media.m3u8" -> playlist.toByteArray()
                    "/secret.key" -> key
                    "/a.ts" -> cipherA
                    "/b.ts" -> cipherB
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(Buffer().write(body))
            }
        }
        server.start()

        val dir = Files.createTempDirectory("nova-hls-aes").toFile()
        val destination = File(dir, "secure.ts")

        val result = worker(FakeAvMuxer(remuxResult = false)).download(
            task(server.url("/media.m3u8").toString()), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(plainA + plainB, destination.readBytes())
        // The shared key URL is fetched once and cached for both segments.
        assertEquals(4, server.requestCount)
        assertEquals("/media.m3u8", server.takeRequest().path)
        assertEquals("/secret.key", server.takeRequest().path)
        assertEquals(
            setOf("/a.ts", "/b.ts"),
            setOf(server.takeRequest().path, server.takeRequest().path)
        )
        server.shutdown()
    }

    @Test
    fun unsupported_hls_key_method_fails_early() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-KEY:METHOD=SAMPLE-AES,URI="key"
#EXTINF:6.0,
seg.ts
#EXT-X-ENDLIST
"""))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-sample-aes").toFile()
        val destination = File(dir, "secure.ts")
        val error = runCatching {
            worker().download(task(server.url("/media.m3u8").toString()), destination, dir, onProgress = { _, _ -> })
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("Unsupported HLS key method", true))
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun live_hls_without_endlist_fails_before_fetching_segments() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:6.0,
live.ts
"""))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-live").toFile()
        val destination = File(dir, "live.ts")

        val error = runCatching {
            worker().download(
                task(server.url("/live.m3u8").toString()),
                destination,
                dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message.orEmpty().contains("Live HLS", true))
        assertEquals(1, server.requestCount)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun drm_session_key_in_master_fails_before_fetching_variant() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="skd://asset",KEYFORMAT="com.apple.streamingkeydelivery"
#EXT-X-STREAM-INF:BANDWIDTH=1000000
video.m3u8
"""))
        server.start()
        val dir = Files.createTempDirectory("nova-hls-session-drm").toFile()
        val destination = File(dir, "protected.ts")

        val error = runCatching {
            worker().download(
                task(server.url("/master.m3u8").toString()),
                destination,
                dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message.orEmpty().contains("DRM", true))
        assertEquals(1, server.requestCount)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    /**
     * Engine-wide cancellation hardening: every fetch in this worker
     * (manifest, key, segment) bridges OkHttp's async enqueue through a
     * cancellable suspension, so cancelling the caller aborts a call
     * blocked in the socket read — the 30 s read timeout means ONLY
     * cancellation can end the transfer.
     */
    @Test
    fun cancelling_the_caller_promptly_aborts_a_stalled_manifest_fetch() = runTest {
        // The dispatcher accepts the connection, records the request, then
        // never writes a byte (SocketPolicy.NO_RESPONSE): the manifest fetch
        // blocks reading the status line until cancelled.
        val stalled = CountDownLatch(1)
        val callCanceled = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                stalled.countDown()
                return MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
            }
        }
        server.start()
        val dir = Files.createTempDirectory("nova-hls-cancel").toFile()
        val destination = File(dir, "stream.ts")
        val client = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    callCanceled.countDown()
                }
            })
            .build()

        val job = launch(Dispatchers.IO) {
            HlsDownloadWorker(client, PageContextHeaders.NONE, FakeAvMuxer(remuxResult = false)).download(
                task = task(server.url("/media.m3u8").toString()),
                destination = destination,
                allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }
        // Deterministic mid-flight point: the manifest request reached the
        // server and the response will never come.
        assertTrue("stalled request never reached the server", stalled.await(5, TimeUnit.SECONDS))

        val started = System.nanoTime()
        job.cancelAndJoin()
        val joinMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

        assertTrue("cancel join took ${joinMs} ms; the stalled fetch outlived its caller", joinMs < 2_000)
        assertTrue("the stalled call was not cancelled with its coroutine", callCanceled.await(2, TimeUnit.SECONDS))
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun split_audio_master_downloads_video_and_audio_renditions_and_merges_to_mp4() = runTest {
        val server = MockWebServer()
        val videoBytes = "VIDEO-TS".toByteArray()
        val audioBytes = "AUDIO-AAC".toByteArray()
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Main",DEFAULT=YES,URI="audio/main.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=1280x720,AUDIO="aud"
            video/main.m3u8
        """.trimIndent()
        val media = """
            #EXTM3U
            #EXTINF:4.0,
            seg.dat
            #EXT-X-ENDLIST
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = when (request.path) {
                    "/master.m3u8" -> master.toByteArray()
                    "/video/main.m3u8", "/audio/main.m3u8" -> media.toByteArray()
                    "/video/seg.dat" -> videoBytes
                    "/audio/seg.dat" -> audioBytes
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setBody(Buffer().write(body))
            }
        }
        server.start()

        val dir = Files.createTempDirectory("nova-hls-split-audio").toFile()
        val destination = File(dir, "clip.mp4")
        val fakeMuxer = FakeAvMuxer(remuxResult = true)
        val result = worker(fakeMuxer).download(
            task = task(server.url("/master.m3u8").toString()),
            destination = destination,
            allowedRoot = dir,
            onProgress = { _, _ -> }
        )

        assertTrue(result.completed)
        assertEquals("clip.mp4", result.fileName)
        assertEquals("video/mp4", result.mimeType)
        assertEquals(1, fakeMuxer.mergedInputs.size)
        assertArrayEquals(videoBytes + audioBytes, destination.readBytes())
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        server.shutdown()
    }
}
