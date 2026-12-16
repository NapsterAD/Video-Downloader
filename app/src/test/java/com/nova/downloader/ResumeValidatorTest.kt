package com.nova.downloader

import com.nova.downloader.engine.downloader.ResumeValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResumeValidatorTest {

    private val stored = ResumeValidator.Identity("\"v1\"", "Mon, 01 Jan 2024 00:00:00 GMT")

    @Test
    fun content_range_parsing() {
        assertEquals(Triple(100L, 999L, 1000L), ResumeValidator.parseContentRange("bytes 100-999/1000"))
        assertEquals(Triple(0L, 9L, 10L), ResumeValidator.parseContentRange("bytes 0-9/10"))
        assertNull(ResumeValidator.parseContentRange("bytes 0-9/*"))
        assertNull(ResumeValidator.parseContentRange(null))
        assertNull(ResumeValidator.parseContentRange("bytes 10-9/100"))
    }

    @Test
    fun valid_partial_response_allows_append() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(
                httpCode = 206,
                contentRange = "bytes 500-999/1000",
                responseIdentity = stored,
                storedIdentity = stored,
                localBytes = 500,
                expectedTotal = 1000
            )
        )
        assertEquals(ResumeValidator.Decision.Append, decision)
    }

    @Test
    fun server_ignoring_range_restarts() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(200, null, stored, stored, 500, 1000)
        )
        assertEquals(ResumeValidator.Decision.Restart, decision)
    }

    @Test
    fun wrong_range_start_restarts() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(
                206, "bytes 100-999/1000", stored, stored, 500, 1000
            )
        )
        assertEquals(ResumeValidator.Decision.Restart, decision)
    }

    @Test
    fun changed_resource_identity_restarts() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(
                206, "bytes 500-999/1000",
                ResumeValidator.Identity("\"v2\"", "Mon, 01 Jan 2024 00:00:00 GMT"),
                stored, 500, 1000
            )
        )
        assertEquals(ResumeValidator.Decision.Restart, decision)
    }

    @Test
    fun missing_identity_on_response_restarts() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(
                206, "bytes 500-999/1000", ResumeValidator.Identity(null, null), stored, 500, 1000
            )
        )
        assertEquals(ResumeValidator.Decision.Restart, decision)
    }

    @Test
    fun changed_total_length_restarts() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(206, "bytes 500-999/1200", stored, stored, 500, 1000)
        )
        assertEquals(ResumeValidator.Decision.Restart, decision)
    }

    @Test
    fun range_not_satisfiable_with_complete_file_is_complete() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(416, null, stored, stored, 1000, 1000)
        )
        assertEquals(ResumeValidator.Decision.Complete, decision)
    }

    @Test
    fun no_local_bytes_starts_fresh() {
        assertEquals(
            ResumeValidator.Decision.Restart,
            ResumeValidator.decide(ResumeValidator.Check(206, null, stored, stored, 0, 1000))
        )
    }

    @Test
    fun server_errors_fail() {
        val decision = ResumeValidator.decide(
            ResumeValidator.Check(503, null, stored, stored, 500, 1000)
        )
        assertEquals(ResumeValidator.Decision.Fail("HTTP 503"), decision)
    }
}
