package com.nova.downloader.core.network

import com.nova.downloader.core.common.MiniJson
import com.nova.downloader.core.datastore.NovaSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** One resolved record from a DoH JSON answer. */
data class DohAnswer(val address: String, val ttlSeconds: Long)

/** A DNS-over-HTTPS endpoint speaking the RFC 8484 JSON API. */
interface DohProvider {
    val id: String
    fun resolve(hostname: String, type: String): List<DohAnswer>
}

/**
 * JSON-API DoH provider (`{Status, Answer:[{name,type,TTL,data}]}`), used for
 * both Cloudflare (1.1.1.1) and Google (8.8.8.8). Constructed with the full
 * query endpoint so tests can point it at a MockWebServer.
 */
class JsonDohProvider(
    override val id: String,
    private val client: OkHttpClient,
    private val endpoint: String
) : DohProvider {

    override fun resolve(hostname: String, type: String): List<DohAnswer> {
        val encoded = URLEncoder.encode(hostname, "UTF-8")
        val request = Request.Builder()
            .url("$endpoint?name=$encoded&type=$type")
            .header("Accept", "application/dns-json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string().orEmpty()
            parseDohJson(body)
        }
    }

    companion object {
        /**
         * RFC 8484 JSON answer parse: Status 0 = NOERROR (3 = NXDOMAIN →
         * empty), then only A (1) / AAAA (28) records with a literal address.
         * Balanced-brace scanning keeps it order-independent.
         */
        fun parseDohJson(body: String): List<DohAnswer> {
            if (body.isBlank()) return emptyList()
            val status = Regex(""""Status"\s*:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull()
            if (status != null && status != 0) return emptyList()
            val answerBlock = Regex(""""Answer"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
                .find(body)?.groupValues?.get(1) ?: return emptyList()
            return MiniJson.objectLiterals(answerBlock).mapNotNull { entry ->
                val type = MiniJson.intField(entry, "type") ?: return@mapNotNull null
                if (type != 1L && type != 28L) return@mapNotNull null // A / AAAA only
                val data = MiniJson.stringField(entry, "data")?.trim() ?: return@mapNotNull null
                if (!isIpLiteral(data)) return@mapNotNull null // never CNAME text
                val ttl = MiniJson.intField(entry, "TTL") ?: DEFAULT_TTL_SECONDS
                DohAnswer(data, ttl)
            }
        }

        private fun isIpLiteral(value: String): Boolean =
            value.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) || value.contains(':')

        private const val DEFAULT_TTL_SECONDS = 300L
    }
}

/**
 * NOVA's resolver: DNS-over-HTTPS (Cloudflare 1.1.1.1 first, then Google
 * 8.8.8.8) with a TTL cache and a **system-DNS fallback** so the app is never
 * worse than before — only better on networks that block domains at the
 * resolver level (the emulator case that hid pornhub/xvideos/eporner).
 *
 * Why IP-literal endpoints: connecting to `https://1.1.1.1/dns-query` needs
 * no DNS bootstrap (OkHttp bypasses [Dns] for literal IPs), so a blocked
 * system resolver can never deadlock the very lookup that would fix it.
 *
 * Behaviour:
 *  - `secureDnsEnabled = false` (Settings toggle) → system resolver only;
 *  - positive answers cached for the record TTL (clamped 30 s … 10 min);
 *  - DoH failure / NXDOMAIN → short negative cache, then system resolver;
 *  - never throws DoH-specific errors: the system resolver's
 *    `UnknownHostException` remains the only failure mode callers see.
 */
class DohDns(
    private val providers: List<DohProvider>,
    private val system: Dns = Dns.SYSTEM,
    settingsFlow: kotlinx.coroutines.flow.Flow<NovaSettings>? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Debug sink (Log.d in production, no-op in tests). */
    private val log: (String) -> Unit = {}
) : Dns {

    @Volatile
    private var enabled: Boolean = true

    /**
     * Off by default. The Settings opt-in exists for users who intentionally
     * download from a LAN server; everything else must not resolve to a
     * loopback/private/link-local (metadata) host.
     */
    @Volatile
    private var localNetworkAllowed: Boolean = false

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    /** Per-provider circuit breaker: a refused/unreachable endpoint is skipped. */
    private val providerCooldownUntil = ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class CacheEntry(val addresses: List<InetAddress>, val expiresAtMillis: Long)

    init {
        settingsFlow?.let { flow ->
            scope.launch {
                flow.collect { settings ->
                    updateEnabled(settings.secureDnsEnabled)
                    updateLocalNetworkAllowed(settings.allowLocalNetwork)
                }
            }
        }
    }

    /** Setting collector entry point (also the deterministic test seam). */
    internal fun updateEnabled(value: Boolean) {
        enabled = value
    }

    /** Settings opt-in for intentional LAN/loopback downloads. */
    internal fun updateLocalNetworkAllowed(value: Boolean) {
        localNetworkAllowed = value
    }

    /** Read by [PrivateAddressGuardInterceptor] for literal-IP requests. */
    fun isLocalNetworkAllowed(): Boolean = localNetworkAllowed

    override fun lookup(hostname: String): List<InetAddress> {
        if (!enabled) return checked(hostname, system.lookup(hostname))

        val cached = cache[hostname]
        if (cached != null && cached.expiresAtMillis > clock()) {
            return if (cached.addresses.isEmpty()) {
                checked(hostname, system.lookup(hostname))
            } else {
                // Re-check even cached answers: turning the opt-in off must
                // take effect immediately, not after the record TTL.
                checked(hostname, cached.addresses)
            }
        }

        for (provider in providers) {
            // A provider that just failed is skipped for a minute: one dead
            // endpoint must not cost every new host a full timeout.
            if ((providerCooldownUntil[provider.id] ?: 0L) > clock()) continue
            val answers = try {
                provider.resolve(hostname, "A") + provider.resolve(hostname, "AAAA")
            } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
                providerCooldownUntil[provider.id] = clock() + PROVIDER_COOLDOWN_MILLIS
                emptyList()
            }
            val addresses = answers.mapNotNull { answer ->
                runCatching { InetAddress.getByName(answer.address) }.getOrNull()
            }
            if (addresses.isNotEmpty()) {
                providerCooldownUntil.remove(provider.id)
                checked(hostname, addresses)
                val ttl = (answers.minOfOrNull { it.ttlSeconds } ?: DEFAULT_TTL_SECONDS)
                    .coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS)
                cache[hostname] = CacheEntry(addresses, clock() + ttl * 1000)
                log("$hostname -> ${addresses.joinToString { it.hostAddress.orEmpty() }} via ${provider.id}")
                return addresses
            }
        }

        // No provider answered: remember the miss briefly, then let the
        // system resolver produce its normal UnknownHostException if needed.
        cache[hostname] = CacheEntry(emptyList(), clock() + NEGATIVE_TTL_MILLIS)
        log("$hostname -> DoH had no answer, using system resolver")
        return checked(hostname, system.lookup(hostname))
    }

    /**
     * Rejects the whole answer when any address is local/private. Filtering
     * only the bad addresses would leave a DNS-rebinding answer able to reach
     * the LAN through a second record.
     */
    private fun checked(hostname: String, addresses: List<InetAddress>): List<InetAddress> {
        if (localNetworkAllowed) return addresses
        val blocked = addresses.firstOrNull(PrivateAddressGuard::isBlocked) ?: return addresses
        val reason = PrivateAddressGuard.blockedReason(blocked) ?: "private"
        log("$hostname -> blocked $reason address ${blocked.hostAddress.orEmpty()}")
        throw UnknownHostException("Blocked $reason address for $hostname")
    }

    companion object {
        private const val DEFAULT_TTL_SECONDS = 300L
        private const val MIN_TTL_SECONDS = 30L
        private const val MAX_TTL_SECONDS = 600L
        private const val NEGATIVE_TTL_MILLIS = 30_000L
        private const val PROVIDER_COOLDOWN_MILLIS = 60_000L

        /**
         * Production resolver. The bootstrap client only talks to literal IP
         * endpoints, so it never recurses into [DohDns].
         */
        fun create(settingsFlow: kotlinx.coroutines.flow.Flow<NovaSettings>): DohDns {
            val bootstrap = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .callTimeout(4, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            return DohDns(
                providers = listOf(
                    JsonDohProvider("cloudflare", bootstrap, "https://1.1.1.1/dns-query"),
                    JsonDohProvider("google", bootstrap, "https://8.8.8.8/resolve")
                ),
                settingsFlow = settingsFlow,
                log = { message -> android.util.Log.d("NovaDns", message) }
            )
        }
    }
}
