package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * MindGeek-family Tube sites — Pornhub, RedTube, YouPorn (and their mirrors)
 * ship the same public player contract: a `flashvars` JSON object whose
 * `mediaDefinitions` array lists every rendition, both HLS masters
 * (`format:"hls"`, one per quality) and signed MP4 endpoints
 * (`format:"mp4"`, `videoUrl` → `/video/get_media?...`).
 *
 * One parser, one payload contract, three major sites — the pattern family is
 * explicit here instead of three copies of the same regexes.
 */
class MindgeekParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "mindgeek"

    private val mediaBlock = Regex(""""mediaDefinitions"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
    private val formatKey = Regex(""""format"\s*:\s*"([^"]+)"""")
    private val qualityKey = Regex(""""quality"\s*:\s*"(\d{3,4})"""")
    private val videoUrlKey = Regex(""""videoUrl"\s*:\s*"([^"]+)"""")
    // Seconds as served by the page; ISO-8601 fallback from the JSON-LD.
    private val videoDuration = Regex(""""videoDuration"\s*:\s*(\d+)""")
    private val isoDuration = Regex(""""duration"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(
            url,
            "pornhub.com", "pornhub.org",
            "redtube.com",
            "youporn.com",
            "thumbzilla.com"
        )

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        if (response.statusCode >= 400) return SiteParseResult.Unsupported
        // Work on the raw 1 MB page; only extracted values are unescaped.
        // Whole-body unescaping here used to burn ~75 s of ICU CPU per parse.
        val body = response.body

        val formats = mutableListOf<SiteFormat>()
        val block = mediaBlock.find(body)?.groupValues?.get(1)
        if (block != null) {
            // Balanced-brace scan: each definition object nests a
            // `segmentFormats:{}` object, so a flat regex would only match
            // the inner objects and miss every rendition.
            SiteParseSupport.jsonObjects(block).forEach { entry ->
                val fileUrl = videoUrlKey.find(entry)?.groupValues?.get(1)
                    ?.let(SiteParseSupport::unescape)
                    ?: return@forEach
                val format = formatKey.find(entry)?.groupValues?.get(1).orEmpty()
                val quality = qualityKey.find(entry)?.groupValues?.get(1)
                if (!SiteParseSupport.isSafeUrl(fileUrl)) return@forEach
                when {
                    format.equals("hls", ignoreCase = true) -> formats += SiteFormat(
                        url = fileUrl,
                        mimeType = "application/x-mpegURL",
                        label = if (quality != null) "HLS · ${quality}p" else "HLS · Stream",
                        quality = quality?.let { "${it}p" } ?: "Adaptive"
                    )
                    format.equals("mp4", ignoreCase = true) -> formats += SiteFormat(
                        url = fileUrl,
                        mimeType = "video/mp4",
                        label = if (quality != null) "${quality}p · MP4" else "MP4 · Video",
                        quality = quality?.let { "${it}p" } ?: "Original"
                    )
                }
            }
        }

        // The page also publishes a direct MP4 (og:video) — a real fallback
        // when the HLS ladders are unreachable; its height sits in the file
        // name (`240P_1000K_….mp4`).
        SiteParseSupport.ogVideo(body)?.let { direct ->
            val height = Regex("""(\d{3})P_""").find(direct)?.groupValues?.get(1)
            if (formats.none { it.url == direct }) {
                formats += SiteFormat(
                    url = direct,
                    mimeType = "video/mp4",
                    label = if (height != null) "${height}p · MP4 · direct" else "MP4 · direct",
                    quality = height?.let { "${it}p" } ?: "Original"
                )
            }
        }

        if (formats.isEmpty()) return SiteParseResult.Unsupported
        val duration = videoDuration.find(body)?.groupValues?.get(1)?.toLongOrNull()
            ?: SiteParseSupport.isoDurationSeconds(isoDuration.find(body)?.groupValues?.get(1))
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body, "| Pornhub.com")
                .ifBlank { SiteParseSupport.bestTitle(body) },
            formats = formats.distinctBy { it.url },
            durationSec = duration,
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }
}
