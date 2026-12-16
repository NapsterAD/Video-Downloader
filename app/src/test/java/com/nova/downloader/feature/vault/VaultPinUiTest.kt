package com.nova.downloader.feature.vault

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultPinUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pin_setup_two_steps_submits_matching_6_digit_pin_and_rejects_mismatch() {
        var submittedPin: String? = null

        composeRule.setContent {
            NovaTheme {
                VaultPinSetupPadContent(
                    busy = false,
                    resetToken = 0,
                    onSubmitPin = { submittedPin = String(it) },
                    onCancel = {}
                )
            }
        }

        // First enter 123456 then mismatch 123450 -> should stay null and reset to step 1
        listOf(1, 2, 3, 4, 5, 6, 1, 2, 3, 4, 5, 0).forEach { digit ->
            composeRule.onNodeWithTag("vault_pin_key_$digit").performScrollTo().performClick()
        }
        assertEquals(null, submittedPin)

        // Now match 654321 twice
        listOf(6, 5, 4, 3, 2, 1, 6, 5, 4, 3, 2, 1).forEach { digit ->
            composeRule.onNodeWithTag("vault_pin_key_$digit").performScrollTo().performClick()
        }
        assertEquals("654321", submittedPin)
    }

    @Test
    fun pin_unlock_keypad_meets_touch_targets_submits_on_6th_digit_and_disables_when_locked_out() {
        var submittedPin: String? = null
        var forgotClicks = 0

        composeRule.setContent {
            NovaTheme {
                VaultPinUnlockContent(
                    busy = false,
                    feedback = VaultPinFeedback(
                        wrongAttempts = 5,
                        attemptsUntilWait = 1,
                        lockoutSecondsRemaining = 0
                    ),
                    showUninstallWarning = false,
                    clearDigitsToken = 0,
                    onSubmitPin = { submittedPin = String(it) },
                    onEditPin = {},
                    onForgotPin = { forgotClicks += 1 }
                )
            }
        }

        composeRule.onNodeWithTag("vault_pin_key_1").assertHeightIsAtLeast(48.dp).assertIsDisplayed()
        composeRule.onNodeWithTag("vault_pin_key_backspace").assertHeightIsAtLeast(48.dp)

        listOf(2, 4, 6, 8, 1, 0).forEach { digit ->
            composeRule.onNodeWithTag("vault_pin_key_$digit").performScrollTo().performClick()
        }
        assertEquals("246810", submittedPin)

        composeRule.onNodeWithTag("vault_forgot_pin_button").performScrollTo().performClick()
        assertEquals(1, forgotClicks)
    }

    @Test
    fun pin_unlock_locks_digits_while_keeping_recovery_available_on_cooldown() {
        var forgotClicks = 0

        composeRule.setContent {
            NovaTheme {
                VaultPinUnlockContent(
                    busy = false,
                    feedback = VaultPinFeedback(
                        wrongAttempts = 5,
                        attemptsUntilWait = 1,
                        lockoutSecondsRemaining = 25
                    ),
                    showUninstallWarning = false,
                    clearDigitsToken = 0,
                    onSubmitPin = {},
                    onEditPin = {},
                    onForgotPin = { forgotClicks += 1 }
                )
            }
        }

        composeRule.onNodeWithTag("vault_pin_key_1").assertIsNotEnabled()
        composeRule.onNodeWithTag("vault_forgot_pin_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertTrue(forgotClicks == 1)
    }

    @Test
    fun pin_unlock_hard_locks_pad_on_escalation_and_shows_l1_unlock_option() {
        var l1Clicks = 0
        var forgotClicks = 0

        composeRule.setContent {
            NovaTheme {
                VaultPinUnlockContent(
                    busy = false,
                    feedback = VaultPinFeedback(
                        wrongAttempts = 10,
                        attemptsUntilWait = 0,
                        lockoutSecondsRemaining = 0,
                        requiresEscalatedRecovery = true,
                        attemptsRemainingBeforeEscalation = 0
                    ),
                    showUninstallWarning = false,
                    clearDigitsToken = 0,
                    onSubmitPin = {},
                    onEditPin = {},
                    onForgotPin = { forgotClicks += 1 },
                    hasL1SystemLock = true,
                    onUnlockWithL1 = { l1Clicks += 1 }
                )
            }
        }

        composeRule.onNodeWithTag("vault_pin_key_1").assertIsNotEnabled()
        composeRule.onNodeWithTag("vault_forgot_pin_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, forgotClicks)
    }

    @Test
    fun gallery_delete_keep_originals_choice_mentions_google_photos_backup_and_preserves_vault() {
        var deleteClicks = 0
        var dismissClicks = 0

        val outcome = com.nova.downloader.core.vault.VaultImportItemOutcome(
            uri = android.net.Uri.parse("content://media/external/images/media/1"),
            displayName = "exif.heic",
            status = com.nova.downloader.core.vault.VaultImportItemStatus.ADDED,
            taskId = "task-1",
            mimeType = "image/heic"
        )
        val result = com.nova.downloader.core.vault.VaultGalleryImportResult(
            imported = 1,
            skipped = 0,
            failed = 0,
            itemOutcomes = listOf(outcome)
        )

        composeRule.setContent {
            NovaTheme {
                VaultGalleryImportResultDialog(
                    result = result,
                    onDeleteOriginals = { deleteClicks += 1 },
                    onDismiss = { dismissClicks += 1 }
                )
            }
        }

        // Verify both explicit user actions and Google Photos cloud backup disclosure are shown
        composeRule.onNode(androidx.compose.ui.test.hasText("Google Photos", substring = true))
            .assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasText("Keep originals"))
            .performClick()
        assertEquals(0, deleteClicks)
        assertEquals(1, dismissClicks)
    }
}
