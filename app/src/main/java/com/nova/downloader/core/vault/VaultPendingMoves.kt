package com.nova.downloader.core.vault

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One hand-off slot between the Library and the Vault.
 *
 * A move requested from the Library can need the vault first: setup when no
 * envelope exists, or an unlock when it is locked. The Library records the
 * task id and opens the Vault; the Vault finishes the move as soon as the
 * keyset is available. A process death simply drops the pending id — the item
 * is still public, so nothing is lost.
 */
object VaultPendingMoves {

    private val _id = MutableStateFlow<String?>(null)
    val id: StateFlow<String?> = _id.asStateFlow()

    fun set(taskId: String) {
        _id.value = taskId
    }

    fun clear(taskId: String) {
        if (_id.value == taskId) _id.value = null
    }

    fun clearAll() {
        _id.value = null
    }

    fun peek(): String? = _id.value
}
