package com.nova.downloader.engine.downloader

import android.app.Service
import android.util.Log
import android.content.Intent
import android.annotation.SuppressLint
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.nova.downloader.R
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.network.NetworkMonitor
import kotlinx.coroutines.flow.first
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service for eligible user-initiated transfers. It mirrors the
 * persistent Room queue into a progress notification with pause/resume/retry
 * and cancel actions. Android still controls how long background execution may
 * run; persistence + safe resume remain the primary reliability mechanism.
 */
@AndroidEntryPoint
class DownloadForegroundService : Service() {

    @Inject lateinit var coordinator: DownloadCoordinator
    @Inject lateinit var repository: DownloadRepository
    @Inject lateinit var networkMonitor: NetworkMonitor
    @Inject lateinit var settings: SettingsDataStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var unregisterNetwork: (() -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        DownloadNotifications.createChannel(this)
        coordinator.start()
        observeQueue()
        unregisterNetwork = networkMonitor.register { coordinator.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Satisfy the 5-second startForeground() contract before any async work.
        promoteIdle()
        val taskId = intent?.getStringExtra(DownloadNotifications.EXTRA_TASK_ID)
        when (intent?.action) {
            DownloadNotificationState.ACTION_PAUSE -> taskId?.let(coordinator::pause)
            DownloadNotificationState.ACTION_RESUME -> taskId?.let(coordinator::resume)
            DownloadNotificationState.ACTION_RETRY -> taskId?.let(coordinator::retry)
            DownloadNotificationState.ACTION_CANCEL -> taskId?.let(coordinator::cancel)
        }
        return START_STICKY
    }

    /** Last-seen statuses: only a task that WAS running may raise the done alert. */
    private var lastStatuses: Map<String, DownloadStatus> = emptyMap()

    private fun observeQueue() {
        if (observer?.isActive == true) return
        observer = scope.launch {
            repository.observeAll().collectLatest { tasks ->
                val prefs = settings.settings.first()
                val seen = lastStatuses
                val newlyDone = tasks.filter {
                    it.status == DownloadStatus.COMPLETED &&
                        seen[it.id] != null && seen[it.id] != DownloadStatus.COMPLETED
                }
                val newlyFailed = tasks.filter {
                    it.status == DownloadStatus.FAILED &&
                        seen[it.id] != null && seen[it.id] != DownloadStatus.FAILED
                }
                if (newlyDone.isNotEmpty()) {
                    Log.d("NovaNotif", "${newlyDone.size} download(s) just completed (alerts on: ${prefs.completionNotifications})")
                }
                if (prefs.completionNotifications) {
                    newlyDone.forEach { DownloadNotifications.showCompleted(this@DownloadForegroundService, it) }
                }
                // A dedicated failure row (with Retry) replaces the old habit of
                // leaving the failed task inside the ongoing progress row.
                if (prefs.failedNotifications) {
                    newlyFailed.forEach {
                        DownloadNotifications.showFailed(
                            this@DownloadForegroundService,
                            it,
                            silent = prefs.quietNotifications
                        )
                    }
                }
                // Clear failure rows for tasks that recovered/retried.
                val stillFailed = tasks.filter { it.status == DownloadStatus.FAILED }
                    .mapTo(mutableSetOf()) { it.id }
                seen.forEach { (id, status) ->
                    if (status == DownloadStatus.FAILED && id !in stillFailed) {
                        DownloadNotifications.cancelFailed(this@DownloadForegroundService, id)
                    }
                }
                lastStatuses = tasks.associate { it.id to it.status }
                // Failed tasks now own a separate notification; the ongoing row
                // tracks live/queued work only.
                val visibleTasks = tasks.filter { it.status != DownloadStatus.FAILED }
                val state = DownloadNotificationState.from(visibleTasks)
                if (state == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    cancel()
                } else {
                    val visible = if (prefs.progressNotifications) state
                    else state.copy(progressPercent = 0, text = getString(R.string.download_in_progress))
                    promote(visible, silent = prefs.quietNotifications)
                }
            }
        }
    }

    @SuppressLint("InlinedApi")
    private fun promoteIdle() {
        ServiceCompat.startForeground(
            this,
            DownloadNotifications.NOTIFICATION_ID,
            DownloadNotifications.buildIdle(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    // The constant is inlined by the compiler and ServiceCompat ignores the type
    // on older platforms, so this is safe down to minSdk 26.
    @SuppressLint("InlinedApi")
    private fun promote(state: DownloadNotificationState, silent: Boolean = false) {
        val notification = DownloadNotifications.build(this, state, silent)
        ServiceCompat.startForeground(
            this,
            DownloadNotifications.NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterNetwork?.invoke()
        scope.cancel()
        super.onDestroy()
    }
}
