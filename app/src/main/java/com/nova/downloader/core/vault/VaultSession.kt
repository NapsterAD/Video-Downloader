package com.nova.downloader.core.vault

import com.google.crypto.tink.StreamingAead
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class VaultSessionState { LOCKED, UNLOCKED }

/**
 * The only place an unwrapped vault keyset lives.
 *
 * The Tink [StreamingAead] stays in memory, never on disk and never in a log.
 * [lock] drops the reference and clears every playback handle; callers must
 * stop the player before locking so a decoder does not keep reading through a
 * channel it already owns.
 *
 * Playback entries are registered by the player screen immediately before it
 * sets the media item: the Media3 data source is created on the playback
 * thread and cannot suspend to read Room.
 */
@Singleton
class VaultSession @Inject constructor() {

    data class PlaybackEntry(
        val file: File,
        val aad: ByteArray,
        val plaintextLength: Long,
        val streamingAead: StreamingAead
    )

    @Volatile
    private var streamingAead: StreamingAead? = null

    @Volatile
    private var suppressStopLockUntilMillis: Long = 0L

    private val playback = ConcurrentHashMap<String, PlaybackEntry>()

    private val _state = MutableStateFlow(VaultSessionState.LOCKED)
    val state: StateFlow<VaultSessionState> = _state.asStateFlow()

    fun unlock(aead: StreamingAead) {
        streamingAead = aead
        _state.value = VaultSessionState.UNLOCKED
    }

    fun lock() {
        // Drop the keyset before touching playback so a racing source cannot
        // start a new read with a key the session no longer owns.
        suppressStopLockUntilMillis = 0L
        streamingAead = null
        playback.clear()
        _state.value = VaultSessionState.LOCKED
    }

    /**
     * Temporarily suppresses auto-lock during an explicit system Photo Picker,
     * SAF document chooser, or OS delete consent dialog launched inside Vault.
     */
    fun suppressNextStopLock(durationMillis: Long = SYSTEM_SHEET_GRACE_MILLIS) {
        suppressStopLockUntilMillis = System.currentTimeMillis() + durationMillis
    }

    fun clearStopLockSuppression() {
        suppressStopLockUntilMillis = 0L
    }

    /** Locks on host stop unless a trusted in-vault system sheet is active. */
    fun onHostStopped(isInteractive: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (isInteractive && suppressStopLockUntilMillis > now) {
            return false
        }
        lock()
        return true
    }

    private companion object {
        const val SYSTEM_SHEET_GRACE_MILLIS: Long = 120_000L
    }

    fun isUnlocked(): Boolean = streamingAead != null

    fun currentAead(): StreamingAead? = streamingAead

    /**
     * Registers one item for the Media3 data source. Returns false when the
     * vault is locked or the ciphertext is missing, so the caller can show an
     * honest playback error instead of a black frame.
     */
    fun registerPlayback(
        taskId: String,
        ciphertext: File,
        aad: ByteArray,
        plaintextLength: Long
    ): Boolean {
        val aead = streamingAead ?: return false
        if (!ciphertext.isFile || plaintextLength < 0L) return false
        playback[taskId] = PlaybackEntry(
            file = ciphertext,
            aad = aad.copyOf(),
            plaintextLength = plaintextLength,
            streamingAead = aead
        )
        return true
    }

    fun playbackEntry(taskId: String): PlaybackEntry? = playback[taskId]

    fun clearPlayback() {
        playback.clear()
    }
}
