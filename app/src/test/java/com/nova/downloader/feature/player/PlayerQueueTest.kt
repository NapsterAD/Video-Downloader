package com.nova.downloader.feature.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.nova.downloader.core.model.LibraryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pure queue/aspect/label rules used by the redesigned player chrome. These
 * are deliberately separated from the MediaController so the fallback paths
 * (item missing from the queue, unlabeled tracks) stay cheap to verify.
 *
 * Robolectric is required only for [Format] labels, whose language
 * normalisation calls into android.text.TextUtils.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerQueueTest {

    private fun item(id: String) = LibraryItem(
        id = id,
        title = "Title $id",
        fileName = "$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1_024L
    )

    @Test
    fun queue_window_splits_previous_next_and_up_next() {
        val first = item("a")
        val current = item("b")
        val third = item("c")
        val fourth = item("d")

        val window = queueWindow(listOf(first, current, third, fourth), current.id)

        assertEquals(first, window.previous)
        assertEquals(third, window.next)
        assertEquals(listOf(third, fourth), window.upNext)
    }

    @Test
    fun item_missing_from_the_queue_has_no_neighbours() {
        val window = queueWindow(listOf(item("a"), item("b")), "preview")

        assertNull(window.previous)
        assertNull(window.next)
        assertTrue(window.upNext.isEmpty())
    }

    @Test
    fun first_and_last_items_only_expose_one_neighbour() {
        val first = item("a")
        val last = item("z")

        val head = queueWindow(listOf(first, item("b")), first.id)
        assertNull(head.previous)
        assertEquals("b", head.next?.id)

        val tail = queueWindow(listOf(item("y"), last), last.id)
        assertEquals("y", tail.previous?.id)
        assertNull(tail.next)
        assertTrue(tail.upNext.isEmpty())
    }

    @Test
    fun aspect_modes_cycle_fit_fill_zoom_and_back() {
        assertEquals(PlayerAspectMode.FILL, PlayerAspectMode.FIT.next())
        assertEquals(PlayerAspectMode.ZOOM, PlayerAspectMode.FILL.next())
        assertEquals(PlayerAspectMode.FIT, PlayerAspectMode.ZOOM.next())
    }

    @Test
    fun speed_options_include_the_designs_full_range() {
        assertEquals(0.5f, PLAYBACK_SPEEDS.first(), 0.001f)
        assertEquals(2f, PLAYBACK_SPEEDS.last(), 0.001f)
        assertTrue(PLAYBACK_SPEEDS.contains(1f))
        assertTrue(PLAYBACK_SPEEDS.contains(1.5f))
    }

    @Test
    fun track_label_prefers_container_label_then_language_then_position() {
        assertEquals(
            "Director commentary",
            trackOptionLabel(Format.Builder().setLabel("Director commentary").build(), 2)
        )
        assertEquals(
            "EN",
            trackOptionLabel(Format.Builder().setLanguage("en").build(), 1)
        )
        assertEquals("Track 2", trackOptionLabel(Format.Builder().build(), 1))
    }

    @Test
    fun selected_track_option_id_restores_overridden_selection_only() {
        val group = TrackGroup(
            "audio",
            Format.Builder().setSampleMimeType("audio/mp4a-latm").setLanguage("en").build(),
            Format.Builder().setSampleMimeType("audio/mp4a-latm").setLanguage("es").build()
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    group,
                    false,
                    intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
                    booleanArrayOf(false, true)
                )
            )
        )
        val defaultParams = TrackSelectionParameters.Builder().build()
        assertNull(selectedTrackOptionId(tracks, defaultParams, C.TRACK_TYPE_AUDIO))

        val overridden = defaultParams.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group, 1))
            .build()
        assertEquals("audio:1", selectedTrackOptionId(tracks, overridden, C.TRACK_TYPE_AUDIO))

        val disabled = overridden.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        assertNull(selectedTrackOptionId(tracks, disabled, C.TRACK_TYPE_AUDIO))
    }
}
