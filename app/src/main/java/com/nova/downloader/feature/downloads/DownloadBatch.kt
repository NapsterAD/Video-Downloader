package com.nova.downloader.feature.downloads

import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask

/**
 * Tasks that belong to one batch download — everything queued from a single
 * source page by the options sheet's "queue everything selected" action.
 *
 * Grouping is derived, never stored: the only shared fact the queue holds is
 * [DownloadTask.pageUrl], so the batch is a projection of the tasks that came
 * from the same page and nothing can drift out of sync with Room.
 *
 * A "batch" is at least two tasks; a single download is a plain row.
 */
data class DownloadBatch(
    /** The page every member was downloaded from. */
    val pageUrl: String,
    /** Display title: the members' shared media title, best-effort. */
    val title: String,
    val members: List<DownloadTask>
) {
    val size: Int get() = members.size

    /** Members still doing work — the batch is "in progress" while this is > 0. */
    val activeCount: Int get() = members.count {
        it.status == DownloadStatus.QUEUED ||
            it.status == DownloadStatus.CONNECTING ||
            it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.RETRY_WAIT
    }

    val completedCount: Int get() = members.count { it.status == DownloadStatus.COMPLETED }

    val failedMembers: List<DownloadTask> get() = members.filter {
        it.status == DownloadStatus.FAILED
    }

    /** True when at least one member failed and can be retried. */
    val canRetryFailed: Boolean get() = failedMembers.isNotEmpty()

    /**
     * Aggregate progress across the batch. Time is not comparable across
     * members, so bytes are the only honest denominator; a member whose total
     * is still unknown contributes its transferred bytes to both sides so it
     * never drags the bar to a fake 0%.
     */
    val progress: Float
        get() {
            if (members.isEmpty()) return 0f
            var done = 0.0
            var total = 0.0
            members.forEach { task ->
                val bytes = task.downloadedBytes.coerceAtLeast(0L).toDouble()
                val size = if (task.totalBytes > 0L) task.totalBytes.toDouble() else bytes
                done += bytes
                total += size
            }
            if (total <= 0.0) {
                // Nothing measurable yet: fall back to the finished-count ratio
                // so a batch of unknown-size files still advances as they land.
                return completedCount.toFloat() / members.size
            }
            return (done / total).toFloat().coerceIn(0f, 1f)
        }

    companion object {
        /**
         * Groups [tasks] into batches, newest first. Tasks without a page URL
         * (direct link grabs) never form a batch — there is no page to name.
         */
        fun group(tasks: List<DownloadTask>): List<DownloadBatch> = tasks
            .filter { !it.pageUrl.isNullOrBlank() }
            .groupBy { it.pageUrl.orEmpty() }
            .filterValues { it.size >= 2 }
            .map { (pageUrl, members) ->
                DownloadBatch(
                    pageUrl = pageUrl,
                    // A batch is one media item downloaded as several streams,
                    // so every member normally carries the same title; take the
                    // first non-blank one and never invent a label.
                    title = members.firstOrNull { it.title.isNotBlank() }?.title.orEmpty(),
                    members = members.sortedByDescending { it.updatedAt }
                )
            }
            .sortedByDescending { batch -> batch.members.maxOf { it.updatedAt } }
    }
}
