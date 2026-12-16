@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.nova.downloader.engine.manifest

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.dash.manifest.AdaptationSet
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.dash.manifest.Representation
import androidx.media3.exoplayer.dash.manifest.SegmentBase
import com.nova.downloader.engine.dash.Mpd
import com.nova.downloader.engine.dash.MpdRepresentation
import com.nova.downloader.engine.dash.MpdSegmentList
import java.io.ByteArrayInputStream

/**
 * Media3-backed DASH parser adapter. Maps Media3 DASH manifest to NOVA's
 * internal [Mpd] model. Parser/model adapter only.
 */
object Media3DashParserAdapter {

    fun parse(mpd: String, mpdUrl: String): Mpd {
        val parser = DashManifestParser()
        val manifest = ByteArrayInputStream(mpd.toByteArray(Charsets.UTF_8)).use { input ->
            parser.parse(Uri.parse(mpdUrl), input)
        }
        return mapManifest(manifest)
    }

    fun parseManifest(mpd: String, mpdUrl: String): DashManifest {
        val parser = DashManifestParser()
        return ByteArrayInputStream(mpd.toByteArray(Charsets.UTF_8)).use { input ->
            parser.parse(Uri.parse(mpdUrl), input)
        }
    }

    private fun mapManifest(manifest: DashManifest): Mpd {
        val reps = mutableListOf<MpdRepresentation>()
        val periodCount = manifest.periodCount
        for (p in 0 until periodCount) {
            val period = manifest.getPeriod(p)
            val periodDurationUs = manifest.getPeriodDurationUs(p)
            period.adaptationSets.forEach { adaptationSet ->
                val contentType = contentType(adaptationSet)
                adaptationSet.representations.forEach { representation ->
                    reps += mapRepresentation(representation, contentType, periodDurationUs)
                }
            }
        }
        return Mpd(reps)
    }

    private fun contentType(adaptationSet: AdaptationSet): String {
        return when (adaptationSet.type) {
            androidx.media3.common.C.TRACK_TYPE_VIDEO -> "video"
            androidx.media3.common.C.TRACK_TYPE_AUDIO -> "audio"
            else -> adaptationSet.representations.firstOrNull()?.format?.sampleMimeType
                ?.substringBefore('/') ?: "unknown"
        }
    }

    private fun mapRepresentation(
        representation: Representation,
        contentType: String,
        periodDurationUs: Long
    ): MpdRepresentation {
        val bandwidth = representation.format.bitrate.toLong().coerceAtLeast(0L)
        val baseUrls = representation.baseUrls
        val singleUrl = if (baseUrls.isNotEmpty()) baseUrls.first().url else null

        val index = representation.getIndex()
        if (index == null) {
            return MpdRepresentation(contentType, singleUrl, null, bandwidth)
        }

        val segmentCount = runCatching { index.getSegmentCount(periodDurationUs) }.getOrNull() ?: -1
        if (segmentCount <= 0 || segmentCount > MAX_SEGMENTS) {
            // An indexed representation is not equivalent to its BaseURL:
            // that URL is commonly only a directory. Unknown/hostile counts
            // remain non-downloadable so callers can fall back safely.
            return MpdRepresentation(contentType, null, null, bandwidth)
        }

        val firstSegmentNum = runCatching { index.getFirstSegmentNum() }.getOrDefault(0L)
        val initialization = representation.initializationUri
        if (initialization != null && !isWholeResource(initialization.start, initialization.length)) {
            return MpdRepresentation(contentType, null, null, bandwidth)
        }
        val initUrl = initialization?.resolveUriString(representation.baseUrls.firstOrNull()?.url ?: "")
            ?: representation.baseUrls.firstOrNull()?.let { base ->
                initialization?.resolveUriString(base.url)
            }

        val urls = ArrayList<String>(segmentCount.toInt())
        var n = firstSegmentNum
        val end = firstSegmentNum + segmentCount
        while (n < end) {
            val rUri = runCatching { index.getSegmentUrl(n) }.getOrNull()
            if (rUri != null && !isWholeResource(rUri.start, rUri.length)) {
                return MpdRepresentation(contentType, null, null, bandwidth)
            }
            val resolved = rUri?.resolveUriString(representation.baseUrls.firstOrNull()?.url ?: "")
            if (resolved != null) urls += resolved
            n++
        }

        val segments = MpdSegmentList(initUrl = initUrl, urls = urls)
        return MpdRepresentation(
            contentType = contentType,
            url = singleUrl?.takeIf { urls.isEmpty() },
            segments = segments.takeIf { it.urls.isNotEmpty() || it.initUrl != null },
            bandwidth = bandwidth
        )
    }

    private fun isWholeResource(start: Long, length: Long): Boolean =
        start == 0L && length == C.LENGTH_UNSET.toLong()

    private const val MAX_SEGMENTS = 10_000L
}
