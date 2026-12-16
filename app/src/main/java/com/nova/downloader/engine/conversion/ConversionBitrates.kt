package com.nova.downloader.engine.conversion

import com.nova.downloader.core.model.OutputProfile

/**
 * Single source of truth for encoder targets shared by the FFmpeg and Media3
 * engines. Keeping both on the same table prevents a hardware export from
 * silently using a much lower bitrate than the software path.
 */
internal object ConversionBitrates {

    /** LAME MP3 VBR quality sentinels stored in [DownloadTask.audioBitrateKbps]. */
    const val VBR_V0 = -1
    const val VBR_V2 = -2

    fun isVbrPreset(requested: Int?): Boolean = requested == VBR_V0 || requested == VBR_V2

    /** Maps VBR sentinels to ffmpeg `-q:a` values, or null for CBR/Auto. */
    fun mp3LameQualityArg(requested: Int?): String? = when (requested) {
        VBR_V0 -> "0"
        VBR_V2 -> "2"
        else -> null
    }

    /** Human-readable bitrate/preset label for persisted quality chips. */
    fun formatQualityLabel(requested: Int?): String? = when (requested) {
        null -> null
        VBR_V0 -> "VBR V0 (~245 kbps)"
        VBR_V2 -> "VBR V2 (~190 kbps)"
        else -> "${requested.coerceIn(64, 320)} kbps"
    }

    /** Preserves VBR sentinels for MP3 tasks while clamping CBR bitrates to 64..320 kbps. */
    fun normalizeRequested(requested: Int?): Int? = when (requested) {
        null -> null
        VBR_V0, VBR_V2 -> requested
        else -> requested.coerceIn(64, 320)
    }

    /** Audio target in kbps; [requested] wins when the user picked a chip. */
    fun audioKbps(requested: Int?, profile: OutputProfile): Int {
        val defaultKbps = when (profile) {
            OutputProfile.AUDIO_MP3,
            OutputProfile.AUDIO_M4A -> 256
            OutputProfile.AUDIO_OPUS -> 160
            else -> 192
        }
        val effective = requested?.takeIf { it > 0 } ?: defaultKbps
        return effective.coerceIn(64, 320)
    }

    /** Resolution-scaled video target in kbps. */
    fun videoKbps(height: Int, hevc: Boolean): Int = when {
        height >= 2160 -> if (hevc) 12_000 else 18_000
        height >= 1440 -> if (hevc) 8_000 else 12_000
        height >= 1080 -> if (hevc) 4_000 else 6_000
        else -> if (hevc) 2_500 else 4_000
    }
}
