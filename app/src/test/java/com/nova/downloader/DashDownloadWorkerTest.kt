package com.nova.downloader

import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.dash.DashDownloadWorker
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DashDownloadWorkerTest {

    private fun task(url: String) = DownloadTask(
        id = "dash-test",
        title = "dash stream",
        sourceUrl = url,
        resolvedUrl = url,
        format = "MP4",
        quality = "Adaptive",
        totalBytes = 0L,
        downloadedBytes = 0L,
        status = DownloadStatus.QUEUED
    )

    private val videoInit = "VI".toByteArray()
    private val videoSeg1 = "V1-SEGMENT".toByteArray()
    private val videoSeg2 = "V2-SEGMENT".toByteArray()
    private val audioInit = "AI".toByteArray()
    private val audioSeg1 = "A1-SEGMENT".toByteArray()
    private val audioSeg2 = "A2-SEGMENT".toByteArray()

    /** 8 s period, 4 s segments: one init + two media segments per track. */
    private val segmentedMpd = """
        <MPD>
          <Period duration="PT8.0S">
            <AdaptationSet contentType="video">
              <SegmentTemplate media="v/${'$'}RepresentationID${'$'}_${'$'}Number${'$'}.m4s" initialization="v/${'$'}RepresentationID${'$'}/init.mp4" duration="4" timescale="1"/>
              <Representation id="v720" bandwidth="2400000"/>
            </AdaptationSet>
            <AdaptationSet contentType="audio">
              <SegmentTemplate media="a/${'$'}RepresentationID${'$'}_${'$'}Number${'$'}.m4s" initialization="a/${'$'}RepresentationID${'$'}/init.mp4" duration="4" timescale="1"/>
              <Representation id="a64" bandwidth="64000"/>
            </AdaptationSet>
          </Period>
        </MPD>
    """.trimIndent()

    private val videoOnlyMpd = """
        <MPD>
          <Period duration="PT8.0S">
            <AdaptationSet contentType="video">
              <SegmentTemplate media="v/${'$'}RepresentationID${'$'}_${'$'}Number${'$'}.m4s" initialization="v/${'$'}RepresentationID${'$'}/init.mp4" duration="4" timescale="1"/>
              <Representation id="v720" bandwidth="2400000"/>
            </AdaptationSet>
          </Period>
        </MPD>
    """.trimIndent()

    private fun mediaServer(mpdBody: String): Pair<MockWebServer, MutableList<RecordedRequest>> {
        val requests = mutableListOf<RecordedRequest>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val body = when (request.path) {
                    "/manifest.mpd" -> mpdBody.toByteArray()
                    "/v/v720/init.mp4" -> videoInit
                    "/v/v720_1.m4s" -> videoSeg1
                    "/v/v720_2.m4s" -> videoSeg2
                    "/a/a64/init.mp4" -> audioInit
                    "/a/a64_1.m4s" -> audioSeg1
                    "/a/a64_2.m4s" -> audioSeg2
                    else -> return MockResponse().setResponseCode(404).setBody("missing ${request.path}")
                }
                return MockResponse().setResponseCode(200)
                    .addHeader("Content-Type", "video/mp4")
                    .setBody(Buffer().write(body))
            }
        }
        return server to requests
    }

    private fun worker(muxer: com.nova.downloader.engine.muxer.AvMuxer = FakeAvMuxer()) =
        DashDownloadWorker(OkHttpClient(), PageContextHeaders.NONE, HttpDownloadWorker(OkHttpClient()), muxer)

    @Test
    fun segmented_mpd_downloads_video_and_audio_and_merges_them() = runTest {
        val (server, requests) = mediaServer(segmentedMpd)
        server.start()
        val dir = Files.createTempDirectory("nova-dash").toFile()
        val destination = File(dir, "movie.mp4")
        val muxer = FakeAvMuxer()
        val pageUrl = "https://watch.example.com/embed/9"
        val context = PageContextHeaders { _, referer -> mapOf("Referer" to (referer ?: "none")) }
        val dashWorker = DashDownloadWorker(OkHttpClient(), context, HttpDownloadWorker(OkHttpClient()), muxer)

        val result = dashWorker.download(
            task(server.url("/manifest.mpd").toString()).copy(pageUrl = pageUrl),
            destination, dir, onProgress = { _, _ -> }
        )

        assertTrue(result.completed)
        assertEquals(null, result.fileName)
        // Merged file: video track first, then the audio track.
        val expected = videoInit + videoSeg1 + videoSeg2 + audioInit + audioSeg1 + audioSeg2
        assertArrayEquals(expected, destination.readBytes())
        assertEquals(1, muxer.mergedInputs.size)
        // No per-track temp files are left behind.
        assertTrue(!File(dir, "movie.mp4.video.part").exists())
        assertTrue(!File(dir, "movie.mp4.audio.part").exists())
        // Every request carried the page context.
        assertTrue(requests.all { it.getHeader("Referer") == pageUrl })
        assertEquals(7, requests.size)
        server.shutdown()
    }

    @Test
    fun video_only_mpd_renames_the_video_part_into_the_target() = runTest {
        val (server, requests) = mediaServer(videoOnlyMpd)
        server.start()
        val dir = Files.createTempDirectory("nova-dash-video").toFile()
        val destination = File(dir, "movie.mp4")
        val muxer = FakeAvMuxer()

        val result = worker(muxer).download(
            task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> }
        )

        assertTrue(result.completed)
        assertArrayEquals(videoInit + videoSeg1 + videoSeg2, destination.readBytes())
        assertTrue(muxer.mergedInputs.isEmpty())
        assertTrue(!File(dir, "movie.mp4.video.part").exists())
        assertTrue(!File(dir, "movie.mp4.audio.part").exists())
        assertEquals(4, requests.size)
        server.shutdown()
    }

    @Test
    fun redirected_mpd_resolves_relative_segments_from_the_final_url() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/watch/manifest" -> MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", "/cdn/session/manifest.mpd?sig=a%2Fb")
                "/cdn/session/manifest.mpd?sig=a%2Fb" -> MockResponse()
                    .setHeader("Content-Type", "application/dash+xml")
                    .setBody(videoOnlyMpd)
                "/cdn/session/v/v720/init.mp4" ->
                    MockResponse().setBody(Buffer().write(videoInit))
                "/cdn/session/v/v720_1.m4s" ->
                    MockResponse().setBody(Buffer().write(videoSeg1))
                "/cdn/session/v/v720_2.m4s" ->
                    MockResponse().setBody(Buffer().write(videoSeg2))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()

        val dir = Files.createTempDirectory("nova-dash-redirect").toFile()
        val destination = File(dir, "redirected.mp4")
        val pageUrl = "https://watch.example.com/embed/redirected"
        val context = PageContextHeaders { _, referer ->
            mapOf("Referer" to (referer ?: "none"))
        }
        val dashWorker = DashDownloadWorker(
            OkHttpClient(), context, HttpDownloadWorker(OkHttpClient()), FakeAvMuxer()
        )

        val result = dashWorker.download(
            task(server.url("/watch/manifest").toString()).copy(pageUrl = pageUrl),
            destination,
            dir,
            onProgress = { _, _ -> }
        )

        assertTrue(result.completed)
        assertArrayEquals(videoInit + videoSeg1 + videoSeg2, destination.readBytes())
        val requests = List(5) { server.takeRequest() }
        assertEquals("/watch/manifest", requests[0].path)
        assertEquals("/cdn/session/manifest.mpd?sig=a%2Fb", requests[1].path)
        assertEquals("/cdn/session/v/v720/init.mp4", requests[2].path)
        assertEquals(
            setOf("/cdn/session/v/v720_1.m4s", "/cdn/session/v/v720_2.m4s"),
            setOf(requests[3].path, requests[4].path)
        )
        assertTrue(requests.all { it.getHeader("Referer") == pageUrl })
        server.shutdown()
    }

    @Test
    fun merge_failure_fails_the_task_without_leaving_a_target_file() = runTest {
        val (server, requests) = mediaServer(segmentedMpd)
        server.start()
        val dir = Files.createTempDirectory("nova-dash-merge").toFile()
        val destination = File(dir, "movie.mp4")

        val error = runCatching {
            worker(FakeAvMuxer(mergeError = "no video track in downloaded video file")).download(
                task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertTrue(error is IOException)
        val message = error?.message.orEmpty()
        assertTrue("merge error missing: $message", message.contains("merge"))
        assertTrue("muxer error not surfaced: $message", message.contains("no video track"))
        assertTrue(!destination.exists())
        assertTrue(!File(dir, "movie.mp4.video.part").exists())
        assertTrue(!File(dir, "movie.mp4.audio.part").exists())
        // All segments were still downloaded before the merge was attempted.
        assertEquals(7, requests.size)
        server.shutdown()
    }

    @Test
    fun html_segment_response_fails_the_task_instead_of_corrupting_the_file() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/manifest.mpd") {
                    MockResponse().setResponseCode(200)
                        .addHeader("Content-Type", "application/dash+xml")
                        .setBody(segmentedMpd)
                } else {
                    MockResponse().setResponseCode(200)
                        .addHeader("Content-Type", "text/html; charset=utf-8")
                        .setBody("<html>expired link</html>")
                }
        }
        server.start()
        val dir = Files.createTempDirectory("nova-dash-junk").toFile()
        val destination = File(dir, "movie.mp4")

        val error = runCatching {
            worker().download(
                task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> }
            )
        }.exceptionOrNull()

        assertEquals(MediaResponseGuard.JUNK_MESSAGE, error?.message)
        assertTrue(!destination.exists())
        assertTrue(!File(dir, "movie.mp4.video.part").exists())
        server.shutdown()
    }

    /**
     * Engine-wide cancellation hardening: the manifest/segment fetches
     * bridge OkHttp's async enqueue through a cancellable suspension, so
     * cancelling the caller aborts a call blocked in the socket read — the
     * 30 s read timeout means ONLY cancellation can end the transfer.
     */
    @Test
    fun protected_dash_manifest_fails_before_download() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""<MPD><ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/></MPD>"""))
        server.start()
        val dir = Files.createTempDirectory("nova-dash-drm").toFile()
        val destination = File(dir, "movie.mp4")
        val error = runCatching {
            worker().download(task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> })
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("Protected DASH stream"))
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun live_dash_manifest_fails_before_download() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""<MPD type="dynamic" minimumUpdatePeriod="PT2S"><Period><AdaptationSet contentType="video"><Representation id="v" bandwidth="1"><BaseURL>v.mp4</BaseURL></Representation></AdaptationSet></Period></MPD>"""))
        server.start()
        val dir = Files.createTempDirectory("nova-dash-live").toFile()
        val destination = File(dir, "movie.mp4")
        val error = runCatching {
            worker().download(task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> })
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("Live DASH stream"))
        assertTrue(!destination.exists())
        server.shutdown()
    }

    @Test
    fun cancelling_the_caller_promptly_aborts_a_stalled_manifest_fetch() = runTest {
        // The dispatcher accepts the connection, records the request, then
        // never writes a byte (SocketPolicy.NO_RESPONSE): the MPD fetch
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
        val dir = Files.createTempDirectory("nova-dash-cancel").toFile()
        val destination = File(dir, "movie.mp4")
        val client = OkHttpClient.Builder()
            .readTimeout(30, TimeUnit.SECONDS)
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    callCanceled.countDown()
                }
            })
            .build()

        val job = launch(Dispatchers.IO) {
            DashDownloadWorker(
                client, PageContextHeaders.NONE, HttpDownloadWorker(OkHttpClient()), FakeAvMuxer()
            ).download(
                task(server.url("/manifest.mpd").toString()), destination, dir, onProgress = { _, _ -> })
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
}
