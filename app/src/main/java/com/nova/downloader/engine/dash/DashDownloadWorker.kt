package com.nova.downloader.engine.dash

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.download.fetchInPlaylistOrder
import com.nova.downloader.engine.downloader.HttpDownloadWorker
import com.nova.downloader.engine.downloader.MediaResponseGuard
import com.nova.downloader.engine.muxer.AvMuxer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject

/**
 * DASH entry point. Single-file MPD representations delegate to the verified
 * HTTP worker (Range/206 handling stays identical); segmented ones
 * (SegmentTemplate/SegmentList) download the best video representation's
 * segments — plus the best audio track when the manifest has one — and merge
 * both with the platform muxer. A failed merge fails the task instead of
 * saving a broken file.
 */
class DashDownloadWorker @Inject constructor(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE,
    private val httpWorker: HttpDownloadWorker,
    private val muxer: AvMuxer
) {

    suspend fun download(
        task: DownloadTask,
        destination: File,
        allowedRoot: File,
        onProgress: suspend (bytes: Long, total: Long) -> Unit,
        onMeta: suspend (etag: String?, lastModified: String?, total: Long) -> Unit = { _, _, _ -> }
    ): HttpDownloadWorker.Result = withContext(Dispatchers.IO) {
        val mpdUrl = task.resolvedUrl
        require(UrlValidator.isSafe(mpdUrl)) { "Unsafe download URL" }
        val target = destination.canonicalFile
        val root = allowedRoot.canonicalFile
        require(target.parentFile?.canonicalPath == root.canonicalPath) {
            "Destination escapes the selected folder"
        }

        val fetchedManifest = fetchText(mpdUrl, task)
        // Relative BaseURL/SegmentTemplate/SegmentList references belong to
        // the URL that actually served the MPD. Signed manifest endpoints
        // commonly redirect into a session-specific CDN directory; resolving
        // against the original request would fetch every child from the wrong
        // path.
        val mpd = MpdParser.parse(fetchedManifest.body, fetchedManifest.responseUrl)
        if (fetchedManifest.body.contains("<ContentProtection", ignoreCase = true)) {
            throw IOException("Protected DASH stream (DRM) is not supported")
        }
        if (Regex("""\btype\s*=\s*"dynamic"""", RegexOption.IGNORE_CASE).containsMatchIn(fetchedManifest.body) ||
            Regex("""\bminimumUpdatePeriod\s*=\s*"""", RegexOption.IGNORE_CASE).containsMatchIn(fetchedManifest.body)
        ) {
            throw IOException("Live DASH stream is not supported")
        }
        val video = mpd.bestVideo()
            ?: throw IOException("DASH manifest has no video representation")
        if (video.url != null) {
            httpWorker.download(
                task = task.copy(resolvedUrl = video.url),
                destination = destination,
                allowedRoot = allowedRoot,
                onProgress = onProgress,
                onMeta = onMeta
            )
        } else {
            downloadSegments(task, target, video, mpd.bestAudio(), onProgress, onMeta)
        }
    }

    /**
     * Segmented transfer: init + media segments appended into one part file per
     * track, then merged (video+audio) or renamed (video only). Media segments
     * use bounded concurrent fetches while the output remains strictly ordered.
     * Segment byte totals are unknown up front, so progress reports the running
     * sum.
     */
    private suspend fun downloadSegments(
        task: DownloadTask,
        target: File,
        video: MpdRepresentation,
        audio: MpdRepresentation?,
        onProgress: suspend (Long, Long) -> Unit,
        onMeta: suspend (String?, String?, Long) -> Unit
    ): HttpDownloadWorker.Result {
        val videoSegments = video.segments
            ?: throw IOException("DASH manifest has no derivable video segment list")
        onMeta(null, null, 0L)

        val videoPart = File(target.parentFile, "${target.name}.video.part")
        val audioPart = File(target.parentFile, "${target.name}.audio.part")
        // Segmented transfers restart from scratch (same policy as HLS).
        videoPart.delete()
        audioPart.delete()

        var written = 0L
        try {
            FileOutputStream(videoPart).use { output ->
                videoSegments.initUrl?.let { url ->
                    val bytes = fetchBytesWithRetry(task, url)
                    output.write(bytes)
                    written += bytes.size.toLong()
                    coroutineContext.ensureActive()
                }
                fetchInPlaylistOrder(
                    items = videoSegments.urls,
                    concurrency = SEGMENT_CONCURRENCY,
                    fetch = { url -> fetchBytesWithRetry(task, url) },
                    consume = { bytes ->
                        output.write(bytes)
                        written += bytes.size.toLong()
                        onProgress(written, 0L)
                    }
                )
            }
            if (audio != null) {
                val audioSegments = audio.segments
                FileOutputStream(audioPart).use { output ->
                    when {
                        audioSegments != null -> {
                            audioSegments.initUrl?.let { url ->
                                val bytes = fetchBytesWithRetry(task, url)
                                output.write(bytes)
                                written += bytes.size.toLong()
                                coroutineContext.ensureActive()
                            }
                            fetchInPlaylistOrder(
                                items = audioSegments.urls,
                                concurrency = SEGMENT_CONCURRENCY,
                                fetch = { url -> fetchBytesWithRetry(task, url) },
                                consume = { bytes ->
                                    output.write(bytes)
                                    written += bytes.size.toLong()
                                    onProgress(written, 0L)
                                }
                            )
                        }
                        audio.url != null -> {
                            val bytes = fetchBytesWithRetry(task, audio.url)
                            output.write(bytes)
                            written += bytes.size.toLong()
                        }
                        else -> throw IOException("DASH audio representation has no URL or segments")
                    }
                }
            }
        } catch (e: Exception) {
            // A failed segmented transfer restarts from scratch next time, so
            // it must not leave partial tracks in the downloads folder.
            videoPart.delete()
            audioPart.delete()
            throw e
        }
        onProgress(written, written)

        if (audio != null) {
            val error = muxer.merge(videoPart.path, audioPart.path, target.path)
            if (error != null) {
                videoPart.delete()
                audioPart.delete()
                target.delete()
                throw IOException("Audio track merge failed: $error")
            }
            videoPart.delete()
            audioPart.delete()
        } else {
            if (target.exists() && !target.delete()) throw IOException("Cannot replace existing file")
            if (!videoPart.renameTo(target)) throw IOException("Cannot move temporary file into place")
        }
        return HttpDownloadWorker.Result(
            downloadedBytes = written,
            // Segment byte totals are unknown up front; the finished file
            // size is the authoritative total recorded in Room/Library.
            totalBytes = written,
            etag = null,
            lastModified = null,
            completed = true
        )
    }

    /** Up to [SEGMENT_ATTEMPTS] tries per URL with linear backoff. */
    private suspend fun fetchBytesWithRetry(task: DownloadTask, url: String): ByteArray {
        var attempt = 0
        while (true) {
            attempt++
            try {
                return fetchBytes(url, task)
            } catch (e: CancellationException) {
                throw e
            } catch (e: JunkResponseException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= SEGMENT_ATTEMPTS) {
                    throw IOException("Segment $url failed after $attempt attempts: ${e.message}", e)
                }
                delay(SEGMENT_RETRY_BACKOFF_MS * attempt)
            }
        }
    }

    /** Full-body GET: the whole segment is buffered so retries cannot double-append. */
    private suspend fun fetchBytes(url: String, task: DownloadTask): ByteArray {
        val request = requestFor(url, task)
        return awaitResponse(client.newCall(request)).use { response ->
            if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
            rejectJunk(response)
            val body = response.body ?: throw IOException("Empty segment body")
            body.bytes()
        }
    }

    private data class FetchedManifest(val body: String, val responseUrl: String)

    private suspend fun fetchText(url: String, task: DownloadTask): FetchedManifest {
        val request = requestFor(url, task)
        return awaitResponse(client.newCall(request)).use { response ->
            if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
            rejectJunk(response)
            val body = response.body ?: throw IOException("Empty manifest body")
            FetchedManifest(body.string(), response.request.url.toString())
        }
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
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(Result.success(response))
                }
            })
            continuation.invokeOnCancellation { call.cancel() }
        }

    /** Every engine request carries the browser UA and the page context. */
    private fun requestFor(url: String, task: DownloadTask): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
        pageContext.headersFor(url, task.pageUrl).forEach { (name, value) ->
            builder.header(name, value)
        }
        MediaRequestReplay.apply(
            builder,
            requestUrl = url,
            sourceUrl = task.sourceUrl,
            data = task.requestData,
            includeMethodAndBody = url == task.resolvedUrl || url == task.sourceUrl
        )
        return builder.build()
    }

    /** A document content type proves the server answered with a page, not media. */
    private fun rejectJunk(response: Response) {
        if (MediaResponseGuard.isJunkContentType(response.header("Content-Type"))) {
            throw JunkResponseException()
        }
    }

    /** An HTML/error page instead of media is never worth retrying. */
    private class JunkResponseException : IOException(MediaResponseGuard.JUNK_MESSAGE)

    private companion object {
        const val SEGMENT_ATTEMPTS = 3
        const val SEGMENT_RETRY_BACKOFF_MS = 500L
        const val SEGMENT_CONCURRENCY = 4
    }
}
