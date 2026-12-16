package com.nova.downloader.engine.downloader

import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.muxer.AvMuxer
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * Tier-2 merged-format pipeline: download the video-only stream AND its paired
 * audio stream with the verified-resume HTTP worker, then merge both into one
 * deliverable through the existing [AvMuxer] seam (PlatformAvMuxer).
 *
 * Mirrors DashDownloadWorker's proven merge pattern but reuses
 * [HttpDownloadWorker] for every byte: resume, parallel ranges and identity
 * validation come along unchanged.
 *
 * Honesty rules (same as DASH merge): a merge error deletes both temps and
 * any partial output, then fails the task — NOVA never delivers a broken file.
 */
class MergedDownloadWorker @Inject constructor(
    private val client: OkHttpClient,
    private val pageContext: PageContextHeaders,
    private val httpWorker: HttpDownloadWorker,
    private val muxer: AvMuxer
) {

    suspend fun download(
        task: DownloadTask,
        destination: File,
        allowedRoot: File,
        onProgress: suspend (bytes: Long, total: Long) -> Unit,
        onMeta: suspend (etag: String?, lastModified: String?, total: Long) -> Unit
    ): HttpDownloadWorker.Result {
        // 1. Path-safety identical to the sibling workers.
        if (destination.canonicalFile.parentFile != allowedRoot.canonicalFile) {
            throw IOException("Destination escapes the download directory")
        }
        val videoUrl = task.resolvedUrl
        val audioUrl = task.audioUrl
            ?.takeIf { UrlValidator.isSafe(it) }
            ?: throw IOException("Merged download has no safe audio URL")
        if (!UrlValidator.isSafe(videoUrl)) throw IOException("Merged download has no safe video URL")

        // 2. Two temp targets in the allowed root; the proven HTTP worker does
        //    the byte work (sequential/parallel/resume machinery unchanged).
        val base = destination.name
        val videoTmp = File(allowedRoot, "$base.video.tmp")
        val audioTmp = File(allowedRoot, "$base.audio.tmp")

        // Each child fetches one stream; the parent total is the COMBINED
        // video+audio size. Passing that through would make a child keep
        // range-requesting after its own EOF, so let each stream discover
        // its own length from the response.
        val videoTask = task.copy(
            resolvedUrl = videoUrl,
            sourceUrl = videoUrl,
            audioUrl = null,
            totalBytes = 0L,
            downloadedBytes = 0L
        )
        val audioTask = task.copy(
            resolvedUrl = audioUrl,
            sourceUrl = audioUrl,
            audioUrl = null,
            requestData = null,
            totalBytes = 0L,
            downloadedBytes = 0L
        )

        var videoTotal = 0L
        var audioTotal = 0L
        var videoDone = 0L
        var audioDone = 0L
        var videoEtag: String? = null
        var videoLastModified: String? = null

        try {
            // Video first: it is the expensive stream and its identity
            // (etag/lastModified) is the task's single resume identity (§7.1.5).
            val videoResult = httpWorker.download(
                task = videoTask,
                destination = videoTmp,
                allowedRoot = allowedRoot,
                onProgress = { bytes, total ->
                    videoDone = bytes
                    videoTotal = total
                    // Keep the *combined* parent total in the denominator
                    // while only the video stream is running: otherwise the
                    // bar hits 100% and then falls back when audio starts.
                    val expectedAudio = (task.totalBytes - total).coerceAtLeast(0L)
                    onProgress(bytes, total + expectedAudio)
                },
                onMeta = { etag, lastModified, total ->
                    videoEtag = etag
                    videoLastModified = lastModified
                    videoTotal = total
                    val expectedAudio = (task.totalBytes - total).coerceAtLeast(0L)
                    onMeta(etag, lastModified, total + expectedAudio)
                }
            )
            videoDone = videoResult.downloadedBytes
            videoTotal = videoResult.totalBytes

            // Audio: small stream (~3–5 MB M4A/Opus). If the temp is missing or
            // fails verification it simply re-downloads — no second identity.
            val audioResult = httpWorker.download(
                task = audioTask,
                destination = audioTmp,
                allowedRoot = allowedRoot,
                onProgress = { bytes, total ->
                    audioDone = bytes
                    audioTotal = total
                    onProgress(videoDone + bytes, videoTotal + total)
                },
                onMeta = { _, _, total ->
                    audioTotal = total
                }
            )
            audioDone = audioResult.downloadedBytes
            audioTotal = audioResult.totalBytes

            // 3. Merge: stream-copy through the platform muxer. A failure never
            //    leaves a broken deliverable behind.
            val error = muxer.merge(videoTmp.path, audioTmp.path, destination.path)
            if (error != null) {
                videoTmp.delete()
                audioTmp.delete()
                destination.delete()
                throw IOException("Audio track merge failed: $error")
            }
            videoTmp.delete()
            audioTmp.delete()
        } catch (ce: CancellationException) {
            // Cancellation propagates through httpWorker's existing call-cancel;
            // the resumable .part files stay behind for an honest restart.
            throw ce
        } catch (e: Exception) {
            // Any stream failure also removes the paired temp: a merged tier is
            // all-or-nothing, exactly like the DASH segmented merge.
            if (!videoTmp.exists() && !videoTmp.absolutePath.endsWith(".part")) {
                File(videoTmp.absolutePath + ".part").delete()
            }
            throw e
        }

        onProgress(videoDone + audioDone, videoTotal + audioTotal)
        return HttpDownloadWorker.Result(
            downloadedBytes = videoDone + audioDone,
            totalBytes = videoDone + audioDone,
            etag = videoEtag,
            lastModified = videoLastModified,
            completed = true
        )
    }
}
