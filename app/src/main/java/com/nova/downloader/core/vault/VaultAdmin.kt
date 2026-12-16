package com.nova.downloader.core.vault

import android.graphics.Bitmap
import android.net.Uri
import java.io.InputStream
import java.io.OutputStream

/**
 * Lifecycle of the encrypted vault, derived from `envelope.v1` on disk and the
 * Room rows. A DataStore flag is never authoritative.
 */
enum class VaultState {
    /** No envelope and no legacy plaintext items: setup is offered. */
    UNINITIALIZED,

    /** A readable envelope exists. The session may still be locked. */
    READY,

    /** An envelope exists but cannot be parsed or validated. Never re-create. */
    BROKEN
}

/**
 * How an initialized vault's primary daily lock is secured.
 */
enum class VaultAuthMode {
    NONE,
    PIN_V2,
    DEVICE_CREDENTIAL_V1
}

data class VaultStatus(
    val state: VaultState,
    /**
     * Vaulted rows still in the frozen PLAIN_V1 format. Non-zero during the
     * V1 upgrade until the migration completes; they stay readable.
     */
    val legacyPlainCount: Int = 0,
    val authMode: VaultAuthMode = VaultAuthMode.NONE,
    /** True when the vault envelope carries a parallel L1 OS system-lock recovery slot. */
    val hasL1SystemLock: Boolean = false
)

enum class VaultFailureReason {
    NO_SECURE_LOCK,
    KEYSTORE_UNAVAILABLE,
    ALREADY_SET_UP,
    BROKEN,
    IO,
    /** Regeneration or upgrade needs the vault session unlocked. */
    LOCKED,
    INVALID_PIN,
    PIN_REQUIRED
}

sealed interface VaultSetupResult {
    /** Setup succeeded. [recoveryCode] is display-once and never stored. */
    data class Created(val recoveryCode: String) : VaultSetupResult
    data class Failed(val reason: VaultFailureReason) : VaultSetupResult
}

sealed interface VaultUnlockResult {
    /**
     * The session holds the keyset. [repairedKeystore] is true when the
     * recovery code was used and a fresh Keystore slot was written back.
     */
    data class Unlocked(val repairedKeystore: Boolean = false) : VaultUnlockResult

    /** The Keystore key is gone or invalid; ask for the recovery code. */
    data object NeedsRecoveryCode : VaultUnlockResult

    /** The typed code did not authenticate the envelope. */
    data object WrongRecoveryCode : VaultUnlockResult

    data class WrongPin(
        val failedAttempts: Int,
        val remainingCooldownMillis: Long,
        val attemptsUntilNextWait: Int
    ) : VaultUnlockResult

    data class LockedOut(
        val remainingCooldownMillis: Long,
        val failedAttempts: Int
    ) : VaultUnlockResult

    /** Reached [VaultPinLockout.MAX_ATTEMPTS_BEFORE_RECOVERY]; PIN pad stays locked until L1/L2 recovery. */
    data object RequiresEscalatedRecovery : VaultUnlockResult

    /** L1 system-lock slot is missing, unauthenticated, or invalidated by a screen-lock change. */
    data object L1Unavailable : VaultUnlockResult

    data object InvalidPinFormat : VaultUnlockResult

    data class Failed(val reason: VaultFailureReason) : VaultUnlockResult
}

sealed interface VaultL1AttachResult {
    data object Attached : VaultL1AttachResult
    data object NeedsDeviceCredential : VaultL1AttachResult
    data class WrongPin(
        val failedAttempts: Int,
        val remainingCooldownMillis: Long,
        val attemptsUntilNextWait: Int
    ) : VaultL1AttachResult
    data class LockedOut(
        val remainingCooldownMillis: Long,
        val failedAttempts: Int
    ) : VaultL1AttachResult
    data object RequiresEscalatedRecovery : VaultL1AttachResult
    data class Failed(val reason: VaultFailureReason) : VaultL1AttachResult
}

sealed interface VaultBackupExportResult {
    data class Exported(val itemCount: Int, val byteCount: Long) : VaultBackupExportResult
    data class WrongPin(
        val failedAttempts: Int,
        val remainingCooldownMillis: Long,
        val attemptsUntilNextWait: Int
    ) : VaultBackupExportResult
    data class LockedOut(
        val remainingCooldownMillis: Long,
        val failedAttempts: Int
    ) : VaultBackupExportResult
    data object RequiresEscalatedRecovery : VaultBackupExportResult
    data class Failed(val reason: VaultFailureReason) : VaultBackupExportResult
}

sealed interface VaultBackupRestoreResult {
    data class Restored(
        val itemCount: Int,
        val attachedL1SystemLock: Boolean = false
    ) : VaultBackupRestoreResult
    data object WrongRecoveryCode : VaultBackupRestoreResult
    data object CorruptOrIncompatible : VaultBackupRestoreResult
    data object InvalidPinFormat : VaultBackupRestoreResult
    data class Failed(val reason: VaultFailureReason) : VaultBackupRestoreResult
}

enum class VaultImportItemStatus {
    ADDED,
    SKIPPED_DUPLICATE,
    FAILED,
    CANCELED
}

data class VaultImportItemOutcome(
    val uri: Uri,
    val displayName: String,
    val status: VaultImportItemStatus,
    val taskId: String? = null,
    val mimeType: String? = null
)

data class VaultGalleryImportProgress(
    val currentIndex: Int,
    val totalItems: Int,
    val currentFileName: String,
    val currentBytesRead: Long,
    val currentTotalBytes: Long,
    val doneCount: Int,
    val skippedCount: Int,
    val failedCount: Int
)

data class VaultGalleryImportResult(
    val imported: Int,
    val skipped: Int = 0,
    val failed: Int,
    val canceled: Boolean = false,
    val insufficientSpace: Boolean = false,
    val requiredBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val itemOutcomes: List<VaultImportItemOutcome> = emptyList()
) {
    val committedItems: List<VaultImportItemOutcome>
        get() = itemOutcomes.filter { it.status == VaultImportItemStatus.ADDED }
}

sealed interface VaultPinChangeResult {
    data object Changed : VaultPinChangeResult
    data class WrongCurrentPin(
        val failedAttempts: Int,
        val remainingCooldownMillis: Long,
        val attemptsUntilNextWait: Int
    ) : VaultPinChangeResult
    data class LockedOut(
        val remainingCooldownMillis: Long,
        val failedAttempts: Int
    ) : VaultPinChangeResult
    data object NeedsRecoveryCode : VaultPinChangeResult
    data class Failed(val reason: VaultFailureReason) : VaultPinChangeResult
}

/** Result of checking or replacing the recovery secret. */
sealed interface VaultRecoveryResult {
    /** The supplied code opens the recovery slot; the envelope was not changed. */
    data object Verified : VaultRecoveryResult

    /** The supplied code did not authenticate the envelope. */
    data object WrongCode : VaultRecoveryResult

    /** The supplied 6-digit PIN was wrong when authorizing a recovery reset. */
    data class WrongPin(
        val failedAttempts: Int,
        val remainingCooldownMillis: Long,
        val attemptsUntilNextWait: Int
    ) : VaultRecoveryResult

    /** Too many failed PIN guesses; cooldown is active. */
    data class LockedOut(val remainingCooldownMillis: Long) : VaultRecoveryResult

    /**
     * A new display-once code was written. The old code no longer opens the
     * vault; media and the Keystore slot were not re-encrypted.
     */
    data class Replaced(val recoveryCode: String) : VaultRecoveryResult

    data class Failed(val reason: VaultFailureReason) : VaultRecoveryResult
}

data class VaultMigrationResult(
    val migrated: Int,
    val failed: Int,
    val remaining: Int
) {
    val isComplete: Boolean get() = remaining == 0 && failed == 0
}

/**
 * Setup, unlock and migration surface for the vault UI. Separate from
 * [VaultRepository] so the Library's move/restore path depends only on the
 * operation results it actually uses.
 */
interface VaultAdmin {

    suspend fun status(): VaultStatus

    /** Returns the persistent wrong-PIN cooldown state. */
    suspend fun pinLockoutStatus(): VaultPinLockoutStatus

    /** Creates a v1 device-credential envelope, verifies both slots, and unlocks the session. */
    suspend fun setUpVault(): VaultSetupResult

    /**
     * Creates a v2 6-digit PIN + hardware Keystore envelope, verifies both
     * slots, and unlocks the session. Works even when no system lock screen
     * is configured. The caller owns and must wipe [pin].
     */
    suspend fun setUpVaultWithPin(pin: CharArray): VaultSetupResult

    /** Unwraps a v1 vault with the auth-bound Keystore key. */
    suspend fun unlockWithKeystore(): VaultUnlockResult

    /**
     * Unwraps a v2 vault with the 6-digit [pin] + hardware Keystore key,
     * enforcing persistent wrong-attempt backoff. Caller owns and clears [pin].
     */
    suspend fun unlockWithPin(pin: CharArray): VaultUnlockResult

    /**
     * Unwraps with the generated code (hyphens/spaces tolerated). For v1
     * vaults, replaces an unusable Keystore slot with a fresh key.
     */
    suspend fun unlockWithRecoveryCode(code: CharArray): VaultUnlockResult

    /**
     * Unwraps a v2 vault using [code], binds a fresh [newPin] + Keystore slot,
     * clears any PIN lockout, and unlocks the session. Caller owns and wipes
     * both arrays.
     */
    suspend fun unlockWithRecoveryAndResetPin(
        code: CharArray,
        newPin: CharArray
    ): VaultUnlockResult

    /**
     * Rotates the 6-digit PIN on a v2 vault while keeping media and the
     * recovery code intact. Caller owns and clears both PIN arrays.
     */
    suspend fun changePin(currentPin: CharArray, newPin: CharArray): VaultPinChangeResult

    /**
     * Upgrades an unlocked v1 device-credential vault to v2 6-digit PIN +
     * Keystore without re-encrypting media. Returns the new recovery code.
     */
    suspend fun upgradeCredentialVaultToPin(newPin: CharArray): VaultSetupResult

    /**
     * Proves the typed recovery code against the envelope without unlocking or
     * changing anything. The caller owns and must clear [code].
     */
    suspend fun verifyRecoveryCode(code: CharArray): VaultRecoveryResult

    /**
     * Rewraps the existing keyset with a fresh display-once code on v1 vaults.
     */
    suspend fun regenerateRecoveryCode(): VaultRecoveryResult

    /**
     * Rewraps the existing keyset with a fresh display-once code on v2 PIN
     * vaults after confirming [pin]. Caller owns and clears [pin].
     */
    suspend fun regenerateRecoveryCodeWithPin(pin: CharArray): VaultRecoveryResult

    /** Drops the keyset and every playback handle. Safe to call repeatedly. */
    fun lock()

    fun isUnlocked(): Boolean

    /**
     * Encrypts every legacy PLAIN_V1 item in place (same task id, same title),
     * one file per transaction. Requires an unlocked session.
     */
    suspend fun migrateLegacyItems(
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): VaultMigrationResult

    /**
     * Deletes the encrypted envelope and payload after a BROKEN state, and the
     * ENC_V1 rows that can no longer be read. Legacy PLAIN_V1 rows and their
     * files are left untouched.
     */
    suspend fun resetEncryptedVault(): Boolean

    /**
     * Unwraps a v3 vault via the parallel L1 OS system-lock slot after recent
     * device credential confirmation, binds [newPin] + hardware slots, resets
     * wrong-PIN counters, and unlocks the session.
     */
    suspend fun unlockWithL1AndResetPin(newPin: CharArray): VaultUnlockResult

    /** Attaches the parallel L1 OS system-lock recovery slot after verifying [pin]. */
    suspend fun attachL1WithPin(pin: CharArray): VaultL1AttachResult

    /**
     * Writes a zero-knowledge `NOVABAK1` encrypted bundle to [output] after
     * confirming [pin]. Only ciphertext (recovery header, encrypted manifest,
     * and raw `.nova` files) leaves the device.
     */
    suspend fun exportEncryptedBackup(output: OutputStream, pin: CharArray): VaultBackupExportResult

    /**
     * Restores an entire vault from a `NOVABAK1` bundle [input] using the L2
     * [recoveryCode] and binds a fresh 6-digit [newPin] + local hardware keys.
     */
    suspend fun restoreEncryptedBackup(
        input: InputStream,
        recoveryCode: CharArray,
        newPin: CharArray
    ): VaultBackupRestoreResult

    /**
     * Imports user-selected photos/videos from [uris] directly into the unlocked
     * encrypted vault (`ENC_V1`) without creating plaintext temp files. Original
     * gallery items remain untouched until an explicit post-commit user delete.
     */
    suspend fun importGalleryMedia(
        uris: List<Uri>,
        onProgress: (VaultGalleryImportProgress) -> Unit = {},
        isCanceled: () -> Boolean = { false }
    ): VaultGalleryImportResult

    /**
     * Decodes an in-memory thumbnail directly from the encrypted `.nova` stream
     * without touching `MediaStore` thumbnail APIs or disk.
     */
    suspend fun loadThumbnailBitmap(
        taskId: String,
        maxDimensionPx: Int = DEFAULT_THUMB_DIMENSION_PX
    ): Bitmap?

    /**
     * Decrypts up to [maxBytes] of an encrypted/vaulted item strictly into
     * process memory for in-app photo viewing without writing plaintext to disk.
     */
    suspend fun readDecryptedBytes(
        taskId: String,
        maxBytes: Int = MAX_IN_MEMORY_PREVIEW_BYTES
    ): ByteArray?

    /**
     * Resolves encrypted per-item metadata (title, original file name, URLs) for
     * `ENC_V1` rows when the session is unlocked, returning [tasks] unchanged
     * while locked.
     */
    suspend fun decryptTaskMetadata(
        tasks: List<com.nova.downloader.core.model.DownloadTask>
    ): List<com.nova.downloader.core.model.DownloadTask> = tasks

    companion object {
        const val MAX_IN_MEMORY_PREVIEW_BYTES: Int = 48 * 1024 * 1024
        const val DEFAULT_THUMB_DIMENSION_PX: Int = 192
    }
}
