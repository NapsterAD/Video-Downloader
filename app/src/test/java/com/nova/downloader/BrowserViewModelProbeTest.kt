package com.nova.downloader

import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.engine.browser.MediaSniffer
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.feature.browser.BrowserViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

/**
 * "Prove before you show" at the view-model seam (adoptable 1 of
 * docs/SNAPTUBE_SNIFFER_DECODE.md): sniffed formats enter the candidate
 * instantly, a background probe then fills their size or removes junk, and
 * late results never resurrect a candidate the user has moved on from.
 *
 * Robolectric because [BrowserViewModel.reportSniffedMedia] logs through
 * android.util.Log, which is not mocked on a plain JVM runner.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserViewModelProbeTest {

    /** Deep extraction stays off in these tests: supportedBy is always false. */
    private object FakeNewPipeRuntime : NewPipeRuntime {
        override val versionTag: String = "v0.26.5-test"
        override fun ensureInitialized() = Unit
        override fun supportedBy(pageUrl: String): Boolean = false
        override fun serviceFor(pageUrl: String): org.schabi.newpipe.extractor.StreamingService? = null
    }

    /** Records every probe and answers from a canned result map. */
    private class FakeProber : CandidateProber(OkHttpClient(), PageContextHeaders.NONE) {
        val probedUrls = mutableListOf<String>()
        val referers = mutableListOf<String?>()
        var results = mutableMapOf<String, CandidateProber.ProbeResult>()

        override suspend fun probe(url: String, referer: String?): CandidateProber.ProbeResult {
            probedUrls += url
            referers += referer
            return results[url] ?: CandidateProber.ProbeResult.Unverified
        }
    }

    /** Each probe parks on its own gate; the test decides when it completes. */
    private class GatedProber : CandidateProber(OkHttpClient(), PageContextHeaders.NONE) {
        val gates = mutableListOf<CompletableDeferred<CandidateProber.ProbeResult>>()

        override suspend fun probe(url: String, referer: String?): CandidateProber.ProbeResult {
            val gate = CompletableDeferred<CandidateProber.ProbeResult>()
            gates += gate
            return gate.await()
        }
    }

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

    private fun sniffed(url: String) = MediaSniffer.Sniffed(
        url = url,
        mimeType = "video/mp4",
        label = "Video · MP4",
        quality = "Original",
        isAudio = false,
        isHls = false
    )

    private fun vm(prober: CandidateProber) =
        BrowserViewModel(ExtractorRegistry.default(), FakeNewPipeRuntime, prober)

    @Test
    fun `verified probe fills the format's size after instant detection`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/v.mp4"
        val prober = FakeProber().apply {
            results[url] = CandidateProber.ProbeResult.Verified(98_765L)
        }
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed(url), "https://example.com/watch")

        // Detection is instant: the format is already in the candidate before
        // the (dispatched) probe has even started, size still absent.
        val before = vm.state.value.mediaCandidate?.formats?.single()
        assertEquals(url, before?.url)
        assertNull(before?.contentLength)

        sync() // probe completes

        assertEquals(98_765L, vm.state.value.mediaCandidate?.formats?.single()?.contentLength)
        assertEquals(listOf(url), prober.probedUrls)
        assertEquals(listOf("https://example.com/watch"), prober.referers)
    }

    @Test
    fun `junk probe removes the format so the sheet shows only proven media`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/wall.mp4"
        val prober = FakeProber().apply {
            results[url] = CandidateProber.ProbeResult.Junk
        }
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed(url), "https://example.com/watch")
        sync()

        assertTrue(vm.state.value.mediaCandidate?.formats.orEmpty().isEmpty())
        assertEquals(false, vm.state.value.canShowDownload)
    }

    @Test
    fun `unverified probe leaves the candidate untouched and size-less`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/quiet.mp4"
        val vm = vm(FakeProber())
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed(url), "https://example.com/watch")
        sync()

        val format = vm.state.value.mediaCandidate?.formats?.single()
        assertEquals(url, format?.url)
        assertNull(format?.contentLength)
    }

    @Test
    fun `late verified probe after the candidate was cleared is a silent no-op`() = runTest(dispatcher) {
        val prober = GatedProber()
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed("https://cdn.example.com/slow.mp4"), "https://example.com/watch")
        sync() // the probe is now in flight, parked on its gate
        assertEquals(1, prober.gates.size)

        // The user moved on: candidate cleared while the probe was running.
        vm.closeAllTabs()
        assertNull(vm.state.value.mediaCandidate)

        prober.gates.single().complete(CandidateProber.ProbeResult.Verified(123_456L))
        sync()

        // The late result must not resurrect anything.
        assertNull(vm.state.value.mediaCandidate)
    }

    @Test
    fun `late junk probe after the candidate was cleared is a silent no-op`() = runTest(dispatcher) {
        val prober = GatedProber()
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed("https://cdn.example.com/slow.mp4"), "https://example.com/watch")
        sync()
        vm.closeAllTabs()

        prober.gates.single().complete(CandidateProber.ProbeResult.Junk)
        sync()

        assertNull(vm.state.value.mediaCandidate)
    }

    @Test
    fun `each url is probed once even when re-sniffed`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/loop.mp4"
        val prober = FakeProber()
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        vm.reportSniffedMedia(sniffed(url), "https://example.com/watch")
        sync()
        vm.reportSniffedMedia(sniffed(url), "https://example.com/watch")
        sync()

        // The format was deduped the second time; so was the probe.
        assertEquals(1, vm.state.value.mediaCandidate?.formats?.size)
        assertEquals(listOf(url), prober.probedUrls)
    }

    @Test
    fun `probe bursts are capped and freed capacity retries the skipped url`() = runTest(dispatcher) {
        val prober = GatedProber()
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")
        val urls = (0 until 10).map { index -> "https://cdn.example.com/v$index.mp4" }

        urls.forEach { url -> vm.reportSniffedMedia(sniffed(url), "https://example.com/watch") }
        sync()

        // Ten sniffed formats landed, but only 8 probes run concurrently.
        assertEquals(10, vm.state.value.mediaCandidate?.formats?.size)
        assertEquals(8, prober.gates.size)

        // Drain the in-flight probes; capacity frees up.
        prober.gates.forEach { it.complete(CandidateProber.ProbeResult.Unverified) }
        sync()

        // A later report of a skipped URL now gets its probe.
        vm.reportSniffedMedia(sniffed(urls[8]), "https://example.com/watch")
        sync()
        assertEquals(9, prober.gates.size)
    }

    @Test
    fun `a sniff beyond the format cap is not probed`() = runTest(dispatcher) {
        val prober = FakeProber()
        val vm = vm(prober)
        vm.openUrl("https://example.com/watch")

        (0 until 30).forEach { index ->
            vm.reportSniffedMedia(
                sniffed("https://cdn.example.com/v$index.mp4"),
                "https://example.com/watch"
            )
            sync()
        }
        assertEquals(30, vm.state.value.mediaCandidate?.formats?.size)
        assertEquals(30, prober.probedUrls.size)

        // The 31st format never lands (cap), so it is never probed either.
        vm.reportSniffedMedia(sniffed("https://cdn.example.com/v-overflow.mp4"), "https://example.com/watch")
        sync()

        assertEquals(30, vm.state.value.mediaCandidate?.formats?.size)
        assertEquals(30, prober.probedUrls.size)
    }

    @Test
    fun `probe skips the referer when the page url is blank`() = runTest(dispatcher) {
        val prober = FakeProber()
        val vm = vm(prober)

        vm.reportSniffedMedia(sniffed("https://cdn.example.com/noref.mp4"), "")
        sync()

        assertEquals(listOf<String>("https://cdn.example.com/noref.mp4"), prober.probedUrls)
        assertEquals(listOf<String?>(null), prober.referers)
    }
}
