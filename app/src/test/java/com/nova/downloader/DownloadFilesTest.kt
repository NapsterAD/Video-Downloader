package com.nova.downloader

import com.nova.downloader.core.common.AndroidDownloadFileManager
import com.nova.downloader.core.common.PublishedMedia
import com.nova.downloader.core.common.PublicMediaPublisher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DownloadFilesTest {

    private val manager = AndroidDownloadFileManager()

    @Test
    fun `rename moves the file and keeps its container extension`() {
        val dir = Files.createTempDirectory("nova-rename").toFile()
        val old = File(dir, "Big Buck Bunny.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val renamed = manager.rename(old.absolutePath, "NOVA Test Clip")

        assertEquals("NOVA Test Clip.mp4", renamed?.fileName)
        val target = File(renamed!!.path)
        assertTrue(target.exists())
        assertFalse(old.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3), target.readBytes())
    }

    @Test
    fun `typed extension is not duplicated`() {
        val dir = Files.createTempDirectory("nova-rename-ext").toFile()
        val old = File(dir, "clip.mp4").apply { writeText("x") }

        val renamed = manager.rename(old.absolutePath, "Holiday.mp4")

        assertEquals("Holiday.mp4", renamed?.fileName)
    }

    @Test
    fun `collision gets a numbered suffix instead of overwriting`() {
        val dir = Files.createTempDirectory("nova-rename-collision").toFile()
        val old = File(dir, "clip.mp4").apply { writeText("old") }
        File(dir, "NOVA Test Clip.mp4").writeText("existing")

        val renamed = manager.rename(old.absolutePath, "NOVA Test Clip")

        assertEquals("NOVA Test Clip (2).mp4", renamed?.fileName)
        assertEquals("existing", File(dir, "NOVA Test Clip.mp4").readText())
        assertEquals("old", File(renamed!!.path).readText())
    }

    @Test
    fun `path separators are sanitized`() {
        val dir = Files.createTempDirectory("nova-rename-bad").toFile()
        val old = File(dir, "clip.mp4").apply { writeText("x") }

        val renamed = manager.rename(old.absolutePath, "a/b:c*clip")

        // safeFileName keeps the last path segment and replaces separators.
        assertEquals("b_c_clip.mp4", renamed?.fileName)
        assertTrue(renamed!!.path.startsWith(dir.absolutePath))
    }

    @Test
    fun `missing file returns null`() {
        assertNull(manager.rename("/no/such/file.mp4", "Name"))
    }

    @Test
    fun `rename refreshes the public media index`() {
        val dir = Files.createTempDirectory("nova-rename-index").toFile()
        val old = File(dir, "clip.mp4").apply { writeText("x") }
        val media = RecordingPublisher()
        val indexed = AndroidDownloadFileManager(media)

        val renamed = indexed.rename(old.absolutePath, "Holiday")

        assertEquals(listOf(old.absolutePath), media.removed)
        assertEquals(listOf(renamed!!.path), media.scanned)
        assertEquals(listOf("Holiday"), media.titled)
        assertEquals(listOf(old.absolutePath), media.titlePrevious)
    }

    @Test
    fun `delete drops the public media row`() {
        val dir = Files.createTempDirectory("nova-delete-index").toFile()
        val file = File(dir, "clip.mp4").apply { writeText("x") }
        val media = RecordingPublisher()
        val indexed = AndroidDownloadFileManager(media)

        assertTrue(indexed.delete(file.absolutePath))
        assertEquals(listOf(file.absolutePath), media.removed)
    }

    private class RecordingPublisher : PublicMediaPublisher {
        val scanned = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val titled = mutableListOf<String>()
        val titlePrevious = mutableListOf<String?>()

        override fun publish(file: File, title: String, mimeType: String): PublishedMedia? = null
        override fun scan(path: String, mimeType: String?) { scanned += path }
        override fun remove(path: String) { removed += path }
        override fun updateTitle(path: String, title: String, previousPath: String?) {
            titled += title
            titlePrevious += previousPath
        }
    }
}
