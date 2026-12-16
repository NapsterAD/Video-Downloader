package com.nova.downloader

import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.LinkGrabResolver
import com.nova.downloader.feature.player.PreviewHeaderContext
import com.nova.downloader.navigation.LinkGrabState
import com.nova.downloader.navigation.NovaSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Duplicate handling at the shared view-model seam: a download the user
 * already owns must ASK. Silently reusing a finished file hides that it exists;
 * silently queueing a second copy wastes data. Both are replaced by an explicit
 * prompt with "Resume existing" / "Open existing" / "Download again".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NovaSharedViewModelDuplicateTest {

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

    private val url = "https://cdn.example.com/video-1.mp4"

    private val candidate = MediaCandidate(
        pageUrl = "https://watch.example.com/videos/42",
        title = "A clip",
        formats = listOf(
            MediaFormat(
                id = "v1",
                label = "1080p · MP4",
                mimeType = "video/mp4",
                quality = "1080p",
                url = url,
                contentLength = 1_000L
            )
        )
    )

    private fun existing(
        id: String = "dl-existing",
        status: DownloadStatus = DownloadStatus.PAUSED
    ) = DownloadTask(
        id = id,
        title = "A clip",
        sourceUrl = url,
        format = "MP4",
        quality = "1080p",
        totalBytes = 1_000L,
        downloadedBytes = 400L,
        status = status,
        fileName = "clip.mp4",
        destinationPath = "/downloads/clip.mp4"
    )

    private fun vm(duplicate: DownloadTask?):
        Triple<NovaSharedViewModel, FakeDownloadController, FakeDownloadRepository> {
        val controller = FakeDownloadController().apply { this.duplicate = duplicate }
        val repository = FakeDownloadRepository()
        return Triple(
            NovaSharedViewModel(
                controller, repository, FakeDownloadFileManager(),
                PreviewHeaderContext(), ScriptedLinkGrabResolver()
            ),
            controller,
            repository
        )
    }

    @Test
    fun `an existing paused download surfaces the prompt instead of queueing`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing())
        shared.selectCandidate(candidate)

        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        val prompt = shared.duplicate.value
        assertNotNull(prompt)
        assertEquals("dl-existing", prompt!!.existing.id)
        // Nothing was enqueued: the user has not chosen yet.
        assertEquals(0, controller.enqueued.size)
    }

    @Test
    fun `a fresh url enqueues straight away with no prompt`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(duplicate = null)
        shared.selectCandidate(candidate)

        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        assertNull(shared.duplicate.value)
        assertEquals(listOf(url), controller.enqueued.map { it.second })
    }

    @Test
    fun `resume existing requeues the pause`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing(status = DownloadStatus.PAUSED))
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.resumeDuplicate(shared.duplicate.value!!.existing)
        sync()

        assertNull(shared.duplicate.value)
        assertEquals(listOf("dl-existing"), controller.resumed)
        // Resume never creates a second task.
        assertEquals(0, controller.enqueued.size)
    }

    @Test
    fun `a failed existing download is retried rather than resumed`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing(status = DownloadStatus.FAILED))
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.resumeDuplicate(shared.duplicate.value!!.existing)
        sync()

        assertEquals(listOf("dl-existing"), controller.retried)
    }

    @Test
    fun `an already active duplicate is not reset to queued`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing(status = DownloadStatus.DOWNLOADING))
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.resumeDuplicate(shared.duplicate.value!!.existing)

        assertTrue(controller.resumed.isEmpty())
        assertTrue(controller.retried.isEmpty())
    }

    @Test
    fun `open existing hands the finished file to now-playing`() = runTest(dispatcher) {
        val file = java.nio.file.Files.createTempFile("nova-existing", ".mp4").toFile()
        val completed = existing(status = DownloadStatus.COMPLETED)
            .copy(destinationPath = file.absolutePath)
        val (shared, _, _) = vm(completed)
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.openDuplicate(shared.duplicate.value!!.existing)
        sync()

        val item = shared.nowPlaying.value
        assertNotNull(item)
        assertEquals(file.absolutePath, item!!.localPath)
        assertEquals(true, shared.openExisting.value)
        file.delete()
    }

    @Test
    fun `vaulted duplicate can never bypass the vault gate`() = runTest(dispatcher) {
        val file = java.nio.file.Files.createTempFile("nova-vaulted", ".mp4").toFile()
        val (shared, _, _) = vm(
            existing(status = DownloadStatus.COMPLETED)
                .copy(destinationPath = file.absolutePath, vaulted = true)
        )
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.openDuplicate(shared.duplicate.value!!.existing)

        assertNull(shared.nowPlaying.value)
        assertEquals(false, shared.openExisting.value)
        file.delete()
    }

    @Test
    fun `download again enqueues an explicit second copy`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing(status = DownloadStatus.COMPLETED))
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.downloadAgain()
        sync()

        // The bypass path is what makes a second copy possible at all.
        assertEquals(listOf(url), controller.enqueuedDuplicates)
        assertNull(shared.duplicate.value)
    }

    @Test
    fun `download again keeps the page referer and paired audio`() = runTest(dispatcher) {
        val merged = candidate.formats.first().copy(
            audioUrl = "https://cdn.example.com/a1.m4a"
        )
        val (shared, controller, _) = vm(existing())
        shared.selectCandidate(candidate.copy(formats = listOf(merged)))
        shared.startDownload("MP4", "1080p", merged)
        sync()

        shared.downloadAgain()
        sync()

        assertEquals(listOf("https://watch.example.com/videos/42"), controller.pageUrls)
        assertEquals(listOf<String?>("https://cdn.example.com/a1.m4a"), controller.audioUrls)
    }

    @Test
    fun `the prompt is cleared when the user keeps one copy`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(existing())
        shared.selectCandidate(candidate)
        shared.startDownload("MP4", "1080p", candidate.formats.first())
        sync()

        shared.clearDuplicate()
        sync()

        assertNull(shared.duplicate.value)
        assertEquals(0, controller.enqueued.size)
        assertTrue(controller.enqueuedDuplicates.isEmpty())
    }

    /**
     * Regression found on device: re-pasting / re-sharing the same link is the
     * most common duplicate of all, and it bypassed the check entirely — the
     * engine happily wrote "Big buck bunny (2).mp4". The grab path must ask.
     */
    @Test
    fun `re-sharing a link already downloaded surfaces the prompt`() = runTest(dispatcher) {
        val controller = FakeDownloadController().apply {
            duplicate = existing(status = DownloadStatus.COMPLETED)
        }
        val resolver = ScriptedLinkGrabResolver(
            LinkGrabResolver.Outcome.Direct(candidate.formats.first())
        )
        val shared = NovaSharedViewModel(
            controller, FakeDownloadRepository(), FakeDownloadFileManager(),
            PreviewHeaderContext(), resolver
        )

        shared.grabLink(url)
        sync()

        val prompt = shared.duplicate.value
        assertNotNull(prompt)
        assertEquals("dl-existing", prompt!!.existing.id)
        // The grab never became a Started receipt and never enqueued.
        assertEquals(0, controller.enqueued.size)
        assertTrue(shared.linkGrab.value !is LinkGrabState.Started)
    }

    @Test
    fun `download again after a link grab enqueues the same url once`() = runTest(dispatcher) {
        val controller = FakeDownloadController().apply {
            duplicate = existing(status = DownloadStatus.COMPLETED)
        }
        val resolver = ScriptedLinkGrabResolver(
            LinkGrabResolver.Outcome.Direct(candidate.formats.first())
        )
        val shared = NovaSharedViewModel(
            controller, FakeDownloadRepository(), FakeDownloadFileManager(),
            PreviewHeaderContext(), resolver
        )
        shared.grabLink(url)
        sync()

        shared.downloadAgain()
        sync()

        assertEquals(listOf(url), controller.enqueuedDuplicates)
    }
}
