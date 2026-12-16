package com.nova.downloader.engine.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Log
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.media.CoverArt
import com.nova.downloader.core.media.IsoBmffMetadataTagger
import com.nova.downloader.core.media.IsoBmffTagUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Post-download / post-conversion / rename seam that writes container metadata
 * (`©nam`, `©ART`, `©too`) and scaled JPEG/PNG artwork (`covr`) into local
 * ISO-BMFF files (`.mp4`, `.m4v`, `.m4a`).
 */
interface ContainerMetadataTagger {
    /**
     * Tags [target] cleanly when it is a local MP4/M4A container.
     *
     * Artwork resolution order:
     * 1. Download + scale [thumbUrl] (via SSRF-checked [OkHttpClient])
     * 2. If [thumbUrl] is unavailable and [fallbackVideoForArtwork] is present,
     *    grab a representative video frame with [MediaMetadataRetriever]
     *
     * Never throws; container tagging failure must never fail a transfer.
     */
    suspend fun tagMediaFile(
        target: File,
        title: String,
        artist: String = "",
        thumbUrl: String? = null,
        mimeType: String? = null,
        fallbackVideoForArtwork: File? = null,
        album: String = "",
        releaseYear: String = "",
        trackNumber: Int? = null
    ): Boolean

    /** Updates `©nam` inside an existing public MP4/M4A file on disk while keeping `©ART` & `covr`. */
    suspend fun updateTitle(target: File, title: String, mimeType: String? = null): Boolean

    /**
     * Resolves and scales cover artwork to a JPEG temp file inside [tempDir]
     * (used by FFmpeg when embedding ID3v2 APIC cover frames into MP3s).
     */
    suspend fun resolveArtworkTempFile(
        thumbUrl: String?,
        fallbackVideoForArtwork: File?,
        tempDir: File
    ): File? = null

    companion object {
        val Noop = object : ContainerMetadataTagger {
            override suspend fun tagMediaFile(
                target: File,
                title: String,
                artist: String,
                thumbUrl: String?,
                mimeType: String?,
                fallbackVideoForArtwork: File?,
                album: String,
                releaseYear: String,
                trackNumber: Int?
            ): Boolean = false

            override suspend fun updateTitle(
                target: File,
                title: String,
                mimeType: String?
            ): Boolean = false
        }
    }
}

@Singleton
class Mp4MetadataTaggingService @Inject constructor(
    private val http: OkHttpClient
) : ContainerMetadataTagger {

    override suspend fun tagMediaFile(
        target: File,
        title: String,
        artist: String,
        thumbUrl: String?,
        mimeType: String?,
        fallbackVideoForArtwork: File?,
        album: String,
        releaseYear: String,
        trackNumber: Int?
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isEligibleTarget(target, mimeType)) return@withContext false

        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        val cleanYear = releaseYear.trim()
        val artwork = resolveCoverArt(thumbUrl, fallbackVideoForArtwork)

        runCatching {
            IsoBmffMetadataTagger.writeTags(
                file = target,
                update = IsoBmffTagUpdate(
                    title = cleanTitle.takeIf { it.isNotEmpty() },
                    artist = cleanArtist.takeIf { it.isNotEmpty() },
                    tool = TOOL_NAME,
                    coverArt = artwork,
                    album = cleanAlbum.takeIf { it.isNotEmpty() },
                    releaseYear = cleanYear.takeIf { it.isNotEmpty() },
                    trackNumber = trackNumber?.takeIf { it > 0 }
                )
            )
        }.getOrElse { error ->
            Log.w(TAG, "Container tag write skipped for ${target.name}: ${error.message}")
            false
        }
    }

    override suspend fun updateTitle(
        target: File,
        title: String,
        mimeType: String?
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isEligibleTarget(target, mimeType)) return@withContext false
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return@withContext false
        runCatching {
            IsoBmffMetadataTagger.writeTags(
                file = target,
                update = IsoBmffTagUpdate(title = cleanTitle)
            )
        }.getOrDefault(false)
    }

    override suspend fun resolveArtworkTempFile(
        thumbUrl: String?,
        fallbackVideoForArtwork: File?,
        tempDir: File
    ): File? = withContext(Dispatchers.IO) {
        val art = resolveCoverArt(thumbUrl, fallbackVideoForArtwork) ?: return@withContext null
        val ext = if (art.format == CoverArt.Format.PNG) "png" else "jpg"
        val out = File(tempDir, ".nova-art-${System.nanoTime()}.$ext")
        runCatching {
            out.writeBytes(art.bytes)
            out.takeIf { it.isFile && it.length() > 0L }
        }.getOrElse {
            out.delete()
            null
        }
    }

    private fun isEligibleTarget(file: File, mimeType: String?): Boolean {
        if (!file.isFile || file.length() < 16L) return false
        val ext = file.extension.lowercase()
        val mime = mimeType?.lowercase().orEmpty()
        val eligibleType = ext in ISO_BMFF_EXTENSIONS ||
            mime in ISO_BMFF_MIME_TYPES ||
            IsoBmffMetadataTagger.isIsoBmff(file)
        return eligibleType && IsoBmffMetadataTagger.isIsoBmff(file)
    }

    private suspend fun resolveCoverArt(
        thumbUrl: String?,
        fallbackVideo: File?
    ): CoverArt? {
        val fetched = thumbUrl?.takeIf { UrlValidator.isSafe(it) }?.let { safeUrl ->
            withTimeoutOrNull(ARTWORK_TIMEOUT_MS) { fetchAndNormalizeArtwork(safeUrl) }
        }
        if (fetched != null) return fetched

        val videoFile = fallbackVideo?.takeIf { it.isFile && it.length() > 0L } ?: return null
        return extractFrameCoverArt(videoFile)
    }

    private fun fetchAndNormalizeArtwork(url: String): CoverArt? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "image/jpeg,image/png,image/webp,image/*;q=0.8")
            .build()
        val raw = runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val declaredLen = body.contentLength()
                if (declaredLen > MAX_ARTWORK_DOWNLOAD_BYTES) return@use null
                readBounded(body.byteStream(), MAX_ARTWORK_DOWNLOAD_BYTES)
            }
        }.getOrNull() ?: return null

        return normalizeImageBytes(raw)
    }

    private fun extractFrameCoverArt(videoFile: File): CoverArt? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val targetUs = when {
                durationMs >= 4_000L -> 2_000_000L
                durationMs > 0L -> (durationMs * 1_000L) / 3L
                else -> 0L
            }
            val bitmap = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            try {
                encodeBitmapAsJpegCover(bitmap)
            } finally {
                bitmap.recycle()
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    companion object {
        private const val TAG = "Mp4TaggingService"
        const val TOOL_NAME = "NOVA"
        private const val MAX_DIMENSION_PX = 800
        private const val JPEG_QUALITY = 88
        private const val MAX_ARTWORK_DOWNLOAD_BYTES = 4 * 1024 * 1024
        private const val ARTWORK_TIMEOUT_MS = 8_000L

        private val ISO_BMFF_EXTENSIONS = setOf("mp4", "m4v", "m4a", "mov")
        private val ISO_BMFF_MIME_TYPES = setOf(
            "video/mp4",
            "audio/mp4",
            "audio/x-m4a",
            "audio/m4a",
            "audio/mp4a-latm"
        )

        internal fun normalizeImageBytes(raw: ByteArray): CoverArt? {
            if (raw.isEmpty()) return null
            val decoded = decodeScaledBitmap(raw)
            if (decoded != null) {
                return try {
                    encodeBitmapAsJpegCover(decoded)
                } finally {
                    decoded.recycle()
                }
            }
            // Fallback for headless unit tests where BitmapFactory returns null:
            // preserve authentic JPEG/PNG payloads within size limits directly.
            return when {
                looksLikeJpeg(raw) -> CoverArt(raw, CoverArt.Format.JPEG)
                looksLikePng(raw) -> CoverArt(raw, CoverArt.Format.PNG)
                else -> null
            }
        }

        private fun decodeScaledBitmap(raw: ByteArray): Bitmap? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (w / 2 >= MAX_DIMENSION_PX && h / 2 >= MAX_DIMENSION_PX) {
                sampleSize *= 2
                w /= 2
                h /= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return null
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest <= MAX_DIMENSION_PX) return bitmap

            val scale = MAX_DIMENSION_PX.toFloat() / longest.toFloat()
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled !== bitmap) bitmap.recycle()
            scaled
        }.getOrNull()

        private fun encodeBitmapAsJpegCover(bitmap: Bitmap): CoverArt? {
            val out = ByteArrayOutputStream(24 * 1024)
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            if (!ok) return null
            val bytes = out.toByteArray()
            return if (bytes.isNotEmpty()) CoverArt(bytes, CoverArt.Format.JPEG) else null
        }

        private fun readBounded(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream(minOf(maxBytes, 32 * 1024))
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }

        private fun looksLikeJpeg(bytes: ByteArray): Boolean =
            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()

        private fun looksLikePng(bytes: ByteArray): Boolean =
            bytes.size >= 8 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte()
    }
}
