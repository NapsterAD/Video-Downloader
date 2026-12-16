package com.nova.downloader

import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.WaitReason
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.engine.downloader.DownloadNotificationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNotificationStateTest {

    private fun task(id: String, status: DownloadStatus, bytes: Long = 0L) = DownloadTask(
        id = id,
        title = "Clip $id",
        sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4",
        quality = "1080p",
        totalBytes = 1000,
        downloadedBytes = bytes,
        status = status
    )

    @Test
    fun no_pending_work_returns_null() {
        assertNull(DownloadNotificationState.from(listOf(task("a", DownloadStatus.COMPLETED))))
        assertNull(DownloadNotificationState.from(emptyList()))
    }

    @Test
    fun active_download_shows_progress_and_pause_action() {
        val state = DownloadNotificationState.from(listOf(task("a", DownloadStatus.DOWNLOADING, 450)))
        assertEquals("Clip a", state!!.title)
        assertEquals(45, state.progressPercent)
        assertEquals("Pause", state.actionLabel)
        assertEquals(DownloadNotificationState.ACTION_PAUSE, state.action)
        assertEquals("a", state.actionTaskId)
    }

    @Test
    fun conversion_phase_is_named_instead_of_fake_network_speed_copy() {
        val converting = task("a", DownloadStatus.DOWNLOADING, 450).copy(
            postProcessState = PostProcessState.SOURCE_READY
        )
        val state = DownloadNotificationState.from(listOf(converting))

        assertEquals("Converting… 45%", state!!.text)
        assertEquals("Pause", state.actionLabel)
    }

    @Test
    fun paused_download_offers_resume() {
        val state = DownloadNotificationState.from(listOf(task("a", DownloadStatus.PAUSED, 450)))
        assertEquals("Resume", state!!.actionLabel)
        assertEquals(DownloadNotificationState.ACTION_RESUME, state.action)
    }

    @Test
    fun failed_download_offers_retry() {
        val failed = task("a", DownloadStatus.FAILED).copy(error = "HTTP 503")
        val state = DownloadNotificationState.from(listOf(failed))
        assertEquals("Retry", state!!.actionLabel)
        assertEquals("HTTP 503", state.text)
    }

    @Test
    fun most_advanced_transfer_drives_the_progress_headline() {
        val state = DownloadNotificationState.from(
            listOf(task("a", DownloadStatus.CONNECTING), task("b", DownloadStatus.DOWNLOADING, 500))
        )
        assertEquals(50, state!!.progressPercent)
        assertTrue(state.text.contains("50%"))
    }

    @Test
    fun connecting_shows_indeterminate_progress_until_bytes_are_known() {
        val connecting = DownloadNotificationState.from(listOf(task("a", DownloadStatus.CONNECTING)))
        assertEquals(true, connecting!!.indeterminate)
        val running = DownloadNotificationState.from(listOf(task("a", DownloadStatus.DOWNLOADING, 450)))
        assertEquals(false, running!!.indeterminate)
    }

    @Test
    fun multiple_transfers_summarise_count() {
        val state = DownloadNotificationState.from(
            listOf(task("a", DownloadStatus.DOWNLOADING, 100), task("b", DownloadStatus.CONNECTING))
        )
        assertEquals(2, state!!.activeCount)
        assertEquals("2 downloads", state.title)
    }

    /**
     * The scheduler's own reasons surface instead of a generic "Waiting in
     * queue" — the notification is often the only place a background transfer
     * is visible, so it must say what it is waiting for.
     */
    @Test
    fun wifi_required_queued_task_states_the_reason() {
        val queued = task("a", DownloadStatus.QUEUED).copy(waitReason = WaitReason.WIFI_REQUIRED)
        val state = DownloadNotificationState.from(listOf(queued))
        assertEquals("Waiting for Wi-Fi", state!!.text)
        assertEquals(true, state.indeterminate)
    }

    @Test
    fun retry_backoff_counts_down_from_the_stored_deadline() {
        val waiting = task("a", DownloadStatus.RETRY_WAIT).copy(
            retryCount = 3,
            waitReason = WaitReason.RETRY_BACKOFF,
            // 8 s window for the third attempt; 5 s already elapsed.
            updatedAt = System.currentTimeMillis() - 5_000L
        )
        val state = DownloadNotificationState.from(listOf(waiting))
        assertTrue(
            "expected a countdown, got ${state!!.text}",
            state.text.startsWith("Retrying in ") && state.text.endsWith("s")
        )
    }

    @Test
    fun an_elapsed_backoff_window_falls_back_to_the_plain_waiting_label() {
        val waiting = task("a", DownloadStatus.RETRY_WAIT).copy(
            retryCount = 1,
            waitReason = WaitReason.RETRY_BACKOFF,
            // 1 s window, 10 s ago: the countdown has nothing left to show.
            updatedAt = System.currentTimeMillis() - 10_000L
        )
        assertEquals("Waiting to retry", DownloadNotificationState.from(listOf(waiting))!!.text)
    }

    @Test
    fun queued_without_a_reason_keeps_the_generic_label() {
        val state = DownloadNotificationState.from(listOf(task("a", DownloadStatus.QUEUED)))
        assertEquals("Waiting in queue", state!!.text)
    }
}
