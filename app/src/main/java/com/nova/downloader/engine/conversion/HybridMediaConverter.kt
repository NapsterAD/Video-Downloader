package com.nova.downloader.engine.conversion

import com.nova.downloader.core.model.OutputProfile
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite [MediaConverter] routing fast platform hardware conversions to
 * [Media3MediaConverter] and delegating audio-only extraction, advanced codecs
 * (`AUDIO_MP3`, `AUDIO_OPUS`), custom audio bitrates, burned subtitle
 * filtergraphs and HDR tone-mapping to [FfmpegMediaConverter].
 *
 * Audio-only extraction goes through FFmpeg even for default-bitrate M4A so a
 * matching source codec can be copied instead of re-encoded. Media3 remains the
 * fallback when FFmpeg is unavailable on the device.
 */
@Singleton
class HybridMediaConverter internal constructor(
    private val media3: MediaConverter,
    private val ffmpeg: MediaConverter
) : MediaConverter {

    @Inject
    constructor(
        media3: Media3MediaConverter,
        ffmpeg: FfmpegMediaConverter
    ) : this(media3 as MediaConverter, ffmpeg as MediaConverter)

    override fun isSupported(profile: OutputProfile): Boolean =
        media3.isSupported(profile) || ffmpeg.isSupported(profile)

    override suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        options: ConversionOptions,
        onProgress: (Int) -> Unit
    ): ConversionOutput {
        val audioOnlyToFfmpeg = profile.isAudioOnly && ffmpeg.isSupported(profile)
        val useFfmpeg = audioOnlyToFfmpeg || options.requiresFfmpeg
        return if (useFfmpeg) {
            ffmpeg.convert(input, output, allowedRoot, profile, options, onProgress)
        } else {
            try {
                media3.convert(input, output, allowedRoot, profile, options, onProgress)
            } catch (e: HdrToneMapRequiredException) {
                if (!ffmpeg.isSupported(profile)) throw e
                ffmpeg.convert(input, output, allowedRoot, profile, options, onProgress)
            }
        }
    }

    override suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        onProgress: (Int) -> Unit
    ): ConversionOutput = convert(input, output, allowedRoot, profile, ConversionOptions(), onProgress)
}
