package com.nova.downloader.core.common

import android.content.Context
import com.nova.downloader.R
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale

/**
 * Human-readable formatters shared by the download engine and library.
 */
object NovaFormatters {

    fun bytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return if (unit == 0) "$bytes B"
        else String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    fun speed(bytesPerSecond: Long): String = "${bytes(bytesPerSecond)}/s"

    /** Media duration for hero meta: "2:13", "1:02:03". Empty when unknown. */
    fun duration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    /**
     * Remaining time with hardcoded English unit words ("2m 5s left"). Kept
     * for engine callers without a Context; UI rows should prefer the
     * [remainingTime] overload that resolves the localized `time_left_*`
     * resources.
     */
    fun remainingTime(seconds: Long): String {
        if (seconds < 0L) return ""
        if (seconds == 0L) return "0s left"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return buildString {
            if (h > 0) append(h).append("h ")
            if (h > 0 || m > 0) append(m).append("m ")
            append(s).append("s")
            append(" left")
        }.trim()
    }

    /** Localized [remainingTime]: "0s left", "5s left", "2m 5s left", "1h 2m 5s left". */
    fun remainingTime(seconds: Long, context: Context): String {
        if (seconds < 0L) return ""
        if (seconds == 0L) return context.getString(R.string.time_left_now)
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0L -> context.getString(R.string.time_left_hms, h, m, s)
            m > 0L -> context.getString(R.string.time_left_ms, m, s)
            else -> context.getString(R.string.time_left_s, s)
        }
    }

    /**
     * Bare countdown for a short scheduler wait (a retry backoff counts down
     * from seconds): "8s", "3s". No "left" suffix — the surrounding status
     * string ("Retrying in %1$s") supplies the wording.
     */
    fun shortCountdown(millis: Long): String {
        val seconds = ((millis + 999L) / 1000L).coerceAtLeast(0L)
        return "${seconds}s"
    }

    /**
     * "Today" / "Yesterday" / weekday / "12 Mar" for library rows, with the
     * English literals of the no-Context API. UI rows should prefer the
     * [relativeDay] overload that resolves the localized `day_*` resources.
     */
    fun relativeDay(timestamp: Long, now: Long = System.currentTimeMillis()): String =
        relativeDay(timestamp, now, "Today", "Yesterday")

    /** Localized [relativeDay]: resolves `day_today` / `day_yesterday`. */
    fun relativeDay(timestamp: Long, context: Context): String =
        relativeDay(timestamp, System.currentTimeMillis(), context)

    /** Localized [relativeDay] against an explicit [now]. */
    fun relativeDay(timestamp: Long, now: Long, context: Context): String =
        relativeDay(
            timestamp, now,
            context.getString(R.string.day_today),
            context.getString(R.string.day_yesterday)
        )

    /**
     * One day-bucketed label shared by every [relativeDay] entry point. The
     * bucket count is a calendar-date difference (not elapsed ms), so a DST
     * 23/25-hour day can never stretch "Yesterday" into a neighbouring label.
     */
    private fun relativeDay(
        timestamp: Long,
        now: Long,
        todayLabel: String,
        yesterdayLabel: String
    ): String {
        if (timestamp <= 0L) return ""
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        return when (calendarDaysBetween(from = timestamp, to = now)) {
            in Long.MIN_VALUE..0L -> todayLabel
            1L -> yesterdayLabel
            in 2L..6L ->
                then.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()).orEmpty()
            else -> java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(then.time)
        }
    }

    /** Whole local-calendar days between two instants (DST-safe: counts dates). */
    private fun calendarDaysBetween(from: Long, to: Long): Long {
        val zone = ZoneId.systemDefault()
        return ChronoUnit.DAYS.between(
            Instant.ofEpochMilli(from).atZone(zone).toLocalDate(),
            Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
        )
    }
}
