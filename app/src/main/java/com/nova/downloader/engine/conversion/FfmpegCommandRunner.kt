package com.nova.downloader.engine.conversion

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.nova.downloader.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Result of one FFmpeg CLI execution. */
data class FfmpegExecutionResult(
    val success: Boolean,
    val canceled: Boolean = false,
    val returnCode: Int = -1,
    val tailLogs: String = ""
)

/** Lightweight probe snapshot needed for accurate progress calculation and encoder selection. */
data class MediaProbeSummary(
    val durationMs: Long = 0L,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val audioCodec: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val videoBitrateBps: Long = 0L,
    /** ffprobe container/format name (for example `mpegts` or `mov,mp4,m4a,3gp,3g2,mj2`). */
    val container: String? = null,
    /** ffprobe `color_transfer` (for example `smpte2084` for HDR10 or `arib-std-b67` for HLG). */
    val colorTransfer: String? = null,
    /** ffprobe `color_primaries` (for example `bt2020`). */
    val colorPrimaries: String? = null,
    /** ffprobe `pix_fmt` (for example `yuv420p10le`). */
    val pixelFormat: String? = null,
    /** Bits per raw sample when reported, otherwise inferred from [pixelFormat]; 0 when unknown. */
    val bitDepth: Int = 0
) {
    /** True when the source uses an HDR transfer function and must not be flattened silently. */
    val isHdr: Boolean
        get() = colorTransfer.equals("smpte2084", ignoreCase = true) ||
            colorTransfer.equals("arib-std-b67", ignoreCase = true)

    /** True for 10/12-bit sources even when they are SDR (still worth tone-mapping deliberately). */
    val isHighBitDepth: Boolean
        get() = bitDepth > 8
}

/** Testable seam wrapping the native `FFmpegKit` / `FFprobeKit` JNI bindings. */
interface FfmpegCommandRunner {
    fun isNativeAvailable(): Boolean
    fun ensureSubtitleFontDir(context: Context)
    fun subtitleFontDir(context: Context): File? = null
    fun probeMedia(path: String): MediaProbeSummary
    suspend fun execute(
        arguments: Array<String>,
        durationMs: Long,
        onProgress: (Int) -> Unit
    ): FfmpegExecutionResult

    fun executeBlocking(arguments: Array<String>): FfmpegExecutionResult =
        kotlinx.coroutines.runBlocking { execute(arguments, 0L) {} }
}

@Singleton
class AndroidFfmpegCommandRunner @Inject constructor(
    @param:ApplicationContext private val context: Context
) : FfmpegCommandRunner {

    @Volatile
    private var fontsPrepared = false

    override fun isNativeAvailable(): Boolean = runCatching {
        FFmpegKitConfig.getVersion().isNotBlank()
    }.getOrDefault(false)

    override fun subtitleFontDir(context: Context): File? =
        File(context.cacheDir, "nova_ffmpeg_fonts").takeIf { it.isDirectory }

    override fun ensureSubtitleFontDir(context: Context) {
        if (fontsPrepared) return
        synchronized(this) {
            if (fontsPrepared) return
            val fontDir = File(context.cacheDir, "nova_ffmpeg_fonts").apply { mkdirs() }
            copyFontResource(context, R.font.google_sans_regular, File(fontDir, "GoogleSans-Regular.ttf"))
            copyFontResource(context, R.font.google_sans_bold, File(fontDir, "GoogleSans-Bold.ttf"))
            copyFontResource(context, R.font.inter_regular, File(fontDir, "Inter-Regular.ttf"))
            val dirs = buildList {
                add(fontDir.absolutePath)
                val sys = File("/system/fonts")
                if (sys.isDirectory) add(sys.absolutePath)
            }
            val mapping = mapOf(
                "sans-serif" to "Google Sans",
                "Arial" to "Google Sans",
                "Roboto" to "Google Sans",
                "Google Sans" to "Google Sans",
                "Inter" to "Inter"
            )
            runCatching { FFmpegKitConfig.setFontDirectoryList(context, dirs, mapping) }
            fontsPrepared = true
        }
    }

    override fun probeMedia(path: String): MediaProbeSummary {
        return runCatching {
            val info = FFprobeKit.getMediaInformation(path).mediaInformation ?: return@runCatching MediaProbeSummary()
            val durationMs = ((info.duration?.toDoubleOrNull() ?: 0.0) * 1000.0)
                .toLong().coerceAtLeast(0L)
            val streams = info.streams.orEmpty()
            val videoStream = streams.firstOrNull { it.type.equals("video", ignoreCase = true) }
            val audioStream = streams.firstOrNull { it.type.equals("audio", ignoreCase = true) }
            val pixelFormat = videoStream?.getStringProperty("pix_fmt")?.takeIf { it.isNotBlank() }
            val reportedBits = videoStream?.getNumberProperty("bits_per_raw_sample")?.toInt() ?: 0
            MediaProbeSummary(
                durationMs = durationMs,
                hasVideo = videoStream != null,
                hasAudio = audioStream != null,
                audioCodec = audioStream?.codec,
                width = (videoStream?.width ?: 0L).toInt().coerceAtLeast(0),
                height = (videoStream?.height ?: 0L).toInt().coerceAtLeast(0),
                videoBitrateBps = videoStream?.bitrate?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                container = info.format?.takeIf { it.isNotBlank() },
                colorTransfer = videoStream?.getStringProperty("color_transfer")?.takeIf { it.isNotBlank() },
                colorPrimaries = videoStream?.getStringProperty("color_primaries")?.takeIf { it.isNotBlank() },
                pixelFormat = pixelFormat,
                bitDepth = reportedBits.takeIf { it > 0 } ?: bitDepthFromPixelFormat(pixelFormat)
            )
        }.getOrDefault(MediaProbeSummary())
    }

    override fun executeBlocking(arguments: Array<String>): FfmpegExecutionResult {
        val completed = FFmpegKit.executeWithArguments(arguments)
        val rc = completed.returnCode
        val logs = runCatching {
            completed.allLogsAsString?.takeLast(1200).orEmpty()
        }.getOrDefault("")
        return FfmpegExecutionResult(
            success = ReturnCode.isSuccess(rc),
            canceled = ReturnCode.isCancel(rc),
            returnCode = rc?.value ?: -1,
            tailLogs = logs
        )
    }

    override suspend fun execute(
        arguments: Array<String>,
        durationMs: Long,
        onProgress: (Int) -> Unit
    ): FfmpegExecutionResult = suspendCancellableCoroutine { continuation ->
        var sessionIdRef = -1L
        val session = FFmpegKit.executeWithArgumentsAsync(
            arguments,
            { completed ->
                val rc = completed.returnCode
                val success = ReturnCode.isSuccess(rc)
                val canceled = ReturnCode.isCancel(rc)
                val logs = runCatching {
                    completed.allLogsAsString?.takeLast(1200).orEmpty()
                }.getOrDefault("")
                if (continuation.isActive) {
                    continuation.resume(
                        FfmpegExecutionResult(
                            success = success,
                            canceled = canceled,
                            returnCode = rc?.value ?: -1,
                            tailLogs = logs
                        )
                    )
                }
            },
            { _ -> },
            { stats ->
                if (durationMs > 0L && stats.time > 0) {
                    val pct = ((stats.time * 100.0) / durationMs).toInt().coerceIn(0, 99)
                    runCatching { onProgress(pct) }
                }
            }
        )
        sessionIdRef = session.sessionId
        continuation.invokeOnCancellation {
            if (sessionIdRef >= 0L) {
                runCatching { FFmpegKit.cancel(sessionIdRef) }
            }
        }
    }

    private fun bitDepthFromPixelFormat(pixelFormat: String?): Int {
        if (pixelFormat.isNullOrBlank()) return 0
        return Regex("""p(10|12|16)(?:le|be)?$""")
            .find(pixelFormat.lowercase())
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: 0
    }

    private fun copyFontResource(context: Context, resId: Int, target: File) {
        if (target.isFile && target.length() > 0L) return
        runCatching {
            context.resources.openRawResource(resId).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }
}
