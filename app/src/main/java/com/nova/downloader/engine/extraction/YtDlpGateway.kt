package com.nova.downloader.engine.extraction

/**
 * Flavor-neutral abstraction over yt-dlp (`youtubedl-android` in the `full`
 * distribution flavor, no-op in `play`). Zero `com.yausername.*` symbols cross
 * into `src/main` so Play APKs never ship embedded Python or yt-dlp binaries.
 */
data class YtDlpFormatSnapshot(
    val formatId: String,
    val format: String = "",
    val formatNote: String = "",
    val ext: String = "",
    val vcodec: String = "",
    val acodec: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val tbrKbps: Int = 0,
    val abrKbps: Int = 0,
    val fileSize: Long = 0L,
    val fileSizeApproximate: Long = 0L,
    val url: String = "",
    val manifestUrl: String = "",
    val httpHeaders: Map<String, String> = emptyMap()
)

data class YtDlpInfoSnapshot(
    val id: String = "",
    val title: String = "",
    val fulltitle: String = "",
    val uploader: String = "",
    val durationSec: Long = 0L,
    val thumbnail: String = "",
    val webpageUrl: String = "",
    val extractorKey: String = "",
    val manifestUrl: String = "",
    val url: String = "",
    val ext: String = "",
    val fileSize: Long = 0L,
    val fileSizeApproximate: Long = 0L,
    val httpHeaders: Map<String, String> = emptyMap(),
    val formats: List<YtDlpFormatSnapshot> = emptyList(),
    val requestedFormats: List<YtDlpFormatSnapshot> = emptyList(),
    val subtitles: List<SnapshotSubtitle> = emptyList()
)

sealed interface YtDlpUpdateResult {
    data class Updated(val version: String) : YtDlpUpdateResult
    data class AlreadyUpToDate(val version: String) : YtDlpUpdateResult
    data object Unavailable : YtDlpUpdateResult
    data class Failed(val reason: String) : YtDlpUpdateResult
}

data class YtDlpDiagnostics(
    val version: String,
    val runtimeReady: Boolean,
    val detail: String
)

interface YtDlpGateway {
    val isAvailable: Boolean
    suspend fun version(): String? = null
    suspend fun extractInfo(pageUrl: String): YtDlpInfoSnapshot?
    suspend fun updateStable(): YtDlpUpdateResult = YtDlpUpdateResult.Unavailable
    suspend fun runDiagnostics(): YtDlpDiagnostics? = null
}

object NoopYtDlpGateway : YtDlpGateway {
    override val isAvailable: Boolean = false
    override suspend fun extractInfo(pageUrl: String): YtDlpInfoSnapshot? = null
}
