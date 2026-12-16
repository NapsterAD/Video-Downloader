package com.nova.downloader.engine.hls

/**
 * Pure HLS (RFC 8216) playlist parsing — no I/O, unit-testable.
 *
 * Supports master playlists (variant selection by BANDWIDTH), media playlists
 * (EXTINF segments), EXT-X-MAP init segments, EXT-X-KEY AES-128 declarations
 * and EXT-X-MEDIA-SEQUENCE. Relative URIs are resolved against the playlist
 * URL.
 */
data class HlsAudioRendition(
    val groupId: String,
    val name: String,
    val language: String? = null,
    val uri: String? = null,
    val isDefault: Boolean = false,
    val autoSelect: Boolean = false
)

data class HlsVariant(
    val url: String,
    val bandwidth: Long,
    /** Pixel dimensions from `RESOLUTION=WxH`; 0 when the master omits them. */
    val width: Int = 0,
    val height: Int = 0,
    /** `CODECS="avc1.640028,mp4a.40.2"` when declared. */
    val codecs: String? = null,
    /** Declared `AUDIO="..."` group id from `#EXT-X-STREAM-INF`. */
    val audioGroupId: String? = null,
    /** Resolved external `#EXT-X-MEDIA:TYPE=AUDIO` playlist URI paired with [audioGroupId]. */
    val audioUrl: String? = null
)

/**
 * An `#EXT-X-KEY` declaration; it applies to every segment after it until the
 * next key line. `METHOD=NONE` clears the current key.
 */
data class HlsKey(val method: String, val url: String, val ivHex: String?)

data class HlsSegment(
    val url: String,
    val durationSeconds: Double,
    val key: HlsKey? = null,
    /**
     * EXT-X-BYTERANGE window: [start, end] inclusive. Only part of [url] is
     * this segment; downloading the whole object would duplicate media.
     */
    val rangeStart: Long? = null,
    val rangeEnd: Long? = null
)

data class HlsPlaylist(
    val variants: List<HlsVariant>,
    val segments: List<HlsSegment>,
    val initSegmentUrl: String?,
    val averageBandwidth: Long,
    /** First segment's media sequence number; drives the default AES IV. */
    val mediaSequence: Long = 0,
    /**
     * `EXT-X-MAP` BYTERANGE window (`BYTERANGE="length@offset"`). A manifest
     * that declares one means only that slice of the init resource belongs to
     * this playlist.
     */
    val initSegmentRangeStart: Long? = null,
    val initSegmentRangeEnd: Long? = null,
    /** Alternate audio renditions declared with `#EXT-X-MEDIA:TYPE=AUDIO`. */
    val audioRenditions: List<HlsAudioRendition> = emptyList()
) {
    val isMaster: Boolean get() = variants.isNotEmpty() && segments.isEmpty()

    val totalDurationSeconds: Double get() = segments.sumOf { it.durationSeconds }

    /** Rough size estimate used for the progress bar when no totals exist. */
    fun estimatedBytes(bandwidth: Long): Long {
        if (bandwidth <= 0L) return 0L
        return (totalDurationSeconds * bandwidth / 8.0).toLong()
    }
}

object HlsPlaylistParser {

    fun parse(content: String, baseUrl: String): HlsPlaylist {
        // Keep the battle-tested NOVA subset authoritative. Media3 is the
        // fallback for constructs the legacy parser cannot represent yet;
        // making it primary can erase byte-range/encryption semantics while
        // adapting its model back into NOVA's smaller one.
        val legacy = parseLegacy(content, baseUrl)
        if (legacy.isMaster || legacy.segments.isNotEmpty() || legacy.initSegmentUrl != null) {
            return legacy
        }
        return runCatching {
            com.nova.downloader.engine.manifest.Media3HlsParserAdapter.parse(content, baseUrl)
        }.getOrNull()?.takeIf { mapped ->
            mapped.isMaster || mapped.segments.isNotEmpty() || mapped.initSegmentUrl != null
        } ?: legacy
    }

    internal fun parseLegacy(content: String, baseUrl: String): HlsPlaylist {
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val variants = mutableListOf<HlsVariant>()
        val audioRenditions = mutableListOf<HlsAudioRendition>()
        val segments = mutableListOf<HlsSegment>()
        var initSegmentUrl: String? = null
        var initSegmentRangeStart: Long? = null
        var initSegmentRangeEnd: Long? = null
        var averageBandwidth = 0L
        var mediaSequence = 0L
        var currentKey: HlsKey? = null
        // Last end offset seen per absolute segment URL, for implicit BYTERANGE.
        val lastByteEnd = mutableMapOf<String, Long>()

        var index = 0
        var pendingBandwidth = -1L
        var pendingWidth = 0
        var pendingHeight = 0
        var pendingCodecs: String? = null
        var pendingAudioGroupId: String? = null
        while (index < lines.size) {
            val line = lines[index]
            when {
                line.startsWith("#EXT-X-MEDIA:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':', ""))
                    if (attrs["TYPE"].equals("AUDIO", ignoreCase = true)) {
                        val groupId = attrs["GROUP-ID"].orEmpty().trim()
                        if (groupId.isNotEmpty()) {
                            audioRenditions.add(
                                HlsAudioRendition(
                                    groupId = groupId,
                                    name = attrs["NAME"].orEmpty().trim(),
                                    language = attrs["LANGUAGE"]?.takeIf { it.isNotBlank() },
                                    uri = attrs["URI"]?.takeIf { it.isNotBlank() }?.let { resolve(baseUrl, it) },
                                    isDefault = attrs["DEFAULT"].equals("YES", ignoreCase = true),
                                    autoSelect = attrs["AUTOSELECT"].equals("YES", ignoreCase = true)
                                )
                            )
                        }
                    }
                }
                line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    pendingBandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: -1L
                    attrs["RESOLUTION"]?.let { resolution ->
                        val parts = resolution.lowercase().split('x')
                        pendingWidth = parts.getOrNull(0)?.toIntOrNull() ?: 0
                        pendingHeight = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    }
                    pendingCodecs = attrs["CODECS"]?.takeIf { it.isNotBlank() }
                    pendingAudioGroupId = attrs["AUDIO"]?.takeIf { it.isNotBlank() }
                }
                line.startsWith("#EXT-X-MAP") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    attrs["URI"]?.let { initSegmentUrl = resolve(baseUrl, it) }
                    // BYTERANGE="<length>[@<offset>]"; a missing offset means 0
                    // for an init segment (there is no previous slice of it).
                    attrs["BYTERANGE"]?.let { spec ->
                        val length = spec.substringBefore('@').trim().toLongOrNull()
                        val offset = spec.substringAfter('@', "").trim().toLongOrNull() ?: 0L
                        if (length != null && length > 0 && offset >= 0) {
                            initSegmentRangeStart = offset
                            initSegmentRangeEnd = offset + length - 1
                        }
                    }
                }
                line.startsWith("#EXT-X-KEY") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]
                    currentKey = when {
                        method.equals("NONE", ignoreCase = true) -> null
                        method != null && attrs["URI"] != null ->
                            HlsKey(method, resolve(baseUrl, attrs["URI"]!!), attrs["IV"])
                        else -> currentKey
                    }
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXTINF") -> {
                    val duration = line.substringAfter(':').substringBefore(',').toDoubleOrNull() ?: 0.0
                    // Next non-comment, non-directive line is the segment URI.
                    // An EXT-X-BYTERANGE between EXTINF and the URI applies to
                    // this segment: parse it inline (explicit offset, or the
                    // implicit continuation of the same resource).
                    var cursor = index + 1
                    var rangeLen: Long? = null
                    var rangeOff: Long? = null
                    while (cursor < lines.size && lines[cursor].startsWith("#")) {
                        if (lines[cursor].startsWith("#EXT-X-BYTERANGE")) {
                            val spec = lines[cursor].substringAfter(':').trim()
                            rangeLen = spec.substringBefore('@').trim().toLongOrNull()
                            rangeOff = spec.substringAfter('@', "").trim().toLongOrNull()
                        }
                        cursor++
                    }
                    if (cursor < lines.size) {
                        val segmentUrl = resolve(baseUrl, lines[cursor])
                        var rangeStart: Long? = null
                        var rangeEnd: Long? = null
                        if (rangeLen != null && rangeLen > 0) {
                            // RFC 8216: implicit offset = previous slice end + 1
                            // of the same resource (0 when none preceded it).
                            val start = rangeOff ?: ((lastByteEnd[segmentUrl] ?: -1L) + 1L)
                            rangeStart = start
                            rangeEnd = start + rangeLen - 1
                            lastByteEnd[segmentUrl] = rangeEnd
                        }
                        segments.add(
                            HlsSegment(segmentUrl, duration, currentKey, rangeStart, rangeEnd)
                        )
                        index = cursor
                    }
                }
                line.startsWith("#EXT-X-INDEPENDENT-SEGMENTS") -> Unit
                else -> {
                    if (!line.startsWith("#") && pendingBandwidth >= 0L) {
                        variants.add(
                            HlsVariant(
                                url = resolve(baseUrl, line),
                                bandwidth = pendingBandwidth,
                                width = pendingWidth,
                                height = pendingHeight,
                                codecs = pendingCodecs,
                                audioGroupId = pendingAudioGroupId
                            )
                        )
                        pendingBandwidth = -1L
                        pendingWidth = 0
                        pendingHeight = 0
                        pendingCodecs = null
                        pendingAudioGroupId = null
                    }
                }
            }
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                // BANDWIDTH may also appear as AVERAGE-BANDWIDTH for estimates.
                val attrs = parseAttributes(line.substringAfter(':'))
                attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull()?.let { averageBandwidth = it }
            }
            index++
        }

        val resolvedVariants = variants.map { variant ->
            val audioUrl = resolveAudioUrl(variant.audioGroupId, audioRenditions)
            if (audioUrl != null) variant.copy(audioUrl = audioUrl) else variant
        }

        return HlsPlaylist(
            variants = resolvedVariants,
            segments = segments,
            initSegmentUrl = initSegmentUrl,
            averageBandwidth = averageBandwidth,
            mediaSequence = mediaSequence,
            initSegmentRangeStart = initSegmentRangeStart,
            initSegmentRangeEnd = initSegmentRangeEnd,
            audioRenditions = audioRenditions
        )
    }

    private fun resolveAudioUrl(
        groupId: String?,
        renditions: List<HlsAudioRendition>
    ): String? {
        if (groupId.isNullOrBlank()) return null
        val group = renditions.filter { it.groupId == groupId }
        if (group.isEmpty()) return null
        // A URI-less default rendition carries audio muxed inside the video segments.
        if (group.any { it.isDefault && it.uri.isNullOrBlank() }) return null
        val external = group.filter { !it.uri.isNullOrBlank() }
        return (external.firstOrNull { it.isDefault }
            ?: external.firstOrNull { it.autoSelect }
            ?: external.firstOrNull())?.uri
    }

    /** Highest-bandwidth variant, or null for media playlists. */
    fun bestVariant(playlist: HlsPlaylist): HlsVariant? =
        playlist.variants.maxByOrNull { it.bandwidth }

    fun resolve(baseUrl: String, uri: String): String =
        runCatching { java.net.URI(baseUrl).resolve(uri.trim()).toString() }
            .getOrDefault(uri.trim())

    private fun parseAttributes(value: String): Map<String, String> = buildMap {
        var inQuotes = false
        var current = StringBuilder()
        val parts = mutableListOf<String>()
        for (ch in value) {
            when {
                ch == '"' -> { inQuotes = !inQuotes; current.append(ch) }
                ch == ',' && !inQuotes -> { parts.add(current.toString()); current = StringBuilder() }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) parts.add(current.toString())
        parts.forEach { part ->
            val key = part.substringBefore('=', "").trim()
            val raw = part.substringAfter('=', "").trim().trim('"')
            if (key.isNotEmpty()) put(key.uppercase(), raw)
        }
    }
}
