package com.nova.downloader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.nova.downloader.core.datastore.DataStorePlaybackPositions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Preview resume positions (docs/SNAPTUBE_SNIFFER_DECODE.md, adoptable 2)
 * against the real [DataStorePlaybackPositions] logic — hashing, key pairs,
 * atomic eviction — over an in-memory [DataStore].
 *
 * Why in-memory and not a file: androidx DataStore's JVM file layer cannot
 * rename its temp file over the destination on Windows (b/203087070), which
 * makes every *second* `edit` of a file-backed store fail in a JVM unit
 * test on this platform. Now in Android resolved the same suite failure the
 * same way (PR #1542, `InMemoryDataStore`); only Google's file layer is
 * substituted here, every line of the store's own logic runs for real.
 */
class PlaybackPositionsTest {

    /** Same shape as nowinandroid's InMemoryDataStore. */
    private class InMemoryDataStore(initialValue: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initialValue)

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            data.updateAndGet { transform(it) }
    }

    private var now = 1_000L

    private fun newStore(): Pair<DataStore<Preferences>, DataStorePlaybackPositions> {
        val dataStore = InMemoryDataStore(emptyPreferences())
        return dataStore to DataStorePlaybackPositions(dataStore, clock = { now })
    }

    @Test
    fun save_then_restore_roundtrips_a_position() = runBlocking {
        val (_, store) = newStore()

        store.save("https://cdn.example.com/clip.mp4", 42_000L)

        assertEquals(42_000L, store.positionFor("https://cdn.example.com/clip.mp4"))
        // Unknown URLs answer 0 — "start from the beginning".
        assertEquals(0L, store.positionFor("https://cdn.example.com/other.mp4"))
    }

    @Test
    fun keys_are_hashed_no_raw_url_ever_becomes_a_preference_key() = runBlocking {
        val (dataStore, store) = newStore()

        store.save("https://cdn.example.com/clip.mp4", 1_000L)

        val keyNames = dataStore.data.first().asMap().keys.map { it.name }
        assertTrue(keyNames.isNotEmpty())
        // Every key derives from the URL's SHA-1 hex hash: nothing raw, and
        // each entry is exactly one position key plus its timestamp key.
        assertTrue(
            "raw URL leaked into key names: $keyNames",
            keyNames.none { it.contains("cdn.example.com") || it.contains("clip.mp4") }
        )
        assertTrue(
            keyNames.all {
                it.startsWith(DataStorePlaybackPositions.POSITION_KEY_PREFIX) ||
                    it.startsWith(DataStorePlaybackPositions.UPDATED_AT_KEY_PREFIX)
            }
        )
    }

    @Test
    fun saving_again_overwrites_the_same_position() = runBlocking {
        val (_, store) = newStore()

        store.save("https://cdn.example.com/clip.mp4", 42_000L)
        now = 2_000L
        store.save("https://cdn.example.com/clip.mp4", 60_000L)

        assertEquals(60_000L, store.positionFor("https://cdn.example.com/clip.mp4"))
    }

    @Test
    fun zero_and_negative_positions_are_not_stored() = runBlocking {
        val (dataStore, store) = newStore()

        store.save("https://cdn.example.com/clip.mp4", 0L)
        store.save("https://cdn.example.com/clip.mp4", -5_000L)
        store.save("   ", 1_000L)

        assertEquals(0L, store.positionFor("https://cdn.example.com/clip.mp4"))
        assertTrue(dataStore.data.first().asMap().isEmpty())
    }

    @Test
    fun eviction_drops_the_oldest_when_the_cap_is_exceeded() = runBlocking {
        val (dataStore, store) = newStore()
        val urls = (0..60).map { index -> "https://cdn.example.com/clip-$index.mp4" }
        urls.forEachIndexed { index, url ->
            now = 1_000L + index
            store.save(url, index * 1_000L)
        }

        // 61 saves over a cap of 50: the 11 oldest by timestamp are evicted.
        (0..10).forEach { index ->
            assertEquals("clip-$index should have been evicted", 0L, store.positionFor(urls[index]))
        }
        (11..60).forEach { index ->
            assertEquals("clip-$index should have survived", index * 1_000L, store.positionFor(urls[index]))
        }
        assertEquals(DataStorePlaybackPositions.MAX_ENTRIES, persistedEntryCount(dataStore))
    }

    @Test
    fun re_saving_an_old_entry_refreshes_its_eviction_rank() = runBlocking {
        val (dataStore, store) = newStore()
        val urls = (0..50).map { index -> "https://cdn.example.com/clip-$index.mp4" }
        urls.forEachIndexed { index, url ->
            now = 1_000L + index
            store.save(url, index * 1_000L)
        }
        // clip-0 was the oldest of the 51 saves and got evicted; re-save it
        // with the newest timestamp and push one more URL over the cap.
        now = 100_000L
        store.save(urls[0], 123L)
        now = 101_000L
        store.save("https://cdn.example.com/clip-new.mp4", 321L)

        assertEquals(123L, store.positionFor(urls[0]))
        // clip-1 is now the oldest survivor and gets evicted instead.
        assertEquals(0L, store.positionFor(urls[1]))
        assertEquals(DataStorePlaybackPositions.MAX_ENTRIES, persistedEntryCount(dataStore))
    }

    /** Position entries currently persisted, identified by their key prefix. */
    private suspend fun persistedEntryCount(dataStore: DataStore<Preferences>): Int =
        dataStore.data.first().asMap().keys
            .count { it.name.startsWith(DataStorePlaybackPositions.POSITION_KEY_PREFIX) }
}
