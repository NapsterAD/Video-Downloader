package com.nova.downloader.engine.extraction.site

import java.util.Locale
import javax.inject.Inject

/**
 * txxx / videotxxx — the page delegates its files to the same privatez
 * resolver beeg uses, but takes a shortcut: the resolver accepts the **tube
 * page URL itself** as its `u=` value, so no page fetch is needed before the
 * media call.
 *
 * The page contract is only the URL shape (`/videos/{id}/{slug}/`), which the
 * desktop resolver also relies on. The title is derived from that slug; a
 * changed slug costs nothing because the resolver keys off the page URL, not
 * the words in it.
 *
 * Clean-room implementation of the public page/API shape; no third-party
 * downloader code is copied.
 */
class TxxxParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "txxx"

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "txxx.com", "videotxxx.com")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        // Cross-origin resolver: cookies stay with the tube page.
        val api = http.get(
            PrivatezFeed.apiUrl(url),
            session.copy(cookieHeader = null, referer = PrivatezFeed.RESOLVER_REFERER)
        ) ?: return SiteParseResult.Unsupported
        when {
            api.statusCode == 401 || api.statusCode == 403 -> return SiteParseResult.AuthRequired
            api.statusCode >= 400 -> return SiteParseResult.Unsupported
        }

        val formats = PrivatezFeed.formats(api.body)
        if (formats.isEmpty()) return SiteParseResult.Unsupported

        return SiteParseResult.Media(
            title = titleFromUrl(url),
            formats = formats
        )
    }

    private fun titleFromUrl(url: String): String {
        val slug = SiteParseSupport.pathOf(url).trim('/').substringAfterLast('/')
        val title = slug
            .replace(Regex("""[-_]+"""), " ")
            .replace(Regex("""\b\w""")) { it.value.uppercase(Locale.US) }
            .trim()
            .take(MAX_TITLE)
        return title.ifBlank { "txxx_video" }
    }

    private companion object {
        const val MAX_TITLE = 120
    }
}
