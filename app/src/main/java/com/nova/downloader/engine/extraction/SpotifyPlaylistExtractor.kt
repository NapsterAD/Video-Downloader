package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.HttpUserAgent
import com.nova.downloader.core.common.MiniJson
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves public Spotify playlists and albums via `open.spotify.com/embed/{type}/{id}`
 * into batch-queueable track entries that feed through [SpotifyMatcher].
 */
@Singleton
class SpotifyPlaylistExtractor @Inject constructor(
    private val settings: SettingsDataStore
) : PlaylistResolver {

    private val collectionRegex = Regex(
        """open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album)/([A-Za-z0-9]+)"""
    )
    private val trackUriIdRegex = Regex("""spotify:track:([A-Za-z0-9]+)""")
    private val trackListStartRegex = Regex(""""trackList"\s*:\s*\[""")
    private val coverUrlField = Regex(
        """"(?:coverArt|visualIdentity|images)"[\s\S]{0,600}?"url"\s*:\s*"(https:[^"]+)""""
    )
    private val ogImageField = Regex(
        """<meta[^>]+property=["']og:image["'][^>]+content=["'](https:[^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val releaseDateField = Regex(
        """"releaseDate"\s*:\s*\{[^{}]{0,200}?"isoString"\s*:\s*"((?:19|20)\d{2})[^"]*"""",
        RegexOption.DOT_MATCHES_ALL
    )
    private val titleField = Regex(""""(?:name|title)"\s*:\s*"([^"]+)"""")
    private val durationField = Regex(""""duration(?:_ms)?"\s*:\s*(\d+)""")

    override suspend fun extract(pageUrl: String): PlaylistSnapshot? = withContext(Dispatchers.IO) {
        val cleanUrl = pageUrl.trim().takeIf { UrlValidator.isSafe(it) } ?: return@withContext null
        if (!settings.settings.first().newpipeExtractorEnabled) return@withContext null
        val match = collectionRegex.find(cleanUrl) ?: return@withContext null
        val kind = match.groupValues[1]
        val id = match.groupValues[2]

        runCatching {
            withTimeout(PLAYLIST_TIMEOUT_MS) {
                val html = fetchEmbed(kind, id) ?: return@withTimeout null
                parsePlaylistEmbed(html, cleanUrl, isAlbum = kind == "album")
            }
        }.getOrNull()
    }

    private fun fetchEmbed(kind: String, id: String): String? {
        val embedUrl = "https://open.spotify.com/embed/$kind/$id"
        val client = NewPipeOkHttpDownloader.extractionClient()
        return runCatching {
            client.newCall(
                Request.Builder().url(embedUrl).header("User-Agent", HttpUserAgent.BROWSER).build()
            ).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    internal fun parsePlaylistEmbed(
        html: String,
        pageUrl: String,
        isAlbum: Boolean = pageUrl.contains("/album/", ignoreCase = true)
    ): PlaylistSnapshot? {
        if (html.isBlank()) return null

        val trackListMatch = trackListStartRegex.find(html) ?: return null
        val arrayStart = trackListMatch.range.last
        val arraySlice = extractJsonArray(html, arrayStart) ?: return null
        val trackObjects = MiniJson.objectLiterals(arraySlice)
        if (trackObjects.isEmpty()) return null

        val headerSection = html.substring(0, trackListMatch.range.first)
        val collectionTitle = titleField.findAll(headerSection)
            .lastOrNull()
            ?.groupValues?.get(1)
            ?.let(::decode)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: if (isAlbum) "Spotify Album" else "Spotify Playlist"

        val coverUrl = listOfNotNull(
            coverUrlField.find(headerSection)?.groupValues?.get(1),
            ogImageField.find(html)?.groupValues?.get(1)
        )
            .map(::decode)
            .firstOrNull { UrlValidator.isSafe(it) }

        val releaseYear = releaseDateField.find(headerSection)?.groupValues?.get(1).orEmpty()

        val entries = trackObjects
            .take(NewPipePlaylistExtractor.MAX_PLAYLIST_ITEMS)
            .mapIndexedNotNull { idx, obj ->
                val rawTitle = (MiniJson.stringField(obj, "title") ?: MiniJson.stringField(obj, "name"))
                    ?.let(::decode)?.trim() ?: return@mapIndexedNotNull null
                if (rawTitle.isEmpty()) return@mapIndexedNotNull null

                val uri = MiniJson.stringField(obj, "uri").orEmpty()
                val uid = MiniJson.stringField(obj, "uid").orEmpty()
                val trackId = trackUriIdRegex.find(uri)?.groupValues?.get(1)
                    ?: trackUriIdRegex.find(uid)?.groupValues?.get(1)
                    ?: uid.takeIf { it.matches(Regex("[A-Za-z0-9]{10,32}")) }
                    ?: return@mapIndexedNotNull null

                val artist = MiniJson.stringField(obj, "subtitle")?.let(::decode)?.trim().orEmpty()
                val durationRaw = durationField.find(obj)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val durationSec = if (durationRaw >= 10_000L) durationRaw / 1000L else durationRaw.coerceAtLeast(0L)

                PlaylistEntrySnapshot(
                    title = rawTitle,
                    url = "https://open.spotify.com/track/$trackId",
                    durationSec = durationSec,
                    uploader = artist,
                    thumbUrl = coverUrl,
                    album = if (isAlbum) collectionTitle else "",
                    releaseYear = releaseYear,
                    trackNumber = if (isAlbum) idx + 1 else null
                )
            }

        if (entries.isEmpty()) return null
        val collectionArtist = entries.map { it.uploader }
            .filter { it.isNotBlank() }
            .distinct()
            .singleOrNull()
            .orEmpty()
        return PlaylistSnapshot(
            title = collectionTitle,
            pageUrl = pageUrl,
            entries = entries,
            thumbUrl = coverUrl,
            artist = collectionArtist
        )
    }

    private fun extractJsonArray(text: String, openBracketIndex: Int): String? {
        if (openBracketIndex !in text.indices || text[openBracketIndex] != '[') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in openBracketIndex until text.length) {
            val c = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            when {
                inString && c == '\\' -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '[' -> depth++
                !inString && c == ']' -> {
                    depth--
                    if (depth == 0) return text.substring(openBracketIndex, i + 1)
                }
            }
        }
        return null
    }

    private fun decode(raw: String): String = raw
        .replace("\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\\"", "\"")
        .replace("\\/", "/")

    companion object {
        const val PLAYLIST_TIMEOUT_MS = 20_000L
    }
}

/** Runs ordered [PlaylistResolver] implementations and returns the first non-empty snapshot. */
class CompositePlaylistResolver(
    private val resolvers: List<PlaylistResolver>
) : PlaylistResolver {
    override suspend fun extract(pageUrl: String): PlaylistSnapshot? {
        for (resolver in resolvers) {
            val snapshot = runCatching { resolver.extract(pageUrl) }.getOrNull()
            if (snapshot != null && snapshot.entries.isNotEmpty()) return snapshot
        }
        return null
    }
}
