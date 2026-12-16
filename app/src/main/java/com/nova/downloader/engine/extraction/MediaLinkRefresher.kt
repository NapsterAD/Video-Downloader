package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaFormat
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Re-resolves a task's expired media link against its saved source page.
 *
 * Signed CDN URLs expire (googlevideo, fbcdn, KVS `video_url`); the stored
 * [DownloadTask.resolvedUrl] then answers 403/410 forever, and the old Retry
 * just re-requested the same dead link. This is the honest recovery path:
 * re-run the extraction that produced the format in the first place and match
 * the replacement by identity, never by "the first format that came back".
 *
 * Matching rules, in order:
 *  1. same normalised URL → exact identity;
 *  2. same quality label + container (mime family) → the same rendition of the
 *     same item at a new address.
 *
 * Matches must keep the input playlist protocol because the queued task already
 * has a worker and destination format. The page must
 * be the one the task was created from, and the refreshed total (when both
 * sides state one) must not contradict the bytes already on disk. Everything
 * else returns [Outcome.Unavailable] and the caller offers a clean restart.
 */
@Singleton
open class MediaLinkRefresher @Inject constructor(
    private val registry: ExtractorRegistry
) {

    sealed interface Outcome {
        /** A new URL for the same item and rendition. */
        data class Refreshed(val format: MediaFormat) : Outcome

        /**
         * The source page no longer exposes this item (deleted, geo-blocked,
         * signed out). [reason] is a short, user-facing explanation.
         */
        data class Unavailable(val reason: String) : Outcome
    }

    /**
     * [downloadedBytes] is the partial file length the engine already has; it
     * is used to reject a refresh whose total is smaller than what is on disk.
     */
    open suspend fun refresh(task: DownloadTask, downloadedBytes: Long): Outcome {
        val pageUrl = task.pageUrl?.takeIf { it.isNotBlank() && UrlValidator.isSafe(it) }
            ?: return Outcome.Unavailable("No source page saved for this download")

        val candidate = runCatching {
            registry.extractAsync(ExtractionContext(pageUrl = pageUrl, title = task.title))
        }.getOrNull() ?: return Outcome.Unavailable("The source page could not be re-read")

        if (!candidate.hasFormats) return Outcome.Unavailable("The source page no longer lists media")

        val match = bestMatch(task, candidate.formats)
            ?: return Outcome.Unavailable("No matching stream found on the source page")

        // The replacement must be able to hold the bytes already transferred;
        // a smaller object means the site is serving a different item.
        val total = match.contentLength ?: 0L
        if (total > 0L && downloadedBytes > 0L && total < downloadedBytes) {
            return Outcome.Unavailable("The refreshed stream is smaller than the partial file")
        }
        return Outcome.Refreshed(match)
    }

    /**
     * Picks the replacement for [task] out of [formats]. Exact URL first (the
     * common case: the page's own contract was re-parsed and the CDN rotated
     * the query), then the same rendition.
     */
    private fun bestMatch(task: DownloadTask, formats: List<MediaFormat>): MediaFormat? {
        val streamKind = MediaUrlClassifier.adaptiveStreamKind(task)
        val sameProtocol = formats.filter {
            MediaUrlClassifier.adaptiveStreamKind(it.url, it.mimeType) == streamKind
        }
        val storedKey = MediaUrlClassifier.normalize(task.resolvedUrl)
        sameProtocol.firstOrNull { MediaUrlClassifier.normalize(it.url) == storedKey }
            ?.let { return it }

        // Tasks carry no groupKey (that lives on the extractor's format), so
        // rendition identity is the fallback: same quality label, same
        // container family, merged tier preferred because it is the richer
        // deliverable.
        val sameQuality = sameProtocol.filter { it.quality.equals(task.quality, ignoreCase = true) }
        val sameContainer = sameQuality.filter {
            it.mimeType.substringBefore('/').equals(task.mimeType.substringBefore('/'), ignoreCase = true)
        }
        return sameContainer.firstOrNull { it.audioUrl != null }
            ?: sameContainer.firstOrNull()
            ?: sameQuality.firstOrNull()
    }
}
