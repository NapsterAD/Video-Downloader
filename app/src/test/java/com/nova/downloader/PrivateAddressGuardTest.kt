package com.nova.downloader

import com.nova.downloader.core.network.PrivateAddressGuard
import com.nova.downloader.core.network.PrivateAddressGuardInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

/**
 * SSRF policy: public hosts pass, while loopback, RFC1918, CGNAT, link-local
 * (cloud metadata), IPv6 ULA and literal-IP redirects are refused. The final
 * test proves the literal-IP interceptor blocks before a socket is opened.
 */
class PrivateAddressGuardTest {

    @Test
    fun `public addresses are allowed`() {
        assertFalse(PrivateAddressGuard.isBlocked(address("93.184.216.34")))
        assertFalse(PrivateAddressGuard.isBlocked(address("2606:2800:220:1::1")))
        assertNull(PrivateAddressGuard.blockedReason(address("1.1.1.1")))
    }

    @Test
    fun `loopback private and metadata ranges are blocked`() {
        listOf(
            "127.0.0.1",
            "10.0.0.1",
            "172.16.5.4",
            "192.168.1.1",
            "100.100.100.200",
            "169.254.169.254",
            "0.0.0.0",
            "255.255.255.255",
            "::1",
            "fd00::1",
            "fe80::1"
        ).forEach { literal ->
            assertTrue("expected $literal to be blocked", PrivateAddressGuard.isBlocked(address(literal)))
        }
    }

    @Test
    fun `ipv4-mapped ipv6 is classified as its ipv4 address`() {
        assertTrue(PrivateAddressGuard.isBlocked(address("::ffff:192.168.0.1")))
        assertFalse(PrivateAddressGuard.isBlocked(address("::ffff:93.184.216.34")))
    }

    @Test
    fun `literal parsing never resolves a hostname`() {
        assertNull(PrivateAddressGuard.literalOrNull("example.com"))
        assertNull(PrivateAddressGuard.literalOrNull("metadata.google.internal"))
        assertNotNull(PrivateAddressGuard.literalOrNull("127.0.0.1"))
        assertNotNull(PrivateAddressGuard.literalOrNull("[::1]"))
    }

    @Test
    fun `literal loopback request is blocked before connecting`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("should not be read"))
        server.start()
        try {
            val blocked = OkHttpClient.Builder()
                .addInterceptor(PrivateAddressGuardInterceptor { false })
                .addNetworkInterceptor(PrivateAddressGuardInterceptor { false })
                .build()
            val request = Request.Builder().url(literalUrl(server)).build()

            assertThrows(IOException::class.java) {
                blocked.newCall(request).execute().close()
            }
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `explicit opt-in lets a literal loopback request through`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("ok"))
        server.start()
        try {
            val allowed = OkHttpClient.Builder()
                .addInterceptor(PrivateAddressGuardInterceptor { true })
                .addNetworkInterceptor(PrivateAddressGuardInterceptor { true })
                .build()
            val request = Request.Builder().url(literalUrl(server)).build()

            allowed.newCall(request).execute().use { response ->
                assertTrue(response.isSuccessful)
                assertEquals("ok", response.body?.string())
            }
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    /** MockWebServer advertises `localhost`; the guard only sees IP literals. */
    private fun literalUrl(server: MockWebServer): okhttp3.HttpUrl =
        server.url("/").newBuilder().host("127.0.0.1").build()

    private fun address(literal: String): InetAddress = InetAddress.getByName(literal)
}
