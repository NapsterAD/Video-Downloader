package com.nova.downloader

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.engine.downloader.BootRecoveryReceiver
import com.nova.downloader.engine.downloader.DownloadRecoveryJobService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Android 12-16 compliant JobScheduler recovery registration and boot
 * scheduling across legacy (API 26/28) and modern (API 35) SDK levels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 35])
class DownloadRecoveryJobServiceTest {

    @Test
    fun `syncSchedule schedules persistent unmetered or any job and cancels when empty`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scheduler = context.getSystemService(JobScheduler::class.java)!!
        scheduler.cancelAll()

        DownloadRecoveryJobService.syncSchedule(context, hasPending = true, wifiOnly = true)
        val unmeteredJob = scheduler.allPendingJobs.firstOrNull { it.id == DownloadRecoveryJobService.JOB_ID }
        assertNotNull(unmeteredJob)
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, unmeteredJob!!.networkType)
        assertTrue(unmeteredJob.isPersisted)

        DownloadRecoveryJobService.syncSchedule(context, hasPending = true, wifiOnly = false)
        val anyNetworkJob = scheduler.allPendingJobs.firstOrNull { it.id == DownloadRecoveryJobService.JOB_ID }
        assertNotNull(anyNetworkJob)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, anyNetworkJob!!.networkType)

        DownloadRecoveryJobService.syncSchedule(context, hasPending = false, wifiOnly = false)
        assertNull(scheduler.allPendingJobs.firstOrNull { it.id == DownloadRecoveryJobService.JOB_ID })
    }

    @Test
    fun `boot recovery receiver schedules persistent JobScheduler wake`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scheduler = context.getSystemService(JobScheduler::class.java)!!
        scheduler.cancelAll()

        BootRecoveryReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val scheduled = scheduler.allPendingJobs.firstOrNull { it.id == DownloadRecoveryJobService.JOB_ID }
        assertNotNull(scheduled)
    }
}
