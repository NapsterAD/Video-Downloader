package com.nova.downloader.engine.extraction

import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.datastore.SettingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject
import javax.inject.Singleton

fun interface PlaylistResolver {
    suspend fun extract(pageUrl: String): PlaylistSnapshot?
}

/**
 * Extracts playlist metadata and playable item URLs via NewPipeExtractor so
 * users can pick and batch-queue items from playlists cleanly.
 */
@Singleton
open class NewPipePlaylistExtractor @Inject constructor(
    private val runtime: NewPipeRuntime,
    private val settings: SettingsDataStore,
    private val adapter: PlaylistAdapter
) : PlaylistResolver {

    fun interface PlaylistAdapter {
        suspend fun playlistSnapshot(pageUrl: String): PlaylistSnapshot?
    }

    override suspend fun extract(pageUrl: String): PlaylistSnapshot? = withContext(Dispatchers.IO) {
        val cleanUrl = pageUrl.trim().takeIf { UrlValidator.isSafe(it) } ?: return@withContext null
        if (!settings.settings.first().newpipeExtractorEnabled) return@withContext null
        val service = runtime.serviceFor(cleanUrl) ?: return@withContext null
        val isPlaylist = runCatching {
            service.getLinkTypeByUrl(cleanUrl) == StreamingService.LinkType.PLAYLIST
        }.getOrDefault(false)
        if (!isPlaylist) return@withContext null

        runCatching {
            withTimeout(PLAYLIST_TIMEOUT_MS) {
                runtime.ensureInitialized()
                adapter.playlistSnapshot(cleanUrl)?.takeIf { it.entries.isNotEmpty() }
            }
        }.getOrNull()
    }

    companion object {
        const val MAX_PLAYLIST_ITEMS = 100
        const val PLAYLIST_TIMEOUT_MS = 20_000L
    }
}

@Singleton
class LivePlaylistAdapter @Inject constructor(
    private val runtime: NewPipeRuntime
) : NewPipePlaylistExtractor.PlaylistAdapter {

    override suspend fun playlistSnapshot(pageUrl: String): PlaylistSnapshot? =
        withContext(Dispatchers.IO) {
            runCatching {
                val service = runtime.serviceFor(pageUrl) ?: return@runCatching null
                val info = PlaylistInfo.getInfo(service, pageUrl)
                val entries = info.relatedItems
                    .orEmpty()
                    .filterIsInstance<StreamInfoItem>()
                    .mapNotNull { item ->
                        val itemUrl = item.url?.takeIf { UrlValidator.isSafe(it) } ?: return@mapNotNull null
                        PlaylistEntrySnapshot(
                            title = item.name?.trim().orEmpty().ifBlank { "Track" },
                            url = itemUrl,
                            durationSec = item.duration.coerceAtLeast(0L),
                            uploader = item.uploaderName.orEmpty(),
                            thumbUrl = item.thumbnails.maxByOrNull { (it.height * it.width).toLong() }?.url
                        )
                    }
                    .take(NewPipePlaylistExtractor.MAX_PLAYLIST_ITEMS)
                if (entries.isEmpty()) return@runCatching null
                val collectionThumb = info.thumbnails
                    .orEmpty()
                    .maxByOrNull { (it.height * it.width).toLong() }
                    ?.url
                    ?.takeIf { UrlValidator.isSafe(it) }
                    ?: entries.firstNotNullOfOrNull { it.thumbUrl }
                PlaylistSnapshot(
                    title = info.name?.trim().orEmpty().ifBlank { "Playlist" },
                    pageUrl = pageUrl,
                    entries = entries,
                    thumbUrl = collectionThumb,
                    artist = info.uploaderName.orEmpty()
                )
            }.getOrNull()
        }
}
