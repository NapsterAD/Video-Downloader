package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Facebook — public video pages (`/watch`, `/videos`, `/reel`, `fb.watch`)
 * carry the playable URLs inside their bootstrap JSON under well-known keys:
 * `playable_url` / `playable_url_quality_hd` (older payloads) and
 * `browser_native_sd_url` / `browser_native_hd_url` (current payloads).
 *
 * Login-walled pages return [SiteParseResult.AuthRequired]; the in-app
 * browser session cookies ([SiteSession.cookieHeader]) are replayed so a
 * logged-in user parses public posts without leaving the grab flow.
 */
class FacebookParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "facebook"

    private val hdKeys = listOf(
        Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
        Regex(""""browser_native_hd_url"\s*:\s*"([^"]+)"""")
    )
    private val sdKeys = listOf(
        Regex(""""playable_url"\s*:\s*"([^"]+)""""),
        Regex(""""browser_native_sd_url"\s*:\s*"([^"]+)"""")
    )

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "facebook.com", "fb.watch", "fb.me")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val formats = mutableListOf<SiteFormat>()
        fun collect(patterns: List<Regex>, label: String, quality: String) {
            patterns.forEach { pattern ->
                pattern.find(body)?.groupValues?.get(1)?.let { fileUrl ->
                    if (SiteParseSupport.isSafeUrl(fileUrl)) {
                        formats += SiteFormat(
                            url = fileUrl,
                            mimeType = "video/mp4",
                            label = label,
                            quality = quality
                        )
                    }
                }
            }
        }
        collect(hdKeys, "HD · MP4", "HD")
        collect(sdKeys, "SD · MP4", "SD")

        if (formats.isEmpty()) {
            return if (SiteParseSupport.looksLikeLoginWall(response.finalUrl, body) ||
                response.statusCode == 401 || response.statusCode == 403
            ) {
                SiteParseResult.AuthRequired
            } else {
                SiteParseResult.Unsupported
            }
        }
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body, "| Facebook"),
            formats = formats.distinctBy { it.url },
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }
}
