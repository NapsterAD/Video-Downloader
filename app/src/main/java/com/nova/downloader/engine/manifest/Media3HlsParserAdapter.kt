@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.nova.downloader.engine.manifest

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist as Media3HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import com.nova.downloader.engine.hls.HlsKey
import com.nova.downloader.engine.hls.HlsPlaylist
import com.nova.downloader.engine.hls.HlsPlaylistParser as NovaHlsPlaylistParser
import com.nova.downloader.engine.hls.HlsSegment
import com.nova.downloader.engine.hls.HlsVariant
import java.io.ByteArrayInputStream

/**
 * Media3-backed HLS parser adapter. Maps Media3 playlist models to NOVA's
 * internal [HlsPlaylist] so download/preflight code stays unchanged.
 *
 * This is a parser/model adapter only - NOVA's download engine remains authoritative.
 */
object Media3HlsParserAdapter {

    fun parse(content: String, baseUrl: String): com.nova.downloader.engine.hls.HlsPlaylist {
        val parser = HlsPlaylistParser()
        val playlist = ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)).use { input ->
            parser.parse(Uri.parse(baseUrl), input)
        }
        return mapPlaylist(playlist, baseUrl)
    }

    private fun mapPlaylist(
        playlist: Media3HlsPlaylist,
        baseUrl: String
    ): HlsPlaylist {
        return when (playlist) {
            is HlsMultivariantPlaylist -> mapMultivariant(playlist, baseUrl)
            is HlsMediaPlaylist -> mapMedia(playlist, baseUrl)
            else -> HlsPlaylist(
                variants = emptyList(),
                segments = emptyList(),
                initSegmentUrl = null,
                averageBandwidth = 0L
            )
        }
    }

    private fun mapMultivariant(playlist: HlsMultivariantPlaylist, baseUrl: String): HlsPlaylist {
        val variants = playlist.variants.map { v ->
            HlsVariant(
                url = NovaHlsPlaylistParser.resolve(baseUrl, v.url.toString()),
                bandwidth = v.format.bitrate.toLong().coerceAtLeast(0L),
                width = v.format.width.takeIf { it > 0 } ?: 0,
                height = v.format.height.takeIf { it > 0 } ?: 0,
                codecs = v.format.codecs
            )
        }
        return HlsPlaylist(
            variants = variants,
            segments = emptyList(),
            initSegmentUrl = null,
            averageBandwidth = variants.maxOfOrNull { it.bandwidth } ?: 0L
        )
    }

    private fun mapMedia(playlist: HlsMediaPlaylist, baseUrl: String): HlsPlaylist {
        val segments = mutableListOf<HlsSegment>()
        var initUrl: String? = null
        var initStart: Long? = null
        var initEnd: Long? = null

        playlist.segments.forEach { seg ->
            val rangeStart = if (seg.byteRangeLength > 0) seg.byteRangeOffset else null
            val rangeEnd = if (seg.byteRangeLength > 0) seg.byteRangeOffset + seg.byteRangeLength - 1 else null

            if (initUrl == null) {
                seg.initializationSegment?.let { init ->
                    initUrl = NovaHlsPlaylistParser.resolve(baseUrl, init.url)
                    if (init.byteRangeLength > 0) {
                        initStart = init.byteRangeOffset
                        initEnd = init.byteRangeOffset + init.byteRangeLength - 1
                    }
                }
            }

            segments += HlsSegment(
                url = NovaHlsPlaylistParser.resolve(baseUrl, seg.url),
                durationSeconds = seg.durationUs / 1_000_000.0,
                key = if (seg.fullSegmentEncryptionKeyUri != null) HlsKey(
                    method = "AES-128",
                    url = NovaHlsPlaylistParser.resolve(baseUrl, seg.fullSegmentEncryptionKeyUri.toString()),
                    ivHex = seg.encryptionIV
                ) else null,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd
            )
        }

        return HlsPlaylist(
            variants = emptyList(),
            segments = segments,
            initSegmentUrl = initUrl,
            averageBandwidth = 0L,
            mediaSequence = playlist.mediaSequence,
            initSegmentRangeStart = initStart,
            initSegmentRangeEnd = initEnd
        )
    }
}
