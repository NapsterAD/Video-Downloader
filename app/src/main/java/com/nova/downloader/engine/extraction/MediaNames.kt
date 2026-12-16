package com.nova.downloader.engine.extraction

import java.net.URLDecoder

/**
 * Derives a human-readable media name from a URL's last path segment so direct
 * downloads keep their original title instead of a generic "Video" label.
 */
internal object MediaNames {

    private val generic = setOf(
        "video", "videos", "index", "media", "file", "download", "downloads",
        "play", "stream", "content", "assets", "static", "embed", "watch", "preview"
    )

    fun prettyName(url: String): String? {
        val clean = url.substringBefore('#').substringBefore('?').trim()
        if (clean.isBlank()) return null
        val segment = clean.trimEnd('/').substringAfterLast('/')
        if (segment.isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
        val name = decoded
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .replace('+', ' ')
            .trim()
            .replace(Regex("\\s+"), " ")
        if (name.length !in 3..80) return null
        if (name.lowercase() in generic) return null
        if (name.count { it.isLetter() } < 3) return null
        if (name.matches(Regex("(?i)[0-9a-f]{16,}")) || name.matches(Regex("\\d+"))) return null
        return name.replaceFirstChar { it.uppercase() }
    }
}
