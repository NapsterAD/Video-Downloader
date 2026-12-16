package com.nova.downloader.core.common

import javax.inject.Inject

/**
 * Extra request headers (Referer + cookies) the download engine attaches so
 * CDNs that verify page context serve the real media instead of a login or
 * error page. The browser observed the media under this page context, so the
 * engine replays it.
 */
fun interface PageContextHeaders {
    /** Headers for one media URL, given the page it was detected on (if any). */
    fun headersFor(targetUrl: String, referer: String?): Map<String, String>

    companion object {
        /** Static no-op used by unit tests and non-Android environments. */
        val NONE: PageContextHeaders = PageContextHeaders { _, _ -> emptyMap() }
    }
}

/**
 * Android implementation backed by WebView's [android.webkit.CookieManager]:
 * the cookies the browser already holds for the media host are replayed on
 * the engine's OkHttp requests.
 */
class AndroidPageContextHeaders @Inject constructor() : PageContextHeaders {

    override fun headersFor(targetUrl: String, referer: String?): Map<String, String> = buildMap {
        // The browser's own request headers win over the reconstructed page
        // referer: an embed player may have used a different (exact) origin.
        val observed = BrowserRequestHeaders.headersFor(targetUrl)
        val effectiveReferer = observed["Referer"]
            ?: referer?.takeIf { it.isNotBlank() && UrlValidator.isSafe(it) }
        if (!effectiveReferer.isNullOrBlank()) put("Referer", effectiveReferer)
        observed["Origin"]?.let { put("Origin", it) }
        observed["User-Agent"]?.let { put("User-Agent", it) }
        runCatching {
            android.webkit.CookieManager.getInstance().getCookie(targetUrl)
        }.getOrNull()?.let { cookies ->
            if (cookies.isNotBlank()) put("Cookie", cookies)
        }
    }
}
