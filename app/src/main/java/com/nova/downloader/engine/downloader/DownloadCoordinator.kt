package com.nova.downloader.engine.downloader

import android.content.Context
import android.os.Environment
import com.nova.downloader.core.common.DownloadStoragePaths
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.core.model.WaitReason
import com.nova.downloader.core.network.NetworkMonitor
import com.nova.downloader.engine.dash.DashDownloadWorker
import com.nova.downloader.engine.conversion.ConversionBitrates
import com.nova.downloader.engine.conversion.ConversionOptions
import com.nova.downloader.engine.conversion.MediaConversionException
import com.nova.downloader.engine.conversion.MediaConverter
import com.nova.downloader.engine.extraction.MediaLinkRefresher
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import com.nova.downloader.engine.hls.HlsDownloadWorker
import com.nova.downloader.engine.media.ContainerMetadataTagger
import okhttp3.OkHttpClient
import okhttp3.Request
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the persistent queue and drives at most [MAX_CONCURRENT] transfers.
 * survives process restart by reconciling interrupted tasks into QUEUED.
 */
@Singleton
class DownloadCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: DownloadRepository,
    private val worker: HttpDownloadWorker,
    private val hlsWorker: HlsDownloadWorker,
    private val dashWorker: DashDownloadWorker,
    private val mergedWorker: MergedDownloadWorker,
    private val settings: SettingsDataStore,
    private val network: NetworkMonitor,
    private val serviceLauncher: DownloadServiceLauncher,
    /** Expired-link recovery: re-resolves the task's saved source page. */
    private val refresher: MediaLinkRefresher,
    private val converter: MediaConverter,
    /** Moves finished staging files into the public Nova media folder. */
    private val publicMedia: PublicMediaPublisher,
    /** Embeds title, artist, encoder, and cover artwork into MP4/M4A outputs before publishing. */
    private val containerTagger: ContainerMetadataTagger = ContainerMetadataTagger.Noop,
    /** SSRF-safe HTTP client used to fetch subtitle tracks before hard-burning captions. */
    private val httpClient: OkHttpClient = OkHttpClient()
) : DownloadController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = mutableMapOf<String, Job>()
    /** Single admission point for queue slots; guards the running map. */
    private val stateMutex = Mutex()
    /** Cancellation ids whose owner is the Wi-Fi policy, not the user. */
    private val policyPauses = ConcurrentHashMap.newKeySet<String>()

    companion object {
        const val MAX_CONCURRENT = 2
    }

    /**
     * Called when the Downloads UI appears; re-queues work interrupted by a
     * kill — but ONLY work that is not running in this process. DownloadsScreen
     * calls this on every tab open, and a blind re-queue used to flip a live
     * transfer's row to QUEUED while its worker kept downloading: the list
     * hid the task from the Active bucket and the hero counted it as queued
     * (found live in the 2026-11-20 session — a 502 MB HLS transfer was
     * "Queued" in the DB while draining to completion).
     */
    override fun start() {
        scope.launch {
            val wifiOnly = settings.wifiOnly.first()
            if (!network.isDownloadAllowed(wifiOnly)) {
                val jobs = stateMutex.withLock {
                    running.toMap().also { active ->
                        policyPauses.addAll(active.keys)
                        running.clear()
                    }
                }
                jobs.values.forEach { it.cancelAndJoin() }
                if (wifiOnly) markWaiting(WaitReason.WIFI_REQUIRED)
                return@launch
            }
            val runningNow = stateMutex.withLock { running.keys.toSet() }
            repository.pending().forEach { task ->
                if (task.id !in runningNow && task.status != DownloadStatus.QUEUED) {
                    repository.upsert(task.copy(status = DownloadStatus.QUEUED, updatedAt = now()))
                }
            }
            schedule()
        }
    }

    override suspend fun enqueue(
        title: String,
        sourceUrl: String,
        format: String,
        quality: String,
        totalBytes: Long,
        fileName: String,
        mimeType: String,
        pageUrl: String?,
        audioUrl: String?,
        requestData: MediaRequestData?,
        outputProfile: OutputProfile,
        artist: String,
        thumbUrl: String?,
        audioBitrateKbps: Int?,
        burnSubtitleUrl: String?,
        album: String,
        releaseYear: String,
        trackNumber: Int?
    ): DownloadTask = enqueueInternal(
        title, sourceUrl, format, quality, totalBytes,
        fileName, mimeType, pageUrl, audioUrl, requestData, outputProfile,
        artist, thumbUrl, audioBitrateKbps, burnSubtitleUrl,
        album, releaseYear, trackNumber,
        reuseDuplicate = true
    )

    /**
     * The duplicate the queue would have reused. Completed and paused rows
     * count too — the point is telling the user "you already have this"
     * before a second copy is created.
     */
    override suspend fun findDuplicate(
        sourceUrl: String,
        outputProfile: OutputProfile
    ): DownloadTask? =
        repository.observeAll().first().firstOrNull { task ->
            (task.sourceUrl == sourceUrl || task.resolvedUrl == sourceUrl) &&
                task.outputProfile == outputProfile &&
                !task.vaulted &&
                (task.status != DownloadStatus.COMPLETED ||
                    task.destinationPath.isNotBlank() &&
                    (task.destinationPath.startsWith("content://") || File(task.destinationPath).isFile))
        }

    override suspend fun enqueueDuplicate(
        title: String,
        sourceUrl: String,
        format: String,
        quality: String,
        totalBytes: Long,
        fileName: String,
        mimeType: String,
        pageUrl: String?,
        audioUrl: String?,
        requestData: MediaRequestData?,
        outputProfile: OutputProfile,
        artist: String,
        thumbUrl: String?,
        audioBitrateKbps: Int?,
        burnSubtitleUrl: String?,
        album: String,
        releaseYear: String,
        trackNumber: Int?
    ): DownloadTask = enqueueInternal(
        title, sourceUrl, format, quality, totalBytes,
        fileName, mimeType, pageUrl, audioUrl, requestData, outputProfile,
        artist, thumbUrl, audioBitrateKbps, burnSubtitleUrl,
        album, releaseYear, trackNumber,
        reuseDuplicate = false
    )

    private suspend fun enqueueInternal(
        title: String,
        sourceUrl: String,
        format: String,
        quality: String,
        totalBytes: Long,
        fileName: String,
        mimeType: String,
        pageUrl: String?,
        audioUrl: String?,
        requestData: MediaRequestData?,
        outputProfile: OutputProfile,
        artist: String,
        thumbUrl: String?,
        audioBitrateKbps: Int?,
        burnSubtitleUrl: String?,
        album: String,
        releaseYear: String,
        trackNumber: Int?,
        reuseDuplicate: Boolean
    ): DownloadTask {
        val safeBurnSubUrl = burnSubtitleUrl?.takeIf { UrlValidator.isSafe(it) }
        val effectiveProfile = if (outputProfile == OutputProfile.ORIGINAL && safeBurnSubUrl != null) {
            OutputProfile.COMPATIBLE_MP4
        } else {
            outputProfile
        }
        require(effectiveProfile == OutputProfile.ORIGINAL || converter.isSupported(effectiveProfile)) {
            "This device cannot encode ${effectiveProfile.name}"
        }
        // Do not queue two transfers writing the same destination file. A
        // duplicate grab of a QUEUED item is the user's natural retry gesture,
        // so give the scheduler a chance before returning the existing task.
        // An explicit "Download again" passes reuseDuplicate = false.
        if (reuseDuplicate) {
            repository.pending().firstOrNull {
                it.sourceUrl == sourceUrl &&
                    it.outputProfile == effectiveProfile &&
                    it.burnSubtitleUrl == safeBurnSubUrl
            }?.let { existing ->
                schedule()
                return existing
            }
        }

        val adaptiveStreamKind = MediaUrlClassifier.adaptiveStreamKind(sourceUrl, mimeType)
        // HLS output is a concatenated MPEG-TS file; DASH single-file stays MP4.
        val sourceExtension = when (adaptiveStreamKind) {
            AdaptiveStreamKind.HLS -> "ts"
            AdaptiveStreamKind.DASH -> "mp4"
            null -> format.lowercase()
        }
        val extension = effectiveProfile.outputExtension ?: sourceExtension
        // Prefer the caller's explicit name, then the video title (real names
        // like "Me at the zoo"), and only then fall back to the URL segment.
        val rawName = fileName.ifBlank {
            title.ifBlank { sourceUrl.substringAfterLast('/').substringBefore('?') }
        }
        val baseName = UrlValidator.safeFileName(
            rawName.substringBeforeLast('.', rawName).ifBlank { rawName }
        )
        var safeName = "$baseName.$extension"
        val root = downloadRoot()
        // (Integrity fix) Two titles can sanitize to the same file name: the
        // second task would then fight over the same .part and final file.
        // Reserve a unique final name per task against the pending queue and
        // any file already on disk.
        val taken = repository.pending().mapNotNull { it.destinationPath }.toMutableSet()
        var suffix = 2
        while (File(root, safeName).absolutePath in taken || File(root, safeName).exists()) {
            safeName = "$baseName ($suffix).$extension"
            suffix++
        }
        val taskId = "dl-${System.currentTimeMillis()}-${(0..9999).random()}"
        val task = DownloadTask(
            id = taskId,
            title = title,
            sourceUrl = sourceUrl,
            resolvedUrl = sourceUrl,
            pageUrl = pageUrl,
            format = format,
            quality = quality,
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = DownloadStatus.QUEUED,
            fileName = safeName,
            mimeType = when (adaptiveStreamKind) {
                AdaptiveStreamKind.HLS -> "video/mp2t"
                AdaptiveStreamKind.DASH -> "video/mp4"
                null -> mimeType
            },
            // (Integrity fix) merged tiers need their paired audio at run time;
            // dropping it here silently downgrades the download to video-only.
            audioUrl = audioUrl,
            destinationPath = File(root, safeName).absolutePath,
            adaptiveStreamKind = adaptiveStreamKind,
            requestData = requestData,
            outputProfile = effectiveProfile,
            conversionSourcePath = if (effectiveProfile != OutputProfile.ORIGINAL) {
                File(root, ".$taskId.source.$sourceExtension").absolutePath
            } else null,
            artist = artist.trim(),
            thumbUrl = thumbUrl?.takeIf { UrlValidator.isSafe(it) },
            audioBitrateKbps = ConversionBitrates.normalizeRequested(audioBitrateKbps),
            burnSubtitleUrl = safeBurnSubUrl,
            album = album.trim(),
            releaseYear = releaseYear.trim(),
            trackNumber = trackNumber?.takeIf { it > 0 }
        )
        repository.upsert(task)
        schedule()
        return task
    }

    override fun pause(id: String) {
        scope.launch {
            if (repository.get(id) == null) return@launch
            val job = stateMutex.withLock { running.remove(id) }
            job?.cancelAndJoin()
            val latest = repository.get(id) ?: return@launch
            repository.upsert(latest.copy(status = DownloadStatus.PAUSED, updatedAt = now()))
            schedule()
        }
    }

    override fun resume(id: String) {
        scope.launch {
            val task = repository.get(id) ?: return@launch
            // Only a task the user actually sees as resumable may requeue; a
            // late backoff timer can no longer undo a pause or cancel.
            if (task.status != DownloadStatus.PAUSED &&
                task.status != DownloadStatus.RETRY_WAIT &&
                task.status != DownloadStatus.FAILED
            ) return@launch
            repository.upsert(task.copy(status = DownloadStatus.QUEUED, updatedAt = now()))
            schedule()
        }
    }

    override fun retry(id: String) {
        scope.launch {
            val task = repository.get(id) ?: return@launch
            if (task.status != DownloadStatus.FAILED && task.status != DownloadStatus.CANCELED) {
                return@launch
            }
            repository.upsert(
                task.copy(status = DownloadStatus.QUEUED, retryCount = 0, error = null,
                    errorCode = null, updatedAt = now())
            )
            schedule()
        }
    }

    /**
     * Expired-link recovery. Signed CDN URLs die while the task sits in the
     * queue; `retry` re-requests the same dead URL and fails again. This
     * re-resolves the task's saved source page for the same rendition and
     * swaps the URL in.
     *
     * The partial file survives only when the refreshed resource can still be
     * the same object: [ResumeValidator] re-proves identity/range at transfer
     * time anyway, but a refused resume after the swap would corrupt nothing
     * either way — it restarts. Bytes are therefore kept optimistically and the
     * caller is told whether they were.
     */
    override suspend fun refreshLink(id: String): RefreshOutcome = withContext(Dispatchers.IO) {
        val task = repository.get(id) ?: return@withContext RefreshOutcome.Missing
        val partialBytes = File("${task.destinationPath}.part").let {
            if (it.exists()) it.length() else task.downloadedBytes
        }
        when (val outcome = refresher.refresh(task, partialBytes)) {
            is MediaLinkRefresher.Outcome.Unavailable -> RefreshOutcome.Unavailable(outcome.reason)
            is MediaLinkRefresher.Outcome.Refreshed -> {
                val fresh = outcome.format
                repository.upsert(
                    task.copy(
                        sourceUrl = fresh.url,
                        resolvedUrl = fresh.url,
                        adaptiveStreamKind = MediaUrlClassifier.adaptiveStreamKind(task),
                        audioUrl = fresh.audioUrl ?: task.audioUrl,
                        requestData = fresh.requestData,
                        quality = fresh.quality.ifBlank { task.quality },
                        totalBytes = fresh.contentLength ?: 0L,
                        status = DownloadStatus.QUEUED,
                        retryCount = 0,
                        error = null,
                        errorCode = null,
                        // A changed identity means the stored ETag is not about
                        // this resource; dropping it forces a fresh verification
                        // instead of a blind append against the wrong object.
                        etag = if (fresh.url == task.resolvedUrl) task.etag else null,
                        lastModified = if (fresh.url == task.resolvedUrl) task.lastModified else null,
                        updatedAt = now()
                    )
                )
                schedule()
                if (partialBytes > 0L) RefreshOutcome.Resumed else RefreshOutcome.Restarted
            }
        }
    }

    override fun cancel(id: String) {
        scope.launch {
            val task = repository.get(id) ?: return@launch
            running.remove(id)?.cancel()
            // Remove every partial artifact: the sequential .part, the parallel
            // worker's per-range sidecars (<name>.pN.part) and the DASH
            // workers' per-track temps (<name>.video/.audio.part).
            File("${task.destinationPath}.part").delete()
            task.conversionSourcePath?.let { sourcePath ->
                File(sourcePath).delete()
                File("$sourcePath.part").delete()
                cleanupWorkerSidecars(File(sourcePath))
            }
            File(task.destinationPath).parentFile?.let { dir ->
                (0..7).forEach { index ->
                    File(dir, "${task.fileName}.p$index.part").delete()
                }
                File(dir, "${task.fileName}.video.part").delete()
                File(dir, "${task.fileName}.audio.part").delete()
                // Merged-tier temps and their .part siblings (same per-kind
                // cleanup pattern the DASH sidecars use).
                File(dir, "${task.fileName}.video.tmp").delete()
                File(dir, "${task.fileName}.audio.tmp").delete()
                File(dir, "${task.fileName}.video.tmp.part").delete()
                File(dir, "${task.fileName}.audio.tmp.part").delete()
                File(dir, ".${task.fileName}.conversion.part").delete()
            }
            repository.delete(id)
            schedule()
        }
    }

    override fun remove(id: String) {
        scope.launch {
            val task = repository.get(id) ?: return@launch
            if (task.status == DownloadStatus.COMPLETED) {
                repository.upsert(task.copy(visibleInDownloads = false, updatedAt = now()))
            } else {
                cancel(id)
            }
        }
    }

    override fun clearFinished() {
        scope.launch {
            repository.finished().forEach { task ->
                if (task.status == DownloadStatus.COMPLETED) {
                    repository.upsert(task.copy(visibleInDownloads = false, updatedAt = now()))
                } else {
                    repository.delete(task.id)
                }
            }
        }
    }

    private fun schedule() {
        scope.launch {
            val wifiOnly = settings.wifiOnly.first()
            val all = repository.pending()
            DownloadRecoveryJobService.syncSchedule(context, all.isNotEmpty(), wifiOnly)
            if (!network.isDownloadAllowed(wifiOnly)) {
                // The scheduler knows exactly why nothing is running; record it
                // so the row can say "Waiting for Wi-Fi" instead of a bare
                // "Waiting" that looks like a stall.
                if (wifiOnly) markWaiting(WaitReason.WIFI_REQUIRED)
                return@launch
            }
            val nowMs = now()
            // RETRY_WAIT admits only after its backoff window has elapsed;
            // the wall-clock deadline survives process restarts.
            val pending = all.filter { task ->
                task.status == DownloadStatus.QUEUED ||
                    (task.status == DownloadStatus.RETRY_WAIT &&
                        nowMs >= task.updatedAt + backoffMillis(task.retryCount))
            }
            // Backoff tasks inside their window are genuinely waiting, and the
            // row states that rather than reusing the queue's generic label.
            all.filter { task ->
                task.status == DownloadStatus.RETRY_WAIT &&
                    nowMs < task.updatedAt + backoffMillis(task.retryCount) &&
                    task.waitReason != WaitReason.RETRY_BACKOFF
            }.forEach { task ->
                repository.upsert(
                    task.copy(waitReason = WaitReason.RETRY_BACKOFF, updatedAt = task.updatedAt)
                )
            }
            stateMutex.withLock {
                val configured = settings.settings.first().concurrency.coerceIn(1, MAX_CONCURRENT)
                val slots = configured - running.size
                pending.take(slots.coerceAtLeast(0)).forEach { launchLocked(it) }
            }
        }
    }

    /**
     * Stamps [reason] on every queued task that is not already carrying it.
     * `updatedAt` is deliberately preserved: it is the retry backoff deadline.
     */
    private suspend fun markWaiting(reason: WaitReason) {
        repository.pending()
            .filter { it.status == DownloadStatus.QUEUED && it.waitReason != reason }
            .forEach { repository.upsert(it.copy(waitReason = reason)) }
    }

    /** Backoff window for a task that failed [attempts] times, in millis. */
    private fun backoffMillis(attempts: Int): Long = RetryBackoff.millisFor(attempts)

    private fun requeueIfRetrying(id: String) {
        scope.launch {
            val task = repository.get(id) ?: return@launch
            if (task.status != DownloadStatus.RETRY_WAIT) return@launch
            repository.upsert(task.copy(status = DownloadStatus.QUEUED, updatedAt = now()))
            schedule()
        }
    }

    /** Must be called while holding [stateMutex] (single admission point). */
    private fun launchLocked(task: DownloadTask) {
        if (running.containsKey(task.id)) return
        val job = scope.launch {
            val adaptiveStreamKind = MediaUrlClassifier.adaptiveStreamKind(task)
            var current = task.copy(
                status = DownloadStatus.CONNECTING,
                waitReason = null,
                adaptiveStreamKind = adaptiveStreamKind
            )
            // Background delivery is always on: the foreground service is started
            // for every transfer so Android continues the download after NOVA
            // leaves the foreground (within the OS foreground-service limits).
            serviceLauncher.start()
            repository.upsert(current.copy(updatedAt = now()))
            try {
                val root = downloadRoot()
                val destination = File(current.destinationPath)
                val needsConversion = current.outputProfile != OutputProfile.ORIGINAL ||
                    !current.burnSubtitleUrl.isNullOrBlank()
                // CONNECTING is honest only until the first bytes arrive: the
                // transfer's own progress callback proves data is flowing, so
                // the row (and the notification) move to DOWNLOADING then —
                // not when the job is admitted, which is what made a slow
                // handshake look identical to a healthy download.
                val progress: suspend (Long, Long) -> Unit = { bytes, total ->
                    repository.updateProgress(current.id, bytes)
                    if (current.status != DownloadStatus.DOWNLOADING) {
                        current = current.copy(
                            status = DownloadStatus.DOWNLOADING,
                            downloadedBytes = bytes,
                            totalBytes = total,
                            waitReason = null,
                            updatedAt = now()
                        )
                        repository.upsert(current)
                    } else if (total > 0L && total != current.totalBytes) {
                        // The denominator can change mid-transfer (merged
                        // tiers add the audio stream). Persist it or the row
                        // shows "2.9 MB of 2.8 MB" while the DB lags behind.
                        current = current.copy(downloadedBytes = bytes, totalBytes = total)
                        repository.upsert(current)
                    } else {
                        repository.updateProgress(current.id, bytes)
                        current = current.copy(downloadedBytes = bytes)
                    }
                }
                val meta: suspend (String?, String?, Long) -> Unit = { etag, lastModified, total ->
                    current = current.copy(etag = etag, lastModified = lastModified, totalBytes = total)
                    repository.upsert(current)
                }
                var sourceReady = current.postProcessState == PostProcessState.SOURCE_READY &&
                    current.conversionSourcePath?.let { File(it).isFile } == true

                if (!sourceReady) {
                    val transferDestination = if (needsConversion) {
                        File(requireNotNull(current.conversionSourcePath))
                    } else destination
                    // Hidden conversion sources use their own file name so
                    // worker sidecars and late HLS remux names remain isolated
                    // from the final public destination.
                    val transferTask = if (needsConversion) {
                        current.copy(
                            fileName = transferDestination.name,
                            destinationPath = transferDestination.absolutePath
                        )
                    } else current
                    // Route by stream kind. HLS handles both single-stream playlists and
                    // split-audio (#EXT-X-MEDIA:TYPE=AUDIO) pairs internally; DASH/HTTP
                    // merged tiers (video + paired audio URL) go to the merge worker.
                    val result = when {
                        adaptiveStreamKind == AdaptiveStreamKind.HLS ->
                            hlsWorker.download(transferTask, transferDestination, root, progress, meta)
                        transferTask.audioUrl != null ->
                            mergedWorker.download(transferTask, transferDestination, root, progress, meta)
                        adaptiveStreamKind == AdaptiveStreamKind.DASH ->
                            dashWorker.download(transferTask, transferDestination, root, progress, meta)
                        else ->
                            worker.download(transferTask, transferDestination, root, progress, meta)
                    }

                    if (!needsConversion) {
                        val tagged = tagCompletedFile(completedOriginal(current, result))
                        repository.upsert(publishCompleted(tagged))
                        return@launch
                    }

                    // Workers may change the hidden source name (HLS TS → MP4).
                    val source = result.fileName?.let { File(transferDestination.parentFile, it) }
                        ?: transferDestination
                    current = current.copy(
                        downloadedBytes = 0L,
                        totalBytes = source.length(),
                        etag = result.etag,
                        lastModified = result.lastModified,
                        status = DownloadStatus.DOWNLOADING,
                        error = null,
                        errorCode = null,
                        postProcessState = PostProcessState.SOURCE_READY,
                        conversionSourcePath = source.absolutePath,
                        updatedAt = now()
                    )
                    repository.upsert(current)
                    sourceReady = true
                }

                if (sourceReady) {
                    val source = File(requireNotNull(current.conversionSourcePath))
                    require(source.isFile && source.length() > 0L) {
                        "Saved conversion source is missing"
                    }
                    val profile = if (current.outputProfile == OutputProfile.ORIGINAL &&
                        !current.burnSubtitleUrl.isNullOrBlank()
                    ) {
                        OutputProfile.COMPATIBLE_MP4
                    } else {
                        current.outputProfile
                    }
                    val finalMime = requireNotNull(profile.outputMimeType)
                    val finalSize = if (destination.isFile && destination.length() > 0L) {
                        // Transformer publishes by atomic move. A visible target
                        // therefore proves conversion finished before a process
                        // death even if Room had not yet received COMPLETED.
                        destination.length()
                    } else {
                        val sourceBytes = source.length().coerceAtLeast(1L)
                        current = current.copy(
                            status = DownloadStatus.DOWNLOADING,
                            downloadedBytes = 0L,
                            totalBytes = sourceBytes,
                            updatedAt = now()
                        )
                        repository.upsert(current)
                        var tempSubFile: File? = null
                        var tempArtFile: File? = null
                        val output = coroutineScope {
                            val updates = Channel<Int>(Channel.CONFLATED)
                            val writer = launch {
                                for (percent in updates) {
                                    repository.updateProgress(
                                        current.id,
                                        sourceBytes * percent.coerceIn(0, 100) / 100L
                                    )
                                }
                            }
                            try {
                                tempSubFile = current.burnSubtitleUrl
                                    ?.takeIf { UrlValidator.isSafe(it) }
                                    ?.let { subUrl ->
                                        fetchSubtitleTempFile(subUrl, root, current.id)
                                            ?: throw MediaConversionException("Subtitle track could not be downloaded")
                                    }
                                if (profile == OutputProfile.AUDIO_MP3) {
                                    tempArtFile = containerTagger.resolveArtworkTempFile(
                                        thumbUrl = current.thumbUrl,
                                        fallbackVideoForArtwork = source,
                                        tempDir = root
                                    )
                                }
                                val options = ConversionOptions(
                                    audioBitrateKbps = current.audioBitrateKbps,
                                    subtitleFile = tempSubFile,
                                    title = current.title,
                                    artist = current.artist,
                                    album = current.album,
                                    releaseYear = current.releaseYear,
                                    trackNumber = current.trackNumber,
                                    coverArtFile = tempArtFile
                                )
                                converter.convert(source, destination, root, profile, options) {
                                    updates.trySend(it)
                                }
                            } finally {
                                updates.close()
                                writer.join()
                                tempSubFile?.delete()
                                tempArtFile?.delete()
                            }
                        }
                        output.sizeBytes
                    }
                    containerTagger.tagMediaFile(
                        target = destination,
                        title = current.title,
                        artist = current.artist,
                        thumbUrl = current.thumbUrl,
                        mimeType = finalMime,
                        fallbackVideoForArtwork = source.takeIf { profile == OutputProfile.AUDIO_M4A },
                        album = current.album,
                        releaseYear = current.releaseYear,
                        trackNumber = current.trackNumber
                    )
                    val taggedSize = destination.length().takeIf { it > 0L } ?: finalSize
                    val sourceLeft = source.takeUnless { it.delete() || !it.exists() }
                    current = current.copy(
                        fileName = destination.name,
                        destinationPath = destination.absolutePath,
                        format = profile.outputExtension!!.uppercase(Locale.ROOT),
                        mimeType = finalMime,
                        downloadedBytes = taggedSize,
                        totalBytes = taggedSize,
                        status = DownloadStatus.COMPLETED,
                        error = null,
                        errorCode = null,
                        postProcessState = PostProcessState.NONE,
                        conversionSourcePath = sourceLeft?.absolutePath,
                        updatedAt = now()
                    )
                    current = publishCompleted(current)
                    repository.upsert(current)
                }
            } catch (ce: CancellationException) {
                val policyPause = policyPauses.remove(current.id)
                repository.upsert(
                    current.copy(
                        status = if (policyPause) DownloadStatus.QUEUED else DownloadStatus.PAUSED,
                        waitReason = if (policyPause) WaitReason.WIFI_REQUIRED else null,
                        updatedAt = now()
                    )
                )
                throw ce
            } catch (e: Exception) {
                val attempts = current.retryCount + 1
                val delay = RetryBackoff.millisFor(attempts).takeIf {
                    attempts <= RetryBackoff.maxAttempts
                }
                if (delay != null) {
                    repository.upsert(
                        current.copy(
                            status = DownloadStatus.RETRY_WAIT,
                            retryCount = attempts,
                            error = e.message,
                            errorCode = "RETRY",
                            waitReason = WaitReason.RETRY_BACKOFF,
                            updatedAt = now()
                        )
                    )
                    scope.launch {
                        kotlinx.coroutines.delay(delay)
                        requeueIfRetrying(current.id)
                    }
                } else {
                    repository.upsert(
                        current.copy(
                            status = DownloadStatus.FAILED,
                            retryCount = attempts,
                            error = e.message,
                            errorCode = "ERROR",
                            waitReason = null,
                            updatedAt = now()
                        )
                    )
                }
            } finally {
                scope.launch { stateMutex.withLock { running.remove(current.id) } }
                schedule()
            }
        }
        running[task.id] = job
    }

    /** Adopts a worker's late HLS remux name/MIME and completes original output. */
    private fun completedOriginal(
        current: DownloadTask,
        result: HttpDownloadWorker.Result
    ): DownloadTask = current.copy(
        downloadedBytes = result.downloadedBytes,
        totalBytes = result.totalBytes,
        etag = result.etag,
        lastModified = result.lastModified,
        status = DownloadStatus.COMPLETED,
        error = null,
        errorCode = null,
        updatedAt = now()
    ).let { finished ->
        if (result.fileName != null && result.fileName != finished.fileName) {
            val dir = File(finished.destinationPath).parentFile
            finished.copy(
                fileName = result.fileName,
                destinationPath = File(dir, result.fileName).absolutePath,
                mimeType = result.mimeType ?: finished.mimeType
            )
        } else {
            finished
        }
    }

    private fun fetchSubtitleTempFile(url: String, root: File, taskId: String): File? {
        val ext = url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it in setOf("srt", "vtt", "ass", "ssa") } ?: "srt"
        val dest = File(root, ".$taskId.burn.$ext")
        return runCatching {
            val request = Request.Builder().url(url).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) return@use null
                dest.writeBytes(bytes)
                dest
            }
        }.getOrElse {
            dest.delete()
            null
        }
    }

    private suspend fun tagCompletedFile(
        task: DownloadTask,
        fallbackVideo: File? = null
    ): DownloadTask {
        if (task.vaulted ||
            task.destinationPath.isBlank() ||
            DownloadStoragePaths.isContentUri(task.destinationPath)
        ) {
            return task
        }
        val target = File(task.destinationPath)
        if (!target.isFile || target.length() <= 0L) return task
        val tagged = containerTagger.tagMediaFile(
            target = target,
            title = task.title,
            artist = task.artist,
            thumbUrl = task.thumbUrl,
            mimeType = task.mimeType,
            fallbackVideoForArtwork = fallbackVideo,
            album = task.album,
            releaseYear = task.releaseYear,
            trackNumber = task.trackNumber
        )
        if (!tagged) return task
        val newLength = target.length().takeIf { it > 0L } ?: return task
        return task.copy(
            totalBytes = newLength,
            downloadedBytes = newLength
        )
    }

    /**
     * Publishes a finished staging file into `Movies/Nova` (or `Music/Nova`)
     * and adopts the public path as the canonical destination. The staging
     * copy is deleted only after the public file is proven complete; when
     * publishing is unavailable the task stays completed in app storage
     * instead of failing a download that already succeeded.
     */
    private fun publishCompleted(task: DownloadTask): DownloadTask {
        val staged = File(task.destinationPath)
        if (!staged.isFile || staged.length() <= 0L) return task
        val published = publicMedia.publish(staged, task.title, task.mimeType) ?: return task
        if (published.path != staged.absolutePath) {
            runCatching { staged.delete() }
        }
        return task.copy(
            fileName = published.fileName,
            destinationPath = published.path
        )
    }

    private fun cleanupWorkerSidecars(file: File) {
        val dir = file.parentFile ?: return
        (0..7).forEach { index -> File(dir, "${file.name}.p$index.part").delete() }
        listOf(
            "${file.name}.video.part",
            "${file.name}.audio.part",
            "${file.name}.video.tmp",
            "${file.name}.audio.tmp",
            "${file.name}.video.tmp.part",
            "${file.name}.audio.tmp.part"
        ).forEach { name -> File(dir, name).delete() }
    }

    private fun downloadRoot(): File =
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.also { it.mkdirs() }
            ?: File(context.filesDir, "downloads").also { it.mkdirs() }

    private fun now() = System.currentTimeMillis()
}
