package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat

/**
 * Merges extractor results, validates them and deduplicates them before the UI
 * ever sees a download button.
 *
 * Two entry points:
 *  - [extract] is the legacy synchronous path (DOM/sniffer observations);
 *    its behavior is frozen — existing tests depend on its dedupe/sort.
 *  - [extractAsync] is the async superset (site extractors, NewPipe): it
 *    dedupes by `groupKey ?: normalize(url)`, applies the 3-tier ordering
 *    (merged → progressive → manifests → audio last) and lets NewPipe formats
 *    win over sniffed/direct ones that normalize to the same key.
 */
class ExtractorRegistry(
    private val extractors: List<MediaExtractor>,
    private val secondaryExtractors: List<MediaExtractor> = emptyList(),
    private val fallbackExtractors: List<MediaExtractor> = emptyList()
) {

    fun extract(context: ExtractionContext): MediaCandidate? {
        val formats = extractors
            .flatMap { extractor ->
                runCatching { extractor.extract(context) }.getOrDefault(emptyList())
            }
            .filter { UrlValidator.isSafe(it.url) }
            .distinctBy { MediaUrlClassifier.normalize(it.url) }
            .sortedWith(
                compareBy<MediaFormat> { MediaUrlClassifier.sortWeight(classOf(it)) }
                    .thenBy { it.url }
            )

        if (formats.isEmpty()) return null
        return MediaCandidate(
            pageUrl = context.pageUrl,
            title = context.title.ifBlank { pageTitle(context.pageUrl) },
            formats = formats,
            artist = formats.firstOrNull { it.artist.isNotBlank() }?.artist.orEmpty(),
            album = formats.firstOrNull { it.album.isNotBlank() }?.album.orEmpty(),
            releaseYear = formats.firstOrNull { it.releaseYear.isNotBlank() }?.releaseYear.orEmpty()
        )
    }

    val hasConditionalFallbacks: Boolean
        get() = secondaryExtractors.isNotEmpty() || fallbackExtractors.isNotEmpty()

    /** True when any secondary or third-stage fallback resolver is currently active for [pageUrl]. */
    suspend fun hasActiveFallback(pageUrl: String, privateSession: Boolean): Boolean {
        if (!UrlValidator.isSafe(pageUrl)) return false
        return (secondaryExtractors + fallbackExtractors).any { extractor ->
            (extractor as? ConditionalFallbackExtractor)?.isActive(pageUrl, privateSession) == true
        }
    }

    /**
     * Async waterfall:
     *  1. Stage 1 primary extractors (Direct, GenericHtml, NewPipe, SiteParsers, Spotify) in parallel.
     *  2. Stage 2 secondary extractors (`yt-dlp` in `full` flavor) run either when Stage 1 produces
     *     no formats, when a site-extracted result lacks 4K (`2160p`) or comes from a music host,
     *     or when a generic sniff is thin (unknown/sub-720p height, or no audio track).
     *  3. Stage 3 fallback extractors (self-hosted Cobalt) ONLY when Stage 1 + Stage 2 produce no formats.
     */
    suspend fun extractAsync(context: ExtractionContext): MediaCandidate? = coroutineScope {
        val stage1Results = runStageRaw(extractors, context)
        val stage1 = merge(context, stage1Results)
        if (stage1 != null && stage1.hasFormats) {
            val enrichWithSecondary = secondaryExtractors.isNotEmpty() &&
                shouldEnrichStage1(context.pageUrl, stage1.formats)
            if (!enrichWithSecondary) return@coroutineScope stage1

            val stage2Results = runStageRaw(secondaryExtractors, context)
            val enriched = merge(context, stage1Results + stage2Results)
            if (enriched != null && enriched.hasFormats) return@coroutineScope enriched
            return@coroutineScope stage1
        }

        val stage2Results = runStageRaw(secondaryExtractors, context)
        val stage2 = merge(context, stage2Results)
        if (stage2 != null && stage2.hasFormats) return@coroutineScope stage2

        val stage3Results = runStageRaw(fallbackExtractors, context)
        val stage3 = merge(context, stage3Results)
        if (stage3 != null && stage3.hasFormats) return@coroutineScope stage3

        null
    }

    private suspend fun runStageRaw(
        stage: List<MediaExtractor>,
        context: ExtractionContext
    ): List<List<MediaFormat>> = coroutineScope {
        if (stage.isEmpty()) return@coroutineScope emptyList()
        stage.map { extractor ->
            async(Dispatchers.IO) {
                runCatching { extractor.extractAsync(context) }.getOrDefault(emptyList())
            }
        }.map { it.await() }
    }

    private fun shouldEnrichStage1(pageUrl: String, stage1Formats: List<MediaFormat>): Boolean {
        val fromSiteExtractor = stage1Formats.any {
            it.groupKey != null || it.durationSec > 0L || !it.thumbUrl.isNullOrBlank() ||
                it.artist.isNotBlank() || it.id.startsWith("np-") || it.id.startsWith("sp-")
        }

        // Music hosts always enrich: yt-dlp often exposes higher-bitrate audio
        // even when Stage 1 returned audio-only formats with no video at all.
        if (MediaUrlClassifier.isMusicSite(pageUrl)) return true

        val videoFormats = stage1Formats
            .filterNot { it.mimeType.startsWith("audio/", ignoreCase = true) }
        if (videoFormats.isEmpty()) return false

        val maxVideoHeight = videoFormats.maxOfOrNull(::heightOf) ?: 0

        if (!fromSiteExtractor) {
            // A direct media URL is already the source; a second network lookup
            // only adds latency. For sniffed pages, enrich when the result is
            // clearly thin: unknown/sub-720p height or no audio track at all.
            if (isDirectMediaPage(pageUrl)) return false
            val hasAudio = stage1Formats.any {
                it.mimeType.startsWith("audio/", ignoreCase = true) || it.audioUrl != null
            }
            return maxVideoHeight == 0 || maxVideoHeight < 720 || !hasAudio
        }

        return maxVideoHeight < 2160
    }

    private fun isDirectMediaPage(pageUrl: String): Boolean {
        val kind = MediaUrlClassifier.classify(pageUrl) ?: return false
        return !kind.isManifest && (
            kind.mimeType.startsWith("video/", ignoreCase = true) ||
                kind.mimeType.startsWith("audio/", ignoreCase = true)
            )
    }

    /**
     * Async merge: same validation as [extract], but
     *  - dedupe key is `groupKey ?: normalize(url)` (one merged tier = one
     *    logical download even though two streams exist);
     *  - precedence: a NewPipe format wins over a sniffed/direct format that
     *    dedupes to the same key (it carries title/size/audioUrl/groupKey);
     *  - ordering is tier-based (merged height desc → progressive height desc →
     *    manifests → audio-only last).
     */
    private fun merge(context: ExtractionContext, extractorResults: List<List<MediaFormat>>): MediaCandidate? {
        val valid = extractorResults
            .flatten()
            .filter { UrlValidator.isSafe(it.url) }

        val byKey = LinkedHashMap<String, MediaFormat>()
        valid.forEach { format ->
            val key = canonicalMergeKey(format)
            val existing = byKey[key]
            when {
                existing == null -> byKey[key] = format
                // Tiered formats win over sniffed/direct duplicates; among equivalent tiers,
                // prefer formats that state contentLength or richer site metadata.
                format.audioUrl != null && existing.audioUrl == null -> byKey[key] = format
                format.groupKey != null && existing.groupKey == null -> byKey[key] = format
                bitrateOf(format) > bitrateOf(existing) -> byKey[key] = format
                bitrateOf(format) == bitrateOf(existing) &&
                    existing.contentLength == null && format.contentLength != null -> byKey[key] = format
                else -> Unit
            }
        }

        val formats = byKey.values.sortedWith(
            compareBy<MediaFormat> { NewPipeFormatMapper.tierWeight(it) }
                .thenByDescending { heightOf(it) }
                .thenBy { it.id }
        )

        if (formats.isEmpty()) return null

        // Only tiered (site-extracted) results carry page-level duration/poster;
        // direct/sniffed candidates keep the historical zero/None shape.
        val tiered = formats.any { it.groupKey != null || it.durationSec > 0L || it.thumbUrl != null }
        // Title precedence: the caller's page title, then the extractor's own
        // media title (NewPipe StreamInfo.name / parser video_title — the real
        // name like "Me at the zoo"), and only then a URL-derived fallback.
        // The grab flow has no tab title, so without the middle step the
        // sheet hero showed a raw URL as the title.
        val extractedTitle = formats.firstOrNull { it.pageTitle.isNotBlank() }?.pageTitle.orEmpty()
        val extractedArtist = formats.firstOrNull { it.artist.isNotBlank() }?.artist.orEmpty()
        val extractedAlbum = formats.firstOrNull { it.album.isNotBlank() }?.album.orEmpty()
        val extractedYear = formats.firstOrNull { it.releaseYear.isNotBlank() }?.releaseYear.orEmpty()
        val subtitles = formats.flatMap { it.subtitles }
            .distinctBy { it.languageTag.lowercase() to it.extension.lowercase() }
        return MediaCandidate(
            pageUrl = context.pageUrl,
            title = context.title.ifBlank { extractedTitle }.ifBlank { pageTitle(context.pageUrl) },
            formats = formats,
            durationSec = if (tiered) formats.firstOrNull { it.durationSec > 0L }?.durationSec ?: 0L else 0L,
            thumbUrl = if (tiered) formats.firstOrNull { !it.thumbUrl.isNullOrBlank() }?.thumbUrl else null,
            subtitles = subtitles,
            artist = extractedArtist,
            album = extractedAlbum,
            releaseYear = extractedYear
        )
    }

    private fun canonicalMergeKey(format: MediaFormat): String {
        val fromSiteExtractor = format.id.startsWith("np-") || format.id.startsWith("ytd-")
        if (fromSiteExtractor && format.mimeType.startsWith("audio/", ignoreCase = true)) {
            return "site-a-${format.mimeType.lowercase()}"
        }
        val isSiteVideo = !format.mimeType.startsWith("audio/", ignoreCase = true) &&
            fromSiteExtractor &&
            heightOf(format) > 0
        if (isSiteVideo) {
            return "site-v-${NewPipeFormatMapper.tierWeight(format)}-${heightOf(format)}-${format.mimeType.lowercase()}"
        }
        return format.groupKey ?: MediaUrlClassifier.normalize(format.url)
    }

    private fun bitrateOf(format: MediaFormat): Int =
        Regex("""(\d{2,4})\s*k(?:bps)?""", RegexOption.IGNORE_CASE)
            .find(format.label)
            ?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** Height in px parsed from the quality/label text ("1080p" → 1080). */
    private fun heightOf(format: MediaFormat): Int {
        val fromQuality = format.quality.filter { it.isDigit() }.toIntOrNull()
        if (fromQuality != null && format.quality.endsWith("p")) return fromQuality
        return Regex("""(\d{3,4})p""").find(format.label)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun classOf(format: MediaFormat) =
        MediaUrlClassifier.classify(format.url)
            ?: MediaUrlClassifier.classifyByMime(format.mimeType)
            ?: MediaKind(format.mimeType, format.label, format.quality, false)

    private fun pageTitle(pageUrl: String): String =
        MediaNames.prettyName(pageUrl)
            ?: UrlValidator.displayUrl(pageUrl).ifBlank { "Detected media" }

    companion object {
        /** Default registry used by the app and by ViewModel unit tests. */
        fun default(): ExtractorRegistry = ExtractorRegistry(
            listOf(DirectMediaExtractor(), GenericHtmlMediaExtractor())
        )
    }
}
