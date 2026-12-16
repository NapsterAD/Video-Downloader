package com.nova.downloader.engine.extraction.site

import javax.inject.Inject

/**
 * Vimeo (public videos; private videos need the browser session cookie).
 *
 * The public web player fetches its file list from
 * `player.vimeo.com/video/{id}/config` — a plain JSON document with
 * `request.files.progressive[]` (muxed MP4s) and `request.files.hls`
 * (adaptive). Clean-room implementation of that public contract.
 */
class VimeoParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "vimeo"

    // NOTE: every closing brace/bracket is escaped or wrapped in a character
    // class — Android's ICU regex engine rejects a bare `}` (desktop JVM
    // tolerates it), so the patterns must be unambiguous on both engines.
    private val idRegex = Regex("""vimeo\.com/(?:video/)?(\d+)""")
    private val progressiveArray = Regex(""""progressive"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
    private val urlInObject = Regex(""""url"\s*:\s*"([^"]+)"""")
    private val heightInObject = Regex(""""height"\s*:\s*(\d+)""")
    private val hlsUrl = Regex(""""([^"]+?\.m3u8[^"]*)"""")
    private val titleRegex = Regex(""""title"\s*:\s*"([^"]+)"""")
    private val durationRegex = Regex(""""duration"\s*:\s*(\d+)""")
    private val thumbRegex = Regex(""""thumbnail_url"\s*:\s*"([^"]+)"""")
    // The config lists error-message labels ("Stream limit", "Device limit",
    // "Unable to play video.") BEFORE the video object; meta fields must be
    // read from the `"video":{…}` scope or the sheet hero shows a UI label.
    private val videoObjectStart = Regex(""""video"\s*:\s*\{""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "vimeo.com") &&
            Regex("""/(?:video/)?\d+""").containsMatchIn(SiteParseSupport.pathOf(url))

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val videoId = idRegex.find(url)?.groupValues?.get(1) ?: return SiteParseResult.Unsupported
        val configUrl = "https://player.vimeo.com/video/$videoId/config"
        val response = http.get(configUrl, session) ?: return SiteParseResult.Unsupported
        if (response.statusCode == 401 || response.statusCode == 403) {
            return SiteParseResult.AuthRequired
        }
        val json = SiteParseSupport.unescape(response.body)
        if (json.isBlank()) return SiteParseResult.Unsupported

        val formats = mutableListOf<SiteFormat>()

        // Progressive (muxed) renditions: {url, height, quality}.
        progressiveArray.find(json)?.groupValues?.get(1)?.let { block ->
            // Balanced-brace scan: resilient if a rendition object ever
            // nests (the flat regex stays for flat payloads).
            SiteParseSupport.jsonObjects(block).forEach { entry ->
                val fileUrl = urlInObject.find(entry)?.groupValues?.get(1) ?: return@forEach
                val height = heightInObject.find(entry)?.groupValues?.get(1)?.toIntOrNull()
                val quality = height?.let { "${it}p" } ?: "Original"
                formats += SiteFormat(
                    url = fileUrl,
                    mimeType = "video/mp4",
                    label = if (height != null) "$quality · MP4" else "MP4 · Video",
                    quality = quality
                )
            }
        }

        // Adaptive HLS (one manifest, all renditions).
        hlsUrl.find(json)?.groupValues?.get(1)?.let { manifest ->
            formats += SiteFormat(
                url = manifest,
                mimeType = "application/x-mpegURL",
                label = "HLS · Stream",
                quality = "Adaptive"
            )
        }

        if (formats.isEmpty()) return SiteParseResult.Unsupported

        // Meta from the video object only (see [videoObjectStart]).
        val scope = videoScope(json)
        val title = titleRegex.find(scope)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)?.trim().orEmpty()
        val duration = durationRegex.find(scope)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val thumb = thumbRegex.find(scope)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)
        return SiteParseResult.Media(
            title = title.ifBlank { SiteParseSupport.bestTitle(response.body, "- Vimeo") },
            formats = formats.distinctBy { it.url },
            durationSec = duration,
            thumbUrl = thumb
        )
    }

    /** The `"video":{…}` substring (bounded) — error labels live before it. */
    private fun videoScope(json: String): String {
        val start = videoObjectStart.find(json)?.range?.last ?: return json
        return json.substring(start, minOf(json.length, start + 2_000))
    }
}
