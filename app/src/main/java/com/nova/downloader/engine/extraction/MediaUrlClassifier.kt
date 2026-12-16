package com.nova.downloader.engine.extraction

import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadTask
import java.util.Locale

/** What a URL looks like once we know (or strongly suspect) it is media. */
data class MediaKind(
    val mimeType: String,
    val label: String,
    val quality: String,
    val isManifest: Boolean
)

/**
 * Pure, side-effect-free classification of observed URLs.
 *
 * Extension-based classification is a *candidate* signal only — it never proves
 * that a resource is downloadable. The download engine re-validates content type,
 * redirects and Range support before writing bytes (Phase 4).
 */
object MediaUrlClassifier {

    private data class Rule(val extension: String, val kind: MediaKind)

    private val rules = listOf(
        Rule("mp4", MediaKind("video/mp4", "MP4 · Video", "Original", false)),
        Rule("m4v", MediaKind("video/x-m4v", "M4V · Video", "Original", false)),
        Rule("mkv", MediaKind("video/x-matroska", "MKV · Video", "Original", false)),
        Rule("webm", MediaKind("video/webm", "WebM · Video", "Original", false)),
        Rule("mov", MediaKind("video/quicktime", "MOV · Video", "Original", false)),
        Rule("flv", MediaKind("video/x-flv", "FLV · Video", "Original", false)),
        Rule("ogv", MediaKind("video/ogg", "OGV · Video", "Original", false)),
        Rule("avi", MediaKind("video/x-msvideo", "AVI · Video", "Original", false)),
        Rule("mpeg", MediaKind("video/mpeg", "MPEG · Video", "Original", false)),
        Rule("mpg", MediaKind("video/mpeg", "MPEG · Video", "Original", false)),
        Rule("3gp", MediaKind("video/3gpp", "3GP · Video", "Original", false)),
        Rule("mp3", MediaKind("audio/mpeg", "MP3 · Audio", "Original", false)),
        Rule("m4a", MediaKind("audio/mp4", "M4A · Audio", "Original", false)),
        Rule("aac", MediaKind("audio/aac", "AAC · Audio", "Original", false)),
        Rule("ogg", MediaKind("audio/ogg", "OGG · Audio", "Original", false)),
        Rule("opus", MediaKind("audio/opus", "Opus · Audio", "Original", false)),
        Rule("wav", MediaKind("audio/wav", "WAV · Audio", "Original", false)),
        Rule("flac", MediaKind("audio/flac", "FLAC · Audio", "Original", false)),
        Rule("m3u8", MediaKind("application/x-mpegURL", "HLS · Stream", "Adaptive", true)),
        Rule("m3u", MediaKind("application/vnd.apple.mpegurl", "HLS · Stream", "Adaptive", true)),
        Rule("mpd", MediaKind("application/dash+xml", "DASH · Stream", "Adaptive", true))
    )

    /** Returns a [MediaKind] only for supported media-looking URLs. */
    fun classify(url: String?): MediaKind? {
        if (url.isNullOrBlank()) return null
        val path = runCatching { java.net.URL(url).path.lowercase(Locale.US) }
            .getOrNull() ?: return null
        return rules.firstOrNull { path.endsWith(".${it.extension}") }?.kind
    }

    /** Classify using a MIME type supplied by WebView/the network stack. */
    fun classifyByMime(mimeType: String?): MediaKind? {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return rules.firstOrNull { it.kind.mimeType.equals(mime, ignoreCase = true) }?.kind
            ?: when {
                mime.contains("mpegurl") -> MediaKind(mime, "HLS · Stream", "Adaptive", true)
                mime.contains("dash+xml") -> MediaKind(mime, "DASH · Stream", "Adaptive", true)
                mime.startsWith("video/") -> MediaKind(mime, "Video", "Original", false)
                mime.startsWith("audio/") -> MediaKind(mime, "Audio", "Original", false)
                else -> null
            }
    }

    internal fun adaptiveStreamKind(url: String, mimeType: String? = null): AdaptiveStreamKind? {
        val manifest = classifyByMime(mimeType)?.takeIf { it.isManifest }
            ?: classify(url)?.takeIf { it.isManifest }
            ?: return null
        return when {
            manifest.mimeType.contains("mpegurl", ignoreCase = true) -> AdaptiveStreamKind.HLS
            manifest.mimeType.contains("dash+xml", ignoreCase = true) -> AdaptiveStreamKind.DASH
            else -> null
        }
    }

    /** Use persisted detection first, then recover the kind for legacy rows. */
    internal fun adaptiveStreamKind(task: DownloadTask): AdaptiveStreamKind? =
        task.adaptiveStreamKind ?: adaptiveStreamKind(task.resolvedUrl, task.mimeType)

    /**
     * Stable key for deduplication: scheme+host lower-cased, default ports removed,
     * fragment dropped, path and query preserved (signed URLs differ by query).
     */
    fun normalize(url: String): String {
        val parsed = runCatching { java.net.URI(url) }.getOrNull() ?: return url.trim()
        val scheme = (parsed.scheme ?: "").lowercase(Locale.US)
        val host = (parsed.host ?: "").lowercase(Locale.US)
        val port = parsed.port.takeIf { it > 0 && it != 80 && it != 443 }?.let { ":$it" }.orEmpty()
        val path = parsed.rawPath.orEmpty()
        val query = parsed.rawQuery?.let { "?$it" }.orEmpty()
        return "$scheme://$host$port$path$query"
    }

    /** Preferred order when several formats of the same media are detected. */
    fun sortWeight(kind: MediaKind): Int = when {
        kind.mimeType == "video/mp4" -> 0
        kind.isManifest -> 1
        kind.mimeType.startsWith("video/") -> 2
        kind.mimeType.startsWith("audio/") -> 3
        else -> 4
    }

    private val MUSIC_HOSTS = setOf(
        "music.youtube.com",
        "soundcloud.com",
        "m.soundcloud.com",
        "open.spotify.com",
        "bandcamp.com",
        "audiomack.com",
        "mixcloud.com",
        "music.apple.com",
        "tidal.com",
        "deezer.com",
        "jamendo.com",
        "jiosaavn.com",
        "m.jiosaavn.com",
        "saavn.com",
        "m.saavn.com"
    )

    /** True for music-first services where users expect the audio stream by default. */
    fun isMusicSite(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { java.net.URI(url).host?.lowercase(Locale.US) }.getOrNull()
            ?: return false
        val clean = host.removePrefix("www.")
        return clean in MUSIC_HOSTS || clean.endsWith(".bandcamp.com")
    }
}
