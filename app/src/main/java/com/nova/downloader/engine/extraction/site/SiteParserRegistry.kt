package com.nova.downloader.engine.extraction.site

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Per-parser operability snapshot (future Settings surface / support logs). */
data class ParserHealth(
    val id: String,
    val consecutiveFailures: Int,
    val blockedUntilMillis: Long
) {
    fun available(now: Long = System.currentTimeMillis()): Boolean = blockedUntilMillis <= now
}

/**
 * Ordered site-parser dispatcher with a per-parser circuit breaker.
 *
 * Enterprise behaviour:
 *  - first matching parser owns the URL (parsers never overlap by design);
 *  - a parser that fails [FAILURE_THRESHOLD] times in a row is **cooled down**
 *    for [COOLDOWN_MILLIS] — one broken site payload must not cost a network
 *    round-trip on every single request;
 *  - success resets the counter immediately;
 *  - state is process-local (no persistence): a restart re-probes once.
 *
 * Thread-safe: parsers run concurrently from the extractor.
 */
@Singleton
class SiteParserRegistry @Inject constructor(
    // @JvmSuppressWildcards: without it Kotlin emits List<? extends SiteParser>
    // at the constructor parameter, which Hilt would treat as a different
    // binding key than the provided List<SiteParser>.
    private val parsers: List<@JvmSuppressWildcards SiteParser>
) {

    private val failures = ConcurrentHashMap<String, Int>()
    private val blockedUntil = ConcurrentHashMap<String, Long>()

    /** The parser that owns [url], or null when none matches (or it is cooling down). */
    fun parserFor(url: String): SiteParser? {
        val now = System.currentTimeMillis()
        return parsers.firstOrNull { parser ->
            parser.matches(url) && available(parser.id, now)
        }
    }

    fun available(id: String, now: Long = System.currentTimeMillis()): Boolean =
        (blockedUntil[id] ?: 0L) <= now

    fun recordSuccess(id: String) {
        failures.remove(id)
        blockedUntil.remove(id)
    }

    fun recordFailure(id: String) {
        val count = failures.merge(id, 1, Int::plus) ?: 1
        if (count >= FAILURE_THRESHOLD) {
            blockedUntil[id] = System.currentTimeMillis() + COOLDOWN_MILLIS
            failures.remove(id)
        }
    }

    /** Snapshot for logs/tests. */
    fun health(): List<ParserHealth> = parsers.map { parser ->
        ParserHealth(
            id = parser.id,
            consecutiveFailures = failures[parser.id] ?: 0,
            blockedUntilMillis = blockedUntil[parser.id] ?: 0L
        )
    }

    companion object {
        const val FAILURE_THRESHOLD = 3
        const val COOLDOWN_MILLIS = 10 * 60 * 1000L
    }
}
