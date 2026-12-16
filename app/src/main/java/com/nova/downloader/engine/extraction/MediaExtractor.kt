package com.nova.downloader.engine.extraction

import com.nova.downloader.core.model.MediaFormat

/** One observation channel (DOM, network, download listener, yt-dlp, …). */
data class ExtractionContext(
    val pageUrl: String,
    val title: String = "",
    val html: String? = null,
    val observedUrls: List<String> = emptyList(),
    val privateSession: Boolean = false
)

/**
 * Extraction seam. Implementations are intentionally swappable: the direct
 * extractor ships in Phase 3, yt-dlp / HLS-DASH adapters plug in later without
 * changing the browser or UI.
 *
 * The synchronous [extract] contract is kept unchanged (all existing tests and
 * the cheap DOM/sniffer path depend on it). [extractAsync] is the documented
 * async superset: site extractors that need network work (NewPipeExtractor)
 * override ONLY [extractAsync] and return `emptyList()` from [extract] so no
 * legacy caller can ever block on them.
 */
interface MediaExtractor {
    val name: String
    fun extract(context: ExtractionContext): List<MediaFormat>

    /**
     * Async superset. The default preserves the old behavior for cheap,
     * synchronous extractors (Direct, DOM/Sniffer-derived): they simply run
     * their [extract] as-is. Expensive site extractors override this and must
     * do their blocking work on Dispatchers.IO — never on the main thread and
     * never inside WebView's request thread.
     */
    suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        extract(context)
}

/**
 * Optional marker for secondary/fallback extractors that inspect user settings
 * and session privacy state before passive browser deep-extraction runs.
 */
interface ConditionalFallbackExtractor : MediaExtractor {
    suspend fun isActive(pageUrl: String, privateSession: Boolean): Boolean
}
