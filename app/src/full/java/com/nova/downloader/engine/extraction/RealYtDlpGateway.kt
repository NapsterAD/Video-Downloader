package com.nova.downloader.engine.extraction

import android.content.Context
import android.util.Log
import com.nova.downloader.core.common.UrlValidator
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `full`-flavor [YtDlpGateway] backed by `youtubedl-android` (embedded Python +
 * yt-dlp + QuickJS challenge runtime, without `youtubedl-android:ffmpeg` so
 * NOVA keeps a single LGPL `ffmpeg-kit` native binary set).
 */
@Singleton
class RealYtDlpGateway @Inject constructor(
    @param:ApplicationContext private val context: Context
) : YtDlpGateway {

    override val isAvailable: Boolean = true

    private val initMutex = Mutex()
    @Volatile
    private var initialized: Boolean = false
    @Volatile
    private var cachedVersion: String? = null

    private suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (!initialized) {
                YoutubeDL.getInstance().init(context)
                initialized = true
            }
        }
    }

    override suspend fun version(): String? = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val ytdl = YoutubeDL.getInstance()
            val stored = ytdl.versionName(context)?.takeIf { it.isNotBlank() }
                ?: ytdl.version(context)?.takeIf { it.isNotBlank() }
            if (stored != null) {
                cachedVersion = stored
                return@runCatching stored
            }
            cachedVersion?.let { return@runCatching it }
            val probe = ytdl.execute(YoutubeDLRequest(emptyList()).addOption("--version")).out
            probe.trim().lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
                ?.also { cachedVersion = it }
        }.onFailure { error ->
            Log.w(TAG, "Failed to read yt-dlp version", error)
        }.getOrNull()
    }

    override suspend fun extractInfo(pageUrl: String): YtDlpInfoSnapshot? = withContext(Dispatchers.IO) {
        if (!UrlValidator.isSafe(pageUrl)) return@withContext null
        ensureInitialized()
        val request = YoutubeDLRequest(pageUrl)
            .addOption("--no-playlist")
            .addOption("--no-warnings")
            .addOption("--socket-timeout", 15)
        val info: VideoInfo = YoutubeDL.getInstance().getInfo(request)
        mapInfo(info)
    }

    override suspend fun updateStable(): YtDlpUpdateResult = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val ytdl = YoutubeDL.getInstance()
            val status = ytdl.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            cachedVersion = null
            val currentVersion = ytdl.versionName(context)?.takeIf { it.isNotBlank() }
                ?: ytdl.version(context).orEmpty()
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> YtDlpUpdateResult.Updated(currentVersion)
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> YtDlpUpdateResult.AlreadyUpToDate(currentVersion)
                null -> YtDlpUpdateResult.Failed("Update status unavailable")
            }
        }.getOrElse { error ->
            YtDlpUpdateResult.Failed(error.message ?: "yt-dlp update failed")
        }
    }

    override suspend fun runDiagnostics(): YtDlpDiagnostics? = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val ytdl = YoutubeDL.getInstance()
            val out = ytdl.execute(YoutubeDLRequest(emptyList()).addOption("--version")).out
            val ver = out.trim().lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { ytdl.versionName(context).orEmpty() }
                .ifBlank { ytdl.version(context).orEmpty() }
            val ready = ver.isNotBlank()
            val libDir = context.applicationInfo.nativeLibraryDir?.let(::File)
            val hasQuickJs = libDir?.list()?.any { name ->
                name.contains("qjs", ignoreCase = true) || name.contains("quickjs", ignoreCase = true)
            } == true
            val detail = buildString {
                append(if (ready) "yt-dlp $ver ready" else "yt-dlp unavailable")
                if (hasQuickJs) append(" · QuickJS bundled")
            }
            YtDlpDiagnostics(version = ver, runtimeReady = ready, detail = detail)
        }.getOrElse { error ->
            YtDlpDiagnostics(
                version = cachedVersion.orEmpty(),
                runtimeReady = false,
                detail = error.message ?: "yt-dlp runtime check failed"
            )
        }
    }

    private fun mapInfo(info: VideoInfo): YtDlpInfoSnapshot {
        val poster = info.thumbnail?.takeIf { UrlValidator.isSafe(it) }
            ?: info.thumbnails
                .orEmpty()
                .lastOrNull { UrlValidator.isSafe(it.url) }
                ?.url
                .orEmpty()

        return YtDlpInfoSnapshot(
            id = info.id.orEmpty(),
            title = info.title.orEmpty(),
            fulltitle = info.fulltitle.orEmpty(),
            uploader = info.uploader.orEmpty(),
            durationSec = info.duration.toLong().coerceAtLeast(0L),
            thumbnail = poster,
            webpageUrl = info.webpageUrl.orEmpty(),
            extractorKey = info.extractorKey?.takeIf { it.isNotBlank() } ?: info.extractor.orEmpty(),
            manifestUrl = info.manifestUrl.orEmpty(),
            url = info.url.orEmpty(),
            ext = info.ext.orEmpty(),
            fileSize = info.fileSize,
            fileSizeApproximate = info.fileSizeApproximate,
            httpHeaders = cleanHeaders(info.httpHeaders),
            formats = info.formats.orEmpty().map(::mapFormat),
            requestedFormats = info.requestedFormats.orEmpty().map(::mapFormat)
        )
    }

    private fun mapFormat(format: VideoFormat): YtDlpFormatSnapshot = YtDlpFormatSnapshot(
        formatId = format.formatId.orEmpty(),
        format = format.format.orEmpty(),
        formatNote = format.formatNote.orEmpty(),
        ext = format.ext.orEmpty(),
        vcodec = format.vcodec.orEmpty(),
        acodec = format.acodec.orEmpty(),
        width = format.width,
        height = format.height,
        fps = format.fps,
        tbrKbps = format.tbr,
        abrKbps = format.abr,
        fileSize = format.fileSize,
        fileSizeApproximate = format.fileSizeApproximate,
        url = format.url.orEmpty(),
        manifestUrl = format.manifestUrl.orEmpty(),
        httpHeaders = cleanHeaders(format.httpHeaders)
    )

    private fun cleanHeaders(raw: Map<String, String>?): Map<String, String> =
        raw.orEmpty()
            .entries
            .mapNotNull { (k, v) ->
                val key = k?.trim().orEmpty()
                val value = v?.trim().orEmpty()
                if (key.isEmpty() || value.isEmpty()) null else key to value
            }
            .toMap()

    companion object {
        private const val TAG = "RealYtDlpGateway"
    }
}
