package com.nova.downloader.core.vault

import android.content.Context
import android.os.Environment
import com.nova.downloader.core.common.AndroidPublicMediaPublisher
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.database.DownloadDao
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.DownloadNotifications
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Properties
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vault (Safe Box) — decoded from SnapTube, re-designed NOVA-native:
 * no stored secret, app-internal directory as the boundary (no random-name
 * or extension mangling), Room as the record. Original filenames are kept;
 * `.nomedia` is written as a belt-and-suspenders marker.
 */
sealed interface VaultResult {
    /** The file was relocated and the row updated. */
    data object Success : VaultResult

    /** The file is not where the row says it is; nothing was changed. */
    data object MissingFile : VaultResult

    /** The encrypted vault exists but is locked; unlock and retry. */
    data object Locked : VaultResult

    /** No encrypted vault has been set up yet; run setup and retry. */
    data object NotSetUp : VaultResult

    /**
     * The file could not be placed in the destination; the source was left
     * untouched and the row keeps its previous state. [reason] is the
     * engine-level cause, never shown to the user directly.
     */
    data class CopyFailed(val reason: String? = null) : VaultResult
}

/** Move/restore/delete operations for vaulted downloads. Room in production, fakes in tests. */
interface VaultRepository {
    /** Repairs a file move interrupted between filesystem and Room commit. */
    suspend fun reconcile()

    /** Moves a completed task's file into the vault and flags the row (same id, history preserved). */
    suspend fun moveToVault(task: DownloadTask): VaultResult

    /** Moves a vaulted row's file back into the public download root and clears the flag. */
    suspend fun restore(taskId: String): VaultResult

    /** Removes a vaulted row's file and its Room row. */
    suspend fun deleteVaulted(taskId: String)
}

/**
 * Production engine behind [VaultRepository]. Every operation runs on
 * [Dispatchers.IO]; file operations are wrapped in runCatching and return
 * typed results — the caller is never left guessing what happened.
 */
@Singleton
open class AndroidVaultRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val publicMediaPublisher: PublicMediaPublisher
) : VaultRepository {

    /** Test/compat constructor; production uses the Hilt-injected publisher. */
    constructor(context: Context, dao: DownloadDao) : this(
        context,
        dao,
        AndroidPublicMediaPublisher(context)
    )

    override suspend fun reconcile() = withContext(Dispatchers.IO) {
        recoverJournals()
    }

    override suspend fun moveToVault(task: DownloadTask): VaultResult = withContext(Dispatchers.IO) {
        recoverJournals()
        // Idempotent: a row already inside the vault stays exactly where it is.
        if (task.vaulted) return@withContext VaultResult.Success
        val source = File(task.destinationPath)
        if (!source.exists()) return@withContext VaultResult.MissingFile
        val vault = vaultDir()
            ?: return@withContext VaultResult.CopyFailed("vault directory is unavailable")
        ensureNoMedia(vault)
        val destination = uniqueDestination(vault, source)
        val journal = writeJournal(task.id, source, destination, toVault = true)
            ?: return@withContext VaultResult.CopyFailed("move journal could not be written")
        place(source, destination).let { result ->
            if (result !is VaultResult.Success) {
                journal.delete()
                return@withContext result
            }
        }
        // Same row id on purpose: title, history and resume metadata survive
        // the move; only the flag and the file location change.
        val committed = runCatching {
            dao.upsert(
                task.copy(
                    vaulted = true,
                    visibleInDownloads = false,
                    // Remember where the row sat in Downloads before the move;
                    // restore puts it back instead of guessing.
                    preVaultVisibleInDownloads = task.visibleInDownloads,
                    fileName = destination.name,
                    destinationPath = destination.absolutePath,
                    updatedAt = System.currentTimeMillis()
                ).toEntity()
            )
        }.isSuccess
        if (!committed) {
            place(destination, source)
            return@withContext VaultResult.CopyFailed("database commit failed")
        }
        // A filesystem move alone does not reliably drop the public MediaStore
        // row: on API 29+ the provider may keep it until an explicit delete,
        // and on API 26-28 a scan of the now-missing path is what removes it.
        // Do it explicitly on both paths instead of assuming either behaviour,
        // and before deleting the journal so recovery can retry it after a
        // crash in this window.
        publicMediaPublisher.remove(source.absolutePath)
        journal.delete()
        DownloadNotifications.cancelCompleted(context, task.id)
        VaultResult.Success
    }

    override suspend fun restore(taskId: String): VaultResult = withContext(Dispatchers.IO) {
        recoverJournals()
        val task = dao.get(taskId)?.toDomain()
            ?: return@withContext VaultResult.MissingFile
        // Nothing to undo — restoring a public row is a no-op, not an error.
        if (!task.vaulted) return@withContext VaultResult.Success
        val source = File(task.destinationPath)
        if (!source.exists()) return@withContext VaultResult.MissingFile
        val root = publicRoot(task.mimeType)
            ?: return@withContext VaultResult.CopyFailed("download directory is unavailable")
        // The public name may have been re-used by a newer download since the
        // row was vaulted; restore under a suffixed name instead of clobbering.
        val destination = uniqueDestination(root, source)
        val journal = writeJournal(task.id, source, destination, toVault = false)
            ?: return@withContext VaultResult.CopyFailed("move journal could not be written")
        place(source, destination).let { result ->
            if (result !is VaultResult.Success) {
                journal.delete()
                return@withContext result
            }
        }
        val committed = runCatching {
            dao.upsert(
                task.copy(
                    vaulted = false,
                    // Put the row back where it was in Downloads. Rows vaulted
                    // before Room v10 have no saved value and keep the old
                    // behaviour of staying out of the queue.
                    visibleInDownloads = task.preVaultVisibleInDownloads ?: false,
                    preVaultVisibleInDownloads = null,
                    fileName = destination.name,
                    destinationPath = destination.absolutePath,
                    updatedAt = System.currentTimeMillis()
                ).toEntity()
            )
        }.isSuccess
        if (!committed) {
            place(destination, source)
            return@withContext VaultResult.CopyFailed("database commit failed")
        }
        // The file is back in a public media folder: re-index it so Gallery
        // sees the restored item without waiting for a reboot. Done before the
        // journal delete so recovery can retry it after a crash.
        publicMediaPublisher.scan(destination.absolutePath, task.mimeType)
        journal.delete()
        VaultResult.Success
    }

    override suspend fun deleteVaulted(taskId: String) = withContext(Dispatchers.IO) {
        val task = dao.get(taskId)?.toDomain() ?: return@withContext
        // Best-effort file removal: if the file is already gone the row must
        // still go, so the vault list stops offering a dead entry.
        val file = File(task.destinationPath)
        if (!file.exists() || runCatching { file.delete() }.getOrDefault(false)) {
            dao.delete(taskId)
            DownloadNotifications.cancelCompleted(context, taskId)
        }
    }

    /**
     * Relocates [source] to [destination]: atomic rename first, streamed
     * copy as the cross-volume fallback. The source is only deleted after
     * the copy is proven complete (length verified), never on a failure.
     */
    private fun place(source: File, destination: File): VaultResult {
        if (renameAtomically(source, destination)) return VaultResult.Success
        val copied = runCatching { copyStreamed(source, destination) }.getOrElse { e ->
            runCatching { destination.delete() }
            return VaultResult.CopyFailed(e.message)
        }
        if (!copied || destination.length() != source.length()) {
            runCatching { destination.delete() }
            return VaultResult.CopyFailed("copied size does not match the source")
        }
        // Length verified: safe to drop the original.
        if (!runCatching { source.delete() }.getOrDefault(false)) {
            runCatching { destination.delete() }
            return VaultResult.CopyFailed("source could not be removed after the copy")
        }
        return VaultResult.Success
    }

    /** App-internal vault directory; invisible to galleries and scanners by construction. */
    private fun vaultDir(): File? =
        File(context.filesDir, "vault").takeIf { dir -> dir.exists() || dir.mkdirs() }

    /**
     * Public download root: the same `Movies/Nova` or `Music/Nova` folder the
     * coordinator publishes into, keyed by MIME so audio never lands in
     * `Movies/Nova` (API 29+ FUSE rejects audio MIME types there).
     * A restored file therefore reappears in Gallery. Falls back to app
     * storage only when the public folder cannot be created (for example a
     * legacy device without the storage permission).
     */
    private fun publicRoot(mimeType: String): File? {
        val audio = mimeType.startsWith("audio/", ignoreCase = true)
        val directory = if (audio) {
            Environment.DIRECTORY_MUSIC
        } else {
            Environment.DIRECTORY_MOVIES
        }
        @Suppress("DEPRECATION")
        val public = File(Environment.getExternalStoragePublicDirectory(directory), "Nova")
        if (public.isDirectory || public.mkdirs()) return public
        return context.getExternalFilesDir(directory)
            ?.takeIf { it.exists() || it.mkdirs() }
            ?: File(context.filesDir, "downloads").takeIf { it.exists() || it.mkdirs() }
    }

    /** Writes the `.nomedia` marker once; an existing marker is left alone. */
    private fun ensureNoMedia(dir: File) {
        val marker = File(dir, ".nomedia")
        if (!marker.exists()) runCatching { marker.createNewFile() }
    }

    /**
     * One durable journal per task. If the process dies after the move but
     * before Room commits, the next startup rolls the file back to the path
     * still referenced by Room. If Room already committed, only the journal
     * needs removal.
     */
    private suspend fun recoverJournals() {
        journalDir().listFiles { file -> file.extension == JOURNAL_EXTENSION }
            .orEmpty()
            .forEach { file ->
                val props = runCatching {
                    Properties().apply { file.inputStream().use { input -> load(input) } }
                }.getOrNull() ?: return@forEach
                val id = props.getProperty("id").orEmpty()
                val source = File(props.getProperty("source").orEmpty())
                val destination = File(props.getProperty("destination").orEmpty())
                val toVault = props.getProperty("toVault").toBooleanStrictOrNull()
                    ?: return@forEach
                val row = dao.get(id)?.toDomain()
                val committed = row != null && row.vaulted == toVault &&
                    row.destinationPath == destination.absolutePath
                if (committed && destination.exists()) {
                    // The MediaStore side effect runs before the journal delete;
                    // retry it here when a crash landed in between. Both calls
                    // are idempotent.
                    if (toVault) {
                        publicMediaPublisher.remove(source.absolutePath)
                    } else {
                        publicMediaPublisher.scan(destination.absolutePath, row?.mimeType)
                    }
                    file.delete()
                    return@forEach
                }
                when {
                    source.exists() -> {
                        if (destination.exists()) destination.delete()
                        file.delete()
                    }
                    destination.exists() -> {
                        if (place(destination, source) is VaultResult.Success) file.delete()
                    }
                    else -> file.delete()
                }
            }
    }

    private fun writeJournal(
        id: String,
        source: File,
        destination: File,
        toVault: Boolean
    ): File? = runCatching {
        val file = File(journalDir(), "$id.$JOURNAL_EXTENSION")
        Properties().apply {
            setProperty("id", id)
            setProperty("source", source.absolutePath)
            setProperty("destination", destination.absolutePath)
            setProperty("toVault", toVault.toString())
        }.let { props -> file.outputStream().use { props.store(it, null) } }
        file
    }.getOrNull()

    private fun journalDir(): File = File(context.filesDir, "vault_journals").apply { mkdirs() }

    /**
     * Picks a non-colliding destination name. Vaulted files keep their
     * original name; a suffix is added only when another file (a different
     * vaulted task, or a newer public download) already occupies it.
     */
    private fun uniqueDestination(dir: File, source: File): File {
        val direct = File(dir, source.name)
        if (!direct.exists() || direct.absolutePath == source.absolutePath) return direct
        val base = source.nameWithoutExtension.ifBlank { source.name }
        val extension = source.extension
        var suffix = 2
        while (true) {
            val candidate = if (extension.isBlank()) File(dir, "$base ($suffix)")
            else File(dir, "$base ($suffix).$extension")
            if (!candidate.exists()) return candidate
            suffix++
        }
    }

    /**
     * Atomic move hook. Returns false when the OS refuses the rename
     * (typically source and destination on different volumes).
     */
    internal open fun renameAtomically(source: File, destination: File): Boolean =
        runCatching { source.renameTo(destination) }.getOrDefault(false)

    /** Streamed fallback for moves that cross a volume boundary. */
    internal open fun copyStreamed(source: File, destination: File): Boolean {
        source.inputStream().use { input -> destination.outputStream().use { input.copyTo(it) } }
        return true
    }

    private companion object {
        const val JOURNAL_EXTENSION = "move"
    }
}
