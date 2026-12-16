package com.nova.downloader

import com.nova.downloader.core.datastore.shortcutsFromJson
import com.nova.downloader.core.datastore.shortcutsToJson
import com.nova.downloader.core.model.Shortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Editable new-tab pins at their serialisation seam: add / rename / reorder /
 * remove are all whole-list writes, so the stored order *is* the display order,
 * and a corrupt blob degrades instead of crashing the browser.
 *
 * Robolectric because the encoding uses org.json.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShortcutSerializationTest {

    @Test
    fun `a list round-trips with its order and titles intact`() {
        val pins = listOf(
            Shortcut(id = "a", url = "https://a.example", title = "Alpha"),
            Shortcut(id = "b", url = "https://b.example", title = "Beta", addedAt = 42L),
            Shortcut(id = "c", url = "https://c.example", title = "Gamma")
        )

        val restored = shortcutsFromJson(shortcutsToJson(pins))

        assertEquals(listOf("a", "b", "c"), restored.map { it.id })
        assertEquals(listOf("Alpha", "Beta", "Gamma"), restored.map { it.title })
        assertEquals(listOf("https://a.example", "https://b.example", "https://c.example"), restored.map { it.url })
        // Reordering is expressed by list order alone; nothing else is derived.
        assertEquals(42L, restored[1].addedAt)
    }

    @Test
    fun `a renamed pin keeps its id and url`() {
        val pins = listOf(Shortcut(id = "a", url = "https://a.example", title = "Alpha"))
        val renamed = pins.map { if (it.id == "a") it.copy(title = "Renamed") else it }

        val restored = shortcutsFromJson(shortcutsToJson(renamed)).single()

        assertEquals("a", restored.id)
        assertEquals("https://a.example", restored.url)
        assertEquals("Renamed", restored.title)
    }

    @Test
    fun `an empty list round-trips as empty and never resurrects defaults`() {
        assertTrue(shortcutsFromJson(shortcutsToJson(emptyList())).isEmpty())
    }

    @Test
    fun `corrupt json degrades to an empty list instead of throwing`() {
        assertEquals(emptyList<Shortcut>(), shortcutsFromJson("{not json"))
        assertEquals(emptyList<Shortcut>(), shortcutsFromJson(""))
    }

    @Test
    fun `entries without a url are skipped and missing fields fall back`() {
        val json = """[{"id":"a","title":"No URL"},{"url":"https://b.example"}]"""

        val restored = shortcutsFromJson(json)

        // The URL-less entry cannot be opened, so it is not a pin at all.
        assertEquals(1, restored.size)
        assertEquals("https://b.example", restored.single().url)
        // A missing id falls back to the URL (stable identity), as does a title.
        assertEquals("https://b.example", restored.single().id)
        assertEquals("https://b.example", restored.single().title)
    }
}
