package com.nova.downloader.core.vault.crypto

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Reads and writes `envelope.v1` atomically.
 *
 * The temp file lives in the same directory so the rename is atomic on the
 * same filesystem. A crash leaves either the previous valid envelope or no
 * envelope; a leftover `.tmp` is ignored and overwritten by the next write.
 *
 * This class does not lock. The vault operation mutex must serialise writers.
 */
class VaultEnvelopeStore(directory: File) {

    val directory: File = directory
    val envelopeFile: File = File(directory, FILE_NAME)

    fun exists(): Boolean = envelopeFile.isFile

    /** Returns null only when no envelope exists; corrupt bytes throw. */
    fun read(): VaultEnvelope? {
        if (!envelopeFile.exists()) return null
        if (!envelopeFile.isFile) {
            throw VaultFormatException("Envelope path is not a file")
        }
        if (envelopeFile.length() > VaultEnvelopeFormat.MAX_HEADER_BYTES) {
            throw VaultFormatException("Envelope is too large")
        }
        val bytes = try {
            envelopeFile.readBytes()
        } catch (error: IOException) {
            throw VaultFormatException("Envelope could not be read", error)
        }
        return VaultEnvelopeCodec.decode(bytes)
    }

    fun write(envelope: VaultEnvelope) {
        val encoded = VaultEnvelopeCodec.encode(envelope)
        if (!directory.exists() && !directory.mkdirs()) {
            throw VaultFormatException("Vault directory could not be created")
        }
        val temp = File(directory, "$FILE_NAME.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(encoded)
                output.fd.sync()
            }
            moveAtomically(temp, envelopeFile)
        } catch (error: IOException) {
            temp.delete()
            throw VaultFormatException("Envelope could not be written", error)
        } finally {
            encoded.fill(0)
        }
    }

    fun delete() {
        if (envelopeFile.exists() && !envelopeFile.delete()) {
            throw VaultFormatException("Envelope could not be deleted")
        }
        File(directory, "$FILE_NAME.tmp").delete()
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    companion object {
        const val FILE_NAME = "envelope.v1"
    }
}
