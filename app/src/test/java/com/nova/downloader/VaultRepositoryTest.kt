package com.nova.downloader

import android.app.NotificationManager
import android.content.Context
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.common.PublishedMedia
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.database.NovaDatabase
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.vault.AndroidVaultRepository
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.engine.downloader.DownloadNotifications
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Properties

/**
 * Vault engine: the file relocations run for real against Robolectric's
 * temp storage and an in-memory Room database, exercising both the atomic
 * rename and the streamed cross-volume copy path.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: NovaDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Suppress("DEPRECATION")
    private fun publicRoot(): File =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "Nova"
        ).apply { mkdirs() }

    @Suppress("DEPRECATION")
    private fun musicRoot(): File =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "Nova"
        ).apply { mkdirs() }

    private fun vaultDir(): File = File(context.filesDir, "vault")

    private fun seedFile(parent: File, name: String): File {
        parent.mkdirs()
        return File(parent, name).apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6)) }
    }

    private fun completedTask(id: String, path: String) = DownloadTask(
        id = id, title = "Clip $id", sourceUrl = "https://cdn.example.com/$id.mp4",
        format = "MP4", quality = "1080p", totalBytes = 6, downloadedBytes = 6,
        status = DownloadStatus.COMPLETED, fileName = File(path).name,
        mimeType = "video/mp4", destinationPath = path
    )

    private fun audioTask(id: String, path: String) = DownloadTask(
        id = id, title = "Clip $id", sourceUrl = "https://cdn.example.com/$id.mp3",
        format = "MP3", quality = "128 kbps", totalBytes = 6, downloadedBytes = 6,
        status = DownloadStatus.COMPLETED, fileName = File(path).name,
        mimeType = "audio/mpeg", destinationPath = path
    )

    private suspend fun seedRow(task: DownloadTask) = database.downloadDao().upsert(task.toEntity())

    /**
     * Reproduces the durable journal the repository writes immediately before
     * relocating a file. A real process kill leaves exactly this state behind.
     */
    private fun seedJournal(
        id: String,
        source: File,
        destination: File,
        toVault: Boolean
    ): File {
        val dir = File(context.filesDir, "vault_journals").apply { mkdirs() }
        val journal = File(dir, "$id.move")
        journal.outputStream().use { output ->
            Properties().apply {
                setProperty("id", id)
                setProperty("source", source.absolutePath)
                setProperty("destination", destination.absolutePath)
                setProperty("toVault", toVault.toString())
            }.store(output, null)
        }
        return journal
    }

    /** Forces the streamed-copy path by making every rename fail. */
    private class ForceCopyVaultRepository(context: Context, dao: NovaDatabase) :
        AndroidVaultRepository(context, dao.downloadDao()) {
        override fun renameAtomically(source: File, destination: File): Boolean = false
    }

    /** Simulates a copy that lands short: the length check must reject it. */
    private class ShortCopyVaultRepository(context: Context, dao: NovaDatabase) :
        AndroidVaultRepository(context, dao.downloadDao()) {
        override fun renameAtomically(source: File, destination: File): Boolean = false
        override fun copyStreamed(source: File, destination: File): Boolean {
            destination.writeBytes(source.readBytes().copyOf(3))
            return true
        }
    }

    /** Records the explicit MediaStore row cleanup/reindex calls. */
    private class RecordingPublisher : PublicMediaPublisher {
        val removed = mutableListOf<String>()
        val scanned = mutableListOf<String>()

        override fun publish(file: File, title: String, mimeType: String): PublishedMedia? = null

        override fun scan(path: String, mimeType: String?) {
            scanned += path
        }

        override fun remove(path: String) {
            removed += path
        }

        override fun updateTitle(path: String, title: String, previousPath: String?) = Unit
    }

    @Test
    fun move_to_vault_relocates_the_file_flags_the_row_and_writes_nomedia() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, result)
        assertFalse(source.exists())
        val stored = File(vaultDir(), "clip.mp4")
        assertTrue(stored.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), stored.readBytes())
        assertTrue(File(vaultDir(), ".nomedia").exists())

        val row = database.downloadDao().get("a")!!
        assertEquals(true, row.vaulted)
        assertEquals(false, row.visibleInDownloads)
        assertEquals(true, row.preVaultVisibleInDownloads)
        assertEquals(stored.absolutePath, row.destinationPath)
        assertEquals("clip.mp4", row.fileName)
        assertEquals("Clip a", row.title) // same row: history preserved
        assertEquals(listOf("a"), database.downloadDao().observeVaulted().first().map { it.id })
    }

    @Test
    fun move_to_vault_explicitly_removes_the_public_mediastore_row() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val publisher = RecordingPublisher()
        val repo = AndroidVaultRepository(context, database.downloadDao(), publisher)

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, result)
        assertEquals(listOf(source.absolutePath), publisher.removed)
    }

    @Test
    fun move_to_vault_is_idempotent_for_rows_already_inside() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())

        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        val firstPath = database.downloadDao().get("a")!!.destinationPath

        val second = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, second)
        assertEquals(firstPath, database.downloadDao().get("a")!!.destinationPath)
        assertEquals(1, vaultDir().listFiles()!!.count { it.name == "clip.mp4" })
    }

    @Test
    fun move_to_vault_reports_missing_file_and_leaves_the_row_untouched() = runTest {
        seedRow(completedTask("a", "/nowhere/clip.mp4"))
        val repo = AndroidVaultRepository(context, database.downloadDao())

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.MissingFile, result)
        val row = database.downloadDao().get("a")!!
        assertEquals(false, row.vaulted)
        assertEquals("/nowhere/clip.mp4", row.destinationPath)
    }

    @Test
    fun move_to_vault_falls_back_to_a_verified_copy_when_rename_fails() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = ForceCopyVaultRepository(context, database)

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.Success, result)
        assertFalse(source.exists()) // deleted only after the length check passed
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), File(vaultDir(), "clip.mp4").readBytes())
        assertEquals(true, database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun a_short_copy_keeps_the_source_and_the_row_unchanged() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = ShortCopyVaultRepository(context, database)

        val result = repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        assertEquals(VaultResult.CopyFailed::class, result::class)
        assertTrue(source.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), source.readBytes())
        assertFalse(File(vaultDir(), "clip.mp4").exists()) // partial copy discarded
        val row = database.downloadDao().get("a")!!
        assertEquals(false, row.vaulted)
        assertEquals(source.absolutePath, row.destinationPath)
    }

    @Test
    fun restore_moves_the_file_back_and_clears_the_flag() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val restored = File(publicRoot(), "clip.mp4")
        assertTrue(restored.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), restored.readBytes())
        assertFalse(File(vaultDir(), "clip.mp4").exists())

        val row = database.downloadDao().get("a")!!
        assertEquals(false, row.vaulted)
        assertEquals(true, row.visibleInDownloads)
        assertNull(row.preVaultVisibleInDownloads)
        assertEquals(restored.absolutePath, row.destinationPath)
        assertTrue(database.downloadDao().observeVaulted().first().isEmpty())
    }

    @Test
    fun restore_keeps_a_row_that_was_hidden_from_downloads_hidden() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath).copy(visibleInDownloads = false))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val row = database.downloadDao().get("a")!!
        assertFalse(row.visibleInDownloads)
        assertNull(row.preVaultVisibleInDownloads)
    }

    @Test
    fun restore_keeps_a_legacy_vaulted_row_out_of_downloads() = runTest {
        // Rows vaulted before Room v10 have no remembered value; restore must
        // keep the old behaviour rather than inventing true or false wrongly.
        val stored = seedFile(vaultDir(), "clip.mp4")
        seedRow(
            completedTask("a", stored.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false
            )
        )
        val repo = AndroidVaultRepository(context, database.downloadDao())

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val row = database.downloadDao().get("a")!!
        assertFalse(row.vaulted)
        assertFalse(row.visibleInDownloads)
        assertNull(row.preVaultVisibleInDownloads)
    }

    @Test
    fun restore_places_audio_in_the_music_root() = runTest {
        // API 29+ FUSE rejects an audio file created under Movies/ because the
        // directory maps to the video collection; audio must restore to Music/.
        val source = seedFile(musicRoot(), "clip.mp3")
        seedRow(audioTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        val restored = File(musicRoot(), "clip.mp3")
        assertTrue(restored.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), restored.readBytes())
        assertFalse(File(publicRoot(), "clip.mp3").exists())
        val row = database.downloadDao().get("a")!!
        assertEquals(false, row.vaulted)
        assertEquals(restored.absolutePath, row.destinationPath)
    }

    @Test
    fun restore_reindexes_the_public_file() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val publisher = RecordingPublisher()
        val repo = AndroidVaultRepository(context, database.downloadDao(), publisher)
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        publisher.removed.clear()

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        assertEquals(
            listOf(database.downloadDao().get("a")!!.destinationPath),
            publisher.scanned
        )
    }

    @Test
    fun restore_suffixes_the_name_when_the_public_name_was_taken() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())

        // The user re-downloaded the same title while the original was vaulted.
        val replacement = seedFile(publicRoot(), "clip.mp4")

        val result = repo.restore("a")

        assertEquals(VaultResult.Success, result)
        assertTrue(replacement.exists()) // never clobbers the newer download
        val restored = File(publicRoot(), "clip (2).mp4")
        assertTrue(restored.exists())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), restored.readBytes())
        val row = database.downloadDao().get("a")!!
        assertEquals(false, row.vaulted)
        assertEquals("clip (2).mp4", row.fileName)
        assertEquals(restored.absolutePath, row.destinationPath)
    }

    @Test
    fun delete_vaulted_removes_the_file_and_the_row() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        val stored = File(vaultDir(), "clip.mp4")
        assertTrue(stored.exists())

        repo.deleteVaulted("a")

        assertFalse(stored.exists())
        assertNull(database.downloadDao().get("a"))
    }

    @Test
    fun delete_vaulted_still_removes_the_row_when_the_file_is_already_gone() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val repo = AndroidVaultRepository(context, database.downloadDao())
        repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        File(vaultDir(), "clip.mp4").delete()

        repo.deleteVaulted("a")

        assertNull(database.downloadDao().get("a"))
    }

    @Test
    fun reconcile_rolls_back_an_uncommitted_vault_move() = runTest {
        // Crash window: the file reached the vault, Room never committed, so
        // the row still points at the now-missing public path.
        val source = File(publicRoot(), "clip.mp4")
        val destination = seedFile(vaultDir(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val journal = seedJournal("a", source, destination, toVault = true)
        val repo = AndroidVaultRepository(context, database.downloadDao())

        repo.reconcile()

        assertTrue(source.exists())
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5, 6), source.readBytes().toList())
        assertFalse(destination.exists())
        assertFalse(journal.exists())
        assertEquals(false, database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun reconcile_keeps_a_committed_vault_move_and_drops_the_journal() = runTest {
        // Crash window: Room committed but the journal cleanup never ran.
        val source = File(publicRoot(), "clip.mp4")
        val destination = seedFile(vaultDir(), "clip.mp4")
        seedRow(
            completedTask("a", destination.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false
            )
        )
        val journal = seedJournal("a", source, destination, toVault = true)
        val repo = AndroidVaultRepository(context, database.downloadDao())

        repo.reconcile()

        assertFalse(source.exists())
        assertTrue(destination.exists())
        assertFalse(journal.exists())
        assertEquals(true, database.downloadDao().get("a")!!.vaulted)
    }

    @Test
    fun reconcile_retries_mediastore_cleanup_for_a_committed_vault_move() = runTest {
        // Crash window: Room committed, the file moved, but the explicit
        // MediaStore removal and the journal delete never ran.
        val source = File(publicRoot(), "clip.mp4")
        val destination = seedFile(vaultDir(), "clip.mp4")
        seedRow(
            completedTask("a", destination.absolutePath).copy(
                vaulted = true,
                visibleInDownloads = false
            )
        )
        val journal = seedJournal("a", source, destination, toVault = true)
        val publisher = RecordingPublisher()
        val repo = AndroidVaultRepository(context, database.downloadDao(), publisher)

        repo.reconcile()

        assertEquals(listOf(source.absolutePath), publisher.removed)
        assertFalse(journal.exists())
        assertTrue(destination.exists())
    }

    @Test
    fun reconcile_retries_reindex_for_a_committed_restore() = runTest {
        // Crash window: Room committed the restore, but the public reindex and
        // the journal delete never ran.
        val source = File(vaultDir(), "clip.mp4")
        val destination = seedFile(publicRoot(), "clip.mp4")
        seedRow(
            completedTask("a", destination.absolutePath).copy(
                vaulted = false,
                visibleInDownloads = false
            )
        )
        val journal = seedJournal("a", source, destination, toVault = false)
        val publisher = RecordingPublisher()
        val repo = AndroidVaultRepository(context, database.downloadDao(), publisher)

        repo.reconcile()

        assertEquals(listOf(destination.absolutePath), publisher.scanned)
        assertFalse(journal.exists())
        assertTrue(destination.exists())
    }

    @Test
    fun reconcile_keeps_the_source_when_a_copy_left_both_files_behind() = runTest {
        // Crash window: the copy landed but the source deletion never ran, so
        // Room still owns the public file. Recovery must discard the duplicate.
        val source = seedFile(publicRoot(), "clip.mp4")
        val destination = seedFile(vaultDir(), "clip.mp4")
        seedRow(completedTask("a", source.absolutePath))
        val journal = seedJournal("a", source, destination, toVault = true)
        val repo = AndroidVaultRepository(context, database.downloadDao())

        repo.reconcile()

        assertTrue(source.exists())
        assertFalse(destination.exists())
        assertFalse(journal.exists())
        assertEquals(source.absolutePath, database.downloadDao().get("a")!!.destinationPath)
    }

    @Test
    fun move_to_vault_clears_the_title_bearing_completion_notification() = runTest {
        val source = seedFile(publicRoot(), "clip.mp4")
        val task = completedTask("a", source.absolutePath)
        seedRow(task)
        DownloadNotifications.showCompleted(context, task)
        val manager = context.getSystemService(NotificationManager::class.java)
        assertEquals(1, shadowOf(manager).allNotifications.size)

        val repo = AndroidVaultRepository(context, database.downloadDao())
        assertEquals(
            VaultResult.Success,
            repo.moveToVault(database.downloadDao().get("a")!!.toDomain())
        )

        assertEquals(0, shadowOf(manager).allNotifications.size)
    }
}
