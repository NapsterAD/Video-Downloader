package com.nova.downloader.engine.hls

import java.io.IOException

/**
 * Last-line HLS safety checks at the download boundary.
 *
 * UI preflight improves feedback, but it is asynchronous and must never be
 * the only protection against publishing a live snapshot or encrypted bytes.
 */
internal object HlsManifestGuard {

    fun requireSupportedVod(body: String) {
        val text = body.trimStart()
        if (!text.startsWith("#EXTM3U")) throw IOException("Malformed HLS playlist")

        val keyTags = Regex("""#EXT-X-(?:SESSION-)?KEY:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { it.value }
            .toList()
        keyTags.forEach { tag ->
            val method = attribute(tag, "METHOD").orEmpty()
            val uri = attribute(tag, "URI").orEmpty()
            val keyFormat = attribute(tag, "KEYFORMAT")
            if (uri.startsWith("skd://", ignoreCase = true) ||
                (!keyFormat.isNullOrBlank() && !keyFormat.equals("identity", true)) ||
                tag.contains("com.apple.streamingkeydelivery", ignoreCase = true)
            ) {
                throw IOException("Protected HLS stream (DRM) is not supported")
            }
            if (method.isNotBlank() &&
                !method.equals("NONE", true) &&
                !method.equals("AES-128", true)
            ) {
                throw IOException("Unsupported HLS key method: $method")
            }
            if (method.equals("AES-128", true) && uri.isBlank()) {
                throw IOException("Malformed HLS AES-128 key declaration")
            }
        }

        if (hasUnresolvableExternalAudio(text)) {
            throw IOException("HLS alternate audio group is missing or unsafe")
        }

        val isMaster = text.contains("#EXT-X-STREAM-INF", ignoreCase = true)
        if (isMaster) return
        val hasSegments = Regex("""(?m)^#EXTINF\s*:""", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)
        if (!hasSegments) throw IOException("HLS playlist has no variants or segments")
        if (!text.contains("#EXT-X-ENDLIST", ignoreCase = true) &&
            !text.contains("#EXT-X-PLAYLIST-TYPE:VOD", ignoreCase = true)
        ) {
            throw IOException("Live HLS stream is not supported")
        }
    }

    private fun hasUnresolvableExternalAudio(text: String): Boolean {
        val audioTags = Regex("""#EXT-X-MEDIA:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { it.value }
            .filter { attribute(it, "TYPE").equals("AUDIO", true) }
            .toList()
        val groups = Regex("""#EXT-X-STREAM-INF:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .mapNotNull { attribute(it.value, "AUDIO")?.takeIf(String::isNotBlank) }
            .toSet()
        if (groups.isEmpty()) return false
        return groups.any { group ->
            val renditions = audioTags.filter { attribute(it, "GROUP-ID") == group }
            if (renditions.isEmpty()) return@any true
            val hasMuxed = renditions.any { attribute(it, "URI").isNullOrBlank() }
            val hasExternalUri = renditions.any { !attribute(it, "URI").isNullOrBlank() }
            !hasMuxed && !hasExternalUri
        }
    }

    private fun attribute(tag: String, name: String): String? {
        val match = Regex(
            """(?:^|,)\s*${Regex.escape(name)}\s*=\s*(?:\"([^\"]*)\"|([^,\s]*))""",
            RegexOption.IGNORE_CASE
        ).find(tag.substringAfter(':', "")) ?: return null
        return (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
    }
}
