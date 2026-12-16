package com.nova.downloader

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The paste/share/clipboard grab hand-off at the shared view model seam:
 * a [LinkGrabResolver.Outcome.Direct] and [LinkGrabResolver.Outcome.Formats]
 * both publish the candidate the nav-level options sheet listens to, and
 * the fallback must land in the browser exactly like the old flow. The
 * banner state is the only UI contract: Resolving while the resolver runs,
 * then the started receipt or silence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NovaSharedViewModelGrabTest {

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

    private fun vm(
        outcome: LinkGrabResolver.Outcome
    ): Triple<NovaSharedViewModel, FakeDownloadController, ScriptedLinkGrabResolver> {
        val controller = FakeDownloadController()
        val resolver = ScriptedLinkGrabResolver(outcome)
        return Triple(
            NovaSharedViewModel(
                controller, FakeDownloadRepository(), FakeDownloadFileManager(),
                PreviewHeaderContext(), resolver
            ),
            controller,
            resolver
        )
    }

    private val directFormat = MediaFormat(
        id = "grab-1",
        label = "Big buck bunny",
        mimeType = "video/mp4",
        quality = "Original",
        url = "https://cdn.example.com/big_buck_bunny.mp4",
        contentLength = 5_000L
    )

    @Test
    fun `direct grab opens options without silently choosing original`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(LinkGrabResolver.Outcome.Direct(directFormat))

        shared.grabLink("https://cdn.example.com/big_buck_bunny.mp4")
        sync()

        assertEquals(0, controller.enqueued.size)
        assertEquals("Big buck bunny", shared.candidate.value?.title)
        assertEquals(listOf(directFormat), shared.candidate.value?.formats)
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)
    }

    @Test
    fun `audio direct grab exposes audio format in options`() = runTest(dispatcher) {
        val audio = directFormat.copy(mimeType = "audio/mpeg")
        val (shared, controller, _) = vm(LinkGrabResolver.Outcome.Direct(audio))

        shared.grabLink("https://cdn.example.com/track.mp3")
        sync()

        assertEquals(0, controller.enqueued.size)
        assertEquals("audio/mpeg", shared.candidate.value?.formats?.single()?.mimeType)
    }

    @Test
    fun `formats grab publishes the candidate the sheet listens to`() = runTest(dispatcher) {
        val candidate = MediaCandidate(
            pageUrl = "https://www.youtube.com/watch?v=abc123",
            title = "Me at the zoo",
            formats = listOf(
                directFormat.copy(id = "np-1", url = "https://cdn.example.com/v1080.mp4")
            )
        )
        val (shared, controller, _) = vm(LinkGrabResolver.Outcome.Formats(candidate))

        shared.grabLink("https://www.youtube.com/watch?v=abc123")
        sync()

        // No task started — the sheet is where the user picks.
        assertEquals(0, controller.enqueued.size)
        assertEquals("Me at the zoo", shared.candidate.value?.title)
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)
    }

    @Test
    fun `unavailable outcome reports the rejection without enqueueing`() = runTest(dispatcher) {
        val (shared, controller, _) = vm(LinkGrabResolver.Outcome.Unavailable(403))

        shared.grabLink("https://cdn.example.com/dead.mp4")
        sync()

        // No doomed queue row — an honest failed receipt instead.
        assertEquals(0, controller.enqueued.size)
        val state = shared.linkGrab.value
        assertTrue(state is LinkGrabState.Failed)
        assertEquals(403, (state as LinkGrabState.Failed).code)
    }

    @Test
    fun `browser fallback opens the pending url and clears the banner`() = runTest(dispatcher) {
        val url = "https://example.com/some/article"
        val (shared, _, _) = vm(LinkGrabResolver.Outcome.Browser)

        shared.grabLink(url)
        sync()

        assertEquals(url, shared.pendingBrowserUrl.value)
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)
    }

    @Test
    fun `a second grab while one is resolving is ignored`() = runTest(dispatcher) {
        val (shared, _, resolver) = vm(LinkGrabResolver.Outcome.Browser)

        shared.grabLink("https://example.com/first")
        // Not synced yet: the first grab is still Resolving.
        shared.grabLink("https://example.com/second")
        sync()

        // Exactly one resolution — the in-flight grab owns the pipeline.
        assertEquals(listOf("https://example.com/first"), resolver.resolved)
    }

    @Test
    fun `resolving state is visible while the resolver runs`() = runTest(dispatcher) {
        val (shared, _, _) = vm(LinkGrabResolver.Outcome.Browser)

        shared.grabLink("https://example.com/clip.mp4")
        // Before the coroutine runs, the banner must already show work.
        val mid = shared.linkGrab.value
        assertTrue(mid is LinkGrabState.Resolving)
        assertEquals("https://example.com/clip.mp4", (mid as LinkGrabState.Resolving).url)

        sync()
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)
    }

    @Test
    fun `hung offline resolve fails with code 0 instead of spinning forever`() =
        runTest(dispatcher) {
            val controller = FakeDownloadController()
            val resolver = ScriptedLinkGrabResolver(
                LinkGrabResolver.Outcome.Browser,
                hang = true
            )
            val shared = NovaSharedViewModel(
                controller, FakeDownloadRepository(), FakeDownloadFileManager(),
                PreviewHeaderContext(), resolver
            )

            shared.grabLink("https://youtu.be/aqz-KE-bpKQ")
            assertTrue(shared.linkGrab.value is LinkGrabState.Resolving)

            // Cross the 20 s resolver budget; the banner must report the
            // connection failure rather than resolve promises.
            dispatcher.scheduler.advanceTimeBy(20_001L)
            sync()

            val state = shared.linkGrab.value
            assertTrue(state is LinkGrabState.Failed)
            assertEquals(0, (state as LinkGrabState.Failed).code)
            assertEquals(0, controller.enqueued.size)
        }

    @Test
    fun `clearGrab resets the banner`() = runTest(dispatcher) {
        val (shared, _, _) = vm(LinkGrabResolver.Outcome.Direct(directFormat))
        shared.grabLink("https://cdn.example.com/big_buck_bunny.mp4")
        sync()
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)

        shared.clearGrab()
        assertEquals(LinkGrabState.Idle, shared.linkGrab.value)
    }
}
