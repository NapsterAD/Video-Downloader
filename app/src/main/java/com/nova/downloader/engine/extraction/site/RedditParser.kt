package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Reddit — public JSON listing (`/comments/{id}.json`).
 *
 * v.redd.it videos are DASH with a **separate audio track**; the listing
 * exposes `dash_url` (merged manifest — the engine's DASH worker downloads
 * video+audio and merges on device), `hls_url`, and a video-only
 * `fallback_url`. Offering the manifest first keeps the download honest
 * (audio included); the fallback is labelled as video-only.
 */
class RedditParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "reddit"

    private val commentsId = Regex("""reddit\.com/(?:r/[^/]+/)?comments/([a-z0-9]+)""", RegexOption.IGNORE_CASE)
    /**
     * App share links: `/r/{sub}/s/{token}` and the bare `/s/{token}`. They
     * carry no post id, so the parser follows the redirect first. Matching
     * them is what makes "share from Reddit to NOVA" work instead of falling
     * through to the browser.
     */
    private val shareLink = Regex("""reddit\.com/(?:r/[^/]+/)?s/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE)
    private val redditVideoBlock = Regex(""""(?:reddit_video|reddit_video_preview)"\s*:\s*\{(.*?)\}""", RegexOption.DOT_MATCHES_ALL)
    private val dashUrl = Regex(""""dash_url"\s*:\s*"([^"]+)"""")
    private val hlsUrl = Regex(""""hls_url"\s*:\s*"([^"]+)"""")
    private val fallbackUrl = Regex(""""fallback_url"\s*:\s*"([^"]+)"""")
    private val height = Regex(""""height"\s*:\s*(\d+)""")
    private val duration = Regex(""""duration"\s*:\s*(\d+)""")
    private val title = Regex(""""title"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "reddit.com") &&
            (commentsId.containsMatchIn(url) || shareLink.containsMatchIn(url))

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        // A share link has no post id of its own: fetch it once and let the
        // redirect land on the canonical /comments/{id} URL.
        val postId = commentsId.find(url)?.groupValues?.get(1)
            ?: if (shareLink.containsMatchIn(url)) {
                val landed = http.get(url, session)?.finalUrl.orEmpty()
                commentsId.find(landed)?.groupValues?.get(1)
            } else null
        if (postId.isNullOrBlank()) return SiteParseResult.Unsupported
        val jsonUrl = "https://www.reddit.com/comments/$postId.json?raw_json=1"
        val response = http.get(jsonUrl, session) ?: return SiteParseResult.Unsupported
        // Reddit rate-limits datacenter IPs with 403/429 — not a parser bug,
        // and the browser path still works, so stay quiet.
        if (response.statusCode != 200) return SiteParseResult.Unsupported

        val body = SiteParseSupport.unescape(response.body)
        val block = redditVideoBlock.find(body)?.groupValues?.get(1)
            ?: return SiteParseResult.Unsupported

        val formats = mutableListOf<SiteFormat>()
        dashUrl.find(block)?.groupValues?.get(1)?.let { manifest ->
            formats += SiteFormat(
                url = manifest,
                mimeType = "application/dash+xml",
                label = "DASH · video + audio",
                quality = "Adaptive",
                groupKey = "reddit-$postId"
            )
        }
        hlsUrl.find(block)?.groupValues?.get(1)?.let { manifest ->
            formats += SiteFormat(
                url = manifest,
                mimeType = "application/x-mpegURL",
                label = "HLS · video + audio",
                quality = "Adaptive",
                groupKey = "reddit-$postId"
            )
        }
        val videoHeight = height.find(block)?.groupValues?.get(1)?.toIntOrNull()
        fallbackUrl.find(block)?.groupValues?.get(1)?.let { mp4 ->
            formats += SiteFormat(
                url = mp4,
                mimeType = "video/mp4",
                label = if (videoHeight != null) "${videoHeight}p · video only" else "MP4 · video only",
                quality = videoHeight?.let { "${it}p" } ?: "Original"
            )
        }
        if (formats.isEmpty()) return SiteParseResult.Unsupported

        val seconds = duration.find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val postTitle = title.find(body)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)?.trim().orEmpty()
        return SiteParseResult.Media(
            title = postTitle,
            formats = formats,
            durationSec = seconds
        )
    }
}
