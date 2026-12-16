package com.nova.downloader.navigation

import android.content.Context
import android.content.Intent
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.common.DownloadFileManager
import com.nova.downloader.core.common.FileSharing
import com.nova.downloader.core.common.DownloadFormats
import com.nova.downloader.core.common.DownloadStoragePaths
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.common.BrowsingData
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.SubtitleTrack
import com.nova.downloader.engine.downloader.DownloadController
import com.nova.downloader.engine.downloader.DownloadRepository
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.media.ContainerMetadataTagger
import com.nova.downloader.engine.extraction.LinkGrabResolver
import com.nova.downloader.engine.extraction.MediaSizeEstimator
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import com.nova.downloader.engine.extraction.PlaylistEntrySnapshot
import com.nova.downloader.engine.extraction.PlaylistSnapshot
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import com.nova.downloader.feature.player.PreviewHeaderContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import okhttp3.OkHttpClient

/** Navigation-scoped hand-off state between Browser → options sheet and Library → player. */

/** Stream preview request: play a detected stream before committing to a download. */
data class PreviewStream(
    val url: String,
    val title: String,
    val referer: String?,
    val isAudio: Boolean
)

/**
 * Link-grab pipeline state: paste / share / clipboard → resolve → download.
 * The banner in NovaNavHost renders this; [NovaSharedViewModel.grabLink]
 * is the single entry point from every pre-WebView surface.
 */
sealed interface LinkGrabState {
    data object Idle : LinkGrabState

    /** Resolving in flight — the banner shows a spinner and the URL. */
    data class Resolving(val url: String) : LinkGrabState

    /** A direct transfer started — success feedback with a jump to the queue. */
    data class Started(val title: String, val totalBytes: Long) : LinkGrabState

    /**
     * The server definitively rejected this link (HTTP [code]), or the
     * resolve timed out before any answer ([code] == 0, offline). Honest
     * feedback instead of a queue row that is guaranteed to fail.
     */
    data class Failed(val code: Int) : LinkGrabState
}

@HiltViewModel
class NovaSharedViewModel @Inject constructor(
    private val downloadCoordinator: DownloadController,
    private val repository: DownloadRepository,
    private val files: DownloadFileManager,
    private val previewHeaders: PreviewHeaderContext,
    private val linkGrabResolver: LinkGrabResolver,
    /** Manifest-aware size estimation (HLS/DASH) for the options sheet. */
    private val sizeEstimator: MediaSizeEstimator = MediaSizeEstimator(OkHttpClient()),
    /** Authoritative manifest gate for browser and pasted-link candidates. */
    private val manifestPreflight: ManifestPreflightInspector = ManifestPreflightInspector(OkHttpClient()),
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE,
    private val converter: MediaConverter? = null,
    private val containerTagger: ContainerMetadataTagger = ContainerMetadataTagger.Noop
) : ViewModel() {

    /** Profiles this device can really encode; Original is always available. */
    fun supportedOutputProfiles(): Set<OutputProfile> = OutputProfile.entries
        .filterTo(linkedSetOf()) { profile ->
            profile == OutputProfile.ORIGINAL || converter?.isSupported(profile) != false
        }

    private val _candidate = MutableStateFlow<MediaCandidate?>(null)
    val candidate: StateFlow<MediaCandidate?> = _candidate.asStateFlow()

    private val _playlist = MutableStateFlow<PlaylistSnapshot?>(null)
    val playlist: StateFlow<PlaylistSnapshot?> = _playlist.asStateFlow()

    private val _nowPlaying = MutableStateFlow<LibraryItem?>(null)
    val nowPlaying: StateFlow<LibraryItem?> = _nowPlaying.asStateFlow()

    private val _linkGrab = MutableStateFlow<LinkGrabState>(LinkGrabState.Idle)
    val linkGrab: StateFlow<LinkGrabState> = _linkGrab.asStateFlow()

    /** Live preview of a detected stream (no local file; headers replayed by the player). */
    private val _previewStream = MutableStateFlow<PreviewStream?>(null)
    val previewStream: StateFlow<PreviewStream?> = _previewStream.asStateFlow()

    /**
     * Route requested by a notification tap (or the adb `nova_route` hook).
     * MainActivity forwards the Intent extra here; NovaNavHost navigates and
     * consumes it, so a notification tap lands on Downloads even when the app
     * is already running.
     */
    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute: StateFlow<String?> = _pendingRoute.asStateFlow()

    fun requestRoute(route: String?) {
        if (!route.isNullOrBlank()) _pendingRoute.value = route
    }

    fun consumePendingRoute() {
        _pendingRoute.value = null
    }

    private val preflightSlots = Semaphore(MAX_CONCURRENT_PREFLIGHTS)

    /**
     * A download the user is about to start that already exists in the queue
     * or library. The sheet reports it so the user chooses:
     *  - Resume existing (paused/failed partial work continues),
     *  - Open existing (a finished file plays),
     *  - Download again (an explicit second copy).
     */
    data class DuplicatePrompt(
        val existing: DownloadTask,
        val format: MediaFormat,
        val quality: String,
        /** Title to use if the user chooses "Download again". */
        val title: String = existing.title,
        /** Page context for the re-download (null for a bare link grab). */
        val pageUrl: String? = null,
        val outputProfile: OutputProfile = OutputProfile.ORIGINAL,
        val artist: String = existing.artist,
        val thumbUrl: String? = null,
        val audioBitrateKbps: Int? = null,
        val burnSubtitleUrl: String? = null,
        val album: String = existing.album,
        val releaseYear: String = existing.releaseYear,
        val trackNumber: Int? = existing.trackNumber
    )

    private val _duplicate = MutableStateFlow<DuplicatePrompt?>(null)
    val duplicate: StateFlow<DuplicatePrompt?> = _duplicate.asStateFlow()

    fun clearDuplicate() { _duplicate.value = null }

    /** URL requested by Home (search, shortcut or feed card) to open in the Browser tab. */
    private val _pendingBrowserUrl = MutableStateFlow<String?>(null)
    val pendingBrowserUrl: StateFlow<String?> = _pendingBrowserUrl.asStateFlow()

    /**
     * Live WebView instances keyed by tab id. Held at navigation scope so
     * switching tabs does not tear pages down and force a network reload
     * (a major source of jank on low-end devices).
     */
    val webViews: MutableMap<String, WebView> = mutableMapOf()

    private val _browsingDataVersion = MutableStateFlow(0)
    val browsingDataVersion: StateFlow<Int> = _browsingDataVersion.asStateFlow()

    /** Clears the retained real WebViews, then asks BrowserViewModel to reset its state. */
    suspend fun clearBrowsingData(context: Context): Boolean {
        val cleared = BrowsingData.clear(context, webViews.values.toList())
        if (cleared) {
            webViews.clear()
            _browsingDataVersion.value += 1
        }
        return cleared
    }


    override fun onCleared() {
        webViews.values.forEach { view ->
            runCatching {
                view.removeJavascriptInterface("NovaMediaBridge")
                view.destroy()
            }
        }
        webViews.clear()
        super.onCleared()
    }

    fun openInBrowser(url: String) {
        _pendingBrowserUrl.value = url
    }

    fun consumePendingBrowserUrl() {
        _pendingBrowserUrl.value = null
    }

    /**
     * "Give a link, get a download" — every pre-WebView entry point (Home
     * address bar, clipboard grab CTA, ACTION_SEND/VIEW share-in) funnels
     * here instead of loading a page. Direct media files start immediately;
     * supported page URLs surface the real formats in the options sheet;
     * everything else still falls back to the browser, where the sniffers
     * take over. The UI's feedback is [linkGrab]: a resolving banner while
     * the probe/extraction runs, then a "download started" banner or sheet.
     */
    fun grabLink(raw: String) {
        val url = UrlValidator.resolve(raw) ?: return
        if (_linkGrab.value is LinkGrabState.Resolving) return
        _linkGrab.value = LinkGrabState.Resolving(url)
        viewModelScope.launch {
            // Offline, NewPipe's blocking DNS/TLS retries can outlive any sane
            // banner: the spinner sat on "Grabbing link…" for minutes. Run the
            // resolver on IO and *await* it with a deadline — the await is
            // cancellable even when the underlying socket call is not.
            val resolverJob = async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { linkGrabResolver.resolve(url) }.getOrNull()
            }
            val resolved = try {
                withTimeoutOrNull(LINK_GRAB_TIMEOUT_MS) { resolverJob.await() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            } finally {
                if (!resolverJob.isCompleted) resolverJob.cancel()
            }
            val outcome = resolved
            if (outcome == null) {
                _linkGrab.value = LinkGrabState.Failed(code = 0)
                return@launch
            }
            when (outcome) {
                is LinkGrabResolver.Outcome.Direct -> {
                    val target = outcome.format
                    // A re-pasted / re-shared link is the most common duplicate
                    // of all — ask instead of silently creating "(2).mp4".
                    val existing = runCatching {
                        downloadCoordinator.findDuplicate(target.url)
                    }.getOrNull()
                    if (existing != null) {
                        _linkGrab.value = LinkGrabState.Idle
                        _duplicate.value = DuplicatePrompt(
                            existing = existing,
                            format = target,
                            quality = target.quality,
                            title = target.label
                        )
                        return@launch
                    }
                    // Direct files still go through the options sheet so the
                    // user can choose original/conversion/audio profiles.
                    _linkGrab.value = LinkGrabState.Idle
                    selectCandidate(
                        MediaCandidate(
                            pageUrl = url,
                            title = target.pageTitle.ifBlank { target.label },
                            formats = listOf(target)
                        )
                    )
                }
                is LinkGrabResolver.Outcome.Formats -> {
                    // Real page formats (NewPipe): the options sheet IS the
                    // feedback — selectCandidate drives the nav-level sheet.
                    _linkGrab.value = LinkGrabState.Idle
                    selectCandidate(outcome.candidate)
                }
                is LinkGrabResolver.Outcome.Playlist -> {
                    _linkGrab.value = LinkGrabState.Idle
                    _playlist.value = outcome.playlist
                }
                is LinkGrabResolver.Outcome.Unavailable -> {
                    // No task, no retry theatre — the link is dead.
                    _linkGrab.value = LinkGrabState.Failed(outcome.code)
                }
                LinkGrabResolver.Outcome.Browser -> {
                    _linkGrab.value = LinkGrabState.Idle
                    openInBrowser(url)
                }
            }
        }
    }

    fun clearGrab() {
        _linkGrab.value = LinkGrabState.Idle
    }

    fun selectCandidate(candidate: MediaCandidate) {
        val prepared = candidate.copy(
            formats = candidate.formats.map(::withPendingManifestPreflight)
        )
        _candidate.value = prepared
        probeMissingSizes(prepared)
        inspectPendingManifests(prepared)
    }

    /**
     * Fills the sheet's missing sizes before the user commits.
     *
     * A HEAD probe used to run here, which is wrong for manifests: it returned
     * the playlist's own size (250 B for an HLS master — the live pornhub
     * card bug). [MediaSizeEstimator] now understands the transfer shape:
     * HLS → variant bandwidth × playlist duration, DASH → MPD duration ×
     * bandwidth, direct files → Range 0-0. Estimates carry `isEstimate` so
     * the sheet renders "~". Failures stay silent: the row simply shows no
     * size and the engine learns the real length from the transfer itself.
     */
    private fun probeMissingSizes(candidate: MediaCandidate) {
        val pending = candidate.formats
            .filter { (it.contentLength ?: 0L) <= 0L }
            .take(MAX_SIZE_ESTIMATES)
        if (pending.isEmpty()) return
        viewModelScope.launch {
            pending.forEach { format ->
                val estimate = runCatching { sizeEstimator.estimate(format) }.getOrNull()
                    ?: return@forEach
                val current = _candidate.value ?: return@launch
                if (current.pageUrl != candidate.pageUrl) return@launch
                _candidate.value = current.copy(
                    formats = current.formats.map {
                        if (it.url == format.url && (it.contentLength ?: 0L) <= 0L) {
                            it.copy(
                                contentLength = estimate.bytes,
                                isEstimate = !estimate.exact
                            )
                        } else {
                            it
                        }
                    },
                    // A manifest estimate also reveals the media duration — the
                    // hero badge can show it when the parser didn't.
                    durationSec = if (current.durationSec <= 0L) estimate.durationSec
                    else current.durationSec
                )
            }
        }
    }

    private fun inspectPendingManifests(candidate: MediaCandidate) {
        candidate.formats
            .filter { isManifestFormat(it) && it.preflight?.state == ManifestPreflightState.PENDING }
            .forEach { format ->
                viewModelScope.launch {
                    preflightSlots.withPermit {
                        val current = _candidate.value
                        if (current?.pageUrl != candidate.pageUrl ||
                            current.formats.none { it.url == format.url }
                        ) return@withPermit
                        val headers = pageContext.headersFor(
                            format.url,
                            candidate.pageUrl.takeIf { it.isNotBlank() }
                        )
                        val result = manifestPreflight.inspect(
                            format.url,
                            format.mimeType,
                            headers,
                            format.requestData
                        )
                            ?: ManifestPreflightInspector.Result(
                                ManifestPreflight(
                                    ManifestPreflightState.MALFORMED,
                                    "Manifest type could not be inspected"
                                )
                            )
                        val latest = _candidate.value
                        if (latest?.pageUrl != candidate.pageUrl) return@withPermit
                        _candidate.value = latest.copy(
                            formats = latest.formats.map {
                                if (it.url == format.url) it.copy(preflight = result.preflight) else it
                            }
                        )
                    }
                }
            }
    }

    fun clearCandidate() {
        _candidate.value = null
    }

    fun clearPlaylist() {
        _playlist.value = null
    }

    fun startSubtitleDownload(subtitle: SubtitleTrack, media: MediaCandidate) {
        if (!UrlValidator.isSafe(subtitle.url)) return
        val lang = subtitle.displayLanguage.ifBlank { subtitle.languageTag }.ifBlank { "CC" }
        val baseTitle = media.title.ifBlank { "Subtitle" }
        val container = DownloadFormats.containerFor(subtitle.mimeType)
        val stem = UrlValidator.safeFileName("${baseTitle}_$lang")
        val ext = subtitle.extension.ifBlank { container.lowercase() }
        val fileName = "${stem.ifBlank { "subtitle" }}.$ext"
        viewModelScope.launch {
            downloadCoordinator.enqueue(
                title = "$baseTitle ($lang)",
                sourceUrl = subtitle.url,
                format = container,
                quality = subtitle.languageTag.ifBlank { lang },
                totalBytes = 0L,
                fileName = fileName,
                mimeType = subtitle.mimeType,
                pageUrl = media.pageUrl.takeIf { it.isNotBlank() },
                outputProfile = OutputProfile.ORIGINAL
            )
        }
    }

    fun startPlaylistDownload(
        entries: List<PlaylistEntrySnapshot>,
        outputProfile: OutputProfile = OutputProfile.ORIGINAL,
        audioBitrateKbps: Int? = null
    ) {
        _playlist.value = null
        val selectedEntries = entries.filter { UrlValidator.isSafe(it.url) }
        if (selectedEntries.isEmpty()) return
        val effectiveBitrate = audioBitrateKbps.takeIf { outputProfile.isAudioOnly }
        val gate = Semaphore(MAX_PLAYLIST_CONCURRENT_RESOLVES)
        viewModelScope.launch {
            selectedEntries.forEach { entry ->
                launch {
                    gate.withPermit {
                        when (val outcome = runCatching { linkGrabResolver.resolve(entry.url) }.getOrNull()) {
                            is LinkGrabResolver.Outcome.Formats -> {
                                val preferAudio = outputProfile.isAudioOnly ||
                                    MediaUrlClassifier.isMusicSite(entry.url) ||
                                    MediaUrlClassifier.isMusicSite(outcome.candidate.pageUrl)
                                val candidates = outcome.candidate.formats.filter {
                                    it.preflight?.isBlocked != true
                                }
                                val target = if (preferAudio) {
                                    candidates.filter { it.mimeType.startsWith("audio/", ignoreCase = true) }
                                        .maxByOrNull { it.contentLength ?: 0L }
                                        ?: candidates.firstOrNull()
                                } else {
                                    candidates.firstOrNull()
                                } ?: return@withPermit
                                val enrichedCandidate = outcome.candidate.copy(
                                    artist = outcome.candidate.artist.ifBlank { entry.uploader },
                                    thumbUrl = outcome.candidate.thumbUrl
                                        ?: entry.thumbUrl?.takeIf { UrlValidator.isSafe(it) },
                                    album = outcome.candidate.album.ifBlank { entry.album },
                                    releaseYear = outcome.candidate.releaseYear.ifBlank { entry.releaseYear }
                                )
                                val resolvedFormat = when (outputProfile) {
                                    OutputProfile.AUDIO_MP3 -> "MP3"
                                    OutputProfile.AUDIO_M4A -> "M4A"
                                    OutputProfile.AUDIO_OPUS -> "OPUS"
                                    OutputProfile.COMPATIBLE_MP4, OutputProfile.EFFICIENT_MP4 -> "MP4"
                                    OutputProfile.ORIGINAL -> DownloadFormats.containerFor(target.mimeType)
                                }
                                enqueueTarget(
                                    selected = enrichedCandidate,
                                    target = target.copy(
                                        trackNumber = target.trackNumber ?: entry.trackNumber
                                    ),
                                    realFormat = resolvedFormat,
                                    realQuality = target.quality.ifBlank { "Original" },
                                    outputProfile = outputProfile,
                                    audioBitrateKbps = effectiveBitrate
                                )
                            }
                            is LinkGrabResolver.Outcome.Direct -> {
                                val target = outcome.format
                                val resolvedFormat = when (outputProfile) {
                                    OutputProfile.AUDIO_MP3 -> "MP3"
                                    OutputProfile.AUDIO_M4A -> "M4A"
                                    OutputProfile.AUDIO_OPUS -> "OPUS"
                                    OutputProfile.COMPATIBLE_MP4, OutputProfile.EFFICIENT_MP4 -> "MP4"
                                    OutputProfile.ORIGINAL -> DownloadFormats.containerFor(target.mimeType)
                                }
                                downloadCoordinator.enqueue(
                                    title = entry.title.ifBlank { target.label },
                                    sourceUrl = target.url,
                                    format = resolvedFormat,
                                    quality = target.quality.ifBlank { "Original" },
                                    totalBytes = target.contentLength ?: 0L,
                                    mimeType = target.mimeType,
                                    pageUrl = entry.url,
                                    audioUrl = target.audioUrl?.takeIf { UrlValidator.isSafe(it) },
                                    requestData = target.requestData,
                                    outputProfile = outputProfile,
                                    artist = entry.uploader,
                                    thumbUrl = entry.thumbUrl?.takeIf { UrlValidator.isSafe(it) },
                                    audioBitrateKbps = effectiveBitrate,
                                    album = entry.album,
                                    releaseYear = entry.releaseYear,
                                    trackNumber = entry.trackNumber
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    fun selectItem(item: LibraryItem) {
        _nowPlaying.value = item
    }

    fun clearNowPlaying() {
        _nowPlaying.value = null
    }

    /**
     * Renames the item currently open in the player. Library/Downloads are
     * repository-backed, so the new title is persisted with a get → copy →
     * upsert cycle (the repository has no dedicated rename query). The
     * in-memory now-playing mirror is updated too, so the player title changes
     * immediately without waiting for a repository flow re-emission.
     */
    fun renameCurrent(newTitle: String) {
        val title = newTitle.trim()
        if (title.isEmpty()) return
        val item = _nowPlaying.value ?: return
        viewModelScope.launch {
            val task = repository.get(item.id) ?: return@launch
            // Rename the file too: a display title that disagrees with the
            // shared/exported file name is confusing and was reported as a
            // gap. A missing/locked file keeps its old path and only the
            // title changes.
            // Update ©nam inside unlocked public MP4/M4A containers before
            // renaming so MediaStore scans the updated tag in a single pass.
            val renamed = withContext(Dispatchers.IO) {
                if (!task.vaulted &&
                    task.destinationPath.isNotBlank() &&
                    !DownloadStoragePaths.isContentUri(task.destinationPath)
                ) {
                    containerTagger.updateTitle(
                        target = java.io.File(task.destinationPath),
                        title = title,
                        mimeType = task.mimeType
                    )
                }
                files.rename(task.destinationPath, title)
            }
            val finalPath = renamed?.path ?: task.destinationPath
            val updatedSize = if (!task.vaulted &&
                finalPath.isNotBlank() &&
                !DownloadStoragePaths.isContentUri(finalPath)
            ) {
                java.io.File(finalPath).takeIf { it.isFile }?.length()?.takeIf { it > 0L }
                    ?: task.totalBytes
            } else {
                task.totalBytes
            }
            repository.upsert(
                task.copy(
                    title = title,
                    fileName = renamed?.fileName ?: task.fileName,
                    destinationPath = finalPath,
                    totalBytes = updatedSize,
                    downloadedBytes = if (task.status == DownloadStatus.COMPLETED) updatedSize else task.downloadedBytes,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _nowPlaying.value = item.copy(
                title = title,
                fileName = renamed?.fileName ?: item.fileName,
                localPath = finalPath,
                sizeBytes = updatedSize
            )
        }
    }

    /** Requests an in-player preview of one detected stream (play before download). */
    fun preview(format: MediaFormat) {
        val selected = _candidate.value ?: return
        // The service player's NovaHttpDataSource reads this at request time,
        // replaying the same Referer the download engine would send.
        previewHeaders.referer = selected.pageUrl.takeIf { it.isNotBlank() }
        previewHeaders.sourceUrl = format.url
        previewHeaders.requestData = format.requestData
        _previewStream.value = PreviewStream(
            url = format.url,
            title = selected.title.ifBlank { format.label },
            referer = selected.pageUrl.takeIf { it.isNotBlank() },
            isAudio = format.mimeType.startsWith("audio/")
        )
    }

    fun clearPreview() {
        previewHeaders.referer = null
        previewHeaders.sourceUrl = null
        previewHeaders.requestData = null
        _previewStream.value = null
    }

    /**
     * Batch enqueue (the "queue everything this page exposed" flow): one task per
     * selected detected stream, each through the normal coordinator path — the
     * queue itself is the playlist state machine, and duplicate URLs are already
     * deduped by the coordinator.
     */
    fun startBatchDownload(formats: List<MediaFormat>) {
        val selected = _candidate.value ?: return
        val allowed = formats.filter(::canEnqueue)
        if (allowed.isEmpty()) return
        viewModelScope.launch {
            allowed.forEach { target ->
                downloadCoordinator.enqueue(
                    title = selected.title,
                    sourceUrl = target.url,
                    format = DownloadFormats.containerFor(target.mimeType),
                    quality = target.quality,
                    totalBytes = target.contentLength ?: 0L,
                    mimeType = target.mimeType,
                    pageUrl = selected.pageUrl.takeIf { it.isNotBlank() },
                    // Same mapping as the single path: a merged tier's paired
                    // audio must travel with its task or the batch silently
                    // degrades it to video-only.
                    audioUrl = target.audioUrl?.takeIf { UrlValidator.isSafe(it) },
                    requestData = target.requestData,
                    artist = selected.artist.ifBlank { target.artist },
                    thumbUrl = (target.thumbUrl ?: selected.thumbUrl)?.takeIf { UrlValidator.isSafe(it) },
                    album = selected.album.ifBlank { target.album },
                    releaseYear = selected.releaseYear.ifBlank { target.releaseYear },
                    trackNumber = target.trackNumber
                )
            }
        }
    }

    fun shareIntent(context: Context): Intent? = _nowPlaying.value?.let {
        FileSharing.shareIntent(context, it.localPath, it.mimeType)
    }

    fun deleteCurrent() {
        val item = _nowPlaying.value ?: return
        viewModelScope.launch {
            val task = repository.get(item.id) ?: return@launch
            val deleted = files.delete(task.destinationPath)
            if (deleted || !files.exists(task.destinationPath)) {
                repository.delete(item.id)
                _nowPlaying.value = null
            }
        }
    }

    fun startDownload(
        format: String,
        quality: String,
        media: MediaFormat? = null,
        outputProfile: OutputProfile = OutputProfile.ORIGINAL,
        audioBitrateKbps: Int? = null,
        burnSubtitle: SubtitleTrack? = null
    ) {
        val selected = _candidate.value ?: return
        val target = media ?: selected.formats.firstOrNull() ?: return
        if (!canEnqueue(target)) return
        // The stream is the truth. The sheet's old FORMAT/QUALITY chips could
        // disagree with the picked stream (an MP3 chip on an MP4 stream would
        // have saved mp4 bytes with a .mp3 name); derive both from the mime
        // and the format's own quality label instead.
        val realFormat = DownloadFormats.containerFor(target.mimeType)
        val realQuality = target.quality.ifBlank { quality.ifBlank { "Original" } }
        val safeBurnUrl = burnSubtitle?.url?.takeIf {
            !outputProfile.isAudioOnly && UrlValidator.isSafe(it)
        }
        val effectiveProfile = if (outputProfile == OutputProfile.ORIGINAL && safeBurnUrl != null) {
            OutputProfile.COMPATIBLE_MP4
        } else {
            outputProfile
        }
        viewModelScope.launch {
            // Already have this exact media? Ask instead of silently queueing
            // a second copy (or silently reusing a finished one).
            val existing = runCatching {
                downloadCoordinator.findDuplicate(target.url, effectiveProfile)
            }.getOrNull()
            if (existing != null) {
                _duplicate.value = DuplicatePrompt(
                    existing = existing,
                    format = target,
                    quality = realQuality,
                    title = selected.title.ifBlank { target.label },
                    pageUrl = selected.pageUrl.takeIf { it.isNotBlank() },
                    outputProfile = effectiveProfile,
                    artist = selected.artist.ifBlank { target.artist },
                    thumbUrl = (target.thumbUrl ?: selected.thumbUrl)?.takeIf { UrlValidator.isSafe(it) },
                    audioBitrateKbps = audioBitrateKbps,
                    burnSubtitleUrl = safeBurnUrl,
                    album = selected.album.ifBlank { target.album },
                    releaseYear = selected.releaseYear.ifBlank { target.releaseYear },
                    trackNumber = target.trackNumber
                )
                return@launch
            }
            enqueueTarget(
                selected = selected,
                target = target,
                realFormat = realFormat,
                realQuality = realQuality,
                outputProfile = effectiveProfile,
                audioBitrateKbps = audioBitrateKbps,
                burnSubtitleUrl = safeBurnUrl
            )
        }
    }

    /** The user chose "Open existing": play the finished file. */
    fun openDuplicate(existing: DownloadTask): Boolean {
        _duplicate.value = null
        val existsLocally = existing.destinationPath.isNotBlank() &&
            (existing.destinationPath.startsWith("content://") || java.io.File(existing.destinationPath).isFile)
        if (existing.vaulted || existing.status != DownloadStatus.COMPLETED || !existsLocally) {
            return false
        }
        selectItem(
            LibraryItem(
                id = existing.id,
                title = existing.title,
                fileName = existing.fileName,
                mimeType = existing.mimeType,
                sizeBytes = existing.totalBytes,
                localPath = existing.destinationPath,
                addedAt = existing.updatedAt,
                artist = existing.artist,
                album = existing.album,
                releaseYear = existing.releaseYear,
                thumbUrl = existing.thumbUrl
            )
        )
        _openExisting.value = true
        return true
    }

    /** One-shot signal that the duplicate prompt asked to open a finished file. */
    private val _openExisting = MutableStateFlow(false)
    val openExisting: StateFlow<Boolean> = _openExisting.asStateFlow()
    fun consumeOpenExisting() { _openExisting.value = false }

    /** The user chose "Resume existing": requeue the paused/failed row. */
    fun resumeDuplicate(existing: DownloadTask) {
        _duplicate.value = null
        when (existing.status) {
            // A paused or backoff-waiting row continues where it stopped and
            // keeps its retry history.
            DownloadStatus.PAUSED, DownloadStatus.RETRY_WAIT -> downloadCoordinator.resume(existing.id)
            // A failed row gets a fresh attempt ladder: its retries are spent,
            // and continuing without resetting them would fail immediately.
            DownloadStatus.FAILED, DownloadStatus.CANCELED -> downloadCoordinator.retry(existing.id)
            else -> Unit
        }
    }

    /** The user chose "Download again": an explicit second copy. */
    fun downloadAgain() {
        val prompt = _duplicate.value ?: return
        if (!canEnqueue(prompt.format)) return
        _duplicate.value = null
        val realFormat = DownloadFormats.containerFor(prompt.format.mimeType)
        viewModelScope.launch {
            downloadCoordinator.enqueueDuplicate(
                title = prompt.title,
                sourceUrl = prompt.format.url,
                format = realFormat,
                quality = prompt.quality,
                totalBytes = prompt.format.contentLength ?: 0L,
                mimeType = prompt.format.mimeType,
                pageUrl = prompt.pageUrl,
                audioUrl = prompt.format.audioUrl?.takeIf { UrlValidator.isSafe(it) },
                requestData = prompt.format.requestData,
                outputProfile = prompt.outputProfile,
                artist = prompt.artist.ifBlank { prompt.format.artist },
                thumbUrl = (prompt.thumbUrl ?: prompt.format.thumbUrl)?.takeIf { UrlValidator.isSafe(it) },
                audioBitrateKbps = prompt.audioBitrateKbps,
                burnSubtitleUrl = prompt.burnSubtitleUrl,
                album = prompt.album.ifBlank { prompt.format.album },
                releaseYear = prompt.releaseYear.ifBlank { prompt.format.releaseYear },
                trackNumber = prompt.trackNumber ?: prompt.format.trackNumber
            )
        }
    }

    private suspend fun enqueueTarget(
        selected: MediaCandidate,
        target: MediaFormat,
        realFormat: String,
        realQuality: String,
        outputProfile: OutputProfile,
        audioBitrateKbps: Int? = null,
        burnSubtitleUrl: String? = null
    ) {
        downloadCoordinator.enqueue(
            title = selected.title,
            sourceUrl = target.url,
            format = realFormat,
            quality = realQuality,
            totalBytes = target.contentLength ?: 0L,
            mimeType = target.mimeType,
            // Replay the page context on engine requests so referer/cookie
            // checks by CDNs pass (login walls, signed CDNs).
            pageUrl = selected.pageUrl.takeIf { it.isNotBlank() },
            // Tier-2 merged formats: the paired audio stream travels with
            // the task so the coordinator routes it to MergedDownloadWorker.
            audioUrl = target.audioUrl?.takeIf { UrlValidator.isSafe(it) },
            requestData = target.requestData,
            outputProfile = outputProfile,
            artist = selected.artist.ifBlank { target.artist },
            thumbUrl = (target.thumbUrl ?: selected.thumbUrl)?.takeIf { UrlValidator.isSafe(it) },
            audioBitrateKbps = audioBitrateKbps,
            burnSubtitleUrl = burnSubtitleUrl,
            album = selected.album.ifBlank { target.album },
            releaseYear = selected.releaseYear.ifBlank { target.releaseYear },
            trackNumber = target.trackNumber
        )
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

    /** Adaptive formats are fail-closed until inspection explicitly proves VOD. */
    private fun canEnqueue(format: MediaFormat): Boolean =
        if (isManifestFormat(format)) {
            format.preflight?.state == ManifestPreflightState.DOWNLOADABLE_VOD
        } else {
            format.preflight?.isBlocked != true
        }
}

/** Per-sheet cap on concurrent size estimates (bounded network work). */
private const val MAX_SIZE_ESTIMATES = 8
private const val MAX_PLAYLIST_CONCURRENT_RESOLVES = 3
/** Offline extractors retry past a minute; fail the banner at 20s. */
private const val LINK_GRAB_TIMEOUT_MS = 20_000L
private const val MAX_CONCURRENT_PREFLIGHTS = 2
private val PENDING_PREFLIGHT = ManifestPreflight(
    ManifestPreflightState.PENDING,
    "Manifest inspection is in progress"
)
