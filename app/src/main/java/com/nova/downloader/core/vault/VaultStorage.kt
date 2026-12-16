package com.nova.downloader.core.vault

import android.content.Context
import com.nova.downloader.core.vault.crypto.VaultEnvelopeStore
import java.io.File
import java.io.FileOutputStream
import java.util.Properties

/**
 * On-disk layout of the encrypted vault (B1):
 *
 * ```
 * noBackupFilesDir/vault/
 *   envelope.v1
 *   files/<taskId>.nova
 *   tmp/<taskId>.part
 *   journal/<taskId>.enc
 * ```
 *
 * `noBackupFilesDir` is deliberate: the ciphertext and the wrapped keyset must
 * never leave the device through Auto Backup or device-to-device transfer.
 * The frozen V1 plaintext vault stays under `filesDir/vault` until its rows
 * are migrated and is never written here.
 *
 * A journal file is the only marker of an in-flight relocation. It is written
 * and fsynced before any bytes move, so a process kill leaves a state the
 * repository can classify: the Room row plus the journal decide whether the
 * ciphertext is committed, redundant, or the only surviving copy.
 */
class VaultStorage(context: Context) {

    private val root: File = File(context.noBackupFilesDir, "vault")

    val envelope = VaultEnvelopeStore(root)
    val pinLockout = File(root, PIN_LOCKOUT_FILE)
    val files = File(root, FILES)
    val temp = File(root, TEMP)
    val journals = File(root, JOURNAL)

    fun ciphertext(taskId: String): File = File(files, "$taskId$CIPHERTEXT_SUFFIX")

    fun metadata(taskId: String): File = File(files, "$taskId$METADATA_SUFFIX")

    fun metadataTemp(taskId: String): File = File(temp, "$taskId$METADATA_TEMP_SUFFIX")

    fun partial(taskId: String): File = File(temp, "$taskId$PARTIAL_SUFFIX")

    fun journal(taskId: String): File = File(journals, "$taskId$JOURNAL_SUFFIX")

    fun ensureDirectories(): Boolean =
        (files.isDirectory || files.mkdirs()) &&
            (temp.isDirectory || temp.mkdirs()) &&
            (journals.isDirectory || journals.mkdirs())

    fun writeJournal(taskId: String, source: File, destination: File, mode: String): File? =
        runCatching {
            if (!journals.isDirectory && !journals.mkdirs()) return null
            val file = journal(taskId)
            FileOutputStream(file).use { output ->
                Properties().apply {
                    setProperty(KEY_ID, taskId)
                    setProperty(KEY_SOURCE, source.absolutePath)
                    setProperty(KEY_DESTINATION, destination.absolutePath)
                    setProperty(KEY_MODE, mode)
                }.store(output, null)
                output.fd.sync()
            }
            file
        }.getOrNull()

    fun readJournal(file: File): Journal? = runCatching {
        val props = Properties()
        file.inputStream().use(props::load)
        val id = props.getProperty(KEY_ID).orEmpty()
        val source = props.getProperty(KEY_SOURCE).orEmpty()
        val destination = props.getProperty(KEY_DESTINATION).orEmpty()
        val mode = props.getProperty(KEY_MODE).orEmpty()
        if (id.isBlank() || source.isBlank() || destination.isBlank() || mode.isBlank()) {
            null
        } else {
            Journal(id, File(source), File(destination), mode)
        }
    }.getOrNull()

    /** Removes partial ciphertexts and journals older than a completed operation. */
    fun clearPartial(taskId: String) {
        partial(taskId).delete()
        journal(taskId).delete()
    }

    /**
     * Deletes orphaned `.part` files and interrupted restore directories on
     * startup (`kill -9` / process crash recovery), preserving only partials
     * paired with an active journal.
     */
    fun cleanStaleTempFiles() {
        val entries = temp.listFiles().orEmpty()
        entries.forEach { entry ->
            if (entry.isDirectory) {
                runCatching { entry.deleteRecursively() }
            } else if (entry.name.endsWith(PARTIAL_SUFFIX)) {
                val id = entry.name.removeSuffix(PARTIAL_SUFFIX)
                if (!journal(id).exists()) {
                    runCatching { entry.delete() }
                }
            } else {
                runCatching { entry.delete() }
            }
        }
    }

    fun deleteEncryptedPayload() {
        runCatching { files.listFiles()?.forEach { it.delete() } }
        runCatching { temp.listFiles()?.forEach { it.delete() } }
        runCatching { journals.listFiles()?.forEach { it.delete() } }
        runCatching { files.delete() }
        runCatching { temp.delete() }
        runCatching { journals.delete() }
    }

    data class Journal(
        val id: String,
        val source: File,
        val destination: File,
        val mode: String
    )

    companion object {
        const val MODE_ENCRYPT = "encrypt"
        const val MODE_DECRYPT = "decrypt"

        private const val FILES = "files"
        private const val TEMP = "tmp"
        private const val JOURNAL = "journal"
        private const val PIN_LOCKOUT_FILE = "pin_lockout.properties"
        private const val CIPHERTEXT_SUFFIX = ".nova"
        private const val METADATA_SUFFIX = ".meta"
        private const val METADATA_TEMP_SUFFIX = ".meta.tmp"
        private const val PARTIAL_SUFFIX = ".part"
        private const val JOURNAL_SUFFIX = ".enc"

        private const val KEY_ID = "id"
        private const val KEY_SOURCE = "source"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_MODE = "mode"
    }
}
