package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * KVS (Kernel Video Sharing) player family — xmishti and many smaller tube
 * sites ship the same public contract: a single signed `video_url` (and often
 * a higher-quality `video_alt`), with human labels in `video_url_text` /
 * `video_alt_text`.
 *
 * The host list is the allowlist: the parser never guesses on other sites.
 */
class KvsParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "kvs"

    private val hosts = listOf(
        "xmishti.com",
        "porntrex.com",
        "txxx.com",
        "hclips.com",
        "upornia.com",
        "vjav.com"
    )

    private val videoUrlKey = Regex("""video_url\s*:\s*'([^']+)'""")
    private val videoAltKey = Regex("""video_alt\s*:\s*'([^']+)'""")
    private val videoUrlText = Regex("""video_url_text\s*:\s*'([^']*)'""")
    private val videoAltText = Regex("""video_alt_text\s*:\s*'([^']*)'""")
    private val videoTitleKey = Regex("""video_title\s*:\s*'([^']*)'""")
    private val isoDuration = Regex(""""duration"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, *hosts.toTypedArray())

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        if (response.statusCode >= 400) return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val formats = mutableListOf<SiteFormat>()
        fun add(fileUrl: String?, label: String, quality: String) {
            if (!SiteParseSupport.isSafeUrl(fileUrl)) return
            if (formats.any { it.url == fileUrl }) return
            formats += SiteFormat(fileUrl!!, "video/mp4", label, quality)
        }

        val sdText = videoUrlText.find(body)?.groupValues?.get(1).orEmpty()
        val hdText = videoAltText.find(body)?.groupValues?.get(1).orEmpty()
        add(
            videoUrlKey.find(body)?.groupValues?.get(1),
            label = sdText.ifBlank { "SD · MP4" },
            quality = qualityFromText(sdText, fallback = "SD")
        )
        add(
            videoAltKey.find(body)?.groupValues?.get(1),
            label = hdText.ifBlank { "HD · MP4" },
            quality = qualityFromText(hdText, fallback = "HD")
        )

        if (formats.isEmpty()) return SiteParseResult.Unsupported
        val title = videoTitleKey.find(body)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)?.trim().orEmpty()
        return SiteParseResult.Media(
            title = title.ifBlank { SiteParseSupport.ogTitle(body).orEmpty() },
            formats = formats,
            durationSec = SiteParseSupport.isoDurationSeconds(
                isoDuration.find(body)?.groupValues?.get(1)
            ),
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }

    /** "720p" text → "720p"; a descriptive label keeps its own quality slot. */
    private fun qualityFromText(text: String, fallback: String): String =
        SiteParseSupport.heightOf(text)?.let { "${it}p" } ?: fallback
}
