package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Async site extraction over NewPipeExtractor (YouTube, SoundCloud, Bandcamp,
 * PeerTube, MediaCCC — the player-API site class the direct extractor cannot
 * see, ENGINE_EVIDENCE gap #1/#2).
 *
 * Behavior contract:
 *  - blocking network work happens ONLY on Dispatchers.IO, never on the main
 *    thread and never inside WebView's request thread;
 *  - the legacy sync [extract] returns empty so no legacy caller can block;
 *  - every failure (ExtractionException, ReCaptchaException, geo/age walls,
 *    timeout) is silent: the candidate degrades to sniffed/direct formats.
 */
@Singleton
class NewPipeServiceExtractor @Inject constructor(
    private val runtime: NewPipeRuntime,
    private val settings: SettingsDataStore,
    /** Injectable so tests can feed snapshots without the network. Production
     *  binding: [LiveSnapshotAdapter] via [ExtractionModule.provideSnapshotAdapter]. */
    private val adapter: SnapshotAdapter
) : MediaExtractor {

    override val name: String = "newpipe"

    /**
     * Seam that turns a page URL into a [NewPipeStreamsSnapshot]. Production
     * uses the live NewPipeExtractor pipeline ([LiveSnapshotAdapter]); tests
     * install a fake.
     */
    fun interface SnapshotAdapter {
        suspend fun snapshot(pageUrl: String): NewPipeStreamsSnapshot?
    }

    /** Legacy sync path must never block the browser: returns nothing. */
    override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        withContext(Dispatchers.IO) {
            val pageUrl = NewPipeUrlNormalizer.normalize(context.pageUrl)
                ?.takeIf { UrlValidator.isSafe(it) } ?: return@withContext emptyList()
            // Kill-switch (§10): users/support can disable the whole site
            // extraction path without a release.
            if (!settings.settings.first().newpipeExtractorEnabled) return@withContext emptyList()
            if (!runtime.supportedBy(pageUrl)) return@withContext emptyList()

            runCatching {
                withTimeout(EXTRACTION_TIMEOUT_MS) {
                    runtime.ensureInitialized()
                    val snapshot = adapter.snapshot(pageUrl) ?: return@withTimeout emptyList()
                    NewPipeFormatMapper.map(snapshot, groupKeyPrefix(pageUrl))
                }
            }.getOrElse { emptyList() }   // failure is silent: sniffed formats remain the candidate
        }

    private fun groupKeyPrefix(pageUrl: String): String {
        val serviceId = runCatching { runtime.serviceFor(pageUrl)?.serviceId }.getOrNull() ?: 0
        val id = pageUrl.substringAfter("v=", pageUrl).substringBefore('&')
        return "np-$serviceId-${id.ifBlank { MediaNames.prettyName(pageUrl) ?: "page" }}"
    }

    companion object {
        /**
         * 20 s budget. `withTimeout` cancels the coroutine but the underlying
         * OkHttp call may drain in the background — accepted, documented
         * limitation; the bridge closes the call and the result is discarded.
         */
        const val EXTRACTION_TIMEOUT_MS = 20_000L
    }
}
