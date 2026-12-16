package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.MediaRequestData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pre-download size estimation for every format the sheet offers.
 *
 * A HEAD probe tells the truth for direct files but lies for manifests — it
 * returns the *playlist's* byte size (250 B for an HLS master, seen live on a
 * pornhub card). This estimator understands the three transfer shapes:
 *
 *  - **HLS master** → pick the variant that matches the format's quality
 *    (RESOLUTION/BANDWIDTH) → fetch its media playlist → sum `#EXTINF`
 *    durations; size = duration × BANDWIDTH / 8. Exact when every segment
 *    declares `#EXT-X-BYTERANGE` (sum of ranges), otherwise flagged
 *    `exact = false` (the sheet renders "~").
 *  - **DASH MPD** → `mediaPresentationDuration` × the matching
 *    `Representation@bandwidth` / 8.
 *  - **Direct file** → `Range: bytes=0-0` proof (same contract as
 *    `CandidateProber`): a 206 `Content-Range` or a 200 `Content-Length`
 *    gives the authoritative total, `exact = true`.
 *
 * All network calls are bounded (10 s call timeout, 512 KB manifest cap,
 * 10 s read budget) and cached per URL+quality. Any failure returns `null` —
 * the sheet then simply shows no size, never a wrong one.
 */
@Singleton
open class MediaSizeEstimator @Inject constructor(
    private val client: OkHttpClient
) {

    /** [bytes] is the estimate; [exact] tells the UI whether to prefix "~". */
    data class Estimate(
        val bytes: Long,
        val exact: Boolean,
        val durationSec: Long = 0L
    )

    private val estimateClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Plain JVM LRU (access-ordered LinkedHashMap): the estimator is unit-
     * tested on the desktop JVM, where Android's `LruCache` is not available.
     */
    private val cache = object : LinkedHashMap<String, Estimate>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Estimate>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /** HLS media playlists can be long (live windows); 512 KB is plenty. */
    private val maxManifestBytes = 512 * 1024

    open suspend fun estimate(format: MediaFormat): Estimate? = withContext(Dispatchers.IO) {
        val key = "${format.quality}|${format.url}|${format.requestData.hashCode()}"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val result = runCatching {
            when {
                isHls(format) -> estimateHls(format)
                isDash(format) -> estimateDash(format)
                else -> estimateDirect(format.url, format.requestData)
            }
        }.getOrNull()
        if (result != null) synchronized(cache) { cache[key] = result }
        result
    }

    // --- HLS ---------------------------------------------------------------

    private fun isHls(format: MediaFormat): Boolean {
        val mime = format.mimeType.lowercase(Locale.ROOT)
        val path = format.url.substringBefore('?').lowercase(Locale.ROOT)
        return mime.contains("mpegurl") || path.endsWith(".m3u8") || path.endsWith(".m3u")
    }

    private data class Variant(val bandwidthBps: Long, val height: Int?, val url: String)

    private fun estimateHls(format: MediaFormat): Estimate? {
        val manifest = fetchText(format.url, format.url, format.requestData, true) ?: return null
        if (manifest.contains("#EXT-X-STREAM-INF")) {
            val variants = parseVariants(manifest, format.url)
            if (variants.isNotEmpty()) {
                val chosen = chooseVariant(variants, format.quality)
                val media = fetchText(chosen.url, format.url, format.requestData, false) ?: return null
                return estimateFromMediaPlaylist(media, chosen.bandwidthBps, format.quality)
            }
        }
        // The URL itself is a media playlist.
        return estimateFromMediaPlaylist(manifest, 0L, format.quality)
    }

    private fun parseVariants(manifest: String, baseUrl: String): List<Variant> {
        val base = baseUrl.toHttpUrlOrNull() ?: return emptyList()
        val variants = mutableListOf<Variant>()
        var pending: Pair<Long, Int?>? = null
        for (raw in manifest.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-STREAM-INF:") -> {
                    val attrs = line.substringAfter(':')
                    val bandwidth = Regex("""(?:AVERAGE-)?BANDWIDTH=(\d+)""")
                        .find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val height = Regex("""RESOLUTION=\d+x(\d+)""")
                        .find(attrs)?.groupValues?.get(1)?.toIntOrNull()
                    pending = bandwidth to height
                }
                line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                    base.resolve(line)?.let { resolved ->
                        variants += Variant(pending.first, pending.second, resolved.toString())
                    }
                    pending = null
                }
            }
        }
        return variants
    }

    private fun chooseVariant(variants: List<Variant>, quality: String): Variant {
        val targetHeight = Regex("""(\d{3,4})p""")
            .find(quality.lowercase(Locale.ROOT))?.groupValues?.get(1)?.toIntOrNull()
        if (targetHeight != null) {
            variants.firstOrNull { it.height == targetHeight }?.let { return it }
            variants.filter { it.height != null }
                .minByOrNull { kotlin.math.abs((it.height ?: 0) - targetHeight) }
                ?.let { return it }
        }
        return variants.maxByOrNull { it.bandwidthBps } ?: variants.first()
    }

    private fun estimateFromMediaPlaylist(
        media: String,
        variantBandwidthBps: Long,
        quality: String
    ): Estimate? {
        val durations = Regex("""#EXTINF:\s*([0-9.]+)""").findAll(media)
            .mapNotNull { it.groupValues[1].toDoubleOrNull() }
            .toList()
        val totalDuration = durations.sum()
        val byteRanges = Regex("""#EXT-X-BYTERANGE:\s*(\d+)""").findAll(media)
            .mapNotNull { it.groupValues[1].toLongOrNull() }
            .toList()

        // Exact when every segment declares its byte length.
        if (durations.isNotEmpty() && byteRanges.size >= durations.size) {
            return Estimate(
                bytes = byteRanges.sum(),
                exact = true,
                durationSec = totalDuration.toLong()
            )
        }
        if (totalDuration <= 0.0) return null

        val bitrateBps = when {
            variantBandwidthBps > 0 -> variantBandwidthBps
            media.contains("#EXT-X-BITRATE:") -> Regex("""#EXT-X-BITRATE:\s*(\d+)""")
                .findAll(media).lastOrNull()?.groupValues?.get(1)?.toLongOrNull()?.times(1000) ?: 0L
            else -> 0L
        }.takeIf { it > 0 } ?: fallbackBitrateBps(quality)

        return Estimate(
            bytes = (totalDuration * bitrateBps / 8).toLong(),
            exact = false,
            durationSec = totalDuration.toLong()
        )
    }

    /** Conservative ladder when a manifest states no bandwidth at all. */
    private fun fallbackBitrateBps(quality: String): Long {
        val height = Regex("""(\d{3,4})p""")
            .find(quality.lowercase(Locale.ROOT))?.groupValues?.get(1)?.toIntOrNull()
        val kbps = when {
            height == null -> 2_500L
            height >= 2160 -> 16_000L
            height >= 1440 -> 10_000L
            height >= 1080 -> 5_000L
            height >= 720 -> 2_800L
            height >= 480 -> 1_400L
            height >= 360 -> 900L
            else -> 600L
        }
        return kbps * 1000
    }

    // --- DASH --------------------------------------------------------------

    private fun isDash(format: MediaFormat): Boolean {
        val mime = format.mimeType.lowercase(Locale.ROOT)
        val path = format.url.substringBefore('?').lowercase(Locale.ROOT)
        return mime.contains("dash") || path.endsWith(".mpd")
    }

    private fun estimateDash(format: MediaFormat): Estimate? {
        val mpd = fetchText(format.url, format.url, format.requestData, true) ?: return null
        val durationSec = com.nova.downloader.engine.extraction.site.SiteParseSupport
            .isoDurationSeconds(
                Regex("""mediaPresentationDuration="([^"]+)"""")
                    .find(mpd)?.groupValues?.get(1)
            )
        if (durationSec <= 0) return null

        val reps = Regex("""<Representation[^>]*>""").findAll(mpd).mapNotNull { tag ->
            val bandwidth = Regex("""bandwidth="(\d+)"""")
                .find(tag.value)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            val height = Regex("""height="(\d+)"""")
                .find(tag.value)?.groupValues?.get(1)?.toIntOrNull()
            bandwidth to height
        }.toList()

        val targetHeight = Regex("""(\d{3,4})p""")
            .find(format.quality.lowercase(Locale.ROOT))?.groupValues?.get(1)?.toIntOrNull()
        val bandwidth = when {
            reps.isEmpty() -> Regex("""bandwidth="(\d+)"""")
                .findAll(mpd).mapNotNull { it.groupValues[1].toLongOrNull() }.maxOrNull()
            targetHeight != null ->
                reps.firstOrNull { it.second == targetHeight }?.first
                    ?: reps.maxByOrNull { it.first }?.first
            else -> reps.maxByOrNull { it.first }?.first
        } ?: return null
        if (bandwidth <= 0) return null

        return Estimate(
            bytes = durationSec * bandwidth / 8,
            exact = false,
            durationSec = durationSec
        )
    }

    // --- Direct files ------------------------------------------------------

    private fun estimateDirect(url: String, requestData: MediaRequestData?): Estimate? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
            // One byte through the same contract the download engine and the
            // probe use: 206 Content-Range is authoritative, 200 Length is
            // the server's own statement.
            .header("Range", "bytes=0-0")
        MediaRequestReplay.apply(builder, url, url, requestData, includeMethodAndBody = true)
        val request = builder.build()
        return runCatching {
            estimateClient.newCall(request).execute().use { response ->
                if (response.code >= 400) return@use null
                // A 200 error page (403-in-HTML, JSON "not found") must never
                // become the video's size: Vimeo served 842 B HTML for a
                // signed MP4 and the sheet printed it as "842 B".
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.startsWith("text/") || contentType.contains("json") ||
                    contentType.contains("html") || contentType.contains("xml")
                ) {
                    return@use null
                }
                val total = response.header("Content-Range")
                    ?.substringAfterLast('/', "")
                    ?.toLongOrNull()
                    ?: response.header("Content-Length")
                        ?.toLongOrNull()?.takeIf { response.code == 200 }
                // Sub-4 KB "videos" are stubs/error bodies, not media.
                total?.takeIf { it >= MIN_DIRECT_BYTES }?.let { Estimate(it, exact = true) }
            }
        }.getOrNull()
    }

    // --- HTTP --------------------------------------------------------------

    private companion object {
        const val MAX_CACHE_ENTRIES = 48

        /** Below this, a "video" is an error page or redirect stub. */
        const val MIN_DIRECT_BYTES = 4 * 1024L
    }

    private fun fetchText(
        url: String,
        sourceUrl: String,
        requestData: MediaRequestData?,
        includeMethodAndBody: Boolean
    ): String? = runCatching {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
        MediaRequestReplay.apply(builder, url, sourceUrl, requestData, includeMethodAndBody)
        val request = builder.build()
        estimateClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val stream = response.body?.byteStream() ?: return@use null
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            val deadline = System.currentTimeMillis() + 10_000
            while (total < maxManifestBytes && System.currentTimeMillis() < deadline) {
                val read = stream.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()
}
