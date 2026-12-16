package com.nova.downloader.core.vault.crypto

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.annotation.RequiresApi
import com.google.crypto.tink.StreamingAead
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.StandardOpenOption

/**
 * Decodes images and video thumbnails strictly in RAM from Tink encrypted
 * `.nova` streams. Never writes plaintext to disk and never queries `MediaStore`
 * thumbnail APIs (so vaulted photos/videos leave zero public thumbnail trace).
 */
object VaultThumbnailDecoder {

    private const val MAX_IMAGE_THUMB_SOURCE_BYTES: Int = 48 * 1024 * 1024

    fun decodeThumbnail(
        ciphertext: File,
        streamingAead: StreamingAead,
        aad: ByteArray,
        plaintextSize: Long,
        mimeType: String,
        maxDimensionPx: Int = 192
    ): Bitmap? {
        if (!ciphertext.isFile || plaintextSize <= 0L) return null
        return when {
            mimeType.startsWith("image/", ignoreCase = true) -> {
                if (plaintextSize > MAX_IMAGE_THUMB_SOURCE_BYTES.toLong()) return null
                val out = ByteArrayOutputStream(plaintextSize.toInt().coerceIn(1024, MAX_IMAGE_THUMB_SOURCE_BYTES))
                val decrypted = runCatching {
                    VaultFileCipher.decryptToStream(
                        streamingAead = streamingAead,
                        source = ciphertext,
                        output = out,
                        aad = aad
                    )
                }.getOrNull() ?: return null
                if (decrypted <= 0L) return null
                val bytes = out.toByteArray()
                try {
                    decodeSampledImageBitmap(bytes, maxDimensionPx)
                } finally {
                    bytes.fill(0)
                }
            }

            mimeType.startsWith("video/", ignoreCase = true) -> {
                decodeVideoThumbnail(ciphertext, streamingAead, aad, plaintextSize, maxDimensionPx)
            }

            else -> null
        }
    }

    /**
     * Decodes full preview / thumbnail image bytes directly from RAM, honoring
     * EXIF orientation as well as HEIC and DNG/RAW formats on API 28+.
     */
    fun decodeSampledImageBitmap(bytes: ByteArray, maxDimensionPx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                return decodeWithImageDecoder(bytes, maxDimensionPx)
            }
        }
        return runCatching {
            decodeWithBitmapFactory(bytes, maxDimensionPx)
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(bytes: ByteArray, maxDimensionPx: Int): Bitmap {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val longest = maxOf(width, height)
            if (longest > maxDimensionPx && maxDimensionPx > 0) {
                var sample = 1
                while (longest / (sample * 2) >= maxDimensionPx) {
                    sample *= 2
                }
                decoder.setTargetSampleSize(sample)
            }
        }
    }

    private fun decodeWithBitmapFactory(bytes: ByteArray, maxDimensionPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        if (maxDimensionPx > 0) {
            while (longest / sample > maxDimensionPx) {
                sample *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeVideoThumbnail(
        ciphertext: File,
        streamingAead: StreamingAead,
        aad: ByteArray,
        plaintextSize: Long,
        maxDimensionPx: Int
    ): Bitmap? {
        val dataSource = runCatching {
            VaultMediaDataSource(ciphertext, streamingAead, aad, plaintextSize)
        }.getOrNull() ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(dataSource)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    -1L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDimensionPx,
                    maxDimensionPx
                )
            } else {
                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                    scaleDownIfNeeded(raw, maxDimensionPx)
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
            runCatching { dataSource.close() }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDimensionPx || maxDimensionPx <= 0) return bitmap
        val ratio = maxDimensionPx.toFloat() / longest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private class VaultMediaDataSource(
        ciphertextFile: File,
        streamingAead: StreamingAead,
        aad: ByteArray,
        private val plaintextLength: Long
    ) : MediaDataSource() {

        private val fileChannel: FileChannel =
            FileChannel.open(ciphertextFile.toPath(), StandardOpenOption.READ)
        private val channel: SeekableByteChannel = try {
            streamingAead.newSeekableDecryptingChannel(fileChannel, aad)
        } catch (error: Throwable) {
            runCatching { fileChannel.close() }
            throw IOException("Failed to open encrypted stream for thumbnail", error)
        }
        private val lock = Any()

        @Synchronized
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0L || position >= plaintextLength) return -1
            if (size == 0) return 0
            synchronized(lock) {
                channel.position(position)
                val maxRead = minOf(size.toLong(), plaintextLength - position).toInt()
                val byteBuffer = ByteBuffer.wrap(buffer, offset, maxRead)
                var totalRead = 0
                while (totalRead < maxRead) {
                    val read = channel.read(byteBuffer)
                    if (read < 0) break
                    totalRead += read
                }
                return if (totalRead == 0) -1 else totalRead
            }
        }

        override fun getSize(): Long = plaintextLength

        override fun close() {
            synchronized(lock) {
                runCatching { channel.close() }
                runCatching { fileChannel.close() }
            }
        }
    }
}
