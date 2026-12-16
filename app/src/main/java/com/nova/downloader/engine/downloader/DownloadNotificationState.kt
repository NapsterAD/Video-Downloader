package com.nova.downloader.engine.downloader

import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.WaitReason
import com.nova.downloader.core.model.PostProcessState

/** Pure mapping from the queue to notification content — easy to unit test. */
data class DownloadNotificationState(
    val activeCount: Int,
    val title: String,
    val text: String,
    val progressPercent: Int,
    val indeterminate: Boolean = false,
    val actionTaskId: String?,
    val actionLabel: String,
    val action: String
) {
    companion object {
        const val ACTION_PAUSE = "com.nova.downloader.action.PAUSE"
        const val ACTION_RESUME = "com.nova.downloader.action.RESUME"
        const val ACTION_RETRY = "com.nova.downloader.action.RETRY"
        const val ACTION_CANCEL = "com.nova.downloader.action.CANCEL"

        private val PENDING = setOf(
            DownloadStatus.QUEUED, DownloadStatus.RETRY_WAIT, DownloadStatus.PAUSED,
            DownloadStatus.FAILED
        )

        fun from(tasks: List<DownloadTask>): DownloadNotificationState? {
            val active = tasks.filter {
                it.status == DownloadStatus.CONNECTING || it.status == DownloadStatus.DOWNLOADING
            }
            val relevant = tasks.filter { it.isActive || it.status in PENDING }
            if (relevant.isEmpty()) return null

            // The most advanced active transfer is the honest headline: a
            // CONNECTING task must not describe a bar filled by another task.
            val primary = active.maxByOrNull { it.progress }
                ?: active.firstOrNull()
                ?: relevant.first()
            val percent = (primary.progress * 100).toInt().coerceIn(0, 100)
            val (actionLabel, action) = when (primary.status) {
                DownloadStatus.PAUSED -> "Resume" to ACTION_RESUME
                DownloadStatus.FAILED -> "Retry" to ACTION_RETRY
                else -> "Pause" to ACTION_PAUSE
            }
            val text = when (primary.status) {
                DownloadStatus.DOWNLOADING -> if (
                    primary.postProcessState == PostProcessState.SOURCE_READY
                ) {
                    "Converting… $percent%"
                } else {
                    "$percent% · ${NovaFormatters.bytes(primary.downloadedBytes)} of " +
                        NovaFormatters.bytes(primary.totalBytes)
                }
                DownloadStatus.CONNECTING -> "Connecting…"
                DownloadStatus.PAUSED -> "Paused · ${NovaFormatters.bytes(primary.downloadedBytes)} downloaded"
                DownloadStatus.QUEUED -> when (primary.waitReason) {
                    WaitReason.WIFI_REQUIRED -> "Waiting for Wi-Fi"
                    else -> "Waiting in queue"
                }
                DownloadStatus.RETRY_WAIT -> when (primary.waitReason) {
                    WaitReason.RETRY_BACKOFF -> {
                        val remaining = (primary.updatedAt + RetryBackoff.millisFor(primary.retryCount)) -
                            System.currentTimeMillis()
                        if (remaining > 0L) {
                            "Retrying in ${NovaFormatters.shortCountdown(remaining)}"
                        } else "Waiting to retry"
                    }
                    else -> "Waiting to retry"
                }
                DownloadStatus.FAILED -> primary.error ?: "Download failed"
                else -> "$percent% · ${NovaFormatters.bytes(primary.downloadedBytes)} of " +
                    NovaFormatters.bytes(primary.totalBytes)
            }
            return DownloadNotificationState(
                activeCount = active.size,
                title = if (relevant.size == 1) primary.title else "${relevant.size} downloads",
                text = text,
                progressPercent = percent,
                indeterminate = primary.status in setOf(
                    DownloadStatus.CONNECTING, DownloadStatus.QUEUED,
                    DownloadStatus.RETRY_WAIT
                ),
                actionTaskId = primary.id,
                actionLabel = actionLabel,
                action = action
            )
        }
    }
}
