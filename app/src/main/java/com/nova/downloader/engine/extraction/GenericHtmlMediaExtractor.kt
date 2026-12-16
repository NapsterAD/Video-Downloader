package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.site.SiteFetcher
import com.nova.downloader.engine.extraction.site.SiteSession
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Generic, independent HTML heuristics. No yt-dlp/NewPipe code reuse.
 *
 * Extracts media URLs from:
 * - JSON-LD VideoObject/AudioObject contentUrl (embedUrl treated as lead only)
 * - data-video-src/data-src/data-video/data-stream/data-mp4 style attributes
 * - JWPlayer/Flowplayer/Video.js config blobs when clearly present
 *
 * Every URL is validated by [UrlValidator.isSafe] and classified before emission.
 */
class GenericHtmlMediaExtractor(
    private val fetcher: SiteFetcher? = null,
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE
) : MediaExtractor {

    override val name: String = "generic-html"

    private val dataAttrPattern = Regex(
        """data-(?:video-src|video-url|src|mp4|hls|dash|stream|file)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val jwSetupPattern = Regex(
        """(?:jwplayer\s*\([^)]*\)\s*\.\s*setup|jwSetup|setup)\s*(?:\(|=)\s*(\{.*?\})""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val flowplayerPattern = Regex(
        """flowplayer\s*\([^)]*,\s*(\{.*?\})\s*\)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val genericFilePattern = Regex(
        """["']?(?:file|src|source|url|videoUrl|video_url|contentUrl|streamUrl|hlsUrl|dashUrl)["']?\s*:\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )

    override fun extract(context: ExtractionContext): List<MediaFormat> {
        val html = context.html ?: return emptyList()
        if (html.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<MediaFormat>()

        fun offer(raw: String?, declaredMime: String? = null) {
            val url = normalizeCandidate(raw, context.pageUrl) ?: return
            if (!seen.add(MediaUrlClassifier.normalize(url))) return
            val kind = MediaUrlClassifier.classify(url)
                ?: declaredMime?.let { MediaUrlClassifier.classifyByMime(it) }
                ?: return
            out += MediaFormat(
                id = "$name-${MediaUrlClassifier.normalize(url)}",
                label = kind.label,
                mimeType = declaredMime?.takeIf { it.contains('/') } ?: kind.mimeType,
                quality = kind.quality,
                url = url
            )
        }

        extractJsonLd(html, ::offer)
        dataAttrPattern.findAll(html).take(40).forEach { offer(it.groupValues[1]) }
        extractPlayerConfig(jwSetupPattern, html, ::offer)
        extractPlayerConfig(flowplayerPattern, html, ::offer)
        genericFilePattern.findAll(html).take(80).forEach { offer(it.groupValues[1]) }

        return out
    }

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> {
        if (context.html != null) return extract(context)
        val http = fetcher ?: return emptyList()
        if (!UrlValidator.isSafe(context.pageUrl)) return emptyList()
        val headers = pageContext.headersFor(context.pageUrl, null)
        val response = http.get(
            context.pageUrl,
            SiteSession(
                cookieHeader = headers["Cookie"],
                userAgent = headers["User-Agent"].orEmpty().ifBlank { HttpUserAgent.BROWSER },
                referer = headers["Referer"]
            ),
            MAX_HTML_BYTES
        ) ?: return emptyList()
        if (response.statusCode !in 200..299 || response.body.isBlank()) return emptyList()
        return extract(context.copy(pageUrl = response.finalUrl, html = response.body))
    }

    private fun extractJsonLd(html: String, offer: (String?, String?) -> Unit) {
        val scriptPattern = Regex(
            """<script[^>]+type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        scriptPattern.findAll(html).take(20).forEach { match ->
            val raw = match.groupValues[1].trim()
            if (raw.isBlank()) return@forEach
            runCatching {
                val budget = JsonBudget(MAX_JSON_NODES)
                when {
                    raw.startsWith("[") -> collectJsonLd(JSONArray(raw), offer, 0, budget)
                    raw.startsWith("{") -> collectJsonLd(JSONObject(raw), offer, 0, budget)
                }
            }
        }
    }

    private fun collectJsonLd(
        array: JSONArray,
        offer: (String?, String?) -> Unit,
        depth: Int,
        budget: JsonBudget
    ) {
        if (depth > MAX_JSON_DEPTH || budget.remaining-- <= 0) return
        for (i in 0 until array.length()) {
            val item = array.opt(i)
            when (item) {
                is JSONObject -> collectJsonLd(item, offer, depth + 1, budget)
                is JSONArray -> collectJsonLd(item, offer, depth + 1, budget)
            }
            if (budget.remaining <= 0) return
        }
    }

    private fun collectJsonLd(
        obj: JSONObject,
        offer: (String?, String?) -> Unit,
        depth: Int,
        budget: JsonBudget
    ) {
        if (depth > MAX_JSON_DEPTH || budget.remaining-- <= 0) return
        val type = obj.optString("@type", "")
        val graph = obj.opt("mainEntity") ?: obj.opt("@graph")
        when (graph) {
            is JSONObject -> collectJsonLd(graph, offer, depth + 1, budget)
            is JSONArray -> collectJsonLd(graph, offer, depth + 1, budget)
        }
        if (type.contains("VideoObject", true) || type.contains("AudioObject", true)) {
            val declaredMime = obj.optString("encodingFormat").takeIf { it.contains('/') }
            val contentUrl = obj.opt("contentUrl")
            when (contentUrl) {
                is String -> offer(contentUrl, declaredMime)
                is JSONArray -> for (i in 0 until contentUrl.length()) offer(contentUrl.optString(i), declaredMime)
            }
            // embedUrl is a lead, not a direct media source.
        }
        // Recurse nested objects conservatively.
        obj.keys().forEach { key ->
            if (key == "embedUrl") return@forEach
            when (val child = obj.opt(key)) {
                is JSONObject -> collectJsonLd(child, offer, depth + 1, budget)
                is JSONArray -> collectJsonLd(child, offer, depth + 1, budget)
            }
        }
    }

    private fun extractPlayerConfig(pattern: Regex, html: String, offer: (String?, String?) -> Unit) {
        pattern.findAll(html).take(10).forEach { match ->
            val raw = match.groupValues[1]
            // Best-effort: pull URLs from config blob without executing JS.
            genericFilePattern.findAll(raw).take(30).forEach { offer(it.groupValues[1], null) }
        }
    }

    private fun normalizeCandidate(raw: String?, pageUrl: String): String? {
        val value = raw?.trim()
            ?.replace("\\/", "/")
            ?.replace("&amp;", "&")
            ?.let(::decodeUnicodeEscapes)
            ?.trim('"', '\'')
            ?: return null
        if (value.startsWith("blob:", true) || value.startsWith("data:", true)) return null
        val resolved = when {
            UrlValidator.isSafe(value) -> value
            value.startsWith("//") -> runCatching {
                "${URI(pageUrl).scheme}:$value"
            }.getOrNull()
            else -> runCatching { URI(pageUrl).resolve(value).toString() }.getOrNull()
        } ?: return null
        return resolved.takeIf(UrlValidator::isSafe)
    }

    private fun decodeUnicodeEscapes(value: String): String =
        UNICODE_ESCAPE.replace(value) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }

    private companion object {
        val UNICODE_ESCAPE = Regex("""\\u([0-9a-fA-F]{4})""")
        const val MAX_JSON_DEPTH = 20
        const val MAX_JSON_NODES = 1_000
        const val MAX_HTML_BYTES = 2 * 1024 * 1024
    }

    private data class JsonBudget(var remaining: Int)
}
