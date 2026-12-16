package com.nova.downloader.engine.browser

import java.net.URI
import java.util.Locale

/**
 * Network-level media sniffing (approach inspired by Grabbit's UrlSniffer, MIT).
 *
 * `WebViewClient.shouldInterceptRequest` sees every sub-resource the player
 * fetches — including YouTube's `videoplayback` byte-range requests and
 * Instagram/Facebook DASH chunks that never appear as `<video src>`. This
 * class turns those URLs into downloadable candidates:
 *  - googlevideo: strip the byte-range params, keep mime/itag for quality labels
 *    (audio itags label their bitrate tier, e.g. "Audio · 128K · AAC")
 *  - fbcdn / cdninstagram: strip `bytestart`/`byteend` so the full track downloads
 *  - generic: extension or `mime=`/`type=` query hints
 */
object MediaSniffer {

    data class Sniffed(
        val url: String,
        val mimeType: String,
        val label: String,
        val quality: String,
        val isAudio: Boolean,
        val isHls: Boolean,
        /** DASH MPD: adaptive manifest, but not an HLS playlist. */
        val isDash: Boolean = false
    )

    private val videoExt = setOf("mp4", "m4v", "webm", "mkv", "mov", "flv", "3gp", "avi", "mpeg", "mpg", "ogv")
    private val audioExt = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba")
    private val hlsExt = setOf("m3u8", "m3u")
    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif", "svg")
    /**
     * Transport segments, not downloadable media. HLS `.ts` chunks, fMP4
     * `.m4s` fragments and CMAF pieces would otherwise flood the sheet with
     * hundreds of near-identical entries (and each one downloads only a few
     * seconds of video).
     */
    private val segmentExt = setOf("ts", "m4s", "cmfv", "cmfa", "cmft")
    private val segmentPathTokens =
        listOf("/seg-", "/segment-", "/seg_", "/chunk-", "/chunk_", "/frag-", "/frag_", "/init-", "init_segment")
    private val skipHostParts =
        listOf("doubleclick", "googlesyndication", "google-analytics", "adservice", "popads", "propellerads")

    /**
     * YouTube audio itags → (approximate bitrate in kbps, codec family), so a
     * sniffed audio candidate labels its own tier ("Audio · 128K · AAC") the
     * way the NewPipe extractor path already labels extracted audio. Unknown
     * itags fall back to the plain "Audio only" label.
     */
    private val audioItagBitrates: Map<Int, Pair<Int, String>> = mapOf(
        // AAC (mp4 audio): 48 / 128 / 256 kbps tiers.
        139 to (48 to "AAC"),
        140 to (128 to "AAC"),
        141 to (256 to "AAC"),
        256 to (192 to "AAC"),
        258 to (256 to "AAC"),
        // Opus (webm audio): ~70 / ~70 / 128 kbps tiers.
        249 to (70 to "Opus"),
        250 to (70 to "Opus"),
        251 to (128 to "Opus")
    )

    /**
     * [mimeEvidence] is the response `Content-Type` the page script observed
     * for this URL (fetch/XHR). [declaredType] is a DOM-declared type such as a
     * `<source type="...">` attribute. Either can prove an extension-less
     * endpoint is media, but neither overrides a segment rejection and neither
     * overrides a stronger URL rule (an `.m3u8` path stays HLS even if a page
     * mislabels it).
     */
    fun sniff(url: String, mimeEvidence: String? = null, declaredType: String? = null): Sniffed? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US) ?: return null
        if (skipHostParts.any { host.contains(it) }) return null

        val path = uri.path.orEmpty()
        val ext = extension(path)

        // YouTube progressive + DASH streams, mime/itag live in the query.
        if (host.endsWith("googlevideo.com") && path.contains("videoplayback")) {
            return youtube(uri)
        }
        // Instagram/Facebook DASH: one file served as byte ranges.
        if ((host.contains("cdninstagram") || host.contains("fbcdn")) && hasAnyParam(uri, "bytestart", "byteend")) {
            val stripped = stripParams(uri, setOf("bytestart", "byteend"))
            val audio = ext in audioExt || uri.rawQuery?.contains("audio/") == true
            return Sniffed(
                url = stripped,
                mimeType = if (audio) "audio/mp4" else "video/mp4",
                label = if (audio) "Audio track" else "Stream track",
                quality = "Original",
                isAudio = audio,
                isHls = false
            )
        }
        // Segments are pieces of a stream, not standalone downloads. Reject
        // them before the extension/mime rules so an fMP4 segment carrying
        // `mime=video/mp4` can never masquerade as a full file.
        if (isSegment(uri, path, ext)) return null
        if (ext in hlsExt) {
            return Sniffed(url, "application/x-mpegURL", "HLS · Stream", "Adaptive", false, true)
        }
        if (ext in videoExt) {
            return Sniffed(url, mimeForExtension(ext), "Video · ${ext.uppercase(Locale.US)}", "Original", false, false)
        }
        if (ext in audioExt) {
            return Sniffed(url, mimeForExtension(ext), "Audio · ${ext.uppercase(Locale.US)}", "Original", true, false)
        }
        // Response evidence can override a misleading file suffix. Some CDNs
        // deliberately serve video from an image-looking path, while the
        // observed Content-Type still proves what the response contains.
        val evidence = normalizeMime(mimeEvidence)
        if (evidence != null) {
            when {
                evidence.startsWith("video/") ->
                    return Sniffed(url, evidence, "Video", "Original", isAudio = false, isHls = false)
                evidence.startsWith("audio/") ->
                    return Sniffed(url, evidence, "Audio", "Original", isAudio = true, isHls = false)
                evidence.contains("mpegurl") ->
                    return Sniffed(url, evidence, "HLS · Stream", "Adaptive", isAudio = false, isHls = true)
                evidence.contains("dash+xml") ->
                    return Sniffed(
                        url, evidence, "DASH · Stream", "Adaptive",
                        isAudio = false, isHls = false, isDash = true
                    )
            }
        }

        // DOM-declared type is weaker than response Content-Type, but it is still
        // useful for extensionless <source type="video/mp4" src="/stream?id=1">.
        val declared = normalizeMime(declaredType)
        if (declared != null) {
            when {
                declared.startsWith("video/") ->
                    return Sniffed(url, declared, "Video", "Original", isAudio = false, isHls = false)
                declared.startsWith("audio/") ->
                    return Sniffed(url, declared, "Audio", "Original", isAudio = true, isHls = false)
                declared.contains("mpegurl") ->
                    return Sniffed(url, declared, "HLS · Stream", "Adaptive", isAudio = false, isHls = true)
                declared.contains("dash+xml") ->
                    return Sniffed(
                        url, declared, "DASH · Stream", "Adaptive",
                        isAudio = false, isHls = false, isDash = true
                    )
            }
        }

        // Query hints are page-controlled. Do not let one turn an ordinary
        // image URL into a media candidate unless response evidence above
        // independently proved it.
        if (ext in imageExt) return null

        // MIME hints are case-insensitive and may carry parameters
        // (`VIDEO/MP4; charset=UTF-8`).
        val mimeHint = normalizeMime(queryParam(uri, "mime") ?: queryParam(uri, "type"))
        if (mimeHint != null) {
            when {
                mimeHint.startsWith("video/") ->
                    return Sniffed(url, mimeHint, "Video", "Original", isAudio = false, isHls = false)
                mimeHint.startsWith("audio/") ->
                    return Sniffed(url, mimeHint, "Audio", "Original", isAudio = true, isHls = false)
                mimeHint.contains("mpegurl") ->
                    return Sniffed(url, mimeHint, "HLS · Stream", "Adaptive", isAudio = false, isHls = true)
                mimeHint.contains("dash+xml") ->
                    return Sniffed(
                        url, mimeHint, "DASH · Stream", "Adaptive",
                        isAudio = false, isHls = false, isDash = true
                    )
                // `type=m3u8` / `type=mpd` is a format alias, not a MIME type;
                // fall through to the manifest-hint rules below.
            }
        }

        // Extension-less media endpoints: some CDNs serve HLS/DASH manifests or
        // direct media from paths like /manifest, /playlist, /media without a
        // file extension and without a mime query param. We only accept them
        // when the path/query carries a strong media signal — never on a bare
        // unknown URL, because false positives pollute the sheet.
        val hint = manifestHint(uri, path)
        if (hint != null) return hint
        return null
    }

    private fun youtube(uri: URI): Sniffed {
        val mime = queryParam(uri, "mime") ?: "video/mp4"
        val itag = queryParam(uri, "itag")?.toIntOrNull()
        val audio = mime.startsWith("audio/")
        // Drop the byte-range so the download fetches the whole stream.
        val stripped = stripParams(uri, setOf("range", "rn", "rbuf"))
        val height = heightForItag(itag)
        val (label, quality) = when {
            itag == 18 -> "360p · video + audio" to "360p"
            itag == 22 -> "720p · video + audio" to "720p"
            audio -> {
                val tier = itag?.let { audioItagBitrates[it] }
                if (tier != null) "Audio · ${tier.first}K · ${tier.second}" to "Audio"
                else "Audio only" to "Audio"
            }
            height > 0 -> "${height}p video only" to "${height}p"
            else -> "Video only" to "Original"
        }
        return Sniffed(stripped, mime, label, quality, audio, false)
    }

    private fun heightForItag(itag: Int?): Int = when (itag) {
        133, 160, 242, 278, 394, 395 -> 240
        134, 243, 396 -> 360
        135, 244, 397 -> 480
        136, 247, 298, 302, 398 -> 720
        137, 248, 299, 303, 399 -> 1080
        264, 271, 308, 400 -> 1440
        266, 313, 315, 401 -> 2160
        else -> 0
    }

    /**
     * Extension-less endpoint heuristic. Accepts only strong, unambiguous
     * signals: HLS/DASH manifest path tokens, or a `format` query param that
     * names a media container. A bare `/media` or `/video` path is NOT enough
     * on its own — too many APIs use those words for JSON endpoints.
     */
    private fun manifestHint(uri: URI, path: String): Sniffed? {
        val lowerPath = path.lowercase(Locale.US)
        val query = uri.rawQuery?.lowercase(Locale.US).orEmpty()

        val strongHls = lowerPath.contains("/hls/") ||
            query.contains("format=m3u8") ||
            query.contains("format=hls") ||
            query.contains("output=m3u8") ||
            query.contains("type=m3u8") ||
            Regex("""(^|[?&])[^=&]*=.*\.m3u8(\b|&|$)""").containsMatchIn(query) ||
            lowerPath.endsWith(".m3u8")
        if (strongHls) {
            return Sniffed(uri.toString(), "application/x-mpegURL", "HLS · Stream", "Adaptive", isAudio = false, isHls = true)
        }

        val strongDash = lowerPath.contains("/dash/") ||
            query.contains("format=mpd") ||
            query.contains("format=dash") ||
            query.contains("output=mpd") ||
            query.contains("type=mpd") ||
            Regex("""(^|[?&])[^=&]*=.*\.mpd(\b|&|$)""").containsMatchIn(query) ||
            lowerPath.endsWith(".mpd")
        if (strongDash) {
            return Sniffed(
                uri.toString(), "application/dash+xml", "DASH · Stream", "Adaptive",
                isAudio = false, isHls = false, isDash = true
            )
        }
        return null
    }

    /**
     * True for transport fragments that belong to a stream: HLS `.ts`, fMP4
     * `.m4s`, CMAF pieces, explicit `/seg-…`, `/chunk-…`, `/init-…` paths and
     * byte-range query windows. Full audio files (`.aac`, `.mp3`) are only
     * rejected when the path/query proves they are a segment.
     */
    private fun isSegment(uri: URI, path: String, ext: String): Boolean {
        if (ext in segmentExt) return true
        val lowerPath = path.lowercase(Locale.US)
        val query = uri.rawQuery?.lowercase(Locale.US).orEmpty()
        if (segmentPathTokens.any { lowerPath.contains(it) }) return true
        if (ext in audioExt && (
                lowerPath.contains("/seg") || lowerPath.contains("/chunk") ||
                    query.contains("range=") || query.contains("seg=") ||
                    query.contains("segment=") || query.contains("sq=")
                )
        ) {
            return true
        }
        return query.contains("range=") || query.contains("bytestart=") || query.contains("byteend=")
    }

    private fun extension(path: String): String =
        path.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.US)

    /** `VIDEO/MP4; charset=UTF-8` → `video/mp4`; rejects non-MIME text. */
    private fun normalizeMime(raw: String?): String? =
        raw?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.US)
            ?.takeIf { it.contains('/') && it.length <= 128 }

    private fun mimeForExtension(ext: String): String = when (ext) {
        "mp4" -> "video/mp4"
        "m4v" -> "video/x-m4v"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        else -> "application/octet-stream"
    }

    private fun hasAnyParam(uri: URI, vararg names: String): Boolean =
        names.any { name -> queryParam(uri, name) != null }

    private fun queryParam(uri: URI, name: String): String? {
        val query = uri.rawQuery ?: return null
        return query.split('&').firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    }

    /** Removes query parameters while preserving the original URL's escaping. */
    private fun stripParams(uri: URI, drop: Set<String>): String {
        val original = uri.toString()
        val query = uri.rawQuery ?: return original
        val parameters = query.split('&')
        val kept = parameters.filterNot { it.substringBefore('=') in drop }
        if (kept.size == parameters.size) return original

        val queryStart = original.indexOf('?')
        val queryEnd = queryStart + 1 + query.length
        return buildString {
            append(original, 0, queryStart)
            if (kept.isNotEmpty()) {
                append('?')
                append(kept.joinToString("&"))
            }
            append(original, queryEnd, original.length)
        }
    }
}
