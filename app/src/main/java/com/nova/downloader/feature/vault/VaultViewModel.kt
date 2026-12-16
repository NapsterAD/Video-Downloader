package com.nova.downloader.feature.vault

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nova.downloader.R
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.core.vault.VaultAdmin
import com.nova.downloader.core.vault.VaultBackupExportResult
import com.nova.downloader.core.vault.VaultBackupRestoreResult
import com.nova.downloader.core.vault.VaultFailureReason
import com.nova.downloader.core.vault.VaultGalleryImportProgress
import com.nova.downloader.core.vault.VaultGalleryImportResult
import com.nova.downloader.core.vault.VaultL1AttachResult
import com.nova.downloader.core.vault.VaultMigrationResult
import com.nova.downloader.core.vault.VaultPendingMoves
import com.nova.downloader.core.vault.VaultPinChangeResult
import com.nova.downloader.core.vault.VaultPinLockoutStatus
import com.nova.downloader.core.vault.VaultRecoveryResult
import com.nova.downloader.core.vault.VaultRepository
import com.nova.downloader.core.vault.VaultResult
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.core.vault.VaultSessionState
import com.nova.downloader.core.vault.VaultSetupResult
import com.nova.downloader.core.vault.VaultState
import com.nova.downloader.core.vault.VaultStatus
import com.nova.downloader.core.vault.VaultUnlockResult
import com.nova.downloader.engine.downloader.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.ceil

/** Outcome of checking a typed recovery code from the unlocked Vault screen. */
enum class VaultRecoveryCheck { VERIFIED, WRONG, FAILED }

/** Progress line shown while legacy PLAIN_V1 rows are encrypted in place. */
data class VaultMigrationUi(
    val done: Int,
    val total: Int,
    val running: Boolean,
    val failed: Int = 0
)

/** Live feedback shown in the PIN unlock / change / recovery-authorize UI. */
data class VaultPinFeedback(
    val wrongAttempts: Int = 0,
    val attemptsUntilWait: Int = 0,
    val lockoutSecondsRemaining: Int = 0,
    val requiresEscalatedRecovery: Boolean = false,
    val attemptsRemainingBeforeEscalation: Int = VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY
) {
    val hasError: Boolean
        get() = wrongAttempts > 0 || lockoutSecondsRemaining > 0 || requiresEscalatedRecovery
}

/** Result of an in-vault PIN rotation, L1 attach, or backup PIN verification. */
enum class VaultPinActionOutcome {
    IDLE,
    SUCCEEDED,
    WRONG_PIN,
    LOCKED_OUT,
    ESCALATED_RECOVERY,
    NEEDS_RECOVERY,
    NEEDS_CREDENTIAL,
    FAILED
}

/** Decrypted image bytes held strictly in RAM for secure photo viewing. */
data class VaultImagePreview(
    val item: LibraryItem,
    val bytes: ByteArray
)

/**
 * Vault screen state: lifecycle (uninitialized / ready / broken), unlock and
 * recovery, migration progress, and the pending Library→Vault move hand-off.
 *
 * The Tink keyset lives only in [VaultSession]; this view model never receives
 * key bytes or the recovery secret, only display-once recovery text.
 */
@HiltViewModel
class VaultViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val vault: VaultRepository,
    private val admin: VaultAdmin,
    private val session: VaultSession
) : ViewModel() {

    private val _status = MutableStateFlow(VaultStatus(VaultState.UNINITIALIZED))
    val status: StateFlow<VaultStatus> = _status.asStateFlow()

    val sessionState: StateFlow<VaultSessionState> = session.state

    val items: StateFlow<List<LibraryItem>> = combine(
        repository.observeVaulted(),
        session.state
    ) { tasks, sessionState ->
        val resolved = if (sessionState == VaultSessionState.UNLOCKED) {
            admin.decryptTaskMetadata(tasks)
        } else {
            tasks
        }
        resolved.map(::toLibraryItem)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _vaultingIds = MutableStateFlow<Set<String>>(emptySet())
    val vaultingIds: StateFlow<Set<String>> = _vaultingIds.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    private val _messageStamp = MutableStateFlow(0)
    val messageStamp: StateFlow<Int> = _messageStamp.asStateFlow()

    /** Display-once recovery code from setup; null once the user confirms it. */
    private val _recoveryCode = MutableStateFlow<String?>(null)
    val recoveryCode: StateFlow<String?> = _recoveryCode.asStateFlow()

    /** True when the Keystore slot is unusable and the recovery code is needed. */
    private val _recoveryRequired = MutableStateFlow(false)
    val recoveryRequired: StateFlow<Boolean> = _recoveryRequired.asStateFlow()

    /** True after a recovery submission that did not authenticate the envelope. */
    private val _recoveryError = MutableStateFlow(false)
    val recoveryError: StateFlow<Boolean> = _recoveryError.asStateFlow()

    /** Result of a "check my saved code" action; null until the user checks. */
    private val _recoveryCheck = MutableStateFlow<VaultRecoveryCheck?>(null)
    val recoveryCheck: StateFlow<VaultRecoveryCheck?> = _recoveryCheck.asStateFlow()

    private val _migration = MutableStateFlow<VaultMigrationUi?>(null)
    val migration: StateFlow<VaultMigrationUi?> = _migration.asStateFlow()

    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    private val _pinFeedback = MutableStateFlow(VaultPinFeedback())
    val pinFeedback: StateFlow<VaultPinFeedback> = _pinFeedback.asStateFlow()

    private val _pinActionOutcome = MutableStateFlow(VaultPinActionOutcome.IDLE)
    val pinActionOutcome: StateFlow<VaultPinActionOutcome> = _pinActionOutcome.asStateFlow()

    private val _imagePreview = MutableStateFlow<VaultImagePreview?>(null)
    val imagePreview: StateFlow<VaultImagePreview?> = _imagePreview.asStateFlow()

    private val _backupError = MutableStateFlow<Int?>(null)
    val backupError: StateFlow<Int?> = _backupError.asStateFlow()

    private val _importProgress = MutableStateFlow<VaultGalleryImportProgress?>(null)
    val importProgress: StateFlow<VaultGalleryImportProgress?> = _importProgress.asStateFlow()

    private val _importResultDialog = MutableStateFlow<VaultGalleryImportResult?>(null)
    val importResultDialog: StateFlow<VaultGalleryImportResult?> = _importResultDialog.asStateFlow()

    private val _thumbnails = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val thumbnails: StateFlow<Map<String, Bitmap>> = _thumbnails.asStateFlow()

    private val importCanceled = AtomicBoolean(false)
    private val thumbnailInFlight = mutableSetOf<String>()
    private var pendingMoveRunning = false
    private var awaitingRecoveryAck = false
    private var lockoutJob: Job? = null

    init {
        viewModelScope.launch {
            loadStatus()
            refreshLockout()
            if (_status.value.state == VaultState.BROKEN) admin.lock()
        }
        viewModelScope.launch {
            session.state.collect { state ->
                loadStatus()
                if (state != VaultSessionState.UNLOCKED) {
                    clearThumbnails()
                } else if (!awaitingRecoveryAck && _recoveryCode.value == null) {
                    finishPendingMove()
                    migrateLegacyIfNeeded()
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            loadStatus()
            refreshLockout()
        }
    }

    private suspend fun loadStatus() {
        _status.value = admin.status()
    }

    private suspend fun refreshLockout() {
        val lockout = admin.pinLockoutStatus()
        updateLockoutState(
            failedAttempts = lockout.failedAttempts,
            attemptsUntilWait = if (lockout.failedAttempts > 0) lockout.attemptsUntilNextWait else 0,
            remainingMillis = lockout.remainingCooldownMillis,
            requiresEscalatedRecovery = lockout.requiresEscalatedRecovery
        )
    }

    private fun updateLockoutState(
        failedAttempts: Int,
        attemptsUntilWait: Int,
        remainingMillis: Long,
        requiresEscalatedRecovery: Boolean = failedAttempts >= VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY
    ) {
        lockoutJob?.cancel()
        lockoutJob = null
        val seconds = if (requiresEscalatedRecovery) 0 else millisToSeconds(remainingMillis)
        val remainingBeforeEscalation =
            (VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY - failedAttempts).coerceAtLeast(0)
        _pinFeedback.value = VaultPinFeedback(
            wrongAttempts = failedAttempts,
            attemptsUntilWait = if (requiresEscalatedRecovery) 0 else attemptsUntilWait,
            lockoutSecondsRemaining = seconds,
            requiresEscalatedRecovery = requiresEscalatedRecovery,
            attemptsRemainingBeforeEscalation = remainingBeforeEscalation
        )
        if (seconds > 0 && !requiresEscalatedRecovery) {
            lockoutJob = viewModelScope.launch {
                var remaining = seconds
                while (remaining > 0) {
                    delay(1_000L)
                    remaining -= 1
                    _pinFeedback.update { it.copy(lockoutSecondsRemaining = remaining) }
                }
                val latest = admin.pinLockoutStatus()
                val syncedSeconds = if (latest.requiresEscalatedRecovery) {
                    0
                } else {
                    millisToSeconds(latest.remainingCooldownMillis)
                }
                _pinFeedback.value = VaultPinFeedback(
                    wrongAttempts = latest.failedAttempts,
                    attemptsUntilWait = if (latest.failedAttempts > 0 && !latest.requiresEscalatedRecovery) {
                        latest.attemptsUntilNextWait
                    } else {
                        0
                    },
                    lockoutSecondsRemaining = syncedSeconds,
                    requiresEscalatedRecovery = latest.requiresEscalatedRecovery,
                    attemptsRemainingBeforeEscalation = latest.attemptsRemainingBeforeEscalation
                )
            }
        }
    }

    private fun millisToSeconds(millis: Long): Int =
        if (millis <= 0L) 0 else ceil(millis / 1000.0).toInt().coerceAtLeast(1)

    // ---------------------------------------------------------------------
    // Setup / unlock
    // ---------------------------------------------------------------------

    fun setUpVault() {
        if (_working.value) return
        _working.value = true
        awaitingRecoveryAck = true
        viewModelScope.launch {
            try {
                when (val result = admin.setUpVault()) {
                    is VaultSetupResult.Created -> {
                        _recoveryCode.value = result.recoveryCode
                        _recoveryRequired.value = false
                        loadStatus()
                    }
                    is VaultSetupResult.Failed -> {
                        awaitingRecoveryAck = false
                        emit(setupFailure(result.reason))
                    }
                }
            } finally {
                if (_recoveryCode.value == null) awaitingRecoveryAck = false
                _working.value = false
            }
        }
    }

    fun setUpVaultWithPin(pin: CharArray) {
        if (_working.value) {
            pin.fill('\u0000')
            return
        }
        _working.value = true
        awaitingRecoveryAck = true
        viewModelScope.launch {
            try {
                when (val result = admin.setUpVaultWithPin(pin)) {
                    is VaultSetupResult.Created -> {
                        _recoveryCode.value = result.recoveryCode
                        _recoveryRequired.value = false
                        clearPinFeedback()
                        loadStatus()
                    }
                    is VaultSetupResult.Failed -> {
                        awaitingRecoveryAck = false
                        emit(setupFailure(result.reason))
                    }
                }
            } finally {
                if (_recoveryCode.value == null) awaitingRecoveryAck = false
                pin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun unlockWithPin(pin: CharArray) {
        if (_working.value) {
            pin.fill('\u0000')
            return
        }
        _working.value = true
        viewModelScope.launch {
            try {
                when (val result = admin.unlockWithPin(pin)) {
                    is VaultUnlockResult.Unlocked -> {
                        _recoveryRequired.value = false
                        clearPinFeedback()
                        loadStatus()
                    }
                    is VaultUnlockResult.WrongPin -> updateLockoutState(
                        failedAttempts = result.failedAttempts,
                        attemptsUntilWait = result.attemptsUntilNextWait,
                        remainingMillis = result.remainingCooldownMillis
                    )
                    is VaultUnlockResult.LockedOut -> updateLockoutState(
                        failedAttempts = result.failedAttempts,
                        attemptsUntilWait = 1,
                        remainingMillis = result.remainingCooldownMillis,
                        requiresEscalatedRecovery = false
                    )
                    VaultUnlockResult.RequiresEscalatedRecovery -> updateLockoutState(
                        failedAttempts = VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY,
                        attemptsUntilWait = 0,
                        remainingMillis = 0L,
                        requiresEscalatedRecovery = true
                    )
                    VaultUnlockResult.L1Unavailable -> emit(R.string.vault_l1_unavailable)
                    VaultUnlockResult.InvalidPinFormat -> emit(R.string.vault_pin_invalid)
                    VaultUnlockResult.NeedsRecoveryCode -> _recoveryRequired.value = true
                    VaultUnlockResult.WrongRecoveryCode -> emit(R.string.vault_recovery_wrong)
                    is VaultUnlockResult.Failed -> emit(unlockFailure(result.reason))
                }
            } finally {
                pin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun unlockWithL1AndResetPin(newPin: CharArray) {
        if (_working.value) {
            newPin.fill('\u0000')
            return
        }
        _working.value = true
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                when (val result = admin.unlockWithL1AndResetPin(newPin)) {
                    is VaultUnlockResult.Unlocked -> {
                        _recoveryRequired.value = false
                        _recoveryError.value = false
                        clearPinFeedback()
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        emit(R.string.vault_pin_reset_done)
                        loadStatus()
                    }
                    VaultUnlockResult.L1Unavailable,
                    VaultUnlockResult.NeedsRecoveryCode -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.NEEDS_RECOVERY
                        _recoveryRequired.value = true
                        emit(R.string.vault_l1_unavailable)
                    }
                    VaultUnlockResult.InvalidPinFormat -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(R.string.vault_pin_invalid)
                    }
                    VaultUnlockResult.RequiresEscalatedRecovery,
                    is VaultUnlockResult.WrongPin,
                    is VaultUnlockResult.LockedOut,
                    VaultUnlockResult.WrongRecoveryCode -> Unit
                    is VaultUnlockResult.Failed -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(unlockFailure(result.reason))
                    }
                }
            } finally {
                newPin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun attachL1WithPin(pin: CharArray) {
        if (_working.value) {
            pin.fill('\u0000')
            return
        }
        _working.value = true
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                when (val result = admin.attachL1WithPin(pin)) {
                    VaultL1AttachResult.Attached -> {
                        clearPinFeedback()
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        emit(R.string.vault_l1_attached)
                        loadStatus()
                    }
                    VaultL1AttachResult.NeedsDeviceCredential -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.NEEDS_CREDENTIAL
                        emit(R.string.vault_l1_needs_credential)
                    }
                    is VaultL1AttachResult.WrongPin -> {
                        updateLockoutState(
                            result.failedAttempts,
                            result.attemptsUntilNextWait,
                            result.remainingCooldownMillis
                        )
                        _pinActionOutcome.value = VaultPinActionOutcome.WRONG_PIN
                    }
                    is VaultL1AttachResult.LockedOut -> {
                        updateLockoutState(result.failedAttempts, 1, result.remainingCooldownMillis, false)
                        _pinActionOutcome.value = VaultPinActionOutcome.LOCKED_OUT
                    }
                    VaultL1AttachResult.RequiresEscalatedRecovery -> {
                        updateLockoutState(VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY, 0, 0L, true)
                        _pinActionOutcome.value = VaultPinActionOutcome.ESCALATED_RECOVERY
                    }
                    is VaultL1AttachResult.Failed -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(setupFailure(result.reason))
                    }
                }
            } finally {
                pin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun unlockWithKeystore() {
        if (_working.value) return
        _working.value = true
        viewModelScope.launch {
            try {
                when (val result = admin.unlockWithKeystore()) {
                    is VaultUnlockResult.Unlocked -> {
                        _recoveryRequired.value = false
                        loadStatus()
                    }
                    VaultUnlockResult.NeedsRecoveryCode -> _recoveryRequired.value = true
                    VaultUnlockResult.WrongRecoveryCode -> emit(R.string.vault_recovery_wrong)
                    is VaultUnlockResult.WrongPin -> updateLockoutState(
                        result.failedAttempts,
                        result.attemptsUntilNextWait,
                        result.remainingCooldownMillis
                    )
                    is VaultUnlockResult.LockedOut -> updateLockoutState(
                        result.failedAttempts,
                        1,
                        result.remainingCooldownMillis,
                        false
                    )
                    VaultUnlockResult.RequiresEscalatedRecovery,
                    VaultUnlockResult.L1Unavailable -> Unit
                    VaultUnlockResult.InvalidPinFormat -> emit(R.string.vault_pin_invalid)
                    is VaultUnlockResult.Failed -> emit(unlockFailure(result.reason))
                }
            } finally {
                _working.value = false
            }
        }
    }

    fun unlockWithRecovery(code: CharArray) {
        if (_working.value) {
            code.fill('\u0000')
            return
        }
        _working.value = true
        _recoveryError.value = false
        viewModelScope.launch {
            try {
                when (val result = admin.unlockWithRecoveryCode(code)) {
                    is VaultUnlockResult.Unlocked -> {
                        _recoveryRequired.value = false
                        _recoveryError.value = false
                        clearPinFeedback()
                        loadStatus()
                        if (result.repairedKeystore) {
                            emit(R.string.vault_recovery_repaired)
                        }
                    }
                    VaultUnlockResult.NeedsRecoveryCode,
                    VaultUnlockResult.WrongRecoveryCode -> {
                        _recoveryRequired.value = true
                        _recoveryError.value = true
                        emit(R.string.vault_recovery_wrong)
                    }
                    is VaultUnlockResult.WrongPin,
                    is VaultUnlockResult.LockedOut,
                    VaultUnlockResult.RequiresEscalatedRecovery,
                    VaultUnlockResult.L1Unavailable,
                    VaultUnlockResult.InvalidPinFormat -> Unit
                    is VaultUnlockResult.Failed ->
                        emit(unlockFailure(result.reason))
                }
            } finally {
                code.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun unlockWithRecoveryAndResetPin(code: CharArray, newPin: CharArray) {
        if (_working.value) {
            code.fill('\u0000')
            newPin.fill('\u0000')
            return
        }
        _working.value = true
        _recoveryError.value = false
        viewModelScope.launch {
            try {
                when (val result = admin.unlockWithRecoveryAndResetPin(code, newPin)) {
                    is VaultUnlockResult.Unlocked -> {
                        _recoveryRequired.value = false
                        _recoveryError.value = false
                        clearPinFeedback()
                        emit(R.string.vault_pin_reset_done)
                        loadStatus()
                    }
                    VaultUnlockResult.NeedsRecoveryCode,
                    VaultUnlockResult.WrongRecoveryCode -> {
                        _recoveryRequired.value = true
                        _recoveryError.value = true
                        emit(R.string.vault_recovery_wrong)
                    }
                    VaultUnlockResult.InvalidPinFormat -> emit(R.string.vault_pin_invalid)
                    is VaultUnlockResult.WrongPin,
                    is VaultUnlockResult.LockedOut,
                    VaultUnlockResult.RequiresEscalatedRecovery,
                    VaultUnlockResult.L1Unavailable -> Unit
                    is VaultUnlockResult.Failed -> emit(unlockFailure(result.reason))
                }
            } finally {
                code.fill('\u0000')
                newPin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun changePin(currentPin: CharArray, newPin: CharArray) {
        if (_working.value) {
            currentPin.fill('\u0000')
            newPin.fill('\u0000')
            return
        }
        _working.value = true
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                when (val result = admin.changePin(currentPin, newPin)) {
                    VaultPinChangeResult.Changed -> {
                        clearPinFeedback()
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        emit(R.string.vault_pin_changed)
                    }
                    is VaultPinChangeResult.WrongCurrentPin -> {
                        updateLockoutState(
                            result.failedAttempts,
                            result.attemptsUntilNextWait,
                            result.remainingCooldownMillis
                        )
                        _pinActionOutcome.value = VaultPinActionOutcome.WRONG_PIN
                    }
                    is VaultPinChangeResult.LockedOut -> {
                        updateLockoutState(result.failedAttempts, 1, result.remainingCooldownMillis)
                        _pinActionOutcome.value = VaultPinActionOutcome.LOCKED_OUT
                    }
                    VaultPinChangeResult.NeedsRecoveryCode -> {
                        _recoveryRequired.value = true
                        _pinActionOutcome.value = VaultPinActionOutcome.NEEDS_RECOVERY
                    }
                    is VaultPinChangeResult.Failed -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(setupFailure(result.reason))
                    }
                }
            } finally {
                currentPin.fill('\u0000')
                newPin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun upgradeCredentialVaultToPin(newPin: CharArray) {
        if (_working.value) {
            newPin.fill('\u0000')
            return
        }
        _working.value = true
        awaitingRecoveryAck = true
        viewModelScope.launch {
            try {
                when (val result = admin.upgradeCredentialVaultToPin(newPin)) {
                    is VaultSetupResult.Created -> {
                        _recoveryCode.value = result.recoveryCode
                        _recoveryRequired.value = false
                        clearPinFeedback()
                        loadStatus()
                    }
                    is VaultSetupResult.Failed -> {
                        awaitingRecoveryAck = false
                        emit(setupFailure(result.reason))
                    }
                }
            } finally {
                if (_recoveryCode.value == null) awaitingRecoveryAck = false
                newPin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun clearPinError() {
        _pinFeedback.update { current ->
            if (current.lockoutSecondsRemaining > 0 || current.requiresEscalatedRecovery) current
            else VaultPinFeedback()
        }
        if (_pinActionOutcome.value != VaultPinActionOutcome.SUCCEEDED) {
            _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        }
    }

    fun clearBackupError() {
        _backupError.value = null
    }

    fun exportBackup(
        uri: Uri,
        contentResolver: ContentResolver,
        pin: CharArray
    ) {
        if (_working.value) {
            pin.fill('\u0000')
            return
        }
        _working.value = true
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val output = contentResolver.openOutputStream(uri, "wt")
                        ?: contentResolver.openOutputStream(uri)
                        ?: return@withContext VaultBackupExportResult.Failed(VaultFailureReason.IO)
                    output.use { stream ->
                        admin.exportEncryptedBackup(stream, pin)
                    }
                }
                when (result) {
                    is VaultBackupExportResult.Exported -> {
                        clearPinFeedback()
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        emit(R.string.vault_backup_export_done)
                    }
                    is VaultBackupExportResult.WrongPin -> {
                        updateLockoutState(
                            result.failedAttempts,
                            result.attemptsUntilNextWait,
                            result.remainingCooldownMillis
                        )
                        _pinActionOutcome.value = VaultPinActionOutcome.WRONG_PIN
                    }
                    is VaultBackupExportResult.LockedOut -> {
                        updateLockoutState(result.failedAttempts, 1, result.remainingCooldownMillis, false)
                        _pinActionOutcome.value = VaultPinActionOutcome.LOCKED_OUT
                    }
                    VaultBackupExportResult.RequiresEscalatedRecovery -> {
                        updateLockoutState(VaultPinLockoutStatus.MAX_ATTEMPTS_BEFORE_RECOVERY, 0, 0L, true)
                        _pinActionOutcome.value = VaultPinActionOutcome.ESCALATED_RECOVERY
                    }
                    is VaultBackupExportResult.Failed -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(R.string.vault_backup_export_failed)
                    }
                }
            } catch (_: Exception) {
                _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                emit(R.string.vault_backup_export_failed)
            } finally {
                pin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun restoreBackup(
        uri: Uri,
        contentResolver: ContentResolver,
        recoveryCode: CharArray,
        newPin: CharArray
    ) {
        if (_working.value) {
            recoveryCode.fill('\u0000')
            newPin.fill('\u0000')
            return
        }
        _working.value = true
        _backupError.value = null
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val input = contentResolver.openInputStream(uri)
                        ?: return@withContext VaultBackupRestoreResult.Failed(VaultFailureReason.IO)
                    input.use { stream ->
                        admin.restoreEncryptedBackup(stream, recoveryCode, newPin)
                    }
                }
                when (result) {
                    is VaultBackupRestoreResult.Restored -> {
                        clearPinFeedback()
                        _backupError.value = null
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        emit(R.string.vault_backup_restore_done)
                        loadStatus()
                    }
                    VaultBackupRestoreResult.WrongRecoveryCode -> {
                        _backupError.value = R.string.vault_recovery_wrong
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                    }
                    VaultBackupRestoreResult.CorruptOrIncompatible -> {
                        _backupError.value = R.string.vault_backup_corrupt
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                    }
                    VaultBackupRestoreResult.InvalidPinFormat -> {
                        _backupError.value = R.string.vault_pin_invalid
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                    }
                    is VaultBackupRestoreResult.Failed -> {
                        _backupError.value = R.string.vault_backup_restore_failed
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                    }
                }
            } catch (_: Exception) {
                _backupError.value = R.string.vault_backup_restore_failed
                _pinActionOutcome.value = VaultPinActionOutcome.FAILED
            } finally {
                recoveryCode.fill('\u0000')
                newPin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun importGalleryMedia(uris: List<Uri>) {
        if (uris.isEmpty() || _working.value) return
        _working.value = true
        importCanceled.set(false)
        _importResultDialog.value = null
        _importProgress.value = VaultGalleryImportProgress(
            currentIndex = 0,
            totalItems = uris.size,
            currentFileName = "",
            currentBytesRead = 0L,
            currentTotalBytes = -1L,
            doneCount = 0,
            skippedCount = 0,
            failedCount = 0
        )
        viewModelScope.launch {
            try {
                val result = admin.importGalleryMedia(
                    uris = uris,
                    onProgress = { progress -> _importProgress.value = progress },
                    isCanceled = { importCanceled.get() }
                )
                _importProgress.value = null
                _importResultDialog.value = result
                loadStatus()
            } finally {
                _importProgress.value = null
                _working.value = false
            }
        }
    }

    fun cancelGalleryImport() {
        importCanceled.set(true)
    }

    fun dismissImportResult() {
        _importResultDialog.value = null
    }

    fun onSystemSheetLaunching() {
        session.suppressNextStopLock()
    }

    fun onSystemSheetReturned() {
        session.clearStopLockSuppression()
    }

    fun reportOriginalDeleteOutcome(resId: Int) {
        emit(resId)
    }

    fun requestThumbnail(item: LibraryItem) {
        if (!admin.isUnlocked()) return
        if (item.isAudio || item.storageFormat != VaultStorageFormat.ENC_V1) return
        if (_thumbnails.value.containsKey(item.id) || !thumbnailInFlight.add(item.id)) return
        viewModelScope.launch {
            try {
                val decoded = admin.loadThumbnailBitmap(item.id)
                if (decoded != null && admin.isUnlocked()) {
                    _thumbnails.update { current ->
                        val next = LinkedHashMap<String, Bitmap>(current.size + 1)
                        current.entries
                            .drop((current.size - MAX_MEMORY_THUMBNAILS + 1).coerceAtLeast(0))
                            .forEach { next[it.key] = it.value }
                        next[item.id] = decoded
                        next
                    }
                }
            } finally {
                thumbnailInFlight.remove(item.id)
            }
        }
    }

    fun clearThumbnails() {
        thumbnailInFlight.clear()
        _thumbnails.value = emptyMap()
    }

    fun openImagePreview(item: LibraryItem) {
        if (!item.isImage || _working.value) return
        _working.value = true
        viewModelScope.launch {
            try {
                val bytes = admin.readDecryptedBytes(item.id)
                if (bytes != null && bytes.isNotEmpty()) {
                    _imagePreview.value = VaultImagePreview(item = item, bytes = bytes)
                } else {
                    emit(R.string.vault_image_open_failed)
                }
            } finally {
                _working.value = false
            }
        }
    }

    fun closeImagePreview() {
        _imagePreview.value?.bytes?.fill(0)
        _imagePreview.value = null
    }

    fun clearPinActionOutcome() {
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
    }

    private fun clearPinFeedback() {
        lockoutJob?.cancel()
        lockoutJob = null
        _pinFeedback.value = VaultPinFeedback()
    }

    fun clearRecoveryError() {
        _recoveryError.value = false
    }

    fun dismissRecovery() {
        _recoveryRequired.value = false
        _recoveryError.value = false
    }

    /**
     * The user proved they saved the display-once code. Reveal the vault and
     * flush any queued pending move or legacy migration that waited for ack.
     */
    fun acknowledgeRecoveryCode() {
        awaitingRecoveryAck = false
        _recoveryCode.value = null
        if (session.state.value == VaultSessionState.UNLOCKED) {
            finishPendingMove()
            migrateLegacyIfNeeded()
        }
    }

    /** Clears an unstarted pending move when the user backs out before unlocking. */
    fun cancelPendingMoveIfLocked() {
        if (!admin.isUnlocked()) {
            VaultPendingMoves.clearAll()
        }
    }

    /** Checks the typed code without unlocking or changing the envelope. */
    fun verifyRecoveryCode(code: CharArray) {
        if (_working.value) {
            code.fill('\u0000')
            return
        }
        _working.value = true
        _recoveryCheck.value = null
        viewModelScope.launch {
            try {
                _recoveryCheck.value = when (val result = admin.verifyRecoveryCode(code)) {
                    VaultRecoveryResult.Verified -> VaultRecoveryCheck.VERIFIED
                    VaultRecoveryResult.WrongCode -> VaultRecoveryCheck.WRONG
                    is VaultRecoveryResult.WrongPin,
                    is VaultRecoveryResult.LockedOut,
                    is VaultRecoveryResult.Failed,
                    is VaultRecoveryResult.Replaced -> VaultRecoveryCheck.FAILED
                }
            } finally {
                code.fill('\u0000')
                _working.value = false
            }
        }
    }

    /** Replaces the display-once code on v1 vaults; old code stops immediately. */
    fun regenerateRecoveryCode() {
        if (_working.value) return
        _working.value = true
        _recoveryCheck.value = null
        viewModelScope.launch {
            try {
                when (val result = admin.regenerateRecoveryCode()) {
                    is VaultRecoveryResult.Replaced -> {
                        _recoveryCode.value = result.recoveryCode
                        emit(R.string.vault_recovery_replaced)
                        loadStatus()
                    }
                    VaultRecoveryResult.WrongCode,
                    is VaultRecoveryResult.WrongPin,
                    is VaultRecoveryResult.LockedOut,
                    is VaultRecoveryResult.Failed ->
                        emit(R.string.vault_recovery_regenerate_failed)
                    VaultRecoveryResult.Verified -> Unit
                }
            } finally {
                _working.value = false
            }
        }
    }

    /** Replaces the display-once code on v2 PIN vaults after confirming PIN. */
    fun regenerateRecoveryCodeWithPin(pin: CharArray) {
        if (_working.value) {
            pin.fill('\u0000')
            return
        }
        _working.value = true
        _recoveryCheck.value = null
        _pinActionOutcome.value = VaultPinActionOutcome.IDLE
        viewModelScope.launch {
            try {
                when (val result = admin.regenerateRecoveryCodeWithPin(pin)) {
                    is VaultRecoveryResult.Replaced -> {
                        clearPinFeedback()
                        _pinActionOutcome.value = VaultPinActionOutcome.SUCCEEDED
                        _recoveryCode.value = result.recoveryCode
                        emit(R.string.vault_recovery_replaced)
                        loadStatus()
                    }
                    is VaultRecoveryResult.WrongPin -> {
                        updateLockoutState(
                            result.failedAttempts,
                            result.attemptsUntilNextWait,
                            result.remainingCooldownMillis
                        )
                        _pinActionOutcome.value = VaultPinActionOutcome.WRONG_PIN
                    }
                    is VaultRecoveryResult.LockedOut -> {
                        updateLockoutState(0, 1, result.remainingCooldownMillis)
                        _pinActionOutcome.value = VaultPinActionOutcome.LOCKED_OUT
                    }
                    VaultRecoveryResult.WrongCode,
                    is VaultRecoveryResult.Failed -> {
                        _pinActionOutcome.value = VaultPinActionOutcome.FAILED
                        emit(R.string.vault_recovery_regenerate_failed)
                    }
                    VaultRecoveryResult.Verified -> Unit
                }
            } finally {
                pin.fill('\u0000')
                _working.value = false
            }
        }
    }

    fun clearRecoveryCheck() {
        _recoveryCheck.value = null
    }

    fun lock() {
        cancelGalleryImport()
        closeImagePreview()
        clearThumbnails()
        admin.lock()
    }

    fun resetBrokenVault() {
        if (_working.value) return
        _working.value = true
        viewModelScope.launch {
            try {
                if (admin.resetEncryptedVault()) {
                    closeImagePreview()
                    clearThumbnails()
                    _recoveryCode.value = null
                    _recoveryRequired.value = false
                    _recoveryError.value = false
                    _migration.value = null
                    clearPinFeedback()
                    emit(R.string.vault_reset_done)
                    loadStatus()
                } else {
                    emit(R.string.vault_reset_failed)
                }
            } finally {
                _working.value = false
            }
        }
    }

    // ---------------------------------------------------------------------
    // Item operations
    // ---------------------------------------------------------------------

    fun restore(id: String) {
        if (!claimBusy(id)) return
        viewModelScope.launch {
            try {
                if (vault.restore(id) != VaultResult.Success) {
                    emit(R.string.vault_restore_failed)
                }
                loadStatus()
            } finally {
                releaseBusy(id)
            }
        }
    }

    fun delete(id: String) {
        if (!claimBusy(id)) return
        viewModelScope.launch {
            try {
                vault.deleteVaulted(id)
                _thumbnails.update { it - id }
                loadStatus()
            } finally {
                releaseBusy(id)
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    // ---------------------------------------------------------------------
    // Migration and pending moves
    // ---------------------------------------------------------------------

    private fun migrateLegacyIfNeeded() {
        val status = _status.value
        if (status.state != VaultState.READY) return
        if (status.legacyPlainCount <= 0) return
        if (!admin.isUnlocked()) return
        if (_migration.value?.running == true) return
        _migration.value = VaultMigrationUi(
            done = 0,
            total = status.legacyPlainCount,
            running = true
        )
        viewModelScope.launch {
            val result = admin.migrateLegacyItems { done, total ->
                _migration.update { current ->
                    (current ?: VaultMigrationUi(0, total, true))
                        .copy(done = done, total = total, running = true)
                }
            }
            _migration.value = result.toUi()
            loadStatus()
            emit(
                if (result.isComplete) R.string.vault_migration_done
                else R.string.vault_migration_failed
            )
        }
    }

    private fun finishPendingMove() {
        if (pendingMoveRunning) return
        val id = VaultPendingMoves.peek() ?: return
        if (!admin.isUnlocked() || _status.value.state != VaultState.READY) return
        pendingMoveRunning = true
        viewModelScope.launch {
            try {
                val task = repository.get(id)
                if (task == null || task.vaulted) {
                    VaultPendingMoves.clear(id)
                    return@launch
                }
                _vaultingIds.update { it + id }
                when (vault.moveToVault(task)) {
                    VaultResult.Success -> {
                        VaultPendingMoves.clear(id)
                        emit(R.string.vault_moved_done)
                    }
                    VaultResult.MissingFile, is VaultResult.CopyFailed -> {
                        VaultPendingMoves.clear(id)
                        emit(R.string.vault_move_failed)
                    }
                    VaultResult.Locked, VaultResult.NotSetUp -> Unit
                }
            } finally {
                _vaultingIds.update { it - id }
                pendingMoveRunning = false
            }
        }
    }

    private fun VaultMigrationResult.toUi() = VaultMigrationUi(
        done = migrated + failed,
        total = migrated + failed + remaining,
        running = false,
        failed = failed
    )

    private fun claimBusy(id: String): Boolean {
        var claimed = false
        _vaultingIds.update { current ->
            if (id in current) {
                claimed = false
                current
            } else {
                claimed = true
                current + id
            }
        }
        return claimed
    }

    private fun releaseBusy(id: String) {
        _vaultingIds.update { it - id }
    }

    private fun emit(message: Int) {
        _message.value = message
        _messageStamp.update { it + 1 }
    }

    private fun setupFailure(reason: VaultFailureReason): Int = when (reason) {
        VaultFailureReason.NO_SECURE_LOCK -> R.string.vault_setup_no_lock
        VaultFailureReason.KEYSTORE_UNAVAILABLE -> R.string.vault_keystore_failed
        VaultFailureReason.ALREADY_SET_UP -> R.string.vault_setup_already
        VaultFailureReason.BROKEN -> R.string.vault_broken_failed
        VaultFailureReason.INVALID_PIN -> R.string.vault_pin_invalid
        VaultFailureReason.PIN_REQUIRED,
        VaultFailureReason.IO,
        VaultFailureReason.LOCKED -> R.string.vault_setup_failed
    }

    private fun unlockFailure(reason: VaultFailureReason): Int = when (reason) {
        VaultFailureReason.BROKEN -> R.string.vault_broken_failed
        VaultFailureReason.KEYSTORE_UNAVAILABLE -> R.string.vault_keystore_failed
        VaultFailureReason.INVALID_PIN -> R.string.vault_pin_invalid
        VaultFailureReason.NO_SECURE_LOCK,
        VaultFailureReason.PIN_REQUIRED,
        VaultFailureReason.LOCKED -> R.string.vault_unlock_failed
        else -> R.string.vault_unlock_failed
    }

    private fun toLibraryItem(task: com.nova.downloader.core.model.DownloadTask) = LibraryItem(
        id = task.id,
        title = task.title,
        fileName = task.fileName.ifBlank { "${task.id}.mp4" },
        mimeType = task.mimeType,
        sizeBytes = if (task.storageFormat == VaultStorageFormat.ENC_V1) {
            task.plaintextSize.takeIf { it > 0L } ?: task.totalBytes
        } else {
            File(task.destinationPath).takeIf { it.isFile }?.length()
                ?.takeIf { it > 0L } ?: task.totalBytes
        },
        localPath = task.destinationPath,
        addedAt = task.updatedAt,
        storageFormat = task.storageFormat,
        plaintextSize = task.plaintextSize,
        inVault = true,
        artist = task.artist,
        album = task.album,
        releaseYear = task.releaseYear,
        thumbUrl = task.thumbUrl
    )

    override fun onCleared() {
        lockoutJob?.cancel()
        cancelGalleryImport()
        closeImagePreview()
        clearThumbnails()
        // Leaving the Vault route (not navigating to the player, which keeps
        // this entry alive) is an explicit exit: drop the keyset and cancel any
        // queued Library -> Vault hand-off so backing out never moves it later.
        VaultPendingMoves.clearAll()
        admin.lock()
        super.onCleared()
    }

    private companion object {
        const val MAX_MEMORY_THUMBNAILS = 48
    }
}
