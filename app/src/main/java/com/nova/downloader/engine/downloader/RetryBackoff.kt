package com.nova.downloader.engine.downloader

/**
 * The retry backoff ladder, shared by the engine (which waits) and the UI
 * (which counts down). One table means the row's "Retrying in 3s" can never
 * disagree with the moment the coordinator actually admits the task again.
 */
object RetryBackoff {

    /** Backoff window per attempt, in order: 1 s, 3 s, 8 s. */
    private val delays = listOf(1_000L, 3_000L, 8_000L)

    /** Window for a task that has failed [attempts] times (0 for the first). */
    fun millisFor(attempts: Int): Long =
        delays.getOrNull((attempts - 1).coerceAtLeast(0)) ?: 0L

    /** Number of retries the ladder allows before a task is failed for good. */
    val maxAttempts: Int get() = delays.size
}
