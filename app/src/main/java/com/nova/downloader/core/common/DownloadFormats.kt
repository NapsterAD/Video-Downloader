package com.nova.downloader.core.common

import java.util.Locale

/**
 * Mime → download container. The queue writes `<name>.<container.lowercase()>`
 * for non-manifest transfers, so this mapping *is* the file extension —
 * an `audio/mp4` stream must become `.m4a`, never `.mp3`.
 */
object DownloadFormats {

    fun containerFor(mimeType: String): String = when (
        val mime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    ) {
        "audio/mpeg", "audio/mp3" -> "MP3"
        "audio/mp4", "audio/x-m4a", "audio/m4a" -> "M4A"
        "audio/aac", "audio/x-aac" -> "AAC"
        "audio/ogg", "application/ogg" -> "OGG"
        "audio/opus", "audio/x-opus+ogg" -> "OPUS"
        "audio/webm" -> "WEBM"
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "WAV"
        "audio/amr", "audio/amr-wb" -> "AMR"
        "audio/x-ms-wma" -> "WMA"
        "video/webm" -> "WEBM"
        "video/x-matroska" -> "MKV"
        "video/quicktime" -> "MOV"
        "video/x-m4v" -> "M4V"
        "video/x-flv" -> "FLV"
        "video/ogg" -> "OGV"
        "video/mpeg" -> "MPG"
        "video/3gpp" -> "3GP"
        "video/3gpp2" -> "3G2"
        "video/x-msvideo", "video/avi" -> "AVI"
        "video/x-ms-wmv" -> "WMV"
        "video/mp2t" -> "TS"
        "application/x-subrip", "text/srt" -> "SRT"
        "text/vtt" -> "VTT"
        "application/ttml+xml" -> "TTML"
        else -> when {
            mime.startsWith("audio/") -> "M4A"
            mime.startsWith("text/") -> "SRT"
            else -> "MP4"
        }
    }
}
