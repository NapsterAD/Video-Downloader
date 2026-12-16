package com.nova.downloader

import com.nova.downloader.core.common.DownloadFileManager
import com.nova.downloader.core.common.RenamedFile
import com.nova.downloader.core.datastore.PlaybackPositions
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryFilter
import com.nova.downloader.core.model.LibrarySort
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.vault.VaultPendingMoves
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaObservation
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.engine.hls.HlsManifestInspector
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import com.nova.downloader.feature.browser.BrowserViewModel
import com.nova.downloader.feature.library.LibraryViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryAndBrowserViewModelTest {

    /** Deep extraction stays off in these tests: supportedBy is always false. */
    private object FakeNewPipeRuntime : NewPipeRuntime {
        override val versionTag: String = "v0.26.5-test"
        override fun ensureInitialized() = Unit
        override fun supportedBy(pageUrl: String): Boolean = false
        override fun serviceFor(pageUrl: String): org.schabi.newpipe.extractor.StreamingService? = null
    }

    private val dispatcher = StandardTestDispatcher()

    private fun sync() = dispatcher.scheduler.runCurrent()

    private fun browser(): BrowserViewModel =
        BrowserViewModel(
            ExtractorRegistry.default(),
            FakeNewPipeRuntime,
            object : CandidateProber(OkHttpClient()) {
                override suspend fun probe(url: String, referer: String?): ProbeResult = ProbeResult.Unverified
            },
            // HLS tests report manifests on purpose. Stub both network
            // inspectors so no coroutine escapes runTest and fails the next
            // test with "uncaught exception before the test started".
            manifestPreflight = object : ManifestPreflightInspector(OkHttpClient()) {
                override suspend fun inspect(
                    url: String,
                    mimeType: String,
                    headers: Map<String, String>,
                    requestData: MediaRequestData?
                ): ManifestPreflightInspector.Result? = null
            },
            hlsInspector = object : HlsManifestInspector(OkHttpClient()) {
                override suspend fun inspect(
                    url: String,
                    headers: Map<String, String>,
                    requestData: MediaRequestData?
                ): HlsManifestInspector.Inspection? = null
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

    private fun completedTask(id: String, title: String, mime: String, size: Long, updated: Long) =
        DownloadTask(
            id = id, title = title, sourceUrl = "https://cdn.example.com/$id",
            format = "MP4", quality = "1080p", totalBytes = size, downloadedBytes = size,
            status = DownloadStatus.COMPLETED, mimeType = mime, destinationPath = "/downloads/$id",
            updatedAt = updated
        )

    private fun libraryFixture(): Pair<FakeDownloadRepository, FakeDownloadFileManager> {
        val repo = FakeDownloadRepository()
        seedAll(repo, libraryRows())
        return repo to FakeDownloadFileManager()
    }

    private fun libraryRows(): List<DownloadTask> = listOf(
        completedTask("a", "Design tutorial", "video/mp4", 300, 300),
        completedTask("b", "Weekend playlist", "audio/mpeg", 100, 200),
        completedTask("c", "Creative motion", "video/mp4", 200, 100)
    )

    /** Replaces the fake repository's rows in one shot (spread for vararg seed). */
    private fun seedAll(repo: FakeDownloadRepository, tasks: List<DownloadTask>) =
        repo.seed(*tasks.toTypedArray())

    @Test
    fun `library search and filters narrow results`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), FakeVaultRepository(repo))
        assertEquals(3, vm.visibleItems.first().size)

        vm.setQuery("design")
        assertEquals(1, vm.visibleItems.first().size)

        vm.setQuery("")
        vm.setFilter(LibraryFilter.AUDIO)
        assertEquals(1, vm.visibleItems.first().size)
        assertTrue(vm.visibleItems.first().first().isAudio)

        vm.setFilter(LibraryFilter.VIDEOS)
        assertEquals(2, vm.visibleItems.first().size)
    }

    @Test
    fun `library sorting honours selected order`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), FakeVaultRepository(repo))
        assertEquals("Design tutorial", vm.visibleItems.first().first().title) // recent

        vm.setSort(LibrarySort.LARGEST)
        assertEquals("Design tutorial", vm.visibleItems.first().first().title) // 300 bytes
        vm.setSort(LibrarySort.NAME)
        assertEquals("Creative motion", vm.visibleItems.first().first().title)
    }

    @Test
    fun `library delete removes file and item`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), FakeVaultRepository(repo))
        vm.delete("a")
        sync()
        assertTrue(vm.visibleItems.first().none { it.id == "a" })
        assertEquals(listOf("/downloads/a"), files.deleted)
    }

    private class FakePlaybackPositions : PlaybackPositions {
        val saved = mutableMapOf<String, Long>()

        override suspend fun save(url: String, positionMs: Long) {
            saved[url] = positionMs
        }

        override suspend fun positionFor(url: String): Long = saved[url] ?: 0L
    }

    @Test
    fun `library resume positions expose only saved points past the threshold`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val positions = FakePlaybackPositions().apply {
            saved["/downloads/a"] = 42_000L
            saved["/downloads/b"] = 4_999L
            saved["/downloads/c"] = 5_000L
        }
        val vm = LibraryViewModel(
            repo,
            files,
            FakeAvMuxer(),
            FakeVaultRepository(repo),
            playbackPositions = positions
        )

        assertEquals(
            mapOf("/downloads/a" to 42_000L, "/downloads/c" to 5_000L),
            vm.resumePositions.first { it.isNotEmpty() }
        )
    }

    @Test
    fun `library resume positions re-read after an explicit refresh`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val positions = FakePlaybackPositions().apply { saved["/downloads/a"] = 42_000L }
        val vm = LibraryViewModel(
            repo,
            files,
            FakeAvMuxer(),
            FakeVaultRepository(repo),
            playbackPositions = positions
        )

        assertEquals(42_000L, vm.resumePositions.first { it.isNotEmpty() }["/downloads/a"])

        // Positions are not Room rows, so only the explicit return hook can
        // surface a newer save without a repository emission.
        positions.saved["/downloads/a"] = 91_000L
        vm.refreshResumePositions()
        assertEquals(
            91_000L,
            vm.resumePositions.first { it["/downloads/a"] == 91_000L }["/downloads/a"]
        )
    }

    @Test
    fun `library hides rows that are already vaulted`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        seedAll(
            repo,
            libraryRows().map { task ->
                if (task.id == "a") task.copy(vaulted = true, destinationPath = "/vault/a.mp4") else task
            }
        )
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), FakeVaultRepository(repo))

        assertEquals(2, vm.visibleItems.first().size)
        assertTrue(vm.visibleItems.first().none { it.id == "a" })
        // Predicate-first keeps collecting until sharing actually starts.
        assertEquals(listOf("a"), vm.vaulted.first { it.isNotEmpty() }.map { it.id })
    }

    @Test
    fun `move to vault flags the row hides it from the library and reports done`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo)
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        sync()

        assertEquals(listOf("a"), vault.movedIds)
        val row = repo.snapshot().first { it.id == "a" }
        assertEquals(true, row.vaulted)
        assertEquals("/vault/a", row.destinationPath)

        assertEquals(2, vm.visibleItems.first().size)
        assertTrue(vm.visibleItems.first().none { it.id == "a" })
        assertEquals(listOf("a"), vm.vaulted.first { it.isNotEmpty() }.map { it.id })

        // Busy state is always cleared, success or failure.
        assertTrue(vm.vaultingIds.value.isEmpty())
        assertEquals(R.string.vault_moved_done, vm.vaultMessage.value)
        vm.consumeVaultMessage()
        assertEquals(null, vm.vaultMessage.value)
    }

    @Test
    fun `locked vault keeps the move pending and opens the vault`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo).apply { moveResult = VaultResult.Locked }
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)
        try {
            vm.moveToVault("a")
            sync()

            assertEquals("a", VaultPendingMoves.peek())
            assertEquals(true, vm.vaultNavigation.value)
            assertEquals(R.string.vault_unlock_to_move, vm.vaultMessage.value)
            assertEquals(false, repo.snapshot().first { it.id == "a" }.vaulted)
            assertTrue(vm.vaultingIds.value.isEmpty())

            vm.consumeVaultNavigation()
            assertEquals(false, vm.vaultNavigation.value)
        } finally {
            VaultPendingMoves.clear("a")
        }
    }

    @Test
    fun `uninitialized vault keeps the move pending and opens setup`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo).apply { moveResult = VaultResult.NotSetUp }
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)
        try {
            vm.moveToVault("a")
            sync()

            assertEquals("a", VaultPendingMoves.peek())
            assertEquals(true, vm.vaultNavigation.value)
            assertEquals(R.string.vault_unlock_to_move, vm.vaultMessage.value)
            assertEquals(false, repo.snapshot().first { it.id == "a" }.vaulted)
        } finally {
            VaultPendingMoves.clear("a")
        }
    }

    @Test
    fun `move to vault skips already vaulted rows and unfinished rows`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        seedAll(
            repo,
            libraryRows().map { task ->
                if (task.id == "a") task.copy(vaulted = true, destinationPath = "/vault/a.mp4") else task
            } + DownloadTask(
                id = "z", title = "Still downloading", sourceUrl = "https://cdn.example.com/z",
                format = "MP4", quality = "1080p", totalBytes = 10, downloadedBytes = 1,
                status = DownloadStatus.DOWNLOADING
            )
        )
        val vault = FakeVaultRepository(repo)
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        vm.moveToVault("z")
        sync()

        assertTrue(vault.movedIds.isEmpty())
        assertEquals(null, vm.vaultMessage.value)
    }

    @Test
    fun `restore returns the row to the library and clears the busy state`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo)
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        sync()
        assertEquals(listOf("a"), vm.vaulted.first { it.isNotEmpty() }.map { it.id })
        // The move's snackbar is consumed before the next operation, exactly
        // as the UI consumes each one-shot message it shows.
        vm.consumeVaultMessage()
        vm.restoreFromVault("a")
        sync()

        assertEquals(listOf("a"), vault.restoredIds)
        val row = repo.snapshot().first { it.id == "a" }
        assertEquals(false, row.vaulted)
        assertEquals("/downloads/a", row.destinationPath)

        assertEquals(3, vm.visibleItems.first().size)
        assertTrue(vm.vaulted.first { it.isEmpty() }.isEmpty())
        assertTrue(vm.vaultingIds.value.isEmpty())
        // A successful restore is its own feedback: no one-shot message.
        assertEquals(null, vm.vaultMessage.value)
    }

    @Test
    fun `failed vault move keeps the row visible and clears the busy state`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo).apply { moveResult = VaultResult.CopyFailed("disk full") }
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        sync()

        // The engine refused the move: the row stays public and visible.
        assertEquals(false, repo.snapshot().first { it.id == "a" }.vaulted)
        assertEquals(3, vm.visibleItems.first().size)
        assertTrue(vm.vaultingIds.value.isEmpty())
        assertEquals(R.string.vault_move_failed, vm.vaultMessage.value)
    }

    @Test
    fun `failed restore reports a message and clears the busy state`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo)
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        sync()
        vault.restoreResult = VaultResult.MissingFile
        vm.restoreFromVault("a")
        sync()

        assertEquals(true, repo.snapshot().first { it.id == "a" }.vaulted)
        assertTrue(vm.vaultingIds.value.isEmpty())
        // The restore path has its own failure copy (the vault route commit's
        // "dedicated restore-failure message").
        assertEquals(R.string.vault_restore_failed, vm.vaultMessage.value)
    }

    @Test
    fun `delete vaulted removes file and row`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        val vault = FakeVaultRepository(repo)
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), vault)

        vm.moveToVault("a")
        sync()
        assertEquals(listOf("a"), vm.vaulted.first { it.isNotEmpty() }.map { it.id })
        vm.deleteVaulted("a")
        sync()

        assertEquals(listOf("a"), vault.deletedIds)
        assertTrue(repo.snapshot().none { it.id == "a" })
        assertTrue(vm.vaulted.first { it.isEmpty() }.isEmpty())
    }

    @Test
    fun `extract audio is unavailable for vaulted rows`() = runTest(dispatcher) {
        val (repo, files) = libraryFixture()
        seedAll(
            repo,
            libraryRows().map { task ->
                if (task.id == "a") task.copy(vaulted = true, destinationPath = "/vault/a.mp4") else task
            }
        )
        val vm = LibraryViewModel(repo, files, FakeAvMuxer(), FakeVaultRepository(repo))

        vm.extractAudio("a")
        sync()

        assertTrue(repo.snapshot().none { it.id.startsWith("ex-") })
        assertEquals(null, vm.extractionMessage.value)
    }

    @Test
    fun `browser rejects unsafe navigation and records history`() = runTest(dispatcher) {
        val vm = BrowserViewModel(ExtractorRegistry.default(), FakeNewPipeRuntime)
        vm.openUrl("javascript:alert(1)")
        assertTrue(vm.state.first().history.isEmpty())

        vm.openUrl("https://example.com/watch?v=1")
        assertEquals("https://example.com/watch?v=1", vm.state.first().activeTab.url)
        assertEquals(1, vm.state.first().history.size)
    }

    @Test
    fun `browser tabs can be created selected and closed`() = runTest(dispatcher) {
        val vm = BrowserViewModel(ExtractorRegistry.default(), FakeNewPipeRuntime)
        val second = vm.newTab()
        assertEquals(2, vm.state.first().tabs.size)
        assertEquals(second, vm.state.first().activeTabId)

        vm.selectTab("tab-1")
        assertEquals("tab-1", vm.state.first().activeTabId)
        vm.closeTab(second)
        assertEquals(1, vm.state.first().tabs.size)

        vm.closeTab("tab-1")
        assertEquals(1, vm.state.first().tabs.size)
        assertNull(vm.state.first().activeTab.url)
    }

    @Test
    fun `direct media candidate uses the file name as its title`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.state.value.activeTab.id
        val page = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"
        vm.onPageStarted(tab, page)
        vm.reportDetectedUrls(listOf(MediaObservation(page)), page, tab)

        // displayUrl would be "www.soundhelix.com/examples/mp3/…"; the sheet
        // should name the file, not the address.
        assertEquals("SoundHelix Song 1", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `detected media urls create a deduplicated candidate`() = runTest(dispatcher) {
        val vm = browser()
        vm.reportDetectedUrls(
            listOf(
                MediaObservation("https://cdn.example.com/clip.mp4"),
                MediaObservation("https://cdn.example.com/clip.mp4#t=5"),
                MediaObservation("https://example.com/page.html")
            ),
            "https://example.com/watch"
        )
        val candidate = vm.state.first().mediaCandidate
        assertEquals(1, candidate?.formats?.size)
        assertEquals("https://cdn.example.com/clip.mp4", candidate?.formats?.first()?.url)
        assertEquals(true, vm.state.first().canShowDownload)

        vm.reportDetectedUrls(listOf(MediaObservation("javascript:alert(1)")), "https://example.com/watch")
        assertEquals(1, vm.state.first().mediaCandidate?.formats?.size)
    }

    @Test
    fun `response MIME adds extensionless media alongside existing extracted formats`() = runTest(dispatcher) {
        val vm = browser()
        val page = "https://example.com/watch"
        val stream = "https://cdn.example.com/file?id=42"
        val existingFormat = MediaFormat(
            id = "known", label = "1080p", mimeType = "video/mp4", quality = "1080p",
            url = "https://cdn.example.com/known.mp4", audioUrl = "https://cdn.example.com/audio.m4a"
        )
        vm.openUrl(page)
        vm.setMediaCandidate(MediaCandidate(page, "Extracted title", listOf(existingFormat), durationSec = 120))

        vm.reportDetectedUrls(listOf(MediaObservation(stream)), page)
        vm.reportDetectedUrls(listOf(MediaObservation(stream, "video/mp4; charset=UTF-8")), page)
        vm.reportDetectedUrls(listOf(MediaObservation(stream)), page)

        val candidate = vm.state.value.mediaCandidate
        assertEquals("Extracted title", candidate?.title)
        assertEquals(120L, candidate?.durationSec)
        assertEquals(listOf(existingFormat.url, stream), candidate?.formats?.map { it.url })
        assertEquals(existingFormat, candidate?.formats?.first())
        assertEquals("video/mp4", candidate?.formats?.last()?.mimeType)
    }

    @Test
    fun `media candidate controls download button`() = runTest(dispatcher) {
        val vm = BrowserViewModel(ExtractorRegistry.default(), FakeNewPipeRuntime)
        assertEquals(false, vm.state.first().canShowDownload)
        vm.setMediaCandidate(
            MediaCandidate(
                pageUrl = "https://example.com",
                title = "Video",
                formats = emptyList()
            )
        )
        assertEquals(false, vm.state.first().canShowDownload)
    }

    /**
     * "One contextual action" ownership: a report is only allowed to arm the
     * download control when it comes from the tab the user is looking at.
     * Without this, a retained background WebView (or a second tab on the same
     * URL) could re-arm or clear the active tab's action.
     */
    @Test
    fun `a report from a background tab never arms the active tab action`() = runTest(dispatcher) {
        val vm = browser()
        val backgroundTab = vm.newTab()
        vm.openUrl("https://example.com/background")
        vm.newTab()
        vm.openUrl("https://example.com/foreground")

        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/bg.mp4")),
            "https://example.com/background",
            backgroundTab
        )

        assertNull(vm.state.first().mediaCandidate)
    }

    @Test
    fun `the first report on a freshly opened tab is accepted`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.newTab()
        vm.openUrl("https://example.com/watch")

        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/clip.mp4")), "https://example.com/watch", tab
        )

        assertEquals(1, vm.state.first().mediaCandidate?.formats?.size)
    }

    /**
     * Two tabs can legitimately show the same URL. The URL alone cannot decide
     * ownership, so a stale clear from the inactive tab must not wipe the
     * active tab's freshly detected media.
     */
    @Test
    fun `a clear from another tab with the same url is ignored`() = runTest(dispatcher) {
        val vm = browser()
        val first = vm.newTab()
        vm.openUrl("https://example.com/same")
        val second = vm.newTab()
        vm.openUrl("https://example.com/same")

        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/clip.mp4")), "https://example.com/same", second
        )
        assertEquals(1, vm.state.first().mediaCandidate?.formats?.size)

        // The inactive tab reports its own navigation → must not clear.
        vm.setMediaCandidate(null, first)
        assertEquals(1, vm.state.first().mediaCandidate?.formats?.size)

        // The active tab's own navigation does clear.
        vm.setMediaCandidate(null, second)
        assertNull(vm.state.first().mediaCandidate)
    }

    @Test
    fun `late probe from a prior navigation cannot remove a reloaded format`() = runTest(dispatcher) {
        val oldProbe = CompletableDeferred<CandidateProber.ProbeResult>()
        val prober = object : CandidateProber(OkHttpClient()) {
            private var probes = 0

            override suspend fun probe(url: String, referer: String?): ProbeResult =
                if (probes++ == 0) oldProbe.await() else ProbeResult.Unverified
        }
        val vm = BrowserViewModel(ExtractorRegistry.default(), FakeNewPipeRuntime, prober)
        val tab = vm.state.value.activeTab.id
        val page = "https://example.com/watch"
        val observation = MediaObservation("https://cdn.example.com/clip.mp4")
        vm.onPageStarted(tab, page)
        vm.reportDetectedUrls(listOf(observation), page, tab)
        sync()

        vm.onPageStarted(tab, page)
        vm.reportDetectedUrls(listOf(observation), page, tab)
        sync()
        oldProbe.complete(CandidateProber.ProbeResult.Junk)
        sync()

        assertEquals(page, vm.state.value.activeTab.url)
        assertEquals(observation.url, vm.state.value.mediaCandidate?.formats?.single()?.url)
    }

    /**
     * HLS manifests are sniffed before the document title arrives, so the
     * candidate starts with the URL as its label. The title callback reports
     * the WebView's committed URL, which may carry a trailing slash — the
     * upgrade must still land or the download sheet shows a raw URL.
     */
    @Test
    fun `hls candidate picks up the page title after a trailing-slash url`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, "https://example.com/watch")
        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/master.m3u8")),
            "https://example.com/watch",
            tab
        )
        assertEquals("example.com/watch", vm.state.value.mediaCandidate?.title)

        vm.setPageTitle(tab, "https://example.com/watch/", "Big Buck Bunny")

        assertEquals("Big Buck Bunny", vm.state.value.mediaCandidate?.title)
        // The requested URL stays canonical (it is the Referer the engine
        // replays); the committed trailing-slash variant is only for matching.
        assertEquals("https://example.com/watch", vm.state.value.mediaCandidate?.pageUrl)
    }

    @Test
    fun `a title reported by a background tab does not overwrite the active tab`() = runTest(dispatcher) {
        val vm = browser()
        val background = vm.state.value.activeTab.id
        vm.openUrl("https://example.com/background")
        val foreground = vm.newTab()
        vm.openUrl("https://example.com/foreground")

        vm.setPageTitle(background, "https://example.com/background", "Background title")

        assertEquals("example.com/foreground", vm.state.value.activeTab.title)
        assertEquals(
            "Background title",
            vm.state.value.tabs.first { it.id == background }.title
        )
    }

    @Test
    fun `a late title from a page the tab already left is ignored`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.state.value.activeTab.id
        vm.onPageStarted(tab, "https://example.com/watch")
        vm.setMediaCandidate(
            MediaCandidate(
                pageUrl = "https://example.com/watch",
                title = "example.com/watch",
                formats = listOf(
                    MediaFormat(
                        id = "hls", label = "Adaptive", mimeType = "application/x-mpegURL",
                        quality = "Adaptive", url = "https://cdn.example.com/master.m3u8"
                    )
                )
            ),
            tab
        )

        vm.setPageTitle(tab, "https://example.com/somewhere-else", "Wrong page")

        assertEquals("example.com/watch", vm.state.value.mediaCandidate?.title)
    }

    /**
     * A social/video metadata title names the video, while document.title is
     * often "Video | Site". The metadata read must upgrade the plain page
     * title but never overwrite a title an extractor already supplied.
     */
    @Test
    fun `media metadata title upgrades the document title`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.state.value.activeTab.id
        val page = "https://example.com/watch"
        vm.onPageStarted(tab, page)
        vm.reportDetectedUrls(
            listOf(MediaObservation("https://cdn.example.com/master.m3u8")), page, tab
        )
        vm.setPageTitle(tab, page, "Video | Site")

        vm.setMediaTitle(tab, page, "The Actual Video")

        assertEquals("The Actual Video", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `media metadata never overwrites an extractor title`() = runTest(dispatcher) {
        val vm = browser()
        val tab = vm.state.value.activeTab.id
        val page = "https://example.com/watch"
        vm.onPageStarted(tab, page)
        vm.setMediaCandidate(
            MediaCandidate(
                pageUrl = page,
                title = "Extracted Video Name",
                formats = listOf(
                    MediaFormat(
                        id = "hls", label = "Adaptive", mimeType = "application/x-mpegURL",
                        quality = "Adaptive", url = "https://cdn.example.com/master.m3u8"
                    )
                )
            ),
            tab
        )
        vm.setPageTitle(tab, page, "Page Title")

        vm.setMediaTitle(tab, page, "OG Title")

        assertEquals("Extracted Video Name", vm.state.value.mediaCandidate?.title)
    }

    @Test
    fun `failed delete keeps the row and reports the file is still there`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val task = completedTask("a", "Design tutorial", "video/mp4", 300, 300)
        repo.seed(task)
        val vm = LibraryViewModel(repo, stuckFiles(), FakeAvMuxer(), FakeVaultRepository(repo))

        vm.delete(task.id)
        dispatcher.scheduler.runCurrent()

        assertEquals(R.string.library_delete_failed, vm.extractionMessage.value)
        assertNotNull(repo.get(task.id))
    }

    @Test
    fun `failed batch delete reports once and keeps the undeletable rows`() = runTest(dispatcher) {
        val repo = FakeDownloadRepository()
        val first = completedTask("a", "Design tutorial", "video/mp4", 300, 300)
        val second = completedTask("b", "Weekend playlist", "audio/mpeg", 100, 200)
        repo.seed(first, second)
        val vm = LibraryViewModel(repo, stuckFiles(), FakeAvMuxer(), FakeVaultRepository(repo))

        vm.deleteSelected(setOf(first.id, second.id))
        dispatcher.scheduler.runCurrent()

        assertEquals(R.string.library_delete_failed, vm.extractionMessage.value)
        assertEquals(1, vm.extractionMessageStamp.value)
        assertNotNull(repo.get(first.id))
        assertNotNull(repo.get(second.id))
    }

    /**
     * A file manager that cannot remove the file and still reports it present,
     * which is the only shape that makes a delete fail (an absent file is
     * reconciled by the view model).
     */
    private fun stuckFiles(): DownloadFileManager = object : DownloadFileManager {
        override fun delete(path: String): Boolean = false
        override fun exists(path: String): Boolean = true
        override fun rename(path: String, requestedName: String): RenamedFile? = null
    }
}
