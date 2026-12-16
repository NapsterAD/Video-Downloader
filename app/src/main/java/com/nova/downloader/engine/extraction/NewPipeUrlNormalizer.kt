package com.nova.downloader.engine.extraction

import java.util.Locale

/**
 * Pure URL normalization for NewPipe service pages (no library types, fully
 * unit-testable). The canonical watch URL is what
 * `StreamInfo.getInfo(ServiceList.YouTube, url)` accepts most reliably, so
 * youtu.be / shorts / embed / m.youtube variants are all mapped onto it.
 *
 * Non-http(s) input returns null (callers must also run [com.nova.downloader.core.common.UrlValidator.isSafe]).
 * Unknown services are returned unchanged — NewPipe handles their own hosts.
 */
object NewPipeUrlNormalizer {

    private val youtuBe = Regex("""^https?://(?:www\.|m\.)?youtu\.be/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
    private val shorts = Regex("""^https?://(?:www\.|m\.)?youtube\.com/shorts/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
    private val embed = Regex("""^https?://(?:www\.|m\.)?youtube\.com/(?:embed|v|live)/([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
    private val mobileWatch = Regex("""^https?://m\.youtube\.com/watch\?(.*)"v=([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)

    /** Canonical page URL for NewPipe extraction, or null for non-http(s). */
    fun normalize(pageUrl: String): String? {
        val trimmed = pageUrl.trim()
        if (trimmed.isEmpty()) return null
        val scheme = runCatching { java.net.URI(trimmed).scheme?.lowercase(Locale.US) }.getOrNull()
        if (scheme != "http" && scheme != "https") return null

        youtuBe.find(trimmed)?.let { return watch(it.groupValues[1]) }
        shorts.find(trimmed)?.let { return watch(it.groupValues[1]) }
        embed.find(trimmed)?.let { return watch(it.groupValues[1]) }
        mobileWatch.find(trimmed)?.let { return watch(it.groupValues[2]) }
        return trimmed
    }

    private fun watch(id: String) = "https://www.youtube.com/watch?v=$id"
}
