package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MiniJson
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.model.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Spotify links cannot be downloaded directly: the audio is DRM-protected
 * (Widevine/PlayReady) and NOVA deliberately does **not** bypass DRM.
 *
 * Clean-room spotDL-style matcher:
 *  1. Reads the public Spotify embed page (`open.spotify.com/embed/track/{id}`)
 *     for track title, artists, duration, album metadata, cover artwork, and
 *     the official unencrypted 30 s preview URL.
 *  2. Searches YouTube via NewPipe and ranks results with multi-factor fuzzy +
 *     duration + artist + official-audio scoring so studio audio / `- Topic`
 *     uploads win cleanly over remixes, slowed/reverb reuploads, or long MVs.
 *  3. Tags returned formats with Spotify's title, artist, album, release year,
 *     and square artwork, while keeping the 30 s preview as an honest fallback.
 */
@Singleton
class SpotifyMatcher @Inject constructor(
    private val runtime: NewPipeRuntime
) : MediaExtractor {

    override val name: String = "spotify-match"

    private val trackId = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?track/([A-Za-z0-9]+)""")
    private val artistArrayBlock = Regex(""""artists"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
    private val artistNameField = Regex(""""name"\s*:\s*"([^"]+)"""")
    private val previewField = Regex(""""audioPreview"\s*:\s*\{\s*"url"\s*:\s*"([^"]+)"""")
    private val coverUrlField = Regex(
        """"(?:coverArt|visualIdentity|images)"[\s\S]{0,600}?"url"\s*:\s*"(https:[^"]+)""""
    )
    private val ogImageField = Regex(
        """<meta[^>]+property=["']og:image["'][^>]+content=["'](https:[^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val albumNameField = Regex(
        """"album(?:OfTrack)?"\s*:\s*\{[^{}]{0,300}?"name"\s*:\s*"([^"]+)"""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val releaseDateField = Regex(
        """"releaseDate"\s*:\s*\{[^{}]{0,200}?"isoString"\s*:\s*"((?:19|20)\d{2})[^"]*"""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val durationField = Regex(""""duration(?:_ms)?"\s*:\s*(\d+)""")

    override fun extract(context: ExtractionContext): List<MediaFormat> = emptyList()

    override suspend fun extractAsync(context: ExtractionContext): List<MediaFormat> =
        withContext(Dispatchers.IO) {
            val id = trackId.find(context.pageUrl)?.groupValues?.get(1) ?: return@withContext emptyList()
            val meta = fetchEmbed(id) ?: return@withContext emptyList()
            val formats = runCatching { searchYouTube(meta) }.getOrDefault(emptyList())
            val withPreview = formats.toMutableList()
            meta.previewUrl?.takeIf { UrlValidator.isSafe(it) }?.let { preview ->
                withPreview += MediaFormat(
                    id = "spotify-preview-$id",
                    label = "Spotify preview · 30 s",
                    mimeType = "audio/mpeg",
                    quality = "Preview",
                    url = preview,
                    durationSec = 30,
                    pageTitle = formatPageTitle(meta),
                    thumbUrl = meta.thumbUrl,
                    artist = meta.artist,
                    album = meta.album,
                    releaseYear = meta.releaseYear
                )
            }
            withPreview
        }

    internal data class SpotifyMeta(
        val title: String,
        val artist: String,
        val thumbUrl: String?,
        val previewUrl: String?,
        val durationSec: Long = 0L,
        val album: String = "",
        val releaseYear: String = ""
    )

    private fun fetchEmbed(id: String): SpotifyMeta? {
        val url = "https://open.spotify.com/embed/track/$id"
        val client = NewPipeOkHttpDownloader.extractionClient()
        val body = runCatching {
            client.newCall(
                Request.Builder().url(url).header("User-Agent", HttpUserAgent.BROWSER).build()
            ).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string().orEmpty()
            }
        }.getOrNull() ?: return null
        return parseEmbedHtml(body)
    }

    internal fun parseEmbedHtml(body: String): SpotifyMeta? {
        if (body.isBlank()) return null
        val entityScope = MiniJson.objectLiterals(body)
            .firstOrNull { it.contains("\"type\":\"track\"") || it.contains("\"audioPreview\"") }
            ?: body

        val title = (MiniJson.stringField(entityScope, "name")
            ?: MiniJson.stringField(entityScope, "title")
            ?: MiniJson.stringField(body, "name"))
            ?.let(::decode)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        val artistBlock = artistArrayBlock.find(entityScope)?.groupValues?.get(1)
            ?: artistArrayBlock.find(body)?.groupValues?.get(1)
        val artists = artistBlock?.let { block ->
            artistNameField.findAll(block)
                .map { decode(it.groupValues[1]).trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(3)
                .toList()
        }.orEmpty()
        val artist = if (artists.isNotEmpty()) {
            artists.joinToString(", ")
        } else {
            MiniJson.stringField(entityScope, "subtitle")?.let(::decode)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Spotify"
        }

        val durationRaw = durationField.find(entityScope)?.groupValues?.get(1)?.toLongOrNull()
            ?: durationField.find(body)?.groupValues?.get(1)?.toLongOrNull()
            ?: 0L
        val durationSec = if (durationRaw >= 10_000L) durationRaw / 1000L else durationRaw.coerceAtLeast(0L)

        val thumbUrl = listOfNotNull(
            coverUrlField.find(entityScope)?.groupValues?.get(1),
            coverUrlField.find(body)?.groupValues?.get(1),
            ogImageField.find(body)?.groupValues?.get(1)
        )
            .map(::decode)
            .firstOrNull { UrlValidator.isSafe(it) }

        val album = (albumNameField.find(entityScope) ?: albumNameField.find(body))
            ?.groupValues?.get(1)
            ?.let(::decode)
            ?.trim()
            .orEmpty()

        val releaseYear = (releaseDateField.find(entityScope) ?: releaseDateField.find(body))
            ?.groupValues?.get(1)
            .orEmpty()

        val previewUrl = previewField.find(body)?.groupValues?.get(1)?.let(::decode)

        return SpotifyMeta(
            title = title,
            artist = artist,
            thumbUrl = thumbUrl,
            previewUrl = previewUrl,
            durationSec = durationSec,
            album = album,
            releaseYear = releaseYear
        )
    }

    private fun searchYouTube(meta: SpotifyMeta): List<MediaFormat> {
        runtime.ensureInitialized()
        val service = NewPipe.getService(0) // YouTube
        val primaryArtist = meta.artist.substringBefore(',').trim()
        val query = if (primaryArtist.equals("Spotify", ignoreCase = true)) {
            meta.title
        } else {
            "$primaryArtist ${meta.title}"
        }
        val handler = service.searchQHFactory.fromQuery(query)
        val candidates = SearchInfo.getInfo(service, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration in 45..1800 }
            .take(8)
        if (candidates.isEmpty()) return emptyList()

        val ranked = candidates
            .map { item ->
                item to scoreTrackMatch(
                    candidateTitle = item.name.orEmpty(),
                    candidateUploader = item.uploaderName.orEmpty(),
                    candidateDurationSec = item.duration,
                    targetTitle = meta.title,
                    targetArtist = meta.artist,
                    targetDurationSec = meta.durationSec
                )
            }
            .sortedByDescending { it.second }

        val (best, bestScore) = ranked.firstOrNull() ?: return emptyList()
        if (bestScore < MIN_ACCEPTED_SCORE) return emptyList()

        val stream = StreamInfo.getInfo(service, best.url)
        val snapshot = NewPipeStreamInfoAdapter.adapt(stream) ?: return emptyList()
        val display = formatPageTitle(meta)
        return NewPipeFormatMapper.map(snapshot, "spotify")
            .map { format ->
                format.copy(
                    pageTitle = display,
                    thumbUrl = meta.thumbUrl ?: format.thumbUrl,
                    artist = meta.artist.ifBlank { format.artist },
                    album = meta.album.ifBlank { format.album },
                    releaseYear = meta.releaseYear.ifBlank { format.releaseYear }
                )
            }
    }

    private fun formatPageTitle(meta: SpotifyMeta): String =
        if (meta.artist.isBlank() || meta.artist.equals("Spotify", ignoreCase = true)) {
            meta.title
        } else {
            "${meta.title} — ${meta.artist}"
        }

    private fun decode(raw: String): String = raw
        .replace("\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\\"", "\"")
        .replace("\\/", "/")

    companion object {
        private const val MIN_ACCEPTED_SCORE = 25

        private val PARENTHETICAL_NOISE = Regex("""\s*[\[(][^\]\)]*(?:official|video|audio|lyric|hd|4k|visualizer|remaster|feat\.?|ft\.?)[^\]\)]*[\])]""", RegexOption.IGNORE_CASE)
        private val TOKEN_SPLIT = Regex("""[^\p{L}\p{N}]+""")
        private val PENALTY_TERMS = listOf(
            "slowed", "reverb", "nightcore", "8d audio", "karaoke",
            "instrumental", "reaction", "teaser"
        )
        private val VARIANT_PENALTY_TERMS = listOf("remix", "cover", "live", "sped up")

        /**
         * Clean-room multi-factor candidate score (title similarity, artist overlap,
         * duration tolerance, `- Topic` / official audio preference, and noise filters).
         */
        internal fun scoreTrackMatch(
            candidateTitle: String,
            candidateUploader: String,
            candidateDurationSec: Long,
            targetTitle: String,
            targetArtist: String,
            targetDurationSec: Long
        ): Int {
            val candTitleNorm = normalizeTitle(candidateTitle)
            val tgtTitleNorm = normalizeTitle(targetTitle)
            if (candTitleNorm.isEmpty() || tgtTitleNorm.isEmpty()) return 0

            val candTokens = tokenize(candTitleNorm)
            val tgtTokens = tokenize(tgtTitleNorm)
            if (tgtTokens.isEmpty()) return 0

            val matchedTitleTokens = tgtTokens.count { it in candTokens }
            if (matchedTitleTokens == 0 && !candTitleNorm.contains(tgtTitleNorm)) {
                return 0
            }

            var score = 0

            // 1. Title overlap (0..55 pts)
            val coverage = matchedTitleTokens.toFloat() / tgtTokens.size.toFloat()
            score += (coverage * 40f).toInt()
            if (candTitleNorm.contains(tgtTitleNorm)) score += 15

            // 2. Artist similarity (0..30 pts)
            val cleanArtist = targetArtist.substringBefore(',').trim()
            if (cleanArtist.isNotBlank() && !cleanArtist.equals("Spotify", ignoreCase = true)) {
                val artistTokens = tokenize(cleanArtist)
                val uploaderNorm = normalizeTitle(candidateUploader.removeSuffix("- Topic"))
                val combinedCand = "$candTitleNorm $uploaderNorm"
                val artistMatches = artistTokens.count { token ->
                    combinedCand.contains(token)
                }
                if (artistTokens.isNotEmpty()) {
                    val artistRatio = artistMatches.toFloat() / artistTokens.size.toFloat()
                    score += (artistRatio * 25f).toInt()
                    if (uploaderNorm.contains(normalizeTitle(cleanArtist))) {
                        score += 10
                    }
                }
            }

            // 3. Official Audio / YouTube Music "- Topic" channel preference
            val lowerTitle = candidateTitle.lowercase(Locale.ROOT)
            val lowerUploader = candidateUploader.lowercase(Locale.ROOT)
            if (lowerUploader.endsWith("- topic")) score += 20
            if (lowerTitle.contains("official audio") || lowerTitle.contains("provided to youtube")) {
                score += 12
            } else if (lowerTitle.contains("audio")) {
                score += 4
            }

            // 4. Duration tolerance (-45..+35 pts when duration known)
            if (targetDurationSec > 0L && candidateDurationSec > 0L) {
                val diff = abs(candidateDurationSec - targetDurationSec)
                score += when {
                    diff <= 5L -> 35
                    diff <= 12L -> 25
                    diff <= 25L -> 10
                    diff <= 45L -> -5
                    else -> -45
                }
            }

            // 5. Penalize slowed/nightcore/karaoke/remix unless target itself asks for them
            val lowerTarget = targetTitle.lowercase(Locale.ROOT)
            for (term in PENALTY_TERMS) {
                if (lowerTitle.contains(term) && !lowerTarget.contains(term)) {
                    score -= 25
                }
            }
            for (term in VARIANT_PENALTY_TERMS) {
                if (lowerTitle.contains(term) && !lowerTarget.contains(term)) {
                    score -= 15
                }
            }

            return score
        }

        private fun normalizeTitle(raw: String): String =
            raw.replace(PARENTHETICAL_NOISE, " ")
                .lowercase(Locale.ROOT)
                .replace(TOKEN_SPLIT, " ")
                .trim()

        private fun tokenize(normalized: String): Set<String> =
            normalized.lowercase(Locale.ROOT)
                .split(TOKEN_SPLIT)
                .filter { it.length >= 2 }
                .toSet()
    }
}
