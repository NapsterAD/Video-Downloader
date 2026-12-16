package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Give a link, get a download" — resolves any pasted, shared or copied URL
 * WITHOUT loading a page in the WebView. Every pre-WebView entry point (Home
 * address bar, clipboard grab banner, ACTION_SEND / ACTION_VIEW) funnels
 * through here; the in-app browser becomes the *fallback*, not the requirement.
 *
 * Routing, in order:
 *  1. **Direct media URL** (`.mp4`, `.m3u8`, `.mpd`, … via
 *     [MediaUrlClassifier]): proved with the same one-byte probe the sheet
 *     uses ([CandidateProber]). Verified or unprovable →
 *     [Outcome.Direct] — the transfer starts immediately; the engine's own
 *     junk guard remains the honest gate. Only a *proven junk* answer
 *     (login wall / expired link serving HTML) reroutes to the browser.
 *     Manifests (HLS/DASH) skip the byte probe and open as a one-row format
 *     candidate so manifest preflight can prove VOD before enqueue.
 *  2. **Supported page URL** (YouTube, SoundCloud, …): the async site
 *     extractor ([ExtractorRegistry.extractAsync] → NewPipe) produces real
 *     titled, tiered formats with no page ever loading → [Outcome.Formats].
 *  3. **Anything else**: [Outcome.Browser] — the page may expose media the
 *     sniffers can see once rendered, so the browser stays the honest path.
 */
@Singleton
open class LinkGrabResolver @Inject constructor(
    private val registry: ExtractorRegistry,
    private val prober: CandidateProber,
    private val playlistExtractor: PlaylistResolver? = null
) {

    /** Compatibility constructor for unit tests that supply only [registry] and [prober]. */
    constructor(
        registry: ExtractorRegistry,
        prober: CandidateProber
    ) : this(registry, prober, null)

    sealed interface Outcome {
        /** A direct progressive media file: start the transfer immediately. */
        data class Direct(val format: MediaFormat) : Outcome

        /** A supported page produced selectable formats: show the options sheet. */
        data class Formats(val candidate: MediaCandidate) : Outcome

        /** A playlist URL exposed selectable tracks to batch-queue cleanly. */
        data class Playlist(val playlist: PlaylistSnapshot) : Outcome

        /** Nothing provably downloadable here: the in-app browser owns it. */
        data object Browser : Outcome

        /**
         * The server definitively rejected the direct URL (401/403/404/410).
         * Retrying cannot help — report it instead of enqueueing a doomed
         * task (live case: a dead GCS sample URL).
         */
        data class Unavailable(val code: Int) : Outcome
    }

    /**
     * The class is [open] with an [open] [resolve] so view-model tests can
     * script an outcome without the network — the same seam pattern as
     * [CandidateProber.probe].
     */
    open suspend fun resolve(raw: String): Outcome {
        val url = UrlValidator.resolve(raw) ?: return Outcome.Browser
        val kind = MediaUrlClassifier.classify(url)

        if (kind != null) {
            if (kind.isManifest) {
                val format = formatFor(url, kind, totalBytes = null)
                return Outcome.Formats(
                    MediaCandidate(
                        pageUrl = url,
                        title = MediaNames.prettyName(url) ?: "Detected stream",
                        formats = listOf(format)
                    )
                )
            }
            return when (val probe = prober.probe(url, referer = null)) {
                // The server answered with a page (login wall, expired link):
                // the browser may still let the user get past it.
                CandidateProber.ProbeResult.Junk -> Outcome.Browser
                // Definitive rejection (401/403/404/410): a queued task would
                // just burn retries and fail; say so now.
                is CandidateProber.ProbeResult.Rejected -> Outcome.Unavailable(probe.code)
                is CandidateProber.ProbeResult.Verified ->
                    Outcome.Direct(formatFor(url, kind, totalBytes = probe.totalBytes))
                // Unprovable (network blip, no length stated): still start —
                // the engine re-validates content type and length on transfer.
                CandidateProber.ProbeResult.Unverified ->
                    Outcome.Direct(formatFor(url, kind, totalBytes = null))
            }
        }

        // Playlist URL (e.g. YouTube / SoundCloud / PeerTube playlist): surface items before
        // falling back to single-stream extraction.
        val playlist = playlistExtractor?.extract(url)
        if (playlist != null && playlist.entries.isNotEmpty()) {
            return Outcome.Playlist(playlist)
        }

        // Page URL: site extraction without ever rendering the page.
        val candidate = registry.extractAsync(ExtractionContext(pageUrl = url))
            ?: return Outcome.Browser
        return if (candidate.hasFormats) Outcome.Formats(candidate) else Outcome.Browser
    }

    private fun formatFor(url: String, kind: MediaKind, totalBytes: Long?): MediaFormat =
        MediaFormat(
            id = "grab-${MediaUrlClassifier.normalize(url)}",
            label = MediaNames.prettyName(url) ?: kind.label,
            mimeType = kind.mimeType,
            quality = kind.quality,
            url = url,
            contentLength = totalBytes
        )
}
