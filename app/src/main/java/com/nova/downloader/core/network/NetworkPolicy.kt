package com.nova.downloader.core.network

/**
 * Pure network policy for transfers — no Android types, unit-testable.
 *
 * "Wi-Fi only" means exactly that: a Wi-Fi or Ethernet link with internet.
 * Metered Wi-Fi (a hotspot, or a VPN whose capabilities drop NOT_METERED)
 * still counts — the user asked for Wi-Fi, not for an unmetered link.
 */
object NetworkPolicy {

    data class Link(
        val hasInternet: Boolean,
        val wifiOrEthernet: Boolean
    )

    fun isDownloadAllowed(link: Link?, wifiOnly: Boolean): Boolean {
        if (link == null || !link.hasInternet) return false
        if (!wifiOnly) return true
        return link.wifiOrEthernet
    }
}
