package com.nova.downloader.engine.extraction.site

import android.util.Log
import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.PageContextHeaders
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.MediaExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MediaExtractor] bridge for the site-parser stack. Runs the matching parser
 * once per page URL, on IO, under a hard timeout, with the user's WebView
 * session cookies replayed.
 *
 * Failure semantics (the enterprise part):
 *  - no parser for the URL → empty list, no network;
 *  - kill switch off ([SettingsDataStore.settings].siteParsersEnabled) → empty;
 *  - parser cooling down (circuit breaker) → empty;
 *  - timeout / parser exception / auth wall / unsupported page → empty and a
 *    circuit-breaker tick for real parse failures.
 * In every case the generic sniffing layers remain the honest fallback — the
 * browser path never depends on a third-party site's payload staying stable.
 */
@Singleton
class SiteParserExtractor @Inject constructor(
    private val registry: SiteParserRegistry,
    private val pageContext: PageContextHeaders,
    private val settings: SettingsDataStore
) : MediaExtractor {

    override val name: String = "site"

    /** Legacy sync path must never block: parsers are network-bound. */
    override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        withContext(Dispatchers.IO) {
            val pageUrl = context.pageUrl
            val parser = registry.parserFor(pageUrl) ?: return@withContext emptyList()
            if (!settings.settings.first().siteParsersEnabled) return@withContext emptyList()

            // The cookies the in-app browser holds for this host — the same
            // session the user is already logged in with.
            val cookie = pageContext.headersFor(pageUrl, null)["Cookie"]
            val session = SiteSession(
                cookieHeader = cookie,
                userAgent = HttpUserAgent.BROWSER
            )

            val started = System.currentTimeMillis()
            val result = runCatching {
                withTimeout(PARSE_TIMEOUT_MS) { parser.parse(pageUrl, session) }
            }.getOrElse { error ->
                // A caller cancellation must propagate (structured concurrency);
                // a parser timeout counts as a parser failure for the breaker.
                if (error is kotlinx.coroutines.CancellationException &&
                    error !is kotlinx.coroutines.TimeoutCancellationException
                ) throw error
                Log.w(TAG, "parser ${parser.id} failed: ${error.message}")
                parserFailure(parser.id)
                return@withContext emptyList()
            }

            when (result) {
                is SiteParseResult.Media -> {
                    val formats = result.formats.mapNotNull { format ->
                        if (!SiteParseSupport.isSafeUrl(format.url)) return@mapNotNull null
                        MediaFormat(
                            id = "site-${parser.id}-${formatsHash(format.url)}",
                            label = format.label,
                            mimeType = format.mimeType,
                            quality = format.quality,
                            url = format.url,
                            contentLength = format.contentLength,
                            audioUrl = format.audioUrl,
                            groupKey = format.groupKey,
                            durationSec = result.durationSec,
                            thumbUrl = result.thumbUrl,
                            pageTitle = result.title,
                            artist = result.artist,
                            album = result.album,
                            releaseYear = result.releaseYear,
                            trackNumber = result.trackNumber
                        )
                    }
                    if (formats.isEmpty()) {
                        parserFailure(parser.id)
                        emptyList()
                    } else {
                        registry.recordSuccess(parser.id)
                        Log.d(
                            TAG,
                            "parser ${parser.id} ok: ${formats.size} formats in " +
                                "${System.currentTimeMillis() - started}ms (${pageUrl.take(80)})"
                        )
                        formats
                    }
                }
                SiteParseResult.AuthRequired -> {
                    // Not a parser bug — the page needs the user's session.
                    // No circuit-breaker tick: the parser works, the site gated it.
                    Log.d(TAG, "parser ${parser.id}: auth required for ${pageUrl.take(80)}")
                    emptyList()
                }
                SiteParseResult.Unsupported -> emptyList()
            }
        }

    private fun parserFailure(id: String) {
        registry.recordFailure(id)
    }

    private fun formatsHash(url: String): String = url.hashCode().toUInt().toString(16)

    private companion object {
        const val TAG = "NovaSite"
        const val PARSE_TIMEOUT_MS = 15_000L
    }
}
