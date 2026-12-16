package com.nova.downloader.core.common

import android.content.Context
import java.io.File

/**
 * Captures whether this process began with no NOVA settings file. The decision
 * is written once, so upgrading an existing installation does not suddenly
 * replay first-run onboarding.
 *
 * The marker lives in [Context.getNoBackupFilesDir] on purpose: Auto Backup
 * and device-to-device transfer must not carry install state to a new device.
 * `0` means "not eligible"; any other content (including a marker truncated by
 * a crash) is treated as eligible, so the failure direction is "show onboarding
 * again", never "skip it silently".
 *
 * Builds before 2 Dec 2026 kept the flag in the backed-up `nova_install_state`
 * SharedPreferences; [initialize] migrates that value and removes the legacy
 * key so no second copy remains in backup.
 */
object FirstRunState {
    private const val LEGACY_PREFS = "nova_install_state"
    private const val LEGACY_KEY_FIRST_RUN_ELIGIBLE = "first_run_eligible"
    private const val MARKER_FILE = "first_run_eligible"

    fun initialize(context: Context) {
        val marker = markerFile(context)
        if (marker.exists()) return

        val eligible = legacyEligibility(context) ?: !settingsFile(context).exists()
        val written = runCatching {
            marker.parentFile?.mkdirs()
            marker.writeText(if (eligible) "1" else "0")
        }.isSuccess
        if (!written) return
        // The old preference was backed up; once its value is in the private
        // marker it must not survive in a restorable form.
        context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(LEGACY_KEY_FIRST_RUN_ELIGIBLE)
            .apply()
    }

    fun isEligible(context: Context): Boolean {
        val marker = markerFile(context)
        if (marker.isFile) {
            // Only an explicit "0" suppresses onboarding.
            return runCatching { marker.readText().trim() != "0" }.getOrDefault(true)
        }
        // Defensive: initialize() runs in Application.onCreate, but tests and
        // tooling may ask first. Compute the same answer without writing.
        return legacyEligibility(context) ?: !settingsFile(context).exists()
    }

    private fun markerFile(context: Context): File =
        File(context.noBackupFilesDir, MARKER_FILE)

    private fun settingsFile(context: Context): File =
        File(context.filesDir, "datastore/nova_settings.preferences_pb")

    private fun legacyEligibility(context: Context): Boolean? {
        val prefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(LEGACY_KEY_FIRST_RUN_ELIGIBLE)) return null
        return prefs.getBoolean(LEGACY_KEY_FIRST_RUN_ELIGIBLE, false)
    }
}
