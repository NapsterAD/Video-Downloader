package com.nova.downloader.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.nova.downloader.core.model.AdaptiveStreamKind
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.MediaRequestData
import com.nova.downloader.core.model.OutputProfile
import com.nova.downloader.core.model.PostProcessState
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.core.model.WaitReason
import org.json.JSONObject

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "source_url") val sourceUrl: String,
    @ColumnInfo(name = "resolved_url") val resolvedUrl: String,
    @ColumnInfo(name = "page_url") val pageUrl: String? = null,
    /** Tier-2 merged formats: paired audio stream, merged after download. */
    @ColumnInfo(name = "audio_url") val audioUrl: String? = null,
    val format: String,
    val quality: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "destination_path") val destinationPath: String,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long,
    @ColumnInfo(name = "downloaded_bytes") val downloadedBytes: Long,
    val status: String,
    val etag: String?,
    @ColumnInfo(name = "last_modified") val lastModified: String?,
    @ColumnInfo(name = "retry_count") val retryCount: Int,
    @ColumnInfo(name = "error_code") val errorCode: String?,
    val error: String?,
    /**
     * Scheduler-supplied wait reason (Room v5). Stored as the enum name; null
     * when the task is not waiting for a known reason.
     */
    @ColumnInfo(name = "wait_reason") val waitReason: String? = null,
    /**
     * Vault flag (Room v4). SQLite has no BOOLEAN: stored as INTEGER 0/1.
     * The declared default matches the MIGRATION_3_4 DDL (`DEFAULT 0`), which
     * SQLite requires when adding a NOT NULL column to an existing table.
     */
    @ColumnInfo(name = "vaulted", defaultValue = "0") val vaulted: Boolean = false,
    @ColumnInfo(name = "visible_in_downloads", defaultValue = "1")
    val visibleInDownloads: Boolean = true,
    /** Downloads visibility remembered across a vault round-trip (Room v10). */
    @ColumnInfo(name = "pre_vault_visible_in_downloads")
    val preVaultVisibleInDownloads: Boolean? = null,
    /** Vault file representation (Room v11): PLAIN_V1 or ENC_V1. */
    @ColumnInfo(name = "storage_format", defaultValue = "'PLAIN_V1'")
    val storageFormat: String = VaultStorageFormat.PLAIN_V1.name,
    /** Plaintext bytes for an ENC_V1 item; 0 for every other row (Room v11). */
    @ColumnInfo(name = "plaintext_size", defaultValue = "0")
    val plaintextSize: Long = 0L,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "adaptive_stream_kind") val adaptiveStreamKind: String? = null,
    @ColumnInfo(name = "request_method", defaultValue = "'GET'") val requestMethod: String = "GET",
    @ColumnInfo(name = "request_body") val requestBody: String? = null,
    @ColumnInfo(name = "request_headers_json") val requestHeadersJson: String? = null,
    @ColumnInfo(name = "output_profile", defaultValue = "'ORIGINAL'")
    val outputProfile: String = OutputProfile.ORIGINAL.name,
    @ColumnInfo(name = "post_process_state", defaultValue = "'NONE'")
    val postProcessState: String = PostProcessState.NONE.name,
    @ColumnInfo(name = "conversion_source_path") val conversionSourcePath: String? = null,
    @ColumnInfo(name = "content_sha256") val contentSha256: String? = null,
    /** Extracted creator/channel/artist metadata written into MP4/M4A tags (Room v13). */
    @ColumnInfo(name = "artist", defaultValue = "''") val artist: String = "",
    /** Best-effort poster/thumbnail URL used for post-download MP4/M4A cover art (Room v13). */
    @ColumnInfo(name = "thumb_url") val thumbUrl: String? = null,
    /** Custom audio conversion bitrate in kbps (Room v14). */
    @ColumnInfo(name = "audio_bitrate_kbps") val audioBitrateKbps: Int? = null,
    /** Optional remote subtitle URL burned into video during conversion (Room v14). */
    @ColumnInfo(name = "burn_subtitle_url") val burnSubtitleUrl: String? = null,
    /** Extracted album name written into media container tags (Room v15). */
    @ColumnInfo(name = "album", defaultValue = "''") val album: String = "",
    /** Extracted release year written into media container tags (Room v15). */
    @ColumnInfo(name = "release_year", defaultValue = "''") val releaseYear: String = "",
    /** Extracted 1-based track number within an album/playlist (Room v15). */
    @ColumnInfo(name = "track_number") val trackNumber: Int? = null
)

fun DownloadTask.toEntity(): DownloadEntity = DownloadEntity(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    resolvedUrl = resolvedUrl,
    pageUrl = pageUrl,
    audioUrl = audioUrl,
    format = format,
    quality = quality,
    fileName = fileName,
    mimeType = mimeType,
    destinationPath = destinationPath,
    totalBytes = totalBytes,
    downloadedBytes = downloadedBytes,
    status = status.name,
    etag = etag,
    lastModified = lastModified,
    retryCount = retryCount,
    errorCode = errorCode,
    error = error,
    waitReason = waitReason?.name,
    vaulted = vaulted,
    visibleInDownloads = visibleInDownloads,
    preVaultVisibleInDownloads = preVaultVisibleInDownloads,
    storageFormat = storageFormat.name,
    plaintextSize = plaintextSize,
    createdAt = createdAt,
    updatedAt = updatedAt,
    adaptiveStreamKind = adaptiveStreamKind?.name,
    requestMethod = requestData?.method ?: "GET",
    requestBody = requestData?.body,
    requestHeadersJson = requestData?.headers?.takeIf { it.isNotEmpty() }?.let(::encodeHeaders),
    outputProfile = outputProfile.name,
    postProcessState = postProcessState.name,
    conversionSourcePath = conversionSourcePath,
    contentSha256 = contentSha256,
    artist = artist,
    thumbUrl = thumbUrl,
    audioBitrateKbps = audioBitrateKbps,
    burnSubtitleUrl = burnSubtitleUrl,
    album = album,
    releaseYear = releaseYear,
    trackNumber = trackNumber
)

fun DownloadEntity.toDomain(): DownloadTask = DownloadTask(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    resolvedUrl = resolvedUrl,
    pageUrl = pageUrl,
    audioUrl = audioUrl,
    format = format,
    quality = quality,
    totalBytes = totalBytes,
    downloadedBytes = downloadedBytes,
    status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
    fileName = fileName,
    mimeType = mimeType,
    destinationPath = destinationPath,
    etag = etag,
    lastModified = lastModified,
    retryCount = retryCount,
    errorCode = errorCode,
    error = error,
    waitReason = waitReason?.let { name ->
        runCatching { WaitReason.valueOf(name) }.getOrNull()
    },
    vaulted = vaulted,
    visibleInDownloads = visibleInDownloads,
    preVaultVisibleInDownloads = preVaultVisibleInDownloads,
    storageFormat = runCatching { VaultStorageFormat.valueOf(storageFormat) }
        .getOrDefault(VaultStorageFormat.PLAIN_V1),
    plaintextSize = plaintextSize,
    createdAt = createdAt,
    updatedAt = updatedAt,
    adaptiveStreamKind = adaptiveStreamKind?.let { name ->
        runCatching { AdaptiveStreamKind.valueOf(name) }.getOrNull()
    },
    requestData = MediaRequestData(
        method = requestMethod,
        body = requestBody,
        headers = decodeHeaders(requestHeadersJson)
    ).takeUnless { it.isPlainGet },
    outputProfile = runCatching { OutputProfile.valueOf(outputProfile) }
        .getOrDefault(OutputProfile.ORIGINAL),
    postProcessState = runCatching { PostProcessState.valueOf(postProcessState) }
        .getOrDefault(PostProcessState.NONE),
    conversionSourcePath = conversionSourcePath,
    contentSha256 = contentSha256,
    artist = artist,
    thumbUrl = thumbUrl,
    audioBitrateKbps = audioBitrateKbps,
    burnSubtitleUrl = burnSubtitleUrl,
    album = album,
    releaseYear = releaseYear,
    trackNumber = trackNumber
)

private fun encodeHeaders(headers: Map<String, String>): String =
    JSONObject().apply { headers.forEach { (name, value) -> put(name, value) } }.toString()

private fun decodeHeaders(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val json = JSONObject(raw)
        buildMap {
            json.keys().forEach { name ->
                json.optString(name).takeIf { it.isNotBlank() }?.let { put(name, it) }
            }
        }
    }.getOrDefault(emptyMap())
}
