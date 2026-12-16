package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Full-coverage fallback extractor backed by [YtDlpGateway].
 *
 * Strictly zero-op in the `play` flavor (`NoopYtDlpGateway`) and runs in `full`
 * flavor ONLY when NewPipe + SiteParsers + Direct extraction return no formats,
 * or when enabled in Settings to cover long-tail hosts and QuickJS challenges.
 */
@Singleton
class YtDlpExtractor @Inject constructor(
    private val gateway: YtDlpGateway,
    private val settings: SettingsDataStore
) : ConditionalFallbackExtractor {

    override val name: String = "yt-dlp"

    override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()

    override suspend fun isActive(pageUrl: String, privateSession: Boolean): Boolean {
        if (!gateway.isAvailable) return false
        if (!UrlValidator.isSafe(pageUrl)) return false
        return settings.settings.first().ytDlpEnabled
    }

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        withContext(Dispatchers.IO) {
            if (!gateway.isAvailable) return@withContext emptyList()
            val pageUrl = context.pageUrl.trim()
            if (!UrlValidator.isSafe(pageUrl)) return@withContext emptyList()
            if (!settings.settings.first().ytDlpEnabled) return@withContext emptyList()

            runCatching {
                withTimeout(EXTRACTION_TIMEOUT_MS) {
                    val snapshot = gateway.extractInfo(pageUrl) ?: return@withTimeout emptyList()
                    val key = snapshot.extractorKey.ifBlank { "ytd" }
                    val id = snapshot.id.ifBlank { MediaNames.prettyName(pageUrl) ?: "page" }
                    YtDlpFormatMapper.map(snapshot, "ytd-$key-$id")
                }
            }.getOrElse { emptyList() }
        }

    companion object {
        const val EXTRACTION_TIMEOUT_MS = 35_000L
    }
}
