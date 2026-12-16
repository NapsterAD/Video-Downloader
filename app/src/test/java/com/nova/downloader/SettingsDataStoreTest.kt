package com.nova.downloader

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.datastore.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * The real Preferences DataStore file, read through two consecutive store
 * instances: this is the persistence path a process restart uses, not just an
 * in-memory default check. Values that must be clamped are asserted too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsDataStoreTest {

    private lateinit var context: Context
    private lateinit var file: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        file = File(context.filesDir, "settings-${UUID.randomUUID()}.preferences_pb")
    }

    private fun openStore(): Pair<SettingsDataStore, CoroutineScope> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { file }
        )
        return SettingsDataStore.forTest(dataStore) to scope
    }

    @Test
    fun settings_survive_reopening_the_same_file() = runBlocking {
        val (first, firstScope) = openStore()
        try {
            first.setWifiOnly(false)
            first.setConcurrency(9)
            first.setSecureDnsEnabled(false)
            first.setAllowLocalNetwork(true)
            first.setSearchEngine("bing")
            first.setThemeMode("dark")

            val written = first.settings.first()
            assertFalse(written.wifiOnly)
            assertEquals(2, written.concurrency)
            assertFalse(written.secureDnsEnabled)
            assertTrue(written.allowLocalNetwork)
            assertEquals("bing", written.searchEngine)
        } finally {
            firstScope.cancel()
        }

        // A fresh DataStore over the same file is the restart boundary.
        val (reopened, secondScope) = openStore()
        try {
            val stored = reopened.settings.first()
            assertFalse(stored.wifiOnly)
            assertEquals(2, stored.concurrency)
            assertFalse(stored.secureDnsEnabled)
            assertTrue(stored.allowLocalNetwork)
            assertEquals("bing", stored.searchEngine)
            assertEquals("dark", stored.themeMode)
        } finally {
            secondScope.cancel()
            file.delete()
        }
    }

    @Test
    fun unknown_enum_like_values_fall_back_to_safe_defaults() = runBlocking {
        val (store, scope) = openStore()
        try {
            store.setSearchEngine("not-an-engine")
            store.setThemeMode("not-a-theme")

            val settings = store.settings.first()
            assertEquals("duckduckgo", settings.searchEngine)
            assertEquals("dark", settings.themeMode)
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test
    fun custom_download_tree_uri_persists_and_clears_cleanly() = runBlocking {
        val (store, scope) = openStore()
        try {
            val safUri = "content://com.android.externalstorage.documents/tree/primary%3AMovies%2FCustom"
            store.setCustomDownloadTreeUri(safUri)
            assertEquals(safUri, store.settings.first().customDownloadTreeUri)

            store.setCustomDownloadTreeUri(null)
            assertEquals("", store.settings.first().customDownloadTreeUri)
        } finally {
            scope.cancel()
            file.delete()
        }
    }
}
