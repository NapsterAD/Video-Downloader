package com.nova.downloader.engine.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.nova.downloader.MainActivity
import com.nova.downloader.R
import com.nova.downloader.core.common.FileSharing
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask

/**
 * NOVA download notifications.
 *
 * Design contract (audited against the Android notification guidance and
 * SnapTube's on-device rows):
 * - one compact row: title = what is downloading, text = progress/state;
 *   no app-name subtitle duplicating the header;
 * - a real progress bar with the state-specific primary action, Cancel and
 *   Open (never more than three actions, never duplicating the tap);
 * - completion and failure are separate, auto-cancelling alerts with a large
 *   brand mark, honest text and Open/Share or Retry;
 * - deep-lime `#4D6B00` accent ink, legible on the light notification shade;
 *   `setColor` tints the small icon and progress;
 * - foreground-service updates use FOREGROUND_SERVICE_IMMEDIATE so Android 12+
 *   shows the row instantly instead of withholding it for ~10 s;
 * - completion/failure rows share a group key so the system bundles them.
 */
object DownloadNotifications {

    const val CHANNEL_ID = "nova_downloads"
    const val CHANNEL_DONE_ID = "nova_downloads_done"
    const val CHANNEL_FAILED_ID = "nova_downloads_failed"
    const val NOTIFICATION_ID = 1001
    const val EXTRA_TASK_ID = "nova_task_id"

    /** Deep-link key read by MainActivity → NovaNavHost. */
    const val EXTRA_ROUTE = "nova_route"
    const val ROUTE_DOWNLOADS = "downloads"

    private const val COMPLETED_BASE_ID = 2001
    private const val FAILED_BASE_ID = 3001
    private const val GROUP_KEY = "com.nova.downloader.DOWNLOADS"

    /**
     * Deep lime accent ink: raw lime disappears on the light notification
     * shade, so notifications use the AA-safe text tone of the same hue.
     */
    private val BRAND_ACCENT = 0xFF4D6B00.toInt()

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Each channel is created independently: an early return on the first
        // check would starve newer channels on upgraded installs.
        create(
            manager,
            CHANNEL_ID,
            context.getString(R.string.notif_channel_downloads_name),
            context.getString(R.string.notif_channel_downloads_desc),
            NotificationManager.IMPORTANCE_LOW
        )
        create(
            manager,
            CHANNEL_DONE_ID,
            context.getString(R.string.notif_channel_completed_name),
            context.getString(R.string.notif_channel_completed_desc),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        create(
            manager,
            CHANNEL_FAILED_ID,
            context.getString(R.string.notif_channel_failed_name),
            context.getString(R.string.notif_channel_failed_desc),
            NotificationManager.IMPORTANCE_DEFAULT
        )
    }

    private fun create(
        manager: NotificationManager,
        id: String,
        name: String,
        description: String,
        importance: Int
    ) {
        if (manager.getNotificationChannel(id) != null) return
        manager.createNotificationChannel(
            NotificationChannel(id, name, importance).apply { this.description = description }
        )
    }

    /** Immediate notification required after startForegroundService, even with no tasks yet. */
    fun buildIdle(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_splash_logo)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_idle))
            .setContentIntent(openIntent(context, 0, ROUTE_DOWNLOADS))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setColor(BRAND_ACCENT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun openIntent(context: Context, requestCode: Int, route: String): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_ROUTE, route)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun serviceIntent(
        context: Context,
        action: String,
        taskId: String?,
        requestCode: Int
    ): PendingIntent = PendingIntent.getService(
        context, taskId?.let { taskRequestCode(it, requestCode) } ?: requestCode,
        Intent(context, DownloadForegroundService::class.java)
            .setAction(action)
            .setData(taskId?.let {
                Uri.parse("nova://download/${Uri.encode(action)}/${Uri.encode(it)}")
            })
            .putExtra(EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** The primary control and its monochrome icon follow the task state. */
    private fun actionUi(action: String): Pair<Int, Int> = when (action) {
        DownloadNotificationState.ACTION_RESUME ->
            R.drawable.ic_notif_play to R.string.notif_action_resume
        DownloadNotificationState.ACTION_RETRY ->
            R.drawable.ic_notif_retry to R.string.notif_action_retry
        else -> R.drawable.ic_notif_pause to R.string.notif_action_pause
    }

    fun build(
        context: Context,
        state: DownloadNotificationState,
        silent: Boolean = false
    ): Notification {
        val (icon, labelRes) = actionUi(state.action)
        val bigText = buildString {
            append(state.text)
            if (state.activeCount > 1) {
                append('\n')
                append(context.getString(R.string.notif_more, state.activeCount - 1))
            }
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_splash_logo)
            .setContentTitle(state.title)
            .setContentText(state.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(openIntent(context, 0, ROUTE_DOWNLOADS))
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setColor(BRAND_ACCENT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(silent)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, state.progressPercent, state.indeterminate)
            // Primary control follows state; Cancel and Open stay stable.
            .addAction(
                icon,
                context.getString(labelRes),
                serviceIntent(context, state.action, state.actionTaskId, 1)
            )
            .addAction(
                R.drawable.ic_notif_cancel,
                context.getString(R.string.notif_action_cancel),
                serviceIntent(
                    context,
                    DownloadNotificationState.ACTION_CANCEL,
                    state.actionTaskId,
                    2
                )
            )
            .addAction(
                R.drawable.ic_notif_open,
                context.getString(R.string.notif_action_open),
                openIntent(context, 4, ROUTE_DOWNLOADS)
            )
            .build()
    }

    /**
     * Pure builder for the completion row so its design can be tested offline.
     * Title states the event, the body is the real file name, and the expanded
     * line adds the honest size.
     */
    fun buildCompleted(context: Context, task: DownloadTask): Notification {
        val size = NovaFormatters.bytes(
            if (task.totalBytes > 0) task.totalBytes else task.downloadedBytes
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(R.drawable.ic_notif_done)
            .setContentTitle(context.getString(R.string.notif_done_title))
            .setContentText(task.title)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(R.string.notif_done_big, task.title, size)
                )
            )
            .setContentIntent(openIntent(context, 3, ROUTE_DOWNLOADS))
            .setCategory(Notification.CATEGORY_STATUS)
            .setColor(BRAND_ACCENT)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setGroup(GROUP_KEY)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(
                R.drawable.ic_notif_open,
                context.getString(R.string.notif_action_open),
                openIntent(context, 5, ROUTE_DOWNLOADS)
            )
        val shareIntent = FileSharing.shareIntent(context, task.destinationPath, task.mimeType)
        if (shareIntent != null) {
            builder.addAction(
                R.drawable.ic_notif_share,
                context.getString(R.string.notif_action_share),
                sharePendingIntent(context, task.id, shareIntent)
            )
        }
        return builder.build()
    }

    /** Testable identity seam; the supplied chooser keeps the FileProvider payload. */
    internal fun sharePendingIntent(
        context: Context,
        taskId: String,
        shareIntent: Intent
    ): PendingIntent = PendingIntent.getActivity(
        context,
        taskRequestCode(taskId, 6),
        shareIntent.apply {
            data = Uri.parse("nova://download/share/${Uri.encode(taskId)}")
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Failure row: honest error in the expanded line + one-tap Retry. */
    fun buildFailed(
        context: Context,
        task: DownloadTask,
        silent: Boolean = false
    ): Notification {
        val reason = task.error
            ?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.notif_failed_unknown)
        return NotificationCompat.Builder(context, CHANNEL_FAILED_ID)
            .setSmallIcon(R.drawable.ic_notif_retry)
            .setContentTitle(context.getString(R.string.notif_failed_title))
            .setContentText(task.title)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(R.string.notif_failed_big, task.title, reason)
                )
            )
            .setContentIntent(openIntent(context, 7, ROUTE_DOWNLOADS))
            .setCategory(Notification.CATEGORY_ERROR)
            .setColor(BRAND_ACCENT)
            .setAutoCancel(true)
            .setSilent(silent)
            .setShowWhen(true)
            .setWhen(task.updatedAt)
            .setGroup(GROUP_KEY)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(
                R.drawable.ic_notif_retry,
                context.getString(R.string.notif_action_retry),
                serviceIntent(context, DownloadNotificationState.ACTION_RETRY, task.id, 8)
            )
            .addAction(
                R.drawable.ic_notif_open,
                context.getString(R.string.notif_action_open),
                openIntent(context, 9, ROUTE_DOWNLOADS)
            )
            .build()
    }

    private fun completedId(task: DownloadTask): Int =
        COMPLETED_BASE_ID + positiveHash(task.id) % 100_000

    private fun failedId(task: DownloadTask): Int =
        FAILED_BASE_ID + positiveHash(task.id) % 100_000

    private fun taskRequestCode(taskId: String, salt: Int): Int =
        positiveHash("$salt:$taskId")

    private fun positiveHash(value: String): Int = value.hashCode() and Int.MAX_VALUE

    /** One-shot "Download complete" alert; stable id per task so repeats replace. */
    fun showCompleted(context: Context, task: DownloadTask) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notifId = completedId(task)
        Log.d("NovaNotif", "posting completion id=$notifId for ${task.id}")
        manager.notify(notifId, buildCompleted(context, task))
        // A task that just completed must not keep a stale failure row.
        manager.cancel(failedId(task))
    }

    /** One-shot failure alert with Retry; respects the quiet setting. */
    fun showFailed(context: Context, task: DownloadTask, silent: Boolean = false) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notifId = failedId(task)
        Log.d("NovaNotif", "posting failure id=$notifId for ${task.id}")
        manager.notify(notifId, buildFailed(context, task, silent))
    }

    /** A retried/recovered task clears its failure row. */
    fun cancelFailed(context: Context, taskId: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(FAILED_BASE_ID + positiveHash(taskId) % 100_000)
    }

    /** Vault moves remove any title-bearing completion notification. */
    fun cancelCompleted(context: Context, taskId: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(COMPLETED_BASE_ID + positiveHash(taskId) % 100_000)
    }

    enum class PreviewKind { PROGRESS, DONE, FAILED }

    /**
     * Settings-screen preview: posts one sample row for 60 seconds so the
     * user can see the real Android rendering before downloading anything.
     * Dedicated IDs never touch the live queue notification.
     */
    fun preview(context: Context, kind: PreviewKind) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val sample = DownloadTask(
            id = "nova-notification-preview",
            title = "Big Buck Bunny",
            sourceUrl = "https://cdn.example.com/bbb.mp4",
            format = "MP4",
            quality = "1080p",
            totalBytes = 245_700_000,
            downloadedBytes = if (kind == PreviewKind.PROGRESS) 110_565_000 else 245_700_000,
            status = when (kind) {
                PreviewKind.PROGRESS -> DownloadStatus.DOWNLOADING
                PreviewKind.DONE -> DownloadStatus.COMPLETED
                PreviewKind.FAILED -> DownloadStatus.FAILED
            },
            error = if (kind == PreviewKind.FAILED) "Connection lost" else null
        )
        val (id, notification) = when (kind) {
            PreviewKind.PROGRESS -> {
                val state = DownloadNotificationState.from(listOf(sample)) ?: return
                4001 to build(context, state)
            }
            PreviewKind.DONE -> 4002 to buildCompleted(context, sample)
            PreviewKind.FAILED -> 4003 to buildFailed(context, sample)
        }
        manager.notify(id, notification)
        // One minute is enough to open the shade and read the row; the sample
        // then disappears on its own and never looks like a real transfer.
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ manager.cancel(id) }, 60_000L)
    }
}
