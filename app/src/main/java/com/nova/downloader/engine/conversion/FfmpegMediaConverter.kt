package com.nova.downloader.engine.conversion

import android.content.Context
import com.nova.downloader.core.model.OutputProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * FFmpegKit-backed conversion engine unlocking codecs & filtergraphs that Android
 * Media3 Transformer cannot perform alone:
 *  - True `.mp3` via `libmp3lame` (with custom bitrate & ID3v2 tags / attached cover art)
 *  - True `.opus` via `libopus` (with custom bitrate & Vorbis tags)
 *  - Custom-bitrate `.m4a` audio transcodes (`aac`)
 *  - Hard-burned `.srt`/`.vtt`/`.ass` captions via `libass` (`-vf subtitles=...`)
 *    rendered with bundled NOVA Google Sans fonts + hardware-preferred video
 *    encoding (`h264_mediacodec` / `hevc_mediacodec` -> automatic LGPL `mpeg4`
 *    software fallback when hardware encoders decline small/unusual resolutions).
 */
@Singleton
class FfmpegMediaConverter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val runner: FfmpegCommandRunner
) : MediaConverter {

    private val convertMutex = Mutex()

    override fun isSupported(profile: OutputProfile): Boolean {
        if (profile == OutputProfile.ORIGINAL) return true
        return runner.isNativeAvailable()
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
    ): ConversionOutput = convertMutex.withLock {
        withContext(Dispatchers.IO) {
            val source = input.canonicalFile
            val target = output.canonicalFile
            val root = allowedRoot.canonicalFile
            val effectiveProfile = if (profile == OutputProfile.ORIGINAL && options.subtitleFile != null) {
                OutputProfile.COMPATIBLE_MP4
            } else {
                profile
            }

            require(source.isFile && source.canRead()) { "Conversion source is not readable" }
            require(effectiveProfile != OutputProfile.ORIGINAL) {
                "Original output does not require conversion"
            }
            require(root.isDirectory && root.canWrite()) { "Conversion output folder is not writable" }
            require(target.parentFile?.canonicalPath == root.canonicalPath) {
                "Conversion destination escapes the selected folder"
            }
            require(source.path != target.path) { "Conversion source and destination must differ" }
            val ext = requireNotNull(effectiveProfile.outputExtension)
            require(target.extension.equals(ext, ignoreCase = true)) {
                "${effectiveProfile.name} output must use .$ext"
            }
            if (target.exists()) throw MediaConversionException("Conversion destination already exists")
            if (!isSupported(effectiveProfile)) {
                throw MediaConversionException("FFmpeg native engine unavailable for ${effectiveProfile.name}")
            }

            val stagedSubtitle = options.subtitleFile
                ?.takeIf { it.isFile && it.length() > 0L }
                ?.let { sub ->
                    val safeExt = sub.extension.lowercase(Locale.ROOT)
                        .takeIf { it in SUBTITLE_EXTENSIONS } ?: "srt"
                    val staged = File(root, ".nova_sub_${UUID.randomUUID()}.$safeExt")
                    sub.copyTo(staged, overwrite = true)
                    staged
                }

            val partial = File(root, ".${target.nameWithoutExtension}.${UUID.randomUUID()}.nova.part.$ext")
            try {
                val fontDir = if (stagedSubtitle != null) {
                    runner.ensureSubtitleFontDir(context)
                    runner.subtitleFontDir(context)
                } else null
                val probe = runner.probeMedia(source.absolutePath)
                runCatching { onProgress(0) }

                val plans = buildCommandPlans(
                    source = source,
                    partial = partial,
                    profile = effectiveProfile,
                    options = options,
                    stagedSubtitle = stagedSubtitle,
                    fontDir = fontDir,
                    probe = probe
                )

                var lastFailure: FfmpegExecutionResult? = null
                var succeeded = false
                for (args in plans) {
                    partial.delete()
                    val result = runner.execute(
                        arguments = args,
                        durationMs = probe.durationMs,
                        onProgress = onProgress
                    )
                    if (result.canceled) {
                        throw MediaConversionException("Conversion cancelled")
                    }
                    if (result.success && partial.isFile && partial.length() > 0L) {
                        succeeded = true
                        break
                    }
                    lastFailure = result
                }
                if (!succeeded) {
                    val detail = lastFailure?.tailLogs?.trim()?.takeLast(300).orEmpty()
                    throw MediaConversionException(
                        if (detail.isNotBlank()) "FFmpeg conversion failed: $detail"
                        else "FFmpeg conversion failed (code=${lastFailure?.returnCode ?: -1})"
                    )
                }

                publish(partial, target)
                onProgress(100)
                ConversionOutput(
                    file = target,
                    mimeType = requireNotNull(effectiveProfile.outputMimeType),
                    profile = effectiveProfile,
                    sizeBytes = target.length()
                )
            } catch (e: Exception) {
                partial.delete()
                throw e
            } finally {
                stagedSubtitle?.delete()
            }
        }
    }

    internal fun buildCommandPlans(
        source: File,
        partial: File,
        profile: OutputProfile,
        options: ConversionOptions,
        stagedSubtitle: File?,
        fontDir: File? = null,
        probe: MediaProbeSummary
    ): List<Array<String>> {
        val bitrateKbps = clampBitrateKbps(options.audioBitrateKbps, profile)
        return when (profile) {
            OutputProfile.AUDIO_MP3 -> listOf(
                buildMp3Args(source, partial, bitrateKbps, options, probe)
            )
            OutputProfile.AUDIO_OPUS -> listOf(
                buildOpusArgs(source, partial, bitrateKbps, options, probe)
            )
            OutputProfile.AUDIO_M4A -> listOf(
                buildM4aArgs(source, partial, bitrateKbps, options, probe)
            )
            OutputProfile.COMPATIBLE_MP4, OutputProfile.EFFICIENT_MP4 -> {
                val primaryCodec = if (profile == OutputProfile.EFFICIENT_MP4) {
                    "hevc_mediacodec"
                } else {
                    "h264_mediacodec"
                }
                buildList {
                    add(
                        buildVideoArgs(
                            source = source,
                            partial = partial,
                            profile = profile,
                            videoCodec = primaryCodec,
                            bitrateKbps = bitrateKbps,
                            audioBitrateExplicit = options.audioBitrateKbps != null,
                            stagedSubtitle = stagedSubtitle,
                            fontDir = fontDir,
                            probe = probe
                        )
                    )
                    // Fallback built-in LGPL MPEG-4 Part 2 encoder if device MediaCodec
                    // rejects exotic frame sizes or emulator SW limits.
                    add(
                        buildVideoArgs(
                            source = source,
                            partial = partial,
                            profile = profile,
                            videoCodec = "mpeg4",
                            bitrateKbps = bitrateKbps,
                            audioBitrateExplicit = options.audioBitrateKbps != null,
                            stagedSubtitle = stagedSubtitle,
                            fontDir = fontDir,
                            probe = probe
                        )
                    )
                }
            }
            OutputProfile.ORIGINAL -> emptyList()
        }
    }

    private fun buildMp3Args(
        source: File,
        partial: File,
        bitrateKbps: Int,
        options: ConversionOptions,
        probe: MediaProbeSummary
    ): Array<String> = buildList {
        add("-y")
        add("-i"); add(source.absolutePath)
        val cover = options.coverArtFile?.takeIf { it.isFile && it.length() > 0L }
        if (cover != null) {
            add("-i"); add(cover.absolutePath)
            add("-map"); add("0:a:0")
            add("-map"); add("1:v:0")
            add("-c:v"); add("copy")
            add("-disposition:v:0"); add("attached_pic")
            add("-metadata:s:v"); add("title=Album cover")
            add("-metadata:s:v"); add("comment=Cover (front)")
        } else {
            add("-vn")
        }
        if (canCopyAudio(probe, "mp3", options)) {
            add("-c:a"); add("copy")
        } else {
            add("-c:a"); add("libmp3lame")
            val vbrQuality = ConversionBitrates.mp3LameQualityArg(options.audioBitrateKbps)
            if (vbrQuality != null) {
                add("-q:a"); add(vbrQuality)
            } else {
                add("-b:a"); add("${bitrateKbps}k")
            }
            add("-compression_level"); add("0")
        }
        add("-id3v2_version"); add("3")
        appendCommonMetadata(options)
        add("-f"); add("mp3")
        add(partial.absolutePath)
    }.toTypedArray()

    private fun buildOpusArgs(
        source: File,
        partial: File,
        bitrateKbps: Int,
        options: ConversionOptions,
        probe: MediaProbeSummary
    ): Array<String> = buildList {
        add("-y")
        add("-i"); add(source.absolutePath)
        add("-vn")
        if (canCopyAudio(probe, "opus", options)) {
            add("-c:a"); add("copy")
        } else {
            add("-c:a"); add("libopus")
            add("-b:a"); add("${bitrateKbps}k")
            add("-compression_level"); add("10")
            add("-vbr"); add("on")
            add("-ar"); add("48000")
        }
        appendCommonMetadata(options)
        add("-f"); add("opus")
        add(partial.absolutePath)
    }.toTypedArray()

    private fun buildM4aArgs(
        source: File,
        partial: File,
        bitrateKbps: Int,
        options: ConversionOptions,
        probe: MediaProbeSummary
    ): Array<String> = buildList {
        add("-y")
        add("-i"); add(source.absolutePath)
        add("-vn")
        if (canCopyAudio(probe, "aac", options)) {
            // AAC in MPEG-TS/HLS carries ADTS framing; MP4 needs ASC. The
            // bitstream filter is required for the copy to remain playable.
            if (probe.container.orEmpty().contains("mpegts", ignoreCase = true)) {
                add("-bsf:a"); add("aac_adtstoasc")
            }
            add("-c:a"); add("copy")
        } else {
            add("-c:a"); add("aac")
            add("-b:a"); add("${bitrateKbps}k")
        }
        add("-movflags"); add("+faststart")
        appendCommonMetadata(options)
        add("-f"); add("mp4")
        add(partial.absolutePath)
    }.toTypedArray()

    /**
     * A default-bitrate audio extraction copies the source codec when the target
     * container accepts it. An explicit bitrate chip is an explicit re-encode
     * request, so it always takes the encoder path.
     */
    private fun canCopyAudio(
        probe: MediaProbeSummary,
        codec: String,
        options: ConversionOptions
    ): Boolean = options.audioBitrateKbps == null &&
        probe.hasAudio &&
        probe.audioCodec.equals(codec, ignoreCase = true)

    private fun buildVideoArgs(
        source: File,
        partial: File,
        @Suppress("UNUSED_PARAMETER") profile: OutputProfile,
        videoCodec: String,
        bitrateKbps: Int,
        audioBitrateExplicit: Boolean,
        stagedSubtitle: File?,
        fontDir: File?,
        probe: MediaProbeSummary
    ): Array<String> = buildList {
        add("-y")
        add("-i"); add(source.absolutePath)
        add("-map"); add("0:v:0")
        add("-map"); add("0:a?")

        val filters = buildList {
            if (probe.isHdr) {
                // HDR10/HLG -> SDR is deliberate. Without this, format=yuv420p
                // silently flattens highlights into a washed-out SDR file.
                add(TONE_MAP_HDR_TO_SDR)
            }
            if (stagedSubtitle != null) {
                add(buildSubtitleFilter(stagedSubtitle, fontDir))
            }
            add("scale=trunc(iw/2)*2:trunc(ih/2)*2")
            add("format=yuv420p")
        }
        add("-vf"); add(filters.joinToString(","))
        if (probe.isHdr) {
            add("-color_trc"); add("bt709")
            add("-colorspace"); add("bt709")
            add("-color_primaries"); add("bt709")
        }

        val targetVideoKbps = targetVideoBitrateKbps(probe.height, videoCodec)
        add("-c:v"); add(videoCodec)
        when (videoCodec) {
            "hevc_mediacodec" -> {
                add("-b:v"); add("${targetVideoKbps}k")
                add("-tag:v"); add("hvc1")
            }
            "h264_mediacodec" -> {
                add("-b:v"); add("${targetVideoKbps}k")
            }
            else -> {
                // Built-in LGPL MPEG-4 fallback encoder
                add("-q:v"); add("3")
            }
        }

        val canCopyAac = !audioBitrateExplicit &&
            probe.hasAudio &&
            probe.audioCodec.equals("aac", ignoreCase = true)
        if (canCopyAac) {
            if (probe.container.orEmpty().contains("mpegts", ignoreCase = true)) {
                add("-bsf:a"); add("aac_adtstoasc")
            }
            add("-c:a"); add("copy")
        } else {
            add("-c:a"); add("aac")
            add("-b:a"); add("${bitrateKbps}k")
        }
        add("-movflags"); add("+faststart")
        add("-f"); add("mp4")
        add(partial.absolutePath)
    }.toTypedArray()

    private fun MutableList<String>.appendCommonMetadata(options: ConversionOptions) {
        options.title.trim().takeIf { it.isNotEmpty() }?.let { title ->
            add("-metadata"); add("title=$title")
        }
        options.artist.trim().takeIf { it.isNotEmpty() }?.let { artist ->
            add("-metadata"); add("artist=$artist")
        }
        options.album.trim().takeIf { it.isNotEmpty() }?.let { album ->
            add("-metadata"); add("album=$album")
        }
        options.releaseYear.trim().takeIf { it.isNotEmpty() }?.let { year ->
            add("-metadata"); add("date=$year")
        }
        options.trackNumber?.takeIf { it > 0 }?.let { track ->
            add("-metadata"); add("track=$track")
        }
        add("-metadata"); add("encoder=NOVA")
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

    companion object {
        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

        /**
         * HDR10/HLG to SDR using zimg's zscale + a Hable tone-map. The
         * maintained ffmpeg-kit-full artifact ships libzimg; the chain is only
         * selected when ffprobe reports an HDR transfer function.
         */
        internal const val TONE_MAP_HDR_TO_SDR =
            "zscale=t=linear:npl=100,format=gbrpf32le,zscale=p=bt709," +
                "tonemap=tonemap=hable:desat=0,zscale=t=bt709:m=bt709:r=tv,format=yuv420p"

        fun clampBitrateKbps(requested: Int?, profile: OutputProfile): Int =
            ConversionBitrates.audioKbps(requested, profile)

        fun targetVideoBitrateKbps(height: Int, videoCodec: String): Int =
            ConversionBitrates.videoKbps(height, hevc = videoCodec == "hevc_mediacodec")

        /**
         * Escapes a filesystem path for FFmpeg `libavfilter` `subtitles=filename=...`.
         */
        fun buildSubtitleFilter(subtitleFile: File, fontDir: File? = null): String {
            val escaped = escapeFilterPath(subtitleFile.absolutePath)
            val fontsArg = fontDir?.takeIf { it.isDirectory }
                ?.let { ":fontsdir='${escapeFilterPath(it.absolutePath)}'" }
                .orEmpty()
            val ext = subtitleFile.extension.lowercase(Locale.ROOT)
            return if (ext == "ass" || ext == "ssa") {
                "subtitles='$escaped'$fontsArg"
            } else {
                "subtitles='$escaped'$fontsArg:force_style='FontName=Google Sans,FontSize=20,PrimaryColour=&H00FFFFFF&,OutlineColour=&H00000000&,Outline=1,Shadow=1'"
            }
        }

        private fun escapeFilterPath(path: String): String = path
            .replace("\\", "/")
            .replace(":", "\\:")
            .replace("'", "\\'")
            .replace(",", "\\,")
            .replace("[", "\\[")
            .replace("]", "\\]")
    }
}
