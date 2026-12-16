package com.nova.downloader.engine.hls

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaRequestData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads an HLS master playlist once and exposes its variants as individual
 * quality choices. The download engine already selects the highest-bandwidth
 * variant on its own; this inspector exists so the *sheet* can show
 * "1080p / 720p / 480p" instead of a single opaque "Adaptive" row, and so a
 * user can pick a lower tier for a slow connection.
 *
 * Bounded by design: 512 KB body cap, 10 s call budget, one fetch per request
 * context per minute, and a hard failure returns `null`.
 */
@Singleton
open class HlsManifestInspector @Inject constructor(
    private val client: OkHttpClient
) {

    data class Inspection(
        val isMaster: Boolean,
        val variants: List<HlsVariant>,
        /** An `#EXT-X-KEY` other than `METHOD=NONE` is present. */
        val hasKey: Boolean,
        /** Optional human title published through `EXT-X-SESSION-DATA`. */
        val title: String? = null
    )

    private val inspectClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private data class CacheKey(
        val url: String,
        val headers: Map<String, String>,
        val requestData: MediaRequestData?
    )
    private data class CacheEntry(val at: Long, val value: Inspection)
    private data class FetchedManifest(val body: String, val responseUrl: String)

    private val cache = object : LinkedHashMap<CacheKey, CacheEntry>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /**
     * [headers] should be the page-context headers (Referer/cookies) captured
     * by the browser. Only the fields the engine already replays are used.
     */
    open suspend fun inspect(
        url: String,
        headers: Map<String, String> = emptyMap(),
        requestData: MediaRequestData? = null
    ): Inspection? = withContext(Dispatchers.IO) {
        if (!UrlValidator.isSafe(url)) return@withContext null
        val key = CacheKey(url, headers.toMap(), requestData)
        val cached = synchronized(cache) { cache[key] }
        if (cached != null && System.currentTimeMillis() - cached.at < CACHE_TTL_MS) {
            return@withContext cached.value
        }

        val (body, responseUrl) = runCatching { fetch(url, key.headers, key.requestData) }.getOrNull()
            ?: return@withContext null
        if (!body.trimStart().startsWith("#EXTM3U")) return@withContext null

        val playlist = runCatching { HlsPlaylistParser.parse(body, responseUrl) }.getOrNull()
            ?: return@withContext null
        val variants = playlist.variants
            .filter { UrlValidator.isSafe(it.url) }
            .distinctBy { it.url }
            .sortedWith(
                compareByDescending<HlsVariant> { it.height }
                    .thenByDescending { it.bandwidth }
            )
        val inspection = Inspection(
            isMaster = playlist.isMaster,
            variants = variants,
            hasKey = Regex("""#EXT-X-KEY:[^\n]*METHOD=(?!NONE)""", RegexOption.IGNORE_CASE)
                .containsMatchIn(body),
            title = HlsManifestMetadata.title(body)
        )
        synchronized(cache) { cache[key] = CacheEntry(System.currentTimeMillis(), inspection) }
        inspection
    }

    private suspend fun fetch(
        url: String,
        headers: Map<String, String>,
        requestData: MediaRequestData?
    ): FetchedManifest {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
            .apply {
                headers.forEach { (name, value) ->
                    if (name.isNotBlank() && value.isNotBlank()) header(name, value)
                }
            }
        MediaRequestReplay.apply(builder, url, url, requestData, includeMethodAndBody = true)
        val request = builder.build()
        val call = inspectClient.newCall(request)
        val response = awaitResponse(call)
        return response.use {
            if (!it.isSuccessful) throw IOException("HLS manifest HTTP ${it.code}")
            FetchedManifest(it.peekBody(MAX_BODY_BYTES).string(), it.request.url.toString())
        }
    }

    /**
     * Same cancellation contract as the download workers: the coroutine is
     * suspended, and cancellation calls [Call.cancel] immediately instead of
     * leaving a blocking socket read behind.
     */
    private suspend fun awaitResponse(call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) continuation.resume(response) else response.close()
                }
            })
            continuation.invokeOnCancellation { call.cancel() }
        }

    private companion object {
        const val MAX_BODY_BYTES = 512L * 1024L
        const val MAX_CACHE_ENTRIES = 32
        const val CACHE_TTL_MS = 60_000L
    }
}

/** Optional master-playlist metadata. HLS does not require a title, but some
 * publishers expose one through EXT-X-SESSION-DATA. Accept only DATA-ID values
 * that explicitly identify title/name metadata; unrelated analytics/session
 * values must never become a download name. */
internal object HlsManifestMetadata {
    private val attribute = Regex("""([A-Z0-9-]+)=(\"(?:[^\"\\]|\\.)*\"|[^,]*)""", RegexOption.IGNORE_CASE)

    fun title(body: String): String? {
        body.lineSequence()
            .filter { it.startsWith("#EXT-X-SESSION-DATA:", ignoreCase = true) }
            .forEach { line ->
                val attributes = attribute.findAll(line.substringAfter(':'))
                    .associate { match ->
                        match.groupValues[1].uppercase() to unquote(match.groupValues[2])
                    }
                val dataId = attributes["DATA-ID"].orEmpty().lowercase()
                val namesTitle = dataId.contains("title") ||
                    dataId == "name" || dataId.endsWith(".name")
                if (!namesTitle) return@forEach
                val value = attributes["VALUE"]
                    ?.filterNot { it.isISOControl() }
                    ?.trim()
                    ?.take(256)
                    ?.takeIf { it.isNotBlank() }
                if (value != null) return value
            }
        return null
    }

    private fun unquote(value: String): String {
        val clean = value.trim()
        if (clean.length < 2 || clean.first() != '"' || clean.last() != '"') return clean
        return clean.substring(1, clean.length - 1)
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}
