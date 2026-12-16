package com.nova.downloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryFilter
import com.nova.downloader.feature.library.LibraryScreen
import com.nova.downloader.feature.library.LibraryViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryScreenStateTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun empty_video_filter_names_the_filter_and_offers_the_browser() {
        var browsed = false
        val repository = FakeDownloadRepository()
        repository.seed(
            DownloadTask(
                id = "a",
                title = "Weekend playlist",
                sourceUrl = "https://cdn.example.com/a.mp3",
                format = "MP3",
                quality = "128kbps",
                totalBytes = 100,
                downloadedBytes = 100,
                status = DownloadStatus.COMPLETED,
                mimeType = "audio/mpeg",
                destinationPath = "/downloads/a.mp3",
                updatedAt = 200
            )
        )
        val viewModel = LibraryViewModel(
            repository,
            FakeDownloadFileManager(),
            FakeAvMuxer(),
            FakeVaultRepository(repository)
        )
        viewModel.setFilter(LibraryFilter.VIDEOS)

        composeRule.setContent {
            NovaTheme {
                LibraryScreen(
                    onPlay = {},
                    onBrowse = { browsed = true },
                    viewModel = viewModel
                )
            }
        }

        composeRule.onNodeWithText("No videos yet").assertIsDisplayed()
        composeRule.onNodeWithText("Open browser")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(browsed)
    }
}
