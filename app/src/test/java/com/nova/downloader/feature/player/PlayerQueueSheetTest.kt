package com.nova.downloader.feature.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.LibraryItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The full queue sheet is the player's only way to jump to an arbitrary item
 * in a long queue. The current row is a dismiss target, not a re-selection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerQueueSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun item(id: String) = LibraryItem(
        id = id,
        title = "Title $id",
        fileName = "$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1_024L
    )

    private val queue = listOf(item("a"), item("b"), item("c"))

    @Test
    fun tapping_a_non_current_row_selects_that_item() {
        var selected: LibraryItem? = null
        var dismisses = 0
        composeRule.setContent {
            NovaTheme {
                PlayerQueueSheet(
                    queue = queue,
                    currentId = "a",
                    onSelect = { selected = it },
                    onDismiss = { dismisses++ }
                )
            }
        }

        composeRule.onNodeWithText("Queue").assertIsDisplayed()
        composeRule.onAllNodesWithTag("player-queue-row")[1].performClick()

        assertEquals("b", selected?.id)
        assertEquals(0, dismisses)
    }

    @Test
    fun tapping_the_current_row_dismisses_without_reselecting() {
        var selected: LibraryItem? = null
        var dismisses = 0
        composeRule.setContent {
            NovaTheme {
                PlayerQueueSheet(
                    queue = queue,
                    currentId = "a",
                    onSelect = { selected = it },
                    onDismiss = { dismisses++ }
                )
            }
        }

        composeRule.onAllNodesWithTag("player-queue-row")[0].performClick()

        assertEquals(null, selected)
        assertEquals(1, dismisses)
    }

    @Test
    fun the_close_button_and_an_empty_queue_stay_reachable() {
        var dismisses = 0
        composeRule.setContent {
            NovaTheme {
                PlayerQueueSheet(
                    queue = emptyList(),
                    currentId = "a",
                    onSelect = {},
                    onDismiss = { dismisses++ }
                )
            }
        }

        composeRule.onNodeWithText("Queue is empty").assertIsDisplayed()
        composeRule.onNodeWithTag("player-queue-close").performClick()

        assertEquals(1, dismisses)
    }
}
