package com.nova.downloader

import com.nova.downloader.core.common.NovaFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaFormattersTest {

    @Test
    fun bytes_formats_units() {
        assertEquals("0 B", NovaFormatters.bytes(0))
        assertEquals("512 B", NovaFormatters.bytes(512))
        assertEquals("1.5 KB", NovaFormatters.bytes(1536))
        assertEquals("1.0 MB", NovaFormatters.bytes(1024 * 1024))
        assertEquals("2.4 GB", NovaFormatters.bytes((2.4 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun speed_appends_per_second() {
        assertEquals("1.0 MB/s", NovaFormatters.speed(1024 * 1024))
    }

    @Test
    fun remaining_time_compounds_units() {
        assertEquals("45s left", NovaFormatters.remainingTime(45))
        assertEquals("2m 5s left", NovaFormatters.remainingTime(125))
        assertEquals("1h 2m 5s left", NovaFormatters.remainingTime(3725))
        assertEquals("", NovaFormatters.remainingTime(-1))
    }

    @Test
    fun relative_day_labels_today_yesterday_and_weekday() {
        val now = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 19, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val day = 24L * 60 * 60 * 1000

        assertEquals("Today", NovaFormatters.relativeDay(now - 60_000, now))
        assertEquals("Yesterday", NovaFormatters.relativeDay(now - day, now))
        assertEquals("", NovaFormatters.relativeDay(0, now))
        // Six days back still resolves to a weekday label, not a date.
        val weekday = NovaFormatters.relativeDay(now - 6 * day, now)
        val expected = java.util.Calendar.getInstance().apply { timeInMillis = now - 6 * day }
            .getDisplayName(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.SHORT, java.util.Locale.getDefault())
        assertEquals(expected, weekday)
        // Older than a week falls back to a calendar date.
        val old = NovaFormatters.relativeDay(now - 40 * day, now)
        assertTrue(old.matches(Regex("\\d{1,2} \\p{L}{3,}")))
    }
}
