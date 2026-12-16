package com.nova.downloader

import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureKindTest {

    private fun failed(
        error: String?,
        adaptive: AdaptiveStreamKind? = null,
        audioUrl: String? = null
    ) = DownloadTask(
        id = "f1",
        title = "Broken",
        sourceUrl = "https://cdn.example.com/video.mp4",
        format = "MP4",
        quality = "720p",
        totalBytes = 10_000,
        downloadedBytes = 0,
        status = DownloadStatus.FAILED,
        error = error,
        adaptiveStreamKind = adaptive,
        audioUrl = audioUrl
    )

    @Test
    fun `disk full wins over other words and is not retryable`() {
        val kind = FailureKind.from(failed("write failed: ENOSPC (No space left on device)"))
        assertEquals(FailureKind.STORAGE, kind)
        assertFalse(kind.retryable)
    }

    @Test
    fun `html or non-media response is junk and not retryable`() {
        val kind = FailureKind.from(failed("Response is not media: text/html; charset=utf-8"))
        assertEquals(FailureKind.JUNK, kind)
        assertFalse(kind.retryable)
    }

    @Test
    fun `adaptive task with a generic error is a manifest failure`() {
        assertEquals(
            FailureKind.MANIFEST,
            FailureKind.from(failed("connection reset", adaptive = AdaptiveStreamKind.HLS))
        )
        assertEquals(
            FailureKind.MANIFEST,
            FailureKind.from(failed("Unable to parse playlist"))
        )
        assertTrue(FailureKind.MANIFEST.retryable)
    }

    @Test
    fun `merge failure outranks the adaptive classifier`() {
        assertEquals(
            FailureKind.MERGE,
            FailureKind.from(
                failed(
                    "Muxer failed: audio track missing",
                    adaptive = AdaptiveStreamKind.HLS,
                    audioUrl = "https://cdn.example.com/audio.m4a"
                )
            )
        )
    }

    @Test
    fun `http status is recognised only with http context`() {
        assertEquals(
            FailureKind.HTTP,
            FailureKind.from(failed("Server returned HTTP response code: 404 for URL"))
        )
        // A bare byte count must not look like an HTTP status.
        assertEquals(
            FailureKind.UNKNOWN,
            FailureKind.from(failed("processed 4500 bytes before stopping"))
        )
    }

    @Test
    fun `socket failures are network`() {
        assertEquals(
            FailureKind.NETWORK,
            FailureKind.from(failed("java.net.SocketTimeoutException: timeout"))
        )
        assertEquals(
            FailureKind.NETWORK,
            FailureKind.from(failed("Unable to resolve host cdn.example.com"))
        )
    }

    @Test
    fun `unknown and non-failed tasks fall back safely`() {
        assertEquals(FailureKind.UNKNOWN, FailureKind.from(failed("something odd happened")))
        assertEquals(
            FailureKind.UNKNOWN,
            FailureKind.from(failed("HTTP 500").copy(status = DownloadStatus.QUEUED))
        )
    }
}
