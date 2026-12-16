package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * X / Twitter — public post pages embed the media manifest in a
 * `"variants":[…]` JSON array (MP4 renditions by bitrate + an HLS master).
 * Parsed from the page payload; login-gated posts surface as
 * [SiteParseResult.AuthRequired] so the browser path can take over.
 */
class TwitterParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "twitter"

    // ICU-safe: no bare `}`/`]` (Android rejects them; desktop JVM tolerates).
    private val variantsArray = Regex(""""variants"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
    private val variantObject = Regex("""[{][^{}]+[}]""")
    private val bitrate = Regex(""""bitrate"\s*:\s*(\d+)""")
    private val contentType = Regex(""""content_type"\s*:\s*"([^"]+)"""")
    private val variantUrl = Regex(""""url"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "x.com", "twitter.com") &&
            SiteParseSupport.pathOf(url).contains("/status/")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val response = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode != 200) return SiteParseResult.Unsupported
        val body = SiteParseSupport.unescape(response.body)

        val formats = mutableListOf<SiteFormat>()
        variantsArray.findAll(body).forEach { variants ->
            variantObject.findAll(variants.groupValues[1]).forEach { entry ->
                val fileUrl = variantUrl.find(entry.value)?.groupValues?.get(1) ?: return@forEach
                val type = contentType.find(entry.value)?.groupValues?.get(1).orEmpty()
                when {
                    type.contains("mpegURL", ignoreCase = true) -> formats += SiteFormat(
                        url = fileUrl,
                        mimeType = "application/x-mpegURL",
                        label = "HLS · Stream",
                        quality = "Adaptive"
                    )
                    type.startsWith("video/") -> {
                        val kbps = bitrate.find(entry.value)?.groupValues?.get(1)
                            ?.toLongOrNull()?.div(1000)
                        formats += SiteFormat(
                            url = fileUrl,
                            mimeType = type,
                            label = if (kbps != null) "MP4 · ${kbps}K" else "MP4 · Video",
                            quality = "Original"
                        )
                    }
                }
            }
        }
        if (formats.isEmpty()) {
            return if (SiteParseSupport.looksLikeLoginWall(response.finalUrl, body)) {
                SiteParseResult.AuthRequired
            } else {
                SiteParseResult.Unsupported
            }
        }
        return SiteParseResult.Media(
            title = SiteParseSupport.bestTitle(body, " / X"),
            formats = formats.distinctBy { it.url }
        )
    }
}
