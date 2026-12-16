package com.nova.downloader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.AndroidDownloadFileManager
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.common.PublishedMedia
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.media.CoverArt
import com.nova.downloader.core.media.IsoBmffMetadata
import com.nova.downloader.core.media.IsoBmffMetadataTagger
import com.nova.downloader.core.media.IsoBmffTagUpdate
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.network.NetworkMonitor
import com.nova.downloader.core.vault.crypto.VaultMetadataStore
import com.nova.downloader.engine.conversion.ConversionOptions
import com.nova.downloader.engine.conversion.ConversionOutput
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.dash.DashDownloadWorker
import com.nova.downloader.engine.downloader.DownloadCoordinator
import com.nova.downloader.engine.downloader.DownloadServiceLauncher
import com.nova.downloader.engine.downloader.HttpDownloadWorker
import com.nova.downloader.engine.downloader.MergedDownloadWorker
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.LinkGrabResolver
import com.nova.downloader.engine.extraction.MediaExtractor
import com.nova.downloader.engine.extraction.MediaLinkRefresher
import com.nova.downloader.engine.extraction.NewPipeFormatMapper
import com.nova.downloader.engine.extraction.NewPipeStreamsSnapshot
import com.nova.downloader.engine.extraction.SnapshotVideo
import com.nova.downloader.engine.hls.HlsDownloadWorker
import com.nova.downloader.engine.media.Mp4MetadataTaggingService
import com.nova.downloader.engine.muxer.AvMuxer
import com.nova.downloader.feature.library.LibraryViewModel
import com.nova.downloader.feature.player.PreviewHeaderContext
import com.nova.downloader.navigation.NovaSharedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Mp4MetadataTaggingAndPipelineTest {

    private lateinit var context: Context
    private lateinit var settingsScope: CoroutineScope
    private lateinit var settingsFile: File
    private lateinit var settings: SettingsDataStore
    private lateinit var repository: FakeDownloadRepository
    private val servers = mutableListOf<MockWebServer>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        allowWifiNetwork()

        settingsFile = File(context.filesDir, "tagging-${UUID.randomUUID()}.preferences_pb")
        settingsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        settings = SettingsDataStore.forTest(
            PreferenceDataStoreFactory.create(
                scope = settingsScope,
                produceFile = { settingsFile }
            )
        )
        repository = FakeDownloadRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        servers.forEach { server -> runCatching { server.shutdown() } }
        settingsScope.cancel()
        settingsFile.delete()
    }

    @Test
    fun newPipeMapper_and_extractorRegistry_propagateUploaderAsArtist() = runBlocking {
        val snapshot = NewPipeStreamsSnapshot(
            pageTitle = "Synthwave Study Session",
            uploader = "Chilled Nova",
            durationSec = 180L,
            thumbUrl = "https://cdn.example.com/poster.jpg",
            videoStreams = listOf(
                SnapshotVideo(
                    url = "https://cdn.example.com/video-720.mp4",
                    isVideoOnly = false,
                    height = 720,
                    containerSuffix = "mp4",
                    codec = "avc1",
                    contentLength = 1024L
                )
            ),
            audioStreams = emptyList(),
            subtitles = emptyList()
        )
        val mapped = NewPipeFormatMapper.map(snapshot, "yt-1")
        assertTrue(mapped.isNotEmpty())
        assertEquals("Chilled Nova", mapped.first().artist)

        val candidate = ExtractorRegistry(
            listOf(
                object : MediaExtractor {
                    override val name = "np"
                    override fun extract(context: ExtractionContext) = emptyList<com.nova.downloader.core.model.MediaFormat>()
                    override suspend fun extractAsync(context: ExtractionContext) = mapped
                }
            )
        ).extractAsync(ExtractionContext("https://youtube.com/watch?v=abc", title = ""))

        assertNotNull(candidate)
        assertEquals("Synthwave Study Session", candidate!!.title)
        assertEquals("Chilled Nova", candidate.artist)
        assertEquals("https://cdn.example.com/poster.jpg", candidate.thumbUrl)
    }

    @Test
    fun vaultRedactedTask_clearsArtistAndThumbUrlFromPlaintextRoomRow() {
        val full = DownloadTask(
            id = "task-vault-1",
            title = "Private Track",
            sourceUrl = "https://secret.example/audio.m4a",
            format = "M4A",
            quality = "Audio",
            totalBytes = 2048L,
            downloadedBytes = 2048L,
            status = DownloadStatus.COMPLETED,
            artist = "Secret Creator",
            thumbUrl = "https://secret.example/art.jpg"
        )

        val redacted = VaultMetadataStore.toRedactedTask(
            task = full,
            destinationPath = "/data/user/0/app/no_backup/vault/files/task-vault-1.nova",
            plaintextSize = 2048L,
            preVaultVisibleInDownloads = false,
            originalFileName = "Private Track.m4a",
            originalMimeType = "audio/mp4",
            contentSha256 = "abc"
        )

        assertEquals(VaultMetadataStore.REDACTED_TITLE, redacted.title)
        assertEquals("", redacted.artist)
        assertNull(redacted.thumbUrl)
        assertEquals("", redacted.sourceUrl)
    }

    @Test
    fun downloadCoordinator_tagsMp4WithArtworkAndArtistBeforePublishing() = runBlocking {
        val rawMp4 = buildMinimalFastStartMp4()
        val jpegBytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0xFF.toByte(), 0xD9.toByte()
        )
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/clip.mp4" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "video/mp4")
                        .setBody(Buffer().write(rawMp4))
                    "/poster.jpg" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "image/jpeg")
                        .setBody(Buffer().write(jpegBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
            start()
        }
        servers += server

        var tagsAtPublishTime: IsoBmffMetadata? = null
        val capturingPublisher = object : PublicMediaPublisher {
            override fun publish(file: File, title: String, mimeType: String): PublishedMedia {
                tagsAtPublishTime = IsoBmffMetadataTagger.readTags(file)
                return PublishedMedia(file.absolutePath, file.name)
            }
            override fun scan(path: String, mimeType: String?) = Unit
            override fun remove(path: String) = Unit
            override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
        }

        val client = OkHttpClient()
        val http = HttpDownloadWorker(client)
        val coordinator = DownloadCoordinator(
            context = context,
            repository = repository,
            worker = http,
            hlsWorker = HlsDownloadWorker(client, PageContextHeaders.NONE, FakeAvMuxer()),
            dashWorker = DashDownloadWorker(client, PageContextHeaders.NONE, http, FakeAvMuxer()),
            mergedWorker = MergedDownloadWorker(client, PageContextHeaders.NONE, http, FakeAvMuxer()),
            settings = settings,
            network = NetworkMonitor(context),
            serviceLauncher = object : DownloadServiceLauncher {
                override fun start() = Unit
                override fun stop() = Unit
            },
            refresher = MediaLinkRefresher(ExtractorRegistry(emptyList())),
            converter = object : MediaConverter {
                override fun isSupported(profile: OutputProfile) = true
                override suspend fun convert(
                    input: File,
                    output: File,
                    allowedRoot: File,
                    profile: OutputProfile,
                    onProgress: (Int) -> Unit
                ) = ConversionOutput(output, "video/mp4", profile, 0L)
            },
            publicMedia = capturingPublisher,
            containerTagger = Mp4MetadataTaggingService(client)
        )

        val enqueued = coordinator.enqueue(
            title = "Captured Talk",
            sourceUrl = server.url("/clip.mp4").toString(),
            format = "MP4",
            quality = "1080p",
            totalBytes = rawMp4.size.toLong(),
            mimeType = "video/mp4",
            artist = "Creator Channel",
            thumbUrl = server.url("/poster.jpg").toString()
        )
        coordinator.start()

        val completed = awaitTask(enqueued.id)
        assertEquals(DownloadStatus.COMPLETED, completed.status)
        assertNotNull("PublicMediaPublisher must receive already-tagged container", tagsAtPublishTime)
        assertEquals("Captured Talk", tagsAtPublishTime!!.title)
        assertEquals("Creator Channel", tagsAtPublishTime!!.artist)
        assertEquals(Mp4MetadataTaggingService.TOOL_NAME, tagsAtPublishTime!!.tool)
        assertEquals(CoverArt.Format.JPEG, tagsAtPublishTime!!.coverArt?.format)
        assertArrayEquals(jpegBytes, tagsAtPublishTime!!.coverArt?.bytes)
        assertTrue(
            "Task totalBytes must reflect tagged container length",
            completed.totalBytes > rawMp4.size.toLong()
        )
    }

    @Test
    fun extractAudio_tagsExtractedM4aWithMetadataArtworkAndScansMediaStore() = runBlocking {
        val tempDir = File(context.cacheDir, "extract-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val sourceVideo = File(tempDir, "Talk.mp4").apply { writeBytes(buildMinimalFastStartMp4()) }
            val jpegBytes = byteArrayOf(
                0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
                0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0xFF.toByte(), 0xD9.toByte()
            )
            val server = MockWebServer().apply {
                enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "image/jpeg")
                        .setBody(Buffer().write(jpegBytes))
                )
                start()
            }
            servers += server

            repository.seed(
                DownloadTask(
                    id = "vid-1",
                    title = "Keynote Speech",
                    artist = "Speaker Name",
                    thumbUrl = server.url("/cover.jpg").toString(),
                    sourceUrl = "https://example.com/talk.mp4",
                    format = "MP4",
                    quality = "1080p",
                    totalBytes = sourceVideo.length(),
                    downloadedBytes = sourceVideo.length(),
                    status = DownloadStatus.COMPLETED,
                    fileName = sourceVideo.name,
                    mimeType = "video/mp4",
                    destinationPath = sourceVideo.absolutePath
                )
            )

            val scanned = mutableListOf<Pair<String, String?>>()
            val scanPublisher = object : PublicMediaPublisher {
                override fun publish(file: File, title: String, mimeType: String) = null
                override fun scan(path: String, mimeType: String?) {
                    scanned += path to mimeType
                }
                override fun remove(path: String) = Unit
                override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
            }
            val extractingMuxer = object : AvMuxer {
                override fun merge(videoPath: String, audioPath: String, outputPath: String): String? = null
                override fun remuxToMp4(inputPath: String, outputPath: String): Boolean = false
                override fun extractAudio(inputPath: String, outputPath: String): Boolean {
                    File(outputPath).writeBytes(buildMinimalFastStartMp4())
                    return true
                }
            }

            val vm = LibraryViewModel(
                repository = repository,
                files = AndroidDownloadFileManager(),
                muxer = extractingMuxer,
                vault = FakeVaultRepository(repository),
                containerTagger = Mp4MetadataTaggingService(OkHttpClient()),
                publicMedia = scanPublisher
            )

            vm.extractAudio("vid-1")
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline && repository.snapshot().none { it.id.startsWith("ex-") }) {
                Thread.sleep(20)
            }

            val extracted = repository.snapshot().firstOrNull { it.id.startsWith("ex-") }
            assertNotNull("Expected extracted audio row", extracted)
            assertEquals("Keynote Speech", extracted!!.title)
            assertEquals("Speaker Name", extracted.artist)
            val m4aFile = File(extracted.destinationPath)
            val tags = IsoBmffMetadataTagger.readTags(m4aFile)
            assertNotNull(tags)
            assertEquals("Keynote Speech", tags!!.title)
            assertEquals("Speaker Name", tags.artist)
            assertEquals(Mp4MetadataTaggingService.TOOL_NAME, tags.tool)
            assertArrayEquals(jpegBytes, tags.coverArt?.bytes)
            assertEquals(listOf(m4aFile.absolutePath to "audio/mp4"), scanned)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun renameCurrent_updatesMp4TitleAtomWhilePreservingArtistAndCover() = runBlocking {
        val tempDir = File(context.cacheDir, "rename-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val originalFile = File(tempDir, "Old Name.mp4").apply { writeBytes(buildMinimalFastStartMp4()) }
            val pngBytes = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
            )
            assertTrue(
                IsoBmffMetadataTagger.writeTags(
                    originalFile,
                    IsoBmffTagUpdate(
                        title = "Old Name",
                        artist = "Creator Kept",
                        tool = "NOVA",
                        coverArt = CoverArt(pngBytes, CoverArt.Format.PNG)
                    )
                )
            )
            repository.seed(
                DownloadTask(
                    id = "ren-1",
                    title = "Old Name",
                    artist = "Creator Kept",
                    sourceUrl = "https://example.com/old.mp4",
                    format = "MP4",
                    quality = "1080p",
                    totalBytes = originalFile.length(),
                    downloadedBytes = originalFile.length(),
                    status = DownloadStatus.COMPLETED,
                    fileName = originalFile.name,
                    mimeType = "video/mp4",
                    destinationPath = originalFile.absolutePath
                )
            )

            val shared = NovaSharedViewModel(
                downloadCoordinator = FakeDownloadController(),
                repository = repository,
                files = AndroidDownloadFileManager(),
                previewHeaders = PreviewHeaderContext(),
                linkGrabResolver = LinkGrabResolver(
                    ExtractorRegistry(emptyList()),
                    CandidateProber(OkHttpClient())
                ),
                containerTagger = Mp4MetadataTaggingService(OkHttpClient())
            )
            shared.selectItem(
                LibraryItem(
                    id = "ren-1",
                    title = "Old Name",
                    fileName = originalFile.name,
                    mimeType = "video/mp4",
                    sizeBytes = originalFile.length(),
                    localPath = originalFile.absolutePath,
                    artist = "Creator Kept"
                )
            )

            shared.renameCurrent("Brand New Title")
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline && repository.get("ren-1")?.title != "Brand New Title") {
                Thread.sleep(20)
            }
            val renamedRow = repository.get("ren-1")!!
            assertEquals("Brand New Title", renamedRow.title)
            val renamedFile = File(renamedRow.destinationPath)
            assertTrue(renamedFile.exists())
            assertEquals("Brand New Title.mp4", renamedFile.name)

            val tags = IsoBmffMetadataTagger.readTags(renamedFile)!!
            assertEquals("Brand New Title", tags.title)
            assertEquals("Creator Kept", tags.artist)
            assertEquals("NOVA", tags.tool)
            assertArrayEquals(pngBytes, tags.coverArt?.bytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadCoordinator_fetchesSubtitleTrackAndPassesToConverterWhenBurnRequested() = runBlocking {
        val rawMp4 = buildMinimalFastStartMp4()
        val srtBody = "1\n00:00:00,000 --> 00:00:01,500\nBurned Caption\n"
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/video.mp4" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "video/mp4")
                        .setBody(Buffer().write(rawMp4))
                    "/track.srt" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/x-subrip")
                        .setBody(srtBody)
                    else -> MockResponse().setResponseCode(404)
                }
            }
            start()
        }
        servers += server

        var receivedSubtitleText: String? = null
        var receivedBitrate: Int? = null
        var receivedProfile: OutputProfile? = null
        val recordingConverter = object : MediaConverter {
            override fun isSupported(profile: OutputProfile) = true
            override suspend fun convert(
                input: File,
                output: File,
                allowedRoot: File,
                profile: OutputProfile,
                options: ConversionOptions,
                onProgress: (Int) -> Unit
            ): ConversionOutput {
                receivedSubtitleText = options.subtitleFile?.readText()
                receivedBitrate = options.audioBitrateKbps
                receivedProfile = profile
                output.writeBytes(rawMp4)
                onProgress(100)
                return ConversionOutput(output, "video/mp4", profile, output.length())
            }
            override suspend fun convert(
                input: File,
                output: File,
                allowedRoot: File,
                profile: OutputProfile,
                onProgress: (Int) -> Unit
            ) = convert(input, output, allowedRoot, profile, ConversionOptions(), onProgress)
        }

        val client = OkHttpClient()
        val http = HttpDownloadWorker(client)
        val coordinator = DownloadCoordinator(
            context = context,
            repository = repository,
            worker = http,
            hlsWorker = HlsDownloadWorker(client, PageContextHeaders.NONE, FakeAvMuxer()),
            dashWorker = DashDownloadWorker(client, PageContextHeaders.NONE, http, FakeAvMuxer()),
            mergedWorker = MergedDownloadWorker(client, PageContextHeaders.NONE, http, FakeAvMuxer()),
            settings = settings,
            network = NetworkMonitor(context),
            serviceLauncher = object : DownloadServiceLauncher {
                override fun start() = Unit
                override fun stop() = Unit
            },
            refresher = MediaLinkRefresher(ExtractorRegistry(emptyList())),
            converter = recordingConverter,
            publicMedia = object : PublicMediaPublisher {
                override fun publish(file: File, title: String, mimeType: String) =
                    PublishedMedia(file.absolutePath, file.name)
                override fun scan(path: String, mimeType: String?) = Unit
                override fun remove(path: String) = Unit
                override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
            },
            containerTagger = Mp4MetadataTaggingService(client),
            httpClient = client
        )

        val enqueued = coordinator.enqueue(
            title = "Captioned Clip",
            sourceUrl = server.url("/video.mp4").toString(),
            format = "MP4",
            quality = "720p",
            totalBytes = rawMp4.size.toLong(),
            mimeType = "video/mp4",
            outputProfile = OutputProfile.ORIGINAL,
            audioBitrateKbps = 256,
            burnSubtitleUrl = server.url("/track.srt").toString()
        )
        coordinator.start()

        val completed = awaitTask(enqueued.id)
        assertEquals(DownloadStatus.COMPLETED, completed.status)
        assertEquals(OutputProfile.COMPATIBLE_MP4, receivedProfile)
        assertEquals(256, receivedBitrate)
        assertEquals(srtBody, receivedSubtitleText)
    }

    @Test
    fun libraryViewModel_convertToAudioProfile_and_burnSubtitle_updateLibrary() = runBlocking {
        val tempDir = File(context.cacheDir, "lib-tools-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val videoFile = File(tempDir, "Lecture.mp4").apply { writeBytes(buildMinimalFastStartMp4()) }
            val srtFile = File(tempDir, "Lecture.srt").apply {
                writeText("1\n00:00:00,000 --> 00:00:01,000\nSlide 1\n")
            }
            repository.seed(
                DownloadTask(
                    id = "src-1",
                    title = "Lecture",
                    artist = "Prof",
                    sourceUrl = "https://example.com/lecture.mp4",
                    format = "MP4",
                    quality = "1080p",
                    totalBytes = videoFile.length(),
                    downloadedBytes = videoFile.length(),
                    status = DownloadStatus.COMPLETED,
                    fileName = videoFile.name,
                    mimeType = "video/mp4",
                    destinationPath = videoFile.absolutePath
                )
            )

            val recordedModes = mutableListOf<Pair<OutputProfile, Int?>>()
            val fakeConverter = object : MediaConverter {
                override fun isSupported(profile: OutputProfile) = true
                override suspend fun convert(
                    input: File,
                    output: File,
                    allowedRoot: File,
                    profile: OutputProfile,
                    options: ConversionOptions,
                    onProgress: (Int) -> Unit
                ): ConversionOutput {
                    recordedModes += profile to options.audioBitrateKbps
                    val bytes = if (profile == OutputProfile.COMPATIBLE_MP4) buildMinimalFastStartMp4()
                    else "MP3-BYTES".toByteArray()
                    output.writeBytes(bytes)
                    return ConversionOutput(output, requireNotNull(profile.outputMimeType), profile, output.length())
                }
                override suspend fun convert(
                    input: File,
                    output: File,
                    allowedRoot: File,
                    profile: OutputProfile,
                    onProgress: (Int) -> Unit
                ) = convert(input, output, allowedRoot, profile, ConversionOptions(), onProgress)
            }

            val vm = LibraryViewModel(
                repository = repository,
                files = AndroidDownloadFileManager(),
                muxer = FakeAvMuxer(),
                vault = FakeVaultRepository(repository),
                converter = fakeConverter
            )

            vm.convertToAudioProfile("src-1", OutputProfile.AUDIO_MP3, bitrateKbps = 320)
            val deadline1 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline1 && repository.snapshot().none { it.mimeType == "audio/mpeg" }) {
                Thread.sleep(20)
            }
            val mp3Row = repository.snapshot().firstOrNull { it.mimeType == "audio/mpeg" }
            assertNotNull("Converted MP3 must appear in Library", mp3Row)
            assertEquals("MP3", mp3Row!!.format)
            assertEquals(320, mp3Row.audioBitrateKbps)
            assertEquals("Prof", mp3Row.artist)

            vm.burnSubtitleIntoVideo("src-1", srtFile.absolutePath)
            val deadline2 = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline2 && repository.snapshot().none { it.id.startsWith("burn-") }) {
                Thread.sleep(20)
            }
            val burnedRow = repository.snapshot().firstOrNull { it.id.startsWith("burn-") }
            assertNotNull("Burned MP4 must appear in Library", burnedRow)
            assertTrue(burnedRow!!.title.contains("Subtitled"))
            assertTrue(recordedModes.contains(OutputProfile.AUDIO_MP3 to 320))
            assertTrue(recordedModes.any { it.first == OutputProfile.COMPATIBLE_MP4 })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun awaitTask(taskId: String): DownloadTask {
        val deadline = System.currentTimeMillis() + 20_000L
        while (System.currentTimeMillis() < deadline) {
            val row = repository.snapshot().firstOrNull { it.id == taskId }
            if (row != null && (row.status == DownloadStatus.COMPLETED || row.status == DownloadStatus.FAILED)) {
                return row
            }
            Thread.sleep(25)
        }
        fail("coordinator did not finish: ${repository.snapshot()}")
        error("unreachable")
    }

    private fun buildMinimalFastStartMp4(): ByteArray {
        val ftyp = wrap("ftyp", "isom".toAscii() + int32(0x200) + "isomiso2".toAscii())
        val mvhd = wrap("mvhd", ByteArray(96))
        val payload = "FAKE_MP4_PAYLOAD".toByteArray(StandardCharsets.US_ASCII)
        val mdat = wrap("mdat", payload)
        fun makeMoov(offset: Long): ByteArray {
            val stco = wrap("stco", ByteArray(8) + int32(offset.toInt())).also {
                writeInt32(it, 12, 1)
            }
            val stbl = wrap("stbl", stco)
            val minf = wrap("minf", stbl)
            val mdia = wrap("mdia", minf)
            val trak = wrap("trak", mdia)
            return wrap("moov", mvhd + trak)
        }
        val placeholder = makeMoov(0L)
        val moov = makeMoov(ftyp.size.toLong() + placeholder.size.toLong() + 8L)
        return ByteArrayOutputStream().apply {
            write(ftyp); write(moov); write(mdat)
        }.toByteArray()
    }

    private fun wrap(type: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        writeInt32(out, 0, out.size)
        System.arraycopy(type.toAscii(), 0, out, 4, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    private fun String.toAscii() = toByteArray(StandardCharsets.ISO_8859_1)

    private fun int32(v: Int) = ByteArray(4).also { writeInt32(it, 0, v) }

    private fun writeInt32(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 24) and 0xFF).toByte()
        b[o + 1] = ((v ushr 16) and 0xFF).toByte()
        b[o + 2] = ((v ushr 8) and 0xFF).toByte()
        b[o + 3] = (v and 0xFF).toByte()
    }

    private fun allowWifiNetwork() {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadow = Shadows.shadowOf(manager)
        shadow.setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI,
                0,
                true,
                NetworkInfo.State.CONNECTED
            )
        )
        val network = requireNotNull(manager.activeNetwork)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(capabilities).apply {
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        }
        shadow.setNetworkCapabilities(network, capabilities)
    }
}
