package com.nova.downloader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.common.PublishedMedia
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.engine.conversion.ConversionOutput
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.dash.DashDownloadWorker
import com.nova.downloader.engine.downloader.DownloadCoordinator
import com.nova.downloader.engine.downloader.DownloadServiceLauncher
import com.nova.downloader.engine.downloader.HttpDownloadWorker
import com.nova.downloader.engine.downloader.MergedDownloadWorker
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaLinkRefresher
import com.nova.downloader.engine.hls.HlsDownloadWorker
import com.nova.downloader.core.network.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File
import java.util.UUID

/**
 * Conversion restart path: a row already marked SOURCE_READY must resume the
 * saved hidden source and never touch the network again. If the source was lost
 * (cache cleaner, failed move), the same row must download again instead of
 * failing forever or, worse, publishing a truncated destination.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadCoordinatorConversionTest {

    private lateinit var context: Context
    private lateinit var settingsScope: CoroutineScope
    private lateinit var settingsFile: File
    private lateinit var settings: SettingsDataStore
    private lateinit var repository: FakeDownloadRepository
    private lateinit var converter: RecordingConverter
    private lateinit var publisher: RecordingPublisher
    private val servers = mutableListOf<MockWebServer>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        allowWifiNetwork()

        settingsFile = File(context.filesDir, "coordinator-${UUID.randomUUID()}.preferences_pb")
        settingsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        settings = SettingsDataStore.forTest(
            PreferenceDataStoreFactory.create(
                scope = settingsScope,
                produceFile = { settingsFile }
            )
        )
        repository = FakeDownloadRepository()
        converter = RecordingConverter()
        publisher = RecordingPublisher()
    }

    @After
    fun tearDown() {
        servers.forEach { server -> runCatching { server.shutdown() } }
        settingsScope.cancel()
        settingsFile.delete()
    }

    @Test
    fun restart_with_existing_conversion_source_skips_the_network() = runBlocking {
        val root = downloadRoot()
        val source = File(root, ".saved.source.mp4").apply { writeBytes(payload) }
        val destination = File(root, "published.mp4")
        repository.seed(
            convertingTask(
                source = source,
                destination = destination,
                resolvedUrl = "https://cdn.example.invalid/never-fetched.mp4"
            )
        )

        val coordinator = coordinator()
        coordinator.start()

        awaitFinished()
        val row = repository.get(TASK_ID)!!
        assertEquals(DownloadStatus.COMPLETED, row.status)
        assertEquals(1, converter.calls)
        converter.inputs.single().let { input ->
            assertEquals(source.absolutePath, input.absolutePath)
        }
        assertArrayEquals(payload, converter.inputBytes.single())
        assertArrayEquals(converted, destination.readBytes())
        assertFalse("converted source must be deleted", source.exists())
        assertEquals(PostProcessState.NONE, row.postProcessState)
        assertEquals(destination.absolutePath, row.destinationPath)
        assertEquals("MP4", row.format)
        assertEquals("video/mp4", row.mimeType)
        assertEquals(converted.size.toLong(), row.totalBytes)
        assertEquals(listOf(destination.absolutePath), publisher.published)
    }

    @Test
    fun restart_with_missing_conversion_source_downloads_again() = runBlocking {
        val root = downloadRoot()
        val source = File(root, ".lost.source.mp4")
        assertFalse(source.exists())
        val destination = File(root, "republished.mp4")

        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
        server.start()
        servers += server

        repository.seed(
            convertingTask(
                source = source,
                destination = destination,
                resolvedUrl = server.url("/v.mp4").toString()
            )
        )

        val coordinator = coordinator()
        coordinator.start()

        awaitFinished()
        val row = repository.get(TASK_ID)!!
        assertEquals(DownloadStatus.COMPLETED, row.status)
        assertEquals(1, server.requestCount)
        assertEquals(1, converter.calls)
        assertArrayEquals(payload, converter.inputBytes.single())
        assertArrayEquals(converted, destination.readBytes())
        assertFalse("downloaded source must be deleted", source.exists())
        assertEquals(PostProcessState.NONE, row.postProcessState)
    }

    private fun coordinator(): DownloadCoordinator {
        val client = OkHttpClient()
        val http = HttpDownloadWorker(client)
        return DownloadCoordinator(
            context = context,
            repository = repository,
            worker = http,
            hlsWorker = HlsDownloadWorker(client, PageContextHeaders.NONE, FakeAvMuxer()),
            dashWorker = DashDownloadWorker(client, PageContextHeaders.NONE, http, FakeAvMuxer()),
            mergedWorker = MergedDownloadWorker(
                client, PageContextHeaders.NONE, http, FakeAvMuxer()
            ),
            settings = settings,
            network = NetworkMonitor(context),
            serviceLauncher = object : DownloadServiceLauncher {
                override fun start() = Unit
                override fun stop() = Unit
            },
            refresher = MediaLinkRefresher(ExtractorRegistry(emptyList())),
            converter = converter,
            publicMedia = publisher
        )
    }

    private fun convertingTask(
        source: File,
        destination: File,
        resolvedUrl: String
    ): DownloadTask = DownloadTask(
        id = TASK_ID,
        title = "convert me",
        sourceUrl = resolvedUrl,
        resolvedUrl = resolvedUrl,
        format = "VIDEO",
        quality = "1080p",
        totalBytes = payload.size.toLong(),
        downloadedBytes = 0L,
        status = DownloadStatus.QUEUED,
        fileName = destination.name,
        mimeType = "video/x-matroska",
        destinationPath = destination.absolutePath,
        outputProfile = OutputProfile.COMPATIBLE_MP4,
        postProcessState = PostProcessState.SOURCE_READY,
        conversionSourcePath = source.absolutePath
    )

    private fun awaitFinished() {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            val row = repository.snapshot().firstOrNull { it.id == TASK_ID }
            if (row != null && (row.status == DownloadStatus.COMPLETED || row.status == DownloadStatus.FAILED)) {
                return
            }
            Thread.sleep(25)
        }
        fail("coordinator did not finish: ${repository.snapshot()}")
    }

    private fun downloadRoot(): File {
        val root = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "downloads")
        root.mkdirs()
        return root
    }

    /** Robolectric starts with no network; the coordinator defaults to Wi-Fi-only. */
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

    private class RecordingConverter : MediaConverter {
        val inputs = mutableListOf<File>()
        val inputBytes = mutableListOf<ByteArray>()
        var calls = 0

        override fun isSupported(profile: OutputProfile): Boolean = true

        override suspend fun convert(
            input: File,
            output: File,
            allowedRoot: File,
            profile: OutputProfile,
            onProgress: (Int) -> Unit
        ): ConversionOutput {
            calls += 1
            inputs += input
            // The coordinator deletes the hidden source after publishing;
            // snapshot the bytes now so the assertion can prove what was fed
            // into the converter.
            inputBytes += input.readBytes()
            onProgress(100)
            output.writeBytes(converted)
            return ConversionOutput(
                file = output,
                mimeType = requireNotNull(profile.outputMimeType),
                profile = profile,
                sizeBytes = output.length()
            )
        }
    }

    private class RecordingPublisher : PublicMediaPublisher {
        val published = mutableListOf<String>()

        override fun publish(file: File, title: String, mimeType: String): PublishedMedia {
            published += file.absolutePath
            return PublishedMedia(file.absolutePath, file.name)
        }

        override fun scan(path: String, mimeType: String?) = Unit
        override fun remove(path: String) = Unit
        override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
    }

    private companion object {
        const val TASK_ID = "conversion-restart"
        const val TIMEOUT_MILLIS = 20_000L
        val payload = "downloaded-bytes".toByteArray()
        val converted = "converted-output".toByteArray()
    }
}
