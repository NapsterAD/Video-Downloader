package com.nova.downloader

import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.feature.downloads.DownloadBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch grouping is a projection of Room, not a stored concept: members share
 * the page they were queued from, so the aggregate the queue shows can never
 * disagree with the rows beneath it.
 */
class DownloadBatchTest {

    private fun task(
        id: String,
        pageUrl: String? = "https://watch.example.com/v/42",
        status: DownloadStatus = DownloadStatus.DOWNLOADING,
        downloaded: Long = 0L,
        total: Long = 0L,
        title: String = "A clip",
        updatedAt: Long = 0L
    ) = DownloadTask(
        id = id,
        title = title,
        sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4",
        quality = "1080p",
        totalBytes = total,
        downloadedBytes = downloaded,
        status = status,
        pageUrl = pageUrl,
        updatedAt = updatedAt
    )

    @Test
    fun `tasks from one page form a batch and a single task does not`() {
        val batches = DownloadBatch.group(
            listOf(
                task("a"),
                task("b"),
                task("solo", pageUrl = "https://other.example.com/x")
            )
        )

        assertEquals(1, batches.size)
        assertEquals(2, batches.single().size)
        assertEquals("https://watch.example.com/v/42", batches.single().pageUrl)
    }

    @Test
    fun `tasks without a page url never batch`() {
        val batches = DownloadBatch.group(
            listOf(task("grab1", pageUrl = null), task("grab2", pageUrl = ""))
        )
        assertTrue(batches.isEmpty())
    }

    @Test
    fun `aggregate progress is byte-weighted across members`() {
        val batch = DownloadBatch.group(
            listOf(
                task("a", downloaded = 50L, total = 100L),
                task("b", downloaded = 0L, total = 300L)
            )
        ).single()

        // 50 of 400 bytes.
        assertEquals(0.125f, batch.progress, 0.001f)
    }

    @Test
    fun `an unknown-size member contributes what it transferred and no more`() {
        val batch = DownloadBatch.group(
            listOf(
                task("a", downloaded = 100L, total = 100L, status = DownloadStatus.COMPLETED),
                // No total yet: counting it as 0% of an infinite size would
                // pin the bar; counting bytes/bytes keeps it neutral.
                task("b", downloaded = 10L, total = 0L)
            )
        ).single()

        assertTrue(batch.progress in 0f..1f)
        assertEquals(1, batch.completedCount)
    }

    @Test
    fun `a fully unknown batch falls back to the finished ratio`() {
        val batch = DownloadBatch.group(
            listOf(
                task("a", status = DownloadStatus.COMPLETED),
                task("b", status = DownloadStatus.QUEUED)
            )
        ).single()

        assertEquals(0.5f, batch.progress, 0.001f)
    }

    @Test
    fun `only failed members are retry-eligible`() {
        val batch = DownloadBatch.group(
            listOf(
                task("ok", status = DownloadStatus.COMPLETED),
                task("bad", status = DownloadStatus.FAILED),
                task("running", status = DownloadStatus.DOWNLOADING),
                task("paused", status = DownloadStatus.PAUSED)
            )
        ).single()

        assertTrue(batch.canRetryFailed)
        assertEquals(listOf("bad"), batch.failedMembers.map { it.id })
    }

    @Test
    fun `a batch with no failures offers no retry`() {
        val batch = DownloadBatch.group(
            listOf(
                task("a", status = DownloadStatus.COMPLETED),
                task("b", status = DownloadStatus.QUEUED)
            )
        ).single()

        assertFalse(batch.canRetryFailed)
        assertEquals(1, batch.activeCount)
    }

    @Test
    fun `batches are ordered by their most recent activity`() {
        val older = task("a", pageUrl = "https://one.example.com", updatedAt = 100L)
        val newer = task("b", pageUrl = "https://two.example.com", updatedAt = 500L)

        val batches = DownloadBatch.group(
            listOf(
                older,
                task("a2", pageUrl = "https://one.example.com", updatedAt = 200L),
                newer,
                task("b2", pageUrl = "https://two.example.com", updatedAt = 900L)
            )
        )

        assertEquals(
            listOf("https://two.example.com", "https://one.example.com"),
            batches.map { it.pageUrl }
        )
    }

    @Test
    fun `the batch label comes from a real member title`() {
        val batch = DownloadBatch.group(
            listOf(
                task("a", title = "Me at the zoo"),
                task("b", title = "Me at the zoo")
            )
        ).single()

        assertEquals("Me at the zoo", batch.title)
    }
}
