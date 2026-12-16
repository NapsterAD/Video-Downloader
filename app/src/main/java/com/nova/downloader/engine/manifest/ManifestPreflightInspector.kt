package com.nova.downloader.engine.manifest

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.ManifestPreflight
import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.engine.dash.MpdParser
import com.nova.downloader.engine.hls.HlsPlaylistParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
open class ManifestPreflightInspector @Inject constructor(
    private val client: OkHttpClient
) {

    data class Result(val preflight: ManifestPreflight)
    private data class FetchedManifest(val body: String, val responseUrl: String)

    private val inspectClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    open suspend fun inspect(
        url: String,
        mimeType: String,
        headers: Map<String, String> = emptyMap(),
        requestData: MediaRequestData? = null
    ): Result? = withContext(Dispatchers.IO) {
        if (!UrlValidator.isSafe(url)) return@withContext null
        val kind = ManifestKind.from(mimeType, url) ?: return@withContext null
        val fetched = runCatching { fetchManifest(url, headers, url, requestData, true) }.getOrNull()
            ?: return@withContext Result(
                ManifestPreflight(ManifestPreflightState.MALFORMED, "Manifest could not be read")
            )
        val preflight = when (kind) {
            ManifestKind.HLS -> classifyHls(fetched, headers, url, requestData, depth = 0)
            ManifestKind.DASH -> classifyDash(fetched.body, fetched.responseUrl)
        }
        Result(preflight)
    }

    private suspend fun classifyHls(
        fetched: FetchedManifest,
        headers: Map<String, String>,
        sourceUrl: String,
        requestData: MediaRequestData?,
        depth: Int
    ): ManifestPreflight {
        val text = fetched.body.trimStart()
        if (!text.startsWith("#EXTM3U")) {
            return ManifestPreflight(ManifestPreflightState.MALFORMED, "Not an HLS playlist")
        }

        val keyTags = Regex("""#EXT-X-(?:SESSION-)?KEY:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { it.value }
            .toList()
        if (keyTags.any(::isDrmKeyTag)) {
            return ManifestPreflight(ManifestPreflightState.DRM_PROTECTED, "Protected HLS stream")
        }
        val methods = keyTags.mapNotNull { hlsAttribute(it, "METHOD") }
        if (methods.any { it.equals("SAMPLE-AES", true) || it.equals("SAMPLE-AES-CTR", true) }) {
            return ManifestPreflight(
                ManifestPreflightState.UNSUPPORTED_ENCRYPTION,
                "HLS SAMPLE-AES is not supported"
            )
        }
        if (methods.any { !it.equals("NONE", true) && !it.equals("AES-128", true) }) {
            return ManifestPreflight(ManifestPreflightState.UNSUPPORTED_ENCRYPTION, "Unsupported HLS encryption")
        }
        if (keyTags.any {
                hlsAttribute(it, "METHOD").equals("AES-128", true) &&
                    hlsAttribute(it, "URI").isNullOrBlank()
            }
        ) {
            return ManifestPreflight(ManifestPreflightState.MALFORMED, "HLS AES-128 key URI is missing")
        }
        if (hasUnresolvableExternalAudio(text, fetched.responseUrl)) {
            return ManifestPreflight(
                ManifestPreflightState.EXTERNAL_AUDIO_REQUIRED,
                "HLS alternate audio group could not be resolved"
            )
        }

        // A master playlist has neither EXTINF nor ENDLIST, so those omissions
        // cannot prove it is live. Follow the best declared variant (and paired
        // external audio playlist if present) using the final response URL.
        if (text.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            if (depth >= MAX_HLS_MASTER_DEPTH) {
                return ManifestPreflight(ManifestPreflightState.MALFORMED, "HLS master nesting is too deep")
            }
            val parsedMaster = runCatching {
                HlsPlaylistParser.parse(text, fetched.responseUrl)
            }.getOrNull()
            val variant = parsedMaster?.let { HlsPlaylistParser.bestVariant(it) }
                ?: return ManifestPreflight(
                    ManifestPreflightState.MALFORMED,
                    "HLS master has no usable variant"
                )
            if (!UrlValidator.isSafe(variant.url)) {
                return ManifestPreflight(ManifestPreflightState.MALFORMED, "HLS variant URL is unsafe")
            }
            val child = runCatching {
                fetchManifest(variant.url, headers, sourceUrl, requestData, includeMethodAndBody = false)
            }.getOrNull()
                ?: return ManifestPreflight(
                    ManifestPreflightState.MALFORMED,
                    "HLS variant could not be read"
                )
            val videoResult = classifyHls(child, headers, sourceUrl, requestData, depth + 1)
            if (videoResult.isBlocked) return videoResult
            val audioUrl = variant.audioUrl
            if (audioUrl != null) {
                if (!UrlValidator.isSafe(audioUrl)) {
                    return ManifestPreflight(
                        ManifestPreflightState.EXTERNAL_AUDIO_REQUIRED,
                        "HLS audio track URL is unsafe"
                    )
                }
                val audioChild = runCatching {
                    fetchManifest(audioUrl, headers, sourceUrl, requestData, includeMethodAndBody = false)
                }.getOrNull()
                    ?: return ManifestPreflight(
                        ManifestPreflightState.EXTERNAL_AUDIO_REQUIRED,
                        "HLS audio playlist could not be read"
                    )
                val audioResult = classifyHls(audioChild, headers, sourceUrl, requestData, depth + 1)
                if (audioResult.isBlocked) return audioResult
            }
            return videoResult
        }

        val hasSegments = Regex("""(?m)^#EXTINF\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (!hasSegments) {
            return ManifestPreflight(
                ManifestPreflightState.MALFORMED,
                "HLS playlist has no variants or segments"
            )
        }
        val hasEndList = text.contains("#EXT-X-ENDLIST", ignoreCase = true)
        // No ENDLIST in a media playlist is a strong live signal. A declared
        // VOD playlist is accepted for compatibility with imperfect origins.
        if (!hasEndList && !text.contains("#EXT-X-PLAYLIST-TYPE:VOD", ignoreCase = true)) {
            return ManifestPreflight(ManifestPreflightState.LIVE_STREAM, "Live HLS stream")
        }
        return ManifestPreflight(ManifestPreflightState.DOWNLOADABLE_VOD)
    }

    private fun classifyDash(body: String, responseUrl: String): ManifestPreflight {
        val text = body.trimStart()
        if (!Regex("""<MPD\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            return ManifestPreflight(ManifestPreflightState.MALFORMED, "Not a DASH MPD")
        }
        if (Regex("""<ContentProtection\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            return ManifestPreflight(ManifestPreflightState.DRM_PROTECTED, "Protected DASH stream")
        }
        val dynamic = Regex("""\btype\s*=\s*\"dynamic\"""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val minUpdate = Regex("""\bminimumUpdatePeriod\s*=\s*\"""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (dynamic || minUpdate) {
            return ManifestPreflight(ManifestPreflightState.LIVE_STREAM, "Live DASH stream")
        }
        val hasDownloadableRepresentation = runCatching {
            MpdParser.parse(text, responseUrl).representations.any {
                it.url != null || it.segments != null
            }
        }.getOrDefault(false)
        if (!hasDownloadableRepresentation) {
            return ManifestPreflight(
                ManifestPreflightState.MALFORMED,
                "DASH manifest has no downloadable representation"
            )
        }
        return ManifestPreflight(ManifestPreflightState.DOWNLOADABLE_VOD)
    }

    private fun hasUnresolvableExternalAudio(text: String, baseUrl: String): Boolean {
        val audioTags = Regex("""#EXT-X-MEDIA:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value }
            .filter { hlsAttribute(it, "TYPE").equals("AUDIO", true) }
            .toList()
        val referencedGroups = Regex("""#EXT-X-STREAM-INF:[^\r\n]*""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .mapNotNull { hlsAttribute(it.value, "AUDIO")?.takeIf(String::isNotBlank) }
            .toSet()
        if (referencedGroups.isEmpty()) return false
        return referencedGroups.any { group ->
            val renditions = audioTags.filter { hlsAttribute(it, "GROUP-ID") == group }
            if (renditions.isEmpty()) return@any true
            val hasMuxed = renditions.any { hlsAttribute(it, "URI").isNullOrBlank() }
            val hasSafeExternalUri = renditions.any { tag ->
                val rawUri = hlsAttribute(tag, "URI")
                !rawUri.isNullOrBlank() && UrlValidator.isSafe(HlsPlaylistParser.resolve(baseUrl, rawUri))
            }
            !hasMuxed && !hasSafeExternalUri
        }
    }

    private fun isDrmKeyTag(tag: String): Boolean {
        val uri = hlsAttribute(tag, "URI").orEmpty()
        val keyFormat = hlsAttribute(tag, "KEYFORMAT")
        return uri.startsWith("skd://", ignoreCase = true) ||
            (!keyFormat.isNullOrBlank() && !keyFormat.equals("identity", ignoreCase = true)) ||
            tag.contains("com.apple.streamingkeydelivery", ignoreCase = true)
    }

    private fun hlsAttribute(tag: String, name: String): String? {
        val attributes = tag.substringAfter(':', "")
        val match = Regex(
            """(?:^|,)\s*${Regex.escape(name)}\s*=\s*(?:\"([^\"]*)\"|([^,\s]*))""",
            RegexOption.IGNORE_CASE
        ).find(attributes) ?: return null
        return (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
    }

    private suspend fun fetchManifest(
        url: String,
        headers: Map<String, String>,
        sourceUrl: String,
        requestData: MediaRequestData?,
        includeMethodAndBody: Boolean
    ): FetchedManifest {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
            .apply {
                headers.forEach { (name, value) ->
                    if (name.isNotBlank() && value.isNotBlank()) header(name, value)
                }
            }
        MediaRequestReplay.apply(builder, url, sourceUrl, requestData, includeMethodAndBody)
        val request = builder.build()
        return awaitResponse(inspectClient.newCall(request)).use { response ->
            if (!response.isSuccessful) throw IOException("Manifest HTTP ${response.code}")
            val responseBody = response.body ?: throw IOException("Empty manifest")
            val source = responseBody.source()
            val buffer = Buffer()
            var total = 0L
            while (total <= MAX_BODY_BYTES) {
                val read = source.read(buffer, minOf(8_192L, MAX_BODY_BYTES + 1L - total))
                if (read == -1L) break
                total += read
            }
            if (total > MAX_BODY_BYTES) throw IOException("Manifest exceeds size limit")
            val body = buffer.readUtf8()
            FetchedManifest(body, response.request.url.toString())
        }
    }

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

    private enum class ManifestKind {
        HLS, DASH;
        companion object {
            fun from(mimeType: String, url: String): ManifestKind? {
                val mime = mimeType.lowercase()
                return when {
                    mime.contains("mpegurl") || mime.contains("application/vnd.apple") || url.contains(".m3u8", true) -> HLS
                    mime.contains("dash+xml") || url.endsWith(".mpd", true) || url.contains(".mpd?", true) -> DASH
                    else -> null
                }
            }
        }
    }

    private companion object {
        const val MAX_BODY_BYTES = 512L * 1024L
        const val MAX_HLS_MASTER_DEPTH = 3
    }
}
