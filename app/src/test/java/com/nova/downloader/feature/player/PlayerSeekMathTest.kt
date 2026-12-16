package com.nova.downloader.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The double-tap split and the clamped seek target are small, but a wrong
 * clamp either jumps past the end of a clip or rewinds below zero. They are
 * pure functions so this stays a fast JVM test.
 */
class PlayerSeekMathTest {

    @Test
    fun right_half_seeks_forward_and_left_half_rewinds() {
        assertTrue(isForwardSeekTap(x = 501f, width = 1000))
        assertTrue(isForwardSeekTap(x = 999f, width = 1000))
        assertFalse(isForwardSeekTap(x = 500f, width = 1000))
        assertFalse(isForwardSeekTap(x = 0f, width = 1000))
    }

    @Test
    fun a_zero_width_surface_never_reports_forward() {
        assertFalse(isForwardSeekTap(x = 10f, width = 0))
        assertFalse(isForwardSeekTap(x = 10f, width = -1))
    }

    @Test
    fun seek_target_adds_the_delta_inside_the_clip() {
        assertEquals(15_000L, clampedSeekPosition(5_000L, 10_000L, 20_000L))
        assertEquals(0L, clampedSeekPosition(5_000L, -10_000L, 20_000L))
        assertEquals(20_000L, clampedSeekPosition(18_000L, 10_000L, 20_000L))
    }

    @Test
    fun seek_target_never_moves_when_the_duration_is_unknown() {
        assertEquals(0L, clampedSeekPosition(5_000L, 10_000L, 0L))
        assertEquals(0L, clampedSeekPosition(5_000L, 10_000L, -1L))
    }
}
