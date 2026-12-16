package com.nova.downloader.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Pure-ish network policy: Wi-Fi-only means an unmetered Wi-Fi/Ethernet link. */
@Singleton
class NetworkMonitor @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val manager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun isDownloadAllowed(wifiOnly: Boolean): Boolean {
        val network = manager?.activeNetwork ?: return NetworkPolicy.isDownloadAllowed(null, wifiOnly)
        val caps = manager.getNetworkCapabilities(network)
            ?: return NetworkPolicy.isDownloadAllowed(null, wifiOnly)
        val link = NetworkPolicy.Link(
            hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            // VPN-over-Wi-Fi keeps the WIFI transport but can drop
            // NOT_METERED; the policy only cares that the link is Wi-Fi/Ethernet.
            wifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        )
        return NetworkPolicy.isDownloadAllowed(link, wifiOnly)
    }

    fun register(onNetworkReady: () -> Unit): () -> Unit {
        val manager = manager ?: return {}
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onNetworkReady()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = onNetworkReady()
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        manager.registerNetworkCallback(request, callback)
        return { runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}
