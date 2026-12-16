package com.nova.downloader.core.vault.crypto

import com.google.crypto.tink.StreamingAead
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Zero-knowledge offline/SAF backup container (`NOVABAK1`) for L3 Vault recovery.
 *
 * The bundle stores ONLY ciphertext and recovery metadata:
 * - Recovery-only header (`version`, `envelopeId`, `recoveryKdf`, `recoverySalt`,
 *   `recoveryIterations`, `recoveryNonce`, `recoveryWrappedKeyset`). Local PIN
 *   salts, Keystore aliases, Keystore blobs, and L1 slots are omitted.
 * - AES-256-GCM encrypted item manifest keyed via HKDF from the unwrapped Tink DEK.
 * - Verbatim `.nova` ciphertext payloads for each `ENC_V1` entry.
 */
object VaultBackupArchive {

    private val MAGIC = "NOVABAK1".toByteArray(StandardCharsets.US_ASCII)
    private val MANIFEST_AAD_PREFIX = "NOVABAK1:manifest:".toByteArray(StandardCharsets.US_ASCII)
    private const val ARCHIVE_VERSION = 1
    private const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
    private const val MAX_ITEM_COUNT = 20_000
    private const val MAX_ID_BYTES = 256
    private const val MAX_SINGLE_FILE_BYTES = 64L * 1024L * 1024L * 1024L
    private const val BUFFER_SIZE = 64 * 1024

    data class ManifestEntry(
        val id: String,
        val title: String,
        val fileName: String,
        val mimeType: String,
        val plaintextSize: Long,
        val createdAt: Long,
        val updatedAt: Long,
        val ciphertextSize: Long
    )

    data class BackupSourceItem(
        val entry: ManifestEntry,
        val encryptedFile: File
    )

    data class StagedBackupItem(
        val entry: ManifestEntry,
        val stagedFile: File
    )

    data class ExportSummary(
        val itemCount: Int,
        val totalBytes: Long
    )

    data class DecodedBackup(
        val recoveryHeader: VaultEnvelope,
        val serializedKeyset: ByteArray,
        val items: List<StagedBackupItem>
    )

    fun exportToStream(
        envelope: VaultEnvelope,
        serializedKeyset: ByteArray,
        sourceItems: List<BackupSourceItem>,
        output: OutputStream
    ): ExportSummary {
        VaultEnvelopeCodec.validate(envelope)
        if (sourceItems.size > MAX_ITEM_COUNT) {
            throw VaultFormatException("Backup item count exceeds limit")
        }
        val manifestBytes = encodeManifest(sourceItems.map { it.entry })
        val manifestKey = VaultCrypto.backupManifestKey(serializedKeyset, envelope.envelopeId)
        val wrappedManifest = try {
            AesGcm.wrap(
                key = manifestKey,
                plaintext = manifestBytes,
                aad = manifestAad(envelope.envelopeId)
            )
        } finally {
            manifestKey.fill(0)
            manifestBytes.fill(0)
        }

        val buffered = BufferedOutputStream(output, BUFFER_SIZE)
        val data = DataOutputStream(buffered)
        var bytesWritten = 0L
        data.write(MAGIC)
        bytesWritten += MAGIC.size
        data.writeShort(ARCHIVE_VERSION)
        bytesWritten += 2
        data.writeShort(0) // flags
        bytesWritten += 2
        data.writeInt(envelope.version)
        bytesWritten += 4
        data.write(envelope.envelopeId)
        bytesWritten += envelope.envelopeId.size
        data.writeLong(envelope.createdAtMillis)
        bytesWritten += 8
        data.writeByte(envelope.keysetFormat)
        bytesWritten += 1
        data.writeByte(envelope.recoveryKdf)
        bytesWritten += 1
        data.writeByte(envelope.recoveryCodeFormat)
        bytesWritten += 1
        data.writeByte(envelope.recoverySalt.size)
        bytesWritten += 1
        data.write(envelope.recoverySalt)
        bytesWritten += envelope.recoverySalt.size
        data.writeInt(envelope.recoveryIterations)
        bytesWritten += 4
        data.writeByte(envelope.recoveryNonce.size)
        bytesWritten += 1
        data.write(envelope.recoveryNonce)
        bytesWritten += envelope.recoveryNonce.size
        data.writeInt(envelope.recoveryWrappedKeyset.size)
        bytesWritten += 4
        data.write(envelope.recoveryWrappedKeyset)
        bytesWritten += envelope.recoveryWrappedKeyset.size
        data.writeByte(wrappedManifest.nonce.size)
        bytesWritten += 1
        data.write(wrappedManifest.nonce)
        bytesWritten += wrappedManifest.nonce.size
        data.writeInt(wrappedManifest.ciphertext.size)
        bytesWritten += 4
        data.write(wrappedManifest.ciphertext)
        bytesWritten += wrappedManifest.ciphertext.size
        data.writeInt(sourceItems.size)
        bytesWritten += 4

        val buffer = ByteArray(BUFFER_SIZE)
        for (item in sourceItems) {
            val idBytes = item.entry.id.toByteArray(StandardCharsets.UTF_8)
            if (idBytes.isEmpty() || idBytes.size > MAX_ID_BYTES) {
                throw VaultFormatException("Invalid backup item id")
            }
            if (!item.encryptedFile.isFile || item.encryptedFile.length() != item.entry.ciphertextSize) {
                throw IOException("Missing or modified vault payload for ${item.entry.id}")
            }
            data.writeShort(idBytes.size)
            bytesWritten += 2
            data.write(idBytes)
            bytesWritten += idBytes.size
            data.writeLong(item.entry.ciphertextSize)
            bytesWritten += 8

            var copied = 0L
            item.encryptedFile.inputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    data.write(buffer, 0, read)
                    copied += read
                }
            }
            if (copied != item.entry.ciphertextSize) {
                throw IOException("Payload length changed while writing backup")
            }
            bytesWritten += copied
        }
        data.flush()
        return ExportSummary(itemCount = sourceItems.size, totalBytes = bytesWritten)
    }

    /**
     * Reads [input], authenticates the L2 [recoveryCode], decrypts and checks
     * the manifest, streams every `.nova` payload to [stagingDir], and runs
     * [VaultFileCipher.verify] on every file before returning.
     *
     * Note: callers must zero [DecodedBackup.serializedKeyset] and delete any
     * unused [stagingDir] files in a `finally` block.
     */
    fun decodeAndStage(
        input: InputStream,
        recoveryCode: CharArray,
        stagingDir: File
    ): DecodedBackup {
        if (!stagingDir.exists()) {
            stagingDir.mkdirs()
        }
        val data = DataInputStream(BufferedInputStream(input, BUFFER_SIZE))
        val recoveryHeader: VaultEnvelope
        val manifestNonce: ByteArray
        val manifestCiphertext: ByteArray
        val itemCount: Int
        try {
            val magic = ByteArray(MAGIC.size)
            data.readFully(magic)
            if (!magic.contentEquals(MAGIC)) {
                throw VaultFormatException("Not a NOVA backup bundle")
            }
            val version = data.readUnsignedShort()
            if (version != ARCHIVE_VERSION) {
                throw VaultFormatException("Unsupported backup version $version")
            }
            val flags = data.readUnsignedShort()
            if (flags != 0) {
                throw VaultFormatException("Unsupported backup flags $flags")
            }
            val sourceVersion = data.readInt()
            val envelopeId = ByteArray(VaultEnvelopeFormat.ENVELOPE_ID_BYTES)
            data.readFully(envelopeId)
            val createdAt = data.readLong()
            val keysetFormat = data.readUnsignedByte()
            val recoveryKdf = data.readUnsignedByte()
            val recoveryCodeFormat = data.readUnsignedByte()
            val recoverySaltLen = readBoundedInt(data.readUnsignedByte(), VaultEnvelopeFormat.MIN_SALT_BYTES, VaultEnvelopeFormat.MAX_SALT_BYTES, "recovery salt")
            val recoverySalt = ByteArray(recoverySaltLen)
            data.readFully(recoverySalt)
            val recoveryIterations = data.readInt()
            val recoveryNonceLen = readBoundedInt(data.readUnsignedByte(), VaultEnvelopeFormat.MIN_NONCE_BYTES, VaultEnvelopeFormat.MAX_NONCE_BYTES, "recovery nonce")
            val recoveryNonce = ByteArray(recoveryNonceLen)
            data.readFully(recoveryNonce)
            val recoveryBlobLen = readBoundedInt(data.readInt(), 1, VaultEnvelopeFormat.MAX_WRAPPED_BYTES, "recovery blob")
            val recoveryBlob = ByteArray(recoveryBlobLen)
            data.readFully(recoveryBlob)

            manifestNonce = ByteArray(
                readBoundedInt(data.readUnsignedByte(), VaultEnvelopeFormat.MIN_NONCE_BYTES, VaultEnvelopeFormat.MAX_NONCE_BYTES, "manifest nonce")
            )
            data.readFully(manifestNonce)
            manifestCiphertext = ByteArray(
                readBoundedInt(data.readInt(), 1, MAX_MANIFEST_BYTES, "manifest ciphertext")
            )
            data.readFully(manifestCiphertext)

            itemCount = readBoundedInt(data.readInt(), 0, MAX_ITEM_COUNT, "backup item count")

            recoveryHeader = VaultEnvelope(
                version = sourceVersion,
                flags = 0,
                envelopeId = envelopeId,
                createdAtMillis = createdAt,
                updatedAtMillis = createdAt,
                keysetFormat = keysetFormat,
                keystoreAlias = "",
                recoveryKdf = recoveryKdf,
                recoveryCodeFormat = recoveryCodeFormat,
                recoverySalt = recoverySalt,
                recoveryIterations = recoveryIterations,
                keystoreNonce = ByteArray(0),
                keystoreWrappedKeyset = ByteArray(0),
                recoveryNonce = recoveryNonce,
                recoveryWrappedKeyset = recoveryBlob
            )
            VaultEnvelopeCodec.validateRecoveryHeader(recoveryHeader)
        } catch (error: EOFException) {
            throw VaultFormatException("Backup bundle is truncated", error)
        }

        val serializedKeyset = try {
            VaultCrypto.unwrapBackupRecoveryRaw(recoveryHeader, recoveryCode)
        } catch (error: VaultFormatException) {
            throw VaultAuthenticationException("Recovery code did not decode or match backup", error)
        }
        val manifestEntries: List<ManifestEntry>
        val aead: StreamingAead
        try {
            val manifestKey = VaultCrypto.backupManifestKey(serializedKeyset, recoveryHeader.envelopeId)
            val manifestPlain = try {
                AesGcm.unwrap(
                    key = manifestKey,
                    wrapped = WrappedKey(manifestCiphertext, manifestNonce),
                    aad = manifestAad(recoveryHeader.envelopeId)
                )
            } finally {
                manifestKey.fill(0)
            }
            manifestEntries = try {
                decodeManifest(manifestPlain)
            } finally {
                manifestPlain.fill(0)
            }
            if (manifestEntries.size != itemCount) {
                throw VaultFormatException("Manifest count does not match backup payload count")
            }
            aead = VaultCrypto.parseStreamingAeadPublic(serializedKeyset)
        } catch (error: Throwable) {
            serializedKeyset.fill(0)
            throw error
        }

        val staged = ArrayList<StagedBackupItem>(itemCount)
        try {
            val buffer = ByteArray(BUFFER_SIZE)
            val seenIds = HashSet<String>(itemCount)
            for (index in 0 until itemCount) {
                val idLen = readBoundedInt(data.readUnsignedShort(), 1, MAX_ID_BYTES, "item id")
                val idBytes = ByteArray(idLen)
                data.readFully(idBytes)
                val id = String(idBytes, StandardCharsets.UTF_8)
                val entry = manifestEntries[index]
                if (id != entry.id || !seenIds.add(id)) {
                    throw VaultFormatException("Backup item order or id mismatch")
                }
                val ciphertextSize = data.readLong()
                if (ciphertextSize < 0L || ciphertextSize > MAX_SINGLE_FILE_BYTES || ciphertextSize != entry.ciphertextSize) {
                    throw VaultFormatException("Backup item length mismatch for ${entry.id}")
                }
                val stagedFile = File(stagingDir, "${entry.id}.nova.stage")
                stagedFile.outputStream().use { out ->
                    var remaining = ciphertextSize
                    while (remaining > 0L) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = data.read(buffer, 0, toRead)
                        if (read < 0) {
                            throw EOFException("Backup stream ended early")
                        }
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                }
                val verified = VaultFileCipher.verify(
                    streamingAead = aead,
                    source = stagedFile,
                    aad = VaultFileAad.forFile(entry.id),
                    expectedLength = entry.plaintextSize
                )
                if (!verified) {
                    runCatching { stagedFile.delete() }
                    throw VaultFormatException("Backup payload verification failed for ${entry.id}")
                }
                staged.add(StagedBackupItem(entry = entry, stagedFile = stagedFile))
            }
            if (data.read() != -1) {
                throw VaultFormatException("Backup bundle has unexpected trailing data")
            }
            return DecodedBackup(
                recoveryHeader = recoveryHeader,
                serializedKeyset = serializedKeyset,
                items = staged
            )
        } catch (error: Throwable) {
            serializedKeyset.fill(0)
            staged.forEach { runCatching { it.stagedFile.delete() } }
            if (error is EOFException) {
                throw VaultFormatException("Backup bundle is truncated", error)
            }
            throw error
        }
    }

    private fun manifestAad(envelopeId: ByteArray): ByteArray =
        ByteArray(MANIFEST_AAD_PREFIX.size + envelopeId.size).also { out ->
            MANIFEST_AAD_PREFIX.copyInto(out, 0)
            envelopeId.copyInto(out, MANIFEST_AAD_PREFIX.size)
        }

    private fun encodeManifest(entries: List<ManifestEntry>): ByteArray {
        val out = ByteArrayOutputStream(entries.size * 128 + 16)
        DataOutputStream(out).use { data ->
            data.writeInt(entries.size)
            entries.forEach { item ->
                writeManifestString(data, item.id, MAX_ID_BYTES, "id")
                writeManifestString(data, item.title, MAX_META_STRING_BYTES, "title")
                writeManifestString(data, item.fileName, MAX_META_STRING_BYTES, "fileName")
                writeManifestString(data, item.mimeType, MAX_META_STRING_BYTES, "mimeType")
                data.writeLong(item.plaintextSize)
                data.writeLong(item.createdAt)
                data.writeLong(item.updatedAt)
                data.writeLong(item.ciphertextSize)
            }
        }
        return out.toByteArray()
    }

    private fun decodeManifest(bytes: ByteArray): List<ManifestEntry> {
        val data = DataInputStream(ByteArrayInputStream(bytes))
        return try {
            val count = readBoundedInt(data.readInt(), 0, MAX_ITEM_COUNT, "manifest count")
            val entries = List(count) { idx ->
                val id = readManifestString(data, MAX_ID_BYTES, "manifest[$idx].id")
                if (id.isBlank() || id.contains('/') || id.contains('\\') || id.contains("..")) {
                    throw VaultFormatException("Backup manifest entry $idx has invalid id")
                }
                val title = readManifestString(data, MAX_META_STRING_BYTES, "manifest[$idx].title")
                val fileName = readManifestString(data, MAX_META_STRING_BYTES, "manifest[$idx].fileName")
                val mimeType = readManifestString(data, MAX_META_STRING_BYTES, "manifest[$idx].mimeType")
                val plaintextSize = data.readLong()
                val createdAt = data.readLong()
                val updatedAt = data.readLong()
                val ciphertextSize = data.readLong()
                if (plaintextSize < 0L || ciphertextSize < 0L) {
                    throw VaultFormatException("Backup manifest entry $idx has negative size")
                }
                ManifestEntry(
                    id = id,
                    title = title,
                    fileName = fileName,
                    mimeType = mimeType,
                    plaintextSize = plaintextSize,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    ciphertextSize = ciphertextSize
                )
            }
            if (data.read() != -1) {
                throw VaultFormatException("Backup manifest has trailing bytes")
            }
            entries
        } catch (error: EOFException) {
            throw VaultFormatException("Backup manifest is truncated", error)
        }
    }

    private fun writeManifestString(data: DataOutputStream, value: String, maxBytes: Int, label: String) {
        val raw = value.toByteArray(StandardCharsets.UTF_8)
        if (raw.size > maxBytes) {
            throw VaultFormatException("Backup manifest $label exceeds limit")
        }
        data.writeInt(raw.size)
        data.write(raw)
    }

    private fun readManifestString(data: DataInputStream, maxBytes: Int, label: String): String {
        val len = readBoundedInt(data.readInt(), 0, maxBytes, label)
        val raw = ByteArray(len)
        data.readFully(raw)
        return String(raw, StandardCharsets.UTF_8)
    }

    private fun readBoundedInt(value: Int, min: Int, max: Int, label: String): Int {
        if (value < min || value > max) {
            throw VaultFormatException("Backup $label is out of bounds: $value")
        }
        return value
    }

    private const val MAX_META_STRING_BYTES = 4 * 1024
}
