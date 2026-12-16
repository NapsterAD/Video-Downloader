package com.nova.downloader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.FirstRunState
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * First-run eligibility must survive an upgrade but not a backup restore, so
 * the marker lives in noBackupFilesDir and the old backed-up pref is migrated
 * then removed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FirstRunStateTest {

    private lateinit var context: Context
    private lateinit var marker: File
    private lateinit var settings: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        marker = File(context.noBackupFilesDir, "first_run_eligible")
        settings = File(context.filesDir, "datastore/nova_settings.preferences_pb")
        clearState()
    }

    @After
    fun tearDown() {
        clearState()
    }

    private fun clearState() {
        marker.delete()
        settings.delete()
        context.getSharedPreferences("nova_install_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun fresh_install_is_eligible_and_writes_the_marker_outside_backup() {
        FirstRunState.initialize(context)

        assertTrue(FirstRunState.isEligible(context))
        assertTrue(marker.isFile)
        assertFalse(File(context.filesDir, "first_run_eligible").exists())
    }

    @Test
    fun existing_settings_file_means_this_is_not_a_first_run() {
        settings.parentFile?.mkdirs()
        settings.writeText("settings")
        FirstRunState.initialize(context)

        assertFalse(FirstRunState.isEligible(context))
        assertTrue(marker.isFile)
    }

    @Test
    fun legacy_backed_up_flag_is_migrated_and_removed() {
        settings.parentFile?.mkdirs()
        settings.writeText("settings")
        context.getSharedPreferences("nova_install_state", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("first_run_eligible", true)
            .commit()

        FirstRunState.initialize(context)

        assertTrue(FirstRunState.isEligible(context))
        val legacy = context.getSharedPreferences("nova_install_state", Context.MODE_PRIVATE)
        assertFalse(legacy.contains("first_run_eligible"))
    }

    @Test
    fun truncated_marker_fails_towards_showing_onboarding() {
        marker.writeText("")

        assertTrue(FirstRunState.isEligible(context))
    }
}
