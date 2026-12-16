package com.nova.downloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.feature.downloads.DownloadsScreen
import com.nova.downloader.feature.downloads.DownloadsViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadsScreenStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun empty_queue_explains_the_state_and_offers_the_browser() {
        var browsed = false
        val viewModel = DownloadsViewModel(FakeDownloadRepository(), FakeDownloadController())

        composeRule.setContent {
            NovaTheme {
                DownloadsScreen(
                    onBrowse = { browsed = true },
                    viewModel = viewModel
                )
            }
        }

        composeRule.onNodeWithText("No downloads yet").assertIsDisplayed()
        composeRule.onNodeWithText("Open browser").assertIsDisplayed().performClick()
        assertTrue(browsed)
    }
}
