package com.nova.downloader

import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.ExtractorRegistry
import com.nova.downloader.engine.extraction.MediaExtractor
import com.nova.downloader.engine.extraction.MediaLinkRefresher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Expired-link recovery at its seam: the refresher re-reads the task's saved
 * source page and must match the *same rendition*, never "whatever came back
 * first". A mismatch or a missing page is reported honestly so the UI can
 * offer a clean restart instead of a doomed retry.
 */
class MediaLinkRefresherTest {

    private class ScriptedExtractor(
        private val formats: List<MediaFormat>
    ) : MediaExtractor {
        override val name = "scripted"
        override fun extract(context: ExtractionContext) = formats
        override suspend fun extractAsync(context: ExtractionContext) = formats
    }

    private fun task(
        resolvedUrl: String = "https://cdn.example.com/old-signed-video.mp4",
        pageUrl: String? = "https://watch.example.com/videos/42",
        quality: String = "720p",
        mime: String = "video/mp4"
    ) = DownloadTask(
        id = "dl-1",
        title = "A clip",
        sourceUrl = resolvedUrl,
        resolvedUrl = resolvedUrl,
        pageUrl = pageUrl,
        format = "MP4",
        quality = quality,
        totalBytes = 0L,
        downloadedBytes = 0L,
        status = DownloadStatus.FAILED,
        mimeType = mime
    )

    private fun refresher(vararg formats: MediaFormat) =
        MediaLinkRefresher(ExtractorRegistry(listOf(ScriptedExtractor(formats.toList()))))

    private fun format(
        url: String,
        quality: String = "720p",
        mime: String = "video/mp4",
        audioUrl: String? = null,
        contentLength: Long? = null
    ) = MediaFormat(
        id = url,
        label = "$quality · MP4",
        mimeType = mime,
        quality = quality,
        url = url,
        audioUrl = audioUrl,
        contentLength = contentLength
    )

    @Test
    fun `an identical url is matched first`() = runTest {
        val fresh = format("https://cdn.example.com/fresh.mp4")
        val outcome = refresher(fresh).refresh(task(), downloadedBytes = 0L)
        assertEquals(MediaLinkRefresher.Outcome.Refreshed(fresh), outcome)
    }

    @Test
    fun `a rotated signed url is matched by quality and container`() = runTest {
        val low = format("https://cdn.example.com/360.mp4", quality = "360p")
        val target = format("https://cdn.example.com/720-new.mp4?token=abc")
        val outcome = refresher(low, target).refresh(task(), downloadedBytes = 0L)
        assertEquals(MediaLinkRefresher.Outcome.Refreshed(target), outcome)
    }

    @Test
    fun `refresh keeps an extensionless playlist on the same protocol`() = runTest {
        val oldUrl = "https://cdn.example.com/playlist?token=old"
        val old = task(resolvedUrl = oldUrl, mime = "video/mp2t").copy(
            adaptiveStreamKind = AdaptiveStreamKind.HLS
        )
        val progressive = format(oldUrl)
        val dash = format("https://cdn.example.com/dash", mime = "application/dash+xml")
        val hls = format("https://cdn.example.com/playlist?token=new", mime = "application/vnd.apple.mpegurl")

        val outcome = refresher(progressive, dash, hls).refresh(old, downloadedBytes = 0L)

        assertEquals(MediaLinkRefresher.Outcome.Refreshed(hls), outcome)
        assertTrue(refresher(progressive, dash).refresh(old, 0L) is MediaLinkRefresher.Outcome.Unavailable)
    }

    @Test
    fun `a merged rendition is preferred over a video-only one at the same quality`() = runTest {
        val videoOnly = format("https://cdn.example.com/720-v.mp4")
        val merged = format(
            "https://cdn.example.com/720-merged.mp4",
            audioUrl = "https://cdn.example.com/720-a.m4a"
        )
        val outcome = refresher(videoOnly, merged).refresh(task(), downloadedBytes = 0L)
        assertEquals(MediaLinkRefresher.Outcome.Refreshed(merged), outcome)
    }

    @Test
    fun `a task without a saved source page cannot be refreshed`() = runTest {
        val outcome = refresher(format("https://cdn.example.com/x.mp4"))
            .refresh(task(pageUrl = null), downloadedBytes = 0L)
        assertTrue(outcome is MediaLinkRefresher.Outcome.Unavailable)
    }

    @Test
    fun `a page that no longer lists media reports unavailable`() = runTest {
        val outcome = refresher().refresh(task(), downloadedBytes = 0L)
        assertTrue(outcome is MediaLinkRefresher.Outcome.Unavailable)
    }

    @Test
    fun `a rendition the page no longer offers reports unavailable`() = runTest {
        val only360 = format("https://cdn.example.com/360.mp4", quality = "360p")
        val outcome = refresher(only360).refresh(task(quality = "1080p"), downloadedBytes = 0L)
        assertTrue(outcome is MediaLinkRefresher.Outcome.Unavailable)
    }

    /**
     * A refreshed object smaller than the bytes already on disk is a different
     * item: appending would corrupt it and restarting would silently shrink
     * the deliverable. Refuse instead of guessing.
     */
    @Test
    fun `a refreshed stream smaller than the partial file is refused`() = runTest {
        val small = format("https://cdn.example.com/720-new.mp4", contentLength = 500L)
        val outcome = refresher(small).refresh(task(), downloadedBytes = 5_000L)
        assertTrue(outcome is MediaLinkRefresher.Outcome.Unavailable)
    }

    @Test
    fun `a refreshed stream large enough for the partial file is accepted`() = runTest {
        val big = format("https://cdn.example.com/720-new.mp4", contentLength = 50_000L)
        val outcome = refresher(big).refresh(task(), downloadedBytes = 5_000L)
        assertTrue(outcome is MediaLinkRefresher.Outcome.Refreshed)
    }
}
