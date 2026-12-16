package com.nova.downloader.engine.conversion

import com.nova.downloader.core.model.OutputProfile
import java.io.File

data class ConversionOptions(
    /** Custom audio bitrate in kbps (64..320) or VBR preset sentinel (-1 = V0, -2 = V2). */
    val audioBitrateKbps: Int? = null,
    /** Local readable `.srt`/`.vtt`/`.ass` subtitle file to hard-burn into video frames. */
    val subtitleFile: File? = null,
    /** Metadata fields embedded into FFmpeg-encoded MP3/Opus outputs when available. */
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val releaseYear: String = "",
    val trackNumber: Int? = null,
    /** Optional pre-fetched JPEG/PNG cover image embedded into MP3 ID3v2 APIC frames. */
    val coverArtFile: File? = null
) {
    val requiresFfmpeg: Boolean
        get() = audioBitrateKbps != null || (subtitleFile != null && subtitleFile.isFile)
}

data class ConversionOutput(
    val file: File,
    val mimeType: String,
    val profile: OutputProfile,
    val sizeBytes: Long
)

/** True codec conversion. Implementations must preserve the input on every failure. */
interface MediaConverter {
    /** Whether this device exposes encoders needed by [profile]. */
    fun isSupported(profile: OutputProfile): Boolean

    /**
     * Option-aware overload supporting custom audio bitrates and hard-burned
     * subtitle tracks. Implementations that only support default profile
     * conversions delegate cleanly to [convert].
     */
    suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        options: ConversionOptions,
        onProgress: (Int) -> Unit = {}
    ): ConversionOutput = convert(input, output, allowedRoot, profile, onProgress)

    /**
     * Converts [input] into [output] without overwriting an existing file.
     * [allowedRoot] is the only directory the converter may publish into.
     * Progress is a best-effort integer percentage in 0..100.
     */
    suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        onProgress: (Int) -> Unit = {}
    ): ConversionOutput
}

open class MediaConversionException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Raised by the Media3 path when the source is HDR and the requested profile
 * would silently flatten it to 8-bit SDR. The hybrid converter catches this and
 * retries through FFmpeg, which applies an explicit tone-map.
 */
class HdrToneMapRequiredException(message: String) : MediaConversionException(message)

object NoopMediaConverter : MediaConverter {
    override fun isSupported(profile: OutputProfile): Boolean = false
    override suspend fun convert(
        input: File,
        output: File,
        allowedRoot: File,
        profile: OutputProfile,
        onProgress: (Int) -> Unit
    ): ConversionOutput = throw MediaConversionException("Converter unavailable")
}
