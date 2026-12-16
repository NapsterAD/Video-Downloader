package com.nova.downloader

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.network.PrivateAddressGuardInterceptor
import com.nova.downloader.engine.extraction.CobaltExtractor
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaExtractor
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.engine.extraction.NoopYtDlpGateway
import com.nova.downloader.engine.extraction.SnapshotSubtitle
import com.nova.downloader.engine.extraction.YtDlpExtractor
import com.nova.downloader.engine.extraction.YtDlpFormatMapper
import com.nova.downloader.engine.extraction.YtDlpFormatSnapshot
import com.nova.downloader.engine.extraction.YtDlpGateway
import com.nova.downloader.engine.extraction.YtDlpInfoSnapshot
import com.nova.downloader.feature.browser.BrowserViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class YtDlpAndCobaltExtractorTest {

    private lateinit var storeScope: CoroutineScope
    private lateinit var storeFile: File
    private lateinit var settings: SettingsDataStore
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        storeFile = File(context.filesDir, "ytdl-cobalt-test-${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = storeScope,
            produceFile = { storeFile }
        )
        settings = SettingsDataStore.forTest(dataStore)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
        storeScope.cancel()
        storeFile.delete()
    }

    private class FakeYtDlpGateway(
        override val isAvailable: Boolean = true,
        private val snapshot: YtDlpInfoSnapshot? = null
    ) : YtDlpGateway {
        var calls = 0
        val seenUrls = mutableListOf<String>()

        override suspend fun version(): String = "2026.04.01"

        override suspend fun extractInfo(pageUrl: String): YtDlpInfoSnapshot? {
            calls++
            seenUrls += pageUrl
            return snapshot
        }
    }

    private class CountingExtractor(
        override val name: String,
        private val formats: List<MediaFormat>
    ) : MediaExtractor {
        var calls = 0
        override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()
        override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> {
            calls++
            return formats
        }
    }

    @Test
    fun ytDlpFormatMapper_mapsTiersHeadersArtistAndCombinedSizes() {
        val snapshot = YtDlpInfoSnapshot(
            id = "vid123",
            title = "Short Title",
            fulltitle = "Full Niche Video Title",
            uploader = "Creator Studio",
            durationSec = 95L,
            thumbnail = "https://cdn.example/poster.jpg",
            extractorKey = "BiliBili",
            httpHeaders = mapOf("User-Agent" to "NovaTestAgent/1.0", "Host" to "ignored.example"),
            formats = listOf(
                YtDlpFormatSnapshot(
                    formatId = "prog-360",
                    ext = "mp4",
                    vcodec = "avc1",
                    acodec = "mp4a",
                    height = 360,
                    tbrKbps = 600,
                    fileSize = 4_000_000L,
                    url = "https://cdn.example/prog360.mp4"
                ),
                YtDlpFormatSnapshot(
                    formatId = "v1080-vp9",
                    ext = "mp4",
                    vcodec = "vp09.00",
                    acodec = "none",
                    height = 1080,
                    tbrKbps = 2400,
                    fileSizeApproximate = 20_000_000L,
                    url = "https://cdn.example/v1080_vp9.mp4",
                    httpHeaders = mapOf("Referer" to "https://niche.example/watch/123")
                ),
                YtDlpFormatSnapshot(
                    formatId = "v1080-avc",
                    ext = "mp4",
                    vcodec = "avc1.640028",
                    acodec = "none",
                    height = 1080,
                    tbrKbps = 2200,
                    fileSize = 18_000_000L,
                    url = "https://cdn.example/v1080_avc.mp4",
                    httpHeaders = mapOf("Referer" to "https://niche.example/watch/123")
                ),
                YtDlpFormatSnapshot(
                    formatId = "a-m4a",
                    ext = "m4a",
                    vcodec = "none",
                    acodec = "mp4a.40.2",
                    abrKbps = 128,
                    fileSize = 2_000_000L,
                    url = "https://cdn.example/audio.m4a"
                ),
                YtDlpFormatSnapshot(
                    formatId = "hls-master",
                    ext = "m3u8",
                    height = 720,
                    url = "https://cdn.example/master.m3u8"
                )
            ),
            subtitles = listOf(
                SnapshotSubtitle(
                    url = "https://cdn.example/en.srt",
                    languageTag = "en",
                    displayLanguage = "English",
                    extension = "srt",
                    mimeType = "application/x-subrip"
                )
            )
        )

        val mapped = YtDlpFormatMapper.map(snapshot, "ytd-BiliBili-vid123")

        val merged = mapped.firstOrNull { it.audioUrl != null && it.quality == "1080p" }
        assertNotNull(merged)
        assertEquals("https://cdn.example/v1080_avc.mp4", merged!!.url) // AVC preferred over VP9
        assertEquals("https://cdn.example/audio.m4a", merged.audioUrl)
        assertEquals(20_000_000L, merged.contentLength)
        assertEquals("Creator Studio", merged.artist)
        assertEquals("Full Niche Video Title", merged.pageTitle)
        assertEquals("https://cdn.example/poster.jpg", merged.thumbUrl)
        assertEquals(95L, merged.durationSec)
        assertEquals("https://niche.example/watch/123", merged.requestData?.headers?.get("Referer"))
        assertEquals("NovaTestAgent/1.0", merged.requestData?.headers?.get("User-Agent"))
        assertFalse(merged.requestData?.headers?.containsKey("Host") == true)
        assertEquals(1, merged.subtitles.size)

        assertTrue(mapped.any { it.id.startsWith("ytd-p-mp4-360") })
        assertTrue(mapped.any { it.mimeType == "application/x-mpegURL" })
        assertTrue(mapped.any { it.quality == "Audio" && it.url == "https://cdn.example/audio.m4a" })
    }

    @Test
    fun ytDlpFormatMapper_handlesSingleTopLevelUrlSnapshot() {
        val snapshot = YtDlpInfoSnapshot(
            id = "clip1",
            title = "Single File",
            uploader = "Alice",
            url = "https://media.example/file.mp4",
            ext = "mp4",
            fileSize = 12345L
        )
        val mapped = YtDlpFormatMapper.map(snapshot, "ytd-generic-clip1")
        assertEquals(1, mapped.size)
        assertEquals("https://media.example/file.mp4", mapped.first().url)
        assertEquals(12345L, mapped.first().contentLength)
        assertEquals("Alice", mapped.first().artist)
    }

    @Test
    fun ytDlpExtractor_respectsAvailabilityAndToggle() = runBlocking {
        val sampleSnapshot = YtDlpInfoSnapshot(
            id = "v1",
            title = "Clip",
            url = "https://cdn.example/clip.mp4",
            ext = "mp4"
        )
        val fakeGateway = FakeYtDlpGateway(isAvailable = true, snapshot = sampleSnapshot)
        val extractor = YtDlpExtractor(fakeGateway, settings)

        val first = extractor.extractAsync(ExtractionContext("https://niche.example/v1"))
        assertEquals(1, first.size)
        assertEquals(1, fakeGateway.calls)

        settings.setYtDlpEnabled(false)
        val disabled = extractor.extractAsync(ExtractionContext("https://niche.example/v1"))
        assertTrue(disabled.isEmpty())
        assertEquals(1, fakeGateway.calls)

        val noopExtractor = YtDlpExtractor(NoopYtDlpGateway, settings)
        settings.setYtDlpEnabled(true)
        assertTrue(noopExtractor.extractAsync(ExtractionContext("https://niche.example/v1")).isEmpty())
        assertFalse(noopExtractor.isActive("https://niche.example/v1", privateSession = false))
    }

    @Test
    fun cobaltExtractor_postsJsonHandlesTunnelPickerAndSuppressesPrivateTabs() = runBlocking {
        val endpoint = server.url("/").toString()
        settings.setCobaltConfig(endpoint, "secret-token")
        settings.setCobaltEnabled(true)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status":"tunnel","url":"https://cobalt.cdn/tunnel_1080.mp4","filename":"awesome_clip.mp4"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{
                    "status":"picker",
                    "picker":[
                        {"type":"video","url":"https://cdn.example/slide1.mp4","thumb":"https://cdn.example/t1.jpg"},
                        {"type":"photo","url":"https://cdn.example/slide2.jpg"}
                    ],
                    "audio":"https://cdn.example/track.mp3",
                    "audioFilename":"track.mp3"
                    }"""
                )
        )

        val cobalt = CobaltExtractor(OkHttpClient(), settings)

        // Private browsing session must NEVER send the page URL to Cobalt.
        val privateResult = cobalt.extractAsync(
            ExtractionContext(pageUrl = "https://secret.example/watch/1", privateSession = true)
        )
        assertTrue(privateResult.isEmpty())
        assertEquals(0, server.requestCount)
        assertFalse(cobalt.isActive("https://secret.example/watch/1", privateSession = true))

        // Regular session: "tunnel" response + Api-Key auth header + JSON body.
        assertTrue(cobalt.isActive("https://public.example/watch/1", privateSession = false))
        val tunnelFormats = cobalt.extractAsync(
            ExtractionContext(pageUrl = "https://public.example/watch/1", privateSession = false)
        )
        assertEquals(1, tunnelFormats.size)
        assertEquals("https://cobalt.cdn/tunnel_1080.mp4", tunnelFormats.first().url)
        assertEquals("awesome_clip", tunnelFormats.first().pageTitle)

        val recorded1 = server.takeRequest()
        assertEquals("POST", recorded1.method)
        assertEquals("Api-Key secret-token", recorded1.getHeader("Authorization"))
        val sentJson = JSONObject(recorded1.body.readUtf8())
        assertEquals("https://public.example/watch/1", sentJson.getString("url"))
        assertEquals("max", sentJson.getString("videoQuality"))

        // Regular session: "picker" response maps gallery items + background audio.
        val pickerFormats = cobalt.extractAsync(
            ExtractionContext(pageUrl = "https://public.example/post/2", privateSession = false)
        )
        assertEquals(3, pickerFormats.size)
        assertEquals("https://cdn.example/slide1.mp4", pickerFormats[0].url)
        assertEquals("https://cdn.example/t1.jpg", pickerFormats[0].thumbUrl)
        assertEquals("image/jpeg", pickerFormats[1].mimeType)
        assertEquals("Audio", pickerFormats[2].quality)
    }

    @Test
    fun cobaltExtractor_reusesSsrfGuardBlockingLanWhenLocalNetworkDisabled() = runBlocking {
        // Literal loopback IP tests PrivateAddressGuardInterceptor directly without DNS resolution.
        val endpoint = "http://127.0.0.1:${server.port}/"
        settings.setCobaltConfig(endpoint, "", enabled = true)

        val blockedClient = OkHttpClient.Builder()
            .addInterceptor(PrivateAddressGuardInterceptor { false })
            .build()
        val blockedResult = CobaltExtractor(blockedClient, settings)
            .extractAsync(ExtractionContext("https://example.com/watch"))

        assertTrue(blockedResult.isEmpty())
        assertEquals(0, server.requestCount)

        // Enabling local-network opt-in lets self-hosted LAN Cobalt succeed.
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status":"redirect","url":"https://lan.example/ok.mp4","filename":"ok.mp4"}""")
        )
        val allowedClient = OkHttpClient.Builder()
            .addInterceptor(PrivateAddressGuardInterceptor { true })
            .build()
        val allowedResult = CobaltExtractor(allowedClient, settings)
            .extractAsync(ExtractionContext("https://example.com/watch"))
        assertEquals(1, allowedResult.size)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun cobaltExtractor_requestsMaxQualityInsteadOfCappingAt1080() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status":"redirect","url":"https://cdn.example/max.mp4","filename":"max.mp4"}""")
        )
        settings.setCobaltConfig(server.url("/").toString(), "", enabled = true)

        val result = CobaltExtractor(OkHttpClient(), settings)
            .extractAsync(ExtractionContext("https://example.com/watch"))
        assertEquals(1, result.size)

        val body = server.takeRequest().body.readUtf8()
        assertTrue("Cobalt must ask for the best source: $body", body.contains("\"videoQuality\":\"max\""))
    }

    @Test
    fun extractorRegistry_executesThreeStageWaterfallInStrictOrder() = runBlocking {
        val stage1 = CountingExtractor(
            "stage1",
            listOf(
                MediaFormat(
                    id = "s1",
                    label = "1080p",
                    mimeType = "video/mp4",
                    quality = "1080p",
                    url = "https://cdn.example/s1.mp4",
                    audioUrl = "https://cdn.example/s1.m4a"
                )
            )
        )
        val stage2 = CountingExtractor(
            "yt-dlp",
            listOf(MediaFormat("s2", "720p", "video/mp4", "720p", "https://cdn.example/s2.mp4"))
        )
        val stage3 = CountingExtractor(
            "cobalt",
            listOf(MediaFormat("s3", "480p", "video/mp4", "480p", "https://cdn.example/s3.mp4"))
        )

        // Stage 1 succeeds -> Stage 2 & Stage 3 skipped.
        val r1 = ExtractorRegistry(listOf(stage1), listOf(stage2), listOf(stage3))
            .extractAsync(ExtractionContext("https://site.example/video"))
        assertEquals("s1", r1?.formats?.single()?.id)
        assertEquals(1, stage1.calls)
        assertEquals(0, stage2.calls)
        assertEquals(0, stage3.calls)

        // Stage 1 empty -> Stage 2 wins, Stage 3 skipped.
        val empty1 = CountingExtractor("empty1", emptyList())
        val r2 = ExtractorRegistry(listOf(empty1), listOf(stage2), listOf(stage3))
            .extractAsync(ExtractionContext("https://niche.example/video"))
        assertEquals("s2", r2?.formats?.single()?.id)
        assertEquals(1, stage2.calls)
        assertEquals(0, stage3.calls)

        // Stage 1 & Stage 2 empty -> Stage 3 Cobalt rescues.
        val empty2 = CountingExtractor("empty2", emptyList())
        val r3 = ExtractorRegistry(listOf(empty1), listOf(empty2), listOf(stage3))
            .extractAsync(ExtractionContext("https://blocked.example/video"))
        assertEquals("s3", r3?.formats?.single()?.id)
        assertEquals(1, stage3.calls)

        // All empty -> null.
        val empty3 = CountingExtractor("empty3", emptyList())
        assertNull(
            ExtractorRegistry(listOf(empty1), listOf(empty2), listOf(empty3))
                .extractAsync(ExtractionContext("https://none.example/video"))
        )
    }

    @Test
    fun extractorRegistry_enrichesThinGenericSniffAndSkipsDirectMediaPages() = runBlocking {
        val thinGeneric = CountingExtractor(
            "generic",
            listOf(
                MediaFormat(
                    id = "sniffed-480",
                    label = "480p MP4",
                    mimeType = "video/mp4",
                    quality = "480p",
                    url = "https://cdn.example/sniffed-480.mp4"
                )
            )
        )
        val ytDlp = CountingExtractor(
            "yt-dlp",
            listOf(
                MediaFormat(
                    id = "ytd-1080",
                    label = "1080p · MP4",
                    mimeType = "video/mp4",
                    quality = "1080p",
                    url = "https://cdn.example/ytd-1080.mp4",
                    durationSec = 90L
                )
            )
        )

        val enriched = ExtractorRegistry(
            extractors = listOf(thinGeneric),
            secondaryExtractors = listOf(ytDlp)
        ).extractAsync(ExtractionContext("https://site.example/watch"))

        assertEquals(1, ytDlp.calls)
        assertTrue(enriched!!.formats.any { it.quality == "1080p" })

        // A direct media URL is already the source; do not pay for a second lookup.
        val directYtDlp = CountingExtractor("yt-dlp-direct", emptyList())
        ExtractorRegistry(
            extractors = listOf(thinGeneric),
            secondaryExtractors = listOf(directYtDlp)
        ).extractAsync(ExtractionContext("https://cdn.example/sniffed-480.mp4"))
        assertEquals(0, directYtDlp.calls)
    }

    @Test
    fun extractorRegistry_enrichesStage1WithYtDlpFor4kAndMusicSitesWithoutDuplicatingHeight() = runBlocking {
        val newPipe1080 = CountingExtractor(
            "newpipe",
            listOf(
                MediaFormat(
                    id = "np-m-mp4-1080",
                    label = "1080p · MP4 · merged with audio",
                    mimeType = "video/mp4",
                    quality = "1080p",
                    url = "https://cdn.example/np1080.mp4",
                    audioUrl = "https://cdn.example/np1080.m4a",
                    groupKey = "np-0-abc-1080",
                    durationSec = 120L
                ),
                MediaFormat(
                    id = "np-a-m4a-128",
                    label = "Audio · 128 kbps · M4A",
                    mimeType = "audio/mp4",
                    quality = "Audio",
                    url = "https://cdn.example/np128.m4a",
                    durationSec = 120L
                )
            )
        )
        val ytDlp4k = CountingExtractor(
            "yt-dlp",
            listOf(
                MediaFormat(
                    id = "ytd-m-mp4-2160",
                    label = "2160p · MP4 · merged with audio",
                    mimeType = "video/mp4",
                    quality = "2160p",
                    url = "https://cdn.example/ytd2160.mp4",
                    audioUrl = "https://cdn.example/ytd2160.m4a",
                    groupKey = "ytd-yt-abc-2160",
                    durationSec = 120L
                ),
                MediaFormat(
                    id = "ytd-m-mp4-1080",
                    label = "1080p · MP4 · merged with audio",
                    mimeType = "video/mp4",
                    quality = "1080p",
                    url = "https://cdn.example/ytd1080.mp4",
                    audioUrl = "https://cdn.example/ytd1080.m4a",
                    contentLength = 50_000_000L,
                    groupKey = "ytd-yt-abc-1080",
                    durationSec = 120L
                ),
                MediaFormat(
                    id = "ytd-a-opus-160",
                    label = "Audio · 160 kbps · OPUS",
                    mimeType = "audio/opus",
                    quality = "Audio",
                    url = "https://cdn.example/ytd160.opus",
                    contentLength = 3_200_000L,
                    durationSec = 120L
                )
            )
        )

        val candidate = ExtractorRegistry(
            extractors = listOf(newPipe1080),
            secondaryExtractors = listOf(ytDlp4k)
        ).extractAsync(ExtractionContext("https://www.youtube.com/watch?v=abc"))

        assertNotNull(candidate)
        assertEquals(1, ytDlp4k.calls)
        val video1080 = candidate!!.formats.filter { it.quality == "1080p" }
        assertEquals(1, video1080.size) // deduplicated cleanly across NewPipe + yt-dlp
        assertEquals(50_000_000L, video1080.single().contentLength) // kept size-known yt-dlp tier
        assertTrue(candidate.formats.any { it.quality == "2160p" })
        assertTrue(candidate.formats.any { it.mimeType == "audio/opus" && it.label.contains("160 kbps") })
    }

    @Test
    fun extractorRegistry_enrichesAudioOnlyMusicStage1WithYtDlp() = runBlocking {
        val stage1AudioOnly = CountingExtractor(
            "newpipe",
            listOf(
                MediaFormat(
                    id = "np-a-m4a-128",
                    label = "Audio · 128 kbps · M4A",
                    mimeType = "audio/mp4",
                    quality = "Audio",
                    url = "https://cdn.example/np128.m4a",
                    durationSec = 180L
                )
            )
        )
        val ytDlp = CountingExtractor(
            "yt-dlp",
            listOf(
                MediaFormat(
                    id = "ytd-a-opus-256",
                    label = "Audio · 256 kbps · OPUS",
                    mimeType = "audio/opus",
                    quality = "Audio",
                    url = "https://cdn.example/ytd256.opus",
                    durationSec = 180L
                )
            )
        )

        val candidate = ExtractorRegistry(
            extractors = listOf(stage1AudioOnly),
            secondaryExtractors = listOf(ytDlp)
        ).extractAsync(ExtractionContext("https://music.youtube.com/watch?v=song"))

        assertNotNull(candidate)
        assertEquals(1, ytDlp.calls)
        assertTrue(candidate!!.formats.any { it.mimeType == "audio/opus" })
    }

    @Test
    fun settingsDataStore_persistsYtDlpAndCobaltPreferences() = runBlocking {
        val initial = settings.settings.first()
        assertTrue(initial.ytDlpEnabled)
        assertFalse(initial.cobaltEnabled)
        assertEquals("", initial.cobaltEndpointUrl)
        assertEquals("", initial.cobaltApiKey)

        settings.setYtDlpEnabled(false)
        settings.setCobaltConfig(" https://cobalt.myhost.example/ ", " key-123 ")
        settings.setCobaltEnabled(true)

        val updated = settings.settings.first()
        assertFalse(updated.ytDlpEnabled)
        assertTrue(updated.cobaltEnabled)
        assertEquals("https://cobalt.myhost.example/", updated.cobaltEndpointUrl)
        assertEquals("key-123", updated.cobaltApiKey)

        // Clearing endpoint automatically disables Cobalt toggle as well.
        settings.setCobaltConfig("", "")
        val cleared = settings.settings.first()
        assertFalse(cleared.cobaltEnabled)
        assertEquals("", cleared.cobaltEndpointUrl)
        assertEquals("", cleared.cobaltApiKey)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun browserViewModel_maybeDeepExtract_routesNicheHostsAndSuppressesCobaltInPrivateTabs() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val stubRuntime = object : NewPipeRuntime {
                override val versionTag: String = "v0.26.5-test"
                override fun ensureInitialized() = Unit
                override fun supportedBy(pageUrl: String): Boolean = false
                override fun serviceFor(pageUrl: String) = null
            }

            val nicheSnapshot = YtDlpInfoSnapshot(
                id = "n99",
                title = "Niche Stream",
                uploader = "Niche Author",
                url = "https://cdn.example/n99.mp4",
                ext = "mp4"
            )
            val ytGateway = FakeYtDlpGateway(isAvailable = true, snapshot = nicheSnapshot)
            val ytExtractor = YtDlpExtractor(ytGateway, settings)
            val cobaltExtractor = CobaltExtractor(OkHttpClient(), settings)
            settings.setCobaltConfig(server.url("/").toString(), "", enabled = true)

            val vm = BrowserViewModel(
                extractorRegistry = ExtractorRegistry(
                    extractors = emptyList(),
                    secondaryExtractors = listOf(ytExtractor),
                    fallbackExtractors = listOf(cobaltExtractor)
                ),
                newPipeRuntime = stubRuntime
            )

            // Search engine result page must not spawn passive yt-dlp/Cobalt lookup.
            val searchUrl = "https://duckduckgo.com/?q=video+download"
            vm.openUrl(searchUrl)
            vm.maybeDeepExtract(searchUrl)
            delay(150)
            assertEquals(0, ytGateway.calls)
            assertEquals(0, server.requestCount)

            // Non-search niche video page invokes yt-dlp automatically and publishes format.
            val nicheUrl = "https://niche.example/watch/99"
            vm.openUrl(nicheUrl)
            vm.maybeDeepExtract(nicheUrl)
            repeat(40) {
                if (vm.state.value.mediaCandidate?.formats?.isNotEmpty() == true) return@repeat
                delay(25)
            }
            assertEquals(1, ytGateway.calls)
            assertEquals("Niche Author", vm.state.value.mediaCandidate?.artist)
            assertEquals("https://cdn.example/n99.mp4", vm.state.value.mediaCandidate?.formats?.single()?.url)

            // Private browsing tab with yt-dlp off + Cobalt enabled must NOT contact Cobalt.
            settings.setYtDlpEnabled(false)
            vm.setPrivateSession(true)
            val privUrl = "https://private-niche.example/watch/100"
            vm.openUrl(privUrl)
            vm.maybeDeepExtract(privUrl)
            delay(200)
            assertEquals(0, server.requestCount)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
