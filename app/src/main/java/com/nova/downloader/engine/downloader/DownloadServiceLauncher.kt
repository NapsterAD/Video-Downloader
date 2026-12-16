package com.nova.downloader.engine.downloader

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Starts/stops the foreground service. Kept as an interface for testability. */
interface DownloadServiceLauncher {
    fun start()
    fun stop()
}

class AndroidDownloadServiceLauncher @Inject constructor(
    @param:ApplicationContext private val context: Context
) : DownloadServiceLauncher {

    private val serviceIntent: Intent
        get() = Intent(context, DownloadForegroundService::class.java)

    override fun start() {
        runCatching { ContextCompat.startForegroundService(context, serviceIntent) }
    }

    override fun stop() {
        runCatching { context.stopService(serviceIntent) }
    }
}
