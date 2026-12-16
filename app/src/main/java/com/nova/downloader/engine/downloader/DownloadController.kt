package com.nova.downloader.engine.downloader

import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.OutputProfile

/** Commands the UI can issue to the engine, independent of its implementation. */
interface DownloadController {
    fun start()
    suspend fun enqueue(
        title: String,
        sourceUrl: String,
        format: String,
        quality: String,
        totalBytes: Long,
        fileName: String = "",
        mimeType: String = "video/mp4",
        pageUrl: String? = null,
        audioUrl: String? = null,   // NEW — Tier-2 merged formats
        requestData: MediaRequestData? = null,
        outputProfile: OutputProfile = OutputProfile.ORIGINAL,
        artist: String = "",
        thumbUrl: String? = null,
        audioBitrateKbps: Int? = null,
        burnSubtitleUrl: String? = null,
        album: String = "",
        releaseYear: String = "",
        trackNumber: Int? = null
    ): DownloadTask
    fun pause(id: String)
    fun resume(id: String)
    fun retry(id: String)

    /**
     * Finds a task that is already about [sourceUrl] — the duplicate check the
     * queue applies, exposed so the UI can offer "Resume existing" / "Open
     * existing" instead of silently enqueueing a second copy.
     *
     * Returns null when no row with the same media URL exists.
     */
    suspend fun findDuplicate(
        sourceUrl: String,
        outputProfile: OutputProfile = OutputProfile.ORIGINAL
    ): DownloadTask?

    /** Enqueues [sourceUrl] as a NEW task even when a duplicate exists. */
    suspend fun enqueueDuplicate(
        title: String,
        sourceUrl: String,
        format: String,
        quality: String,
        totalBytes: Long,
        fileName: String = "",
        mimeType: String = "video/mp4",
        pageUrl: String? = null,
        audioUrl: String? = null,
        requestData: MediaRequestData? = null,
        outputProfile: OutputProfile = OutputProfile.ORIGINAL,
        artist: String = "",
        thumbUrl: String? = null,
        audioBitrateKbps: Int? = null,
        burnSubtitleUrl: String? = null,
        album: String = "",
        releaseYear: String = "",
        trackNumber: Int? = null
    ): DownloadTask

    /**
     * Re-resolves an expired media link against the task's saved source page
     * and requeues with the replacement URL. Existing bytes are kept only when
     * the refresh yields the same rendition; the user is told which happened.
     */
    suspend fun refreshLink(id: String): RefreshOutcome

    fun cancel(id: String)
    fun remove(id: String)
    fun clearFinished()
}

/** Result of a link refresh, so the UI can be honest about what happened. */
sealed interface RefreshOutcome {
    /** A new URL was found; the task is queued again. Partial bytes were kept. */
    data object Resumed : RefreshOutcome

    /** A new URL was found, but the partial file had to be restarted. */
    data object Restarted : RefreshOutcome

    /** No usable replacement: the caller offers Retry (same link) or Remove. */
    data class Unavailable(val reason: String) : RefreshOutcome

    /** The task no longer exists. */
    data object Missing : RefreshOutcome
}
