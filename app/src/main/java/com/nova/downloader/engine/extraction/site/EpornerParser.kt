package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Eporner — the public player contract, not the `/dload/` HTML links:
 *
 *  1. the page carries a 32-hex `hash` and the video id;
 *  2. the player POSTs nothing; it GETs
 *     `/xhr/video/{id}?hash={base36(hash)}&device=generic&domain=...`;
 *  3. that JSON lists signed MP4 sources (`labelShort` + `src`).
 *
 * `/dload/...mp4` answers `200 text/html` (an interstitial), and the bare
 * `gvideo.eporner.com/{id}/{id}.mp4` answers 403 — both caused the
 * "Not a media file" failures. Only the signed CDN URLs are media; they are
 * short-lived, so they are resolved at grab time on the device.
 */
class EpornerParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "eporner"

    private val hashInPage = Regex("""hash\s*[:=]\s*["']([\da-fA-F]{32})["']""")
    private val isoDuration = Regex("""["']duration["']\s*:\s*["']([^"']+)["']""")

    /** `labelShort` precedes `src` inside each source object. */
    private val mp4Source = Regex(
        """"labelShort"\s*:\s*"([^"]+)"[^{}]*?"src"\s*:\s*"(https?://[^"]+?\.mp4[^"]*)""""
    )

    /** `/hd-porn/{id}/slug`, `/embed/{id}`, `/video-{id}/slug`. */
    private val idInPath = Regex(
        """eporner\.com/(?:hd-porn|embed)/([A-Za-z0-9]+)|eporner\.com/video-([A-Za-z0-9]+)"""
    )

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "eporner.com")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        if (response.statusCode >= 400) return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val videoId = idInPath.find(url)?.let { match ->
            match.groupValues[1].ifBlank { match.groupValues[2] }
        } ?: return SiteParseResult.Unsupported
        val hashHex = hashInPage.find(body)?.groupValues?.get(1)
            ?: return SiteParseResult.Unsupported

        // Resolve the player's own JSON. The referer keeps the request inside
        // the same page context the browser would send.
        val xhrUrl = "https://www.eporner.com/xhr/video/$videoId" +
            "?hash=${base36Hash(hashHex)}&device=generic&domain=www.eporner.com&fallback=false"
        val xhr = http.get(xhrUrl, session.copy(referer = url))
            ?: return SiteParseResult.Unsupported
        if (xhr.statusCode !in 200..299) return SiteParseResult.Unsupported
        if (Regex(""""available"\s*:\s*false""").containsMatchIn(xhr.body)) {
            return SiteParseResult.Unsupported
        }

        val formats = mutableListOf<SiteFormat>()
        val seen = mutableSetOf<String>()
        mp4Source.findAll(xhr.body).forEach { match ->
            val labelShort = match.groupValues[1].trim()
            val fileUrl = match.groupValues[2]
            if (!SiteParseSupport.isSafeUrl(fileUrl)) return@forEach
            if (fileUrl.contains("-av1", ignoreCase = true)) return@forEach
            if (!seen.add(fileUrl)) return@forEach
            val quality = qualityOf(labelShort) ?: qualityOf(fileUrl) ?: "Original"
            formats += SiteFormat(
                url = fileUrl,
                mimeType = "video/mp4",
                label = "$quality · MP4",
                quality = quality
            )
        }

        if (formats.isEmpty()) return SiteParseResult.Unsupported
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body, "- EPORNER"),
            formats = formats.sortedByDescending { qualityHeight(it.quality) },
            durationSec = SiteParseSupport.isoDurationSeconds(
                isoDuration.find(body)?.groupValues?.get(1)
            ),
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }

    /**
     * The player's hash is four 8-hex chunks, each re-encoded as base36 and
     * concatenated (reverse-engineered from the site's vjs.js, same contract
     * yt-dlp documents).
     */
    private fun base36Hash(hex: String): String {
        if (hex.length < 32) return ""
        return (0 until 32 step 8).joinToString("") { offset ->
            hex.substring(offset, offset + 8).toLong(16).toString(36)
        }
    }

    private fun qualityOf(raw: String): String? =
        Regex("""(\d{3,4})[pP]""").find(raw)?.groupValues?.get(1)?.let { "${it}p" }

    private fun qualityHeight(quality: String): Int =
        quality.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
}
