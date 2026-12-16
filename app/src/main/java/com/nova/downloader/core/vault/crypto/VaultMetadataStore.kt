package com.nova.downloader.core.vault.crypto

import com.google.crypto.tink.StreamingAead
import com.nova.downloader.core.model.DownloadTask
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Per-item encrypted metadata stored alongside `<taskId>.nova` in `noBackupFilesDir/vault/files/<taskId>.meta`.
 *
 * Uses the active Vault DEK ([StreamingAead]) and binds ciphertext to `taskId`
 * via [VaultFileAad.forMetadata] so sensitive titles, filenames, and source/page
 * URLs are never stored in plaintext inside Room for `ENC_V1` items.
 */
data class VaultItemMetadata(
    val title: String,
    val fileName: String,
    val sourceUrl: String,
    val pageUrl: String?,
    val mimeType: String,
    val artist: String = ""
)

object VaultMetadataStore {

    const val REDACTED_TITLE = "Vault item"
    private const val MAX_METADATA_BYTES = 256 * 1024

    fun redactedFileName(taskId: String, originalFileName: String, mimeType: String): String {
        val ext = originalFileName.substringAfterLast('.', "")
            .trim()
            .takeIf { it.isNotBlank() && it.length <= 8 && it.all(Char::isLetterOrDigit) }
            ?: defaultExtensionForMime(mimeType)
        return "vault-${taskId.take(8)}.$ext"
    }

    fun write(
        streamingAead: StreamingAead,
        destination: File,
        tempFile: File,
        taskId: String,
        metadata: VaultItemMetadata
    ) {
        val jsonBytes = JSONObject().apply {
            put("v", 1)
            put("title", metadata.title)
            put("fileName", metadata.fileName)
            put("sourceUrl", metadata.sourceUrl)
            if (!metadata.pageUrl.isNullOrBlank()) {
                put("pageUrl", metadata.pageUrl)
            }
            if (metadata.artist.isNotBlank()) {
                put("artist", metadata.artist)
            }
            put("mimeType", metadata.mimeType)
        }.toString().toByteArray(StandardCharsets.UTF_8)

        tempFile.delete()
        destination.delete()
        try {
            ByteArrayInputStream(jsonBytes).use { input ->
                VaultFileCipher.encryptFromStream(
                    streamingAead = streamingAead,
                    input = input,
                    destination = tempFile,
                    aad = VaultFileAad.forMetadata(taskId)
                )
            }
            if (!tempFile.renameTo(destination)) {
                throw IOException("Encrypted vault metadata could not be placed")
            }
        } catch (error: Exception) {
            tempFile.delete()
            destination.delete()
            throw error
        } finally {
            jsonBytes.fill(0)
        }
    }

    fun read(
        streamingAead: StreamingAead,
        source: File,
        taskId: String
    ): VaultItemMetadata? {
        if (!source.isFile) return null
        return runCatching {
            val out = ByteArrayOutputStream(512)
            VaultFileCipher.decryptToStream(
                streamingAead = streamingAead,
                source = source,
                output = out,
                aad = VaultFileAad.forMetadata(taskId)
            )
            val bytes = out.toByteArray()
            if (bytes.size > MAX_METADATA_BYTES) return@runCatching null
            val json = JSONObject(String(bytes, StandardCharsets.UTF_8))
            VaultItemMetadata(
                title = json.optString("title", ""),
                fileName = json.optString("fileName", ""),
                sourceUrl = json.optString("sourceUrl", ""),
                pageUrl = json.optString("pageUrl", "").takeIf { it.isNotBlank() },
                mimeType = json.optString("mimeType", ""),
                artist = json.optString("artist", "")
            )
        }.getOrNull()
    }

    fun toRedactedTask(
        task: DownloadTask,
        destinationPath: String,
        plaintextSize: Long,
        preVaultVisibleInDownloads: Boolean?,
        originalFileName: String,
        originalMimeType: String,
        contentSha256: String?
    ): DownloadTask = task.copy(
        title = REDACTED_TITLE,
        artist = "",
        sourceUrl = "",
        resolvedUrl = "",
        pageUrl = null,
        thumbUrl = null,
        burnSubtitleUrl = null,
        audioUrl = null,
        requestData = null,
        conversionSourcePath = null,
        fileName = redactedFileName(task.id, originalFileName, originalMimeType),
        mimeType = originalMimeType,
        destinationPath = destinationPath,
        vaulted = true,
        visibleInDownloads = false,
        preVaultVisibleInDownloads = preVaultVisibleInDownloads,
        storageFormat = com.nova.downloader.core.model.VaultStorageFormat.ENC_V1,
        plaintextSize = plaintextSize,
        updatedAt = System.currentTimeMillis(),
        contentSha256 = contentSha256 ?: task.contentSha256
    )

    private fun defaultExtensionForMime(mimeType: String): String = when {
        mimeType.startsWith("image/", ignoreCase = true) ->
            mimeType.substringAfter('/').substringBefore(';')
                .removePrefix("x-adobe-")
                .removePrefix("x-canon-")
                .removePrefix("x-nikon-")
                .removePrefix("x-sony-")
                .ifBlank { "jpg" }
        mimeType.startsWith("audio/", ignoreCase = true) -> "m4a"
        else -> "mp4"
    }
}
