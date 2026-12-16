package com.nova.downloader.core.datastore

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Version/health state for the compiled-in extraction engine
 * (NewPipeExtractor). Read by [com.nova.downloader.engine.extraction.NewPipeRuntime].
 *
 * The store is deliberately read-only here: the runtime never *writes* health
 * data; only [ExtractorHealthCheck] does (on-demand, at most once per 24 h
 * while Settings is open — never a background job).
 */
@Singleton
class ExtractorHealthStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    /** Pinned compiled-in version; keep in sync with libs.versions.toml + NewPipeRuntimeImpl. */
    val pinnedVersionTag: String = "v0.26.5"

    /** Settings-backed kill-switch read, surfaced for the runtime/seam parity. */
    suspend fun isExtractorEnabled(settings: SettingsDataStore): Boolean =
        settings.settings.first().newpipeExtractorEnabled
}
