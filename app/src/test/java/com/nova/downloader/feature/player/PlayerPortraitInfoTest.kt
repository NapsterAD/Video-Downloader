package com.nova.downloader.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.LibraryItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The portrait information panel is where speed, tracks and Up next live, so
 * its callbacks are verified without a running player.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerPortraitInfoTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun item(id: String) = LibraryItem(
        id = id,
        title = "Title $id",
        fileName = "$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 2_048L
    )

    private fun showInfo(
        upNext: List<LibraryItem> = listOf(item("next")),
        showQueue: Boolean = true,
        onOpenOptions: () -> Unit = {},
        onToggleLoop: () -> Unit = {},
        onPlayItem: (LibraryItem) -> Unit = {}
    ) {
        composeRule.setContent {
            NovaTheme {
                PlayerPortraitInfo(
                    title = "Sample 5s",
                    subtitle = "Video · 2.7 MB",
                    speed = 1.5f,
                    loopEnabled = false,
                    subtitleValue = "Off",
                    audioValue = "Auto",
                    upNext = upNext,
                    showQueue = showQueue,
                    onOpenOptions = onOpenOptions,
                    onToggleLoop = onToggleLoop,
                    onPlayItem = onPlayItem
                )
            }
        }
    }

    @Test
    fun quick_actions_open_options_loop_toggles_and_up_next_plays() {
        val next = item("next")
        var options = 0
        var loops = 0
        var played: LibraryItem? = null
        showInfo(
            upNext = listOf(next),
            onOpenOptions = { options++ },
            onToggleLoop = { loops++ },
            onPlayItem = { played = it }
        )

        composeRule.onNodeWithTag("portrait-speed").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("portrait-subtitles").performClick()
        composeRule.onNodeWithTag("portrait-audio").performClick()
        assertEquals(3, options)

        composeRule.onNodeWithTag("portrait-loop").performClick()
        assertEquals(1, loops)

        composeRule.onNodeWithTag("portrait-up-next-row").assertIsDisplayed().performClick()
        assertEquals(next.id, played?.id)
    }

    @Test
    fun empty_queue_has_no_up_next_rows() {
        showInfo(upNext = emptyList())
        composeRule.onNodeWithTag("portrait-up-next-row").assertDoesNotExist()
    }

    @Test
    fun private_items_hide_the_up_next_section() {
        showInfo(upNext = listOf(item("next")), showQueue = false)
        composeRule.onNodeWithTag("portrait-up-next-row").assertDoesNotExist()
    }

    @Test
    fun font_scale_200_wraps_quick_actions_into_two_rows() {
        composeRule.setContent {
            NovaTheme {
                CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                    Box(Modifier.width(360.dp)) {
                        PlayerPortraitInfo(
                            title = "Sample 5s",
                            subtitle = "Video · 2.7 MB",
                            speed = 1f,
                            loopEnabled = false,
                            subtitleValue = "Off",
                            audioValue = "Auto",
                            upNext = emptyList(),
                            showQueue = true,
                            onOpenOptions = {},
                            onToggleLoop = {},
                            onPlayItem = {}
                        )
                    }
                }
            }
        }

        val speedBounds = composeRule.onNodeWithTag("portrait-speed").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val subtitlesBounds = composeRule.onNodeWithTag("portrait-subtitles").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val audioBounds = composeRule.onNodeWithTag("portrait-audio").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val loopBounds = composeRule.onNodeWithTag("portrait-loop").assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertEquals(speedBounds.top, subtitlesBounds.top)
        assertEquals(audioBounds.top, loopBounds.top)
        assertEquals(true, audioBounds.top >= speedBounds.bottom)
    }
}
