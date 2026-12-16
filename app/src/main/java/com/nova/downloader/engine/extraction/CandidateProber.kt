package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.engine.downloader.MediaResponseGuard
import com.nova.downloader.engine.downloader.ResumeValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject

/**
 * "Prove before you show" for network-sniffed candidates
 * (docs/SNAPTUBE_SNIFFER_DECODE.md, NOVA-native adoptable 1).
 *
 * SnapTube's WebViewClient does not just match URL patterns on sub-resources —
 * it proves the candidate before a download button appears. NOVA's honest
 * equivalent is this cheap one-byte probe: the exact request contract the
 * download engine already uses ([HttpUserAgent.BROWSER] plus
 * [PageContextHeaders] page context), with a `Range: bytes=0-0` header, so a
 * truthful answer costs the server one byte. The result feeds the options
 * sheet's size line and silently drops junk:
 *
 *  - `206` with a valid `Content-Range` (parsed by [ResumeValidator], the same
 *    gate the resume path trusts) → [ProbeResult.Verified] with the
 *    authoritative total. The sheet's size becomes real instead of absent.
 *  - `200` from a server that ignores Range → [ProbeResult.Verified] with
 *    `Content-Length`, when the server states one.
 *  - A document content type ([MediaResponseGuard]) → [ProbeResult.Junk]: the
 *    server answered with a login page or an expired link, so the candidate is
 *    removed from the sheet instead of wasting a download attempt.
 *  - Anything else (403, network failure, malformed range, no length) →
 *    [ProbeResult.Unverified]: the candidate stays, simply size-less.
 *
 * The class is [open] with an [open] [probe] so view-model tests can
 * substitute a fake; the default constructor argument on
 * `BrowserViewModel` keeps pre-probe call sites compiling unchanged.
 */
open class CandidateProber @Inject constructor(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE
) {

    /** Outcome of proving one sniffed URL. */
    sealed interface ProbeResult {
        /** Server proved the media and revealed its authoritative total bytes. */
        data class Verified(val totalBytes: Long) : ProbeResult

        /**
         * Nothing proved and nothing disproved. The candidate stays in the
         * sheet size-less; the download engine learns the real length from
         * the response headers as it always has.
         */
        data object Unverified : ProbeResult

        /** Server answered with a web page, not media (login wall, expired link). */
        data object Junk : ProbeResult

        /**
         * The server answered with a definitive rejection (401/403/404/410).
         * Unlike [Unverified] — which covers transient trouble — retrying is
         * pointless: the same request with the same headers just failed. The
         * grab pipeline reports this honestly instead of enqueueing a task
         * that is guaranteed to fail (live case: a dead GCS sample URL
         * produced a "Download started" banner and a doomed queue row).
         */
        data class Rejected(val code: Int) : ProbeResult
    }

    /** Result of proving an otherwise-unclassifiable trusted DOM/player URL. */
    sealed interface MediaProbeResult {
        data class Verified(val mimeType: String, val totalBytes: Long?) : MediaProbeResult
        data object Unverified : MediaProbeResult
        data object Junk : MediaProbeResult
        data class Rejected(val code: Int) : MediaProbeResult
    }

    /**
     * Proves [url] with a one-byte range request. The request replays the
     * same header contract as the download engine (User-Agent + page
     * context for [referer]), runs on [Dispatchers.IO], never throws — any
     * failure is [ProbeResult.Unverified] — and the underlying call is
     * cancelled with the calling coroutine.
     */
    open suspend fun probe(url: String, referer: String?): ProbeResult =
        probeInternal(url, referer, null)

    open suspend fun probe(
        url: String,
        referer: String?,
        requestData: MediaRequestData?
    ): ProbeResult = if (requestData == null) {
        // Preserve the two-argument seam used by existing test doubles.
        probe(url, referer)
    } else {
        probeInternal(url, referer, requestData)
    }

    private suspend fun probeInternal(
        url: String,
        referer: String?,
        requestData: MediaRequestData?
    ): ProbeResult =
        withContext(Dispatchers.IO) {
            runCatching { probeAsync(url, referer, requestData) }
                .getOrDefault(ProbeResult.Unverified)
        }

    /**
     * Bounded 4 KiB verification for extensionless trusted observations. It
     * accepts only a media/manifest Content-Type or a known container signature;
     * arbitrary API/HTML responses never enter the download sheet.
     */
    open suspend fun probeMedia(
        url: String,
        referer: String?,
        requestData: MediaRequestData? = null
    ): MediaProbeResult = withContext(Dispatchers.IO) {
        runCatching { probeMediaAsync(url, referer, requestData) }
            .getOrDefault(MediaProbeResult.Unverified)
    }

    /**
     * OkHttp's async [Call.enqueue] inside [suspendCancellableCoroutine]:
     * because the coroutine is *suspended* (not blocked in a socket read),
     * [kotlinx.coroutines.CancellableContinuation.invokeOnCancellation] runs
     * [Call.cancel] the instant the caller is cancelled — no internal
     * coroutines API, and unlike a blocking [Call.execute] the cancelled
     * probe never outlives its caller waiting on the network.
     */
    private suspend fun probeAsync(
        url: String,
        referer: String?,
        requestData: MediaRequestData?
    ): ProbeResult {
        val request = requestBuilder(url, referer, requestData, "bytes=0-0").build()
        val call = client.newCall(request)
        val response = suspendCancellableCoroutine { continuation ->
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(Result.success(response))
                }
            })
            continuation.invokeOnCancellation { call.cancel() }
        }
        return response.use { classify(it) }
    }

    private suspend fun probeMediaAsync(
        url: String,
        referer: String?,
        requestData: MediaRequestData?
    ): MediaProbeResult {
        val range = if (requestData?.method?.equals("GET", true) != false) "bytes=0-4095" else null
        val response = await(client.newCall(requestBuilder(url, referer, requestData, range).build()))
        return response.use {
            when (it.code) {
                401, 403, 404, 410 -> MediaProbeResult.Rejected(it.code)
                !in 200..299 -> MediaProbeResult.Unverified
                else -> {
                    val rawType = it.header("Content-Type")
                    if (MediaResponseGuard.isJunkContentType(rawType)) return@use MediaProbeResult.Junk
                    val body = runCatching { it.peekBody(MAX_SNIFF_BYTES).bytes() }.getOrDefault(ByteArray(0))
                    val mime = mediaMime(rawType, body) ?: return@use MediaProbeResult.Unverified
                    MediaProbeResult.Verified(mime, totalBytes(it))
                }
            }
        }
    }

    private fun requestBuilder(
        url: String,
        referer: String?,
        requestData: MediaRequestData?,
        range: String?
    ): Request.Builder = Request.Builder()
        .url(url)
        .header("User-Agent", HttpUserAgent.BROWSER)
        .apply { if (range != null) header("Range", range) }
        .apply {
            pageContext.headersFor(url, referer).forEach { (name, value) -> header(name, value) }
        }
        .also { MediaRequestReplay.apply(it, url, url, requestData, includeMethodAndBody = true) }

    private suspend fun await(call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(Result.success(response))
                }
            })
            continuation.invokeOnCancellation { call.cancel() }
        }

    private fun mediaMime(rawType: String?, bytes: ByteArray): String? {
        val contentType = rawType?.substringBefore(';')?.trim()?.lowercase()
        if (contentType != null && MediaUrlClassifier.classifyByMime(contentType) != null) return contentType
        if (bytes.size >= 12 && bytes.copyOfRange(4, 8).contentEquals("ftyp".encodeToByteArray())) {
            val brand = bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII).lowercase()
            return when {
                brand.startsWith("m4a") -> "audio/mp4"
                brand.startsWith("3gp") -> "video/3gpp"
                brand.startsWith("3g2") -> "video/3gpp2"
                else -> "video/mp4"
            }
        }
        if (bytes.size >= 4 && bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()
        ) {
            val ebmlHeader = bytes.take(256).toByteArray()
                .toString(Charsets.ISO_8859_1)
                .lowercase()
            return if ("matroska" in ebmlHeader) "video/x-matroska" else "video/webm"
        }
        val prefix = bytes.take(512).toByteArray().toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (prefix.startsWith("#EXTM3U", true)) return "application/x-mpegURL"
        if (prefix.startsWith("<MPD", true) || prefix.contains("<MPD ", true)) return "application/dash+xml"
        if (bytes.size >= 4 && bytes.copyOfRange(0, 4).contentEquals("OggS".encodeToByteArray())) {
            val oggHeader = bytes.take(256).toByteArray().toString(Charsets.ISO_8859_1)
            return when {
                "OpusHead" in oggHeader -> "audio/opus"
                "theora" in oggHeader.lowercase() -> "video/ogg"
                else -> "audio/ogg"
            }
        }
        if (bytes.size >= 3 && bytes.copyOfRange(0, 3).contentEquals("FLV".encodeToByteArray())) return "video/x-flv"
        if (bytes.size >= 4 && bytes.copyOfRange(0, 4).contentEquals("fLaC".encodeToByteArray())) return "audio/flac"
        if (bytes.size >= 3 && bytes.copyOfRange(0, 3).contentEquals("ID3".encodeToByteArray())) return "audio/mpeg"
        if (bytes.size >= 12 && bytes.copyOfRange(0, 4).contentEquals("RIFF".encodeToByteArray())) {
            return when (bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII)) {
                "WAVE" -> "audio/wav"
                "AVI " -> "video/x-msvideo"
                else -> null
            }
        }
        if (bytes.size >= 4 && bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
            bytes[2] == 0x01.toByte() && bytes[3] == 0xBA.toByte()
        ) return "video/mpeg"
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xF6) == 0xF0) {
            return "audio/aac"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0) {
            return "audio/mpeg"
        }
        return null
    }

    private fun totalBytes(response: Response): Long? {
        val range = ResumeValidator.parseContentRange(response.header("Content-Range"))
        return range?.third?.takeIf { it > 0L }
            ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun classify(response: Response): ProbeResult = when (response.code) {
        206 -> {
            // A junk page can answer 206 (HttpDownloadWorker's resume path
            // rejects the same shape).
            if (MediaResponseGuard.isJunkContentType(response.header("Content-Type"))) {
                ProbeResult.Junk
            } else {
                val range = ResumeValidator.parseContentRange(response.header("Content-Range"))
                if (range != null && range.first == 0L && range.second == 0L && range.third > 0L) {
                    ProbeResult.Verified(range.third)
                } else {
                    ProbeResult.Unverified // 206 without a usable range
                }
            }
        }
        200 -> {
            if (MediaResponseGuard.isJunkContentType(response.header("Content-Type"))) {
                ProbeResult.Junk
            } else {
                // Range ignored, but a stated Content-Length is still a
                // usable total.
                response.header("Content-Length")?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?.let { ProbeResult.Verified(it) }
                    ?: ProbeResult.Unverified
            }
        }
        // Definitive rejection: the same request the download worker would
        // send just bounced. Retrying cannot succeed; report it, don't queue it.
        401, 403, 404, 410 -> ProbeResult.Rejected(response.code)
        else -> ProbeResult.Unverified
    }

    private companion object {
        const val MAX_SNIFF_BYTES = 4_096L
    }
}
