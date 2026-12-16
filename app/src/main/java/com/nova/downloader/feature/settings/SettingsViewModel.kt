package com.nova.downloader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.common.storedBytesOf
import com.nova.downloader.core.datastore.ExtractorHealthCheck
import com.nova.downloader.core.datastore.NovaSettings
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.Bookmark
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.Shortcut
import com.nova.downloader.engine.downloader.DownloadRepository
import com.nova.downloader.engine.extraction.NoopYtDlpGateway
import com.nova.downloader.engine.extraction.YtDlpGateway
import com.nova.downloader.engine.extraction.YtDlpUpdateResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class YtDlpStatusUi(
    val version: String? = null,
    val updating: Boolean = false,
    val message: String? = null
)

data class ExtractionHealthUi(
    val checking: Boolean = false,
    val summary: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val store: SettingsDataStore,
    repository: DownloadRepository,
    private val ytDlpGateway: YtDlpGateway = NoopYtDlpGateway,
    private val extractorHealthCheck: ExtractorHealthCheck? = null
) : ViewModel() {

    private val _ytDlpStatus = MutableStateFlow(YtDlpStatusUi())
    val ytDlpStatus: StateFlow<YtDlpStatusUi> = _ytDlpStatus.asStateFlow()

    private val _extractionHealth = MutableStateFlow(ExtractionHealthUi())
    val extractionHealth: StateFlow<ExtractionHealthUi> = _extractionHealth.asStateFlow()

    val settings: StateFlow<NovaSettings> = store.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), NovaSettings()
    )

    /**
     * Null means DataStore has not answered yet. The first-run route must wait
     * for a real value so completed users never see an onboarding flash.
     */
    val setupGuideCompleted: StateFlow<Boolean?> = store.settings
        .map { it.setupGuideCompleted }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bookmarks: StateFlow<List<Bookmark>> = store.bookmarks.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    /** Editable new-tab pins (add / rename / reorder / remove). */
    val shortcuts: StateFlow<List<Shortcut>> = store.shortcuts.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    /** Published local bytes owned by NOVA, including Vault rows. */
    val storageUsedBytes: StateFlow<Long> = repository.observeAll()
        .map { tasks -> tasks.filter { it.status == DownloadStatus.COMPLETED } }
        .distinctUntilChanged()
        .map { completed -> storedBytesOf(completed) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun setSecureDns(value: Boolean) = viewModelScope.launch { store.setSecureDnsEnabled(value) }
    fun setAllowLocalNetwork(value: Boolean) =
        viewModelScope.launch { store.setAllowLocalNetwork(value) }
    fun setWifiOnly(value: Boolean) = viewModelScope.launch { store.setWifiOnly(value) }
    fun setConcurrency(value: Int) = viewModelScope.launch { store.setConcurrency(value) }
    fun setNewpipeExtractorEnabled(value: Boolean) =
        viewModelScope.launch { store.setNewpipeExtractorEnabled(value) }
    fun setSiteParsersEnabled(value: Boolean) =
        viewModelScope.launch { store.setSiteParsersEnabled(value) }
    fun setProgressNotifications(value: Boolean) =
        viewModelScope.launch { store.setProgressNotifications(value) }
    fun setCompletionNotifications(value: Boolean) =
        viewModelScope.launch { store.setCompletionNotifications(value) }
    fun setDesktopMode(value: Boolean) = viewModelScope.launch { store.setDesktopMode(value) }
    fun setAdBlockEnabled(value: Boolean) = viewModelScope.launch { store.setAdBlockEnabled(value) }
    fun setSearchEngine(value: String) = viewModelScope.launch { store.setSearchEngine(value) }
    fun setFailedNotifications(value: Boolean) =
        viewModelScope.launch { store.setFailedNotifications(value) }
    fun setQuietNotifications(value: Boolean) =
        viewModelScope.launch { store.setQuietNotifications(value) }
    fun setThemeMode(mode: String) = viewModelScope.launch { store.setThemeMode(mode) }
    fun setFontScale(scale: Float) = viewModelScope.launch { store.setFontScale(scale) }
    fun setBrowserFabPosition(onLeft: Boolean, yFraction: Float) =
        viewModelScope.launch { store.setBrowserFabPosition(onLeft, yFraction) }
    fun setSetupGuideCompleted(completed: Boolean = true) =
        viewModelScope.launch { store.setSetupGuideCompleted(completed) }

    fun setCustomDownloadTreeUri(uri: String?) =
        viewModelScope.launch { store.setCustomDownloadTreeUri(uri) }

    fun setYtDlpEnabled(value: Boolean) =
        viewModelScope.launch { store.setYtDlpEnabled(value) }

    fun setCobaltEnabled(value: Boolean) =
        viewModelScope.launch { store.setCobaltEnabled(value) }

    fun setCobaltConfig(endpointUrl: String, apiKey: String, enabled: Boolean? = null) =
        viewModelScope.launch { store.setCobaltConfig(endpointUrl, apiKey, enabled) }

    fun refreshYtDlpVersion() {
        if (!ytDlpGateway.isAvailable) return
        viewModelScope.launch {
            val currentVersion = ytDlpGateway.version()
            if (!currentVersion.isNullOrBlank()) {
                _ytDlpStatus.value = _ytDlpStatus.value.copy(version = currentVersion)
            }
        }
    }

    fun updateYtDlp() {
        if (!ytDlpGateway.isAvailable || _ytDlpStatus.value.updating) return
        _ytDlpStatus.value = _ytDlpStatus.value.copy(updating = true, message = null)
        viewModelScope.launch {
            val result = ytDlpGateway.updateStable()
            _ytDlpStatus.value = when (result) {
                is YtDlpUpdateResult.Updated -> YtDlpStatusUi(
                    version = result.version.ifBlank { _ytDlpStatus.value.version },
                    updating = false,
                    message = if (result.version.isNotBlank()) "Updated to ${result.version}" else "Updated yt-dlp"
                )
                is YtDlpUpdateResult.AlreadyUpToDate -> YtDlpStatusUi(
                    version = result.version.ifBlank { _ytDlpStatus.value.version },
                    updating = false,
                    message = if (result.version.isNotBlank()) "Up to date (${result.version})" else "Already up to date"
                )
                YtDlpUpdateResult.Unavailable -> YtDlpStatusUi(
                    updating = false,
                    message = "yt-dlp unavailable in this build"
                )
                is YtDlpUpdateResult.Failed -> YtDlpStatusUi(
                    version = _ytDlpStatus.value.version,
                    updating = false,
                    message = result.reason
                )
            }
        }
    }

    fun checkExtractionHealth() {
        if (_extractionHealth.value.checking) return
        _extractionHealth.value = ExtractionHealthUi(checking = true)
        viewModelScope.launch {
            val newPipePart = when (val status = extractorHealthCheck?.check(force = true)) {
                is ExtractorHealthCheck.Status.UpToDate -> "NewPipe ${status.version} (up to date)"
                is ExtractorHealthCheck.Status.UpdateAvailable ->
                    "NewPipe ${status.pinned} (latest ${status.latest} available)"
                is ExtractorHealthCheck.Status.Cached -> "NewPipe ${ExtractorHealthCheck.PINNED}"
                ExtractorHealthCheck.Status.CheckFailed, null -> "NewPipe ${ExtractorHealthCheck.PINNED}"
            }
            val ytPart = if (ytDlpGateway.isAvailable) {
                val diag = ytDlpGateway.runDiagnostics()
                if (diag != null && diag.version.isNotBlank()) {
                    _ytDlpStatus.value = _ytDlpStatus.value.copy(version = diag.version)
                }
                diag?.detail?.takeIf { it.isNotBlank() }
            } else null

            val combined = listOfNotNull(newPipePart, ytPart).joinToString(" · ")
            _extractionHealth.value = ExtractionHealthUi(checking = false, summary = combined)
        }
    }

    fun isBookmarked(url: String): Boolean = bookmarks.value.any { it.url == url }

    fun toggleBookmark(url: String, title: String) {
        viewModelScope.launch {
            val current = store.bookmarks.first()
            val updated = if (current.any { it.url == url }) {
                current.filterNot { it.url == url }
            } else {
                current + Bookmark(url = url, title = title.ifBlank { url })
            }
            store.setBookmarks(updated)
        }
    }

    fun removeBookmark(url: String) {
        viewModelScope.launch {
            val current = store.bookmarks.first()
            store.setBookmarks(current.filterNot { it.url == url })
        }
    }

    // --- Editable new-tab pins --------------------------------------------

    /** Adds a tile. A URL that is already pinned is a no-op, not a duplicate. */
    fun addShortcut(url: String, title: String) {
        val safe = url.trim()
        if (safe.isBlank()) return
        viewModelScope.launch {
            val current = store.shortcuts.first()
            if (current.any { it.url == safe }) return@launch
            store.setShortcuts(
                current + Shortcut(
                    id = "$safe-${System.currentTimeMillis()}",
                    url = safe,
                    title = title.ifBlank { safe }
                )
            )
        }
    }

    fun renameShortcut(id: String, title: String) {
        val clean = title.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            store.setShortcuts(
                store.shortcuts.first().map { if (it.id == id) it.copy(title = clean) else it }
            )
        }
    }

    fun removeShortcut(id: String) {
        viewModelScope.launch {
            store.setShortcuts(store.shortcuts.first().filterNot { it.id == id })
        }
    }

    /**
     * Moves a pin one slot earlier or later. Reordering is a list edit so the
     * stored order *is* the display order — no separate rank column to drift.
     */
    fun moveShortcut(id: String, offset: Int) {
        viewModelScope.launch {
            val current = store.shortcuts.first()
            val index = current.indexOfFirst { it.id == id }
            val target = index + offset
            if (index < 0 || target !in current.indices) return@launch
            val mutable = current.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(target, item)
            store.setShortcuts(mutable)
        }
    }
}
