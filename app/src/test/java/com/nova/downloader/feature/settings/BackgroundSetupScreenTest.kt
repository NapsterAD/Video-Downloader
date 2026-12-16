package com.nova.downloader.feature.settings

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.designsystem.NovaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BackgroundSetupScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [35])
    fun onboarding_api35_shows_essential_optional_all_files_and_vault_note_without_read_media() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(nm).setNotificationsEnabled(false)

        val requestable = requestableEssentialPermissions(app)
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), requestable)
        assertFalse(requestable.any { it.startsWith("android.permission.READ_MEDIA_") })

        var completed = false
        composeRule.setContent {
            NovaTheme {
                BackgroundSetupScreen(
                    onBack = {},
                    onComplete = { completed = true },
                    autoRequestNotifications = true
                )
            }
        }

        composeRule.onNodeWithText("Set up NOVA").assertIsDisplayed()
        composeRule.onNodeWithText("1 of 3 essential ready").assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-notifications").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-battery").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-storage").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ready · scoped MediaStore saves to Movies/Nova")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-all-files").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("setup-note-vault").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Private Vault is set up separately.").assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding-allow-cta").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding-skip-cta").performScrollTo().performClick()
        assertTrue(completed)
    }

    @Test
    @Config(sdk = [35])
    fun onboarding_api35_when_all_essential_granted_shows_continue_to_nova() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(nm).setNotificationsEnabled(true)
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIgnoringBatteryOptimizations(app.packageName, true)

        var completed = false
        composeRule.setContent {
            NovaTheme {
                BackgroundSetupScreen(
                    onBack = {},
                    onComplete = { completed = true },
                    autoRequestNotifications = true
                )
            }
        }

        composeRule.onNodeWithText("3 of 3 essential ready").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding-allow-cta").assertDoesNotExist()
        composeRule.onNodeWithTag("onboarding-finish-cta").performScrollTo().performClick()
        assertTrue(completed)
    }

    @Test
    @Config(sdk = [28])
    fun onboarding_api28_shows_legacy_storage_and_hides_api30_all_files() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(nm).setNotificationsEnabled(true)
        shadowOf(app).denyPermissions(
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            Manifest.permission.READ_EXTERNAL_STORAGE
        )

        val requestable = requestableEssentialPermissions(app)
        assertEquals(
            listOf(
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ),
            requestable
        )

        composeRule.setContent {
            NovaTheme {
                BackgroundSetupScreen(
                    onBack = {},
                    onComplete = {},
                    autoRequestNotifications = true
                )
            }
        }

        composeRule.onNodeWithText("1 of 3 essential ready").assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-storage").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Storage access needed on Android 8–9. Tap to allow.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("setup-card-all-files").assertDoesNotExist()
        composeRule.onNodeWithTag("onboarding-allow-cta").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35])
    fun background_setup_from_settings_uses_management_title() {
        composeRule.setContent {
            NovaTheme {
                BackgroundSetupScreen(
                    onBack = {},
                    onComplete = {},
                    autoRequestNotifications = false
                )
            }
        }

        composeRule.onNodeWithText("Permissions & setup").assertIsDisplayed()
    }
}
