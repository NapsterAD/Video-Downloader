package com.nova.downloader.feature.library

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Platform-only thumbnail & embedded cover-art decoder for Library / Home /
 * Player cards. No external image-loading dependency is added: local video
 * files extract a frame with [MediaMetadataRetriever] (falling back to
 * [ThumbnailUtils.createVideoThumbnail]), while audio files inspect
 * [MediaMetadataRetriever.getEmbeddedPicture] for embedded M4A/MP3 artwork and
 * return `null` cleanly when none is embedded so callers show their MusicNote
 * glyph. Results are bounded by path so flinging never re-decodes frames.
 */
private const val MAX_THUMB_DP = 160

/**
 * Byte-budgeted, not entry-counted: 40 decoded 160dp frames can pin ~30 MB.
 * 12 MB holds several screenfuls of a grid without competing with playback.
 */
private const val CACHE_BUDGET_BYTES = 12 * 1024 * 1024

private val thumbnailCache = object : LruCache<String, ImageBitmap>(CACHE_BUDGET_BYTES) {
    override fun sizeOf(key: String, value: ImageBitmap): Int =
        value.width * value.height * 4
}

/** Loads a local video frame or embedded audio cover art, or `null` when unavailable. */
suspend fun loadThumbnail(path: String, mimeType: String, context: Context? = null): ImageBitmap? {
    if (path.isBlank()) return null
    thumbnailCache.get(path)?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            decodeFrame(path, mimeType, context)?.let { frame ->
                val bitmap = scaleToCap(frame)
                val image = bitmap.asImageBitmap()
                thumbnailCache.put(path, image)
                image
            }
        }.getOrNull()
    }
}

/** Metadata first; the platform thumbnail provider is the safety net for video. */
private fun decodeFrame(path: String, mimeType: String, context: Context?): Bitmap? {
    val isContent = path.startsWith("content://")
    if (!isContent && !File(path).exists()) return null

    val isAudio = mimeType.startsWith("audio/", ignoreCase = true)
    val retriever = MediaMetadataRetriever()
    val frame = runCatching {
        if (isContent) {
            if (context == null) return@runCatching null
            retriever.setDataSource(context, Uri.parse(path))
        } else {
            retriever.setDataSource(path)
        }
        if (isAudio) {
            retriever.embeddedPicture?.let { art ->
                BitmapFactory.decodeByteArray(art, 0, art.size)
            }
        } else {
            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
    }.getOrNull()
    runCatching { retriever.release() }
    if (frame != null || isContent || isAudio) return frame

    return runCatching {
        @Suppress("DEPRECATION")
        ThumbnailUtils.createVideoThumbnail(path, MediaStore.Images.Thumbnails.MINI_KIND)
    }.getOrNull()
}

/** Keeps bitmaps small enough for a scrolling grid (~160dp on any density). */
private fun scaleToCap(bitmap: Bitmap): Bitmap {
    val maxPx = (MAX_THUMB_DP * Resources.getSystem().displayMetrics.density)
        .toInt().coerceAtLeast(1)
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0 || (width <= maxPx && height <= maxPx)) return bitmap
    val scale = maxPx.toFloat() / maxOf(width, height)
    val scaled = Bitmap.createScaledBitmap(
        bitmap,
        maxOf(1, (width * scale).toInt()),
        maxOf(1, (height * scale).toInt()),
        true
    )
    if (scaled !== bitmap) bitmap.recycle()
    return scaled
}
