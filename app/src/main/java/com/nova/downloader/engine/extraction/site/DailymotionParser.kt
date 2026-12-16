package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Dailymotion — public player metadata endpoint
 * (`/player/metadata/video/{id}`) returns every rendition: an `auto` HLS
 * entry plus fixed-height MP4s (240/380/480/720/1080). Clean-room parse of
 * that public contract.
 */
class DailymotionParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "dailymotion"

    /**
     * Every public shape that carries a video id:
     *  - canonical `dailymotion.com/video/{id}` and short `dai.ly/{id}`;
     *  - EMBED/PLAYER urls `dailymotion.com/embed/video/{id}` and
     *    `geo.dailymotion.com/player/{id}` — the forms other sites, and users
     *    copying an iframe, actually hand over.
     */
    private val idRegex = Regex(
        """(?:dailymotion\.com/(?:embed/|swf/)?video/|dailymotion\.com/player/|dai\.ly/)([A-Za-z0-9]+)"""
    )
    // ICU-safe: `[^\]]` instead of the JVM-only `[^]]` idiom.
    private val qualityEntry = Regex(
        """"(auto|\d{3,4})"\s*:\s*\[\s*\{[^\]]*?"url"\s*:\s*"([^"]+)"""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val titleRegex = Regex(""""title"\s*:\s*"([^"]+)"""")
    private val durationRegex = Regex(""""duration"\s*:\s*(\d+)""")
    private val posterRegex = Regex(""""poster_url"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "dailymotion.com", "dai.ly") &&
            idRegex.containsMatchIn(url)

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val videoId = idRegex.find(url)?.groupValues?.get(1) ?: return SiteParseResult.Unsupported
        val metadataUrl = "https://www.dailymotion.com/player/metadata/video/$videoId"
        val response = http.get(metadataUrl, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        val json = SiteParseSupport.unescape(response.body)
        if (json.isBlank()) return SiteParseResult.Unsupported

        val formats = mutableListOf<SiteFormat>()
        qualityEntry.findAll(json).forEach { match ->
            val key = match.groupValues[1]
            val fileUrl = match.groupValues[2]
            if (key == "auto") {
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "application/x-mpegURL",
                    label = "HLS · Stream",
                    quality = "Adaptive"
                )
            } else {
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = "${key}p · MP4",
                    quality = "${key}p"
                )
            }
        }
        if (formats.isEmpty()) return SiteParseResult.Unsupported

        val title = titleRegex.find(json)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)?.trim().orEmpty()
        val duration = durationRegex.find(json)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val poster = posterRegex.find(json)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)
        return SiteParseResult.Media(
            title = title.ifBlank { SiteParseSupport.bestTitle(response.body, "- Dailymotion") },
            formats = formats.distinctBy { it.url },
            durationSec = duration,
            thumbUrl = poster
        )
    }
}
