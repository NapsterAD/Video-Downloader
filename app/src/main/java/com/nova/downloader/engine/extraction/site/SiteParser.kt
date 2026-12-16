package com.nova.downloader.engine.extraction.site

/**
 * Site-parser framework: one independent, NOVA-native extractor per site
 * family. Deliberately separate from [com.nova.downloader.engine.extraction.MediaExtractor]
 * so parsers stay small, testable with fixtures, and individually fusable
 * through [SiteParserRegistry]'s circuit breaker.
 *
 * These are clean-room implementations of each site's *public page contract*
 * (the JSON/HTML shapes their web players ship), not ports of any third-party
 * app's code. When a site changes its payload the parser degrades to
 * [SiteParseResult.Unsupported] and the generic sniffing layers remain in
 * charge — extraction rot is expected and contained.
 */

/** Session context a parser may replay: the WebView's cookies for the page host. */
data class SiteSession(
    val cookieHeader: String?,
    val userAgent: String,
    val referer: String? = null
)

/** One downloadable representation a parser found on the page. */
data class SiteFormat(
    val url: String,
    val mimeType: String,
    val label: String,
    val quality: String,
    val contentLength: Long? = null,
    /** Paired audio stream for merged tiers (download worker merges on device). */
    val audioUrl: String? = null,
    /** One logical download = several streams sharing this key. */
    val groupKey: String? = null
)

sealed interface SiteParseResult {
    /** Page parsed: title and at least one format. */
    data class Media(
        val title: String,
        val formats: List<SiteFormat>,
        val durationSec: Long = 0L,
        val thumbUrl: String? = null,
        val artist: String = "",
        val album: String = "",
        val releaseYear: String = "",
        val trackNumber: Int? = null
    ) : SiteParseResult

    /** Page reachable but no playable payload found (JS-gated, layout changed). */
    data object Unsupported : SiteParseResult

    /** Login / age / geo wall: no formats, and the user may fix it in the browser. */
    data object AuthRequired : SiteParseResult
}

/** One site family's parser. */
interface SiteParser {
    /** Stable id used for health/circuit-breaker state and logging. */
    val id: String

    /** Cheap, side-effect-free URL ownership check (host + path shape). */
    fun matches(url: String): Boolean

    /** Network work happens here; callers run it on Dispatchers.IO under a timeout. */
    suspend fun parse(url: String, session: SiteSession): SiteParseResult
}

/** HTTP seam so parser tests can feed fixtures without the network. */
interface SiteFetcher {
    suspend fun get(
        url: String,
        session: SiteSession,
        maxBytes: Int = DEFAULT_MAX_BYTES
    ): SiteFetchResult?

    companion object {
        /** Pages are big; every parser only needs the head of the payload. */
        const val DEFAULT_MAX_BYTES: Int = 3 * 1024 * 1024
    }
}

data class SiteFetchResult(
    val body: String,
    /** Final URL after redirects (short links resolve here). */
    val finalUrl: String,
    val statusCode: Int
)
