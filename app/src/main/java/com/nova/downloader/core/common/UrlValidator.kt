package com.nova.downloader.core.common

import java.util.Locale

/**
 * Single place where untrusted address-bar / page input becomes a URL.
 *
 * Security rules (from the blueprint):
 * - only http(s) are navigable or downloadable schemes;
 * - everything else (javascript:, file:, data:, intent:, ...) is rejected;
 * - plain text is treated as a web search, not as executable input.
 */
object UrlValidator {

    private val SAFE_SCHEMES = setOf("http", "https")

    /** Search endpoint for the chosen engine; DuckDuckGo stays the default. */
    private fun searchBase(engine: String): String = when (engine) {
        "google" -> "https://www.google.com/search?q="
        "bing" -> "https://www.bing.com/search?q="
        else -> "https://duckduckgo.com/?q="
    }

    /** Turns user input into a navigable http(s) URL, or a search URL. */
    fun resolve(input: String, searchEngine: String = "duckduckgo"): String? {
        val raw = input.trim()
        if (raw.isEmpty()) return null

        // Plain text with spaces is a search query, never a URL. Handle it before
        // parsing so a space in the candidate host cannot throw or be misread.
        if ("://" !in raw && raw.any { it.isWhitespace() }) {
            return searchBase(searchEngine) + java.net.URLEncoder.encode(raw, "UTF-8")
        }

        val withScheme = if ("://" in raw) raw else "https://$raw"
        val parsed = runCatching { java.net.URL(withScheme) }.getOrNull() ?: return null
        val scheme = parsed.protocol.lowercase(Locale.US)
        if (scheme !in SAFE_SCHEMES) return null
        if (parsed.host.isNullOrEmpty()) return null
        return withScheme
    }

    /** True only for absolute http(s) URLs that may be handed to WebView/OkHttp. */
    fun isSafe(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching { java.net.URL(url) }
            .getOrNull()
            ?.protocol
            ?.lowercase(Locale.US) in SAFE_SCHEMES
    }

    /** Human-readable label for the address bar (drops scheme and trailing slash). */
    fun displayUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return url
            .removePrefix("https://")
            .removePrefix("http://")
            .removeSuffix("/")
            .take(80)
    }

    /** Guards against filenames that escape the chosen download directory. */
    fun safeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().trim('.')
        return if (cleaned.isEmpty()) "nova-download" else cleaned.take(120)
    }
}
