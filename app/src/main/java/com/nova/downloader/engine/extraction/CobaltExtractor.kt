package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional self-hosted Cobalt (`imputnet/cobalt`) fallback resolver (`POST /`).
 *
 * Adds 0 MB to APK size, reuses NOVA's SSRF-safe [OkHttpClient] (enforcing
 * `allowLocalNetwork` before LAN instances are contacted), and is strictly
 * suppressed when disabled, misconfigured, or inside a private browsing tab so
 * no private URL is ever transmitted to a third-party server.
 */
@Singleton
class CobaltExtractor @Inject constructor(
    private val client: OkHttpClient,
    private val settings: SettingsDataStore
) : ConditionalFallbackExtractor {

    override val name: String = "cobalt"

    override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()

    override suspend fun isActive(pageUrl: String, privateSession: Boolean): Boolean {
        if (privateSession) return false
        if (!UrlValidator.isSafe(pageUrl)) return false
        val current = settings.settings.first()
        if (!current.cobaltEnabled) return false
        return normalizeEndpoint(current.cobaltEndpointUrl) != null
    }

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        withContext(Dispatchers.IO) {
            if (context.privateSession) return@withContext emptyList()
            val pageUrl = context.pageUrl.trim()
            if (!UrlValidator.isSafe(pageUrl)) return@withContext emptyList()

            val current = settings.settings.first()
            if (!current.cobaltEnabled) return@withContext emptyList()
            val endpoint = normalizeEndpoint(current.cobaltEndpointUrl) ?: return@withContext emptyList()
            val apiKey = current.cobaltApiKey.trim()

            runCatching {
                withTimeout(EXTRACTION_TIMEOUT_MS) {
                    val payload = JSONObject()
                        .put("url", pageUrl)
                        .put("videoQuality", COBALT_MAX_QUALITY)
                        .toString()

                    val requestBuilder = Request.Builder()
                        .url(endpoint)
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/json")
                        .post(payload.toRequestBody(JSON_MEDIA_TYPE))

                    if (apiKey.isNotEmpty()) {
                        val authValue = when {
                            apiKey.startsWith("Api-Key ", ignoreCase = true) ||
                                apiKey.startsWith("Bearer ", ignoreCase = true) -> apiKey
                            else -> "Api-Key $apiKey"
                        }
                        requestBuilder.header("Authorization", authValue)
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@use emptyList()
                        val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return@use emptyList()
                        parseResponse(body)
                    }
                }
            }.getOrElse { emptyList() }
        }

    internal fun parseResponse(json: String): List<MediaFormat> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val status = root.optString("status").lowercase(Locale.US)
        val formats = mutableListOf<MediaFormat>()

        when (status) {
            "tunnel", "redirect", "stream" -> {
                val mediaUrl = root.optString("url").trim()
                if (UrlValidator.isSafe(mediaUrl)) {
                    val filename = root.optString("filename").trim()
                    formats += buildFormat(
                        id = "cobalt-$status-0",
                        mediaUrl = mediaUrl,
                        filename = filename,
                        thumbUrl = null,
                        isAudioOnly = isAudioFile(filename, mediaUrl)
                    )
                }
            }
            "picker" -> {
                val items = root.optJSONArray("picker")
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val mediaUrl = item.optString("url").trim()
                        if (!UrlValidator.isSafe(mediaUrl)) continue
                        val type = item.optString("type").lowercase(Locale.US)
                        val thumb = item.optString("thumb").trim().takeIf { UrlValidator.isSafe(it) }
                        formats += buildFormat(
                            id = "cobalt-picker-$i",
                            mediaUrl = mediaUrl,
                            filename = "",
                            thumbUrl = thumb,
                            isAudioOnly = type == "audio",
                            typeHint = type,
                            itemIndex = i + 1,
                            totalItems = items.length()
                        )
                    }
                }
                val audioUrl = root.optString("audio").trim()
                if (UrlValidator.isSafe(audioUrl)) {
                    val audioFilename = root.optString("audioFilename").trim()
                    formats += buildFormat(
                        id = "cobalt-picker-audio",
                        mediaUrl = audioUrl,
                        filename = audioFilename,
                        thumbUrl = null,
                        isAudioOnly = true
                    )
                }
            }
            else -> return emptyList()
        }
        return formats
    }

    private fun buildFormat(
        id: String,
        mediaUrl: String,
        filename: String,
        thumbUrl: String?,
        isAudioOnly: Boolean,
        typeHint: String = "",
        itemIndex: Int = 1,
        totalItems: Int = 1
    ): MediaFormat {
        val classified = filename.takeIf { it.isNotBlank() }?.let { MediaUrlClassifier.classify("https://cobalt.local/$it") }
            ?: MediaUrlClassifier.classify(mediaUrl)

        val mimeType = when {
            isAudioOnly -> classified?.mimeType?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
            typeHint == "photo" || typeHint == "gif" -> classified?.mimeType ?: "image/jpeg"
            else -> classified?.mimeType ?: "video/mp4"
        }
        val quality = when {
            isAudioOnly -> "Audio"
            typeHint == "photo" -> "Image"
            typeHint == "gif" -> "GIF"
            else -> classified?.quality?.ifBlank { "HD" } ?: "HD"
        }
        val titleFromFile = filename
            .substringAfterLast('/')
            .substringBeforeLast('.', "")
            .trim()
        val labelSuffix = if (totalItems > 1) " #$itemIndex" else ""
        val label = when {
            isAudioOnly -> "Audio · Cobalt$labelSuffix"
            typeHint == "photo" -> "Image · Cobalt$labelSuffix"
            typeHint == "gif" -> "GIF · Cobalt$labelSuffix"
            else -> "Cobalt$labelSuffix · ${classified?.label ?: "Video"}"
        }
        return MediaFormat(
            id = id,
            label = label,
            mimeType = mimeType,
            quality = quality,
            url = mediaUrl,
            thumbUrl = thumbUrl,
            pageTitle = titleFromFile
        )
    }

    private fun isAudioFile(filename: String, mediaUrl: String): Boolean {
        val kind = filename.takeIf { it.isNotBlank() }?.let { MediaUrlClassifier.classify("https://cobalt.local/$it") }
            ?: MediaUrlClassifier.classify(mediaUrl)
        return kind?.mimeType?.startsWith("audio/") == true
    }

    companion object {
        const val EXTRACTION_TIMEOUT_MS = 20_000L

        /**
         * Cobalt's `max` asks the instance for the best source it can resolve.
         * The old hardcoded `1080` silently capped every fallback download.
         */
        internal const val COBALT_MAX_QUALITY = "max"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun normalizeEndpoint(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val candidate = if ("://" in trimmed) trimmed else "https://$trimmed"
            if (!UrlValidator.isSafe(candidate)) return null
            return if (candidate.endsWith("/")) candidate else "$candidate/"
        }
    }
}
