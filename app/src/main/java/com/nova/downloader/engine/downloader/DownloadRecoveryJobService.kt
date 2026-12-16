package com.nova.downloader.engine.downloader

import android.annotation.SuppressLint
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Android 12-16 compliant queue recovery job (`R-012`): when boot or process
 * death interrupts queued/waiting transfers and OS foreground-service background
 * start restrictions reject [BootRecoveryReceiver], [JobScheduler] wakes NOVA
 * with an active network and restarts [DownloadController].
 */
@SuppressLint("SpecifyJobSchedulerIdRange")
class DownloadRecoveryJobService : JobService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface RecoveryEntryPoint {
        fun controller(): DownloadController
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        runCatching {
            val controller = EntryPointAccessors
                .fromApplication(applicationContext, RecoveryEntryPoint::class.java)
                .controller()
            controller.start()
        }
        // DownloadCoordinator drives transfers asynchronously in its own
        // supervised scope + foreground service; this wake job can release now.
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        const val JOB_ID = 4_912

        fun syncSchedule(context: Context, hasPending: Boolean, wifiOnly: Boolean) {
            runCatching {
                val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
                if (!hasPending) {
                    scheduler.cancel(JOB_ID)
                    return
                }
                val networkType = if (wifiOnly) {
                    JobInfo.NETWORK_TYPE_UNMETERED
                } else {
                    JobInfo.NETWORK_TYPE_ANY
                }
                val existing = scheduler.getPendingJob(JOB_ID)
                if (existing != null && existing.networkType == networkType) {
                    return
                }
                val job = JobInfo.Builder(
                    JOB_ID,
                    ComponentName(context, DownloadRecoveryJobService::class.java)
                )
                    .setRequiredNetworkType(networkType)
                    .setPersisted(true)
                    .build()
                scheduler.schedule(job)
            }
        }

        fun scheduleNow(context: Context) {
            syncSchedule(context, hasPending = true, wifiOnly = false)
        }
    }
}
