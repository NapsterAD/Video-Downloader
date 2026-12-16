package com.nova.downloader

import com.nova.downloader.core.model.DownloadFilter
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.feature.downloads.DownloadsViewModel
import com.nova.downloader.feature.player.PreviewHeaderContext
import com.nova.downloader.navigation.NovaSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDownloadRepository
    private lateinit var controller: FakeDownloadController

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = FakeDownloadRepository()
        controller = FakeDownloadController()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = DownloadsViewModel(repository, controller)

    private fun task(id: String, status: DownloadStatus) = DownloadTask(
        id = id, title = id, sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4", quality = "1080p", totalBytes = 100, downloadedBytes = 0, status = status
    )

    @Test
    fun tasks_come_from_repository_not_local_state() = runTest(dispatcher) {
        repository.seed(task("a", DownloadStatus.QUEUED), task("b", DownloadStatus.COMPLETED))
        assertEquals(2, vm().tasks.first().size)
    }

    @Test
    fun enqueue_reaches_the_engine_through_the_production_seam() = runTest(dispatcher) {
        // DownloadsViewModel no longer mirrors enqueue: production hands
        // tasks straight to the DownloadController seam via
        // NovaSharedViewModel.startDownload (browser → options sheet).
        // (Vault note: previewHeaders was missing here after the preview-route
        // commit added the 4th constructor parameter; suite-greening fix.)
        val vm = NovaSharedViewModel(
            controller, repository, FakeDownloadFileManager(), PreviewHeaderContext(),
            ScriptedLinkGrabResolver()
        )
        vm.selectCandidate(
            MediaCandidate(
                pageUrl = "https://example.com/watch",
                title = "Clip",
                formats = listOf(
                    MediaFormat(
                        id = "direct",
                        label = "MP4 · Video",
                        mimeType = "video/mp4",
                        quality = "1080p",
                        url = "https://cdn.example.com/c.mp4",
                        contentLength = 100L
                    )
                )
            )
        )

        vm.startDownload("MP4", "720p")
        dispatcher.scheduler.runCurrent()

        assertEquals(1, controller.enqueued.size)
        // The picked stream is the truth: its own quality ("1080p") is what
        // the queue records, not a caller-supplied chip label that could
        // disagree with the actual file.
        assertEquals(
            "Clip" to "1080p",
            controller.enqueued.first().first to controller.enqueued.first().third
        )
        // The page context travels with the task so CDN referer checks pass.
        assertEquals("https://example.com/watch", controller.pageUrls.first())
    }

    @Test
    fun controls_delegate_to_engine() = runTest(dispatcher) {
        val vm = vm()
        vm.start()
        vm.pause("a")
        vm.resume("a")
        vm.retry("a")
        vm.cancel("a")
        assertTrue(controller.started)
        assertEquals(listOf("a"), controller.paused)
        assertEquals(listOf("a"), controller.resumed)
        assertEquals(listOf("a"), controller.retried)
        assertEquals(listOf("a"), controller.canceled)
    }

    @Test
    fun conversion_profile_is_persisted_with_the_engine_enqueue() = runTest(dispatcher) {
        val shared = NovaSharedViewModel(
            controller, repository, FakeDownloadFileManager(), PreviewHeaderContext(),
            ScriptedLinkGrabResolver()
        )
        val format = MediaFormat(
            id = "direct", label = "MP4", mimeType = "video/mp4", quality = "1080p",
            url = "https://cdn.example.com/convert.mp4", contentLength = 100L
        )
        shared.selectCandidate(
            MediaCandidate("https://example.com/watch", "Convert me", listOf(format))
        )

        shared.startDownload("MP4", "1080p", format, OutputProfile.EFFICIENT_MP4)
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf(OutputProfile.EFFICIENT_MP4), controller.outputProfiles)
    }

    @Test
    fun filter_is_exposed_as_state() = runTest(dispatcher) {
        val vm = vm()
        vm.setFilter(DownloadFilter.FAILED)
        assertEquals(DownloadFilter.FAILED, vm.filter.first())
    }
}
