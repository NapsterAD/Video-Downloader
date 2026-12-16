package com.nova.downloader.engine.extraction.site

import com.nova.downloader.core.common.HttpUserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared HTTP client for site parsers.
 *
 * Enterprise rules:
 *  - GET only, browser User-Agent, redirects followed (short links resolve
 *    to their canonical page before parsing);
 *  - the **WebView session cookies** the user already established in the
 *    in-app browser are replayed, so login-walled pages parse with the
 *    user's own session;
 *  - response bodies are hard-capped ([maxBytes]) so a hostile/huge page can
 *    never exhaust memory;
 *  - one fast retry on `IOException` / 5xx (a flaky CDN is not a dead site);
 *  - call timeout is short by design — a parser that cannot answer in 12 s
 *    yields to the sniffing layers instead of blocking the sheet.
 */
@Singleton
class SiteHttp @Inject constructor(
    private val client: OkHttpClient
) : SiteFetcher {

    private val fetchClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    /**
     * Fetch with a small, bounded retry ladder. Filtered/hostile networks
     * reset TLS handshakes intermittently (live pornography-blocked-network
     * case: the first two handshakes closed, a later one served the page in
     * 2 s), so a spaced retry recovers instead of dumping the user into a
     * browser that cannot resolve the host either. Total budget stays under
     * ~20 s even when everything fails.
     */
    override suspend fun get(url: String, session: SiteSession, maxBytes: Int): SiteFetchResult? =
        withContext(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + TOTAL_BUDGET_MILLIS
            var lastError: Throwable? = null
            var attempts = 0
            while (attempts < MAX_ATTEMPTS && System.currentTimeMillis() < deadline) {
                if (attempts > 0) {
                    val backoff = if (attempts == 1) 400L else 1_200L
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0) break
                    kotlinx.coroutines.delay(minOf(backoff, remaining))
                }
                attempts++
                val result = runCatching { fetchOnce(url, session, maxBytes) }
                val value = result.getOrNull()
                if (value != null) {
                    if (value.statusCode >= 500 && attempts < MAX_ATTEMPTS) {
                        lastError = IOException("HTTP ${value.statusCode}")
                        continue
                    }
                    return@withContext value
                }
                lastError = result.exceptionOrNull()
                if (lastError != null && lastError !is IOException) break
            }
            android.util.Log.d(
                "NovaSiteHttp",
                "fetch ${url.substringAfter("://").take(50)} failed after $attempts attempt(s): " +
                    "${lastError?.javaClass?.simpleName}: ${lastError?.message}"
            )
            null
        }

    private fun fetchOnce(url: String, session: SiteSession, maxBytes: Int): SiteFetchResult {
        val started = System.currentTimeMillis()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", session.userAgent.ifBlank { HttpUserAgent.BROWSER })
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply {
                session.cookieHeader?.takeIf { it.isNotBlank() }?.let { header("Cookie", it) }
                session.referer?.takeIf { it.isNotBlank() }?.let { header("Referer", it) }
            }
            .build()
        return fetchClient.newCall(request).execute().use { response ->
            val headersAt = System.currentTimeMillis()
            val stream = response.body?.byteStream()
            val body = if (stream == null) "" else readCapped(stream, maxBytes)
            android.util.Log.d(
                "NovaSiteHttp",
                "fetch ${url.substringAfter("://").take(50)}: ${response.code} " +
                    "headers ${headersAt - started}ms, body ${body.length} chars " +
                    "in ${System.currentTimeMillis() - headersAt}ms"
            )
            SiteFetchResult(
                body = body,
                finalUrl = response.request.url.toString(),
                statusCode = response.code
            )
        }
    }

    /**
     * Byte-capped AND wall-clock-capped body read. The clock budget is the
     * important half: on a filtered/throttled connection the server trickles
     * bytes fast enough that OkHttp's read call-timeout never fires, and a
     * parser used to sit for 90+ seconds before the sheet appeared (live
     * pornhub case). A truncated body degrades honestly to `Unsupported` —
     * the browser fallback — instead of stalling the grab banner.
     */
    private companion object {
        /** Hard wall-clock budget for one page body (see [readCapped]). */
        const val READ_BUDGET_MILLIS = 15_000L
        /** Retry ladder: 3 attempts with 400 ms / 1.2 s spacing. */
        const val MAX_ATTEMPTS = 3
        /** Whole-fetch budget across attempts (each call also capped at 10 s). */
        const val TOTAL_BUDGET_MILLIS = 18_000L
    }

    private fun readCapped(stream: java.io.InputStream, maxBytes: Int): String {
        val deadline = System.currentTimeMillis() + READ_BUDGET_MILLIS
        val out = java.io.ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes && System.currentTimeMillis() < deadline) {
            val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
