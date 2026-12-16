package com.nova.downloader.engine.extraction.site

import com.nova.downloader.core.common.BrowserRequestHeaders
import com.nova.downloader.core.common.MiniJson
import java.net.URLEncoder
import java.util.Locale

/**
 * Shared privatez resolver contract for the tube sites whose player delegates
 * progressive files to `get.privatez.link` (beeg, txxx).
 *
 * The resolver takes the tube page URL and answers JSON:
 *
 * ```json
 * {"files":[{"label":"1080p","src":"https://…","type":"video/mp4"}, …]}
 * ```
 *
 * One implementation owns the label/HLS/referer rules so the parsers cannot
 * drift apart. Every URL is re-validated here; an entry is skipped, never
 * trusted, when it is not absolute http(s).
 */
internal object PrivatezFeed {

    /** Resolver endpoint; append [apiUrl]'s encoded `u=` value. */
    const val RESOLVER_URL = "https://get.privatez.link/mp4/fetch/?u="

    /** The player origin the resolver expects as referer. */
    const val RESOLVER_REFERER = "https://vp.privatez.link/"

    /** Resolver URL for one tube page. */
    fun apiUrl(pageUrl: String): String = RESOLVER_URL + encodeQuery(pageUrl)

    /**
     * Every safe rendition in a resolver body, deduped and sorted best-first.
     * Progressive files register the player-origin referer the CDN checks;
     * HLS ladders do not need it.
     */
    fun formats(body: String): List<SiteFormat> {
        val files = filesPayload(body) ?: return emptyList()
        val formats = mutableListOf<SiteFormat>()
        val seen = mutableSetOf<String>()

        MiniJson.objectLiterals(files).forEach { entry ->
            val streamUrl = firstString(entry, "src", "url", "hls")
                ?.let(SiteParseSupport::unescape)
                ?.takeIf(SiteParseSupport::isSafeUrl)
                ?: return@forEach
            if (!seen.add(streamUrl)) return@forEach

            val label = firstString(entry, "label", "title")
                ?.let(SiteParseSupport::unescape)
                .orEmpty()
            val type = firstString(entry, "type", "mime")
                ?.lowercase(Locale.US)
                .orEmpty()
            val height = MiniJson.intField(entry, "height")
                ?.takeIf { it in MIN_HEIGHT..MAX_HEIGHT }
                ?.toInt()
                ?: SiteParseSupport.heightOf(label)
            val isHls = type.contains("mpegurl") ||
                streamUrl.contains(".m3u8", ignoreCase = true)

            if (!isHls) {
                val host = SiteParseSupport.hostOf(streamUrl).removePrefix("www.")
                if (host.isNotBlank()) {
                    BrowserRequestHeaders.record(
                        streamUrl,
                        mapOf("Referer" to "https://$host/")
                    )
                }
            }

            formats += if (isHls) {
                SiteFormat(
                    url = streamUrl,
                    mimeType = "application/x-mpegURL",
                    label = if (height != null) "HLS · ${height}p" else "HLS · Stream",
                    quality = height?.let { "${it}p" } ?: "Adaptive"
                )
            } else {
                SiteFormat(
                    url = streamUrl,
                    mimeType = "video/mp4",
                    label = if (height != null) "${height}p · MP4" else "MP4 · Video",
                    quality = height?.let { "${it}p" } ?: label.ifBlank { "Original" }
                )
            }
        }

        return formats.sortedByDescending { heightOf(it.quality) }
    }

    private fun encodeQuery(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8").replace("+", "%20") }
            .getOrDefault(value)

    /** The `files` array body; [MiniJson.objectLiterals] then yields each entry. */
    private fun filesPayload(body: String): String? {
        val marker = body.indexOf("\"files\"")
        if (marker < 0) return null
        val start = body.indexOf('[', marker)
        if (start < 0) return null
        return body.substring(start)
    }

    private fun firstString(entry: String, vararg fields: String): String? =
        fields.firstNotNullOfOrNull { MiniJson.stringField(entry, it) }

    private fun heightOf(quality: String): Int =
        quality.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    private const val MIN_HEIGHT = 144L
    private const val MAX_HEIGHT = 2_160L
}
