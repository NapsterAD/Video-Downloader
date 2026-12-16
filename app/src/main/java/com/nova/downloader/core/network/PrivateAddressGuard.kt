package com.nova.downloader.core.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress

/**
 * SSRF / local-network policy for every server-side fetch NOVA performs.
 *
 * The WebView is a browser: a user may deliberately open a router page. The
 * download, probe, extraction and thumbnail clients are different — they fetch
 * a URL supplied by page content, so a malicious page must not be able to make
 * the app read loopback, LAN, link-local (cloud metadata) or IPv6 ULA hosts.
 *
 * Pure JVM code used by [DohDns] (hostname answers) and
 * [PrivateAddressGuardInterceptor] (literal-IP URLs, which OkHttp never sends
 * through a [okhttp3.Dns]). An explicit Settings opt-in is the only bypass.
 */
object PrivateAddressGuard {

    fun isBlocked(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }

        val bytes = address.address
        return when (bytes.size) {
            4 -> isBlockedIpv4(bytes)
            16 -> isBlockedIpv6(bytes)
            else -> true
        }
    }

    /**
     * Parses [host] only when it is an IP literal. Returns null for normal
     * hostnames so the caller never performs an accidental DNS lookup here.
     */
    fun literalOrNull(host: String): InetAddress? {
        val candidate = host.trim().removePrefix("[").removeSuffix("]")
        if (candidate.isEmpty()) return null
        val looksIpv4 = candidate.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
        if (!looksIpv4 && ':' !in candidate) return null
        return runCatching { InetAddress.getByName(candidate) }.getOrNull()
    }

    /** Short reason for logs; null when the address is public. */
    fun blockedReason(address: InetAddress): String? = when {
        address.isAnyLocalAddress -> "unspecified"
        address.isLoopbackAddress -> "loopback"
        address.isLinkLocalAddress -> "link-local"
        address.isSiteLocalAddress -> "private"
        address.isMulticastAddress -> "multicast"
        isBlocked(address) -> "reserved"
        else -> null
    }

    private fun isBlockedIpv4(bytes: ByteArray): Boolean {
        val a = bytes[0].toInt() and 0xFF
        val b = bytes[1].toInt() and 0xFF
        return when {
            a == 0 -> true // 0.0.0.0/8
            a == 10 -> true // 10.0.0.0/8
            a == 100 && b in 64..127 -> true // 100.64.0.0/10 CGNAT
            a == 127 -> true // 127.0.0.0/8
            a == 169 && b == 254 -> true // 169.254.0.0/16 (cloud metadata)
            a == 172 && b in 16..31 -> true // 172.16.0.0/12
            a == 192 && b == 0 && (bytes[2].toInt() and 0xFF) == 0 -> true // 192.0.0.0/24
            a == 192 && b == 168 -> true // 192.168.0.0/16
            a == 198 && (b == 18 || b == 19) -> true // 198.18.0.0/15 benchmark
            a >= 224 -> true // multicast + 240.0.0.0/4 reserved + broadcast
            else -> false
        }
    }

    private fun isBlockedIpv6(bytes: ByteArray): Boolean {
        // ::ffff:a.b.c.d — Java usually returns an Inet4Address, but be explicit.
        val mapped = bytes.take(10).all { it.toInt() == 0 } &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        if (mapped) return isBlockedIpv4(bytes.copyOfRange(12, 16))

        val first = bytes[0].toInt() and 0xFF
        // fc00::/7 unique-local (not covered by isSiteLocalAddress).
        if ((first and 0xFE) == 0xFC) return true
        return false
    }
}

/**
 * Network interceptor for literal-IP request URLs and redirects. Hostnames are
 * filtered where they are resolved ([DohDns]); literal hosts bypass DNS, so
 * they are checked here. A network interceptor runs again for every redirect.
 */
class PrivateAddressGuardInterceptor(
    private val allowLocalNetwork: () -> Boolean
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!allowLocalNetwork()) {
            val host = request.url.host
            val literal = PrivateAddressGuard.literalOrNull(host)
            if (literal != null && PrivateAddressGuard.isBlocked(literal)) {
                throw IOException(
                    "Blocked ${PrivateAddressGuard.blockedReason(literal)} address: $host"
                )
            }
        }
        return chain.proceed(request)
    }
}
