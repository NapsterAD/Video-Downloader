package com.nova.downloader.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

private val Context.novaPlaybackDataStore: DataStore<Preferences> by preferencesDataStore("nova_playback")

/**
 * Persisted playback positions keyed by a stable media identity: preview
 * streams key on their URL, downloaded Library files key on their local path
 * (the same key the player saves and restores).
 *
 * Local paths can change on rename/move; the old entry is simply orphaned and
 * the new path starts without a resume point. Positions are a nicety, never
 * identity: a missing or stale entry can only mean "start from the beginning",
 * never a playback failure.
 */
interface PlaybackPositions {

    /**
     * Records the last playback position for [url]. The store keeps at most
     * [DataStorePlaybackPositions.MAX_ENTRIES] entries; on overflow the
     * oldest (by save timestamp) are evicted.
     */
    suspend fun save(url: String, positionMs: Long)

    /** Last saved position for [url], or `0` when nothing usable was saved. */
    suspend fun positionFor(url: String): Long
}

/**
 * No-op seam for unit tests and unwired call sites. Production binds
 * [DataStorePlaybackPositions], so a missing position simply means "start over".
 */
object NoopPlaybackPositions : PlaybackPositions {
    override suspend fun save(url: String, positionMs: Long) = Unit
    override suspend fun positionFor(url: String): Long = 0L
}

/**
 * DataStore-preferences-backed [PlaybackPositions], following the
 * [SettingsDataStore] pattern in this package: a `preferencesDataStore`
 * delegate on Context provides the singleton store, the class is
 * `@Singleton @Inject` with the application context.
 *
 * Each entry is two long keys derived from the SHA-1 hex hash of the URL —
 * hashed so raw URLs never become preference key names. The second key is
 * the save timestamp the eviction pass orders by.
 *
 * The primary constructor is `internal` (DataStore + clock) so unit tests
 * can drive a real DataStore over a temp file with a controllable clock;
 * production always goes through the Hilt-injected Context constructor.
 */
@Singleton
class DataStorePlaybackPositions internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long
) : PlaybackPositions {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.novaPlaybackDataStore,
        { System.currentTimeMillis() }
    )

    override suspend fun save(url: String, positionMs: Long) {
        // A zero/negative position carries no resume information — the
        // default [positionFor] answer of 0 already says "start over".
        if (url.isBlank() || positionMs <= 0L) return
        val hash = hashOf(url)
        dataStore.edit { prefs ->
            prefs[positionKey(hash)] = positionMs
            prefs[updatedAtKey(hash)] = clock()
            evictOverCap(prefs)
        }
    }

    override suspend fun positionFor(url: String): Long {
        if (url.isBlank()) return 0L
        val hash = hashOf(url)
        // A corrupt or unreadable store is not worth failing playback over:
        // resume is a nicety, the answer is simply "start from the beginning".
        return runCatching { dataStore.data.first()[positionKey(hash)] ?: 0L }
            .getOrDefault(0L)
    }

    /**
     * Drops the oldest entries (by stored timestamp) until at most
     * [MAX_ENTRIES] remain. Runs inside the same `edit` transaction as the
     * save, so the cap is enforced atomically.
     */
    private fun evictOverCap(prefs: MutablePreferences) {
        val entries = prefs.asMap().keys.mapNotNull { key ->
            val name = key.name
            if (!name.startsWith(POSITION_KEY_PREFIX)) return@mapNotNull null
            val hash = name.removePrefix(POSITION_KEY_PREFIX)
            hash to (prefs[updatedAtKey(hash)] ?: 0L)
        }
        if (entries.size <= MAX_ENTRIES) return
        entries.sortedBy { it.second }
            .take(entries.size - MAX_ENTRIES)
            .forEach { (hash, _) ->
                prefs.remove(positionKey(hash))
                prefs.remove(updatedAtKey(hash))
            }
    }

    private fun positionKey(hash: String) = longPreferencesKey(POSITION_KEY_PREFIX + hash)

    private fun updatedAtKey(hash: String) = longPreferencesKey(UPDATED_AT_KEY_PREFIX + hash)

    private fun hashOf(url: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    companion object {
        /** Eviction cap: the store never keeps more than this many URLs. */
        internal const val MAX_ENTRIES = 50

        /** Preference key prefixes; `internal` so tests can count entries. */
        internal const val POSITION_KEY_PREFIX = "pos_"
        internal const val UPDATED_AT_KEY_PREFIX = "at_"
    }
}

/** Binds the DataStore implementation behind the [PlaybackPositions] seam. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackPositionsModule {
    @Binds
    @Singleton
    abstract fun bindPlaybackPositions(impl: DataStorePlaybackPositions): PlaybackPositions
}
