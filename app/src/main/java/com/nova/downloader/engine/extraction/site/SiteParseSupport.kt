package com.nova.downloader.engine.extraction.site

import com.nova.downloader.core.common.MiniJson
import java.net.URI
import java.util.Locale

/**
 * Shared, side-effect-free helpers for site parsers. Everything here is
 * regex/string work on already-fetched page text — no JSON library, no
 * reflection — so every parser stays unit-testable on the JVM with fixtures.
 */
internal object SiteParseSupport {

    fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")

    fun pathOf(url: String): String =
        runCatching { URI(url).path.orEmpty() }.getOrDefault("")

    /** True when the URL's host equals or is a subdomain of any [hosts] entry. */
    fun matchesHost(url: String, vararg hosts: String): Boolean {
        val host = hostOf(url)
        if (host.isBlank()) return false
        return hosts.any { suffix ->
            val clean = suffix.lowercase(Locale.US)
            host == clean || host.endsWith(".$clean")
        }
    }

    /**
     * Unescapes the JSON-in-HTML forms the big sites use: `\/`, `\uXXXX`,
     * `&#039;`/`&#x27;` and `&amp;`.
     *
     * Deliberately **single-pass** for the regex forms: page bodies reach
     * 1 MB+, and chained `String.replace(Regex)` calls cost one full scan
     * each — on Android's ICU engine that turned one 1 MB parse into ~75 s
     * of CPU (live Mindgeek case). One alternation, one sweep.
     */
    private val entityRegex = Regex(
        """\\u([0-9a-fA-F]{4})|&#([0-9]{2,6});|&#[xX]([0-9a-fA-F]{2,6});"""
    )

    fun unescape(raw: String): String {
        if (raw.indexOf('\\') < 0 && raw.indexOf('&') < 0) return raw
        val slashesFixed = raw.replace("\\/", "/")
        val entitiesFixed = slashesFixed.replace(entityRegex) { match ->
            val value = match.groupValues
            runCatching {
                when {
                    value[1].isNotEmpty() -> value[1].toInt(16).toChar().toString()
                    value[2].isNotEmpty() -> value[2].toInt().toChar().toString()
                    else -> value[3].toInt(16).toChar().toString()
                }
            }.getOrDefault(match.value)
        }
        return entitiesFixed.replace("&amp;", "&")
    }

    fun firstGroup(regex: Regex, text: String, group: Int = 1): String? =
        regex.find(text)?.groupValues?.getOrNull(group)?.takeIf { it.isNotBlank() }

    fun allGroups(regex: Regex, text: String, group: Int = 1): List<String> =
        regex.findAll(text).mapNotNull { it.groupValues.getOrNull(group) }
            .filter { it.isNotBlank() }.toList()

    private val titleRegex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ogTitleRegex = Regex("""property=["']og:title["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ogTitleRegexAlt = Regex("""content=["']([^"']+)["']\s+property=["']og:title["']""", RegexOption.IGNORE_CASE)
    private val ogImageRegex = Regex("""property=["']og:image["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun htmlTitle(html: String): String =
        firstGroup(titleRegex, html)?.let(::unescape)?.trim().orEmpty()

    fun ogTitle(html: String): String? =
        (firstGroup(ogTitleRegex, html) ?: firstGroup(ogTitleRegexAlt, html))
            ?.let(::unescape)?.trim()?.takeIf { it.isNotBlank() }

    private val ogVideoRegex = Regex(
        """property=["']og:video(?::url|:secure_url)?["']\s+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val ogVideoRegexAlt = Regex(
        """content=["']([^"']+)["']\s+property=["']og:video(?::url|:secure_url)?["']""",
        RegexOption.IGNORE_CASE
    )
    private val ogVideoDurationRegex = Regex(
        """property=["']og:video:duration["']\s+content=["'](\d+)["']""",
        RegexOption.IGNORE_CASE
    )

    fun ogImage(html: String): String? =
        firstGroup(ogImageRegex, html)?.let(::unescape)?.takeIf { it.startsWith("http") }

    /** Open Graph video URL (direct MP4 or HLS), when the page publishes one. */
    fun ogVideo(html: String): String? =
        (firstGroup(ogVideoRegex, html) ?: firstGroup(ogVideoRegexAlt, html))
            ?.let(::unescape)?.takeIf { it.startsWith("http") }

    /** `og:video:duration` seconds, when present. */
    fun ogVideoDuration(html: String): Long =
        firstGroup(ogVideoDurationRegex, html)?.toLongOrNull() ?: 0L

    /**
     * ISO-8601 duration ("PT1H2M3S", "PT0H20M0S") → seconds. Returns 0 when
     * the value is absent or malformed.
     */
    fun isoDurationSeconds(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val match = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""", RegexOption.IGNORE_CASE)
            .find(value) ?: return 0L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toDoubleOrNull()?.toLong() ?: 0L
        return h * 3600 + m * 60 + s
    }

    /** Best title: og:title, then <title> with trailing site names trimmed. */
    fun bestTitle(html: String, siteSuffix: String? = null): String {
        ogTitle(html)?.let { return it }
        var title = htmlTitle(html)
        if (siteSuffix != null && title.endsWith(siteSuffix)) {
            title = title.removeSuffix(siteSuffix).trim().trimEnd('-', '|', '·').trim()
        }
        return title
    }

    /**
     * Login/age/geo wall detector. Deliberately conservative: a page that
     * merely mentions "login" still parses; only an explicit sign-in surface
     * with no media payload counts as a wall.
     */
    fun looksLikeLoginWall(finalUrl: String, body: String): Boolean {
        val url = finalUrl.lowercase(Locale.US)
        if (url.contains("/accounts/login") || url.contains("/login?") ||
            url.contains("/checkpoint/") || url.contains("/i/flow/login")
        ) return true
        val head = body.take(200_000).lowercase(Locale.US)
        val loginMarkers = listOf(
            "\"login_required\"",
            "\"checkpoint\"",
            "please log in to continue",
            "log in to see this",
            "sign in to continue",
            "you must log in to continue"
        )
        return loginMarkers.any { head.contains(it) }
    }

    /**
     * Sanity gate for every URL a parser returns: absolute http(s) only —
     * the same contract [com.nova.downloader.core.common.UrlValidator] enforces,
     * restated here so the parser layer is self-contained in tests.
     */
    fun isSafeUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        return parsed.scheme?.lowercase(Locale.US) in setOf("http", "https") &&
            !parsed.host.isNullOrBlank()
    }

    /** Height parsed out of a label like "1080p" or `"height":1080`. */
    fun heightOf(text: String?): Int? =
        text?.let { Regex("""(\d{3,4})p?""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

    /**
     * Balanced-brace JSON object scanner for array bodies that contain
     * **nested** objects (Pornhub's `mediaDefinitions` entries carry
     * `segmentFormats:{}` inside). Delegates to the shared [MiniJson] scanner;
     * a flat `\{[^{}]+\}` regex only yields innermost objects and must not be
     * used on such payloads.
     */
    fun jsonObjects(text: String): List<String> = MiniJson.objectLiterals(text)
}
