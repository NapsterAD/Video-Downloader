package com.nova.downloader.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.common.storedBytesOf
import com.nova.downloader.core.datastore.NovaSettings
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.core.model.DownloadFilter
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.DownloadController
import com.nova.downloader.engine.downloader.DownloadRepository
import com.nova.downloader.engine.downloader.RefreshOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Thin MVVM layer over the persistent engine. No demo state.
 *
 * New downloads are *not* enqueued here: the browser → options-sheet flow
 * hands tasks straight to the [DownloadController] seam via
 * NovaSharedViewModel.startDownload. This view model only exposes what the
 * downloads screen itself drives: the running-transfer controls and the
 * active filter.
 */
@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val coordinator: DownloadController,
    private val settings: SettingsDataStore? = null
) : ViewModel() {

    val tasks: Flow<List<DownloadTask>> = repository.observeAll().map { tasks ->
        tasks.filter { it.visibleInDownloads && !it.vaulted }
    }

    /**
     * Published local bytes owned by NOVA, including Vault rows. Same source
     * and file-length fallback as the Settings storage card, so the Downloads
     * strip and Settings can never disagree.
     */
    val storedBytes: StateFlow<Long> = repository.observeAll()
        .map { tasks -> tasks.filter { it.status == DownloadStatus.COMPLETED } }
        .distinctUntilChanged()
        .map { completed -> storedBytesOf(completed) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /**
     * Tasks grouped by the page they came from — the batch a user actually
     * started. Rows from a batch download share `pageUrl`, so the queue can
     * report one aggregate progress line instead of N unrelated rows.
     *
     * Only real batches are emitted (two or more tasks from one page); single
     * downloads stay plain rows.
     */
    val batches: StateFlow<List<DownloadBatch>> = tasks
        .map { all -> DownloadBatch.group(all) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Real engine slot count from SettingsDataStore (coerced to 1..2 there).
     * The dashboard renders this — never a decorative "8x" claim.
     */
    val concurrency: StateFlow<Int> = (settings?.settings ?: flowOf(NovaSettings()))
        .map { it.concurrency }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 2)

    /**
     * Wi-Fi-only lives on this screen: the Downloads surface owns transfer
     * policy, while Settings keeps only the parallel-downloads control.
     */
    val wifiOnly: StateFlow<Boolean> = (settings?.settings ?: flowOf(NovaSettings()))
        .map { it.wifiOnly }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // ALL is the honest default: opening the tab after a grab must show the
    // new task whether it is queued, running, or failed — the old ACTIVE
    // default hid QUEUED tasks entirely (found live 2026-11-20).
    private val _filter = MutableStateFlow(DownloadFilter.ALL)
    val filter: StateFlow<DownloadFilter> = _filter.asStateFlow()

    fun start() = coordinator.start()

    fun setWifiOnly(value: Boolean) {
        val store = settings ?: return
        viewModelScope.launch { store.setWifiOnly(value) }
    }

    fun setFilter(filter: DownloadFilter) {
        _filter.value = filter
    }

    fun pause(id: String) = coordinator.pause(id)
    fun resume(id: String) = coordinator.resume(id)
    fun retry(id: String) = coordinator.retry(id)
    fun cancel(id: String) = coordinator.cancel(id)
    fun remove(id: String) = coordinator.remove(id)
    fun clearFinished() = coordinator.clearFinished()

    /**
     * Retries every failed member of a batch. Eligible failures only — a
     * member that is paused, running or finished is never touched, because
     * "retry the batch" must not restart work that is already fine.
     */
    fun retryFailed(batch: DownloadBatch) {
        batch.failedMembers.forEach { coordinator.retry(it.id) }
    }

    /**
     * Expired-link recovery for a failed task. The stored URL is usually a
     * signed CDN link that has died; this re-resolves the saved source page and
     * requeues the same rendition instead of re-requesting the dead address.
     *
     * The outcome is surfaced through [refreshMessage] so the screen can say
     * what actually happened rather than a generic error.
     */
    fun refreshLink(id: String) {
        // One refresh at a time: a double tap must not re-resolve twice.
        if (_refreshing.value != null) return
        _refreshing.value = id
        viewModelScope.launch {
            val outcome = runCatching { coordinator.refreshLink(id) }
                .getOrElse { RefreshOutcome.Unavailable(it.message.orEmpty()) }
            _refreshMessage.value = outcome
            _refreshMessageStamp.update { it + 1 }
            _refreshing.value = null
        }
    }

    /** Task id whose link is being re-resolved, or null when idle. */
    private val _refreshing = MutableStateFlow<String?>(null)
    val refreshing: StateFlow<String?> = _refreshing.asStateFlow()

    /** One-shot result of the last refresh attempt; null when nothing to show. */
    private val _refreshMessage = MutableStateFlow<RefreshOutcome?>(null)
    val refreshMessage: StateFlow<RefreshOutcome?> = _refreshMessage.asStateFlow()

    /**
     * Per-message stamp so a repeated identical result still restarts the
     * banner's timer (same pattern as the Library extraction message).
     */
    private val _refreshMessageStamp = MutableStateFlow(0)
    val refreshMessageStamp: StateFlow<Int> = _refreshMessageStamp.asStateFlow()

    fun consumeRefreshMessage() { _refreshMessage.value = null }
}
