package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Generic free-tube fallback for hosts that do not warrant (or have lost) a
 * dedicated parser. Allowlist-gated: the parser never scans an arbitrary
 * website — only hosts on [hosts] are touched.
 *
 * It harvests the three public surfaces tube pages reliably expose:
 *  1. Open Graph video meta;
 *  2. `<source src>` / `<video src>` tags;
 *  3. JSON/JS-carried media URLs (after `\/`/`\uXXXX` unescaping).
 *
 * Junk is filtered by URL shape (thumbnails/previews/trailers/sprites), and
 * the one-byte `CandidateProber` still proves every URL before a transfer
 * starts — so a bad guess costs one byte, never a broken download.
 */
class GenericTubeParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "generic-tube"

    /** Active free-tube hosts from the Wikimedia category (studios/cams excluded). */
    private val hosts = listOf(
        "xhamster.com",
        "spankbang.com",
        "beeg.com",
        "hqporner.com",
        "porn.com",
        "porntube.com",
        "keezmovies.com",
        "pornone.com",
        "pornhat.com",
        "hdzog.com",
        "anysex.com",
        "sexvid.xxx"
    )

    private val isoDuration = Regex(""""duration"\s*:\s*"([^"]+)"""")
    private val sourceTag = Regex(
        """<(?:source|video)[^>]+src=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    // ICU-safe: no bare braces; quoted literal + escaped close bracket.
    private val jsonMediaUrl = Regex(
        """"(https?://[^"']+?\.(?:mp4|m3u8)[^"']*)"""",
        RegexOption.IGNORE_CASE
    )

    private val junkMarkers = listOf(
        "thumb", "preview", "poster", "sprite", "trailer", "teaser",
        "sample", "adserver", "pixel", "analytics", "placeholder"
    )

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, *hosts.toTypedArray())

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        if (response.statusCode >= 400) return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val formats = LinkedHashMap<String, SiteFormat>()
        fun offer(rawUrl: String?) {
            val fileUrl = rawUrl?.trim()?.takeIf { SiteParseSupport.isSafeUrl(it) } ?: return
            if (formats.size >= MAX_FORMATS) return
            val lower = fileUrl.lowercase()
            if (junkMarkers.any { lower.contains(it) }) return
            if (formats.containsKey(fileUrl)) return
            formats[fileUrl] = if (lower.contains(".m3u8")) {
                SiteFormat(fileUrl, "application/x-mpegURL", "HLS · Stream", "Adaptive")
            } else {
                val height = Regex("""(?<!\d)(1080|720|480|360|240)p?""")
                    .find(lower)?.groupValues?.get(1)
                SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = if (height != null) "${height}p · MP4" else "MP4 · Video",
                    quality = height?.let { "${it}p" } ?: "Original"
                )
            }
        }

        SiteParseSupport.ogVideo(body)?.let(::offer)
        sourceTag.findAll(body).take(8).forEach { offer(it.groupValues[1]) }
        jsonMediaUrl.findAll(body).take(40).forEach { offer(it.groupValues[1]) }

        if (formats.isEmpty()) return SiteParseResult.Unsupported
        val duration = SiteParseSupport.ogVideoDuration(body)
            .takeIf { it > 0L }
            ?: SiteParseSupport.isoDurationSeconds(
                isoDuration.find(body)?.groupValues?.get(1)
            )
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body),
            formats = formats.values.toList(),
            durationSec = duration,
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }

    private companion object {
        const val MAX_FORMATS = 16
    }
}
