package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Instagram — reels/posts/videos (`/reel/{code}`, `/p/{code}`, `/tv/{code}`).
 *
 * Public pages embed `"video_versions":[{width,height,url}…]` in their
 * bootstrap JSON. Most Instagram surfaces now require a session; the parser
 * replays the WebView cookies ([SiteSession.cookieHeader]) and reports
 * [SiteParseResult.AuthRequired] when the page insists on sign-in, so the
 * browser path (where the user can log in) owns that case.
 */
class InstagramParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "instagram"

    // ICU-safe: no bare `}`/`]` (Android rejects them; desktop JVM tolerates).
    private val videoVersions = Regex(""""video_versions"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
    private val versionObject = Regex("""[{][^{}]+[}]""")
    private val urlInObject = Regex(""""url"\s*:\s*"([^"]+)"""")
    private val heightInObject = Regex(""""height"\s*:\s*(\d+)""")
    private val durationRegex = Regex(""""video_duration"\s*:\s*([\d.]+)""")

    override fun matches(url: String): Boolean {
        if (!SiteParseSupport.matchesHost(url, "instagram.com")) return false
        val path = SiteParseSupport.pathOf(url)
        return postPath.containsMatchIn(path) || sharePath.containsMatchIn(path)
    }

    /**
     * Canonical post paths, plus the SHARE shapes the app itself emits
     * (`/share/reel/{code}/`, `/share/p/{code}/`). A share link redirects to
     * the canonical post when fetched, so the same parse applies; without this
     * the most common "share from Instagram to NOVA" URL matched nothing.
     */
    private val postPath = Regex("""^/(reel|reels|p|tv)/""")
    private val sharePath = Regex("""^/share/(reel|reels|p|tv)/""")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val formats = mutableListOf<SiteFormat>()
        videoVersions.find(body)?.groupValues?.get(1)?.let { block ->
            versionObject.findAll(block).forEach { entry ->
                val fileUrl = urlInObject.find(entry.value)?.groupValues?.get(1) ?: return@forEach
                val height = heightInObject.find(entry.value)?.groupValues?.get(1)?.toIntOrNull()
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = if (height != null) "${height}p · MP4" else "MP4 · Video",
                    quality = height?.let { "${it}p" } ?: "Original"
                )
            }
        }
        if (formats.isEmpty()) {
            return if (SiteParseSupport.looksLikeLoginWall(response.finalUrl, body)) {
                SiteParseResult.AuthRequired
            } else {
                SiteParseResult.Unsupported
            }
        }
        val duration = durationRegex.find(body)?.groupValues?.get(1)
            ?.toDoubleOrNull()?.toLong() ?: 0L
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body, "• Instagram"),
            formats = formats.distinctBy { it.url },
            durationSec = duration,
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }
}
