package com.nova.downloader.core.datastore

import android.content.Context
import com.nova.downloader.core.common.HttpUserAgent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-demand GitHub release check for NewPipeExtractor (§10.3 of the engine
 * upgrade spec).
 *
 * Honest pattern: surfacing + app update only — this NEVER auto-downloads
 * code. The compiled-in library is updated with the app; the check exists so a
 * stale (dead) extractor is visible to the user, matching ENGINE_INSPIRATION's
 * "a stale extractor is a dead downloader" warning. It runs on demand (the
 * Settings row) and at most once per 24 h automatically while Settings is
 * open — never as a background job.
 */
@Singleton
class ExtractorHealthCheck @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsDataStore
) {
    /** Dedicated client: 5 s timeout, no cookie sharing with the engine. */
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    sealed interface Status {
        /** Pinned == latest known upstream tag. */
        data class UpToDate(val version: String) : Status

        /** Upstream moved past the pin: "install the next NOVA release". */
        data class UpdateAvailable(val latest: String, val pinned: String) : Status

        /** Network/parse failure; cached state untouched. */
        data object CheckFailed : Status

        /** Result computed from the 24 h cache without a network call. */
        data class Cached(val latest: String) : Status
    }

    /**
     * Runs the check unless the 24 h cache in DataStore is fresh. Returns the
     * status for Settings to render. All network work is on Dispatchers.IO.
     */
    suspend fun check(force: Boolean = false): Status = withContext(Dispatchers.IO) {
        val current = settings.settings.first()
        val checkedAt = current.extractorHealthCheckedAt
        val cached = current.extractorLatestKnown
        if (!force && checkedAt > 0L && System.currentTimeMillis() - checkedAt < CACHE_MS) {
            return@withContext Status.Cached(cached)
        }

        val latest = runCatching {
            val request = Request.Builder()
                .url(RELEASES_URL)
                .header("User-Agent", HttpUserAgent.BROWSER)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.string() ?: return@runCatching null
                JSONObject(body).optString("tag_name").takeIf { it.isNotBlank() }
            }
        }.getOrNull() ?: return@withContext Status.CheckFailed

        settings.setExtractorHealth(latest, System.currentTimeMillis())
        return@withContext when {
            latest == PINNED -> Status.UpToDate(latest)
            else -> Status.UpdateAvailable(latest = latest, pinned = PINNED)
        }
    }

    companion object {
        /** Keep in sync with gradle/libs.versions.toml (newpipeExtractor). */
        const val PINNED: String = "v0.26.5"
        const val RELEASES_URL: String = "https://api.github.com/repos/TeamNewPipe/NewPipeExtractor/releases/latest"
        const val CACHE_MS: Long = 24L * 60L * 60L * 1000L
    }
}
