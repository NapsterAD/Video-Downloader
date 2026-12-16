package com.nova.downloader.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Downloads stat strip and the Settings storage card must agree on the
 * same volume arithmetic. These pin the clamping rules without depending on a
 * mounted filesystem.
 */
class StorageUsageTest {

    @Test
    fun `used is total minus free and system fills the remainder`() {
        val info = storageInfo(total = 100_000L, free = 40_000L, storedBytes = 15_000L)

        assertEquals(100_000L, info.total)
        assertEquals(40_000L, info.free)
        assertEquals(60_000L, info.used)
        assertEquals(15_000L, info.nova)
        assertEquals(45_000L, info.system)
    }

    @Test
    fun `nova is clamped so it can never exceed used space`() {
        val info = storageInfo(total = 10_000L, free = 1_000L, storedBytes = 90_000L)

        assertEquals(9_000L, info.used)
        assertEquals(9_000L, info.nova)
        assertEquals(0L, info.system)
    }

    @Test
    fun `negative inputs collapse to zero rather than producing negative stats`() {
        val info = storageInfo(total = -5L, free = -1L, storedBytes = -2L)

        assertEquals(0L, info.total)
        assertEquals(0L, info.free)
        assertEquals(0L, info.used)
        assertEquals(0L, info.nova)
        assertEquals(0L, info.system)
    }

    @Test
    fun `free above total cannot underflow used space`() {
        val info = storageInfo(total = 2_000L, free = 5_000L, storedBytes = 500L)

        assertEquals(2_000L, info.total)
        assertEquals(2_000L, info.free)
        assertEquals(0L, info.used)
        assertEquals(0L, info.nova)
        assertEquals(0L, info.system)
    }
}
