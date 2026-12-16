package com.nova.downloader.core.common

import androidx.annotation.StringRes
import com.nova.downloader.R
import java.net.URI
import java.util.Locale

enum class RecognizedSource(@StringRes val labelRes: Int) {
    SPOTIFY(R.string.home_source_spotify),
    JIOSAAVN(R.string.home_source_jiosaavn),
    YOUTUBE_MUSIC(R.string.home_source_youtube_music),
    YOUTUBE(R.string.home_source_youtube),
    DIRECT_STREAM(R.string.home_source_stream)
}

/**
 * Classifies a pasted or copied URL into a concise platform label so the Home
 * surface can confirm host detection without noisy badge clutter.
 */
object SourceHostRecognition {

    fun recognize(rawUrl: String): RecognizedSource? {
        val candidate = UrlValidator.resolve(rawUrl) ?: return null
        val host = runCatching { URI(candidate).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        val lowerUrl = candidate.lowercase(Locale.ROOT)
        return when {
            host == "open.spotify.com" || host.endsWith(".spotify.com") || host == "spotify.link" ->
                RecognizedSource.SPOTIFY
            host == "jiosaavn.com" || host.endsWith(".jiosaavn.com") ||
                host == "saavn.com" || host.endsWith(".saavn.com") ->
                RecognizedSource.JIOSAAVN
            host == "music.youtube.com" ->
                RecognizedSource.YOUTUBE_MUSIC
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ->
                RecognizedSource.YOUTUBE
            lowerUrl.contains(".m3u8") || lowerUrl.contains(".mpd") ->
                RecognizedSource.DIRECT_STREAM
            else -> null
        }
    }
}
