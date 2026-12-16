package com.nova.downloader.core.vault

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * Snapshot of the persistent 6-digit PIN wrong-attempt backoff state.
 */
data class VaultPinLockoutStatus(
    val failedAttempts: Int = 0,
    val lockedUntilMillis: Long = 0L,
    val remainingCooldownMillis: Long = 0L,
    val attemptsUntilNextWait: Int = FREE_ATTEMPTS_BEFORE_WAIT,
    val requiresEscalatedRecovery: Boolean = false,
    val attemptsRemainingBeforeEscalation: Int = MAX_ATTEMPTS_BEFORE_RECOVERY
) {
    val isLockedOut: Boolean get() = requiresEscalatedRecovery || remainingCooldownMillis > 0L

    companion object {
        const val FREE_ATTEMPTS_BEFORE_WAIT = 5
        const val MAX_ATTEMPTS_BEFORE_RECOVERY = 10
    }
}

/**
 * Persistent wrong-PIN rate limiter stored in `noBackupFilesDir/vault`.
 *
 * Escalation schedule:
 *  - Attempts 1..4 failed: no cooldown (`remainingCooldownMillis = 0`), decrements remaining count
 *  - Attempts 5..6 failed: 30s cooldown
 *  - Attempts 7..8 failed: 60s cooldown
 *  - Attempt 9 failed: 5m cooldown
 *  - Attempt 10+ failed: PIN keypad hard-locked (`requiresEscalatedRecovery = true`);
 *    user must unlock & reset PIN via L1 (System Lock) or L2 (160-bit Recovery Code).
 */
interface VaultPinLockout {
    fun status(): VaultPinLockoutStatus
    fun recordFailure(): VaultPinLockoutStatus
    fun recordSuccess()
    fun clear()
}

class FileVaultPinLockout(
    private val file: File,
    private val nowMillis: () -> Long = System::currentTimeMillis
) : VaultPinLockout {

    @Synchronized
    override fun status(): VaultPinLockoutStatus = toStatus(readState(), nowMillis())

    @Synchronized
    override fun recordFailure(): VaultPinLockoutStatus {
        val now = nowMillis()
        val current = readState()
        val failures = (current.failedAttempts + 1).coerceAtLeast(1)
        val escalated = failures >= VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY
        val cooldown = if (escalated) 0L else cooldownForFailures(failures)
        val anchor = maxOf(now, current.lastFailureMillis)
        val lockedUntil = if (cooldown > 0L) anchor + cooldown else 0L
        val next = PersistedState(
            failedAttempts = failures,
            lockedUntilMillis = lockedUntil,
            lastFailureMillis = anchor,
            cooldownDurationMillis = cooldown
        )
        writeState(next)
        return toStatus(next, now)
    }

    @Synchronized
    override fun recordSuccess() {
        clear()
    }

    @Synchronized
    override fun clear() {
        runCatching {
            file.delete()
            File(file.parentFile, "${file.name}.tmp").delete()
        }
    }

    private data class PersistedState(
        val failedAttempts: Int = 0,
        val lockedUntilMillis: Long = 0L,
        val lastFailureMillis: Long = 0L,
        val cooldownDurationMillis: Long = 0L
    )

    private fun toStatus(state: PersistedState, now: Long): VaultPinLockoutStatus {
        if (state.failedAttempts <= 0) {
            return VaultPinLockoutStatus(
                failedAttempts = 0,
                lockedUntilMillis = 0L,
                remainingCooldownMillis = 0L,
                attemptsUntilNextWait = VaultPinLockoutStatus.FREE_ATTEMPTS_BEFORE_WAIT,
                requiresEscalatedRecovery = false,
                attemptsRemainingBeforeEscalation = VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY
            )
        }
        val escalated = state.failedAttempts >= VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY
        val remaining = when {
            escalated -> 0L
            state.lockedUntilMillis <= 0L -> 0L
            // Guard against wall-clock rollback shortening an active lockout window.
            now < state.lastFailureMillis -> state.cooldownDurationMillis.coerceAtLeast(0L)
            else -> (state.lockedUntilMillis - now).coerceAtLeast(0L)
        }
        val untilWait = if (state.failedAttempts < VaultPinLockoutStatus.FREE_ATTEMPTS_BEFORE_WAIT) {
            VaultPinLockoutStatus.FREE_ATTEMPTS_BEFORE_WAIT - state.failedAttempts
        } else {
            1
        }
        val remainingBeforeEscalation =
            (VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY - state.failedAttempts)
                .coerceAtLeast(0)
        return VaultPinLockoutStatus(
            failedAttempts = state.failedAttempts,
            lockedUntilMillis = if (remaining > 0L) state.lockedUntilMillis else 0L,
            remainingCooldownMillis = remaining,
            attemptsUntilNextWait = untilWait,
            requiresEscalatedRecovery = escalated,
            attemptsRemainingBeforeEscalation = remainingBeforeEscalation
        )
    }

    private fun readState(): PersistedState {
        if (!file.isFile) return PersistedState()
        return runCatching {
            val props = Properties()
            file.inputStream().use(props::load)
            PersistedState(
                failedAttempts = props.getProperty(KEY_FAILURES)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                lockedUntilMillis = props.getProperty(KEY_LOCKED_UNTIL)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                lastFailureMillis = props.getProperty(KEY_LAST_FAILURE)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                cooldownDurationMillis = props.getProperty(KEY_COOLDOWN)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            )
        }.getOrDefault(PersistedState())
    }

    private fun writeState(state: PersistedState) {
        val parent = file.parentFile ?: return
        if (!parent.exists() && !parent.mkdirs()) return
        val temp = File(parent, "${file.name}.tmp")
        runCatching {
            FileOutputStream(temp).use { output ->
                Properties().apply {
                    setProperty(KEY_FAILURES, state.failedAttempts.toString())
                    setProperty(KEY_LOCKED_UNTIL, state.lockedUntilMillis.toString())
                    setProperty(KEY_LAST_FAILURE, state.lastFailureMillis.toString())
                    setProperty(KEY_COOLDOWN, state.cooldownDurationMillis.toString())
                }.store(output, null)
                output.fd.sync()
            }
            moveAtomically(temp, file)
        }.onFailure {
            temp.delete()
        }
    }

    private fun moveAtomically(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    companion object {
        private const val KEY_FAILURES = "failures"
        private const val KEY_LOCKED_UNTIL = "locked_until"
        private const val KEY_LAST_FAILURE = "last_failure"
        private const val KEY_COOLDOWN = "cooldown"

        fun cooldownForFailures(failures: Int): Long = when {
            failures < VaultPinLockoutStatus.FREE_ATTEMPTS_BEFORE_WAIT -> 0L
            failures <= 6 -> 30_000L
            failures <= 8 -> 60_000L
            failures < VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY -> 300_000L
            else -> 0L
        }
    }
}
