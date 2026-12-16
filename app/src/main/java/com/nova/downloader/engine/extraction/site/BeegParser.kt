package com.nova.downloader.engine.extraction.site

import com.nova.downloader.core.common.MiniJson
import java.net.URI
import java.net.URLDecoder
import javax.inject.Inject

/**
 * beeg (beeg.com / beeg.porn) — the page's public player contract:
 *
 *  1. a play page ships `var video_data = {...}` (title/duration) and
 *     `var video_embed = '<privatez player>?u=<tube page>'`;
 *  2. the resolver `get.privatez.link/mp4/fetch/?u=<tube page>` answers JSON
 *     whose `files` array lists every signed MP4/HLS rendition;
 *  3. listing/home pages carry `/play/...` links; the parser follows the first
 *     one, so a shared listing URL still resolves to a real video.
 *
 * The signed CDN URLs are short-lived, so the resolver is called at grab time
 * and **every** rendition is returned — the sheet lets the user choose instead
 * of hard-coding one quality.
 *
 * This is a clean-room implementation of the public page/API shapes (the same
 * contract the site's own player consumes); no third-party downloader code is
 * copied. When the payload changes the parser degrades to
 * [SiteParseResult.Unsupported] and the generic sniffing layers stay in charge.
 */
class BeegParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "beeg"

    private val videoDataMarker = Regex("""var\s+video_data\s*=""")
    private val videoEmbed = Regex("""var\s+video_embed\s*=\s*(['"])([^'"]+)\1""")
    private val playLink = Regex("""href\s*=\s*["'](/play/[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val titleTag = Regex(
        """<title[^>]*>(.*?)</title>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val siteSuffix = Regex(
        """\s*[-|]\s*Beeg(?:\.Porn|\.com)?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val durationNumber = Regex(""""duration"\s*:\s*(\d{1,7})(?:\.\d+)?""")
    private val durationIso = Regex(""""duration"\s*:\s*"([^"]+)"""")

    override fun matches(url: String): Boolean =
        SiteParseSupport.matchesHost(url, "beeg.com", "beeg.porn")

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val first = http.get(url, session) ?: return SiteParseResult.Unsupported
        when {
            first.statusCode == 401 || first.statusCode == 403 -> return SiteParseResult.AuthRequired
            first.statusCode >= 400 -> return SiteParseResult.Unsupported
        }

        var pageUrl = first.finalUrl.ifBlank { url }
        var body = first.body

        // A listing page is not a video: follow its first play link once.
        if (!isPlayPage(pageUrl)) {
            val link = playLink.find(body)?.groupValues?.get(1)
                ?: return SiteParseResult.Unsupported
            val next = absolute(pageUrl, link)
                ?.takeIf(::matches)
                ?: return SiteParseResult.Unsupported
            val second = http.get(next, session) ?: return SiteParseResult.Unsupported
            if (second.statusCode >= 400) return SiteParseResult.Unsupported
            pageUrl = second.finalUrl.ifBlank { next }
            body = second.body
        }

        val embed = videoEmbed.find(body)?.groupValues?.get(2)
            ?.let(SiteParseSupport::unescape)
            ?: return SiteParseResult.Unsupported
        val tubeUrl = queryParam(embed, "u")
            ?.takeIf(SiteParseSupport::isSafeUrl)
            ?: return SiteParseResult.Unsupported

        // The resolver lives on another origin: never leak beeg cookies to it.
        // The referer matches the player origin the API expects.
        val api = http.get(
            PrivatezFeed.apiUrl(tubeUrl),
            session.copy(cookieHeader = null, referer = PrivatezFeed.RESOLVER_REFERER)
        ) ?: return SiteParseResult.Unsupported
        if (api.statusCode >= 400) return SiteParseResult.Unsupported

        val formats = PrivatezFeed.formats(api.body)
        if (formats.isEmpty()) return SiteParseResult.Unsupported

        return SiteParseResult.Media(
            title = pageTitle(body, pageUrl),
            formats = formats,
            durationSec = durationSeconds(body),
            thumbUrl = SiteParseSupport.ogImage(body)
        )
    }

    private fun isPlayPage(url: String): Boolean {
        val path = SiteParseSupport.pathOf(url)
        return path.startsWith("/play/", ignoreCase = true) ||
            path.contains("/play.php", ignoreCase = true)
    }

    /** Resolve a page-relative link; the result is re-checked against [matches]. */
    private fun absolute(base: String, link: String): String? =
        runCatching { URI(base).resolve(link).toString() }.getOrNull()

    private fun queryParam(url: String, name: String): String? {
        val match = Regex("[?&]" + Regex.escape(name) + "=([^&#]+)").find(url)
            ?: return null
        return runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }.getOrNull()
    }

    private fun videoDataObject(body: String): String? {
        val marker = videoDataMarker.find(body) ?: return null
        return MiniJson.objectLiterals(body.substring(marker.range.last + 1)).firstOrNull()
    }

    private fun pageTitle(body: String, pageUrl: String): String {
        videoDataObject(body)?.let { data ->
            MiniJson.stringField(data, "title")
                ?.let(SiteParseSupport::unescape)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it.take(MAX_TITLE) }
        }
        val fromTag = titleTag.find(body)?.groupValues?.get(1)
            ?.let(SiteParseSupport::unescape)
            ?.replace(siteSuffix, "")
            ?.trim()
        if (!fromTag.isNullOrBlank()) return fromTag.take(MAX_TITLE)

        val slug = SiteParseSupport.pathOf(pageUrl).trim('/').substringAfterLast('/')
        return if (slug.isNotBlank()) "beeg_$slug" else "beeg_video"
    }

    private fun durationSeconds(body: String): Long =
        durationNumber.find(body)?.groupValues?.get(1)?.toLongOrNull()
            ?: SiteParseSupport.isoDurationSeconds(
                durationIso.find(body)?.groupValues?.get(1)
            )

    private companion object {
        const val MAX_TITLE = 160
    }
}
