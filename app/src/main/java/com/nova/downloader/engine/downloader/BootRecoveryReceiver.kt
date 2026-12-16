package com.nova.downloader.engine.downloader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Attempts to restore eligible queued work after boot. Android 12+ restricts
 * starting foreground services from the background, so this is best-effort:
 * if the OS blocks it, the queue is still reconciled when NOVA is opened.
 */
class BootRecoveryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) return
        // Schedule persistent JobScheduler wake for Android 12-16 background limits
        // while keeping best-effort FGS start on permissive OEMs/older APIs.
        DownloadRecoveryJobService.scheduleNow(context)
        runCatching {
            ContextCompat.startForegroundService(
                context, Intent(context, DownloadForegroundService::class.java)
            )
        }
    }
}
