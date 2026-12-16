package com.nova.downloader.engine.conversion

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.nova.downloader.core.model.OutputProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Media3/MediaCodec conversion engine. Transformer itself does codec work off
 * the main thread but requires all control calls on one application looper, so
 * this wrapper enters Main only for lifecycle calls and remains cancellable.
 *
 * The export always targets a private sibling `.conversion.part` and is moved
 * into place only after Transformer reports success. A failed/cancelled export
 * therefore cannot damage the source or leave a file that Library treats as
 * complete.
 */
@Singleton
@OptIn(markerClass = [UnstableApi::class])
class Media3MediaConverter @Inject constructor(
    @param:ApplicationContext private val context: Context
) : MediaConverter {

    private val exportMutex = Mutex()

    override fun isSupported(profile: OutputProfile): Boolean {
        if (profile == OutputProfile.ORIGINAL) return true
        if (profile == OutputProfile.AUDIO_MP3 || profile == OutputProfile.AUDIO_OPUS) return false
        val encoders = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .asSequence()
                .filter { it.isEncoder }
                .flatMap { it.supportedTypes.asSequence() }
                .map { it.lowercase(Locale.ROOT) }
                .toSet()
        }.getOrDefault(emptySet())
        return AUDIO_AAC in encoders &&
            (videoMimeType(profile) == null || videoMimeType(profile) in encoders)
    }

    override suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        onProgress: (Int) -> Unit
    ): ConversionOutput = convert(input, output, allowedRoot, profile, ConversionOptions(), onProgress)

    override suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        options: ConversionOptions,
        onProgress: (Int) -> Unit
    ): ConversionOutput = exportMutex.withLock {
        val source = input.canonicalFile
        val target = output.canonicalFile
        val root = allowedRoot.canonicalFile
        require(source.isFile && source.canRead()) { "Conversion source is not readable" }
        require(profile != OutputProfile.ORIGINAL) { "Original output does not require conversion" }
        require(root.isDirectory && root.canWrite()) { "Conversion output folder is not writable" }
        require(target.parentFile?.canonicalPath == root.canonicalPath) {
            "Conversion destination escapes the selected folder"
        }
        require(source.path != target.path) { "Conversion source and destination must differ" }
        require(target.extension.equals(profile.outputExtension, ignoreCase = true)) {
            "${profile.name} output must use .${profile.outputExtension}"
        }
        if (target.exists()) throw MediaConversionException("Conversion destination already exists")
        if (!isSupported(profile)) {
            throw MediaConversionException("This device has no encoder for ${profile.name}")
        }
        if (profileHasVideo(profile) && isHdrSource(source)) {
            throw HdrToneMapRequiredException(
                "HDR source needs an explicit tone-map before SDR conversion"
            )
        }

        val partial = File(root, ".${target.name}.conversion.part")
        if (partial.exists() && !partial.delete()) {
            throw MediaConversionException("Cannot clear previous conversion temporary file")
        }

        try {
            export(source, partial, profile, options, onProgress)
            if (!partial.isFile || partial.length() <= 0L) {
                throw MediaConversionException("Converter produced an empty file")
            }
            publish(partial, target)
            onProgress(100)
            ConversionOutput(target, requireNotNull(profile.outputMimeType), profile, target.length())
        } catch (e: Exception) {
            partial.delete()
            throw e
        }
    }

    private suspend fun export(
        input: File,
        partial: File,
        profile: OutputProfile,
        options: ConversionOptions,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val mainHandler = Handler(Looper.getMainLooper())
            lateinit var transformer: Transformer
            val progress = ProgressHolder()
            val progressPoll = object : Runnable {
                override fun run() {
                    if (!continuation.isActive) return
                    if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        runCatching { onProgress(progress.progress.coerceIn(0, 99)) }
                    }
                    mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS)
                }
            }
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) {
                    mainHandler.removeCallbacks(progressPoll)
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(
                    composition: Composition,
                    result: ExportResult,
                    exception: ExportException
                ) {
                    mainHandler.removeCallbacks(progressPoll)
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            MediaConversionException(
                                exception.message ?: "Media conversion failed",
                                exception
                            )
                        )
                    }
                }
            }
            val builder = Transformer.Builder(context)
                .setAudioMimeType(AUDIO_AAC)
                .setEncoderFactory(encoderFactory(profile, options, input))
                .addListener(listener)
            videoMimeType(profile)?.let(builder::setVideoMimeType)
            transformer = builder.build()

            continuation.invokeOnCancellation {
                mainHandler.removeCallbacks(progressPoll)
                mainHandler.post {
                    transformer.cancel()
                    partial.delete()
                }
            }

            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
                .setRemoveVideo(profile == OutputProfile.AUDIO_M4A)
                .build()
            runCatching { onProgress(0) }
            transformer.start(item, partial.absolutePath)
            mainHandler.postDelayed(progressPoll, PROGRESS_INTERVAL_MS)
        }
    }

    /**
     * Requests the same resolution-scaled bitrate the FFmpeg path uses. Media3
     * documents that a requested value may be ignored when the encoder cannot
     * honour it; the request is still better than the platform default.
     */
    private fun encoderFactory(
        profile: OutputProfile,
        options: ConversionOptions,
        input: File
    ): DefaultEncoderFactory {
        val audioKbps = ConversionBitrates.audioKbps(options.audioBitrateKbps, profile)
        val builder = DefaultEncoderFactory.Builder(context)
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(audioKbps * 1000)
                    .build()
            )
        if (profileHasVideo(profile)) {
            val videoKbps = ConversionBitrates.videoKbps(
                height = videoHeight(input),
                hevc = profile == OutputProfile.EFFICIENT_MP4
            )
            builder.setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(videoKbps * 1000)
                    .build()
            )
        }
        return builder.build()
    }

    private fun videoHeight(input: File): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(input.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
                ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun isHdrSource(input: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(input.absolutePath)
            (0 until extractor.trackCount).any { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/", ignoreCase = true)) {
                    false
                } else if (!format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                    false
                } else {
                    isHdrColorTransfer(format.getInteger(MediaFormat.KEY_COLOR_TRANSFER))
                }
            }
        } catch (_: Exception) {
            // Unsupported container or a malformed track: let Media3 attempt the
            // export instead of failing before the encoder sees the file.
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun publish(partial: File, target: File) {
        try {
            Files.move(partial.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: IOException) {
            try {
                Files.move(partial.toPath(), target.toPath())
            } catch (e: IOException) {
                throw MediaConversionException("Cannot publish converted file", e)
            }
        }
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 500L
        const val AUDIO_AAC = "audio/mp4a-latm"

        fun profileHasVideo(profile: OutputProfile): Boolean = videoMimeType(profile) != null

        fun videoMimeType(profile: OutputProfile): String? = when (profile) {
            OutputProfile.COMPATIBLE_MP4 -> "video/avc"
            OutputProfile.EFFICIENT_MP4 -> "video/hevc"
            OutputProfile.AUDIO_M4A,
            OutputProfile.AUDIO_MP3,
            OutputProfile.AUDIO_OPUS,
            OutputProfile.ORIGINAL -> null
        }
    }
}

/** HDR10 (PQ) and HLG are the two transfer functions Android reports for HDR tracks. */
internal fun isHdrColorTransfer(transfer: Int): Boolean =
    transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
