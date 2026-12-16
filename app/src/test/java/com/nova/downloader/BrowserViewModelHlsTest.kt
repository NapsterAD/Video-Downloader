package com.nova.downloader

import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.browser.MediaSniffer
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaObservation
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.engine.hls.HlsManifestInspector
import com.nova.downloader.engine.hls.HlsVariant
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import com.nova.downloader.feature.browser.BrowserViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * HLS quality expansion at the ViewModel seam: one sniffed master playlist
 * becomes real quality rows, the original adaptive row is replaced, and any
 * inspection failure leaves the downloadable manifest untouched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserViewModelHlsTest {

    private object FakeNewPipeRuntime : NewPipeRuntime {
        override val versionTag: String = "v0.26.5-test"
        override fun ensureInitialized() = Unit
        override fun supportedBy(pageUrl: String): Boolean = false
        override fun serviceFor(pageUrl: String): org.schabi.newpipe.extractor.StreamingService? = null
    }

    private class FakeProber : CandidateProber(OkHttpClient(), PageContextHeaders.NONE) {
        override suspend fun probe(url: String, referer: String?): ProbeResult = ProbeResult.Unverified
    }

    private class FakeInspector : HlsManifestInspector(OkHttpClient()) {
        var result: Inspection? = null
        var lastUrl: String? = null
        var lastHeaders: Map<String, String> = emptyMap()

        override suspend fun inspect(
            url: String,
            headers: Map<String, String>,
            requestData: MediaRequestData?
        ): Inspection? {
            lastUrl = url
            lastHeaders = headers
            return result
        }
    }

    private class FakePreflight : ManifestPreflightInspector(OkHttpClient()) {
        val urls = mutableListOf<String>()
        var delayMs: Long = 0

        override suspend fun inspect(
            url: String,
            mimeType: String,
            headers: Map<String, String>,
            requestData: MediaRequestData?
        ): Result {
            urls += url
            if (delayMs > 0) delay(delayMs)
            return Result(ManifestPreflight(ManifestPreflightState.DOWNLOADABLE_VOD))
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sniffedMaster(url: String) = MediaSniffer.Sniffed(
        url = url,
        mimeType = "application/x-mpegURL",
        label = "HLS · Stream",
        quality = "Adaptive",
        isAudio = false,
        isHls = true
    )

    private fun vm(
        inspector: FakeInspector,
        preflight: FakePreflight = FakePreflight()
    ) = BrowserViewModel(
        extractorRegistry = ExtractorRegistry.default(),
        newPipeRuntime = FakeNewPipeRuntime,
        candidateProber = FakeProber(),
        hlsInspector = inspector,
        manifestPreflight = preflight,
        pageContext = PageContextHeaders { _, _ -> mapOf("Referer" to "https://page.example.com/") }
    )

    @Test
    fun `extensionless master observation expands into sorted quality rows`() = runTest(dispatcher) {
        val master = "https://cdn.example.com/manifest"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = true,
                variants = listOf(
                    HlsVariant("https://cdn.example.com/720.m3u8", 800_000, 1280, 720),
                    HlsVariant("https://cdn.example.com/1080.m3u8", 2_400_000, 1920, 1080)
                ),
                hasKey = false
            )
        }
        val vm = vm(inspector)
        val page = "https://page.example.com/watch"
        val media = MediaObservation(master, "application/vnd.apple.mpegurl")
        vm.openUrl(page)

        vm.reportDetectedUrls(listOf(media), page)
        dispatcher.scheduler.runCurrent()
        vm.reportDetectedUrls(listOf(media), page)

        val formats = vm.state.value.mediaCandidate?.formats.orEmpty()
        assertEquals(2, formats.size)
        assertEquals("1080p", formats[0].quality)
        assertEquals("1080p · HLS", formats[0].label)
        assertEquals("720p", formats[1].quality)
        assertTrue(formats.none { it.url == master })
        assertEquals(master, inspector.lastUrl)
        assertEquals("https://page.example.com/", inspector.lastHeaders["Referer"])
    }

    @Test
    fun `media playlist keeps the original downloadable row`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/media.m3u8"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(isMaster = false, variants = emptyList(), hasKey = false)
        }
        val vm = vm(inspector)
        vm.openUrl("https://page.example.com/watch")

        vm.reportSniffedMedia(sniffedMaster(url), "https://page.example.com/watch")
        dispatcher.scheduler.runCurrent()

        val formats = vm.state.value.mediaCandidate?.formats.orEmpty()
        assertEquals(1, formats.size)
        assertEquals(url, formats.single().url)
    }

    @Test
    fun `late page title upgrades an already sniffed HLS candidate`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/media.m3u8"
        val page = "https://page.example.com/watch/42"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = false,
                variants = emptyList(),
                hasKey = false
            )
        }
        val vm = vm(inspector)
        vm.openUrl(page)
        vm.reportSniffedMedia(sniffedMaster(url), page)

        assertEquals("page.example.com/watch/42", vm.state.value.mediaCandidate?.title)
        vm.setPageTitle(vm.state.value.activeTab.id, page, "The actual video title")

        assertEquals("The actual video title", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `late document title preserves an extractor supplied title`() = runTest(dispatcher) {
        val page = "https://page.example.com/watch/42"
        val vm = vm(FakeInspector())
        vm.openUrl(page)
        vm.setMediaCandidate(
            com.nova.downloader.core.model.MediaCandidate(
                pageUrl = page,
                title = "Extractor video title",
                formats = listOf(
                    com.nova.downloader.core.model.MediaFormat(
                        id = "hls",
                        label = "HLS · Stream",
                        mimeType = "application/x-mpegURL",
                        quality = "Adaptive",
                        url = "https://cdn.example.com/master.m3u8"
                    )
                )
            )
        )

        vm.setPageTitle(vm.state.value.activeTab.id, page, "Site chrome title")

        assertEquals("Extractor video title", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `HLS observation metadata title wins the page url fallback`() = runTest(dispatcher) {
        val master = "https://cdn.example.com/master.m3u8"
        val page = "https://page.example.com/watch/42"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = false,
                variants = emptyList(),
                hasKey = false
            )
        }
        val vm = vm(inspector)
        vm.openUrl(page)

        vm.reportDetectedUrls(
            listOf(
                MediaObservation(
                    url = master,
                    mimeType = "application/vnd.apple.mpegurl",
                    pageTitle = "OG video title"
                )
            ),
            page
        )

        assertEquals("OG video title", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `duplicate HLS observation can enrich a late metadata title`() = runTest(dispatcher) {
        val master = "https://cdn.example.com/master.m3u8"
        val page = "https://page.example.com/watch/42"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = false,
                variants = emptyList(),
                hasKey = false
            )
        }
        val vm = vm(inspector)
        vm.openUrl(page)
        vm.reportDetectedUrls(
            listOf(MediaObservation(master, "application/vnd.apple.mpegurl")),
            page
        )

        vm.reportDetectedUrls(
            listOf(
                MediaObservation(
                    url = master,
                    mimeType = "application/vnd.apple.mpegurl",
                    pageTitle = "Late SPA title"
                )
            ),
            page
        )

        assertEquals("Late SPA title", vm.state.value.mediaCandidate?.title)
        assertEquals(1, vm.state.value.mediaCandidate?.formats?.size)
    }

    @Test
    fun `HLS session data title upgrades a direct manifest candidate`() = runTest(dispatcher) {
        val manifest = "https://cdn.example.com/master.m3u8"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = false,
                variants = emptyList(),
                hasKey = false,
                title = "Manifest movie title"
            )
        }
        val vm = vm(inspector)
        vm.openUrl(manifest)

        vm.reportSniffedMedia(sniffedMaster(manifest), manifest)
        dispatcher.scheduler.runCurrent()

        assertEquals("Manifest movie title", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `inspection failure never removes the manifest`() = runTest(dispatcher) {
        val url = "https://cdn.example.com/master.m3u8"
        val inspector = FakeInspector().apply { result = null }
        val vm = vm(inspector)
        vm.openUrl("https://page.example.com/watch")

        vm.reportSniffedMedia(sniffedMaster(url), "https://page.example.com/watch")
        dispatcher.scheduler.runCurrent()

        assertEquals(url, vm.state.value.mediaCandidate?.formats?.single()?.url)
    }

    @Test
    fun `preflight queues every expanded variant beyond concurrency limit`() = runTest(dispatcher) {
        val master = "https://cdn.example.com/master.m3u8"
        val variants = (1..5).map { index ->
            HlsVariant(
                url = "https://cdn.example.com/$index.m3u8",
                bandwidth = index * 500_000L,
                width = index * 320,
                height = index * 180
            )
        }
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(true, variants, false)
        }
        val preflight = FakePreflight().apply { delayMs = 1 }
        val vm = vm(inspector, preflight)
        val page = "https://page.example.com/watch"
        vm.openUrl(page)

        vm.reportSniffedMedia(sniffedMaster(master), page)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(setOf(master) + variants.map { it.url }, preflight.urls.toSet())
        assertEquals(5, vm.state.value.mediaCandidate?.formats?.size)
        assertTrue(
            vm.state.value.mediaCandidate?.formats.orEmpty().all {
                it.preflight?.state == ManifestPreflightState.DOWNLOADABLE_VOD
            }
        )
    }

    @Test
    fun `split audio master propagates audioUrl onto expanded HLS formats`() = runTest(dispatcher) {
        val master = "https://cdn.example.com/master.m3u8"
        val inspector = FakeInspector().apply {
            result = HlsManifestInspector.Inspection(
                isMaster = true,
                variants = listOf(
                    HlsVariant(
                        url = "https://cdn.example.com/1080.m3u8",
                        bandwidth = 2_400_000,
                        width = 1920,
                        height = 1080,
                        audioGroupId = "aac",
                        audioUrl = "https://cdn.example.com/audio-en.m3u8"
                    )
                ),
                hasKey = false
            )
        }
        val vm = vm(inspector)
        val page = "https://page.example.com/watch"
        vm.openUrl(page)
        vm.reportSniffedMedia(sniffedMaster(master), page)
        dispatcher.scheduler.runCurrent()

        val format = vm.state.value.mediaCandidate?.formats?.single()
        assertEquals("https://cdn.example.com/1080.m3u8", format?.url)
        assertEquals("https://cdn.example.com/audio-en.m3u8", format?.audioUrl)
    }

    @Test
    fun `private session skips browser history and recent searches`() = runTest(dispatcher) {
        val vm = vm(FakeInspector())
        vm.openUrl("https://public.example.com/one")
        vm.addRecentSearch("public search")

        vm.setPrivateSession(true)
        vm.openUrl("https://private.example.com/two")
        vm.addRecentSearch("secret search")

        val state = vm.state.value
        assertTrue(state.isPrivateSession)
        assertEquals(listOf("https://public.example.com/one"), state.history)
        assertEquals(listOf("public search"), state.recentSearches)
    }
}
