package com.nova.downloader.engine.downloader

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadTask
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * HTTP downloader with verified resume and parallel range transfers.
 *
 * It never appends to an unverified resource: a partial file is appended to only
 * after [ResumeValidator] accepts a 206 response whose range starts exactly at
 * the local length and whose resource identity matches the stored one.
 *
 * Fresh transfers with a known total of at least [PARALLEL_MIN_BYTES] are probed
 * with a one-byte Range request; servers that answer it correctly get the file
 * split into concurrent range downloads, each resumable through its own
 * sidecar file (`<name>.pN.part`). Everything else — small downloads, resumes,
 * range-unaware servers — runs the single-connection path unchanged.
 */
class HttpDownloadWorker @Inject constructor(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE
) {

    data class Result(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val etag: String?,
        val lastModified: String?,
        val completed: Boolean,
        /**
         * Non-null when the worker had to change the deliverable after the
         * coordinator picked the provisional name (e.g. HLS remuxed from .ts
         * to .mp4). The coordinator rewrites fileName/mime/destination to it.
         */
        val fileName: String? = null,
        val mimeType: String? = null
    )

    suspend fun download(
        task: DownloadTask,
        destination: File,
        allowedRoot: File,
        onProgress: suspend (bytes: Long, total: Long) -> Unit,
        onMeta: suspend (etag: String?, lastModified: String?, total: Long) -> Unit = { _, _, _ -> }
    ): Result = withContext(Dispatchers.IO) {
        require(UrlValidator.isSafe(task.resolvedUrl)) { "Unsafe download URL" }
        val target = destination.canonicalFile
        val root = allowedRoot.canonicalFile
        require(target.parentFile?.canonicalPath == root.canonicalPath) {
            "Destination escapes the selected folder"
        }

        val part = File(target.parentFile, "${target.name}.part")
        val plainGet = task.requestData?.method?.equals("GET", true) != false
        if (!plainGet && part.exists() && !part.delete()) {
            throw IOException("Cannot restart a non-GET media request")
        }
        if (plainGet && !part.exists() && task.totalBytes >= PARALLEL_MIN_BYTES) {
            probeRangeSupport(task)?.let { probe ->
                return@withContext downloadInRanges(task, target, probe, onProgress, onMeta)
            }
        }
        downloadSequentially(task, target, part, onProgress, onMeta)
    }

    // ------------------------------------------------------------------
    // Sequential path (single connection, verified resume)
    // ------------------------------------------------------------------

    private suspend fun downloadSequentially(
        task: DownloadTask,
        target: File,
        part: File,
        onProgress: suspend (Long, Long) -> Unit,
        onMeta: suspend (String?, String?, Long) -> Unit
    ): Result {
        var localBytes = if (part.exists()) part.length() else 0L
        var identity = ResumeValidator.Identity(task.etag, task.lastModified)
        var request = buildRequest(task, localBytes.takeIf { it > 0 && hasIdentity(identity) })

        var response = awaitResponse(client.newCall(request))

        var total = 0L
        var lastEtag: String? = null
        var lastModified: String? = null
        try {
            // (Integrity fix) A single response can legitimately end early
            // (206 partial ranges, flaky CDNs). Never publish a short file:
            // keep fetching the remaining ranges until the authoritative total
            // is reached, and fail loudly if the stream stalls.
            var passes = 0
            while (true) {
                passes++
                if (passes > MAX_STREAM_PASSES) {
                    throw IOException("Server delivered too many incomplete responses")
                }
                val bytesAtPassStart = localBytes

                // Validate every append — identity headers are optional, but a
                // 206 must still start exactly at our byte count and agree on
                // the total. Skipping this when the server omits ETag/
                // Last-Modified used to append an arbitrary range and corrupt
                // the file.
                if (localBytes > 0) {
                    val decision = ResumeValidator.decide(
                        ResumeValidator.Check(
                            httpCode = response.code,
                            contentRange = response.header("Content-Range"),
                            responseIdentity = identityOf(response),
                            storedIdentity = identity,
                            localBytes = localBytes,
                            expectedTotal = task.totalBytes
                        )
                    )
                    when (decision) {
                        is ResumeValidator.Decision.Append -> Unit
                        is ResumeValidator.Decision.Complete -> {
                            finalize(part, target)
                            return Result(localBytes, task.totalBytes, identity.etag, identity.lastModified, true)
                        }
                        is ResumeValidator.Decision.Restart -> {
                            response.close()
                            if (!part.delete() && part.exists()) throw IOException("Cannot discard unverified partial file")
                            localBytes = 0L
                            identity = ResumeValidator.Identity(null, null)
                            request = buildRequest(task, null)
                            response = awaitResponse(client.newCall(request))
                            continue
                        }
                        is ResumeValidator.Decision.Fail -> throw IOException(decision.reason)
                    }
                }

                if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
                rejectJunk(response)

                val body = response.body ?: throw IOException("Empty response body")
                // The response is authoritative when the task has no total: a
                // 206's Content-Range carries the full object length even
                // though the body is only one slice. Reading Content-Length
                // here would record the slice as the whole file.
                val rangeTotal = ResumeValidator.parseContentRange(response.header("Content-Range"))?.third
                // The response is authoritative. An extractor estimate can be
                // short (YouTube merged tiers used to carry only the video
                // size), which made the UI report 100% while bytes were still
                // arriving. Trust the server length whenever it states one.
                val serverTotal = rangeTotal?.takeIf { it > 0 }
                    ?: body.contentLength().takeIf { it > 0 }
                total = serverTotal
                    ?: task.totalBytes.takeIf { it > 0 }
                    ?: localBytes
                val freshIdentity = identityOf(response)
                lastEtag = freshIdentity.etag ?: lastEtag
                lastModified = freshIdentity.lastModified ?: lastModified
                onMeta(freshIdentity.etag, freshIdentity.lastModified, total)

                val append = localBytes > 0 && response.code == 206
                // (Integrity fix) A fresh 200 restarts the object: reset the
                // counter so the recorded bytes can never exceed the file.
                if (!append) localBytes = 0L

                FileOutputStream(part, append).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8 * 1024)
                        var lastEmit = 0L
                        try {
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                if (read > 0) {
                                    output.write(buffer, 0, read)
                                    localBytes += read
                                    coroutineContext.ensureActive()
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                                        lastEmit = now
                                        onProgress(localBytes, total)
                                    }
                                }
                            }
                        } finally {
                            output.flush()
                            // Persist the exact byte count even when cancelled, so a
                            // later resume requests the correct range.
                            onProgress(localBytes, total)
                        }
                    }
                }
                onProgress(localBytes, total)

                if (total > 0 && localBytes < total) {
                    if (localBytes == bytesAtPassStart) {
                        // No progress in this pass and still short: the server
                        // will not deliver the rest of the range.
                        throw IOException("Incomplete stream: $localBytes of $total bytes")
                    }
                    // Short response (e.g. a 206 range): fetch what is missing.
                    request = buildRequest(task, localBytes.takeIf { it > 0 })
                    response.close()
                    response = awaitResponse(client.newCall(request))
                    continue
                }
                break
            }
            finalize(part, target)
            return Result(
                localBytes,
                total,
                lastEtag ?: identity.etag,
                lastModified ?: identity.lastModified,
                true
            )
        } finally {
            response.close()
        }
    }

    // ------------------------------------------------------------------
    // Parallel range path
    // ------------------------------------------------------------------

    /** Server-confirmed facts from the "Range: bytes=0-0" probe. */
    private data class RangeProbe(val total: Long, val etag: String?, val lastModified: String?)

    /** One byte range of the resource and the sidecar file it streams into. */
    private data class PartSlice(val index: Int, val start: Long, val end: Long, val file: File) {
        val length: Long get() = end - start + 1
    }

    /** Thrown when a sidecar failed the resume gate and was deleted. */
    private class PartRestartException(reason: String) : IOException(reason)

    /** An HTML/error page instead of media is never worth retrying. */
    private class JunkResponseException : IOException(MediaResponseGuard.JUNK_MESSAGE)

    /**
     * Asks the server for one byte. A conforming "206 + bytes 0-0/<total>"
     * answer proves range support and reveals the authoritative total.
     */
    private suspend fun probeRangeSupport(task: DownloadTask): RangeProbe? {
        val request = buildRequest(task, null)
            .newBuilder()
            .header("Range", "bytes=0-0")
            .build()
        val call = client.newCall(request)
        return try {
            awaitResponse(call).use { response ->
                val range = ResumeValidator.parseContentRange(response.header("Content-Range"))
                if (response.code != 206 || range == null ||
                    range.first != 0L || range.second != 0L || range.third <= 0L
                ) {
                    return null
                }
                RangeProbe(range.third, response.header("ETag"), response.header("Last-Modified"))
            }
        } catch (e: IOException) {
            // Range support is optional; the sequential path has its own
            // error handling, so a failed probe just falls through to it.
            null
        }
    }

    private suspend fun downloadInRanges(
        task: DownloadTask,
        target: File,
        probe: RangeProbe,
        onProgress: suspend (Long, Long) -> Unit,
        onMeta: suspend (String?, String?, Long) -> Unit
    ): Result {
        val total = probe.total
        onMeta(probe.etag, probe.lastModified, total)

        val partCount = if (total >= PARALLEL_LARGE_BYTES) 6 else 4
        val partSize = (total + partCount - 1) / partCount
        val slices = (0 until partCount).map { index ->
            val start = index.toLong() * partSize
            val end = if (index == partCount - 1) total - 1 else (index + 1).toLong() * partSize - 1
            PartSlice(index, start, end, File(target.parentFile, "${target.name}.p$index.part"))
        }

        val storedIdentity = ResumeValidator.Identity(task.etag, task.lastModified)
        if (identityConflicts(storedIdentity, probe)) {
            // The resource changed since these sidecars were written: no local
            // byte is trustworthy, so every part restarts from its beginning.
            slices.forEach { slice -> if (slice.file.exists()) slice.file.delete() }
        }

        // Progress is the sum of all sidecar lengths, so a resumed transfer
        // starts reporting the bytes already on disk.
        val written = AtomicLong(slices.sumOf { sidecarBytes(it) })
        val progress = ProgressEmitter(onProgress)
        progress.emitNow(written.get(), total)

        coroutineScope {
            slices.forEach { slice ->
                async {
                    downloadSliceWithRetries(task, slice, total, storedIdentity, written, progress)
                }
            }
        }

        val part = File(target.parentFile, "${target.name}.part")
        concatenate(slices, part)
        finalize(part, target)
        onProgress(total, total)
        return Result(total, total, probe.etag, probe.lastModified, true)
    }

    private fun sidecarBytes(slice: PartSlice): Long =
        if (slice.file.exists()) slice.file.length() else 0L

    /** Up to [PART_ATTEMPTS] tries per range with linear backoff. */
    private suspend fun downloadSliceWithRetries(
        task: DownloadTask,
        slice: PartSlice,
        total: Long,
        storedIdentity: ResumeValidator.Identity,
        written: AtomicLong,
        progress: ProgressEmitter
    ) {
        var attempt = 0
        while (true) {
            attempt++
            try {
                downloadSliceAttempt(task, slice, total, storedIdentity, written, progress)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: JunkResponseException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= PART_ATTEMPTS) {
                    throw IOException("Range ${slice.index} failed after $attempt attempts: ${e.message}", e)
                }
                delay(PART_RETRY_BACKOFF_MS * attempt)
            }
        }
    }

    private suspend fun downloadSliceAttempt(
        task: DownloadTask,
        slice: PartSlice,
        total: Long,
        storedIdentity: ResumeValidator.Identity,
        written: AtomicLong,
        progress: ProgressEmitter
    ) {
        var existing = sidecarBytes(slice)
        if (existing > slice.length) {
            // A sidecar longer than its range cannot belong to this resource.
            deleteSidecar(slice)
            written.addAndGet(-existing)
            existing = 0L
        }
        if (existing == slice.length && hasIdentity(storedIdentity)) {
            // Complete sidecar from a previous run whose identity the probe
            // just re-confirmed (conflicting identities were wiped upfront):
            // no request needed — one wasted 416 round-trip avoided.
            return
        }

        val rangeStart = slice.start + existing
        val request = buildRequest(task, null)
            .newBuilder()
            .header("Range", "bytes=$rangeStart-${slice.end}")
            .build()
        awaitResponse(client.newCall(request)).use { response ->
            if (existing > 0L) {
                // The same gate as the sequential path: nothing is appended
                // to a sidecar unless the 206 range and identity check out.
                val decision = ResumeValidator.decide(
                    ResumeValidator.Check(
                        httpCode = response.code,
                        contentRange = response.header("Content-Range"),
                        responseIdentity = identityOf(response),
                        storedIdentity = storedIdentity,
                        localBytes = rangeStart,
                        expectedTotal = total
                    )
                )
                when (decision) {
                    is ResumeValidator.Decision.Append -> {
                        rejectJunk(response)
                        streamPart(response, slice, written, progress, total)
                    }
                    is ResumeValidator.Decision.Restart -> {
                        deleteSidecar(slice)
                        written.addAndGet(-existing)
                        throw PartRestartException(
                            "Range ${slice.index} restarts: local bytes failed verification"
                        )
                    }
                    is ResumeValidator.Decision.Complete -> Unit // range already fully present
                    is ResumeValidator.Decision.Fail -> throw IOException(decision.reason)
                }
            } else {
                if (response.code != 206) throw IOException("HTTP ${response.code} for range ${slice.index}")
                rejectJunk(response)
                val range = ResumeValidator.parseContentRange(response.header("Content-Range"))
                if (range == null || range.first != slice.start ||
                    range.second != slice.end || range.third != total
                ) {
                    throw IOException("Server answered the wrong range for part ${slice.index}")
                }
                streamPart(response, slice, written, progress, total)
            }
            if (slice.file.length() != slice.length) {
                // The stream ended before the range was complete: retry
                // rather than concatenating a short part.
                throw IOException("Part ${slice.index} ended early at ${slice.file.length()} bytes")
            }
        }
    }

    private suspend fun streamPart(
        response: Response,
        slice: PartSlice,
        written: AtomicLong,
        progress: ProgressEmitter,
        total: Long
    ) {
        val body = response.body ?: throw IOException("Empty response body for part ${slice.index}")
        FileOutputStream(slice.file, true).use { output ->
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read > 0) {
                        output.write(buffer, 0, read)
                        written.addAndGet(read.toLong())
                        progress.report(written.get(), total)
                    }
                }
            }
        }
    }

    private fun deleteSidecar(slice: PartSlice) {
        if (slice.file.exists() && !slice.file.delete()) {
            throw IOException("Cannot discard unverified sidecar ${slice.file.name}")
        }
    }

    /** Stitches the finished sidecars, in order, into the final .part file. */
    private fun concatenate(slices: List<PartSlice>, part: File) {
        FileOutputStream(part).use { output ->
            slices.forEach { slice ->
                slice.file.inputStream().use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            output.flush()
        }
        // Cancellation or failure may strike mid-concatenation; leftover
        // sidecars are re-downloaded by the next resume either way.
        slices.forEach { slice ->
            if (slice.file.exists() && !slice.file.delete()) {
                throw IOException("Cannot remove sidecar ${slice.file.name}")
            }
        }
    }

    /**
     * Progress reporting shared by the concurrent ranges: the sum of all
     * sidecar lengths, throttled so the UI/DB is not flooded.
     */
    private class ProgressEmitter(private val onProgress: suspend (bytes: Long, total: Long) -> Unit) {
        private val mutex = Mutex()
        private var lastEmit = 0L

        /** Bypasses throttling for the first report of already-present bytes. */
        suspend fun emitNow(bytes: Long, total: Long) {
            mutex.withLock {
                lastEmit = System.currentTimeMillis()
                onProgress(bytes, total)
            }
        }

        /** At most one emission per interval, whichever range gets there first. */
        suspend fun report(bytes: Long, total: Long) {
            val now = System.currentTimeMillis()
            mutex.withLock {
                if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                    lastEmit = now
                    onProgress(bytes, total)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Shared plumbing
    // ------------------------------------------------------------------

    private fun hasIdentity(identity: ResumeValidator.Identity) =
        !identity.etag.isNullOrBlank() || !identity.lastModified.isNullOrBlank()

    /** True when a stored identity and the probe's disagree on a shared field. */
    private fun identityConflicts(stored: ResumeValidator.Identity, probe: RangeProbe): Boolean {
        if (stored.etag != null && probe.etag != null && stored.etag != probe.etag) return true
        if (stored.lastModified != null && probe.lastModified != null &&
            stored.lastModified != probe.lastModified
        ) return true
        return false
    }

    /**
     * OkHttp's async [Call.enqueue] inside [suspendCancellableCoroutine]:
     * because the coroutine is *suspended* (not blocked in a socket read),
     * [kotlinx.coroutines.CancellableContinuation.invokeOnCancellation] runs
     * [Call.cancel] the instant the caller is cancelled — no internal
     * coroutines API, and unlike a blocking [Call.execute] a cancelled
     * transfer never outlives its caller waiting on the network.
     * Cancellation resumes the suspension as [CancellationException], never
     * as an [IOException], so it keeps propagating as cancellation.
     */
    private suspend fun awaitResponse(call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    // kotlin.Result: the worker's own Result type shadows it.
                    continuation.resumeWith(kotlin.Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(kotlin.Result.success(response))
                }
            })
            continuation.invokeOnCancellation { call.cancel() }
        }

    private fun buildRequest(task: DownloadTask, rangeFrom: Long?): Request =
        Request.Builder()
            .url(task.resolvedUrl)
            // Some CDNs reject requests without a browser User-Agent (HTTP 403).
            .header("User-Agent", HttpUserAgent.BROWSER)
            .apply { if (rangeFrom != null) header("Range", "bytes=$rangeFrom-") }
            // Page context (Referer/cookies) proves the request replays the
            // context in which the browser observed the media.
            .apply {
                pageContext.headersFor(task.resolvedUrl, task.pageUrl).forEach { (name, value) ->
                    header(name, value)
                }
            }
            .also {
                MediaRequestReplay.apply(
                    it,
                    requestUrl = task.resolvedUrl,
                    sourceUrl = task.sourceUrl,
                    data = task.requestData,
                    includeMethodAndBody = true
                )
            }
            .build()

    private fun identityOf(response: Response) = ResumeValidator.Identity(
        etag = response.header("ETag"),
        lastModified = response.header("Last-Modified")
    )

    /** A document content type proves the server answered with a page, not media. */
    private fun rejectJunk(response: Response) {
        if (MediaResponseGuard.isJunkContentType(response.header("Content-Type"))) {
            throw JunkResponseException()
        }
    }

    private fun finalize(part: File, target: File) {
        if (target.exists() && !target.delete()) throw IOException("Cannot replace existing file")
        if (!part.renameTo(target)) throw IOException("Cannot move temporary file into place")
    }

    private companion object {
        /** Fresh transfers at least this size are split into ranges. */
        const val PARALLEL_MIN_BYTES = 4L * 1024 * 1024

        /** Transfers at least this size use six instead of four ranges. */
        const val PARALLEL_LARGE_BYTES = 64L * 1024 * 1024

        const val PART_ATTEMPTS = 3
        const val PART_RETRY_BACKOFF_MS = 500L
        const val PROGRESS_INTERVAL_MS = 250L
        /** Hard cap on consecutive short responses before we give up. */
        const val MAX_STREAM_PASSES = 40
    }
}
