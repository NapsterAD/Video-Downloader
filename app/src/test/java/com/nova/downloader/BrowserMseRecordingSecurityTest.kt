package com.nova.downloader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.engine.browser.MseRecordingManager
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MseRecordingEvent
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.feature.browser.BrowserViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserMseRecordingSecurityTest {

    private object NoNewPipe : NewPipeRuntime {
        override val versionTag: String = "test"
        override fun ensureInitialized() = Unit
        override fun supportedBy(pageUrl: String): Boolean = false
        override fun serviceFor(pageUrl: String): org.schabi.newpipe.extractor.StreamingService? = null
    }

    private fun fixture(): Triple<BrowserViewModel, FakeDownloadRepository, Context> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = FakeDownloadRepository()
        val manager = MseRecordingManager(context, repository)
        val viewModel = BrowserViewModel(
            extractorRegistry = ExtractorRegistry.default(),
            newPipeRuntime = NoNewPipe,
            mseRecordingManager = manager
        )
        viewModel.openUrl(PAGE_URL)
        return Triple(viewModel, repository, context)
    }

    @Test
    fun page_cannot_create_recording_without_native_user_arm() = runBlocking {
        val (viewModel, repository) = fixture()
        val id = "hostile_page"

        viewModel.reportMseEvent(MseRecordingEvent.Started(id, "video/webm"), PAGE_URL, "tab-1")
        viewModel.reportMseEvent(MseRecordingEvent.Chunk(id, Base64.getEncoder().encodeToString("fake".toByteArray())), PAGE_URL, "tab-1")
        viewModel.reportMseEvent(MseRecordingEvent.Finished(id), PAGE_URL, "tab-1")
        delay(150)

        assertTrue(repository.snapshot().isEmpty())
        assertFalse(viewModel.state.value.mseRecording)
    }

    @Test
    fun armed_same_navigation_session_is_saved_and_then_disarmed() = runBlocking {
        val (viewModel, repository) = fixture()
        val id = "user_session"

        assertTrue(viewModel.armMseRecording("tab-1"))
        viewModel.reportMseEvent(MseRecordingEvent.Started(id, "video/webm"), PAGE_URL, "tab-1")
        viewModel.reportMseEvent(
            MseRecordingEvent.Chunk(id, Base64.getEncoder().encodeToString("webm-fixture".toByteArray())),
            PAGE_URL,
            "tab-1"
        )
        viewModel.reportMseEvent(MseRecordingEvent.Finished(id), PAGE_URL, "tab-1")

        repeat(40) {
            if (repository.snapshot().isNotEmpty()) return@repeat
            delay(25)
        }
        val saved = repository.snapshot().single()
        try {
            assertEquals("webm", saved.format)
            assertEquals("video/webm", saved.mimeType)
            assertEquals("webm-fixture".length.toLong(), saved.totalBytes)
            assertFalse(viewModel.state.value.mseRecording)
            // One arm authorizes one start only.
            viewModel.reportMseEvent(MseRecordingEvent.Started("second", "video/webm"), PAGE_URL, "tab-1")
            delay(100)
            assertEquals(1, repository.snapshot().size)
        } finally {
            saved.destinationPath?.let { File(it).delete() }
        }
    }

    private companion object {
        const val PAGE_URL = "https://video.example/watch"
    }
}
