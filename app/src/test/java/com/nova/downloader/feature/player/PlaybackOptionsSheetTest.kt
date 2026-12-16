package com.nova.downloader.feature.player

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.NovaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The sheet is the single place for speed, aspect, track and loop choices; the
 * callbacks are verified without MediaController so the wiring stays cheap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackOptionsSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var lastSpeed: Float? = null
    private var lastAspect: PlayerAspectMode? = null
    private var subtitleOff = 0
    private var audioAuto = 0
    private var lastLoop: Boolean? = null
    private var dismisses = 0

    private fun showSheet() {
        composeRule.setContent {
            NovaTheme {
                PlaybackOptionsSheet(
                    speed = 1f,
                    aspectMode = PlayerAspectMode.FIT,
                    textTracks = emptyList(),
                    audioTracks = emptyList(),
                    selectedTextId = null,
                    selectedAudioId = null,
                    loopEnabled = false,
                    onSpeedSelected = { lastSpeed = it },
                    onAspectSelected = { lastAspect = it },
                    onTextSelected = { if (it == null) subtitleOff++ },
                    onAudioSelected = { if (it == null) audioAuto++ },
                    onLoopChanged = { lastLoop = it },
                    onDismiss = { dismisses++ }
                )
            }
        }
    }

    @Test
    fun speed_aspect_subtitle_audio_and_loop_report_choices() {
        showSheet()

        composeRule.onNodeWithTag("player-option-speed-0.5")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(0.5f, lastSpeed ?: 0f, 0.001f)

        composeRule.onNodeWithTag("player-option-speed-2.0")
            .assertIsDisplayed()
            .performClick()
        assertEquals(2f, lastSpeed ?: 0f, 0.001f)

        composeRule.onNodeWithTag("player-option-aspect-zoom")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(PlayerAspectMode.ZOOM, lastAspect)

        composeRule.onNodeWithTag("player-option-subtitle-off")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, subtitleOff)

        composeRule.onNodeWithTag("player-option-audio-auto")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, audioAuto)

        composeRule.onNodeWithTag("player-option-loop").performScrollTo().performClick()
        assertTrue(lastLoop == true)

        composeRule.onNodeWithTag("player-options-close")
            .assertContentDescriptionEquals("Close")
            .performClick()
        assertEquals(1, dismisses)
    }
}
