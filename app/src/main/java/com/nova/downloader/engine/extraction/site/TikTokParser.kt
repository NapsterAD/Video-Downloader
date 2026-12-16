package com.nova.downloader.engine.extraction.site

import java.net.URLEncoder
import javax.inject.Inject

/**
 * TikTok — public video pages and short links (`vm.tiktok.com/…` resolve via
 * redirects in [SiteFetcher]).
 *
 * Two-step parse, both public contracts:
 *  1. `oembed` gives the authoritative title and thumbnail without auth;
 *  2. the page payload carries `playAddr` / `downloadAddr` inside its
 *     rehydration JSON when the server chooses to expose them.
 * When TikTok withholds the play URL (signature-gated requests), the result
 * is [SiteParseResult.Unsupported] and the browser sniffing path takes over —
 * honest degradation instead of a broken download.
 */
class TikTokParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "tiktok"

    private val playAddr = Regex(""""playAddr"\s*:\s*"([^"]+)"""")
    private val downloadAddr = Regex(""""downloadAddr"\s*:\s*"([^"]+)"""")
    private val urlListUrls = Regex(""""(?:PlayAddr|playAddr|play_addr|DownloadAddr|downloadAddr)"\s*:\s*\{[^{}]*"(?:UrlList|url_list)"\s*:\s*\[([^\]]+)\]""", RegexOption.DOT_MATCHES_ALL)
    private val quotedUrl = Regex(""""(https?://[^"]+)"""")
    private val jsonDesc = Regex(""""desc"\s*:\s*"([^"]+)"""")
    private val oembedTitle = Regex(""""title"\s*:\s*"([^"]+)"""")
    private val oembedThumb = Regex(""""thumbnail_url"\s*:\s*"([^"]+)"""")
    private val oembedAuthor = Regex(""""author_name"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "tiktok.com")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val pageResponse = http.get(url, session) ?: return SiteParseResult.Unsupported
        val canonical = pageResponse.finalUrl.ifBlank { url }
        val body = SiteParseSupport.unescape(pageResponse.body)

        val formats = mutableListOf<SiteFormat>()
        playAddr.findAll(body).forEach { match ->
            val fileUrl = match.groupValues[1]
            if (SiteParseSupport.isSafeUrl(fileUrl)) {
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = "Play · MP4",
                    quality = "Original"
                )
            }
        }
        urlListUrls.findAll(body).forEach { blockMatch ->
            quotedUrl.findAll(blockMatch.groupValues[1]).forEach { urlMatch ->
                val fileUrl = urlMatch.groupValues[1]
                if (SiteParseSupport.isSafeUrl(fileUrl)) {
                    formats += SiteFormat(
                        url = fileUrl,
                        mimeType = "video/mp4",
                        label = "HD · MP4",
                        quality = "Original"
                    )
                }
            }
        }
        downloadAddr.findAll(body).forEach { match ->
            val fileUrl = match.groupValues[1]
            if (SiteParseSupport.isSafeUrl(fileUrl)) {
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = "Download · MP4",
                    quality = "Original"
                )
            }
        }
        if (formats.isEmpty()) {
            return if (SiteParseSupport.looksLikeLoginWall(pageResponse.finalUrl, body)) {
                SiteParseResult.AuthRequired
            } else {
                SiteParseResult.Unsupported
            }
        }

        // oEmbed title/thumbnail: public, auth-free, and better than the page's.
        var title = SiteParseSupport.ogTitle(body)
            ?.takeUnless { it.equals("TikTok", ignoreCase = true) }
            ?: jsonDesc.find(body)?.groupValues?.get(1)?.let(SiteParseSupport::unescape).orEmpty()
        var thumb: String? = SiteParseSupport.ogImage(body)
        var artist = ""
        runCatching {
            val encoded = URLEncoder.encode(canonical, "UTF-8")
            http.get("https://www.tiktok.com/oembed?url=$encoded", session)
        }.getOrNull()?.takeIf { it.statusCode == 200 }?.let { oembed ->
            val json = SiteParseSupport.unescape(oembed.body)
            oembedTitle.find(json)?.groupValues?.get(1)?.let { title = it }
            thumb = oembedThumb.find(json)?.groupValues?.get(1) ?: thumb
            oembedAuthor.find(json)?.groupValues?.get(1)?.let { artist = it }
        }

        return SiteParseResult.Media(
            title = title.ifBlank { "TikTok video" },
            formats = formats.distinctBy { it.url },
            thumbUrl = thumb,
            artist = artist
        )
    }
}
