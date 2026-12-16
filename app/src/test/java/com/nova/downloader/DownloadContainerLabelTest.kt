package com.nova.downloader

import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.feature.downloads.downloadTaskContainerLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadContainerLabelTest {

    private fun task(
        status: DownloadStatus,
        destinationPath: String = "",
        adaptive: AdaptiveStreamKind? = null
    ) = DownloadTask(
        id = "label-test",
        title = "Fixture",
        sourceUrl = "https://example.test/media",
        resolvedUrl = "https://example.test/media",
        fileName = "Fixture.mp4",
        mimeType = if (status == DownloadStatus.COMPLETED) "video/mp2t" else "application/x-mpegURL",
        format = "MP4",
        quality = "720p",
        totalBytes = 1_504,
        downloadedBytes = 1_504,
        status = status,
        destinationPath = destinationPath,
        adaptiveStreamKind = adaptive
    )

    @Test
    fun `completed HLS fallback reports the published TS container`() {
        assertEquals(
            "TS",
            downloadTaskContainerLabel(
                task(
                    status = DownloadStatus.COMPLETED,
                    destinationPath = "/tmp/Fixture.ts",
                    adaptive = AdaptiveStreamKind.HLS
                )
            )
        )
    }

    @Test
    fun `active adaptive transfer reports its protocol`() {
        assertEquals(
            "HLS",
            downloadTaskContainerLabel(
                task(status = DownloadStatus.DOWNLOADING, adaptive = AdaptiveStreamKind.HLS)
            )
        )
    }
}
