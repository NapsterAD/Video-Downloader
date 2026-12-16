package com.nova.downloader.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.core.datastore.PlaybackPositions
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.toLibraryItem
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.core.vault.VaultSessionState
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.engine.downloader.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Thin bridge between the player screen and the persisted preview positions
 * (docs/SNAPTUBE_SNIFFER_DECODE.md, adoptable 2). The screen stays free of
 * storage concerns: it asks "where did this stream stop?" before a preview
 * starts and reports the live position while it plays.
 *
 * Store failures are silent by design — resume is a UX nicety, never
 * something worth failing playback over. [positionFor] answers 0 (start
 * over) when nothing was saved or the store is unreadable.
 *
 * Vault playback is registered here too: the Media3 data source is built on
 * the playback thread and cannot suspend to read Room, so the screen records
 * the ciphertext path + plaintext length in [VaultSession] immediately before
 * it sets the opaque media item.
 *
 * The public Library queue is projected from completed downloads so the
 * player's previous/next controls and "Up next" list share the Library's
 * source of truth. Vaulted rows never enter this queue: private media must
 * not appear in the chrome of a public item.
 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val positions: PlaybackPositions,
    private val vaultSession: VaultSession,
    repository: DownloadRepository
) : ViewModel() {

    /** Live Vault lock state so encrypted playback can distinguish a lock from a decode error. */
    val vaultState: StateFlow<VaultSessionState> = vaultSession.state

    /** Completed, non-vaulted rows in the same recent-first order as Library. */
    val queue: StateFlow<List<LibraryItem>> = repository.observeCompleted()
        .map { tasks ->
            tasks.filterNot { it.vaulted }
                .sortedByDescending { it.updatedAt }
                .map { it.toLibraryItem() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /** Last saved position for [url] in milliseconds, 0 when none exists. */
    suspend fun resumePositionFor(url: String): Long =
        runCatching { positions.positionFor(url) }.getOrDefault(0L)

    /** Persists the live position for [url]; failures are silent. */
    suspend fun saveResumePosition(url: String, positionMs: Long) {
        runCatching { positions.save(url, positionMs) }
    }

    /**
     * Hands the ciphertext details to [VaultSession] before the opaque media
     * item is set. False when the vault is locked, the file is gone, or the
     * record has no plaintext length; the player then shows its error state.
     */
    fun registerVaultPlayback(item: LibraryItem): Boolean {
        if (!item.isEncryptedVaultItem || item.plaintextSize <= 0L) return false
        val ciphertext = runCatching { File(item.localPath).canonicalFile }.getOrNull()
            ?: return false
        return vaultSession.registerPlayback(
            taskId = item.id,
            ciphertext = ciphertext,
            aad = VaultFileAad.forFile(item.id),
            plaintextLength = item.plaintextSize
        )
    }

    /** Stops trusting the current entry; the source closes on its own close(). */
    fun clearVaultPlayback() {
        vaultSession.clearPlayback()
    }
}
