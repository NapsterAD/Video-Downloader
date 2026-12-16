package com.nova.downloader.engine.hls

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MediaRequestReplay
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.download.fetchInPlaylistOrder
import com.nova.downloader.engine.downloader.HttpDownloadWorker
import com.nova.downloader.engine.downloader.MediaResponseGuard
import com.nova.downloader.engine.downloader.ResumeValidator
import com.nova.downloader.engine.muxer.AvMuxer
import kotlinx.coroutines.Dispatchers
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
 * Native HLS downloader: fetches the manifest, picks the highest-bandwidth
 * variant, then downloads every segment (decrypting AES-128 ones) into a
 * single MPEG-TS file. When the platform muxer supports the codec set the
 * finished stream is re-containered to MP4 and the .mp4 becomes the
 * deliverable; otherwise the honest .ts file is kept.
 *
 * Segments are fetched in bounded batches and appended in playlist order.
 * Resume strategy: HLS transfers restart from scratch (the .part file is
 * discarded) — the segment list is cheap to re-fetch and this avoids
 * cross-segment corruption when the playlist rotates.
 */
class HlsDownloadWorker @Inject constructor(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders = PageContextHeaders.NONE,
    private val muxer: AvMuxer
) {

    suspend fun download(
        task: DownloadTask,
        destination: File,
        allowedRoot: File,
        onProgress: suspend (bytes: Long, total: Long) -> Unit,
        onMeta: suspend (etag: String?, lastModified: String?, total: Long) -> Unit = { _, _, _ -> }
    ): HttpDownloadWorker.Result = withContext(Dispatchers.IO) {
        require(UrlValidator.isSafe(task.resolvedUrl)) { "Unsafe download URL" }
        val target = destination.canonicalFile
        val root = allowedRoot.canonicalFile
        require(target.parentFile?.canonicalPath == root.canonicalPath) {
            "Destination escapes the selected folder"
        }

        val initialManifest = fetchText(task.resolvedUrl, task)
        HlsManifestGuard.requireSupportedVod(initialManifest.body)
        var playlist = HlsPlaylistParser.parse(initialManifest.body, initialManifest.responseUrl)
        var bandwidth = playlist.averageBandwidth
        var resolvedAudioManifestUrl: String? = task.audioUrl?.takeIf { UrlValidator.isSafe(it) }
        if (playlist.isMaster) {
            val best = HlsPlaylistParser.bestVariant(playlist)
                ?: throw IOException("Empty HLS master playlist")
            if (resolvedAudioManifestUrl == null) {
                resolvedAudioManifestUrl = best.audioUrl?.takeIf { UrlValidator.isSafe(it) }
            }
            val mediaManifest = fetchText(best.url, task)
            HlsManifestGuard.requireSupportedVod(mediaManifest.body)
            bandwidth = bandwidth.takeIf { it > 0 } ?: best.bandwidth
            playlist = HlsPlaylistParser.parse(mediaManifest.body, mediaManifest.responseUrl)
        }
        validateMediaPlaylist(playlist)

        val audioResolution = resolvedAudioManifestUrl?.let { resolveMediaPlaylist(it, task) }
        val videoEstimate = playlist.estimatedBytes(bandwidth)
        val audioEstimate = audioResolution?.let { (audioPl, audioBw) -> audioPl.estimatedBytes(audioBw) } ?: 0L
        val combinedEstimate = (videoEstimate + audioEstimate).coerceAtLeast(0L)
        onMeta(null, null, combinedEstimate)

        val part = File(target.parentFile, "${target.name}.part")
        val audioPart = File(target.parentFile, "${target.name}.audio.part")
        deleteTempFile(part)
        deleteTempFile(audioPart)

        try {
            var audioWritten = 0L
            val videoWritten = downloadMediaPlaylist(
                playlist = playlist,
                task = task,
                destinationPart = part,
                onWritten = { bytes -> onProgress(bytes, combinedEstimate) }
            )

            if (audioResolution == null) {
                onProgress(videoWritten, combinedEstimate)
                return@withContext remuxOrFinalize(part, target, videoWritten)
            }

            audioWritten = downloadMediaPlaylist(
                playlist = audioResolution.playlist,
                task = task,
                destinationPart = audioPart,
                onWritten = { bytes -> onProgress(videoWritten + bytes, combinedEstimate) }
            )
            onProgress(videoWritten + audioWritten, combinedEstimate)

            val baseName = target.name.substringBeforeLast('.', target.name)
            val mp4 = File(target.parentFile, "$baseName.mp4")
            val mergeError = muxer.merge(part.path, audioPart.path, mp4.path)
            if (mergeError != null) {
                mp4.delete()
                throw IOException("HLS split audio/video merge failed: $mergeError")
            }
            deleteTempFile(part)
            deleteTempFile(audioPart)
            val finalBytes = mp4.length().takeIf { it > 0L } ?: (videoWritten + audioWritten)
            HttpDownloadWorker.Result(
                downloadedBytes = finalBytes,
                totalBytes = finalBytes,
                etag = null,
                lastModified = null,
                completed = true,
                fileName = mp4.name,
                mimeType = "video/mp4"
            )
        } finally {
            part.delete()
            audioPart.delete()
        }
    }

    private data class ResolvedMediaPlaylist(
        val playlist: HlsPlaylist,
        val bandwidth: Long
    )

    private suspend fun resolveMediaPlaylist(
        url: String,
        task: DownloadTask
    ): ResolvedMediaPlaylist {
        require(UrlValidator.isSafe(url)) { "Unsafe HLS audio URL" }
        val manifest = fetchText(url, task)
        HlsManifestGuard.requireSupportedVod(manifest.body)
        var parsed = HlsPlaylistParser.parse(manifest.body, manifest.responseUrl)
        var bw = parsed.averageBandwidth
        if (parsed.isMaster) {
            val best = HlsPlaylistParser.bestVariant(parsed)
                ?: throw IOException("Empty HLS audio master playlist")
            val child = fetchText(best.url, task)
            HlsManifestGuard.requireSupportedVod(child.body)
            bw = bw.takeIf { it > 0 } ?: best.bandwidth
            parsed = HlsPlaylistParser.parse(child.body, child.responseUrl)
        }
        validateMediaPlaylist(parsed)
        return ResolvedMediaPlaylist(parsed, bw)
    }

    private fun validateMediaPlaylist(playlist: HlsPlaylist) {
        if (playlist.segments.isEmpty()) throw IOException("HLS playlist has no segments")
        if (playlist.segments.any {
                it.key != null && !it.key.method.equals("AES-128", true) && !it.key.method.equals("NONE", true)
            }
        ) {
            throw IOException("Unsupported HLS key method")
        }
    }

    private suspend fun downloadMediaPlaylist(
        playlist: HlsPlaylist,
        task: DownloadTask,
        destinationPart: File,
        onWritten: suspend (Long) -> Unit
    ): Long {
        val keyCache = HashMap<String, ByteArray>()
        playlist.segments.mapNotNull { it.key }
            .filter { it.method.equals("AES-128", ignoreCase = true) }
            .distinctBy { it.url }
            .forEach { key -> keyCache[key.url] = fetchBytes(key.url, task) }
        var written = 0L
        FileOutputStream(destinationPart).use { output ->
            playlist.initSegmentUrl?.let { url ->
                written += copySegment(
                    url,
                    task,
                    output,
                    playlist.initSegmentRangeStart,
                    playlist.initSegmentRangeEnd
                )
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
            }
            fetchInPlaylistOrder(
                items = playlist.segments.mapIndexed { index, segment -> index to segment },
                concurrency = SEGMENT_CONCURRENCY,
                fetch = { (index, segment) ->
                    val fetched = fetchBytes(
                        segment.url,
                        task,
                        segment.rangeStart,
                        segment.rangeEnd
                    )
                    segment.key?.let { key ->
                        if (!key.method.equals("AES-128", ignoreCase = true)) {
                            throw IOException("Unsupported HLS key method: ${key.method}")
                        }
                        val keyBytes = keyCache[key.url]
                            ?: throw IOException("HLS key was not loaded")
                        HlsCipher.decrypt(
                            fetched,
                            keyBytes,
                            HlsCipher.ivFor(key.ivHex, playlist.mediaSequence, index)
                        )
                    } ?: fetched
                },
                consume = { bytes ->
                    output.write(bytes)
                    written += bytes.size.toLong()
                    onWritten(written)
                }
            )
            output.flush()
        }
        return written
    }

    private fun deleteTempFile(file: File) {
        if (file.exists() && !file.delete() && file.exists()) {
            throw IOException("Cannot discard previous temporary HLS file: ${file.name}")
        }
    }

    /**
     * Tries to re-container the finished MPEG-TS as MP4; on success the MP4
     * becomes the deliverable ([HttpDownloadWorker.Result.fileName] points
     * the coordinator at it). A codec set the muxer refuses keeps the
     * original .ts file — today's deliverable, unchanged.
     */
    private fun remuxOrFinalize(part: File, target: File, written: Long): HttpDownloadWorker.Result {
        // A row created before adaptive stream kinds were persisted may still
        // carry a `.mp4` destination even though its saved manifest MIME now
        // routes it to this worker. Derive both deliverables from a neutral
        // base so remux never creates `name.mp4.mp4`, and a TS fallback never
        // publishes MPEG-TS bytes behind an `.mp4` name.
        val baseName = target.name.substringBeforeLast('.', target.name)
        val mp4 = File(target.parentFile, "$baseName.mp4")
        val ts = File(target.parentFile, "$baseName.ts")
        if (muxer.remuxToMp4(part.path, mp4.path)) {
            if (!part.delete() && part.exists()) throw IOException("Cannot remove remuxed temporary file")
            return HttpDownloadWorker.Result(
                downloadedBytes = written,
                // The estimate is only for live progress; the finished file
                // size is the authoritative total recorded in Room/Library.
                totalBytes = written,
                etag = null,
                lastModified = null,
                completed = true,
                fileName = mp4.name,
                mimeType = "video/mp4"
            )
        }
        // Remux refused: remove any half-written MP4, keep the honest .ts.
        mp4.delete()
        if (ts.exists() && !ts.delete()) throw IOException("Cannot replace existing file")
        if (!part.renameTo(ts)) throw IOException("Cannot move temporary file into place")
        return HttpDownloadWorker.Result(
            downloadedBytes = written,
            totalBytes = written,
            etag = null,
            lastModified = null,
            completed = true,
            fileName = ts.name.takeIf { ts.name != target.name },
            mimeType = "video/mp2t"
        )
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

    /** Full-body GET used for key material and encrypted segments. */
    private suspend fun fetchBytes(url: String, task: DownloadTask, rangeStart: Long? = null, rangeEnd: Long? = null): ByteArray {
        val request = requestFor(url, task, rangeStart, rangeEnd)
        return awaitResponse(client.newCall(request)).use { response ->
            if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
            rejectJunk(response)
            val body = response.body ?: throw IOException("Empty response body")
            val bytes = body.bytes()
            // (Integrity fix) exact-length verification for BYTERANGE slices:
            // a short or padded answer would corrupt the decrypted stream.
            if (rangeStart != null && rangeEnd != null) {
                validateRangedResponse(response, rangeStart, rangeEnd)
                val expected = rangeEnd - rangeStart + 1
                if (bytes.size.toLong() != expected) {
                    throw IOException("Segment range mismatch: got ${bytes.size} of $expected bytes")
                }
            }
            bytes
        }
    }

    private suspend fun copySegment(
        url: String,
        task: DownloadTask,
        output: FileOutputStream,
        rangeStart: Long? = null,
        rangeEnd: Long? = null
    ): Long {
        // A BYTERANGE slice is only usable if it is well-formed: an inverted or
        // negative window would produce a corrupt stream, and nothing would
        // notice until playback.
        if (rangeStart != null || rangeEnd != null) {
            if (rangeStart == null || rangeEnd == null || rangeStart < 0 || rangeEnd < rangeStart) {
                throw IOException("Invalid HLS byte range $rangeStart-$rangeEnd for $url")
            }
        }
        val expected = if (rangeStart != null && rangeEnd != null) rangeEnd - rangeStart + 1 else null
        val request = requestFor(url, task, rangeStart, rangeEnd)
        return awaitResponse(client.newCall(request)).use { response ->
            if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
            rejectJunk(response)
            val body = response.body ?: throw IOException("Empty segment body")
            // A ranged slice is buffered so its exact length is proven BEFORE
            // any byte reaches the stream: a short answer would leave a hole
            // and a padded one would inject foreign bytes. Slices are small by
            // construction; an unranged segment keeps streaming.
            if (expected != null) {
                validateRangedResponse(response, rangeStart!!, rangeEnd!!)
                val bytes = body.bytes()
                if (bytes.size.toLong() != expected) {
                    throw IOException("Segment range mismatch: got ${bytes.size} of $expected bytes")
                }
                output.write(bytes)
                bytes.size.toLong()
            } else {
                body.byteStream().use { input ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            }
        }
    }

    /**
     * A ranged segment/initialization request is only trustworthy when the
     * server answers 206 with the exact Content-Range we asked for. A 200
     * (Range ignored) or a shifted window would otherwise pass the byte-length
     * check with the wrong bytes.
     */
    private fun validateRangedResponse(response: Response, start: Long, end: Long) {
        if (response.code != 206) {
            throw IOException("Range request answered HTTP ${response.code} instead of 206")
        }
        val range = ResumeValidator.parseContentRange(response.header("Content-Range"))
            ?: throw IOException("Missing or invalid Content-Range for bytes=$start-$end")
        if (range.first != start || range.second != end) {
            throw IOException(
                "Server answered range ${range.first}-${range.second}, expected $start-$end"
            )
        }
    }

    /**
     * OkHttp's async [Call.enqueue] inside [suspendCancellableCoroutine]:
     * because the coroutine is *suspended* (not blocked in a socket read),
     * [kotlinx.coroutines.CancellableContinuation.invokeOnCancellation] runs
     * [Call.cancel] the instant the caller is cancelled — no internal
     * coroutines API, and unlike a blocking [Call.execute] a cancelled
     * transfer never outlives its caller waiting on the network.
     * Cancellation resumes the suspension as [kotlinx.coroutines.CancellationException],
     * never as an [IOException], so it keeps propagating as cancellation.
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
    private fun requestFor(
        url: String,
        task: DownloadTask,
        rangeStart: Long? = null,
        rangeEnd: Long? = null
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpUserAgent.BROWSER)
        if (rangeStart != null && rangeEnd != null) {
            builder.header("Range", "bytes=$rangeStart-$rangeEnd")
        }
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
            throw IOException(MediaResponseGuard.JUNK_MESSAGE)
        }
    }

    private companion object {
        const val SEGMENT_CONCURRENCY = 4
    }
}
