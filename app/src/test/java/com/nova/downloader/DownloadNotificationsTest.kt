package com.nova.downloader

import android.app.Notification
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.DownloadNotificationState
import com.nova.downloader.engine.downloader.DownloadNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.content.Intent

/** Verifies the actual notification rows built for the Android panel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadNotificationsTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun task() = DownloadTask(
        id = "n1",
        title = "Big Buck Bunny",
        sourceUrl = "https://cdn.example.com/bbb.mp4",
        format = "MP4",
        quality = "720p",
        mimeType = "video/mp4",
        totalBytes = 100_000,
        downloadedBytes = 45_000,
        status = DownloadStatus.DOWNLOADING
    )

    private fun state() = DownloadNotificationState(
        activeCount = 1,
        title = "Big Buck Bunny",
        text = "45% · 45.0 KB of 100.0 KB",
        progressPercent = 45,
        indeterminate = false,
        actionTaskId = "n1",
        actionLabel = "Pause",
        action = DownloadNotificationState.ACTION_PAUSE
    )

    @Test
    fun ongoing_row_has_progress_and_three_controls() {
        val notification = DownloadNotifications.build(context, state())
        val actions = notification.actions ?: emptyArray()
        assertEquals(3, actions.size)
        assertEquals("Pause", actions[0].title.toString())
        assertEquals("Cancel", actions[1].title.toString())
        assertEquals("Open", actions[2].title.toString())
        assertEquals(45, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(100, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(false, notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertNotNull(notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun resumed_and_failed_rows_show_the_right_primary_control() {
        val resumed = DownloadNotifications.build(
            context, state().copy(action = DownloadNotificationState.ACTION_RESUME)
        )
        assertEquals("Resume", resumed.actions!![0].title.toString())
        val retry = DownloadNotifications.build(
            context, state().copy(action = DownloadNotificationState.ACTION_RETRY)
        )
        assertEquals("Retry", retry.actions!![0].title.toString())
    }

    @Test
    fun completion_row_has_big_text_open_action_and_auto_cancel() {
        val notification = DownloadNotifications.buildCompleted(context, task())
        assertEquals("Download complete", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(
            notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Big Buck Bunny")
        )
        assertTrue(
            notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
                .contains("saved on this device")
        )
        assertTrue(notification.actions!!.any { it.title.toString() == "Open" })
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(DownloadNotifications.CHANNEL_DONE_ID, notification.channelId)
    }

    @Test
    fun createChannel_registers_all_three_channels_up_front() {
        DownloadNotifications.createChannel(context)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel(DownloadNotifications.CHANNEL_ID))
        assertNotNull(manager.getNotificationChannel(DownloadNotifications.CHANNEL_DONE_ID))
        assertNotNull(manager.getNotificationChannel(DownloadNotifications.CHANNEL_FAILED_ID))
    }

    @Test
    fun progress_and_failure_rows_use_their_own_channels() {
        assertEquals(
            DownloadNotifications.CHANNEL_ID,
            DownloadNotifications.build(context, state()).channelId
        )
        val failed = DownloadNotifications.buildFailed(
            context,
            task().copy(status = DownloadStatus.FAILED, error = "HTTP 503")
        )
        assertEquals(DownloadNotifications.CHANNEL_FAILED_ID, failed.channelId)
        assertEquals(
            "Download failed",
            failed.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        assertTrue(failed.actions!!.any { it.title.toString() == "Retry" })
        assertTrue(
            failed.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
                .contains("HTTP 503")
        )
        assertTrue(failed.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun retry_actions_are_task_specific_pending_intents() {
        val first = DownloadNotifications.buildFailed(
            context,
            task().copy(id = "first", status = DownloadStatus.FAILED)
        )
        val second = DownloadNotifications.buildFailed(
            context,
            task().copy(id = "second", status = DownloadStatus.FAILED)
        )

        assertTrue(first.actions!![0].actionIntent != second.actions!![0].actionIntent)
    }

    @Test
    fun completion_share_actions_are_task_specific_pending_intents() {
        val firstShare = DownloadNotifications.sharePendingIntent(
            context,
            "first-share",
            Intent(Intent.ACTION_SEND).setType("video/mp4")
        )
        val secondShare = DownloadNotifications.sharePendingIntent(
            context,
            "second-share",
            Intent(Intent.ACTION_SEND).setType("video/mp4")
        )

        assertTrue(firstShare != secondShare)
    }
}
