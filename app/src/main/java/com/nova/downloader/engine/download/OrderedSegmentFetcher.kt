package com.nova.downloader.engine.download

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive

/**
 * Fetches a bounded batch concurrently while appending in playlist order.
 *
 * At most [concurrency] payloads are in flight, so a long HLS/DASH playlist
 * cannot create unbounded requests or retain every segment in memory. A
 * failure cancels the other fetches in the same batch and propagates before
 * the caller publishes a final file.
 */
internal suspend fun <T> fetchInPlaylistOrder(
    items: List<T>,
    concurrency: Int,
    fetch: suspend (T) -> ByteArray,
    consume: suspend (ByteArray) -> Unit
) {
    require(concurrency > 0)
    if (items.isEmpty()) return
    coroutineScope {
        items.chunked(concurrency).forEach { batch ->
            val payloads = batch
                .map { item -> async { fetch(item) } }
                .awaitAll()
            payloads.forEach { payload ->
                coroutineContext.ensureActive()
                consume(payload)
            }
        }
    }
}
