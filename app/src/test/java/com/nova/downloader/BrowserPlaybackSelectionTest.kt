package com.nova.downloader

import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.extraction.BrowserMediaEvent
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaObservation
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.feature.browser.BrowserMediaSelectionMode
import com.nova.downloader.feature.browser.BrowserViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserPlaybackSelectionTest {

    private object NoNewPipe : NewPipeRuntime {
        override val versionTag: String = "test"
        override fun ensureInitialized() = Unit
        override fun supportedBy(pageUrl: String): Boolean = false
        override fun serviceFor(pageUrl: String) = null
    }

    private val dispatcher = StandardTestDispatcher()

    private fun viewModel() = BrowserViewModel(
        extractorRegistry = ExtractorRegistry.default(),
        newPipeRuntime = NoNewPipe,
        candidateProber = object : CandidateProber(OkHttpClient()) {
            override suspend fun probe(
                url: String,
                referer: String?,
                requestData: MediaRequestData?
            ): ProbeResult = ProbeResult.Unverified
        }
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `multi video page waits for playback and keeps only the played selection`() =
        runTest(dispatcher) {
            val page = "https://example.com/feed"
            val vm = viewModel()
            val tab = vm.state.value.activeTab.id
            vm.onPageStarted(tab, page)

            vm.reportDetectedUrls(
                listOf(MediaObservation("https://cdn.example.com/passive-a.mp4")),
                page,
                tab
            )
            assertEquals(1, vm.state.value.mediaCandidate?.formats?.size)

            vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(5), page, tab)
            assertEquals(BrowserMediaSelectionMode.AWAITING_PLAYBACK, vm.state.value.mediaSelectionMode)
            assertNull(vm.state.value.mediaCandidate)
            assertEquals(false, vm.state.value.canShowDownload)

            // Feed noise is ignored until the user chooses a player.
            vm.reportDetectedUrls(
                listOf(MediaObservation("https://cdn.example.com/passive-b.mp4")),
                page,
                tab
            )
            assertNull(vm.state.value.mediaCandidate)

            vm.reportBrowserMediaEvent(
                BrowserMediaEvent.PlaybackStarted(
                    count = 5,
                    sourceUrl = "https://cdn.example.com/chosen.mp4",
                    title = "The chosen clip",
                    durationSec = 42L,
                    posterUrl = "https://cdn.example.com/chosen.jpg"
                ),
                page,
                tab
            )
            vm.reportDetectedUrls(
                listOf(
                    MediaObservation(
                        "https://cdn.example.com/chosen.mp4",
                        mimeType = "video/mp4",
                        trusted = true,
                        sizeBytes = 2_048_000L,
                        activePlayback = true
                    )
                ),
                page,
                tab
            )

            val selected = vm.state.value
            assertEquals(BrowserMediaSelectionMode.CAPTURING_PLAYBACK, selected.mediaSelectionMode)
            assertEquals("The chosen clip", selected.mediaCandidate?.title)
            assertEquals(42L, selected.mediaCandidate?.durationSec)
            assertEquals("https://cdn.example.com/chosen.jpg", selected.mediaCandidate?.thumbUrl)
            assertEquals(2_048_000L, selected.mediaCandidate?.formats?.single()?.contentLength)
            assertEquals(
                listOf("https://cdn.example.com/chosen.mp4"),
                selected.mediaCandidate?.formats?.map { it.url }
            )
            assertTrue(selected.canShowDownload)
        }

    @Test
    fun `playing another feed item replaces the previous selection`() = runTest(dispatcher) {
        val page = "https://example.com/feed"
        val vm = viewModel()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, page)
        vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(3), page, tab)

        fun play(title: String, url: String) {
            vm.reportBrowserMediaEvent(
                BrowserMediaEvent.PlaybackStarted(3, url, title),
                page,
                tab
            )
            vm.reportDetectedUrls(
                listOf(MediaObservation(url, "video/mp4", trusted = true, activePlayback = true)),
                page,
                tab
            )
        }

        play("First", "https://cdn.example.com/first.mp4")
        play("Second", "https://cdn.example.com/second.mp4")

        assertEquals("Second", vm.state.value.mediaCandidate?.title)
        assertEquals(
            listOf("https://cdn.example.com/second.mp4"),
            vm.state.value.mediaCandidate?.formats?.map { it.url }
        )
    }

    @Test
    fun `single player pages keep normal passive detection`() = runTest(dispatcher) {
        val page = "https://example.com/watch"
        val vm = viewModel()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, page)

        vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(1), page, tab)
        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/movie.mp4")),
            page,
            tab
        )

        assertEquals(BrowserMediaSelectionMode.PASSIVE, vm.state.value.mediaSelectionMode)
        assertEquals(1, vm.state.value.mediaCandidate?.formats?.size)
    }

    @Test
    fun `playback selection restores title and response size observed before multi-video mode`() =
        runTest(dispatcher) {
            val page = "https://example.com/feed"
            val chosenUrl = "https://cdn.example.com/chosen.mp4"
            val vm = viewModel()
            val tab = vm.state.value.activeTab.id
            vm.onPageStarted(tab, page)

            vm.reportDetectedUrls(
                listOf(
                    MediaObservation(
                        url = chosenUrl,
                        mimeType = "video/mp4",
                        trusted = true,
                        pageTitle = "Cached real title",
                        sizeBytes = 9_437_184L
                    )
                ),
                page,
                tab
            )
            vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(3), page, tab)
            vm.reportBrowserMediaEvent(
                BrowserMediaEvent.PlaybackStarted(3, chosenUrl, null),
                page,
                tab
            )
            vm.reportDetectedUrls(
                listOf(
                    MediaObservation(
                        url = chosenUrl,
                        mimeType = "video/mp4",
                        trusted = true,
                        activePlayback = true
                    )
                ),
                page,
                tab
            )

            val selected = vm.state.value.mediaCandidate
            assertEquals("Cached real title", selected?.title)
            assertEquals(9_437_184L, selected?.formats?.single()?.contentLength)
        }

    @Test
    fun `iframe inventories are added instead of taking the largest frame`() = runTest(dispatcher) {
        val page = "https://example.com/embeds"
        val vm = viewModel()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, page)

        vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(1, "main"), page, tab)
        vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(1, "child"), page, tab)

        assertEquals(2, vm.state.value.mediaElementCount)
        assertEquals(BrowserMediaSelectionMode.AWAITING_PLAYBACK, vm.state.value.mediaSelectionMode)
    }

    @Test
    fun `expired playback capture returns to awaiting playback`() = runTest(dispatcher) {
        val page = "https://example.com/feed"
        val vm = viewModel()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, page)
        vm.reportBrowserMediaEvent(BrowserMediaEvent.Inventory(3), page, tab)
        vm.reportBrowserMediaEvent(
            BrowserMediaEvent.PlaybackStarted(3, null, "Chosen"),
            page,
            tab
        )
        assertEquals(BrowserMediaSelectionMode.CAPTURING_PLAYBACK, vm.state.value.mediaSelectionMode)

        dispatcher.scheduler.advanceTimeBy(20_001L)
        dispatcher.scheduler.runCurrent()

        assertEquals(BrowserMediaSelectionMode.AWAITING_PLAYBACK, vm.state.value.mediaSelectionMode)
    }
}
