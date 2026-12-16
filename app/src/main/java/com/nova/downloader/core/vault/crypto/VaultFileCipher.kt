package com.nova.downloader.core.vault.crypto

import com.google.crypto.tink.StreamingAead
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.CancellationException

private const val COPY_BUFFER_SIZE: Int = 64 * 1024
private const val PROGRESS_EMIT_STEP_BYTES: Long = 256L * 1024L

/**
 * Streaming encryption for vault payloads.
 *
 * The plaintext is never written inside the vault directory: callers encrypt
 * from a public/app source into `tmp/<id>.part`, verify the ciphertext, then
 * rename it into `files/<id>.nova`. Decryption goes the other way, into a
 * caller-owned destination (an app-private restore temp or a SAF stream).
 *
 * Every operation uses an AAD bound to the task id ([VaultFileAad]); a
 * ciphertext moved to another item fails authentication instead of playing
 * someone else's bytes.
 */
object VaultFileCipher {

    /**
     * Encrypts [source] into a fresh [destination]. Returns the plaintext byte
     * count. The destination is deleted on failure; an existing destination is
     * never overwritten.
     */
    data class EncryptedStreamStats(
        val plaintextLength: Long,
        val sha256Hex: String
    )

    fun encrypt(
        streamingAead: StreamingAead,
        source: File,
        destination: File,
        aad: ByteArray
    ): Long = source.inputStream().use { input ->
        encryptFromStream(streamingAead, input, destination, aad)
    }

    /**
     * Encrypts [input] directly into a fresh [destination] without creating an
     * intermediate plaintext file on disk. Returns the plaintext byte count.
     */
    fun encryptFromStream(
        streamingAead: StreamingAead,
        input: InputStream,
        destination: File,
        aad: ByteArray
    ): Long = encryptFromStreamWithHash(
        streamingAead = streamingAead,
        input = input,
        destination = destination,
        aad = aad
    ).plaintextLength

    /**
     * Streams [input] directly through Tink into [destination] while computing
     * a plaintext SHA-256 digest in one pass and honoring [isCanceled] +
     * throttled [onBytesProcessed] callbacks. Deletes [destination] on error or
     * cancellation.
     */
    fun encryptFromStreamWithHash(
        streamingAead: StreamingAead,
        input: InputStream,
        destination: File,
        aad: ByteArray,
        onBytesProcessed: ((Long) -> Unit)? = null,
        isCanceled: (() -> Boolean)? = null
    ): EncryptedStreamStats {
        destination.parentFile?.mkdirs()
        if (destination.exists()) {
            throw IOException("Vault destination already exists")
        }
        var channel: FileChannel? = null
        try {
            channel = FileChannel.open(
                destination.toPath(),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            )
            var total = 0L
            var lastReported = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            val encrypting = streamingAead.newEncryptingChannel(channel, aad)
            Channels.newOutputStream(encrypting).use { output ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    if (isCanceled?.invoke() == true) {
                        throw CancellationException("Vault encryption canceled")
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    total += read
                    if (onBytesProcessed != null && total - lastReported >= PROGRESS_EMIT_STEP_BYTES) {
                        lastReported = total
                        onBytesProcessed(total)
                    }
                }
            }
            if (isCanceled?.invoke() == true) {
                throw CancellationException("Vault encryption canceled")
            }
            onBytesProcessed?.invoke(total)
            // The encrypting channel closes the descriptor; reopening and
            // forcing flushes the file's dirty pages before the caller commits
            // or deletes the source copy.
            FileChannel.open(destination.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            return EncryptedStreamStats(plaintextLength = total, sha256Hex = shaHex)
        } catch (error: Throwable) {
            runCatching { channel?.close() }
            runCatching { destination.delete() }
            throw error
        }
    }

    /**
     * Decrypts [source] into [destination], replacing it. Returns the plaintext
     * byte count. The destination is deleted if authentication or I/O fails.
     */
    fun decrypt(
        streamingAead: StreamingAead,
        source: File,
        destination: File,
        aad: ByteArray
    ): Long {
        destination.parentFile?.mkdirs()
        destination.delete()
        return try {
            destination.outputStream().use { output ->
                decryptToStream(streamingAead, source, output, aad)
            }
        } catch (error: Exception) {
            runCatching { destination.delete() }
            throw error
        }
    }

    /** Decrypts [source] into an arbitrary sink (restore temp, SAF export). */
    fun decryptToStream(
        streamingAead: StreamingAead,
        source: File,
        output: OutputStream,
        aad: ByteArray
    ): Long {
        var total = 0L
        FileChannel.open(source.toPath(), StandardOpenOption.READ).use { channel ->
            val decrypting = streamingAead.newDecryptingChannel(channel, aad)
            Channels.newInputStream(decrypting).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    total += read
                }
            }
        }
        output.flush()
        return total
    }

    /**
     * Opens the ciphertext and decrypts every byte to a counting sink.
     * Length alone is not proof: a truncated or corrupt tail must fail before
     * the source plaintext is deleted. Returns true only for a full, valid
     * stream of [expectedLength] plaintext bytes.
     */
    fun verify(
        streamingAead: StreamingAead,
        source: File,
        aad: ByteArray,
        expectedLength: Long,
        isCanceled: (() -> Boolean)? = null
    ): Boolean = runCatching {
        var counted = 0L
        FileChannel.open(source.toPath(), StandardOpenOption.READ).use { channel ->
            val decrypting = streamingAead.newDecryptingChannel(channel, aad)
            Channels.newInputStream(decrypting).use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    if (isCanceled?.invoke() == true) {
                        throw CancellationException("Vault verification canceled")
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    counted += read
                }
            }
        }
        counted == expectedLength
    }.getOrDefault(false)
}
