package com.nova.downloader.core.vault.crypto

/**
 * Stable AAD strings for vault payloads.
 *
 * AAD binds a ciphertext to one task. It must be identical at encrypt and
 * decrypt time, so it must never include a path that can change on migration
 * or restore. The task id is stable for the life of the row.
 */
object VaultFileAad {

    private const val FILE_PREFIX = "nova-vault:v1:"
    private const val THUMBNAIL_PREFIX = "nova-vault-thumb:v1:"
    private const val METADATA_PREFIX = "nova-vault-meta:v1:"

    fun forFile(taskId: String): ByteArray =
        (FILE_PREFIX + taskId).toByteArray(Charsets.UTF_8)

    fun forThumbnail(taskId: String): ByteArray =
        (THUMBNAIL_PREFIX + taskId).toByteArray(Charsets.UTF_8)

    fun forMetadata(taskId: String): ByteArray =
        (METADATA_PREFIX + taskId).toByteArray(Charsets.UTF_8)
}
