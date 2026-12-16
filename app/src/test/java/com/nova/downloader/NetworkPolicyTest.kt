package com.nova.downloader

import com.nova.downloader.core.network.NetworkPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {

    private val wifi = NetworkPolicy.Link(hasInternet = true, wifiOrEthernet = true)
    private val meteredWifi = NetworkPolicy.Link(hasInternet = true, wifiOrEthernet = true)
    // VPN over Wi-Fi reports the WIFI transport but may drop NOT_METERED.
    private val vpnOverWifi = NetworkPolicy.Link(hasInternet = true, wifiOrEthernet = true)
    private val cellular = NetworkPolicy.Link(hasInternet = true, wifiOrEthernet = false)
    private val ethernet = NetworkPolicy.Link(hasInternet = true, wifiOrEthernet = true)
    private val offline = NetworkPolicy.Link(hasInternet = false, wifiOrEthernet = true)

    @Test
    fun `no network blocks downloads`() {
        assertFalse(NetworkPolicy.isDownloadAllowed(null, wifiOnly = false))
        assertFalse(NetworkPolicy.isDownloadAllowed(null, wifiOnly = true))
    }

    @Test
    fun `offline link blocks downloads`() {
        assertFalse(NetworkPolicy.isDownloadAllowed(offline, wifiOnly = false))
        assertFalse(NetworkPolicy.isDownloadAllowed(offline, wifiOnly = true))
    }

    @Test
    fun `wifi only allows wifi and ethernet including metered wifi and vpn over wifi`() {
        assertTrue(NetworkPolicy.isDownloadAllowed(wifi, wifiOnly = true))
        assertTrue(NetworkPolicy.isDownloadAllowed(ethernet, wifiOnly = true))
        assertTrue(NetworkPolicy.isDownloadAllowed(meteredWifi, wifiOnly = true))
        assertTrue(NetworkPolicy.isDownloadAllowed(vpnOverWifi, wifiOnly = true))
    }

    @Test
    fun `wifi only blocks cellular`() {
        assertFalse(NetworkPolicy.isDownloadAllowed(cellular, wifiOnly = true))
    }

    @Test
    fun `wifi only disabled allows cellular`() {
        assertTrue(NetworkPolicy.isDownloadAllowed(cellular, wifiOnly = false))
        assertTrue(NetworkPolicy.isDownloadAllowed(wifi, wifiOnly = false))
    }
}
