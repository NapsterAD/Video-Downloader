package com.nova.downloader

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.HttpDownloadWorker
import com.nova.downloader.engine.downloader.MediaResponseGuard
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HttpDownloadWorkerTest {

    private val payload = "0123456789".toByteArray()
    private val etag = "\"v1\""
    private val lastModified = "Mon, 01 Jan 2024 00:00:00 GMT"

    private fun task(url: String, localBytes: Long = 0L, total: Long = payload.size.toLong()) = DownloadTask(
        id = "dl-test",
        title = "test clip",
        sourceUrl = url,
        resolvedUrl = url,
        format = "MP4",
        quality = "1080p",
        totalBytes = total,
        downloadedBytes = localBytes,
        status = DownloadStatus.QUEUED,
        etag = etag.takeIf { localBytes > 0 },
        lastModified = lastModified.takeIf { localBytes > 0 }
    )

    @Test
    fun fresh_download_writes_complete_file() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(payload))
                .addHeader("ETag", etag).addHeader("Last-Modified", lastModified)
        )
        server.start()
        val dir = Files.createTempDirectory("nova-fresh").toFile()
        val destination = File(dir, "video.mp4")

        val result = HttpDownloadWorker(OkHttpClient()).download(task(server.url("/v.mp4").toString()), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test
    fun verified_partial_response_appends_bytes() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 5-9/10")
                .addHeader("ETag", etag).addHeader("Last-Modified", lastModified)
                .setBody(Buffer().write(payload, 5, 5))
        )
        server.start()
        val dir = Files.createTempDirectory("nova-resume").toFile()
        val destination = File(dir, "video.mp4")
        File(dir, "video.mp4.part").writeBytes(payload.copyOfRange(0, 5))

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/v.mp4").toString(), localBytes = 5), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        assertEquals("bytes=5-", server.takeRequest().getHeader("Range"))
        server.shutdown()
    }

    @Test
    fun misaligned_range_without_identity_restarts_instead_of_appending() = runTest {
        // Servers that omit ETag/Last-Modified still must not let a 206 whose
        // window starts anywhere but our byte count append to the partial.
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 6-9/10")
                .setBody(Buffer().write(payload, 6, 4))
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        val dir = Files.createTempDirectory("nova-unidentified-resume").toFile()
        val destination = File(dir, "video.mp4")
        File(dir, "video.mp4.part").writeBytes(payload.copyOfRange(0, 5))

        val noIdentity = task(server.url("/v.mp4").toString(), localBytes = 5)
            .copy(etag = null, lastModified = null)
        val result = HttpDownloadWorker(OkHttpClient()).download(
            noIdentity, destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        // No identity → the worker never sends a Range; a misbehaving 206
        // still triggers a clean restart.
        assertEquals(null, server.takeRequest().getHeader("Range"))
        server.shutdown()
    }

    @Test
    fun unknown_total_is_taken_from_the_partial_content_range() = runTest {
        // No task total (the grab flow could not probe one). A 206 slice
        // states the real object length in Content-Range; Content-Length would
        // only describe the slice, so the recorded total must come from the
        // range or the file would look complete at 5 bytes.
        val whole = ByteArray(40) { it.toByte() }
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 0-19/40")
                .addHeader("ETag", etag)
                .setBody(Buffer().write(whole, 0, 20))
        )
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 20-39/40")
                .addHeader("ETag", etag)
                .setBody(Buffer().write(whole, 20, 20))
        )
        server.start()
        val dir = Files.createTempDirectory("nova-range-total").toFile()
        val destination = File(dir, "video.mp4")

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/v.mp4").toString(), total = 0L), destination, dir, onProgress = { _, _ -> }
        )
        assertTrue(result.completed)
        assertEquals(40L, result.totalBytes)
        assertEquals(40L, result.downloadedBytes)
        assertArrayEquals(whole, destination.readBytes())
        server.shutdown()
    }

    @Test
    fun server_ignoring_range_restarts_from_zero() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write("XXXXX".toByteArray()))
                .addHeader("ETag", "\"stale\"").addHeader("Last-Modified", lastModified)
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(payload))
                .addHeader("ETag", etag).addHeader("Last-Modified", lastModified)
        )
        server.start()
        val dir = Files.createTempDirectory("nova-restart").toFile()
        val destination = File(dir, "video.mp4")
        File(dir, "video.mp4.part").writeBytes("XXXXX".toByteArray())

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/v.mp4").toString(), localBytes = 5), destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        assertEquals(2, server.requestCount)
        server.shutdown()
    }

    @Test
    fun changed_resource_identity_restarts() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 5-9/10")
                .addHeader("ETag", "\"v2\"").addHeader("Last-Modified", "Tue, 02 Jan 2024 00:00:00 GMT")
                .setBody(Buffer().write(payload, 5, 5))
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(payload))
                .addHeader("ETag", "\"v2\"").addHeader("Last-Modified", "Tue, 02 Jan 2024 00:00:00 GMT")
        )
        server.start()
        val dir = Files.createTempDirectory("nova-identity").toFile()
        val destination = File(dir, "video.mp4")
        File(dir, "video.mp4.part").writeBytes(payload.copyOfRange(0, 5))

        HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/v.mp4").toString(), localBytes = 5), destination, dir, onProgress = { _, _ -> })

        assertArrayEquals(payload, destination.readBytes())
        assertEquals(2, server.requestCount)
        server.shutdown()
    }

    @Test
    fun server_error_propagates_without_writing_destination() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
        server.start()
        val dir = Files.createTempDirectory("nova-error").toFile()
        val destination = File(dir, "video.mp4")

        val error = runCatching {
            HttpDownloadWorker(OkHttpClient()).download(
                task(server.url("/v.mp4").toString()), destination, allowedRoot = dir,
                onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error?.message?.contains("503") == true)
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun destination_outside_root_is_rejected() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        val root = Files.createTempDirectory("nova-root").toFile()
        val outside = File(Files.createTempDirectory("nova-outside").toFile(), "escape.mp4")

        val error = runCatching {
            HttpDownloadWorker(OkHttpClient()).download(task(server.url("/v.mp4").toString()), outside, root, onProgress = { _, _ -> })
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        server.shutdown()
    }

    @Test
    fun page_context_headers_are_sent_with_the_download_request() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        val dir = Files.createTempDirectory("nova-headers").toFile()
        val destination = File(dir, "video.mp4")
        val pageUrl = "https://watch.example.com/videos/42"
        val context = PageContextHeaders { targetUrl, referer ->
            mapOf(
                "Referer" to (referer ?: ""),
                "X-Nova-Page" to pageUrl,
                "X-Nova-Target" to targetUrl
            )
        }
        val mediaUrl = server.url("/v.mp4").toString()

        HttpDownloadWorker(OkHttpClient(), context).download(
            task(mediaUrl).copy(pageUrl = pageUrl), destination, dir, onProgress = { _, _ -> })

        val recorded = server.takeRequest()
        assertEquals(pageUrl, recorded.getHeader("Referer"))
        assertEquals(pageUrl, recorded.getHeader("X-Nova-Page"))
        assertEquals(mediaUrl, recorded.getHeader("X-Nova-Target"))
        assertEquals(HttpUserAgent.BROWSER, recorded.getHeader("User-Agent"))
        server.shutdown()
    }

    @Test
    fun html_response_fails_the_task_without_writing() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>please log in</html>")
        )
        server.start()
        val dir = Files.createTempDirectory("nova-junk").toFile()
        val destination = File(dir, "video.mp4")

        val error = runCatching {
            HttpDownloadWorker(OkHttpClient()).download(
                task(server.url("/v.mp4").toString()), destination, dir, onProgress = { _, _ -> })
        }.exceptionOrNull()

        assertTrue(error is IOException)
        assertEquals(MediaResponseGuard.JUNK_MESSAGE, error?.message)
        assertTrue(!destination.exists())
        assertTrue(!File(dir, "video.mp4.part").exists())
        server.shutdown()
    }

    @Test
    fun html_response_on_the_resume_path_fails_before_appending() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes 5-9/10")
                .addHeader("ETag", etag).addHeader("Last-Modified", lastModified)
                .addHeader("Content-Type", "text/html")
                .setBody(Buffer().write("<html/>".toByteArray()))
        )
        server.start()
        val dir = Files.createTempDirectory("nova-junk-resume").toFile()
        val destination = File(dir, "video.mp4")
        val part = File(dir, "video.mp4.part")
        part.writeBytes(payload.copyOfRange(0, 5))

        val error = runCatching {
            HttpDownloadWorker(OkHttpClient()).download(
                task(server.url("/v.mp4").toString(), localBytes = 5), destination, dir,
                onProgress = { _, _ -> })
        }.exceptionOrNull()

        assertEquals(MediaResponseGuard.JUNK_MESSAGE, error?.message)
        assertTrue(!destination.exists())
        // The verified 5 local bytes are untouched, nothing from the junk page.
        assertArrayEquals(payload.copyOfRange(0, 5), part.readBytes())
        server.shutdown()
    }

    /** Serves any "bytes=a-b" request with the matching payload slice, 206 + Content-Range. */
    private fun rangeAwareDispatcher(
        payload: ByteArray,
        ranges: MutableList<String>,
        responseEtag: String = etag
    ): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val range = request.getHeader("Range") ?: ""
            val match = Regex("""bytes=(\d+)-(\d*)""").matchEntire(range)
            if (match == null) {
                return MockResponse().setResponseCode(200)
                    .addHeader("ETag", responseEtag).addHeader("Last-Modified", lastModified)
                    .setBody(Buffer().write(payload))
            }
            synchronized(ranges) { ranges += range }
            val start = match.groupValues[1].toLong()
            val end = match.groupValues[2].toLongOrNull() ?: (payload.size - 1L)
            return MockResponse().setResponseCode(206)
                .addHeader("Content-Range", "bytes $start-$end/${payload.size}")
                .addHeader("ETag", responseEtag).addHeader("Last-Modified", lastModified)
                .setBody(Buffer().write(payload, start.toInt(), (end - start + 1).toInt()))
        }
    }

    private fun largePayload(): ByteArray = ByteArray(4 * 1024 * 1024) { index ->
        (index % 251).toByte()
    }

    @Test
    fun large_fresh_download_splits_into_parallel_ranges() = runTest {
        val payload = largePayload()
        val server = MockWebServer()
        val ranges = mutableListOf<String>()
        server.dispatcher = rangeAwareDispatcher(payload, ranges)
        server.start()
        val dir = Files.createTempDirectory("nova-parallel").toFile()
        val destination = File(dir, "video.mp4")

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/big.mp4").toString(), total = payload.size.toLong()),
            destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertEquals(payload.size.toLong(), result.totalBytes)
        assertEquals(etag, result.etag)
        assertArrayEquals(payload, destination.readBytes())
        // Probe plus one request per range — all range-honoring transfers.
        assertEquals(setOf("bytes=0-0"), ranges.filter { it == "bytes=0-0" }.toSet())
        assertEquals(
            setOf(
                "bytes=0-1048575", "bytes=1048576-2097151",
                "bytes=2097152-3145727", "bytes=3145728-4194303"
            ),
            ranges.filterNot { it == "bytes=0-0" }.toSet()
        )
        assertEquals(5, server.requestCount)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        server.shutdown()
    }

    @Test
    fun range_unaware_server_falls_back_to_the_sequential_path() = runTest {
        val payload = largePayload()
        val server = MockWebServer()
        // Probe (ignored Range) and sequential full download.
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        val dir = Files.createTempDirectory("nova-no-range").toFile()
        val destination = File(dir, "video.mp4")

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/big.mp4").toString(), total = payload.size.toLong()),
            destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        assertEquals(2, server.requestCount)
        assertEquals("bytes=0-0", server.takeRequest().getHeader("Range"))
        assertNull(server.takeRequest().getHeader("Range"))
        server.shutdown()
    }

    @Test
    fun parallel_resume_requests_only_the_missing_ranges() = runTest {
        val payload = largePayload()
        val server = MockWebServer()
        val ranges = mutableListOf<String>()
        server.dispatcher = rangeAwareDispatcher(payload, ranges)
        server.start()
        val dir = Files.createTempDirectory("nova-part-resume").toFile()
        val destination = File(dir, "video.mp4")
        val partSize = payload.size.toLong() / 4
        val half = partSize / 2
        // A cancelled parallel run left the first half of every range on disk.
        (0 until 4).forEach { index ->
            val start = index * partSize
            File(dir, "video.mp4.p$index.part").writeBytes(
                payload.copyOfRange(start.toInt(), (start + half).toInt())
            )
        }
        val progress = mutableListOf<Pair<Long, Long>>()

        val result = HttpDownloadWorker(OkHttpClient()).download(
            // Relaunch carries the persisted identity of the first attempt.
            task(server.url("/big.mp4").toString(), localBytes = 1, total = payload.size.toLong()),
            destination, dir,
            onProgress = { bytes, total -> progress += bytes to total }
        )

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        // Only the second half of each range is fetched again.
        assertEquals(
            setOf(
                "bytes=524288-1048575", "bytes=1572864-2097151",
                "bytes=2621440-3145727", "bytes=3670016-4194303"
            ),
            ranges.filterNot { it == "bytes=0-0" }.toSet()
        )
        assertEquals(5, server.requestCount)
        // The first progress report already counts the sidecar bytes on disk.
        assertEquals(half * 4, progress.first().first)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        server.shutdown()
    }

    @Test
    fun complete_sidecar_is_not_downloaded_again() = runTest {
        val payload = largePayload()
        val server = MockWebServer()
        val ranges = mutableListOf<String>()
        server.dispatcher = rangeAwareDispatcher(payload, ranges)
        server.start()
        val dir = Files.createTempDirectory("nova-complete-sidecar").toFile()
        val destination = File(dir, "video.mp4")
        val partSize = payload.size.toLong() / 4
        // A cancelled parallel run left the SECOND range fully downloaded.
        val p1 = File(dir, "video.mp4.p1.part")
        p1.writeBytes(payload.copyOfRange(partSize.toInt(), (2 * partSize).toInt()))

        val result = HttpDownloadWorker(OkHttpClient()).download(
            // Relaunch carries the persisted identity the probe re-confirms.
            task(server.url("/big.mp4").toString(), localBytes = 1, total = payload.size.toLong()),
            destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        // Part 1 is complete and its identity was re-confirmed by the probe:
        // the server must never be asked for that range again.
        val requested = ranges.filterNot { it == "bytes=0-0" }.toSet()
        assertTrue("bytes=1048576-2097151" !in requested)
        assertEquals(
            setOf("bytes=0-1048575", "bytes=2097152-3145727", "bytes=3145728-4194303"),
            requested
        )
        assertEquals(4, server.requestCount)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        server.shutdown()
    }

    @Test
    fun identity_change_re_downloads_every_range() = runTest {
        val payload = largePayload()
        val server = MockWebServer()
        val ranges = mutableListOf<String>()
        // The server now answers with a different ETag than the stored one.
        server.dispatcher = rangeAwareDispatcher(payload, ranges, responseEtag = "\"v2\"")
        server.start()
        val dir = Files.createTempDirectory("nova-identity-wipe").toFile()
        val destination = File(dir, "video.mp4")
        val partSize = payload.size.toLong() / 4
        // ...including a fully-complete middle sidecar from the stale run.
        File(dir, "video.mp4.p1.part").writeBytes(
            payload.copyOfRange(partSize.toInt(), (2 * partSize).toInt())
        )

        val result = HttpDownloadWorker(OkHttpClient()).download(
            task(server.url("/big.mp4").toString(), localBytes = 1, total = payload.size.toLong()),
            destination, dir, onProgress = { _, _ -> })

        assertTrue(result.completed)
        assertArrayEquals(payload, destination.readBytes())
        // The conflicting identity wiped every sidecar, so all four ranges
        // (even the complete one) are fetched again under the new identity.
        assertEquals(
            setOf(
                "bytes=0-1048575", "bytes=1048576-2097151",
                "bytes=2097152-3145727", "bytes=3145728-4194303"
            ),
            ranges.filterNot { it == "bytes=0-0" }.toSet()
        )
        assertEquals("\"v2\"", result.etag)
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        server.shutdown()
    }

    /**
     * Engine-wide cancellation hardening: the worker must bridge OkHttp's
     * async enqueue through a cancellable suspension, so cancelling the
     * caller aborts a call that is blocked in the socket read — the 30 s
     * read timeout means ONLY cancellation can end this download.
     */
    @Test
    fun cancelling_the_caller_promptly_aborts_a_stalled_download() = runTest {
        // The dispatcher accepts the connection, records the request, then
        // never writes a byte (SocketPolicy.NO_RESPONSE): the worker's call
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
        val dir = Files.createTempDirectory("nova-cancel").toFile()
        val destination = File(dir, "video.mp4")
        val client = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    callCanceled.countDown()
                }
            })
            .build()

        val job = launch(Dispatchers.IO) {
            HttpDownloadWorker(client).download(
                task(server.url("/v.mp4").toString()), destination, dir, onProgress = { _, _ -> })
        }
        // Deterministic mid-flight point: the request reached the server and
        // the response will never come.
        assertTrue("stalled request never reached the server", stalled.await(5, TimeUnit.SECONDS))

        val started = System.nanoTime()
        job.cancelAndJoin()
        val joinMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

        assertTrue("cancel join took ${joinMs} ms; the stalled call outlived its caller", joinMs < 2_000)
        assertTrue("the stalled call was not cancelled with its coroutine", callCanceled.await(2, TimeUnit.SECONDS))
        assertTrue(!destination.exists())
        server.shutdown()
    }
}
