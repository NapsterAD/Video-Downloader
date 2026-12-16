package com.nova.downloader.feature.settings

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.BuildConfig
import com.nova.downloader.FakeDownloadRepository
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.designsystem.NovaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var storeScope: CoroutineScope
    private lateinit var storeFile: File
    private lateinit var settingsStore: SettingsDataStore
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        storeFile = File(context.filesDir, "settings-ui-${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = storeScope,
            produceFile = { storeFile }
        )
        settingsStore = SettingsDataStore.forTest(dataStore)
        viewModel = SettingsViewModel(
            store = settingsStore,
            repository = FakeDownloadRepository()
        )
    }

    @After
    fun tearDown() {
        storeScope.cancel()
        storeFile.delete()
    }

    @Test
    fun main_settings_hides_download_location_and_search_finds_downloads_by_location() {
        composeRule.setContent {
            NovaTheme {
                SettingsScreen(
                    onBack = {},
                    viewModel = viewModel
                )
            }
        }

        composeRule.onNodeWithTag("settings-storage-location").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-search").performTextInput("location")
        composeRule.onNodeWithTag("settings-category-parallel").assertIsDisplayed()
    }

    @Test
    fun downloads_settings_displays_download_location_section() {
        composeRule.setContent {
            NovaTheme {
                DownloadsSettingsScreen(
                    onBack = {},
                    viewModel = viewModel
                )
            }
        }

        composeRule.onNodeWithTag("settings-storage-location").assertIsDisplayed()
        composeRule.onNodeWithText("Downloads folder").assertIsDisplayed()
        composeRule.onNodeWithText("Movies/Nova · audio in Music/Nova").assertIsDisplayed()
    }

    @Test
    fun storage_privacy_aligns_all_files_access_with_standard_rows() {
        composeRule.setContent {
            NovaTheme {
                StoragePrivacySettingsScreen(
                    onBack = {},
                    onOpenVault = {},
                    viewModel = viewModel
                )
            }
        }

        composeRule.onNodeWithTag("settings-storage-location").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-all-files-access")
            .performScrollTo()
            .assertIsDisplayed()

        val vaultLeft = composeRule
            .onNodeWithText("Vault", useUnmergedTree = true)
            .getBoundsInRoot()
            .left
        val allFilesTitleLeft = composeRule
            .onNodeWithText("All files access", useUnmergedTree = true)
            .getBoundsInRoot()
            .left
        val allFilesNoteLeft = composeRule
            .onNodeWithText(
                "Reserved for advanced file tools. Normal downloads use MediaStore and do not need this special system access.",
                useUnmergedTree = true
            )
            .getBoundsInRoot()
            .left

        assertEquals(vaultLeft, allFilesTitleLeft)
        assertEquals(vaultLeft, allFilesNoteLeft)
    }

    @Test
    fun downloads_settings_configures_cobalt_and_respects_flavor_yt_dlp_visibility() {
        composeRule.setContent {
            NovaTheme {
                DownloadsSettingsScreen(
                    onBack = {},
                    viewModel = viewModel
                )
            }
        }

        if (BuildConfig.FULL_EXTRACTION_ENABLED) {
            composeRule.onNodeWithTag("settings-yt-dlp-toggle")
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithTag("settings-yt-dlp-update")
                .performScrollTo()
                .assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag("settings-yt-dlp-toggle").assertDoesNotExist()
            composeRule.onNodeWithTag("settings-yt-dlp-update").assertDoesNotExist()
        }

        composeRule.onNodeWithTag("settings-cobalt-toggle")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings-extraction-health")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cobalt-endpoint")
            .performScrollTo()
            .performClick()

        composeRule.onNodeWithTag("cobalt-endpoint-input")
            .performTextInput("https://cobalt.selfhost.example")
        composeRule.onNodeWithTag("cobalt-apikey-input")
            .performTextInput("test-key-42")
        composeRule.onNodeWithTag("cobalt-save-btn")
            .performClick()

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cobalt-endpoint-input").assertDoesNotExist()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking { settingsStore.settings.first().cobaltEnabled }
        }
        val saved = runBlocking { settingsStore.settings.first() }
        assertEquals("https://cobalt.selfhost.example/", saved.cobaltEndpointUrl)
        assertEquals("test-key-42", saved.cobaltApiKey)
    }
}
