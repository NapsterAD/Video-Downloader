package com.nova.downloader.engine.extraction

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production [NewPipeServiceExtractor.SnapshotAdapter]: the live NewPipeExtractor
 * pipeline (init → service → `StreamInfo.getInfo` → snapshot).
 *
 * Kept in its own class — not as a default parameter value — because Dagger does
 * not honor constructor default parameters; the binding lives in
 * [ExtractionModule.provideSnapshotAdapter].
 *
 * Every library call is confined to this file + [NewPipeStreamInfoAdapter], so a
 * pin drift only touches here (spec §16 risk table).
 */
@Singleton
class LiveSnapshotAdapter @Inject constructor(
    private val runtime: NewPipeRuntime
) : NewPipeServiceExtractor.SnapshotAdapter {

    override suspend fun snapshot(pageUrl: String): NewPipeStreamsSnapshot? =
        withContext(Dispatchers.IO) {
            runCatching {
                val service = runtime.serviceFor(pageUrl) ?: return@runCatching null
                NewPipeStreamInfoAdapter.adapt(org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(service, pageUrl))
            }.getOrNull()
        }
}
