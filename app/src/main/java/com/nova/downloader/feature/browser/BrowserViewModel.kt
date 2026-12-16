package com.nova.downloader.feature.browser

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.browser.MediaSniffer
import com.nova.downloader.engine.browser.MseRecordingManager
import com.nova.downloader.engine.extraction.CandidateProber
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaObservation
import com.nova.downloader.engine.extraction.BrowserMediaEvent
import com.nova.downloader.engine.extraction.MediaNames
import com.nova.downloader.engine.extraction.MseRecordingEvent
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.engine.extraction.site.SiteParserRegistry
import com.nova.downloader.engine.hls.HlsManifestInspector
import com.nova.downloader.engine.hls.HlsVariant
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * One browser tab. New tabs carry a blank [title]: the localized placeholder
 * ("New tab") is resolved at the render site, so this ViewModel never holds
 * UI copy (or a Context to resolve it with).
 */
data class BrowserTab(
    val id: String,
    val url: String?,
    val title: String,
    /** Site icon URL when the page exposes one. The decoded Bitmap itself is
     * held by the composable: WebChromeClient delivers a Bitmap, not a URL. */
    val faviconUrl: String? = null
)

/** How media discovery behaves for the active page. */
enum class BrowserMediaSelectionMode {
    /** Normal single-player/document-wide discovery. */
    PASSIVE,
    /** A feed/gallery has multiple players; wait for the user's choice. */
    AWAITING_PLAYBACK,
    /** Accept requests belonging to the video that just started playing. */
    CAPTURING_PLAYBACK
}

data class BrowserUiState(
    val tabs: List<BrowserTab> = listOf(BrowserTab("tab-1", null, "")),
    val activeTabId: String = "tab-1",
    val history: List<String> = emptyList(),
    val mediaCandidate: MediaCandidate? = null,
    /** WebView load progress for the active tab; 100 = idle/complete. */
    val loadingProgress: Int = 100,
    /** Most-recent-first queries submitted from the address bar. */
    val recentSearches: List<String> = emptyList(),
    internal val mediaGeneration: Long = 0,
    internal val expandedHlsUrls: Set<String> = emptySet(),
    /** True once this page proves blob/MSE playback or a capturable media element. */
    val mseDetected: Boolean = false,
    val mseRecording: Boolean = false,
    /** Largest media-element inventory reported by this document. */
    val mediaElementCount: Int = 0,
    val mediaSelectionMode: BrowserMediaSelectionMode = BrowserMediaSelectionMode.PASSIVE,
    val isPrivateSession: Boolean = false
) {
    val activeTab: BrowserTab get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val canShowDownload: Boolean get() = mediaCandidate?.hasFormats == true
}

/** Browser tab/history state. WebView instances stay in the composable (they need Context). */
@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val extractorRegistry: ExtractorRegistry,
    private val newPipeRuntime: NewPipeRuntime,
    /**
     * "Prove before you show" (docs/SNAPTUBE_SNIFFER_DECODE.md, adoptable 1):
     * proves network-sniffed candidates in the background once they land in
     * the sheet. The defaulted parameter keeps the pre-probe construction
     * sites (unit tests) compiling unchanged; Hilt always injects the real
     * one bound to the app's [OkHttpClient] and page-context header source.
     */
    private val candidateProber: CandidateProber = CandidateProber(OkHttpClient()),
    /**
     * Per-site parser stack: lets player-API pages that NewPipe does not
     * cover (Vimeo/Dailymotion/Reddit/X/Facebook/Instagram/TikTok/…) enter
     * the same async deep-extraction path. Defaulted for pre-parser tests.
     */
    private val siteParsers: SiteParserRegistry = SiteParserRegistry(emptyList()),
    /**
     * HLS master-playlist reader: turns one opaque "Adaptive" row into real
     * quality choices. Defaulted so existing ViewModel tests keep compiling;
     * Hilt injects the app's singleton.
     */
    private val hlsInspector: HlsManifestInspector = HlsManifestInspector(OkHttpClient()),
    /** Manifest preflight before enqueue: blocks DRM/live/unsupported manifests. */
    private val manifestPreflight: ManifestPreflightInspector = ManifestPreflightInspector(OkHttpClient()),
    /** Referer/cookies replayed when reading a manifest. */
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE,
    private val mseRecordingManager: MseRecordingManager? = null
) : ViewModel() {

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    private var nextTabId = 2

    private data class ReportOwner(val tabId: String, val generation: Long)

    private data class PlaybackCaptureWindow(
        val owner: ReportOwner,
        val expiresAtMillis: Long
    )

    private data class CachedMediaMetadata(
        val pageTitle: String?,
        val sizeBytes: Long?
    )

    private val playbackGate = Any()
    private var playbackCaptureWindow: PlaybackCaptureWindow? = null
    /** Frame-local inventories aggregated per navigation generation. */
    private val frameInventories = mutableMapOf<String, Int>()

    private val deepAttempted = mutableSetOf<Pair<ReportOwner, String>>()

    /** Sniffed URLs already probed (or in flight) for this navigation. */
    private val probedUrls = mutableSetOf<Pair<ReportOwner, String>>()

    /** Trusted extensionless observations currently awaiting MIME/magic proof. */
    private val trustedProbeUrls = mutableSetOf<Pair<ReportOwner, String>>()

    /** Probes currently in flight; the launch gate enforces the concurrency cap. */
    private val activeProbes = AtomicInteger(0)

    /** Master playlists already inspected for this navigation. */
    private val hlsInspected = mutableSetOf<Pair<ReportOwner, String>>()

    /** Response metadata survives passive-to-playback selection on feed pages. */
    private val knownMediaMetadata = linkedMapOf<String, CachedMediaMetadata>()

    /** Concurrent manifest reads; excess work waits instead of being dropped. */
    private val hlsInspectionSlots = Semaphore(MAX_CONCURRENT_HLS_INSPECTIONS)

    /** Manifest preflight dedup per navigation. */
    private val preflightInspected = mutableSetOf<Pair<ReportOwner, String>>()
    private val preflightSlots = Semaphore(MAX_CONCURRENT_PREFLIGHTS)

    private data class RecordingEnvelope(
        val event: MseRecordingEvent,
        val pageUrl: String,
        val title: String,
        val owner: ReportOwner
    )

    private data class RecordingAuthorization(val owner: ReportOwner, val armedAtMillis: Long)
    private data class ActiveRecording(val id: String, val envelope: RecordingEnvelope)

    private val recordingGate = Any()
    private var recordingAuthorization: RecordingAuthorization? = null
    private var activeRecording: ActiveRecording? = null
    private val recordingEvents = Channel<RecordingEnvelope>(RECORDING_EVENT_CAPACITY)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (envelope in recordingEvents) {
                runCatching { processRecordingEvent(envelope) }
                    .onFailure {
                        recordingId(envelope.event)?.let { id -> mseRecordingManager?.abort(id) }
                        markRecordingStopped(recordingId(envelope.event))
                    }
            }
        }
    }

    /** Resolves untrusted input, returns the safe URL to load, or null. */
    fun resolveInput(input: String, searchEngine: String = "duckduckgo"): String? =
        UrlValidator.resolve(input, searchEngine)

    fun openUrl(url: String) {
        if (!UrlValidator.isSafe(url)) return
        _state.update { current ->
            val next = current.withTabUrl(current.activeTab.id, url)
            if (current.activeTab.url == url) next else next.clearMedia()
        }
    }

    fun onPageStarted(tabId: String, url: String?) {
        cancelRecordingForTab(tabId)
        synchronized(playbackGate) { playbackCaptureWindow = null }
        val safeUrl = url?.takeIf(UrlValidator::isSafe)
        _state.update { current ->
            val next = if (safeUrl == null) current else current.withTabUrl(tabId, safeUrl)
            if (current.activeTab.id == tabId) next.clearMedia() else next
        }
    }

    /**
     * Applies the document title a WebView reported for [tabId].
     *
     * The WebView's committed URL frequently differs from the URL we requested
     * by a trailing slash, a fragment, or a redirect hop. Comparing them with
     * strict equality dropped those titles, which is why HLS candidates —
     * detected before the document title arrives — stayed stuck on a raw URL
     * label. Attribution is by tab, and [samePage] absorbs harmless URL drift.
     */
    fun setPageTitle(tabId: String, url: String, title: String) {
        val resolvedTitle = title.trim().ifBlank { UrlValidator.displayUrl(url) }
        _state.update { current ->
            val tab = current.tabs.firstOrNull { it.id == tabId } ?: return@update current
            if (!tab.url.isNullOrBlank() && !samePage(tab.url, url)) return@update current
            val candidate = current.mediaCandidate
            // A candidate belongs to this page when its pageUrl is unset (a
            // manifest sniffed before navigation committed) or equivalent.
            val candidateOnPage = candidate != null &&
                (candidate.pageUrl.isBlank() || samePage(candidate.pageUrl, url))
            val upgradedCandidate = if (
                current.activeTabId == tabId &&
                candidate != null &&
                candidateOnPage &&
                candidateTitleIsFallback(candidate.title, candidate.pageUrl.ifBlank { url }) &&
                !candidateTitleIsFallback(resolvedTitle, url)
            ) {
                candidate.copy(
                    title = resolvedTitle,
                    pageUrl = candidate.pageUrl.ifBlank { url }
                )
            } else {
                candidate
            }
            current.copy(
                tabs = current.tabs.map { t ->
                    if (t.id == tabId) t.copy(title = resolvedTitle) else t
                },
                mediaCandidate = upgradedCandidate
            )
        }
    }

    /**
     * Applies a media-specific title read from the live document
     * (`og:title`, `<video title>`, `h1`). It outranks the plain document
     * title because it usually names the video itself, but it never replaces
     * a title an extractor already supplied. HLS manifests carry no name, so
     * without this an HLS-only page shows the site title (or a raw URL).
     */
    fun setMediaTitle(tabId: String, pageUrl: String, title: String) {
        val resolvedTitle = title.trim()
        if (resolvedTitle.isEmpty()) return
        _state.update { current ->
            if (current.activeTabId != tabId) return@update current
            val tab = current.tabs.firstOrNull { it.id == tabId } ?: return@update current
            val candidate = current.mediaCandidate ?: return@update current
            if (candidate.pageUrl.isNotBlank() && !samePage(candidate.pageUrl, pageUrl)) {
                return@update current
            }
            if (candidateTitleIsFallback(resolvedTitle, pageUrl)) return@update current
            val documentTitle = tab.title.trim()
            val currentIsWeak = candidateTitleIsFallback(
                candidate.title,
                candidate.pageUrl.ifBlank { pageUrl }
            ) || (documentTitle.isNotEmpty() &&
                candidate.title.trim().equals(documentTitle, ignoreCase = true))
            if (!currentIsWeak) return@update current
            current.copy(mediaCandidate = candidate.copy(title = resolvedTitle))
        }
    }

    /**
     * WebView load progress for the active tab only. A retained background
     * WebView must never repaint the progress line of the tab on screen.
     */
    fun setLoadingProgress(tabId: String, progress: Int) {
        _state.update { current ->
            if (current.activeTabId != tabId) return@update current
            current.copy(loadingProgress = progress.coerceIn(0, 100))
        }
    }

    fun setPrivateSession(enabled: Boolean) {
        _state.update { current ->
            current.copy(isPrivateSession = enabled)
        }
    }

    /** Records a submitted query: trimmed, deduped, most-recent-first, capped. */
    fun addRecentSearch(query: String) {
        if (_state.value.isPrivateSession) return
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _state.update { current ->
            current.copy(
                recentSearches = (listOf(trimmed) +
                    current.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) })
                    .take(8)
            )
        }
    }

    fun clearRecentSearches() {
        _state.update { it.copy(recentSearches = emptyList()) }
    }

    /** Resets every in-memory trace after the shared owner clears WebView storage. */
    fun clearBrowsingDataState() {
        cancelRecordingForTab(_state.value.activeTab.id)
        val id = "tab-${nextTabId++}"
        synchronized(playbackGate) { playbackCaptureWindow = null }
        synchronized(frameInventories) { frameInventories.clear() }
        deepAttempted.clear()
        probedUrls.clear()
        trustedProbeUrls.clear()
        hlsInspected.clear()
        synchronized(knownMediaMetadata) { knownMediaMetadata.clear() }
        _state.value = BrowserUiState(
            tabs = listOf(BrowserTab(id, null, "")),
            activeTabId = id,
            history = emptyList(),
            recentSearches = emptyList()
        )
    }

    fun newTab(): String {
        cancelRecordingForTab(_state.value.activeTab.id)
        val id = "tab-${nextTabId++}"
        _state.update { current ->
            current.copy(
                tabs = current.tabs + BrowserTab(id, null, ""),
                activeTabId = id
            ).clearMedia()
        }
        return id
    }

    fun selectTab(id: String) {
        val current = _state.value
        if (id != current.activeTabId && current.tabs.any { it.id == id }) {
            cancelRecordingForTab(current.activeTabId)
        }
        _state.update { current ->
            if (id != current.activeTabId && current.tabs.any { it.id == id }) {
                current.copy(activeTabId = id).clearMedia()
            } else current
        }
    }

    fun closeTab(id: String) {
        cancelRecordingForTab(id)
        _state.update { current ->
            if (current.tabs.size == 1) {
                current.copy(tabs = listOf(BrowserTab("tab-1", null, "")), activeTabId = "tab-1")
                    .clearMedia()
            } else {
                val remaining = current.tabs.filterNot { it.id == id }
                val active = if (current.activeTabId == id) remaining.last().id else current.activeTabId
                val next = current.copy(tabs = remaining, activeTabId = active)
                if (id == current.activeTabId) next.clearMedia() else next
            }
        }
    }

    fun closeAllTabs() {
        cancelRecordingForTab(_state.value.activeTab.id)
        val id = "tab-${nextTabId++}"
        _state.update {
            it.copy(
                tabs = listOf(BrowserTab(id, null, "")),
                activeTabId = id
            ).clearMedia()
        }
    }

    /**
     * Sets or clears the candidate. A non-null [tabId] pins the write to that
     * tab, so a retained WebView from a background tab (or a duplicate tab on
     * the same URL) can never re-arm or clear the active tab's action.
     */
    fun setMediaCandidate(candidate: MediaCandidate?, tabId: String? = null) {
        _state.update { current ->
            if (tabId != null && current.activeTab.id != tabId) return@update current
            if (candidate == null) current.clearMedia() else current.copy(mediaCandidate = candidate)
        }
    }

    /** Applies page and response observations through the same candidate path as native requests. */
    fun reportDetectedUrls(observations: List<MediaObservation>, pageUrl: String, tabId: String? = null) {
        if (observations.any { it.activePlayback } &&
            _state.value.mediaSelectionMode == BrowserMediaSelectionMode.AWAITING_PLAYBACK
        ) {
            beginPlaybackCapture(
                BrowserMediaEvent.PlaybackStarted(
                    count = _state.value.mediaElementCount,
                    sourceUrl = observations.firstOrNull { it.activePlayback }?.url,
                    title = observations.firstOrNull { it.activePlayback }?.pageTitle
                ),
                pageUrl,
                tabId
            )
        }
        val owner = reportOwner(_state.value, tabId, pageUrl) ?: return
        rememberObservedMetadata(observations, pageUrl)
        if (!acceptsMediaReport(owner)) return
        for (observation in observations) {
            val sniffed = MediaSniffer.sniff(observation.url, observation.mimeType, observation.declaredType)
            if (sniffed != null) {
                addSniffedMedia(
                    sniffed,
                    pageUrl,
                    owner,
                    observation.mimeType != null || observation.declaredType != null,
                    observation.requestData,
                    observation.pageTitle,
                    observation.sizeBytes
                )
            } else if (observation.trusted) {
                launchTrustedProbe(observation, pageUrl, owner)
            }
        }
    }

    /**
     * Selects playback-first discovery on pages with multiple media elements.
     * Passive candidates are deliberately cleared once, then the next real
     * `playing` event opens a short capture window for its network requests.
     */
    fun reportBrowserMediaEvent(
        event: BrowserMediaEvent,
        pageUrl: String,
        tabId: String? = null
    ) {
        when (event) {
            is BrowserMediaEvent.Inventory ->
                reportMediaInventory(event.count, event.frameId, pageUrl, tabId)
            is BrowserMediaEvent.PlaybackStarted -> beginPlaybackCapture(event, pageUrl, tabId)
        }
    }

    private fun reportMediaInventory(count: Int, frameId: String, pageUrl: String, tabId: String?) {
        if (count <= 0) return
        val owner = reportOwner(_state.value, tabId, pageUrl) ?: return
        val prefix = "${owner.tabId}:${owner.generation}:"
        synchronized(frameInventories) {
            frameInventories.keys.removeAll { !it.startsWith(prefix) }
            frameInventories["$prefix$frameId"] = count.coerceAtMost(MAX_MEDIA_ELEMENTS_PER_FRAME)
        }
        val aggregateCount = synchronized(frameInventories) {
            frameInventories.filterKeys { it.startsWith(prefix) }.values.sum()
                .coerceAtMost(MAX_MEDIA_ELEMENTS_TOTAL)
        }
        var enteredPlaybackMode = false
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            val largestCount = maxOf(current.mediaElementCount, aggregateCount)
            if (largestCount < MULTI_PLAYER_THRESHOLD ||
                current.mediaSelectionMode != BrowserMediaSelectionMode.PASSIVE
            ) {
                return@update current.copy(mediaElementCount = largestCount)
            }
            enteredPlaybackMode = true
            current.copy(
                mediaCandidate = null,
                mediaGeneration = current.mediaGeneration + 1,
                expandedHlsUrls = emptySet(),
                mediaElementCount = largestCount,
                mediaSelectionMode = BrowserMediaSelectionMode.AWAITING_PLAYBACK
            )
        }
        if (enteredPlaybackMode) {
            synchronized(playbackGate) { playbackCaptureWindow = null }
        }
    }

    private fun beginPlaybackCapture(
        event: BrowserMediaEvent.PlaybackStarted,
        pageUrl: String,
        tabId: String?
    ) {
        val initial = _state.value
        val owner = reportOwner(initial, tabId, pageUrl) ?: return
        val multiPlayerPage = initial.mediaElementCount >= MULTI_PLAYER_THRESHOLD ||
            event.count >= MULTI_PLAYER_THRESHOLD ||
            initial.mediaSelectionMode != BrowserMediaSelectionMode.PASSIVE
        if (!multiPlayerPage) return

        var captureOwner: ReportOwner? = null
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            val generation = current.mediaGeneration + 1
            captureOwner = ReportOwner(current.activeTab.id, generation)
            val playbackTitle = event.title?.trim()
                ?.takeIf { it.isNotBlank() && !candidateTitleIsFallback(it, pageUrl) }
            val cachedTitle = event.sourceUrl?.let { sourceUrl ->
                synchronized(knownMediaMetadata) {
                    knownMediaMetadata[mediaMetadataKey(pageUrl, sourceUrl)]?.pageTitle
                }
            }
            val title = playbackTitle
                ?: cachedTitle
                ?: event.sourceUrl?.let { MediaNames.prettyName(it) }
                ?: current.activeTab.title.ifBlank { UrlValidator.displayUrl(pageUrl) }
            current.copy(
                mediaCandidate = MediaCandidate(
                    pageUrl = pageUrl,
                    title = title,
                    formats = emptyList(),
                    durationSec = event.durationSec,
                    thumbUrl = event.posterUrl
                ),
                mediaGeneration = generation,
                expandedHlsUrls = emptySet(),
                mediaElementCount = maxOf(current.mediaElementCount, event.count),
                mediaSelectionMode = BrowserMediaSelectionMode.CAPTURING_PLAYBACK
            )
        }
        captureOwner?.let { nextOwner ->
            synchronized(playbackGate) {
                playbackCaptureWindow = PlaybackCaptureWindow(
                    owner = nextOwner,
                    expiresAtMillis = System.currentTimeMillis() + PLAYBACK_CAPTURE_WINDOW_MS
                )
            }
            viewModelScope.launch {
                delay(PLAYBACK_CAPTURE_WINDOW_MS)
                val expired = synchronized(playbackGate) {
                    val window = playbackCaptureWindow
                    if (window?.owner == nextOwner) {
                        playbackCaptureWindow = null
                        true
                    } else false
                }
                if (expired) {
                    _state.update { current ->
                        if (ownsReport(current, nextOwner) &&
                            current.mediaSelectionMode == BrowserMediaSelectionMode.CAPTURING_PLAYBACK
                        ) current.copy(mediaSelectionMode = BrowserMediaSelectionMode.AWAITING_PLAYBACK)
                        else current
                    }
                }
            }
        }
    }

    fun reportMseEvent(event: MseRecordingEvent, pageUrl: String, tabId: String? = null) {
        val current = _state.value
        if (event is MseRecordingEvent.Detected) {
            val owner = reportOwner(current, tabId, pageUrl) ?: return
            _state.update { state ->
                if (ownsReport(state, owner)) state.copy(mseDetected = true) else state
            }
            return
        }

        // Control messages originate in an untrusted page. A recording can be
        // created only after the native Record button arms this exact tab and
        // navigation generation; once started, only that session id is accepted.
        val envelope = synchronized(recordingGate) {
            when (event) {
                is MseRecordingEvent.Started -> {
                    val owner = reportOwner(current, tabId, pageUrl) ?: return@synchronized null
                    val authorization = recordingAuthorization ?: return@synchronized null
                    val fresh = System.currentTimeMillis() - authorization.armedAtMillis <= RECORDING_ARM_WINDOW_MS
                    if (!fresh || authorization.owner != owner || activeRecording != null) {
                        recordingAuthorization = null
                        return@synchronized null
                    }
                    val title = current.activeTab.title.ifBlank { UrlValidator.displayUrl(pageUrl) }
                    RecordingEnvelope(event, pageUrl, title, owner).also {
                        recordingAuthorization = null
                        activeRecording = ActiveRecording(event.id, it)
                    }
                }
                is MseRecordingEvent.Chunk -> activeRecording
                    ?.takeIf { it.id == event.id && (tabId == null || it.envelope.owner.tabId == tabId) }
                    ?.envelope?.copy(event = event)
                is MseRecordingEvent.Finished -> activeRecording
                    ?.takeIf { it.id == event.id && (tabId == null || it.envelope.owner.tabId == tabId) }
                    ?.envelope?.copy(event = event)
                    ?.also { activeRecording = null }
                is MseRecordingEvent.Failed -> {
                    if (event.id == null) {
                        val authorization = recordingAuthorization ?: return@synchronized null
                        val owner = reportOwner(current, tabId, pageUrl) ?: return@synchronized null
                        if (authorization.owner != owner) return@synchronized null
                        recordingAuthorization = null
                        RecordingEnvelope(event, pageUrl, current.activeTab.title, owner)
                    } else {
                        activeRecording
                            ?.takeIf { it.id == event.id && (tabId == null || it.envelope.owner.tabId == tabId) }
                            ?.envelope?.copy(event = event)
                            ?.also { activeRecording = null }
                    }
                }
                is MseRecordingEvent.Detected -> null
            }
        } ?: return

        if (recordingEvents.trySend(envelope).isFailure) {
            val id = (event as? MseRecordingEvent.Chunk)?.id
                ?: (event as? MseRecordingEvent.Started)?.id
            if (id != null) viewModelScope.launch(Dispatchers.IO) { mseRecordingManager?.abort(id) }
            synchronized(recordingGate) {
                if (activeRecording?.id == id) activeRecording = null
            }
            _state.update { state -> state.copy(mseRecording = false) }
        }
    }

    /** Arms one short-lived recording start after an explicit native UI tap. */
    fun armMseRecording(tabId: String? = null): Boolean {
        if (mseRecordingManager == null) return false
        val current = _state.value
        val pageUrl = current.activeTab.url.orEmpty()
        val owner = reportOwner(current, tabId, pageUrl) ?: return false
        synchronized(recordingGate) {
            if (activeRecording != null) return false
            recordingAuthorization = RecordingAuthorization(owner, System.currentTimeMillis())
        }
        return true
    }

    private fun cancelRecordingForTab(tabId: String) {
        val abortId = synchronized(recordingGate) {
            if (recordingAuthorization?.owner?.tabId == tabId) recordingAuthorization = null
            activeRecording?.takeIf { it.envelope.owner.tabId == tabId }?.id?.also {
                activeRecording = null
            }
        }
        if (abortId != null) viewModelScope.launch(Dispatchers.IO) { mseRecordingManager?.abort(abortId) }
    }

    private suspend fun processRecordingEvent(envelope: RecordingEnvelope) {
        val manager = mseRecordingManager ?: return
        when (val event = envelope.event) {
            is MseRecordingEvent.Detected -> Unit
            is MseRecordingEvent.Started -> {
                manager.start(event.id, envelope.title, envelope.pageUrl, event.mimeType)
                _state.update { state ->
                    if (ownsReport(state, envelope.owner)) {
                        state.copy(mseDetected = true, mseRecording = true)
                    } else state
                }
            }
            is MseRecordingEvent.Chunk -> runCatching { manager.append(event.id, event.base64) }
                .onFailure {
                    manager.abort(event.id)
                    markRecordingStopped(event.id)
                }
            is MseRecordingEvent.Finished -> {
                manager.finish(event.id)
                _state.update { state ->
                    if (ownsReport(state, envelope.owner)) state.copy(mseRecording = false) else state
                }
            }
            is MseRecordingEvent.Failed -> {
                event.id?.let(manager::abort)
                _state.update { state ->
                    if (ownsReport(state, envelope.owner)) state.copy(mseRecording = false) else state
                }
            }
        }
    }

    private fun recordingId(event: MseRecordingEvent): String? = when (event) {
        is MseRecordingEvent.Started -> event.id
        is MseRecordingEvent.Chunk -> event.id
        is MseRecordingEvent.Finished -> event.id
        is MseRecordingEvent.Failed -> event.id
        is MseRecordingEvent.Detected -> null
    }

    private fun markRecordingStopped(id: String?) {
        synchronized(recordingGate) {
            if (id == null || activeRecording?.id == id) activeRecording = null
        }
        _state.update { it.copy(mseRecording = false) }
    }

    /**
     * Deep-extraction trigger (spec 8.2): async extraction for player-API
     * pages the direct path cannot see — NewPipe services plus the per-site
     * parser stack (Vimeo/Dailymotion/Reddit/X/Facebook/Instagram/TikTok/…).
     * Once per navigation; failures are silent; extractor formats win per dedupe key.
     */
    fun maybeDeepExtract(pageUrl: String, tabId: String? = null) {
        if (_state.value.mediaSelectionMode != BrowserMediaSelectionMode.PASSIVE) return
        val owner = reportOwner(_state.value, tabId, pageUrl) ?: return
        maybeDeepExtract(pageUrl, owner)
    }

    private fun maybeDeepExtract(pageUrl: String, owner: ReportOwner) {
        if (pageUrl.isBlank()) return
        val firstAttempt = synchronized(deepAttempted) {
            if (deepAttempted.size >= MAX_TRACKED_PROBE_URLS) deepAttempted.clear()
            deepAttempted.add(owner to pageUrl)
        }
        if (!firstAttempt) return
        val isPrivate = _state.value.isPrivateSession
        val nativeSupported = newPipeRuntime.supportedBy(pageUrl) ||
            siteParsers.parserFor(pageUrl) != null
        val mayUseFallback = !nativeSupported &&
            extractorRegistry.hasConditionalFallbacks &&
            !isSearchResultPage(pageUrl)
        if (!nativeSupported && !mayUseFallback) return
        viewModelScope.launch {
            if (!nativeSupported && !extractorRegistry.hasActiveFallback(pageUrl, privateSession = isPrivate)) {
                return@launch
            }
            runCatching {
                val pageTitle = _state.value.tabs
                    .firstOrNull { it.id == owner.tabId && it.url == pageUrl }?.title.orEmpty()
                extractorRegistry.extractAsync(
                    ExtractionContext(
                        pageUrl = pageUrl,
                        title = pageTitle,
                        privateSession = isPrivate
                    )
                )
            }.onFailure { t ->
                Log.w("NovaExtract", "deep extraction failed", t)
            }.getOrNull()?.let { deep ->
                Log.d("NovaExtract", "deep extraction done: ${deep.formats.size} formats")
                if (!deep.hasFormats) return@let
                _state.update { current ->
                    if (!ownsReport(current, owner)) return@update current
                    // The extractor's video title (NewPipe StreamInfo.name, e.g.
                    // "Me at the zoo") beats both the URL and the tab's page
                    // title (site suffixes, late load). Tab title is last resort.
                    val npeTitle = deep.formats
                        .firstOrNull { it.pageTitle.isNotBlank() }?.pageTitle.orEmpty()
                    val titled = when {
                        npeTitle.isNotBlank() -> deep.copy(title = npeTitle)
                        deep.title.isNotBlank() &&
                            deep.title != UrlValidator.displayUrl(pageUrl) -> deep
                        else -> {
                            val tabTitle = current.activeTab.title
                            if (tabTitle.isNotBlank() && tabTitle != UrlValidator.displayUrl(pageUrl)) {
                                deep.copy(title = tabTitle)
                            } else deep
                        }
                    }
                    val existing = current.mediaCandidate
                    val merged = if (existing != null && existing.pageUrl == pageUrl && existing.formats.isNotEmpty()) {
                        (titled.formats + existing.formats).distinctBy {
                            it.groupKey ?: MediaUrlClassifier.normalize(it.url)
                        }
                    } else titled.formats
                    current.copy(
                        mediaCandidate = titled.copy(
                            formats = merged.map(::withPendingManifestPreflight)
                        )
                    )
                }
                val current = _state.value
                if (ownsReport(current, owner)) {
                    current.mediaCandidate?.formats
                        .orEmpty()
                        .filter { isManifestFormat(it) && it.preflight?.state == ManifestPreflightState.PENDING }
                        .forEach { format ->
                            launchManifestPreflight(
                                format.url,
                                format.mimeType,
                                pageUrl,
                                owner,
                                format.requestData
                            )
                        }
                }
            }
        }
    }

    fun reportSniffedMedia(sniffed: MediaSniffer.Sniffed, pageUrl: String, tabId: String? = null) {
        val owner = reportOwner(_state.value, tabId, pageUrl) ?: return
        if (!acceptsMediaReport(owner)) return
        addSniffedMedia(sniffed, pageUrl, owner)
    }

    private fun addSniffedMedia(
        sniffed: MediaSniffer.Sniffed,
        pageUrl: String,
        owner: ReportOwner,
        hasResponseMime: Boolean = false,
        requestData: MediaRequestData? = null,
        pageTitle: String? = null,
        sizeBytes: Long? = null
    ) {
        if (!UrlValidator.isSafe(sniffed.url)) return
        val key = MediaUrlClassifier.normalize(sniffed.url)
        val cachedMetadata = synchronized(knownMediaMetadata) {
            knownMediaMetadata[mediaMetadataKey(pageUrl, sniffed.url)]
        }
        val resolvedPageTitle = pageTitle ?: cachedMetadata?.pageTitle
        val resolvedSizeBytes = sizeBytes ?: cachedMetadata?.sizeBytes
        val format = MediaFormat(
            id = "net-$key",
            label = sniffed.label,
            mimeType = sniffed.mimeType,
            quality = sniffed.quality,
            url = sniffed.url,
            contentLength = resolvedSizeBytes?.takeIf {
                it > 0L && !sniffed.isHls && !sniffed.isDash
            },
            preflight = if (sniffed.isHls || sniffed.isDash) PENDING_PREFLIGHT else null,
            requestData = requestData
        )
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            if (key in current.expandedHlsUrls) return@update current
            val originalCandidate = current.mediaCandidate ?: run {
                val pageFallback = current.activeTab.title.ifBlank {
                    UrlValidator.displayUrl(pageUrl)
                }
                // A direct file has no page metadata to name it: derive the
                // title from the URL's file name ("Big_Buck_Bunny… .mp4" →
                // "Big Buck Bunny…"). Manifests keep the page title because
                // "master" is not a video name.
                val fileName = if (!sniffed.isHls && !sniffed.isDash) {
                    MediaNames.prettyName(sniffed.url)
                } else {
                    null
                }
                val title = if (
                    fileName != null &&
                    (pageFallback.isBlank() || looksLikeUrlLabel(pageFallback) ||
                        candidateTitleIsFallback(pageFallback, pageUrl))
                ) {
                    fileName
                } else {
                    pageFallback
                }
                MediaCandidate(
                    pageUrl = pageUrl,
                    title = title,
                    formats = emptyList()
                )
            }
            val observedTitle = resolvedPageTitle
                ?.trim()
                ?.takeIf { !candidateTitleIsFallback(it, pageUrl) }
            val candidateHasWeakTitle = candidateTitleIsFallback(
                originalCandidate.title,
                pageUrl
            ) || originalCandidate.title.trim().equals(
                current.activeTab.title.trim(),
                ignoreCase = true
            )
            val candidate = if (
                observedTitle != null &&
                candidateHasWeakTitle
            ) {
                originalCandidate.copy(title = observedTitle)
            } else {
                originalCandidate
            }
            val previous = candidate.formats.firstOrNull { MediaUrlClassifier.normalize(it.url) == key }
            val formats = when {
                previous == null && candidate.formats.size < MAX_SNIFFED_FORMATS ->
                    candidate.formats + format
                previous != null && previous.id == format.id &&
                    ((hasResponseMime && previous.mimeType != format.mimeType) ||
                        (format.contentLength != null &&
                            previous.contentLength != format.contentLength)) ->
                    candidate.formats.map {
                        if (it == previous) format.copy(
                            url = previous.url,
                            contentLength = format.contentLength ?: previous.contentLength,
                            preflight = previous.preflight ?: format.preflight,
                            requestData = format.requestData ?: previous.requestData
                        )
                        else it
                    }
                // Same stream, stronger late metadata: retain one format row
                // but commit the title upgrade (common on SPAs where OG tags
                // appear after the manifest request already fired).
                candidate.title != originalCandidate.title -> candidate.formats
                else -> return@update current
            }
            current.copy(mediaCandidate = candidate.copy(formats = formats))
        }

        val current = _state.value
        if (!ownsReport(current, owner)) return
        maybeDeepExtract(pageUrl, owner)
        val landed = current.mediaCandidate?.formats?.firstOrNull { it.id == format.id } ?: return
        // A manifest's byte length describes the playlist, so only probe sizes for direct media.
        if (sniffed.isHls) {
            // Preflight the master before replacing it with variants. This
            // preserves master-level SESSION-KEY/alternate-audio blocks and
            // removes the old expansion/preflight race.
            launchManifestPreflight(landed.url, landed.mimeType, pageUrl, owner, landed.requestData) { result ->
                if (result.state == ManifestPreflightState.DOWNLOADABLE_VOD) {
                    expandHlsManifest(landed.url, pageUrl, owner, landed.requestData)
                }
            }
        } else if (sniffed.isDash) {
            launchManifestPreflight(landed.url, landed.mimeType, pageUrl, owner, landed.requestData)
        } else {
            launchProbe(landed.url, pageUrl.takeIf { it.isNotBlank() }, owner, landed.requestData)
        }
    }

    private fun rememberObservedMetadata(
        observations: List<MediaObservation>,
        pageUrl: String
    ) {
        val usable = observations.filter { observation ->
            UrlValidator.isSafe(observation.url) &&
                (observation.sizeBytes != null || !observation.pageTitle.isNullOrBlank())
        }
        if (usable.isEmpty()) return
        synchronized(knownMediaMetadata) {
            usable.forEach { observation ->
                val key = mediaMetadataKey(pageUrl, observation.url)
                val previous = knownMediaMetadata.remove(key)
                if (knownMediaMetadata.size >= MAX_CACHED_MEDIA_METADATA) {
                    knownMediaMetadata.keys.firstOrNull()?.let(knownMediaMetadata::remove)
                }
                knownMediaMetadata[key] = CachedMediaMetadata(
                    pageTitle = observation.pageTitle?.trim()
                        ?.takeIf { it.isNotBlank() } ?: previous?.pageTitle,
                    sizeBytes = observation.sizeBytes?.takeIf { it > 0L }
                        ?: previous?.sizeBytes
                )
            }
        }
    }

    private fun mediaMetadataKey(pageUrl: String, mediaUrl: String): String =
        pageUrl.trim() + '\n' + MediaUrlClassifier.normalize(mediaUrl)

    /**
     * Fetches one HLS master playlist and replaces its opaque row with the
     * variants the master declares. Failures are silent: the original row is
     * still downloadable (the engine selects the best variant itself), so the
     * user never loses the action because a CDN omitted CORS/headers.
     */
    private fun expandHlsManifest(
        url: String,
        pageUrl: String,
        owner: ReportOwner,
        requestData: MediaRequestData?
    ) {
        synchronized(hlsInspected) {
            if (hlsInspected.size >= MAX_TRACKED_HLS_URLS) hlsInspected.clear()
            if (!hlsInspected.add(owner to url)) return
        }
        viewModelScope.launch {
            hlsInspectionSlots.withPermit {
                if (!ownsReport(_state.value, owner)) return@withPermit
                val headers = pageContext.headersFor(url, pageUrl.takeIf { it.isNotBlank() })
                val inspection = hlsInspector.inspect(url, headers, requestData) ?: return@launch
                inspection.title?.let { title ->
                    setMediaTitle(owner.tabId, pageUrl, title)
                }
                if (!inspection.isMaster || inspection.variants.isEmpty()) return@launch
                applyHlsVariants(url, inspection.variants, owner, requestData)
            }
        }
    }

    private fun applyHlsVariants(
        manifestUrl: String,
        variants: List<HlsVariant>,
        owner: ReportOwner,
        requestData: MediaRequestData?
    ) {
        val newUrls = mutableListOf<MediaFormat>()
        val subresourceRequest = requestData?.copy(method = "GET", body = null)
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            val candidate = current.mediaCandidate ?: return@update current
            val original = candidate.formats.firstOrNull { it.url == manifestUrl } ?: return@update current
            val expanded = variants
                .sortedWith(
                    compareByDescending<HlsVariant> { it.height }
                        .thenByDescending { it.bandwidth }
                )
                .map { variant ->
                val height = variant.height
                val audioUrl = variant.audioUrl?.takeIf { UrlValidator.isSafe(it) }
                MediaFormat(
                    id = "hls-${MediaUrlClassifier.normalize(variant.url)}",
                    label = when {
                        height > 0 -> "${height}p · HLS"
                        variant.bandwidth > 0 -> "${variant.bandwidth / 1000} kbps · HLS"
                        else -> "HLS · Stream"
                    },
                    mimeType = "application/x-mpegURL",
                    quality = if (height > 0) "${height}p" else "Adaptive",
                    url = variant.url,
                    audioUrl = audioUrl,
                    preflight = PENDING_PREFLIGHT,
                    requestData = subresourceRequest
                )
            }
            newUrls += expanded
            val merged = (expanded + candidate.formats.filterNot { it.url == manifestUrl })
                .distinctBy { MediaUrlClassifier.normalize(it.url) }
                .take(MAX_SNIFFED_FORMATS)
            current.copy(
                mediaCandidate = candidate.copy(formats = merged),
                expandedHlsUrls = current.expandedHlsUrls + MediaUrlClassifier.normalize(manifestUrl)
            )
        }
        val pageUrl = _state.value.activeTab.url.orEmpty()
        newUrls.forEach { format ->
            launchManifestPreflight(
                format.url,
                format.mimeType,
                pageUrl,
                owner,
                format.requestData
            )
        }
    }

    private fun launchManifestPreflight(
        url: String,
        mimeType: String,
        pageUrl: String,
        owner: ReportOwner,
        requestData: MediaRequestData? = null,
        onResult: (ManifestPreflight) -> Unit = {}
    ) {
        synchronized(preflightInspected) {
            if (preflightInspected.size >= MAX_TRACKED_PROBE_URLS) preflightInspected.clear()
            if (!preflightInspected.add(owner to url)) return
        }
        viewModelScope.launch {
            preflightSlots.withPermit {
                if (!ownsReport(_state.value, owner)) return@withPermit
                val headers = pageContext.headersFor(url, pageUrl.takeIf { it.isNotBlank() })
                val result = manifestPreflight.inspect(url, mimeType, headers, requestData) ?: return@withPermit
                if (!ownsReport(_state.value, owner)) return@withPermit
                applyPreflightResult(url, result.preflight, owner)
                onResult(result.preflight)
            }
        }
    }

    private fun applyPreflightResult(url: String, preflight: ManifestPreflight, owner: ReportOwner) {
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            val candidate = current.mediaCandidate ?: return@update current
            val formats = candidate.formats.map { format ->
                if (format.url == url) format.copy(preflight = preflight) else format
            }
            current.copy(mediaCandidate = candidate.copy(formats = formats))
        }
    }

    /**
     * Fires one background probe for a sniffed [url]. Never blocks the UI
     * path: the probe suspends on Dispatchers.IO inside [CandidateProber] and
     * the result is folded back into the *current* candidate only if that
     * exact format URL is still there — if the user moved on or the candidate
     * was cleared, the late result is dropped silently.
     */
    private fun launchProbe(
        url: String,
        referer: String?,
        owner: ReportOwner,
        requestData: MediaRequestData? = null
    ) {
        synchronized(probedUrls) {
            if (activeProbes.get() >= MAX_CONCURRENT_PROBES) return
            if (probedUrls.size >= MAX_TRACKED_PROBE_URLS) probedUrls.clear()
            if (!probedUrls.add(owner to url)) return
            activeProbes.incrementAndGet()
        }
        viewModelScope.launch {
            try {
                applyProbeResult(url, candidateProber.probe(url, referer, requestData), owner)
            } finally {
                activeProbes.decrementAndGet()
            }
        }
    }

    /**
     * A DOM/player hook is strong evidence of intent but not of media bytes.
     * For opaque URLs, prove Content-Type or container magic before showing a
     * row. This closes the extensionless-source gap without admitting random
     * API endpoints from arbitrary pages.
     */
    private fun launchTrustedProbe(
        observation: MediaObservation,
        pageUrl: String,
        owner: ReportOwner
    ) {
        val key = MediaUrlClassifier.normalize(observation.url)
        synchronized(trustedProbeUrls) {
            if (trustedProbeUrls.size >= MAX_TRACKED_PROBE_URLS) trustedProbeUrls.clear()
            if (!trustedProbeUrls.add(owner to key)) return
        }
        viewModelScope.launch {
            when (
                val result = candidateProber.probeMedia(
                    observation.url,
                    pageUrl.takeIf { it.isNotBlank() },
                    observation.requestData
                )
            ) {
                is CandidateProber.MediaProbeResult.Verified -> {
                    val sniffed = MediaSniffer.sniff(
                        observation.url,
                        result.mimeType,
                        observation.declaredType
                    ) ?: return@launch
                    addSniffedMedia(
                        sniffed = sniffed,
                        pageUrl = pageUrl,
                        owner = owner,
                        hasResponseMime = true,
                        requestData = observation.requestData,
                        pageTitle = observation.pageTitle
                    )
                    if (result.totalBytes != null && !sniffed.isHls && !sniffed.isDash) {
                        applyProbeResult(
                            observation.url,
                            CandidateProber.ProbeResult.Verified(result.totalBytes),
                            owner
                        )
                    }
                }
                CandidateProber.MediaProbeResult.Junk,
                CandidateProber.MediaProbeResult.Unverified,
                is CandidateProber.MediaProbeResult.Rejected -> Unit
            }
        }
    }

    /**
     * Folds a finished probe into the current candidate:
     *  - [CandidateProber.ProbeResult.Verified] sets the format's
     *    `contentLength`, which the options sheet renders as the size — the
     *    probe makes that size real instead of absent.
     *  - [CandidateProber.ProbeResult.Junk] removes the format: the sheet
     *    only shows proven media.
     *  - [CandidateProber.ProbeResult.Unverified] leaves the candidate as
     *    is (size-less; the download engine learns the true length later).
     */
    private fun applyProbeResult(url: String, result: CandidateProber.ProbeResult, owner: ReportOwner) {
        _state.update { current ->
            if (!ownsReport(current, owner)) return@update current
            val candidate = current.mediaCandidate ?: return@update current
            val formats = when (result) {
                is CandidateProber.ProbeResult.Verified -> candidate.formats.map { format ->
                    if (format.url == url) format.copy(contentLength = result.totalBytes) else format
                }
                is CandidateProber.ProbeResult.Junk,
                is CandidateProber.ProbeResult.Rejected -> candidate.formats.filterNot { it.url == url }
                CandidateProber.ProbeResult.Unverified -> return@update current
            }
            current.copy(mediaCandidate = candidate.copy(formats = formats))
        }
    }

    /** Captures the active navigation for async work even when a tab reloads the same URL. */
    private fun reportOwner(current: BrowserUiState, tabId: String?, pageUrl: String): ReportOwner? {
        val active = current.activeTab
        if (tabId != null && active.id != tabId) return null
        if (!active.url.isNullOrBlank() && pageUrl.isNotBlank() && active.url != pageUrl) return null
        return ReportOwner(active.id, current.mediaGeneration)
    }

    private fun ownsReport(current: BrowserUiState, owner: ReportOwner): Boolean =
        current.activeTab.id == owner.tabId && current.mediaGeneration == owner.generation

    private fun acceptsMediaReport(owner: ReportOwner): Boolean = when (
        _state.value.mediaSelectionMode
    ) {
        BrowserMediaSelectionMode.PASSIVE -> true
        BrowserMediaSelectionMode.AWAITING_PLAYBACK -> false
        BrowserMediaSelectionMode.CAPTURING_PLAYBACK -> {
            val accepted = synchronized(playbackGate) {
                playbackCaptureWindow?.let { window ->
                    window.owner == owner && System.currentTimeMillis() <= window.expiresAtMillis
                } == true
            }
            if (!accepted) {
                synchronized(playbackGate) { playbackCaptureWindow = null }
                _state.update { current ->
                    if (ownsReport(current, owner) &&
                        current.mediaSelectionMode == BrowserMediaSelectionMode.CAPTURING_PLAYBACK
                    ) current.copy(mediaSelectionMode = BrowserMediaSelectionMode.AWAITING_PLAYBACK)
                    else current
                }
            }
            accepted
        }
    }

    private fun BrowserUiState.clearMedia(): BrowserUiState =
        copy(
            mediaCandidate = null,
            mediaGeneration = mediaGeneration + 1,
            expandedHlsUrls = emptySet(),
            mseDetected = false,
            mseRecording = false,
            mediaElementCount = 0,
            mediaSelectionMode = BrowserMediaSelectionMode.PASSIVE
        )

    private fun BrowserUiState.withTabUrl(tabId: String, url: String): BrowserUiState {
        if (tabs.none { it.id == tabId }) return this
        return copy(
            tabs = tabs.map { tab ->
                if (tab.id == tabId) tab.copy(url = url, title = UrlValidator.displayUrl(url)) else tab
            },
            history = if (isPrivateSession) {
                history
            } else {
                listOf(url) + history.filterNot { it == url }.take(49)
            }
        )
    }

    /** A sniffer can beat WebChromeClient to the document title. These are
     * transport/navigation fallbacks, not meaningful media names, so a later
     * page title may upgrade them. Extractor-provided names are preserved. */
    private fun candidateTitleIsFallback(title: String, pageUrl: String): Boolean {
        val clean = title.trim()
        if (clean.isEmpty()) return true
        return clean.equals(pageUrl, ignoreCase = true) ||
            clean.equals(UrlValidator.displayUrl(pageUrl), ignoreCase = true) ||
            clean.equals("Detected media", ignoreCase = true)
    }

    /**
     * True when a label is really an address ("soundhelix.com/x.mp3"), not a
     * human title. A www→apex redirect makes the tab title disagree with the
     * URL carried by a late media report, so an exact fallback comparison is
     * not enough to decide whether the file name should win.
     */
    private fun looksLikeUrlLabel(value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty()) return true
        if (clean.contains("://")) return true
        val hostish = clean.substringBefore('/').substringBefore('?')
        return hostish.contains('.') && !hostish.contains(' ')
    }

    /**
     * True when two URLs address the same document. WebView reports the
     * committed URL, which can differ from the requested one only by a
     * trailing slash, a fragment, or letter case in the scheme/host.
     */
    private fun samePage(a: String, b: String): Boolean {
        if (a == b) return true
        fun normalize(value: String): String = value
            .substringBefore('#')
            .trim()
            .trimEnd('/')
            .lowercase(Locale.US)
        return normalize(a) == normalize(b)
    }

    private fun isSearchResultPage(pageUrl: String): Boolean {
        val lower = pageUrl.lowercase(Locale.US)
        return ("://duckduckgo.com/?q=" in lower) ||
            ("://www.google." in lower && "/search" in lower) ||
            ("://www.bing.com/search" in lower)
    }

    private fun isManifestFormat(format: MediaFormat): Boolean =
        (MediaUrlClassifier.classify(format.url)
            ?: MediaUrlClassifier.classifyByMime(format.mimeType))?.isManifest == true

    private fun withPendingManifestPreflight(format: MediaFormat): MediaFormat =
        if (format.preflight == null && isManifestFormat(format)) {
            format.copy(preflight = PENDING_PREFLIGHT)
        } else {
            format
        }

    private companion object {
        val PENDING_PREFLIGHT = ManifestPreflight(
            ManifestPreflightState.PENDING,
            "Manifest inspection is in progress"
        )

        const val MAX_SNIFFED_FORMATS = 30

        /** Prove-before-show budget: at most this many probes in flight at once. */
        const val MAX_CONCURRENT_PROBES = 8

        /** Dedup-set memory cap; clearing it re-probes at most a few URLs. */
        const val MAX_TRACKED_PROBE_URLS = 64
        const val MAX_CACHED_MEDIA_METADATA = 500

        /** HLS expansion budget: two manifest reads in flight at most. */
        const val MAX_CONCURRENT_HLS_INSPECTIONS = 2

        /** Manifest preflight budget. */
        const val MAX_CONCURRENT_PREFLIGHTS = 2
        const val RECORDING_EVENT_CAPACITY = 64
        const val RECORDING_ARM_WINDOW_MS = 10_000L
        const val PLAYBACK_CAPTURE_WINDOW_MS = 20_000L
        const val MAX_MEDIA_ELEMENTS_PER_FRAME = 100
        const val MAX_MEDIA_ELEMENTS_TOTAL = 500
        const val MULTI_PLAYER_THRESHOLD = 2

        /** Dedup-set memory cap for master playlists. */
        const val MAX_TRACKED_HLS_URLS = 64
    }
}
