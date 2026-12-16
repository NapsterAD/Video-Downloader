package com.nova.downloader.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nova.downloader.core.model.Bookmark
import com.nova.downloader.core.model.Shortcut
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore("nova_settings")

data class NovaSettings(
    val wifiOnly: Boolean = true,
    val concurrency: Int = 2,
    val progressNotifications: Boolean = true,
    val completionNotifications: Boolean = true,
    val desktopMode: Boolean = false,
    val adBlockEnabled: Boolean = true,
    /** Address-bar search provider: "duckduckgo" | "google" | "bing". */
    val searchEngine: String = "duckduckgo",
    val failedNotifications: Boolean = true,
    val quietNotifications: Boolean = false,
    /** "system" | "light" | "dark" | "amoled". Graphite is the default look. */
    val themeMode: String = "dark",
    /**
     * In-app text multiplier applied on top of the system font scale.
     * 1f = follow the system exactly; 0.85f…1.3f are the supported steps.
     * Kept as a multiplier so an accessibility font scale is never reduced.
     */
    val fontScale: Float = 1f,
    /** Site-extraction (NewPipe) kill-switch: off → sniffed/direct fallback only. */
    val newpipeExtractorEnabled: Boolean = true,
    /** Per-site parser stack kill-switch (Vimeo/Dailymotion/Reddit/… parsers). */
    val siteParsersEnabled: Boolean = true,
    /**
     * Secure DNS (DNS-over-HTTPS via 1.1.1.1 → 8.8.8.8): resolves hosts the
     * local network blocks at the resolver level. App HTTP clients only —
     * the WebView keeps the system resolver.
     */
    val secureDnsEnabled: Boolean = true,
    /**
     * Explicit opt-in for server-side fetches of loopback/LAN/link-local hosts.
     * Off by default; the WebView is never filtered by this setting.
     */
    val allowLocalNetwork: Boolean = false,
    /** Last known upstream release tag seen by the health check ("v0.27.0"). */
    val extractorLatestKnown: String = "",
    /** Wall-clock millis of the last successful health check (24 h cache). */
    val extractorHealthCheckedAt: Long = 0L,
    /** User-selected side for the draggable Browser media FAB. */
    val browserFabOnLeft: Boolean = false,
    /** Vertical position inside the safe Browser viewport, normalized to 0..1. */
    val browserFabYFraction: Float = 0.82f,
    /** The first-run guide is shown once, then remains available from Settings. */
    val setupGuideCompleted: Boolean = false,
    /** User-chosen SAF document tree URI for saving finished downloads, or blank for default Nova folders. */
    val customDownloadTreeUri: String = "",
    /** Full-flavor yt-dlp engine toggle (ignored in `play` flavor). */
    val ytDlpEnabled: Boolean = true,
    /** Self-hosted Cobalt fallback toggle (`POST /` when direct extraction fails). */
    val cobaltEnabled: Boolean = false,
    /** Base URL of the user's self-hosted Cobalt instance, or blank when unconfigured. */
    val cobaltEndpointUrl: String = "",
    /** Optional API key sent as `Authorization: Api-Key <key>` to Cobalt. */
    val cobaltApiKey: String = ""
)

@Singleton
class SettingsDataStore private constructor(
    private val dataStore: DataStore<Preferences>
) {
    /** Production wiring; tests construct the store around a temp-file DataStore. */
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.novaDataStore)

    private val wifiOnlyKey = booleanPreferencesKey("wifi_only")
    private val concurrencyKey = intPreferencesKey("concurrency")
    private val progressKey = booleanPreferencesKey("progress_notifications")
    private val completionKey = booleanPreferencesKey("completion_notifications")
    private val desktopModeKey = booleanPreferencesKey("desktop_mode")
    private val adBlockKey = booleanPreferencesKey("ad_block_enabled")
    private val searchEngineKey = stringPreferencesKey("search_engine")
    private val failedNotificationsKey = booleanPreferencesKey("failed_notifications")
    private val quietNotificationsKey = booleanPreferencesKey("quiet_notifications")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val fontScaleKey = floatPreferencesKey("app_font_scale")
    private val bookmarksKey = stringPreferencesKey("bookmarks")
    private val shortcutsKey = stringPreferencesKey("new_tab_shortcuts")
    // Extraction engine (§10 of the engine upgrade spec).
    private val newpipeEnabledKey = booleanPreferencesKey("newpipe_extractor_enabled")
    private val siteParsersEnabledKey = booleanPreferencesKey("site_parsers_enabled")
    private val secureDnsEnabledKey = booleanPreferencesKey("secure_dns_enabled")
    private val allowLocalNetworkKey = booleanPreferencesKey("allow_local_network")
    private val extractorLatestKey = stringPreferencesKey("extractor_latest_known")
    private val extractorCheckedAtKey = longPreferencesKey("extractor_health_checked_at")
    private val browserFabLeftKey = booleanPreferencesKey("browser_fab_left")
    private val browserFabYFractionKey = floatPreferencesKey("browser_fab_y_fraction")
    private val setupGuideCompletedKey = booleanPreferencesKey("setup_guide_completed")
    private val customDownloadTreeKey = stringPreferencesKey("custom_download_tree_uri")
    private val ytDlpEnabledKey = booleanPreferencesKey("yt_dlp_enabled")
    private val cobaltEnabledKey = booleanPreferencesKey("cobalt_enabled")
    private val cobaltEndpointUrlKey = stringPreferencesKey("cobalt_endpoint_url")
    private val cobaltApiKeyKey = stringPreferencesKey("cobalt_api_key")

    val settings: Flow<NovaSettings> = dataStore.data.map { prefs ->
        NovaSettings(
            wifiOnly = prefs[wifiOnlyKey] ?: true,
            // Honest cap: DownloadCoordinator never runs more than
            // MAX_CONCURRENT (2) transfers, so the setting may not promise 3.
            concurrency = (prefs[concurrencyKey] ?: 2).coerceIn(1, 2),
            progressNotifications = prefs[progressKey] ?: true,
            completionNotifications = prefs[completionKey] ?: true,
            desktopMode = prefs[desktopModeKey] ?: false,
            adBlockEnabled = prefs[adBlockKey] ?: true,
            searchEngine = prefs[searchEngineKey]?.takeIf { it in SEARCH_ENGINES } ?: "duckduckgo",
            failedNotifications = prefs[failedNotificationsKey] ?: true,
            quietNotifications = prefs[quietNotificationsKey] ?: false,
            themeMode = prefs[themeModeKey] ?: "dark",
            fontScale = (prefs[fontScaleKey] ?: 1f).coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE),
            newpipeExtractorEnabled = prefs[newpipeEnabledKey] ?: true,
            siteParsersEnabled = prefs[siteParsersEnabledKey] ?: true,
            secureDnsEnabled = prefs[secureDnsEnabledKey] ?: true,
            allowLocalNetwork = prefs[allowLocalNetworkKey] ?: false,
            extractorLatestKnown = prefs[extractorLatestKey] ?: "",
            extractorHealthCheckedAt = prefs[extractorCheckedAtKey] ?: 0L,
            browserFabOnLeft = prefs[browserFabLeftKey] ?: false,
            browserFabYFraction = (prefs[browserFabYFractionKey] ?: 0.82f)
                .coerceIn(BROWSER_FAB_MIN_Y, BROWSER_FAB_MAX_Y),
            setupGuideCompleted = prefs[setupGuideCompletedKey] ?: false,
            customDownloadTreeUri = prefs[customDownloadTreeKey] ?: "",
            ytDlpEnabled = prefs[ytDlpEnabledKey] ?: true,
            cobaltEnabled = prefs[cobaltEnabledKey] ?: false,
            cobaltEndpointUrl = prefs[cobaltEndpointUrlKey] ?: "",
            cobaltApiKey = prefs[cobaltApiKeyKey] ?: ""
        )
    }

    val wifiOnly: Flow<Boolean> = settings.map { it.wifiOnly }

    suspend fun setWifiOnly(enabled: Boolean) =
        dataStore.edit { it[wifiOnlyKey] = enabled }

    suspend fun setConcurrency(value: Int) =
        dataStore.edit { it[concurrencyKey] = value.coerceIn(1, 2) }

    /** Kill switch for the per-site parser stack (support/rollback lever). */
    suspend fun setSiteParsersEnabled(enabled: Boolean) =
        dataStore.edit { it[siteParsersEnabledKey] = enabled }

    /** Secure DNS (DoH 1.1.1.1 → 8.8.8.8 → system) toggle. */
    suspend fun setSecureDnsEnabled(enabled: Boolean) =
        dataStore.edit { it[secureDnsEnabledKey] = enabled }

    /** Explicit opt-in for downloads from loopback/LAN/link-local hosts. */
    suspend fun setAllowLocalNetwork(enabled: Boolean) =
        dataStore.edit { it[allowLocalNetworkKey] = enabled }

    suspend fun setProgressNotifications(enabled: Boolean) =
        dataStore.edit { it[progressKey] = enabled }

    suspend fun setCompletionNotifications(enabled: Boolean) =
        dataStore.edit { it[completionKey] = enabled }

    suspend fun setDesktopMode(enabled: Boolean) =
        dataStore.edit { it[desktopModeKey] = enabled }

    suspend fun setAdBlockEnabled(enabled: Boolean) =
        dataStore.edit { it[adBlockKey] = enabled }

    suspend fun setSearchEngine(engine: String) =
        dataStore.edit {
            it[searchEngineKey] = if (engine in SEARCH_ENGINES) engine else "duckduckgo"
        }

    companion object {
        /** Test seam: the same mapping logic over a temp-file DataStore. */
        internal fun forTest(dataStore: DataStore<Preferences>): SettingsDataStore =
            SettingsDataStore(dataStore)

        private val SEARCH_ENGINES = setOf("duckduckgo", "google", "bing")

        /** Supported in-app text multipliers (multiplied by the system scale). */
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.3f
        const val BROWSER_FAB_MIN_Y = 0.08f
        const val BROWSER_FAB_MAX_Y = 0.88f
        val FONT_SCALE_STEPS = listOf(0.9f, 1f, 1.15f, 1.3f)

        /**
         * The first-run pin set: the same three sites the new-tab page always
         * offered, but now as real editable rows. No dead "More" tile —
         * "Add shortcut" is a separate action, so nothing on the page lies.
         */
        private val DEFAULT_SHORTCUTS: String = JSONArray().apply {
            listOf(
                "YouTube" to "https://youtube.com",
                "Facebook" to "https://facebook.com",
                "Instagram" to "https://instagram.com"
            ).forEach { (name, url) ->
                put(
                    JSONObject()
                        .put("id", url)
                        .put("url", url)
                        .put("title", name)
                        .put("addedAt", 0L)
                )
            }
        }.toString()
    }

    suspend fun setFailedNotifications(enabled: Boolean) =
        dataStore.edit { it[failedNotificationsKey] = enabled }

    suspend fun setQuietNotifications(enabled: Boolean) =
        dataStore.edit { it[quietNotificationsKey] = enabled }

    suspend fun setThemeMode(mode: String) =
        dataStore.edit {
            it[themeModeKey] = mode.takeIf { value -> value in setOf("system", "light", "dark", "amoled") }
                ?: "dark"
        }

    /** In-app text multiplier; clamps to the supported range. */
    suspend fun setFontScale(scale: Float) =
        dataStore.edit {
            it[fontScaleKey] = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
        }

    suspend fun setBrowserFabPosition(onLeft: Boolean, yFraction: Float) =
        dataStore.edit {
            it[browserFabLeftKey] = onLeft
            it[browserFabYFractionKey] =
                yFraction.coerceIn(BROWSER_FAB_MIN_Y, BROWSER_FAB_MAX_Y)
        }

    suspend fun setSetupGuideCompleted(completed: Boolean = true) =
        dataStore.edit { it[setupGuideCompletedKey] = completed }

    suspend fun setCustomDownloadTreeUri(uri: String?) =
        dataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(customDownloadTreeKey)
            } else {
                it[customDownloadTreeKey] = uri.trim()
            }
        }

    /** Kill-switch for the NewPipe site-extraction path (§10.1). */
    suspend fun setNewpipeExtractorEnabled(enabled: Boolean) =
        dataStore.edit { it[newpipeEnabledKey] = enabled }

    /** Health-check result cache (§10.3): never auto-downloads code. */
    suspend fun setExtractorHealth(latestKnown: String, checkedAt: Long) =
        dataStore.edit {
            it[extractorLatestKey] = latestKnown
            it[extractorCheckedAtKey] = checkedAt
        }

    suspend fun setYtDlpEnabled(enabled: Boolean) =
        dataStore.edit { it[ytDlpEnabledKey] = enabled }

    suspend fun setCobaltEnabled(enabled: Boolean) =
        dataStore.edit { it[cobaltEnabledKey] = enabled }

    suspend fun setCobaltConfig(
        endpointUrl: String,
        apiKey: String,
        enabled: Boolean? = null
    ) = dataStore.edit {
        val cleanEndpoint = endpointUrl.trim()
        if (cleanEndpoint.isEmpty()) {
            it.remove(cobaltEndpointUrlKey)
            it[cobaltEnabledKey] = false
        } else {
            it[cobaltEndpointUrlKey] = cleanEndpoint
            if (enabled != null) {
                it[cobaltEnabledKey] = enabled
            }
        }
        val cleanApiKey = apiKey.trim()
        if (cleanApiKey.isEmpty()) {
            it.remove(cobaltApiKeyKey)
        } else {
            it[cobaltApiKeyKey] = cleanApiKey
        }
    }

    val bookmarks: Flow<List<Bookmark>> = dataStore.data.map { prefs ->
        decodeBookmarks(prefs[bookmarksKey] ?: "[]")
    }

    suspend fun setBookmarks(bookmarks: List<Bookmark>) =
        dataStore.edit { it[bookmarksKey] = encodeBookmarks(bookmarks) }

    private fun encodeBookmarks(bookmarks: List<Bookmark>): String {
        val array = JSONArray()
        bookmarks.forEach { bookmark ->
            array.put(
                JSONObject()
                    .put("url", bookmark.url)
                    .put("title", bookmark.title)
                    .put("addedAt", bookmark.addedAt)
            )
        }
        return array.toString()
    }

    private fun decodeBookmarks(json: String): List<Bookmark> = runCatching {
        val array = JSONArray(json)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val url = item.optString("url")
                if (url.isBlank()) continue
                add(
                    Bookmark(
                        url = url,
                        title = item.optString("title").ifBlank { url },
                        addedAt = item.optLong("addedAt", 0L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    // --- New-tab shortcuts (editable pins) --------------------------------

    val shortcuts: Flow<List<Shortcut>> = dataStore.data.map { prefs ->
        decodeShortcuts(prefs[shortcutsKey] ?: DEFAULT_SHORTCUTS)
    }

    /** Replaces the whole list — add, rename, reorder and remove all land here. */
    suspend fun setShortcuts(shortcuts: List<Shortcut>) =
        dataStore.edit { it[shortcutsKey] = shortcutsToJson(shortcuts) }

    private fun decodeShortcuts(json: String): List<Shortcut> = shortcutsFromJson(json)
}

/**
 * Pure shortcut (de)serialisation, internal so a plain JVM test can prove the
 * round-trip without a Context: the store itself is bound to one DataStore.
 */
internal fun shortcutsToJson(shortcuts: List<Shortcut>): String {
    val array = JSONArray()
    shortcuts.forEach { shortcut ->
        array.put(
            JSONObject()
                .put("id", shortcut.id)
                .put("url", shortcut.url)
                .put("title", shortcut.title)
                .put("addedAt", shortcut.addedAt)
        )
    }
    return array.toString()
}

/**
 * Never throws: a malformed blob (interrupted write, downgrade) degrades to an
 * empty list so the browser always renders.
 */
internal fun shortcutsFromJson(json: String): List<Shortcut> = runCatching {
    val array = JSONArray(json)
    buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val url = item.optString("url")
            if (url.isBlank()) continue
            add(
                Shortcut(
                    id = item.optString("id").ifBlank { url },
                    url = url,
                    title = item.optString("title").ifBlank { url },
                    addedAt = item.optLong("addedAt", 0L)
                )
            )
        }
    }
}.getOrDefault(emptyList())
