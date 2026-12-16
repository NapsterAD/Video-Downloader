package com.nova.downloader

import android.app.Application
import com.nova.downloader.core.common.FirstRunState
import com.nova.downloader.feature.download.RemoteThumbnailLoader
import com.nova.downloader.engine.browser.AdBlocker
import com.nova.downloader.engine.browser.ServiceWorkerSniffer
import com.nova.downloader.engine.downloader.DownloadNotifications
import com.nova.downloader.engine.downloader.DownloadCoordinator
import com.nova.downloader.core.vault.VaultRepository
import com.nova.downloader.engine.browser.MseRecordingManager
import com.nova.downloader.core.network.NetworkMonitor
import com.nova.downloader.core.datastore.SettingsDataStore
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collect

@HiltAndroidApp
class NovaApplication : Application() {

    /** App-wide HTTP client: secure DNS (DoH) + engine defaults. */
    @Inject
    lateinit var httpClient: OkHttpClient

    @Inject lateinit var downloadCoordinator: DownloadCoordinator
    @Inject lateinit var vaultRepository: VaultRepository
    @Inject lateinit var mseRecordingManager: MseRecordingManager
    @Inject lateinit var networkMonitor: NetworkMonitor
    @Inject lateinit var settingsDataStore: SettingsDataStore

    private var unregisterNetwork: (() -> Unit)? = null

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        FirstRunState.initialize(this)
        // Give the sheet's poster loader the secure-DNS client too, so
        // thumbnails on blocked CDNs load instead of falling back.
        RemoteThumbnailLoader.install(httpClient)
        ServiceWorkerSniffer.install()
        AdBlocker.initialize(this, httpClient)
        // Create all three channels up front: the failed channel used to appear
        // only after the download service started, so a preview (or a failure
        // before any download) had no channel to post into.
        DownloadNotifications.createChannel(this)
        // Queue recovery is application-owned; opening Downloads is no longer
        // required to resume work interrupted by process death.
        downloadCoordinator.start()
        unregisterNetwork = networkMonitor.register { downloadCoordinator.start() }
        appScope.launch {
            settingsDataStore.wifiOnly.drop(1).collect { downloadCoordinator.start() }
        }
        appScope.launch { vaultRepository.reconcile() }
        mseRecordingManager.cleanupStaleParts()
    }
}
