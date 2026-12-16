package com.nova.downloader

import com.nova.downloader.core.network.DohAnswer
import com.nova.downloader.core.network.DohDns
import com.nova.downloader.core.network.DohProvider
import com.nova.downloader.core.network.JsonDohProvider
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Secure-DNS contract: RFC 8484 JSON parsing, provider request shape, TTL
 * caching, system fallback and the Settings kill switch. No real network:
 * MockWebServer serves the JSON fixtures and Dns.SYSTEM is replaced by a fake.
 */
class DohDnsTest {

    private val answerJson = """
        {"Status":0,"TC":false,"RD":true,"RA":true,"AD":false,"CD":false,
         "Question":[{"name":"blocked.example.","type":1}],
         "Answer":[
           {"name":"blocked.example.","type":1,"TTL":120,"data":"93.184.216.34"},
           {"name":"blocked.example.","type":28,"TTL":120,"data":"2606:2800:220:1::1"}
         ]}
    """.trimIndent()

    private class FakeProvider(
        var answers: List<DohAnswer> = emptyList(),
        var fail: Boolean = false,
        override val id: String = "fake"
    ) : DohProvider {
        var calls = 0
        override fun resolve(hostname: String, type: String): List<DohAnswer> {
            calls++
            if (fail) throw java.io.IOException("no route")
            return answers.filter { if (type == "A") it.address.contains('.') else it.address.contains(':') }
        }
    }

    private class FakeSystem(private val address: String = "192.0.2.9") : Dns {
        var calls = 0
        override fun lookup(hostname: String): List<InetAddress> {
            calls++
            return listOf(InetAddress.getByName(address))
        }
    }

    // --- JSON parsing ----------------------------------------------------

    @Test
    fun `json parser keeps A and AAAA records with their ttl`() {
        val answers = JsonDohProvider.parseDohJson(answerJson)
        assertEquals(2, answers.size)
        assertEquals("93.184.216.34", answers[0].address)
        assertEquals(120L, answers[0].ttlSeconds)
        assertEquals("2606:2800:220:1::1", answers[1].address)
    }

    @Test
    fun `nxdomain and non-address records yield nothing`() {
        assertEquals(0, JsonDohProvider.parseDohJson("""{"Status":3}""").size)
        val cnameOnly = """{"Status":0,"Answer":[{"name":"x.","type":5,"TTL":60,"data":"alias.example."}]}"""
        assertEquals(0, JsonDohProvider.parseDohJson(cnameOnly).size)
    }

    // --- Provider request shape -----------------------------------------

    @Test
    fun `provider queries the json api with the host and record type`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(answerJson))
        server.start()
        try {
            val provider = JsonDohProvider(
                "cf",
                OkHttpClient(),
                server.url("/dns-query").toString().trimEnd('/')
            )
            val answers = provider.resolve("blocked.example", "A")
            assertEquals(2, answers.size)
            val recorded = server.takeRequest()
            assertTrue(recorded.path.orEmpty().startsWith("/dns-query?name=blocked.example&type=A"))
            assertEquals("application/dns-json", recorded.getHeader("Accept"))
        } finally {
            server.shutdown()
        }
    }

    // --- Resolver behaviour ---------------------------------------------

    @Test
    fun `doh answers are used and cached for the record ttl`() {
        var now = 1_000L
        val provider = FakeProvider(listOf(DohAnswer("93.184.216.34", ttlSeconds = 60)))
        val system = FakeSystem()
        val dns = DohDns(listOf(provider), system, clock = { now })

        val first = dns.lookup("blocked.example")
        assertEquals("93.184.216.34", first.single().hostAddress ?: first.single().toString())
        assertEquals(2, provider.calls) // A + AAAA
        assertEquals(0, system.calls)

        // Inside the TTL: no provider call, no system call.
        now += 30_000
        dns.lookup("blocked.example")
        assertEquals(2, provider.calls)
        assertEquals(0, system.calls)

        // Past the TTL: the resolver asks again.
        now += 60_000
        dns.lookup("blocked.example")
        assertEquals(4, provider.calls)
    }

    @Test
    fun `doh failure falls back to the system resolver and negative-caches`() {
        val provider = FakeProvider(fail = true)
        val system = FakeSystem()
        val dns = DohDns(listOf(provider), system)

        val result = dns.lookup("blocked.example")
        assertEquals("192.0.2.9", result.single().toString().removePrefix("/"))
        // Fail-fast: the A query threw, so the AAAA query is not attempted.
        assertEquals(1, provider.calls)
        assertEquals(1, system.calls)

        // Negative cache: within 30 s no provider retry, system answers again.
        dns.lookup("blocked.example")
        assertEquals(1, provider.calls)
        assertEquals(2, system.calls)
    }

    @Test
    fun `empty doh answer also falls back to the system resolver`() {
        val provider = FakeProvider(emptyList())
        val system = FakeSystem()
        val dns = DohDns(listOf(provider), system)

        dns.lookup("nxdomain.example")

        assertEquals(1, system.calls)
    }

    @Test
    fun `settings kill switch keeps the system resolver in charge`() {
        val provider = FakeProvider(listOf(DohAnswer("93.184.216.34", 60)))
        val system = FakeSystem()
        val dns = DohDns(listOf(provider), system)
        dns.updateEnabled(false)

        val result = dns.lookup("blocked.example")

        assertEquals("192.0.2.9", result.single().toString().removePrefix("/"))
        assertEquals(0, provider.calls)
        assertEquals(1, system.calls)
    }

    @Test
    fun `first working provider wins when the first one is down`() {
        val down = FakeProvider(fail = true, id = "down")
        val up = FakeProvider(listOf(DohAnswer("93.184.216.35", 60)), id = "up")
        val dns = DohDns(listOf(down, up), FakeSystem())

        val result = dns.lookup("blocked.example")

        assertEquals("93.184.216.35", result.single().toString().removePrefix("/"))
        // Down provider fails on the A query (fail-fast); the healthy one is
        // asked for both A and AAAA.
        assertEquals(1, down.calls)
        assertEquals(2, up.calls)
    }

    @Test
    fun `private doh answer is refused and never reaches the socket`() {
        val provider = FakeProvider(listOf(DohAnswer("10.1.2.3", 60)))
        val system = FakeSystem()
        val dns = DohDns(listOf(provider), system)

        assertThrows(UnknownHostException::class.java) {
            dns.lookup("router.example")
        }
        assertEquals(0, system.calls)
    }

    @Test
    fun `system fallback is filtered too`() {
        val provider = FakeProvider(emptyList())
        val system = FakeSystem("169.254.169.254")
        val dns = DohDns(listOf(provider), system)

        assertThrows(UnknownHostException::class.java) {
            dns.lookup("metadata.example")
        }
        assertEquals(1, system.calls)
    }

    @Test
    fun `explicit local-network opt-in allows a private answer`() {
        val provider = FakeProvider(listOf(DohAnswer("10.1.2.3", 60)))
        val dns = DohDns(listOf(provider), FakeSystem())
        dns.updateLocalNetworkAllowed(true)

        val result = dns.lookup("router.example")

        assertEquals("10.1.2.3", result.single().hostAddress)
    }

    @Test
    fun `failed provider is cooled down for subsequent hosts`() {
        val down = FakeProvider(fail = true, id = "down")
        val up = FakeProvider(listOf(DohAnswer("93.184.216.35", 60)), id = "up")
        val dns = DohDns(listOf(down, up), FakeSystem())

        dns.lookup("first.example")
        assertEquals(1, down.calls)

        // A different host (no negative-cache hit): the failed endpoint is
        // skipped entirely, so the healthy provider answers immediately.
        dns.lookup("second.example")
        assertEquals(1, down.calls)
        assertEquals(4, up.calls)
    }
}
