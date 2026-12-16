package com.nova.downloader

import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import com.nova.downloader.feature.player.PreviewHeaderContext
import com.nova.downloader.navigation.NovaSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import okhttp3.OkHttpClient

/**
 * Play-before-download hand-off at the shared view model seam: the options
 * sheet publishes a preview through [NovaSharedViewModel.preview] (which must
 * set the service-side [PreviewHeaderContext.referer] BEFORE the stream
 * request exists), the player route clears BOTH the referer and the stream
 * via [NovaSharedViewModel.clearPreview], and the batch CTA enqueues one
 * coordinator call per selected format with the page's referer attached.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NovaSharedViewModelPreviewTest {

    private val dispatcher = StandardTestDispatcher()

    private fun sync() = dispatcher.scheduler.runCurrent()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val candidate = MediaCandidate(
        pageUrl = "https://watch.example.com/videos/42",
        title = "A detected clip",
        formats = listOf(
            MediaFormat(
                id = "video-1", label = "1080p · MP4", mimeType = "video/mp4",
                quality = "1080p", url = "https://cdn.example.com/video-1.mp4",
                contentLength = 1_000L
            ),
            MediaFormat(
                id = "audio-1", label = "Audio · 128K · AAC", mimeType = "audio/mp4",
                quality = "Audio", url = "https://cdn.example.com/audio-1.m4a",
                contentLength = 200L
            )
        )
    )

    private class GatePreflight : ManifestPreflightInspector(OkHttpClient()) {
        val gate = CompletableDeferred<Unit>()

        override suspend fun inspect(
            url: String,
            mimeType: String,
            headers: Map<String, String>,
            requestData: MediaRequestData?
        ): Result {
            gate.await()
            return Result(ManifestPreflight(ManifestPreflightState.DOWNLOADABLE_VOD))
        }
    }

    private fun vm(
        preflight: ManifestPreflightInspector = GatePreflight().also { it.gate.complete(Unit) }
    ): Triple<NovaSharedViewModel, FakeDownloadController, PreviewHeaderContext> {
        val controller = FakeDownloadController()
        val previewHeaders = PreviewHeaderContext()
        return Triple(
            NovaSharedViewModel(
                controller,
                FakeDownloadRepository(),
                FakeDownloadFileManager(),
                previewHeaders,
                ScriptedLinkGrabResolver(),
                manifestPreflight = preflight
            ),
            controller,
            previewHeaders
        )
    }

    @Test
    fun `preview sets the referer and publishes the stream request`() = runTest(dispatcher) {
        val (shared, _, headers) = vm()
        shared.selectCandidate(candidate)

        shared.preview(candidate.formats[1])

        assertEquals("https://watch.example.com/videos/42", headers.referer)
        val stream = shared.previewStream.value
        assertEquals("https://cdn.example.com/audio-1.m4a", stream?.url)
        assertEquals("A detected clip", stream?.title)
        // The audio tier keeps its own mime so the player badges it honestly.
        assertEquals(true, stream?.isAudio)
    }

    @Test
    fun `preview without a page url publishes the stream with a null referer`() = runTest(dispatcher) {
        val (shared, _, headers) = vm()
        shared.selectCandidate(candidate.copy(pageUrl = ""))

        shared.preview(candidate.formats[0])

        assertNull(headers.referer)
        assertEquals("https://cdn.example.com/video-1.mp4", shared.previewStream.value?.url)
        assertEquals(false, shared.previewStream.value?.isAudio)
    }

    @Test
    fun `clearPreview clears both the referer and the stream`() = runTest(dispatcher) {
        val (shared, _, headers) = vm()
        shared.selectCandidate(candidate)
        shared.preview(candidate.formats[0])
        assertEquals("https://watch.example.com/videos/42", headers.referer)

        shared.clearPreview()

        assertNull(headers.referer)
        assertNull(shared.previewStream.value)
    }

    @Test
    fun `batch download enqueues one task per selected format with the page referer`() = runTest(dispatcher) {
        val (shared, controller, _) = vm()
        shared.selectCandidate(candidate)

        shared.startBatchDownload(candidate.formats)
        sync()

        // One coordinator call per format, in the order the sheet selected.
        assertEquals(
            listOf(
                "https://cdn.example.com/video-1.mp4",
                "https://cdn.example.com/audio-1.m4a"
            ),
            controller.enqueued.map { it.second }
        )
        // The video tier queues as MP4; the audio tier keeps its real
        // container (audio/mp4 → M4A), never a mislabelled .mp3.
        assertEquals(listOf("MP4", "M4A"), controller.formats)
        assertEquals(listOf("1080p", "Audio"), controller.qualities)
        // Every task carries the page URL the engine replays as Referer.
        assertEquals(
            listOf("https://watch.example.com/videos/42", "https://watch.example.com/videos/42"),
            controller.pageUrls
        )
        // The known sizes travel with the tasks.
        assertEquals(listOf(1_000L, 200L), controller.totals)
    }

    @Test
    fun `batch download with no selection enqueues nothing`() = runTest(dispatcher) {
        val (shared, controller, _) = vm()
        shared.selectCandidate(candidate)

        shared.startBatchDownload(emptyList())
        sync()

        assertEquals(0, controller.enqueued.size)
    }

    @Test
    fun `adaptive download stays blocked until manifest preflight completes`() = runTest(dispatcher) {
        val preflight = GatePreflight()
        val (shared, controller, _) = vm(preflight)
        val adaptive = MediaFormat(
            id = "hls",
            label = "HLS · Stream",
            mimeType = "application/x-mpegURL",
            quality = "Adaptive",
            url = "https://cdn.example.com/master.m3u8",
            contentLength = 1_000L
        )
        shared.selectCandidate(candidate.copy(formats = listOf(adaptive)))
        sync()

        assertEquals(
            ManifestPreflightState.PENDING,
            shared.candidate.value?.formats?.single()?.preflight?.state
        )
        shared.startBatchDownload(listOf(adaptive))
        shared.startDownload("MP4", "Adaptive", adaptive)
        sync()
        assertEquals(0, controller.enqueued.size)

        preflight.gate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
        val inspected = shared.candidate.value?.formats?.single()!!
        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, inspected.preflight?.state)

        shared.startBatchDownload(listOf(inspected))
        sync()
        assertEquals(1, controller.enqueued.size)
    }

    /**
     * Regression: the single-download path has always forwarded a merged
     * format's paired audio, but the batch path dropped it — the same format
     * produced a playable file alone and a silent video-only file in a batch.
     * Both paths must use the same format-to-task mapping.
     */
    @Test
    fun `batch download keeps paired audio for merged formats`() = runTest(dispatcher) {
        val (shared, controller, _) = vm()
        val merged = MediaFormat(
            id = "merged-720",
            label = "720p · video + audio",
            mimeType = "video/mp4",
            quality = "720p",
            url = "https://cdn.example.com/v720.mp4",
            contentLength = 5_000L,
            audioUrl = "https://cdn.example.com/a128.m4a",
            groupKey = "g-720"
        )
        val plain = MediaFormat(
            id = "plain-360",
            label = "360p · MP4",
            mimeType = "video/mp4",
            quality = "360p",
            url = "https://cdn.example.com/v360.mp4",
            contentLength = 1_000L
        )
        shared.selectCandidate(candidate.copy(formats = listOf(merged, plain)))

        shared.startBatchDownload(listOf(merged, plain))
        sync()

        assertEquals(2, controller.enqueued.size)
        // The merged tier travels with its audio; the plain one has none.
        assertEquals(listOf("https://cdn.example.com/a128.m4a", null), controller.audioUrls)
    }

    @Test
    fun `batch download refuses unsafe paired audio urls`() = runTest(dispatcher) {
        val (shared, controller, _) = vm()
        val merged = MediaFormat(
            id = "merged-720",
            label = "720p · video + audio",
            mimeType = "video/mp4",
            quality = "720p",
            url = "https://cdn.example.com/v720.mp4",
            // A stated size keeps the sheet's size estimator out of this test:
            // a size-less format launches a real network estimate that would
            // outlive the test and land on a reset Main dispatcher.
            contentLength = 1_000L,
            audioUrl = "file:///etc/passwd"
        )
        shared.selectCandidate(candidate.copy(formats = listOf(merged)))

        shared.startBatchDownload(listOf(merged))
        sync()

        assertEquals(1, controller.enqueued.size)
        assertEquals(listOf<String?>(null), controller.audioUrls)
    }
}
