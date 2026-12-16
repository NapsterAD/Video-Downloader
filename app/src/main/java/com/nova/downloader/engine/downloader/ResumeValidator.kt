package com.nova.downloader.engine.downloader

/**
 * Pure resume logic. No I/O here — this is the gate that must say "append" before
 * a single byte is written to an existing file.
 */
object ResumeValidator {

    data class Identity(val etag: String?, val lastModified: String?)

    data class Check(
        val httpCode: Int,
        val contentRange: String?,
        val responseIdentity: Identity,
        val storedIdentity: Identity,
        val localBytes: Long,
        val expectedTotal: Long
    )

    sealed interface Decision {
        data object Append : Decision
        data object Restart : Decision
        data object Complete : Decision
        data class Fail(val reason: String) : Decision
    }

    /** "bytes 100-999/1000" -> Triple(100, 999, 1000), or null. */
    fun parseContentRange(value: String?): Triple<Long, Long, Long>? {
        if (value.isNullOrBlank()) return null
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
            .matchEntire(value.trim()) ?: return null
        val total = match.groupValues[3].toLongOrNull() ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        if (start < 0 || end < start || total <= 0 || end >= total) return null
        return Triple(start, end, total)
    }

    fun decide(check: Check): Decision {
        if (check.httpCode == 416) {
            return if (check.localBytes > 0 && check.expectedTotal > 0 &&
                check.localBytes >= check.expectedTotal
            ) Decision.Complete else Decision.Restart
        }
        if (check.httpCode in 400..599) {
            return Decision.Fail("HTTP ${check.httpCode}")
        }
        if (check.localBytes <= 0L) return Decision.Restart

        if (check.httpCode != 206) return Decision.Restart // server ignored Range

        val range = parseContentRange(check.contentRange)
            ?: return Decision.Restart // 206 without a valid Content-Range
        val (start, _, total) = range
        if (start != check.localBytes) return Decision.Restart

        if (check.expectedTotal > 0 && total != check.expectedTotal) return Decision.Restart

        // If we stored identity metadata, the new response must match it or we
        // restart — appending bytes from a different resource would corrupt it.
        val stored = check.storedIdentity
        if (stored.etag != null || stored.lastModified != null) {
            val response = check.responseIdentity
            if (response.etag == null && response.lastModified == null) return Decision.Restart
            if (stored.etag != null && response.etag != null && stored.etag != response.etag) {
                return Decision.Restart
            }
            if (stored.lastModified != null && response.lastModified != null &&
                stored.lastModified != response.lastModified
            ) return Decision.Restart
        }
        return Decision.Append
    }
}
