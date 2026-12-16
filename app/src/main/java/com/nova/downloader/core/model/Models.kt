package com.nova.downloader.core.model

import java.io.File

/**
 * Domain models shared by presentation, engines and persistence.
 *
 * DownloadTask carries the resume metadata needed to prove that appending bytes
 * is safe (Range/206 + resource identity). The engine never blind-appends.
 */

enum class DownloadStatus {
    QUEUED,
    CONNECTING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    RETRY_WAIT,
    CANCELED
}

/**
 * Scheduler-provided reason a queued task is not transferring. Only reasons
 * the engine actually knows are modelled — the UI never guesses.
 */
enum class WaitReason {
    /** Wi-Fi-only is on and no unmetered link is available. */
    WIFI_REQUIRED,

    /** A retry backoff window has not elapsed yet. */
    RETRY_BACKOFF
}

enum class AdaptiveStreamKind { HLS, DASH }

/** Final deliverable requested by the user; persisted with the download task. */
enum class OutputProfile(val outputExtension: String?, val outputMimeType: String?) {
    /** Keep the downloaded/remuxed container and codecs exactly as supplied. */
    ORIGINAL(null, null),

    /** AVC video + AAC audio in MP4 for widest compatibility. */
    COMPATIBLE_MP4("mp4", "video/mp4"),

    /** HEVC video + AAC audio in MP4 for smaller files on supported devices. */
    EFFICIENT_MP4("mp4", "video/mp4"),

    /** Audio-only AAC in an MPEG-4 audio container. */
    AUDIO_M4A("m4a", "audio/mp4"),

    /** Audio-only MP3 encoded via FFmpeg libmp3lame. */
    AUDIO_MP3("mp3", "audio/mpeg"),

    /** Audio-only Ogg Opus encoded via FFmpeg libopus. */
    AUDIO_OPUS("opus", "audio/opus");

    val isAudioOnly: Boolean
        get() = this == AUDIO_M4A || this == AUDIO_MP3 || this == AUDIO_OPUS
}

/** Restart-safe phase marker for download-then-convert tasks. */
enum class PostProcessState { NONE, SOURCE_READY }

/**
 * How a vaulted row is stored on disk.
 *
 * [PLAIN_V1] is the frozen Tier A format under `filesDir/vault`: app-private
 * but unencrypted. [ENC_V1] is the B1 format under `noBackupFilesDir/vault`:
 * a Tink streaming-AEAD ciphertext. Rows are interpretable on their own, so a
 * mixed vault during migration is never guessed at.
 */
enum class VaultStorageFormat { PLAIN_V1, ENC_V1 }

/**
 * Browser-observed request contract for media that is not retrievable with a
 * plain GET (for example a POST-backed player endpoint or a bearer-protected
 * manifest). Values are bounded and sanitized at the WebView bridge before
 * entering the model; workers replay them only to the original origin.
 */
data class MediaRequestData(
    val method: String = "GET",
    val body: String? = null,
    val headers: Map<String, String> = emptyMap()
) {
    val isPlainGet: Boolean
        get() = method.equals("GET", ignoreCase = true) && body == null && headers.isEmpty()
}

data class DownloadTask(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val format: String,
    val quality: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    val resolvedUrl: String = sourceUrl,
    val pageUrl: String? = null,
    /**
     * Tier-2 merged formats carry a second stream: the video-only file is the
     * primary [sourceUrl]/[resolvedUrl]; the paired audio track is downloaded
     * beside it and merged on completion. Persisted so a queued merge survives
     * process death (Room v3 `audio_url`).
     */
    val audioUrl: String? = null,
    val fileName: String = "",
    val mimeType: String = "video/mp4",
    val destinationPath: String = "",
    val etag: String? = null,
    val lastModified: String? = null,
    val retryCount: Int = 0,
    val errorCode: String? = null,
    val error: String? = null,
    /**
     * Why a queued task is not transferring yet: the scheduler knows the
     * reason (Wi-Fi-only with no unmetered link, or a retry backoff window
     * still running) and the row shows it instead of a bare "Waiting".
     * Null means no known reason.
     */
    val waitReason: WaitReason? = null,
    /**
     * Vault (Safe Box): true once the file has been moved into the
     * app-internal vault directory. Vaulted rows leave the Library and are
     * reachable only through the biometric-gated Vault screen. Defaulted so
     * existing constructors and call sites compile unchanged.
     */
    val vaulted: Boolean = false,
    /**
     * Downloads-screen history membership. Clearing/removing a completed row
     * hides it from the queue without deleting the Library record or file.
     */
    val visibleInDownloads: Boolean = true,
    /**
     * The [visibleInDownloads] value remembered at vault move time, so a
     * restore returns the row to the place the user left it. Null for rows
     * that predate Room v10 or were never vaulted.
     */
    val preVaultVisibleInDownloads: Boolean? = null,
    /**
     * On-disk vault representation. Public rows keep the default; a vaulted
     * row says exactly how its file is stored, so legacy PLAIN_V1 rows and
     * encrypted ENC_V1 rows can coexist during migration.
     */
    val storageFormat: VaultStorageFormat = VaultStorageFormat.PLAIN_V1,
    /** Plaintext byte count of an ENC_V1 item; zero for every other row. */
    val plaintextSize: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Input playlist protocol, independent of the downloaded file's MIME type. */
    val adaptiveStreamKind: AdaptiveStreamKind? = null,
    /** Exact browser request needed to retrieve [sourceUrl], when GET is insufficient. */
    val requestData: MediaRequestData? = null,
    /** Requested final output; [OutputProfile.ORIGINAL] performs no transcoding. */
    val outputProfile: OutputProfile = OutputProfile.ORIGINAL,
    /** True once the original media is complete and only conversion remains. */
    val postProcessState: PostProcessState = PostProcessState.NONE,
    /** Hidden, app-owned source file retained across a conversion retry/restart. */
    val conversionSourcePath: String? = null,
    /** Plaintext SHA-256 hex digest recorded for encrypted/imported vault items to skip duplicates. */
    val contentSha256: String? = null,
    /** Extracted creator/channel/artist name written into MP4/M4A metadata atoms. */
    val artist: String = "",
    /** Best-effort poster/thumbnail URL used for embedding MP4/M4A cover art. */
    val thumbUrl: String? = null,
    /** Requested audio bitrate in kbps (64..320) or VBR preset sentinel (-1 = V0, -2 = V2). Null = profile Auto. */
    val audioBitrateKbps: Int? = null,
    /** Optional remote subtitle URL to hard-burn into video frames during post-processing. */
    val burnSubtitleUrl: String? = null,
    /** Extracted album / collection name written into container metadata atoms. */
    val album: String = "",
    /** Extracted release year (e.g. "2024") written into container metadata atoms. */
    val releaseYear: String = "",
    /** Extracted 1-based track index inside an album/playlist. */
    val trackNumber: Int? = null
) {
    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)

    val isActive: Boolean
        get() = status == DownloadStatus.DOWNLOADING || status == DownloadStatus.CONNECTING

    val isFinished: Boolean
        get() = status == DownloadStatus.COMPLETED || status == DownloadStatus.CANCELED

    val canResume: Boolean
        get() = downloadedBytes > 0L && !etag.isNullOrBlank()
}

data class LibraryItem(
    val id: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    /** Vault representation; [VaultStorageFormat.PLAIN_V1] for public rows. */
    val storageFormat: VaultStorageFormat = VaultStorageFormat.PLAIN_V1,
    /** Plaintext length for ENC_V1 playback; zero when not encrypted. */
    val plaintextSize: Long = 0L,
    /**
     * True for every item opened from the Vault, including legacy plaintext
     * rows. Privacy UI (share/rename, vault-locked window, delete copy) keys
     * off this rather than [storageFormat]: a PLAIN_V1 vault file is still
     * private even though its storage format matches a public library row.
     */
    val inVault: Boolean = false,
    /** Creator/channel/artist name associated with the media item. */
    val artist: String = "",
    /** Album or collection title for music tracks when known. */
    val album: String = "",
    /** Release year for audio metadata and player display. */
    val releaseYear: String = "",
    /** Optional remote artwork URL captured before publish. */
    val thumbUrl: String? = null
) {
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)
    val isEncryptedVaultItem: Boolean
        get() = storageFormat == VaultStorageFormat.ENC_V1
}

/**
 * The single Library projection for a completed download. Both the Library
 * screen and the player queue use this so a row cannot look different
 * depending on where it is shown. Vault rows report their plaintext length
 * because the ciphertext length is not what playback will decrypt.
 */
fun DownloadTask.toLibraryItem(): LibraryItem = LibraryItem(
    id = id,
    title = title,
    fileName = fileName.ifBlank { "${id}.mp4" },
    mimeType = mimeType,
    sizeBytes = when {
        storageFormat == VaultStorageFormat.ENC_V1 ->
            plaintextSize.takeIf { it > 0L } ?: totalBytes
        destinationPath.startsWith("content://") ->
            totalBytes
        else -> File(destinationPath).takeIf { it.isFile }?.length()
            ?.takeIf { it > 0L } ?: totalBytes
    },
    localPath = destinationPath,
    addedAt = updatedAt,
    storageFormat = storageFormat,
    plaintextSize = plaintextSize,
    artist = artist,
    album = album,
    releaseYear = releaseYear,
    thumbUrl = thumbUrl
)

/** Manifest preflight classification before enqueue/download. */
enum class ManifestPreflightState {
    PENDING,
    DOWNLOADABLE_VOD,
    DRM_PROTECTED,
    UNSUPPORTED_ENCRYPTION,
    LIVE_STREAM,
    EXTERNAL_AUDIO_REQUIRED,
    MALFORMED
}

data class ManifestPreflight(
    val state: ManifestPreflightState,
    val reason: String? = null
) {
    val isBlocked: Boolean get() = state != ManifestPreflightState.DOWNLOADABLE_VOD
}

data class SubtitleTrack(
    val url: String,
    val languageTag: String,
    val displayLanguage: String,
    val extension: String,
    val mimeType: String,
    val autoGenerated: Boolean = false
)

/** One concrete, validated representation of a detected media source. */
data class MediaFormat(
    val id: String,
    val label: String,
    val mimeType: String,
    val quality: String,
    val url: String,
    val contentLength: Long? = null,
    // NEW (engine upgrade) — all defaulted so existing call sites
    // (BrowserViewModel, DirectMediaExtractor, NovaSharedViewModel) compile unchanged.
    /** Tier-2: paired audio stream to merge after download. */
    val audioUrl: String? = null,
    /** One logical download = 2 streams sharing this key (merged tier). */
    val groupKey: String? = null,
    val durationSec: Long = 0L,
    val thumbUrl: String? = null,
    /** Extractor-known video title (NewPipe StreamInfo.name), e.g. "Me at the zoo". */
    val pageTitle: String = "",
    /**
     * True when [contentLength] is an estimate (HLS: duration × variant
     * bandwidth, DASH: MPD duration × bandwidth) rather than a server-stated
     * exact total. The sheet renders estimates with a "~" prefix so a download
     * CTA never claims false precision.
     */
    val isEstimate: Boolean = false,
    /** Manifest preflight result; null means not inspected or not a manifest. */
    val preflight: ManifestPreflight? = null,
    /** Browser request contract for POST/custom-header backed media. */
    val requestData: MediaRequestData? = null,
    /** Extracted subtitle sidecar tracks (SRT/VTT) exposed alongside the media. */
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** Extractor-known creator/uploader/artist name (e.g. channel or author). */
    val artist: String = "",
    /** Extractor-known album or collection title. */
    val album: String = "",
    /** Extractor-known 4-digit release year, if available. */
    val releaseYear: String = "",
    /** Extractor-known 1-based track number within album/playlist. */
    val trackNumber: Int? = null
)

/** Metadata for a page in which the browser detected downloadable media. */
data class MediaCandidate(
    val pageUrl: String,
    val title: String,
    val formats: List<MediaFormat>,
    /** Page-level duration from the site extractor (NewPipe), if known. */
    val durationSec: Long = 0L,
    /** Page-level poster/thumbnail; the sheet may show it later. */
    val thumbUrl: String? = null,
    /** Available subtitle sidecar tracks for this page. */
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** Page-level creator/uploader/artist name, if known. */
    val artist: String = "",
    /** Page-level album name, if known. */
    val album: String = "",
    /** Page-level release year, if known. */
    val releaseYear: String = ""
) {
    val hasFormats: Boolean get() = formats.isNotEmpty()
}

/** One saved page in the in-app browser. */
data class Bookmark(
    val url: String,
    val title: String,
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * One editable tile on the browser's new-tab page. The old page shipped four
 * hardcoded shortcuts with a dead "More" tile; these are user-owned and
 * persisted, so rename / reorder / remove all survive a restart.
 */
data class Shortcut(
    val url: String,
    val title: String,
    /** Stable identity that survives a rename and a reorder. */
    val id: String = url,
    val addedAt: Long = System.currentTimeMillis()
)

enum class DownloadFilter { ALL, ACTIVE, COMPLETED, QUEUED, FAILED }

enum class LibraryFilter { ALL, VIDEOS, AUDIO }

enum class LibrarySort { RECENT, NAME, LARGEST }
