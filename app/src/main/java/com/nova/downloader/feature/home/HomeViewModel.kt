package com.nova.downloader.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.engine.downloader.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Home only needs the live queue: one card for the transfer that is running
 * (or the queue head while paused), plus a count of what is waiting behind it.
 */
data class HomeUiState(
    val active: List<DownloadTask> = emptyList(),
    val queued: Int = 0
)

/**
 * Home is a projection of the same Room-backed repository the Downloads
 * screen reads — no second source of truth and no demo feed.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: DownloadRepository
) : ViewModel() {

    val state: StateFlow<HomeUiState> = repository.observeAll()
        .map { all ->
            HomeUiState(
                active = all.filter { it.isActive && !it.vaulted },
                // RETRY_WAIT is still queued work (waiting out its backoff) —
                // the DAO's pending() query counts it the same way.
                queued = all.count {
                    !it.vaulted && (it.status == DownloadStatus.QUEUED ||
                        it.status == DownloadStatus.RETRY_WAIT)
                }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}
