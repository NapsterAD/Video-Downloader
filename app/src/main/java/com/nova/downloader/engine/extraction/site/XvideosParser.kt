package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * xvideos — classic tube-site page contract: the player script exposes its
 * file URLs through `html5player.setVideoUrlHigh/Low/HLS(...)` and the title
 * through `setVideoTitle(...)`.
 *
 * Content-agnostic by design: this parser is plain HTML variable extraction
 * like every other; it does not evaluate page scripts or bypass any wall.
 */
class XvideosParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "xvideos"

    private val highUrl = Regex("""setVideoUrlHigh\s*\(\s*'([^']+)'""")
    private val lowUrl = Regex("""setVideoUrlLow\s*\(\s*'([^']+)'""")
    private val hlsUrl = Regex("""setVideoHLS\s*\(\s*'([^']+)'""")
    private val videoTitle = Regex("""setVideoTitle\s*\(\s*'([^']+)'""")
    // Canonical-path hint on xvideos' 200 "this URL is outdated" page.
    private val outdatedHint = Regex("""/video\.[a-z0-9]+/[A-Za-z0-9._-]+""", RegexOption.IGNORE_CASE)

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "xvideos.com") &&
            SiteParseSupport.pathOf(url).contains("/video")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        var response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode >= 400) return SiteParseResult.Unsupported
        var body = response.body

        // A wrong/renamed slug answers 200 with "Sorry, this URL is outdated"
        // and the canonical path in a comment — follow it once, so a shared
        // link with a stale slug still parses instead of falling to the browser.
        if (body.contains("url is outdated", ignoreCase = true)) {
            val canonical = outdatedHint.find(body)?.value
            if (canonical != null && !url.contains(canonical)) {
                response = http.get("https://www.xvideos.com$canonical", session)
                    ?: return SiteParseResult.Unsupported
                if (response.statusCode >= 400) return SiteParseResult.Unsupported
                body = response.body
            }
        }

        val formats = mutableListOf<SiteFormat>()
        highUrl.find(body)?.groupValues?.get(1)?.let {
            formats += SiteFormat(it, "video/mp4", "High · MP4", "High")
        }
        lowUrl.find(body)?.groupValues?.get(1)?.let {
            formats += SiteFormat(it, "video/mp4", "Low · MP4", "Low")
        }
        hlsUrl.find(body)?.groupValues?.get(1)?.let {
            formats += SiteFormat(it, "application/x-mpegURL", "HLS · Stream", "Adaptive")
        }
        if (formats.isEmpty()) return SiteParseResult.Unsupported

        val title = videoTitle.find(body)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)?.trim().orEmpty()
        return SiteParseResult.Media(
            title = title.ifBlank { SiteParseSupport.bestTitle(body, "- XVIDEOS.COM") },
            formats = formats.distinctBy { it.url },
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }
}
