package com.nova.downloader.feature.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.designsystem.novaThumbContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Remote poster loader for the download sheet — platform-only, no image
 * library: one bounded OkHttp fetch, a sampled BitmapFactory decode and an
 * entry-capped [LruCache]. Any failure (offline, 404, junk bytes) resolves to
 * `null`, and the caller keeps its instant tinted placeholder.
 */
object RemoteThumbnailLoader {

    private const val MAX_BYTES = 3 * 1024 * 1024
    private const val TARGET_PX = 720

    /**
     * Thumbnails are held by BYTE size, not entry count: 24 decoded 720px
     * posters can pin tens of megabytes during a fling. 16 MB is enough for
     * a screenful plus the previous one without competing with the WebView.
     */
    private const val CACHE_BUDGET_BYTES = 16 * 1024 * 1024

    /** The app's shared client (injected in [NovaApplication]) brings DoH with it. */
    @Volatile
    private var baseClient: OkHttpClient? = null

    fun install(client: OkHttpClient) {
        baseClient = client
    }

    private val client: OkHttpClient by lazy {
        (baseClient ?: OkHttpClient.Builder().build()).newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BUDGET_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    suspend fun load(url: String, referer: String?): ImageBitmap? {
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", HttpUserAgent.BROWSER)
                if (!referer.isNullOrBlank()) builder.header("Referer", referer)
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body ?: return@use null
                    val bytes = readCapped(body.byteStream(), MAX_BYTES) ?: return@use null

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= TARGET_PX) {
                        sample *= 2
                    }
                    val bitmap = BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    ) ?: return@use null
                    bitmap.asImageBitmap().also { cache.put(url, it) }
                }
            }.getOrNull()
        }
    }

    private fun readCapped(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val read = runCatching { stream.read(buffer, 0, minOf(buffer.size, maxBytes - total)) }
                .getOrDefault(-1)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return if (out.size() == 0) null else out.toByteArray()
    }
}

/**
 * 16:9-style poster: the real page thumbnail when one is known, otherwise the
 * editorial tinted placeholder (instant, offline-safe, dark-theme aware).
 */
@Composable
fun RemoteThumbnail(
    url: String?,
    fallbackSeed: String,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Rounded.PlayArrow
) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = if (url.isNullOrBlank()) null else RemoteThumbnailLoader.load(url, null)
    }
    Box(modifier) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(novaThumbContainer(fallbackSeed)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}
