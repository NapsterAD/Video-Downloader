package com.nova.downloader.engine.dash

import java.util.Locale
import kotlin.math.ceil

/**
 * DASH (MPD) parsing: single-file representations (a `<BaseURL>` body) and
 * segmented ones (SegmentTemplate / SegmentList on the AdaptationSet or the
 * Representation), with every URL resolved against the manifest URL.
 *
 * Regex-based on purpose — no XML dependency, pure JVM, unit-testable. Only
 * the subset real CDN manifests use is supported, and anything not derivable
 * (e.g. a SegmentTemplate without a period duration) yields null segments
 * rather than a guessed URL list.
 */
data class MpdSegmentList(val initUrl: String?, val urls: List<String>)

data class MpdRepresentation(
    /** Track role in the output file: "video" or "audio". */
    val contentType: String,
    /** Download URL of a single-file representation, otherwise null. */
    val url: String?,
    /** Segment URLs of a segmented representation, otherwise null. */
    val segments: MpdSegmentList?,
    val bandwidth: Long
)

data class Mpd(
    val representations: List<MpdRepresentation>
) {
    /** Highest-bandwidth video representation that can actually be downloaded. */
    fun bestVideo(): MpdRepresentation? =
        representations
            .filter { it.contentType == VIDEO && (it.url != null || it.segments != null) }
            .maxByOrNull { it.bandwidth }

    /** Highest-bandwidth audio representation that can actually be downloaded. */
    fun bestAudio(): MpdRepresentation? =
        representations
            .filter { it.contentType == AUDIO && (it.url != null || it.segments != null) }
            .maxByOrNull { it.bandwidth }

    private companion object {
        const val VIDEO = "video"
        const val AUDIO = "audio"
    }
}

object MpdParser {

    private val periodTag = Regex(
        """<Period\b([^>]*?)(/>|>(.*?)</Period\s*>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val adaptationSetTag = Regex(
        """<AdaptationSet\b([^>]*?)(/>|>(.*?)</AdaptationSet\s*>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val representationTag = Regex(
        """<Representation\b([^>]*?)(/>|>(.*?)</Representation\s*>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val segmentTemplateTag = Regex(
        """<SegmentTemplate\b([^>]*?)(/>|>(.*?)</SegmentTemplate\s*>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val segmentListTag = Regex(
        """<SegmentList\b[^>]*?>(.*?)</SegmentList\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val initializationTag = Regex(
        """<Initialization\b([^>]*?)/>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val segmentUrlTag = Regex(
        """<SegmentURL\b([^>]*?)/>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val baseUrlTag = Regex("""<BaseURL>\s*([^<]+?)\s*</BaseURL>""", RegexOption.IGNORE_CASE)
    private val segmentedMarkers = Regex(
        "<SegmentTemplate|<SegmentList",
        RegexOption.IGNORE_CASE
    )
    private val mpdOpenTag = Regex("""<MPD\b([^>]*)>""", RegexOption.IGNORE_CASE)

    /**
     * Parses the manifest into its representations. AdaptationSets with no
     * recognizable content type (text, subtitles, unknown) are skipped.
     */
    fun parse(mpd: String, mpdUrl: String): Mpd {
        // Preserve NOVA's tested download model first. Media3 is a fallback
        // for advanced manifests (for example SegmentTimeline) only when the
        // legacy subset produced no downloadable representation.
        val legacy = parseLegacy(mpd, mpdUrl)
        if (legacy.representations.any { it.url != null || it.segments != null }) {
            return legacy
        }
        return runCatching {
            com.nova.downloader.engine.manifest.Media3DashParserAdapter.parse(mpd, mpdUrl)
        }.getOrNull()?.takeIf { mapped ->
            mapped.representations.any { it.url != null || it.segments != null }
        } ?: legacy
    }

    internal fun parseLegacy(mpd: String, mpdUrl: String): Mpd {
        val representations = mutableListOf<MpdRepresentation>()
        val mpdDuration = parseDurationSeconds(
            mpdOpenTag.find(mpd)?.groupValues?.get(1)?.let { attr(it, "mediaPresentationDuration") }
        )
        val periods = periodTag.findAll(mpd).toList()
        val bodies: List<Pair<String, Double?>> =
            if (periods.isEmpty()) listOf(mpd to mpdDuration)
            else periods.map { match ->
                match.groupValues[2] to (
                    parseDurationSeconds(attr(match.groupValues[1], "duration")) ?: mpdDuration
                    )
            }

        bodies.forEach { (body, duration) ->
            adaptationSetTag.findAll(body).forEach { setMatch ->
                val setAttrs = setMatch.groupValues[1]
                val setBody = setMatch.groupValues[3]
                val contentType = adaptationContentType(setAttrs) ?: return@forEach
                val setTemplateAttrs = segmentTemplateTag.find(setBody)?.groupValues?.get(1)
                val setListBody = segmentListTag.find(setBody)?.groupValues?.get(1)
                representationTag.findAll(setBody).forEach { repMatch ->
                    val repAttrs = repMatch.groupValues[1]
                    representations += representation(
                        mpdUrl = mpdUrl,
                        periodDuration = duration,
                        id = attr(repAttrs, "id") ?: "",
                        bandwidth = attr(repAttrs, "bandwidth")?.toLongOrNull() ?: 0L,
                        repBody = repMatch.groupValues[3],
                        setTemplateAttrs = setTemplateAttrs,
                        setListBody = setListBody,
                        contentType = contentType
                    )
                }
            }
        }
        return Mpd(representations)
    }

    /**
     * Returns the download URL of the highest-bandwidth single-file
     * representation, or null when the MPD is segmented or has no BaseURL.
     */
    fun singleFileUrl(mpd: String, mpdUrl: String): String? {
        if (segmentedMarkers.containsMatchIn(mpd)) return null
        return parse(mpd, mpdUrl).representations
            .filter { it.url != null }
            .maxByOrNull { it.bandwidth }
            ?.url
    }

    /** One parsed representation, single-file or segmented. */
    private fun representation(
        mpdUrl: String,
        periodDuration: Double?,
        id: String,
        bandwidth: Long,
        repBody: String,
        setTemplateAttrs: String?,
        setListBody: String?,
        contentType: String
    ): MpdRepresentation {
        baseUrlTag.find(repBody)?.groupValues?.get(1)?.trim()?.let { baseUrl ->
            // Single-file representation: the body is a <BaseURL>.
            return MpdRepresentation(contentType, resolveUrl(mpdUrl, baseUrl), null, bandwidth)
        }
        val repTemplateAttrs = segmentTemplateTag.find(repBody)?.groupValues?.get(1)
        val repListBody = segmentListTag.find(repBody)?.groupValues?.get(1)
        val segments = when {
            repTemplateAttrs != null ->
                templateSegments(repTemplateAttrs, id, bandwidth, periodDuration, mpdUrl)
            setTemplateAttrs != null ->
                templateSegments(setTemplateAttrs, id, bandwidth, periodDuration, mpdUrl)
            repListBody != null -> listSegments(repListBody, mpdUrl)
            setListBody != null -> listSegments(setListBody, mpdUrl)
            else -> null
        }
        return MpdRepresentation(contentType, null, segments, bandwidth)
    }

    /**
     * SegmentTemplate expansion. Substitutes `$RepresentationID$`,
     * `$Bandwidth`, `$Number$` (plain integer) and `$$` escapes; the segment
     * count is ceil(period seconds × timescale / duration). Without a
     * derivable count the representation gets null segments.
     */
    private fun templateSegments(
        templateAttrs: String,
        representationId: String,
        bandwidth: Long,
        periodDurationSeconds: Double?,
        mpdUrl: String
    ): MpdSegmentList? {
        val media = attr(templateAttrs, "media") ?: return null
        val duration = attr(templateAttrs, "duration")?.toDoubleOrNull() ?: 0.0
        val timescale = attr(templateAttrs, "timescale")?.toDoubleOrNull() ?: 1.0
        val startNumber = attr(templateAttrs, "startNumber")?.toLongOrNull() ?: 1L
        if (duration <= 0.0 || periodDurationSeconds == null || periodDurationSeconds <= 0.0) {
            // Segment count is not derivable — refuse instead of guessing.
            return null
        }
        val count = ceil(periodDurationSeconds * timescale / duration)
            .toLong()
            .coerceAtLeast(1L)
        val initUrl = attr(templateAttrs, "initialization")?.let {
            resolveUrl(mpdUrl, substitute(it, representationId, bandwidth, null))
        }
        val urls = (0 until count).map { offset ->
            resolveUrl(mpdUrl, substitute(media, representationId, bandwidth, startNumber + offset))
        }
        return MpdSegmentList(initUrl, urls)
    }

    /** SegmentList expansion: `<Initialization sourceURL>` + `<SegmentURL media>` children. */
    private fun listSegments(body: String, mpdUrl: String): MpdSegmentList? {
        val initUrl = initializationTag.find(body)?.groupValues?.get(1)
            ?.let { attr(it, "sourceURL") }
            ?.let { resolveUrl(mpdUrl, it) }
        val urls = segmentUrlTag.findAll(body).mapNotNull { match ->
            attr(match.groupValues[1], "media")?.let { resolveUrl(mpdUrl, it) }
        }.toList()
        if (initUrl == null && urls.isEmpty()) return null
        return MpdSegmentList(initUrl, urls)
    }

    /**
     * Substitutes the DASH identifiers in a template URL. `$$` is a literal
     * dollar sign and is protected first, so an escaped identifier never
     * renders as a substitution; `$Number$` renders as a plain integer. The
     * NUL placeholder cannot occur in XML, so it survives intact.
     */
    private fun substitute(template: String, representationId: String, bandwidth: Long, number: Long?): String =
        template
            .replace("$$", "\u0000")
            .replace("${'$'}RepresentationID${'$'}", representationId)
            .replace("${'$'}Bandwidth${'$'}", bandwidth.toString())
            .replace("${'$'}Number${'$'}", number?.toString() ?: "")
            .replace("\u0000", "$")

    /** AdaptationSet contentType, or the video/audio role derived from its mimeType. */
    private fun adaptationContentType(setAttrs: String): String? {
        attr(setAttrs, "contentType")?.trim()?.lowercase(Locale.US)?.let { type ->
            if (type == "video" || type == "audio") return type
        }
        val mime = attr(setAttrs, "mimeType")?.trim()?.lowercase(Locale.US) ?: return null
        return when {
            mime.startsWith("video/") -> "video"
            mime.startsWith("audio/") -> "audio"
            else -> null
        }
    }

    /** "PT12.0S", "PT1M30S", "PT0H1M30.5S", "P1D" -> seconds; null when absent/invalid. */
    fun parseDurationSeconds(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        val match = Regex(
            """P(?:(\d+(?:\.\d+)?)D)?(?:T(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?)?"""
        ).matchEntire(value.trim()) ?: return null
        val days = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val hours = match.groupValues[2].toDoubleOrNull() ?: 0.0
        val minutes = match.groupValues[3].toDoubleOrNull() ?: 0.0
        val seconds = match.groupValues[4].toDoubleOrNull() ?: 0.0
        val total = days * 86400.0 + hours * 3600.0 + minutes * 60.0 + seconds
        return total.takeIf { it > 0.0 }
    }

    private fun resolveUrl(baseUrl: String, uri: String): String =
        runCatching { java.net.URI(baseUrl).resolve(uri.trim()).toString() }
            .getOrDefault(uri.trim())

    /** XML attribute value; names never partially match longer attribute names. */
    private fun attr(attrs: String, name: String): String? =
        Regex("""(?<![A-Za-z0-9_.-])${Regex.escape(name)}\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(attrs)?.groupValues?.get(1)?.trim()
}
