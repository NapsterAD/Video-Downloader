package com.nova.downloader.core.common

import java.net.URI
import java.util.Locale

/**
 * Request headers the WebView itself attached to a sub-resource, keyed by
 * scheme + host + path (signed query strings differ per request, the resource
 * does not).
 *
 * Why this exists: [AndroidPageContextHeaders] can always reconstruct
 * `Referer: <page URL>` and cookies, but some CDNs require the exact
 * `Referer`/`Origin` the player used — which may be an embed origin rather
 * than the top-level page. `shouldInterceptRequest` sees the browser's real
 * headers; this bounded store carries them to the download engine.
 *
 * Only three non-secret headers are retained. `Authorization`, `Cookie` and
 * arbitrary page-supplied headers are deliberately not stored here: cookies
 * already come from [android.webkit.CookieManager], and the rest would turn a
 * page observation into an attacker-controlled download header.
 */
object BrowserRequestHeaders {

    private const val MAX_ENTRIES = 256
    private const val MAX_VALUE_LENGTH = 2_048

    private val entries = object : LinkedHashMap<String, Map<String, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Map<String, String>>?
        ): Boolean = size > MAX_ENTRIES
    }

    fun record(url: String, headers: Map<String, String>) {
        val key = keyFor(url) ?: return
        val filtered = buildMap {
            headers["Referer"]
                ?.takeIf { it.length <= MAX_VALUE_LENGTH && UrlValidator.isSafe(it) }
                ?.let { put("Referer", it) }
            headers["Origin"]
                ?.takeIf { it.length <= MAX_VALUE_LENGTH && UrlValidator.isSafe(it) }
                ?.let { put("Origin", it) }
            headers["User-Agent"]
                ?.takeIf { it.isNotBlank() && it.length <= MAX_VALUE_LENGTH }
                ?.let { put("User-Agent", it) }
        }
        if (filtered.isEmpty()) return
        synchronized(entries) { entries[key] = filtered }
    }

    fun headersFor(url: String): Map<String, String> {
        val key = keyFor(url) ?: return emptyMap()
        return synchronized(entries) { entries[key] ?: emptyMap() }
    }

    fun clear() {
        synchronized(entries) { entries.clear() }
    }

    private fun keyFor(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        return "$scheme://$host${uri.rawPath.orEmpty()}"
    }
}
