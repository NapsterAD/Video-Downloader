package com.nova.downloader.core.vault

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.security.keystore.UserNotAuthenticatedException
import android.webkit.MimeTypeMap
import com.nova.downloader.core.common.PublicMediaPublisher
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.database.DownloadDao
import com.nova.downloader.core.database.toDomain
import com.nova.downloader.core.database.toEntity
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.VaultStorageFormat
import com.nova.downloader.core.vault.crypto.AndroidKeystorePinMixer
import com.nova.downloader.core.vault.crypto.VaultAuthenticationException
import com.nova.downloader.core.vault.crypto.VaultBackupArchive
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultCryptoException
import com.nova.downloader.core.vault.crypto.VaultEnvelope
import com.nova.downloader.core.vault.crypto.VaultEnvelopeFormat
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.core.vault.crypto.VaultFileCipher
import com.nova.downloader.core.vault.crypto.VaultFormatException
import com.nova.downloader.core.vault.crypto.VaultItemMetadata
import com.nova.downloader.core.vault.crypto.VaultKeyUnavailableException
import com.nova.downloader.core.vault.crypto.VaultKeyWrapper
import com.nova.downloader.core.vault.crypto.VaultMetadataStore
import com.nova.downloader.core.vault.crypto.VaultPinMixer
import com.nova.downloader.core.vault.crypto.VaultThumbnailDecoder
import com.nova.downloader.engine.downloader.DownloadNotifications
import java.util.concurrent.CancellationException
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * B1 vault engine: encrypted storage layered on top of the frozen V1 engine.
 *
 * - Public moves encrypt first, verify the ciphertext, rename it into
 *   `files/<id>.nova`, commit Room, and only then delete the plaintext.
 * - Legacy `PLAIN_V1` rows are delegated to [AndroidVaultRepository], so a
 *   V1 vault keeps working unchanged until [migrateLegacyItems] runs.
 * - Every relocation has a journal; [reconcile] classifies interrupted work
 *   from the journal plus the Room row instead of guessing.
 * - A corrupt envelope is never re-created silently; the UI offers reset only.
 */
@Singleton
class EncryptedVaultRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val publicMediaPublisher: PublicMediaPublisher,
    private val session: VaultSession,
    private val keystoreFactory: VaultKeystoreFactory,
    private val secureLock: VaultSecureLock,
    private val pinLockout: VaultPinLockout,
    private val pinMixerFactory: VaultPinMixerFactory,
    private val availableBytesProvider: VaultAvailableBytesProvider
) : VaultRepository, VaultAdmin {

    private val storage = VaultStorage(context)
    private val legacy = AndroidVaultRepository(context, dao, publicMediaPublisher)
    private val mutex = Mutex()

    // ---------------------------------------------------------------------
    // Status / setup / unlock
    // ---------------------------------------------------------------------

    override suspend fun status(): VaultStatus = withContext(Dispatchers.IO) {
        val rows = vaultedRows()
        val legacyCount = rows.count { storageFormatOf(it) == VaultStorageFormat.PLAIN_V1 }
        val encryptedCount = rows.count { storageFormatOf(it) == VaultStorageFormat.ENC_V1 }
        var authMode = VaultAuthMode.NONE
        var hasL1 = false
        val state = try {
            if (storage.envelope.exists()) {
                val envelope = storage.envelope.read()
                authMode = when (envelope?.version) {
                    VaultEnvelopeFormat.VERSION_PIN,
                    VaultEnvelopeFormat.VERSION_LADDER -> VaultAuthMode.PIN_V2
                    VaultEnvelopeFormat.VERSION -> VaultAuthMode.DEVICE_CREDENTIAL_V1
                    else -> VaultAuthMode.NONE
                }
                hasL1 = envelope?.version == VaultEnvelopeFormat.VERSION_LADDER &&
                    envelope.hasL1Slot &&
                    secureLock.isSecure()
                VaultState.READY
            } else if (encryptedCount > 0) {
                // Ciphertext without its envelope is unrecoverable: the keyset
                // is gone. Never present setup again as if the vault were new.
                VaultState.BROKEN
            } else {
                VaultState.UNINITIALIZED
            }
        } catch (_: Exception) {
            authMode = VaultAuthMode.NONE
            hasL1 = false
            VaultState.BROKEN
        }
        VaultStatus(
            state = state,
            legacyPlainCount = legacyCount,
            authMode = authMode,
            hasL1SystemLock = hasL1
        )
    }

    override suspend fun pinLockoutStatus(): VaultPinLockoutStatus = withContext(Dispatchers.IO) {
        pinLockout.status()
    }

    override suspend fun setUpVault(): VaultSetupResult = withContext(Dispatchers.IO) {
        if (!secureLock.isSecure()) {
            return@withContext VaultSetupResult.Failed(VaultFailureReason.NO_SECURE_LOCK)
        }
        mutex.withLock {
            if (storage.envelope.exists()) {
                return@withContext VaultSetupResult.Failed(VaultFailureReason.ALREADY_SET_UP)
            }
            // A missing envelope with ENC_V1 rows means the keyset was lost.
            // Creating a fresh envelope would silently strand those rows, so
            // the only honest path is the Broken reset flow.
            if (vaultedRows().any { storageFormatOf(it) == VaultStorageFormat.ENC_V1 }) {
                return@withContext VaultSetupResult.Failed(VaultFailureReason.BROKEN)
            }
            try {
                if (!storage.ensureDirectories()) {
                    return@withContext VaultSetupResult.Failed(VaultFailureReason.IO)
                }
                val keystore = keystoreFactory.create(requireUserAuthentication = true)
                val created = VaultCrypto.create(keystore)
                val code = created.recoveryCode
                    ?: return@withContext VaultSetupResult.Failed(VaultFailureReason.IO)
                // Prove both wrappers open before the envelope becomes the
                // only copy of the keyset.
                VaultCrypto.openWithRecovery(created.envelope, code.toCharArray())
                val aead = VaultCrypto.openWithKeystore(created.envelope, keystore)
                storage.envelope.write(created.envelope)
                pinLockout.clear()
                session.unlock(aead)
                VaultSetupResult.Created(code)
            } catch (_: VaultKeyUnavailableException) {
                VaultSetupResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
            } catch (_: VaultCryptoException) {
                VaultSetupResult.Failed(VaultFailureReason.IO)
            } catch (_: Exception) {
                VaultSetupResult.Failed(VaultFailureReason.IO)
            }
        }
    }

    override suspend fun setUpVaultWithPin(pin: CharArray): VaultSetupResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(pin)) {
                return@withContext VaultSetupResult.Failed(VaultFailureReason.INVALID_PIN)
            }
            mutex.withLock {
                if (storage.envelope.exists()) {
                    return@withContext VaultSetupResult.Failed(VaultFailureReason.ALREADY_SET_UP)
                }
                if (vaultedRows().any { storageFormatOf(it) == VaultStorageFormat.ENC_V1 }) {
                    return@withContext VaultSetupResult.Failed(VaultFailureReason.BROKEN)
                }
                try {
                    if (!storage.ensureDirectories()) {
                        return@withContext VaultSetupResult.Failed(VaultFailureReason.IO)
                    }
                    val keystore = freshPinKeystore()
                    val pinMixer = freshPinMixer()
                    val created = VaultCrypto.createWithPin(
                        keystore = keystore,
                        pin = pin,
                        pinMixer = pinMixer,
                        l1Keystore = optionalL1Keystore(),
                        l1Optional = true
                    )
                    val code = created.recoveryCode
                        ?: return@withContext VaultSetupResult.Failed(VaultFailureReason.IO)
                    val codeChars = code.toCharArray()
                    try {
                        VaultCrypto.openWithRecovery(created.envelope, codeChars)
                    } finally {
                        codeChars.fill('\u0000')
                    }
                    val aead = VaultCrypto.openWithPin(created.envelope, pin, keystore, pinMixer)
                    storage.envelope.write(created.envelope)
                    pinLockout.clear()
                    session.unlock(aead)
                    VaultSetupResult.Created(code)
                } catch (_: VaultKeyUnavailableException) {
                    VaultSetupResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                } catch (_: VaultFormatException) {
                    VaultSetupResult.Failed(VaultFailureReason.INVALID_PIN)
                } catch (_: VaultCryptoException) {
                    VaultSetupResult.Failed(VaultFailureReason.IO)
                } catch (_: Exception) {
                    VaultSetupResult.Failed(VaultFailureReason.IO)
                }
            }
        }

    override suspend fun unlockWithKeystore(): VaultUnlockResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val envelope = try {
                storage.envelope.read()
            } catch (_: VaultFormatException) {
                return@withContext VaultUnlockResult.Failed(VaultFailureReason.BROKEN)
            } ?: return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
            if (isPinEnvelope(envelope)) {
                return@withContext VaultUnlockResult.Failed(VaultFailureReason.PIN_REQUIRED)
            }
            val keystore = v1Keystore()
            // Never let a missing key silently regenerate: generateKey() would
            // produce a key that cannot open the existing envelope.
            if (!keystore.isAvailable()) {
                return@withContext VaultUnlockResult.NeedsRecoveryCode
            }
            try {
                session.unlock(VaultCrypto.openWithKeystore(envelope, keystore))
                VaultUnlockResult.Unlocked(repairedKeystore = false)
            } catch (_: VaultKeyUnavailableException) {
                VaultUnlockResult.NeedsRecoveryCode
            } catch (_: VaultAuthenticationException) {
                VaultUnlockResult.NeedsRecoveryCode
            } catch (_: VaultCryptoException) {
                VaultUnlockResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
            }
        }
    }

    override suspend fun unlockWithPin(pin: CharArray): VaultUnlockResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(pin)) {
                return@withContext VaultUnlockResult.InvalidPinFormat
            }
            mutex.withLock {
                when (val gate = checkPinEnvelopeAndLockout(requireUnlocked = false)) {
                    is PinGateState.EscalatedRecovery ->
                        return@withLock VaultUnlockResult.RequiresEscalatedRecovery
                    is PinGateState.TimedLockout ->
                        return@withLock VaultUnlockResult.LockedOut(
                            remainingCooldownMillis = gate.status.remainingCooldownMillis,
                            failedAttempts = gate.status.failedAttempts
                        )
                    is PinGateState.Error ->
                        return@withLock VaultUnlockResult.Failed(gate.reason)
                    is PinGateState.Ready -> {
                        val envelope = gate.envelope
                        val keystore = pinKeystore(envelope)
                        val pinMixer = pinMixerForEnvelope(envelope)
                        if (!keystore.isAvailable() || (pinMixer != null && !pinMixer.isAvailable())) {
                            return@withLock VaultUnlockResult.NeedsRecoveryCode
                        }
                        try {
                            val aead = VaultCrypto.openWithPin(envelope, pin, keystore, pinMixer)
                            pinLockout.recordSuccess()
                            session.unlock(aead)
                            VaultUnlockResult.Unlocked(repairedKeystore = false)
                        } catch (_: VaultAuthenticationException) {
                            val failure = pinLockout.recordFailure()
                            if (failure.requiresEscalatedRecovery) {
                                VaultUnlockResult.RequiresEscalatedRecovery
                            } else {
                                VaultUnlockResult.WrongPin(
                                    failedAttempts = failure.failedAttempts,
                                    remainingCooldownMillis = failure.remainingCooldownMillis,
                                    attemptsUntilNextWait = failure.attemptsUntilNextWait
                                )
                            }
                        } catch (_: VaultKeyUnavailableException) {
                            VaultUnlockResult.NeedsRecoveryCode
                        } catch (_: VaultFormatException) {
                            VaultUnlockResult.InvalidPinFormat
                        } catch (_: VaultCryptoException) {
                            VaultUnlockResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                        }
                    }
                }
            }
        }

    override suspend fun unlockWithRecoveryCode(code: CharArray): VaultUnlockResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val envelope = try {
                    storage.envelope.read()
                } catch (_: VaultFormatException) {
                    return@withContext VaultUnlockResult.Failed(VaultFailureReason.BROKEN)
                } ?: return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
                val aead = try {
                    VaultCrypto.openWithRecovery(envelope, code)
                } catch (_: VaultAuthenticationException) {
                    return@withContext VaultUnlockResult.WrongRecoveryCode
                } catch (_: VaultFormatException) {
                    return@withContext VaultUnlockResult.WrongRecoveryCode
                } catch (_: VaultCryptoException) {
                    return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
                }
                if (isPinEnvelope(envelope)) {
                    // PIN/ladder envelopes bind hardware keys + PIN; unlocking with recovery
                    // alone opens this session immediately (unlockWithRecoveryAndResetPin resets PIN).
                    session.unlock(aead)
                    return@withLock VaultUnlockResult.Unlocked(repairedKeystore = false)
                }
                // V1 path: replace an invalidated auth-bound Keystore slot with a fresh one.
                val repaired = runCatching {
                    val replacement = v1Keystore()
                    if (replacement.isAvailable()) replacement.deleteKey()
                    val fixed = VaultCrypto.repairKeystore(envelope, code, replacement)
                    storage.envelope.write(fixed)
                }.isSuccess
                session.unlock(aead)
                VaultUnlockResult.Unlocked(repairedKeystore = repaired)
            }
        }

    override suspend fun unlockWithRecoveryAndResetPin(
        code: CharArray,
        newPin: CharArray
    ): VaultUnlockResult = withContext(Dispatchers.IO) {
        if (!VaultCrypto.isValidPinFormat(newPin)) {
            return@withContext VaultUnlockResult.InvalidPinFormat
        }
        mutex.withLock {
            val envelope = try {
                storage.envelope.read()
            } catch (_: VaultFormatException) {
                return@withContext VaultUnlockResult.Failed(VaultFailureReason.BROKEN)
            } ?: return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
            if (!isPinEnvelope(envelope)) {
                return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
            }
            try {
                // Validate recovery secret before touching existing Keystore/HMAC aliases.
                VaultCrypto.openWithRecovery(envelope, code)
            } catch (_: VaultAuthenticationException) {
                return@withLock VaultUnlockResult.WrongRecoveryCode
            } catch (_: VaultFormatException) {
                return@withLock VaultUnlockResult.WrongRecoveryCode
            } catch (_: VaultCryptoException) {
                return@withLock VaultUnlockResult.Failed(VaultFailureReason.IO)
            }
            try {
                val keystore = freshPinKeystore()
                val pinMixer = freshPinMixer()
                val l1 = optionalL1Keystore()
                val updated = try {
                    VaultCrypto.resetPinWithRecovery(
                        envelope = envelope,
                        recoverySecret = code,
                        newPin = newPin,
                        keystore = keystore,
                        pinMixer = pinMixer,
                        l1Keystore = l1,
                        l1Optional = true
                    )
                } catch (_: VaultCryptoException) {
                    if (keystore.isAvailable()) runCatching { keystore.deleteKey() }
                    if (pinMixer.isAvailable()) runCatching { pinMixer.deleteKey() }
                    VaultCrypto.resetPinWithRecovery(
                        envelope = envelope,
                        recoverySecret = code,
                        newPin = newPin,
                        keystore = keystore,
                        pinMixer = pinMixer,
                        l1Keystore = l1,
                        l1Optional = true
                    )
                }
                val aead = VaultCrypto.openWithPin(updated, newPin, keystore, pinMixer)
                storage.envelope.write(updated)
                pinLockout.clear()
                session.unlock(aead)
                VaultUnlockResult.Unlocked(repairedKeystore = true)
            } catch (_: VaultKeyUnavailableException) {
                VaultUnlockResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
            } catch (_: VaultFormatException) {
                VaultUnlockResult.InvalidPinFormat
            } catch (_: VaultCryptoException) {
                VaultUnlockResult.Failed(VaultFailureReason.IO)
            }
        }
    }

    override suspend fun unlockWithL1AndResetPin(newPin: CharArray): VaultUnlockResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(newPin)) {
                return@withContext VaultUnlockResult.InvalidPinFormat
            }
            mutex.withLock {
                val envelope = try {
                    storage.envelope.read()
                } catch (_: VaultFormatException) {
                    return@withContext VaultUnlockResult.Failed(VaultFailureReason.BROKEN)
                } ?: return@withContext VaultUnlockResult.Failed(VaultFailureReason.IO)
                if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER || !envelope.hasL1Slot) {
                    return@withContext VaultUnlockResult.L1Unavailable
                }
                val l1Keystore = l1Keystore(envelope)
                if (!l1Keystore.isAvailable()) {
                    return@withContext VaultUnlockResult.L1Unavailable
                }
                // Prove L1 opens BEFORE mutating any PIN Keystore or HMAC aliases.
                try {
                    VaultCrypto.openWithL1(envelope, l1Keystore)
                } catch (_: VaultKeyUnavailableException) {
                    return@withLock VaultUnlockResult.L1Unavailable
                } catch (_: VaultAuthenticationException) {
                    return@withLock VaultUnlockResult.L1Unavailable
                } catch (_: VaultCryptoException) {
                    return@withLock VaultUnlockResult.Failed(VaultFailureReason.IO)
                }
                try {
                    val pinKeystore = freshPinKeystore()
                    val pinMixer = freshPinMixer()
                    val updated = try {
                        VaultCrypto.resetPinWithL1(
                            envelope = envelope,
                            l1Keystore = l1Keystore,
                            newPin = newPin,
                            keystore = pinKeystore,
                            pinMixer = pinMixer
                        )
                    } catch (_: VaultKeyUnavailableException) {
                        if (pinKeystore.isAvailable()) runCatching { pinKeystore.deleteKey() }
                        if (pinMixer.isAvailable()) runCatching { pinMixer.deleteKey() }
                        VaultCrypto.resetPinWithL1(
                            envelope = envelope,
                            l1Keystore = l1Keystore,
                            newPin = newPin,
                            keystore = pinKeystore,
                            pinMixer = pinMixer
                        )
                    }
                    val aead = VaultCrypto.openWithPin(updated, newPin, pinKeystore, pinMixer)
                    storage.envelope.write(updated)
                    pinLockout.clear()
                    session.unlock(aead)
                    VaultUnlockResult.Unlocked(repairedKeystore = true)
                } catch (_: VaultKeyUnavailableException) {
                    VaultUnlockResult.L1Unavailable
                } catch (_: VaultAuthenticationException) {
                    VaultUnlockResult.L1Unavailable
                } catch (_: VaultFormatException) {
                    VaultUnlockResult.InvalidPinFormat
                } catch (_: VaultCryptoException) {
                    VaultUnlockResult.Failed(VaultFailureReason.IO)
                }
            }
        }

    override suspend fun changePin(
        currentPin: CharArray,
        newPin: CharArray
    ): VaultPinChangeResult = withContext(Dispatchers.IO) {
        if (!VaultCrypto.isValidPinFormat(currentPin) || !VaultCrypto.isValidPinFormat(newPin)) {
            return@withContext VaultPinChangeResult.Failed(VaultFailureReason.INVALID_PIN)
        }
        mutex.withLock {
            when (val verified = verifyUnlockedPinEnvelope(currentPin)) {
                is VerifiedPinOutcome.Verified -> verified.useKeyset {
                    try {
                        val updated = VaultCrypto.changePin(
                            envelope = verified.envelope,
                            currentPin = currentPin,
                            newPin = newPin,
                            keystore = verified.keystore,
                            pinMixer = verified.pinMixer
                        )
                        VaultCrypto.openWithPin(updated, newPin, verified.keystore, verified.pinMixer)
                        storage.envelope.write(updated)
                        VaultPinChangeResult.Changed
                    } catch (_: VaultKeyUnavailableException) {
                        VaultPinChangeResult.NeedsRecoveryCode
                    } catch (_: VaultFormatException) {
                        VaultPinChangeResult.Failed(VaultFailureReason.INVALID_PIN)
                    } catch (_: VaultCryptoException) {
                        VaultPinChangeResult.Failed(VaultFailureReason.IO)
                    }
                }
                is VerifiedPinOutcome.WrongPin -> VaultPinChangeResult.WrongCurrentPin(
                    failedAttempts = verified.failure.failedAttempts,
                    remainingCooldownMillis = verified.failure.remainingCooldownMillis,
                    attemptsUntilNextWait = verified.failure.attemptsUntilNextWait
                )
                is VerifiedPinOutcome.LockedOut -> VaultPinChangeResult.LockedOut(
                    remainingCooldownMillis = verified.status.remainingCooldownMillis,
                    failedAttempts = verified.status.failedAttempts
                )
                is VerifiedPinOutcome.EscalatedRecovery -> VaultPinChangeResult.NeedsRecoveryCode
                is VerifiedPinOutcome.NeedsRecoveryCode -> VaultPinChangeResult.NeedsRecoveryCode
                is VerifiedPinOutcome.Failed -> VaultPinChangeResult.Failed(verified.reason)
            }
        }
    }

    override suspend fun upgradeCredentialVaultToPin(newPin: CharArray): VaultSetupResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(newPin)) {
                return@withContext VaultSetupResult.Failed(VaultFailureReason.INVALID_PIN)
            }
            mutex.withLock {
                if (!session.isUnlocked()) {
                    return@withLock VaultSetupResult.Failed(VaultFailureReason.LOCKED)
                }
                val envelope = try {
                    storage.envelope.read()
                } catch (_: VaultFormatException) {
                    return@withLock VaultSetupResult.Failed(VaultFailureReason.BROKEN)
                } ?: return@withLock VaultSetupResult.Failed(VaultFailureReason.IO)
                if (isPinEnvelope(envelope)) {
                    return@withLock VaultSetupResult.Failed(VaultFailureReason.ALREADY_SET_UP)
                }
                try {
                    val oldV1Keystore = v1Keystore()
                    val pinKeystore = freshPinKeystore()
                    val pinMixer = freshPinMixer()
                    val upgraded = VaultCrypto.upgradeV1ToPin(
                        envelope = envelope,
                        v1Keystore = oldV1Keystore,
                        newPin = newPin,
                        pinKeystore = pinKeystore,
                        pinMixer = pinMixer,
                        l1Keystore = optionalL1Keystore(),
                        l1Optional = true
                    )
                    val code = upgraded.recoveryCode
                        ?: return@withLock VaultSetupResult.Failed(VaultFailureReason.IO)
                    val codeChars = code.toCharArray()
                    try {
                        VaultCrypto.openWithRecovery(upgraded.envelope, codeChars)
                    } finally {
                        codeChars.fill('\u0000')
                    }
                    val aead = VaultCrypto.openWithPin(upgraded.envelope, newPin, pinKeystore, pinMixer)
                    storage.envelope.write(upgraded.envelope)
                    runCatching {
                        if (oldV1Keystore.alias != VaultCrypto.L1_KEYSTORE_ALIAS && oldV1Keystore.isAvailable()) {
                            oldV1Keystore.deleteKey()
                        }
                    }
                    pinLockout.clear()
                    session.unlock(aead)
                    VaultSetupResult.Created(code)
                } catch (_: VaultKeyUnavailableException) {
                    VaultSetupResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                } catch (_: VaultFormatException) {
                    VaultSetupResult.Failed(VaultFailureReason.INVALID_PIN)
                } catch (_: VaultCryptoException) {
                    VaultSetupResult.Failed(VaultFailureReason.IO)
                }
            }
        }

    override suspend fun attachL1WithPin(pin: CharArray): VaultL1AttachResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(pin)) {
                return@withContext VaultL1AttachResult.Failed(VaultFailureReason.INVALID_PIN)
            }
            if (!secureLock.isSecure()) {
                return@withContext VaultL1AttachResult.Failed(VaultFailureReason.NO_SECURE_LOCK)
            }
            mutex.withLock {
                when (val verified = verifyUnlockedPinEnvelope(pin)) {
                    is VerifiedPinOutcome.Verified -> verified.useKeyset {
                        val envelope = verified.envelope
                        val mixer = verified.pinMixer
                        if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER || mixer == null) {
                            return@useKeyset VaultL1AttachResult.Failed(VaultFailureReason.IO)
                        }
                        val l1Keystore = keystoreFactory.create(
                            requireUserAuthentication = true,
                            alias = VaultCrypto.L1_KEYSTORE_ALIAS
                        )
                        try {
                            val updated = VaultCrypto.attachL1WithPin(
                                envelope = envelope,
                                pin = pin,
                                keystore = verified.keystore,
                                pinMixer = mixer,
                                l1Keystore = l1Keystore
                            )
                            VaultCrypto.openWithL1(updated, l1Keystore)
                            storage.envelope.write(updated)
                            VaultL1AttachResult.Attached
                        } catch (error: VaultKeyUnavailableException) {
                            if (error.cause is UserNotAuthenticatedException) {
                                runCatching { l1Keystore.deleteKey() }
                                VaultL1AttachResult.NeedsDeviceCredential
                            } else {
                                VaultL1AttachResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                            }
                        } catch (_: VaultAuthenticationException) {
                            VaultL1AttachResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                        } catch (_: VaultCryptoException) {
                            VaultL1AttachResult.Failed(VaultFailureReason.IO)
                        }
                    }
                    is VerifiedPinOutcome.WrongPin -> VaultL1AttachResult.WrongPin(
                        failedAttempts = verified.failure.failedAttempts,
                        remainingCooldownMillis = verified.failure.remainingCooldownMillis,
                        attemptsUntilNextWait = verified.failure.attemptsUntilNextWait
                    )
                    is VerifiedPinOutcome.LockedOut -> VaultL1AttachResult.LockedOut(
                        remainingCooldownMillis = verified.status.remainingCooldownMillis,
                        failedAttempts = verified.status.failedAttempts
                    )
                    is VerifiedPinOutcome.EscalatedRecovery -> VaultL1AttachResult.RequiresEscalatedRecovery
                    is VerifiedPinOutcome.NeedsRecoveryCode -> VaultL1AttachResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                    is VerifiedPinOutcome.Failed -> VaultL1AttachResult.Failed(verified.reason)
                }
            }
        }

    override suspend fun verifyRecoveryCode(code: CharArray): VaultRecoveryResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val envelope = try {
                    storage.envelope.read()
                } catch (_: VaultFormatException) {
                    return@withLock VaultRecoveryResult.Failed(VaultFailureReason.BROKEN)
                } ?: return@withLock VaultRecoveryResult.Failed(VaultFailureReason.IO)
                try {
                    // Opening proves the GCM tag; the primitive is not installed
                    // in the session and nothing on disk changes.
                    VaultCrypto.openWithRecovery(envelope, code)
                    VaultRecoveryResult.Verified
                } catch (_: VaultAuthenticationException) {
                    VaultRecoveryResult.WrongCode
                } catch (_: VaultFormatException) {
                    VaultRecoveryResult.WrongCode
                } catch (_: VaultCryptoException) {
                    VaultRecoveryResult.Failed(VaultFailureReason.IO)
                }
            }
        }

    override suspend fun regenerateRecoveryCode(): VaultRecoveryResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!session.isUnlocked()) {
                    return@withLock VaultRecoveryResult.Failed(VaultFailureReason.LOCKED)
                }
                val envelope = try {
                    storage.envelope.read()
                } catch (_: VaultFormatException) {
                    return@withLock VaultRecoveryResult.Failed(VaultFailureReason.BROKEN)
                } ?: return@withLock VaultRecoveryResult.Failed(VaultFailureReason.IO)
                if (isPinEnvelope(envelope)) {
                    return@withLock VaultRecoveryResult.Failed(VaultFailureReason.PIN_REQUIRED)
                }
                try {
                    val keystore = v1Keystore()
                    if (!keystore.isAvailable()) {
                        return@withLock VaultRecoveryResult.Failed(
                            VaultFailureReason.KEYSTORE_UNAVAILABLE
                        )
                    }
                    val changed = VaultCrypto.changeRecovery(envelope, keystore)
                    val code = changed.recoveryCode
                        ?: return@withLock VaultRecoveryResult.Failed(VaultFailureReason.IO)
                    // Both wrappers must open before this envelope replaces the
                    // only copy of the keyset.
                    val codeChars = code.toCharArray()
                    try {
                        VaultCrypto.openWithRecovery(changed.envelope, codeChars)
                        VaultCrypto.openWithKeystore(changed.envelope, keystore)
                    } finally {
                        codeChars.fill('\u0000')
                    }
                    storage.envelope.write(changed.envelope)
                    VaultRecoveryResult.Replaced(code)
                } catch (_: VaultKeyUnavailableException) {
                    VaultRecoveryResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                } catch (_: VaultCryptoException) {
                    VaultRecoveryResult.Failed(VaultFailureReason.IO)
                } catch (_: Exception) {
                    VaultRecoveryResult.Failed(VaultFailureReason.IO)
                }
            }
        }

    override suspend fun regenerateRecoveryCodeWithPin(pin: CharArray): VaultRecoveryResult =
        withContext(Dispatchers.IO) {
            if (!VaultCrypto.isValidPinFormat(pin)) {
                return@withContext VaultRecoveryResult.Failed(VaultFailureReason.INVALID_PIN)
            }
            mutex.withLock {
                when (val verified = verifyUnlockedPinEnvelope(pin)) {
                    is VerifiedPinOutcome.Verified -> verified.useKeyset {
                        try {
                            val changed = VaultCrypto.changeRecoveryWithPin(
                                envelope = verified.envelope,
                                pin = pin,
                                keystore = verified.keystore,
                                pinMixer = verified.pinMixer
                            )
                            val code = changed.recoveryCode
                                ?: return@useKeyset VaultRecoveryResult.Failed(VaultFailureReason.IO)
                            val codeChars = code.toCharArray()
                            try {
                                VaultCrypto.openWithRecovery(changed.envelope, codeChars)
                            } finally {
                                codeChars.fill('\u0000')
                            }
                            VaultCrypto.openWithPin(changed.envelope, pin, verified.keystore, verified.pinMixer)
                            storage.envelope.write(changed.envelope)
                            VaultRecoveryResult.Replaced(code)
                        } catch (_: VaultKeyUnavailableException) {
                            VaultRecoveryResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                        } catch (_: VaultFormatException) {
                            VaultRecoveryResult.Failed(VaultFailureReason.INVALID_PIN)
                        } catch (_: VaultCryptoException) {
                            VaultRecoveryResult.Failed(VaultFailureReason.IO)
                        } catch (_: Exception) {
                            VaultRecoveryResult.Failed(VaultFailureReason.IO)
                        }
                    }
                    is VerifiedPinOutcome.WrongPin -> VaultRecoveryResult.WrongPin(
                        failedAttempts = verified.failure.failedAttempts,
                        remainingCooldownMillis = verified.failure.remainingCooldownMillis,
                        attemptsUntilNextWait = verified.failure.attemptsUntilNextWait
                    )
                    is VerifiedPinOutcome.LockedOut ->
                        VaultRecoveryResult.LockedOut(verified.status.remainingCooldownMillis)
                    is VerifiedPinOutcome.EscalatedRecovery ->
                        VaultRecoveryResult.LockedOut(0L)
                    is VerifiedPinOutcome.NeedsRecoveryCode ->
                        VaultRecoveryResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                    is VerifiedPinOutcome.Failed ->
                        VaultRecoveryResult.Failed(verified.reason)
                }
            }
        }

    // ---------------------------------------------------------------------
    // L3 Zero-Knowledge Backup & Restore
    // ---------------------------------------------------------------------

    override suspend fun exportEncryptedBackup(
        output: OutputStream,
        pin: CharArray
    ): VaultBackupExportResult = withContext(Dispatchers.IO) {
        if (!VaultCrypto.isValidPinFormat(pin)) {
            return@withContext VaultBackupExportResult.Failed(VaultFailureReason.INVALID_PIN)
        }
        mutex.withLock {
            when (val verified = verifyUnlockedPinEnvelope(pin)) {
                is VerifiedPinOutcome.Verified -> verified.useKeyset {
                    try {
                        val sessionAead = session.currentAead()
                        val rows = vaultedRows()
                            .filter { storageFormatOfTask(it) == VaultStorageFormat.ENC_V1 }
                            .sortedBy { it.createdAt }
                        val sources = rows.mapNotNull { rawRow ->
                            val row = if (sessionAead != null) resolveTaskWithMetadata(rawRow, sessionAead) else rawRow
                            val file = File(row.destinationPath)
                            if (!file.isFile) return@mapNotNull null
                            VaultBackupArchive.BackupSourceItem(
                                entry = VaultBackupArchive.ManifestEntry(
                                    id = row.id,
                                    title = row.title,
                                    fileName = row.fileName.ifBlank { "${row.id}.mp4" },
                                    mimeType = row.mimeType.ifBlank { "video/mp4" },
                                    plaintextSize = row.plaintextSize,
                                    createdAt = row.createdAt,
                                    updatedAt = row.updatedAt,
                                    ciphertextSize = file.length()
                                ),
                                encryptedFile = file
                            )
                        }
                        val summary = VaultBackupArchive.exportToStream(
                            envelope = verified.envelope,
                            serializedKeyset = verified.serializedKeyset,
                            sourceItems = sources,
                            output = output
                        )
                        VaultBackupExportResult.Exported(
                            itemCount = summary.itemCount,
                            byteCount = summary.totalBytes
                        )
                    } catch (_: VaultCryptoException) {
                        VaultBackupExportResult.Failed(VaultFailureReason.IO)
                    } catch (_: IOException) {
                        VaultBackupExportResult.Failed(VaultFailureReason.IO)
                    } catch (_: Exception) {
                        VaultBackupExportResult.Failed(VaultFailureReason.IO)
                    }
                }
                is VerifiedPinOutcome.WrongPin -> VaultBackupExportResult.WrongPin(
                    failedAttempts = verified.failure.failedAttempts,
                    remainingCooldownMillis = verified.failure.remainingCooldownMillis,
                    attemptsUntilNextWait = verified.failure.attemptsUntilNextWait
                )
                is VerifiedPinOutcome.LockedOut -> VaultBackupExportResult.LockedOut(
                    remainingCooldownMillis = verified.status.remainingCooldownMillis,
                    failedAttempts = verified.status.failedAttempts
                )
                is VerifiedPinOutcome.EscalatedRecovery -> VaultBackupExportResult.RequiresEscalatedRecovery
                is VerifiedPinOutcome.NeedsRecoveryCode ->
                    VaultBackupExportResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
                is VerifiedPinOutcome.Failed ->
                    VaultBackupExportResult.Failed(verified.reason)
            }
        }
    }

    override suspend fun restoreEncryptedBackup(
        input: InputStream,
        recoveryCode: CharArray,
        newPin: CharArray
    ): VaultBackupRestoreResult = withContext(Dispatchers.IO) {
        if (!VaultCrypto.isValidPinFormat(newPin)) {
            return@withContext VaultBackupRestoreResult.InvalidPinFormat
        }
        mutex.withLock {
            if (storage.envelope.exists() ||
                vaultedRows().any { storageFormatOf(it) == VaultStorageFormat.ENC_V1 }
            ) {
                return@withLock VaultBackupRestoreResult.Failed(VaultFailureReason.ALREADY_SET_UP)
            }
            if (!storage.ensureDirectories()) {
                return@withLock VaultBackupRestoreResult.Failed(VaultFailureReason.IO)
            }
            val stagingDir = File(storage.temp, "restore-${UUID.randomUUID()}")
            var decoded: VaultBackupArchive.DecodedBackup? = null
            try {
                decoded = try {
                    VaultBackupArchive.decodeAndStage(input, recoveryCode, stagingDir)
                } catch (_: VaultAuthenticationException) {
                    return@withLock VaultBackupRestoreResult.WrongRecoveryCode
                } catch (_: VaultFormatException) {
                    return@withLock VaultBackupRestoreResult.CorruptOrIncompatible
                } catch (_: IOException) {
                    return@withLock VaultBackupRestoreResult.CorruptOrIncompatible
                }
                val keystore = freshPinKeystore()
                val pinMixer = freshPinMixer()
                val l1Keystore = optionalL1Keystore()
                val newEnvelope = try {
                    VaultCrypto.buildV3FromBackupKeyset(
                        serializedKeyset = decoded.serializedKeyset,
                        recoveryEnvelope = decoded.recoveryHeader,
                        recoverySecret = recoveryCode,
                        newPin = newPin,
                        keystore = keystore,
                        pinMixer = pinMixer,
                        l1Keystore = l1Keystore,
                        l1Optional = true
                    )
                } catch (_: VaultCryptoException) {
                    if (keystore.isAvailable()) runCatching { keystore.deleteKey() }
                    if (pinMixer.isAvailable()) runCatching { pinMixer.deleteKey() }
                    VaultCrypto.buildV3FromBackupKeyset(
                        serializedKeyset = decoded.serializedKeyset,
                        recoveryEnvelope = decoded.recoveryHeader,
                        recoverySecret = recoveryCode,
                        newPin = newPin,
                        keystore = keystore,
                        pinMixer = pinMixer,
                        l1Keystore = l1Keystore,
                        l1Optional = true
                    )
                }
                val aead = VaultCrypto.openWithPin(newEnvelope, newPin, keystore, pinMixer)
                decoded.items.forEach { staged ->
                    val dest = storage.ciphertext(staged.entry.id)
                    dest.delete()
                    if (!staged.stagedFile.renameTo(dest)) {
                        staged.stagedFile.copyTo(dest, overwrite = true)
                        staged.stagedFile.delete()
                    }
                    val restoredTask = DownloadTask(
                        id = staged.entry.id,
                        title = staged.entry.title,
                        sourceUrl = "vault://backup/${staged.entry.id}",
                        format = staged.entry.mimeType.substringAfter('/').uppercase(),
                        quality = "",
                        totalBytes = staged.entry.plaintextSize,
                        downloadedBytes = staged.entry.plaintextSize,
                        status = DownloadStatus.COMPLETED,
                        fileName = staged.entry.fileName,
                        mimeType = staged.entry.mimeType,
                        destinationPath = dest.absolutePath,
                        vaulted = true,
                        visibleInDownloads = false,
                        preVaultVisibleInDownloads = null,
                        storageFormat = VaultStorageFormat.ENC_V1,
                        plaintextSize = staged.entry.plaintextSize,
                        createdAt = staged.entry.createdAt,
                        updatedAt = staged.entry.updatedAt
                    )
                    VaultMetadataStore.write(
                        streamingAead = aead,
                        destination = storage.metadata(staged.entry.id),
                        tempFile = storage.metadataTemp(staged.entry.id),
                        taskId = staged.entry.id,
                        metadata = VaultItemMetadata(
                            title = restoredTask.title,
                            fileName = restoredTask.fileName,
                            sourceUrl = restoredTask.sourceUrl,
                            pageUrl = null,
                            mimeType = restoredTask.mimeType
                        )
                    )
                    dao.upsert(
                        VaultMetadataStore.toRedactedTask(
                            task = restoredTask,
                            destinationPath = dest.absolutePath,
                            plaintextSize = staged.entry.plaintextSize,
                            preVaultVisibleInDownloads = null,
                            originalFileName = restoredTask.fileName,
                            originalMimeType = restoredTask.mimeType,
                            contentSha256 = null
                        ).toEntity()
                    )
                }
                storage.envelope.write(newEnvelope)
                pinLockout.clear()
                session.unlock(aead)
                VaultBackupRestoreResult.Restored(
                    itemCount = decoded.items.size,
                    attachedL1SystemLock = newEnvelope.hasL1Slot
                )
            } catch (_: VaultKeyUnavailableException) {
                VaultBackupRestoreResult.Failed(VaultFailureReason.KEYSTORE_UNAVAILABLE)
            } catch (_: VaultFormatException) {
                VaultBackupRestoreResult.InvalidPinFormat
            } catch (_: Exception) {
                VaultBackupRestoreResult.Failed(VaultFailureReason.IO)
            } finally {
                decoded?.serializedKeyset?.fill(0)
                stagingDir.deleteRecursively()
            }
        }
    }

    // ---------------------------------------------------------------------
    // Gallery import, in-memory thumbnails & image reader
    // ---------------------------------------------------------------------

    override suspend fun importGalleryMedia(
        uris: List<Uri>,
        onProgress: (VaultGalleryImportProgress) -> Unit,
        isCanceled: () -> Boolean
    ): VaultGalleryImportResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext VaultGalleryImportResult(imported = 0, skipped = 0, failed = 0)
        }
        mutex.withLock {
            if (!storage.envelope.exists()) {
                return@withLock VaultGalleryImportResult(
                    imported = 0,
                    failed = uris.size,
                    itemOutcomes = uris.map {
                        VaultImportItemOutcome(it, it.lastPathSegment.orEmpty(), VaultImportItemStatus.FAILED)
                    }
                )
            }
            val aead = session.currentAead()
                ?: return@withLock VaultGalleryImportResult(
                    imported = 0,
                    failed = uris.size,
                    itemOutcomes = uris.map {
                        VaultImportItemOutcome(it, it.lastPathSegment.orEmpty(), VaultImportItemStatus.FAILED)
                    }
                )
            if (!storage.ensureDirectories()) {
                return@withLock VaultGalleryImportResult(
                    imported = 0,
                    failed = uris.size,
                    itemOutcomes = uris.map {
                        VaultImportItemOutcome(it, it.lastPathSegment.orEmpty(), VaultImportItemStatus.FAILED)
                    }
                )
            }
            val resolver = context.contentResolver
            val metas = uris.map { queryUriMeta(resolver, it) }
            val available = availableBytesProvider.availableBytes(storage.files)
            val totalKnownBytes = metas.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val requiredBytes = estimateRequiredVaultBytes(totalKnownBytes, uris.size)
            if (totalKnownBytes > 0L && available < requiredBytes) {
                return@withLock VaultGalleryImportResult(
                    imported = 0,
                    skipped = 0,
                    failed = uris.size,
                    insufficientSpace = true,
                    requiredBytes = requiredBytes,
                    availableBytes = available,
                    itemOutcomes = metas.map { meta ->
                        VaultImportItemOutcome(
                            uri = meta.uri,
                            displayName = meta.displayName ?: meta.uri.lastPathSegment.orEmpty(),
                            status = VaultImportItemStatus.FAILED
                        )
                    }
                )
            }

            val knownHashes = dao.vaultedNow().mapNotNullTo(HashSet()) { it.contentSha256 }
            val seenUris = HashSet<String>(uris.size)
            val outcomes = ArrayList<VaultImportItemOutcome>(uris.size)
            var imported = 0
            var skipped = 0
            var failed = 0
            var canceled = false

            for (index in metas.indices) {
                val meta = metas[index]
                val label = meta.displayName?.takeIf { it.isNotBlank() }
                    ?: meta.uri.lastPathSegment
                    ?: "item-${index + 1}"
                if (isCanceled()) {
                    canceled = true
                    outcomes.add(
                        VaultImportItemOutcome(meta.uri, label, VaultImportItemStatus.CANCELED)
                    )
                    continue
                }
                if (!seenUris.add(meta.uri.toString())) {
                    skipped++
                    outcomes.add(
                        VaultImportItemOutcome(meta.uri, label, VaultImportItemStatus.SKIPPED_DUPLICATE)
                    )
                    continue
                }
                onProgress(
                    VaultGalleryImportProgress(
                        currentIndex = index + 1,
                        totalItems = metas.size,
                        currentFileName = label,
                        currentBytesRead = 0L,
                        currentTotalBytes = meta.sizeBytes,
                        doneCount = imported,
                        skippedCount = skipped,
                        failedCount = failed
                    )
                )
                val outcome = importSingleMeta(
                    meta = meta,
                    displayLabel = label,
                    aead = aead,
                    resolver = resolver,
                    knownHashes = knownHashes,
                    onBytesProcessed = { read ->
                        onProgress(
                            VaultGalleryImportProgress(
                                currentIndex = index + 1,
                                totalItems = metas.size,
                                currentFileName = label,
                                currentBytesRead = read,
                                currentTotalBytes = meta.sizeBytes,
                                doneCount = imported,
                                skippedCount = skipped,
                                failedCount = failed
                            )
                        )
                    },
                    isCanceled = isCanceled
                )
                outcomes.add(outcome)
                when (outcome.status) {
                    VaultImportItemStatus.ADDED -> imported++
                    VaultImportItemStatus.SKIPPED_DUPLICATE -> skipped++
                    VaultImportItemStatus.FAILED -> failed++
                    VaultImportItemStatus.CANCELED -> canceled = true
                }
            }

            VaultGalleryImportResult(
                imported = imported,
                skipped = skipped,
                failed = failed,
                canceled = canceled,
                itemOutcomes = outcomes
            )
        }
    }

    override suspend fun loadThumbnailBitmap(
        taskId: String,
        maxDimensionPx: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        val task = dao.get(taskId)?.toDomain() ?: return@withContext null
        if (!task.vaulted || storageFormatOfTask(task) != VaultStorageFormat.ENC_V1) {
            return@withContext null
        }
        val aead = session.currentAead() ?: return@withContext null
        val source = File(task.destinationPath)
        VaultThumbnailDecoder.decodeThumbnail(
            ciphertext = source,
            streamingAead = aead,
            aad = VaultFileAad.forFile(task.id),
            plaintextSize = task.plaintextSize,
            mimeType = task.mimeType,
            maxDimensionPx = maxDimensionPx
        )
    }

    override suspend fun decryptTaskMetadata(tasks: List<DownloadTask>): List<DownloadTask> =
        withContext(Dispatchers.IO) {
            val aead = session.currentAead() ?: return@withContext tasks
            tasks.map { resolveTaskWithMetadata(it, aead) }
        }

    override suspend fun readDecryptedBytes(taskId: String, maxBytes: Int): ByteArray? =
        withContext(Dispatchers.IO) {
            val task = dao.get(taskId)?.toDomain() ?: return@withContext null
            if (!task.vaulted) return@withContext null
            val source = File(task.destinationPath)
            if (!source.isFile) return@withContext null
            if (storageFormatOfTask(task) == VaultStorageFormat.PLAIN_V1) {
                if (source.length() > maxBytes) return@withContext null
                return@withContext runCatching { source.readBytes() }.getOrNull()
            }
            val aead = session.currentAead() ?: return@withContext null
            if (task.plaintextSize > maxBytes.toLong()) return@withContext null
            val initialSize = task.plaintextSize.toInt().coerceIn(1024, maxBytes)
            val buffer = ByteArrayOutputStream(initialSize)
            runCatching {
                val read = VaultFileCipher.decryptToStream(
                    streamingAead = aead,
                    source = source,
                    output = buffer,
                    aad = VaultFileAad.forFile(task.id)
                )
                if (read > maxBytes.toLong()) null else buffer.toByteArray()
            }.getOrNull()
        }

    private data class UriImportMeta(
        val uri: Uri,
        val displayName: String?,
        val sizeBytes: Long
    )

    private suspend fun importSingleMeta(
        meta: UriImportMeta,
        displayLabel: String,
        aead: com.google.crypto.tink.StreamingAead,
        resolver: android.content.ContentResolver,
        knownHashes: MutableSet<String>,
        onBytesProcessed: (Long) -> Unit,
        isCanceled: () -> Boolean
    ): VaultImportItemOutcome {
        val uri = meta.uri
        val id = UUID.randomUUID().toString()
        val destination = storage.ciphertext(id)
        val partial = storage.partial(id)
        return try {
            val mimeType = resolveImportMimeType(resolver, uri, meta.displayName)
            val safeFileName = safeImportFileName(meta.displayName, mimeType, id)
            val title = safeFileName.substringBeforeLast('.', safeFileName).ifBlank { safeFileName }
            destination.delete()
            partial.delete()
            val stats = resolver.openInputStream(uri)?.use { input ->
                VaultFileCipher.encryptFromStreamWithHash(
                    streamingAead = aead,
                    input = input,
                    destination = partial,
                    aad = VaultFileAad.forFile(id),
                    onBytesProcessed = onBytesProcessed,
                    isCanceled = isCanceled
                )
            } ?: return VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.FAILED)

            if (stats.plaintextLength <= 0L) {
                partial.delete()
                return VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.FAILED)
            }
            if (stats.sha256Hex in knownHashes) {
                partial.delete()
                return VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.SKIPPED_DUPLICATE)
            }
            val verified = VaultFileCipher.verify(
                streamingAead = aead,
                source = partial,
                aad = VaultFileAad.forFile(id),
                expectedLength = stats.plaintextLength,
                isCanceled = isCanceled
            )
            if (!verified) {
                partial.delete()
                return VaultImportItemOutcome(
                    uri = uri,
                    displayName = displayLabel,
                    status = if (isCanceled()) VaultImportItemStatus.CANCELED else VaultImportItemStatus.FAILED
                )
            }
            if (isCanceled()) {
                partial.delete()
                return VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.CANCELED)
            }
            if (!partial.renameTo(destination)) {
                throw IOException("Encrypted gallery import could not be placed")
            }
            val now = System.currentTimeMillis()
            val fullTask = DownloadTask(
                id = id,
                title = title,
                sourceUrl = "gallery://$id",
                format = mimeType.substringAfter('/').uppercase(),
                quality = "",
                totalBytes = stats.plaintextLength,
                downloadedBytes = stats.plaintextLength,
                status = DownloadStatus.COMPLETED,
                fileName = safeFileName,
                mimeType = mimeType,
                destinationPath = destination.absolutePath,
                vaulted = true,
                visibleInDownloads = false,
                preVaultVisibleInDownloads = null,
                storageFormat = VaultStorageFormat.ENC_V1,
                plaintextSize = stats.plaintextLength,
                createdAt = now,
                updatedAt = now,
                contentSha256 = stats.sha256Hex
            )
            VaultMetadataStore.write(
                streamingAead = aead,
                destination = storage.metadata(id),
                tempFile = storage.metadataTemp(id),
                taskId = id,
                metadata = VaultItemMetadata(
                    title = title,
                    fileName = safeFileName,
                    sourceUrl = fullTask.sourceUrl,
                    pageUrl = null,
                    mimeType = mimeType
                )
            )
            dao.upsert(
                VaultMetadataStore.toRedactedTask(
                    task = fullTask,
                    destinationPath = destination.absolutePath,
                    plaintextSize = stats.plaintextLength,
                    preVaultVisibleInDownloads = null,
                    originalFileName = safeFileName,
                    originalMimeType = mimeType,
                    contentSha256 = stats.sha256Hex
                ).toEntity()
            )
            knownHashes.add(stats.sha256Hex)
            VaultImportItemOutcome(
                uri = uri,
                displayName = safeFileName,
                status = VaultImportItemStatus.ADDED,
                taskId = id,
                mimeType = mimeType
            )
        } catch (_: CancellationException) {
            partial.delete()
            destination.delete()
            storage.metadataTemp(id).delete()
            storage.metadata(id).delete()
            VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.CANCELED)
        } catch (_: Exception) {
            partial.delete()
            destination.delete()
            storage.metadataTemp(id).delete()
            storage.metadata(id).delete()
            VaultImportItemOutcome(uri, displayLabel, VaultImportItemStatus.FAILED)
        }
    }

    private fun estimateRequiredVaultBytes(totalPlainBytes: Long, itemCount: Int): Long {
        if (totalPlainBytes <= 0L) return 0L
        val segments = totalPlainBytes / 4080L + itemCount.toLong()
        val overhead = segments * 16L + itemCount.toLong() * 256L
        return totalPlainBytes + overhead + MIN_IMPORT_FREE_HEADROOM_BYTES
    }

    private fun queryUriMeta(resolver: android.content.ContentResolver, uri: Uri): UriImportMeta {
        var displayName: String? = null
        var size = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return UriImportMeta(
            uri = uri,
            displayName = displayName ?: uri.lastPathSegment,
            sizeBytes = size
        )
    }

    private fun resolveImportMimeType(
        resolver: android.content.ContentResolver,
        uri: Uri,
        displayName: String?
    ): String {
        val reported = resolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
        if (reported != null) return reported
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        RAW_AND_MEDIA_MIME_TYPES[ext]?.let { return it }
        val mapped = if (ext.isNotBlank()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
        return mapped ?: "video/mp4"
    }

    private fun safeImportFileName(displayName: String?, mimeType: String, fallbackId: String): String {
        val defaultExt = when {
            mimeType.startsWith("image/", ignoreCase = true) ->
                mimeType.substringAfter('/').substringBefore(';')
                    .removePrefix("x-adobe-")
                    .removePrefix("x-canon-")
                    .removePrefix("x-nikon-")
                    .removePrefix("x-sony-")
                    .removePrefix("x-fuji-")
                    .removePrefix("x-panasonic-")
                    .removePrefix("x-olympus-")
                    .removePrefix("x-pentax-")
                    .removePrefix("x-samsung-")
                    .ifBlank { "jpg" }
            mimeType.startsWith("audio/", ignoreCase = true) -> "m4a"
            else -> "mp4"
        }
        val raw = displayName?.substringAfterLast('/')?.trim().orEmpty()
        val ext = raw.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 6 } ?: defaultExt
        val stemSource = if (raw.contains('.')) raw.substringBeforeLast('.') else raw
        val cleanStem = UrlValidator.safeFileName(stemSource).ifBlank { "vault-${fallbackId.take(8)}" }
        return "$cleanStem.$ext"
    }

    override fun lock() {
        session.lock()
    }

    override fun isUnlocked(): Boolean = session.isUnlocked()

    // ---------------------------------------------------------------------
    // Migration
    // ---------------------------------------------------------------------

    override suspend fun migrateLegacyItems(
        onProgress: (done: Int, total: Int) -> Unit
    ): VaultMigrationResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val aead = session.currentAead()
                ?: return@withContext VaultMigrationResult(
                    migrated = 0,
                    failed = 0,
                    remaining = legacyCount()
                )
            recoverJournalsLocked(aead)
            val rows = vaultedRows().filter {
                storageFormatOf(it) == VaultStorageFormat.PLAIN_V1
            }
            var migrated = 0
            var failed = 0
            rows.forEachIndexed { index, task ->
                if (migrateOne(task, aead)) migrated++ else failed++
                onProgress(index + 1, rows.size)
            }
            VaultMigrationResult(
                migrated = migrated,
                failed = failed,
                remaining = legacyCount()
            )
        }
    }

    private suspend fun migrateOne(task: DownloadTask, aead: com.google.crypto.tink.StreamingAead): Boolean {
        val source = File(task.destinationPath)
        if (!source.isFile) return false
        val destination = storage.ciphertext(task.id)
        val partial = storage.partial(task.id)
        val journal = storage.writeJournal(
            task.id,
            source,
            destination,
            VaultStorage.MODE_ENCRYPT
        ) ?: return false
        return try {
            destination.delete()
            partial.delete()
            val length = VaultFileCipher.encrypt(
                aead,
                source,
                partial,
                VaultFileAad.forFile(task.id)
            )
            if (!VaultFileCipher.verify(aead, partial, VaultFileAad.forFile(task.id), length)) {
                throw IOException("Encrypted migration copy did not verify")
            }
            if (!partial.renameTo(destination)) {
                throw IOException("Encrypted migration copy could not be placed")
            }
            val originalName = task.fileName.ifBlank { source.name }
            VaultMetadataStore.write(
                streamingAead = aead,
                destination = storage.metadata(task.id),
                tempFile = storage.metadataTemp(task.id),
                taskId = task.id,
                metadata = VaultItemMetadata(
                    title = task.title,
                    fileName = originalName,
                    sourceUrl = task.sourceUrl,
                    pageUrl = task.pageUrl,
                    mimeType = task.mimeType,
                    artist = task.artist
                )
            )
            val committed = runCatching {
                dao.upsert(
                    VaultMetadataStore.toRedactedTask(
                        task = task,
                        destinationPath = destination.absolutePath,
                        plaintextSize = length,
                        preVaultVisibleInDownloads = task.preVaultVisibleInDownloads,
                        originalFileName = originalName,
                        originalMimeType = task.mimeType,
                        contentSha256 = task.contentSha256
                    ).toEntity()
                )
            }.isSuccess
            if (!committed) {
                destination.delete()
                storage.metadata(task.id).delete()
                journal.delete()
                return false
            }
            if (source.delete()) journal.delete()
            true
        } catch (_: Exception) {
            partial.delete()
            destination.delete()
            storage.metadataTemp(task.id).delete()
            storage.metadata(task.id).delete()
            journal.delete()
            false
        }
    }

    // ---------------------------------------------------------------------
    // Move / restore / delete (VaultRepository)
    // ---------------------------------------------------------------------

    override suspend fun reconcile() = withContext(Dispatchers.IO) {
        legacy.reconcile()
        mutex.withLock {
            recoverJournalsLocked(session.currentAead())
            storage.cleanStaleTempFiles()
            removeOrphanCiphertexts()
        }
    }

    override suspend fun moveToVault(task: DownloadTask): VaultResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            recoverJournalsLocked(session.currentAead())
            if (task.vaulted) return@withLock VaultResult.Success
            if (!storage.envelope.exists()) return@withLock VaultResult.NotSetUp
            val aead = session.currentAead() ?: return@withLock VaultResult.Locked
            val isContentUri = task.destinationPath.startsWith("content://")
            val contentUri = if (isContentUri) Uri.parse(task.destinationPath) else null
            val source = if (isContentUri) null else File(task.destinationPath)
            if (source != null && !source.isFile) return@withLock VaultResult.MissingFile
            if (!storage.ensureDirectories()) {
                return@withLock VaultResult.CopyFailed("vault directories are unavailable")
            }
            val destination = storage.ciphertext(task.id)
            val partial = storage.partial(task.id)
            val journal = if (source != null) {
                storage.writeJournal(
                    task.id,
                    source,
                    destination,
                    VaultStorage.MODE_ENCRYPT
                ) ?: return@withLock VaultResult.CopyFailed("move journal could not be written")
            } else {
                null
            }
            try {
                destination.delete()
                partial.delete()
                val inputStream = if (contentUri != null) {
                    context.contentResolver.openInputStream(contentUri)
                        ?: return@withLock VaultResult.MissingFile
                } else {
                    source!!.inputStream()
                }
                val stats = inputStream.use { input ->
                    VaultFileCipher.encryptFromStreamWithHash(
                        streamingAead = aead,
                        input = input,
                        destination = partial,
                        aad = VaultFileAad.forFile(task.id)
                    )
                }
                val length = stats.plaintextLength
                if (!VaultFileCipher.verify(aead, partial, VaultFileAad.forFile(task.id), length)) {
                    throw IOException("Encrypted copy did not verify")
                }
                if (!partial.renameTo(destination)) {
                    throw IOException("Encrypted copy could not be placed")
                }
                val originalFileName = task.fileName.ifBlank {
                    source?.name ?: "${task.id}.mp4"
                }
                VaultMetadataStore.write(
                    streamingAead = aead,
                    destination = storage.metadata(task.id),
                    tempFile = storage.metadataTemp(task.id),
                    taskId = task.id,
                    metadata = VaultItemMetadata(
                        title = task.title,
                        fileName = originalFileName,
                        sourceUrl = task.sourceUrl,
                        pageUrl = task.pageUrl,
                        mimeType = task.mimeType,
                        artist = task.artist
                    )
                )
                val committed = runCatching {
                    dao.upsert(
                        VaultMetadataStore.toRedactedTask(
                            task = task,
                            destinationPath = destination.absolutePath,
                            plaintextSize = length,
                            preVaultVisibleInDownloads = task.visibleInDownloads,
                            originalFileName = originalFileName,
                            originalMimeType = task.mimeType,
                            contentSha256 = stats.sha256Hex
                        ).toEntity()
                    )
                }.isSuccess
                if (!committed) {
                    destination.delete()
                    storage.metadata(task.id).delete()
                    journal?.delete()
                    return@withLock VaultResult.CopyFailed("database commit failed")
                }
                // Room now points at the ciphertext. A failed plaintext delete
                // is retried by journal recovery (or best-effort for SAF), never
                // reported as a failed move: the item is safely inside the vault.
                if (source != null) {
                    if (source.delete()) {
                        journal?.delete()
                        runCatching { publicMediaPublisher.remove(source.absolutePath) }
                    }
                } else if (contentUri != null) {
                    runCatching {
                        android.provider.DocumentsContract.deleteDocument(context.contentResolver, contentUri)
                    }.onFailure {
                        runCatching { context.contentResolver.delete(contentUri, null, null) }
                    }
                }
                // Post-commit side effects must not undo a durable move.
                runCatching { DownloadNotifications.cancelCompleted(context, task.id) }
                VaultResult.Success
            } catch (error: Exception) {
                partial.delete()
                destination.delete()
                storage.metadataTemp(task.id).delete()
                storage.metadata(task.id).delete()
                journal?.delete()
                VaultResult.CopyFailed(error.message)
            }
        }
    }

    override suspend fun restore(taskId: String): VaultResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val task = dao.get(taskId)?.toDomain() ?: return@withLock VaultResult.MissingFile
            if (!task.vaulted) return@withLock VaultResult.Success
            if (storageFormatOfTask(task) == VaultStorageFormat.PLAIN_V1) {
                return@withLock legacy.restore(taskId)
            }
            recoverJournalsLocked(session.currentAead())
            val aead = session.currentAead() ?: return@withLock VaultResult.Locked
            val resolvedTask = resolveTaskWithMetadata(task, aead)
            val ciphertext = File(resolvedTask.destinationPath)
            if (!ciphertext.isFile) return@withLock VaultResult.MissingFile
            val root = publicRoot(resolvedTask.mimeType)
                ?: return@withLock VaultResult.CopyFailed("download directory is unavailable")
            val preferred = resolvedTask.fileName.ifBlank { "${resolvedTask.id}.mp4" }.substringAfterLast('/')
            val destination = uniqueDestination(root, preferred)
            val journal = storage.writeJournal(
                resolvedTask.id,
                ciphertext,
                destination,
                VaultStorage.MODE_DECRYPT
            ) ?: return@withLock VaultResult.CopyFailed("restore journal could not be written")
            // Decrypt straight to the final public name. A hidden
            // ".nova-restore" partial inside Movies/Nova makes Android's FUSE
            // layer try to insert an application/octet-stream row into
            // video/media, which API 33 rejects and turns into a failed
            // restore. The journal still makes an interrupted decrypt safe:
            // reconcile deletes an uncommitted destination while the
            // ciphertext remains authoritative.
            try {
                val written = VaultFileCipher.decrypt(
                    aead,
                    ciphertext,
                    destination,
                    VaultFileAad.forFile(resolvedTask.id)
                )
                if (written != resolvedTask.plaintextSize) {
                    throw IOException("Restored length does not match the vault record")
                }
            } catch (error: Exception) {
                destination.delete()
                publicMediaPublisher.remove(destination.absolutePath)
                journal.delete()
                return@withLock VaultResult.CopyFailed(error.message)
            }
            val committed = runCatching {
                dao.upsert(
                    resolvedTask.copy(
                        resolvedUrl = resolvedTask.resolvedUrl.ifBlank { resolvedTask.sourceUrl },
                        vaulted = false,
                        visibleInDownloads = resolvedTask.preVaultVisibleInDownloads ?: false,
                        preVaultVisibleInDownloads = null,
                        storageFormat = VaultStorageFormat.PLAIN_V1,
                        plaintextSize = 0L,
                        fileName = destination.name,
                        destinationPath = destination.absolutePath,
                        updatedAt = System.currentTimeMillis()
                    ).toEntity()
                )
            }.isSuccess
            if (!committed) {
                destination.delete()
                publicMediaPublisher.remove(destination.absolutePath)
                journal.delete()
                return@withLock VaultResult.CopyFailed("database commit failed")
            }
            // The restored file and its Room row are authoritative now;
            // MediaStore and ciphertext cleanup must not roll either back.
            runCatching {
                publicMediaPublisher.scan(destination.absolutePath, resolvedTask.mimeType)
            }
            runCatching {
                storage.metadataTemp(resolvedTask.id).delete()
                storage.metadata(resolvedTask.id).delete()
                if (ciphertext.delete()) journal.delete()
            }
            VaultResult.Success
        }
    }

    override suspend fun deleteVaulted(taskId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val task = dao.get(taskId)?.toDomain() ?: return@withLock
            if (storageFormatOfTask(task) == VaultStorageFormat.PLAIN_V1) {
                legacy.deleteVaulted(taskId)
                return@withLock
            }
            val file = File(task.destinationPath)
            storage.clearPartial(taskId)
            storage.metadataTemp(taskId).delete()
            storage.metadata(taskId).delete()
            if (!file.exists() || runCatching { file.delete() }.getOrDefault(false)) {
                dao.delete(taskId)
                DownloadNotifications.cancelCompleted(context, taskId)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Broken-vault reset
    // ---------------------------------------------------------------------

    override suspend fun resetEncryptedVault(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                session.lock()
                pinLockout.clear()
                storage.deleteEncryptedPayload()
                storage.envelope.delete()
                deleteHardwareVaultKeys()
                vaultedRows()
                    .filter { storageFormatOf(it) == VaultStorageFormat.ENC_V1 }
                    .forEach { dao.delete(it.id) }
                true
            }.getOrDefault(false)
        }
    }

    private sealed interface PinGateState {
        data class Ready(val envelope: VaultEnvelope) : PinGateState
        data class TimedLockout(val status: VaultPinLockoutStatus) : PinGateState
        data object EscalatedRecovery : PinGateState
        data class Error(val reason: VaultFailureReason) : PinGateState
    }

    private sealed interface VerifiedPinOutcome {
        class Verified(
            val envelope: VaultEnvelope,
            val keystore: VaultKeyWrapper,
            val pinMixer: VaultPinMixer?,
            val serializedKeyset: ByteArray
        ) : VerifiedPinOutcome {
            inline fun <T> useKeyset(block: () -> T): T = try {
                block()
            } finally {
                serializedKeyset.fill(0)
            }
        }
        data class WrongPin(val failure: VaultPinLockoutStatus) : VerifiedPinOutcome
        data class LockedOut(val status: VaultPinLockoutStatus) : VerifiedPinOutcome
        data object EscalatedRecovery : VerifiedPinOutcome
        data object NeedsRecoveryCode : VerifiedPinOutcome
        data class Failed(val reason: VaultFailureReason) : VerifiedPinOutcome
    }

    private fun checkPinEnvelopeAndLockout(requireUnlocked: Boolean): PinGateState {
        if (requireUnlocked && !session.isUnlocked()) {
            return PinGateState.Error(VaultFailureReason.LOCKED)
        }
        val lockout = pinLockout.status()
        if (lockout.requiresEscalatedRecovery) {
            if (requireUnlocked) session.lock()
            return PinGateState.EscalatedRecovery
        }
        if (lockout.isLockedOut) {
            if (requireUnlocked) session.lock()
            return PinGateState.TimedLockout(lockout)
        }
        val envelope = try {
            storage.envelope.read()
        } catch (_: VaultFormatException) {
            return PinGateState.Error(VaultFailureReason.BROKEN)
        } ?: return PinGateState.Error(VaultFailureReason.IO)
        if (!isPinEnvelope(envelope)) {
            return PinGateState.Error(VaultFailureReason.IO)
        }
        return PinGateState.Ready(envelope)
    }

    private fun verifyUnlockedPinEnvelope(pin: CharArray): VerifiedPinOutcome {
        return when (val gate = checkPinEnvelopeAndLockout(requireUnlocked = true)) {
            is PinGateState.EscalatedRecovery -> VerifiedPinOutcome.EscalatedRecovery
            is PinGateState.TimedLockout -> VerifiedPinOutcome.LockedOut(gate.status)
            is PinGateState.Error -> VerifiedPinOutcome.Failed(gate.reason)
            is PinGateState.Ready -> {
                val envelope = gate.envelope
                val keystore = pinKeystore(envelope)
                val pinMixer = pinMixerForEnvelope(envelope)
                if (!keystore.isAvailable() || (pinMixer != null && !pinMixer.isAvailable())) {
                    return VerifiedPinOutcome.NeedsRecoveryCode
                }
                try {
                    val serialized = VaultCrypto.unwrapPinRaw(envelope, pin, keystore, pinMixer)
                    pinLockout.recordSuccess()
                    VerifiedPinOutcome.Verified(envelope, keystore, pinMixer, serialized)
                } catch (_: VaultAuthenticationException) {
                    val failure = pinLockout.recordFailure()
                    if (failure.requiresEscalatedRecovery) {
                        session.lock()
                        VerifiedPinOutcome.EscalatedRecovery
                    } else if (failure.isLockedOut) {
                        session.lock()
                        VerifiedPinOutcome.LockedOut(failure)
                    } else {
                        VerifiedPinOutcome.WrongPin(failure)
                    }
                } catch (_: VaultKeyUnavailableException) {
                    VerifiedPinOutcome.NeedsRecoveryCode
                } catch (_: VaultFormatException) {
                    VerifiedPinOutcome.Failed(VaultFailureReason.INVALID_PIN)
                } catch (_: VaultCryptoException) {
                    VerifiedPinOutcome.Failed(VaultFailureReason.IO)
                }
            }
        }
    }

    private fun isPinEnvelope(envelope: VaultEnvelope): Boolean =
        envelope.version == VaultEnvelopeFormat.VERSION_PIN ||
            envelope.version == VaultEnvelopeFormat.VERSION_LADDER

    private fun freshPinKeystore(): VaultKeyWrapper =
        keystoreFactory.create(requireUserAuthentication = false, alias = VaultCrypto.PIN_KEYSTORE_ALIAS)

    private fun pinKeystore(envelope: VaultEnvelope): VaultKeyWrapper =
        keystoreFactory.create(
            requireUserAuthentication = false,
            alias = envelope.keystoreAlias.ifBlank { VaultCrypto.PIN_KEYSTORE_ALIAS }
        )

    private fun v1Keystore(): VaultKeyWrapper =
        keystoreFactory.create(requireUserAuthentication = true, alias = VaultCrypto.KEYSTORE_ALIAS)

    private fun l1Keystore(envelope: VaultEnvelope): VaultKeyWrapper =
        keystoreFactory.create(
            requireUserAuthentication = true,
            alias = envelope.l1KeystoreAlias.ifBlank { VaultCrypto.L1_KEYSTORE_ALIAS }
        )

    private fun optionalL1Keystore(): VaultKeyWrapper? =
        if (secureLock.isSecure()) {
            keystoreFactory.create(requireUserAuthentication = true, alias = VaultCrypto.L1_KEYSTORE_ALIAS)
        } else {
            null
        }

    private fun freshPinMixer(): VaultPinMixer =
        pinMixerFactory.create(VaultCrypto.PIN_HMAC_ALIAS)

    private fun pinMixerForEnvelope(envelope: VaultEnvelope): VaultPinMixer? =
        if (envelope.version == VaultEnvelopeFormat.VERSION_LADDER) {
            pinMixerFactory.create(envelope.hmacAlias.ifBlank { VaultCrypto.PIN_HMAC_ALIAS })
        } else {
            null
        }

    private fun deleteHardwareVaultKeys() {
        listOf(
            keystoreFactory.create(true, VaultCrypto.KEYSTORE_ALIAS),
            keystoreFactory.create(false, VaultCrypto.PIN_KEYSTORE_ALIAS),
            keystoreFactory.create(true, VaultCrypto.L1_KEYSTORE_ALIAS)
        ).forEach { wrapper ->
            if (wrapper.isAvailable()) runCatching { wrapper.deleteKey() }
        }
        val mixer = pinMixerFactory.create(VaultCrypto.PIN_HMAC_ALIAS)
        if (mixer.isAvailable()) runCatching { mixer.deleteKey() }
    }

    // ---------------------------------------------------------------------
    // Recovery
    // ---------------------------------------------------------------------

    /**
     * Restores the filesystem/Room pairing after a process kill.
     *
     * The journal says what was being attempted; the row says whether Room
     * committed. Four states are possible per journal:
     *  - committed move/migration: drop the plaintext, keep the ciphertext;
     *  - uncommitted move/migration: drop the ciphertext, keep the plaintext;
     *  - committed restore: drop the ciphertext, keep the public file;
     *  - uncommitted restore: drop the restored plaintext, keep the ciphertext.
     * A row that no longer exists makes the destination disposable.
     */
    private suspend fun recoverJournalsLocked(aead: com.google.crypto.tink.StreamingAead?) {
        storage.journals.listFiles { file -> file.extension == "enc" }.orEmpty()
            .forEach { journalFile ->
                val journal = storage.readJournal(journalFile)
                if (journal == null) {
                    journalFile.delete()
                    return@forEach
                }
                val row = dao.get(journal.id)?.toDomain()
                when (journal.mode) {
                    VaultStorage.MODE_ENCRYPT -> recoverEncryptJournal(journal, row, aead)
                    VaultStorage.MODE_DECRYPT -> recoverDecryptJournal(journal, row)
                    else -> journalFile.delete()
                }
            }
    }

    private suspend fun recoverEncryptJournal(
        journal: VaultStorage.Journal,
        row: DownloadTask?,
        aead: com.google.crypto.tink.StreamingAead?
    ) {
        val journalFile = storage.journal(journal.id)
        if (row == null) {
            // The row was deleted while the move was in flight. The public
            // source is the user's file; the uncommitted ciphertext is not.
            journal.destination.delete()
            storage.metadata(journal.id).delete()
            storage.metadataTemp(journal.id).delete()
            storage.partial(journal.id).delete()
            journalFile.delete()
            return
        }
        val committed = row.vaulted &&
            storageFormatOfTask(row) == VaultStorageFormat.ENC_V1 &&
            row.destinationPath == journal.destination.absolutePath
        if (committed) {
            if (journal.source.delete()) journalFile.delete()
            return
        }
        if (journal.source.isFile) {
            // Room never committed: the plaintext remains authoritative.
            journal.destination.delete()
            storage.metadata(journal.id).delete()
            storage.metadataTemp(journal.id).delete()
            storage.partial(journal.id).delete()
            journalFile.delete()
            return
        }
        // The source vanished but the row still says PLAIN_V1. This should be
        // impossible (Room commits before the source is deleted); verify the
        // ciphertext before adopting it, and leave it untouched when locked.
        if (aead != null && journal.destination.isFile) {
            val length = row.plaintextSize
            if (VaultFileCipher.verify(
                    aead,
                    journal.destination,
                    VaultFileAad.forFile(row.id),
                    length
                )
            ) {
                val originalFileName = row.fileName.ifBlank { journal.source.name }
                if (!storage.metadata(row.id).isFile) {
                    VaultMetadataStore.write(
                        streamingAead = aead,
                        destination = storage.metadata(row.id),
                        tempFile = storage.metadataTemp(row.id),
                        taskId = row.id,
                        metadata = VaultItemMetadata(
                            title = row.title,
                            fileName = originalFileName,
                            sourceUrl = row.sourceUrl,
                            pageUrl = row.pageUrl,
                            mimeType = row.mimeType,
                            artist = row.artist
                        )
                    )
                }
                dao.upsert(
                    VaultMetadataStore.toRedactedTask(
                        task = row,
                        destinationPath = journal.destination.absolutePath,
                        plaintextSize = length,
                        preVaultVisibleInDownloads = row.visibleInDownloads,
                        originalFileName = originalFileName,
                        originalMimeType = row.mimeType,
                        contentSha256 = row.contentSha256
                    ).toEntity()
                )
                journalFile.delete()
            } else {
                journal.destination.delete()
                storage.metadata(row.id).delete()
                journalFile.delete()
            }
        }
    }

    private suspend fun recoverDecryptJournal(
        journal: VaultStorage.Journal,
        row: DownloadTask?
    ) {
        val journalFile = storage.journal(journal.id)
        if (row == null) {
            journal.destination.delete()
            journal.source.delete()
            storage.metadata(journal.id).delete()
            journalFile.delete()
            return
        }
        val committed = !row.vaulted &&
            storageFormatOfTask(row) == VaultStorageFormat.PLAIN_V1 &&
            row.destinationPath == journal.destination.absolutePath
        if (committed) {
            journal.source.delete()
            storage.metadata(journal.id).delete()
            publicMediaPublisher.scan(journal.destination.absolutePath, row.mimeType)
            journalFile.delete()
        } else {
            // Room still owns the ciphertext; the plaintext copy is a leftover.
            // Drop any MediaStore row FUSE created when the destination was
            // opened, then the file itself.
            journal.destination.delete()
            runCatching {
                publicMediaPublisher.remove(journal.destination.absolutePath)
            }
            journalFile.delete()
        }
    }

    private suspend fun removeOrphanCiphertexts() {
        val rows = vaultedRows()
        val referencedPaths = rows.map { it.destinationPath }.toSet()
        val referencedIds = rows.map { it.id }.toSet()
        storage.files.listFiles { file -> file.extension == "nova" || file.extension == "meta" }
            .orEmpty()
            .forEach { file ->
                val id = file.nameWithoutExtension
                val isReferenced = if (file.extension == "nova") {
                    file.absolutePath in referencedPaths
                } else {
                    id in referencedIds
                }
                if (!isReferenced && !storage.journal(id).exists()) {
                    file.delete()
                }
            }
    }

    private fun resolveTaskWithMetadata(
        task: DownloadTask,
        aead: com.google.crypto.tink.StreamingAead
    ): DownloadTask {
        if (storageFormatOfTask(task) != VaultStorageFormat.ENC_V1) return task
        val meta = VaultMetadataStore.read(aead, storage.metadata(task.id), task.id) ?: return task
        return task.copy(
            title = meta.title.ifBlank { task.title },
            fileName = meta.fileName.ifBlank { task.fileName },
            sourceUrl = meta.sourceUrl.ifBlank { task.sourceUrl },
            pageUrl = meta.pageUrl ?: task.pageUrl,
            mimeType = meta.mimeType.ifBlank { task.mimeType },
            artist = meta.artist.ifBlank { task.artist }
        )
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private suspend fun legacyCount(): Int =
        vaultedRows().count { storageFormatOf(it) == VaultStorageFormat.PLAIN_V1 }

    private suspend fun vaultedRows(): List<DownloadTask> =
        dao.vaultedNow().map { it.toDomain() }

    private fun storageFormatOf(task: DownloadTask): VaultStorageFormat = task.storageFormat

    private fun storageFormatOf(row: com.nova.downloader.core.database.DownloadEntity): VaultStorageFormat =
        runCatching { VaultStorageFormat.valueOf(row.storageFormat) }
            .getOrDefault(VaultStorageFormat.PLAIN_V1)

    private fun storageFormatOfTask(task: DownloadTask): VaultStorageFormat = task.storageFormat

    private fun publicRoot(mimeType: String): File? {
        val directory = when {
            mimeType.startsWith("audio/", ignoreCase = true) -> Environment.DIRECTORY_MUSIC
            mimeType.startsWith("image/", ignoreCase = true) -> Environment.DIRECTORY_PICTURES
            else -> Environment.DIRECTORY_MOVIES
        }
        @Suppress("DEPRECATION")
        val public = File(Environment.getExternalStoragePublicDirectory(directory), "Nova")
        if (public.isDirectory || public.mkdirs()) return public
        return context.getExternalFilesDir(directory)
            ?.takeIf { it.exists() || it.mkdirs() }
            ?: File(context.filesDir, "downloads").takeIf { it.exists() || it.mkdirs() }
    }

    private fun uniqueDestination(dir: File, preferredName: String): File {
        val name = preferredName.ifBlank { "restored" }
        val direct = File(dir, name)
        if (!direct.exists()) return direct
        val base = name.substringBeforeLast('.', name)
        val extension = name.substringAfterLast('.', "")
        var suffix = 2
        while (true) {
            val candidate = if (extension.isBlank()) File(dir, "$base ($suffix)")
            else File(dir, "$base ($suffix).$extension")
            if (!candidate.exists()) return candidate
            suffix++
        }
    }

    private companion object {
        const val MIN_IMPORT_FREE_HEADROOM_BYTES: Long = 4L * 1024L * 1024L
        val RAW_AND_MEDIA_MIME_TYPES: Map<String, String> = mapOf(
            "heic" to "image/heic",
            "heif" to "image/heif",
            "dng" to "image/x-adobe-dng",
            "cr2" to "image/x-canon-cr2",
            "cr3" to "image/x-canon-cr3",
            "nef" to "image/x-nikon-nef",
            "arw" to "image/x-sony-arw",
            "raf" to "image/x-fuji-raf",
            "rw2" to "image/x-panasonic-rw2",
            "orf" to "image/x-olympus-orf",
            "pef" to "image/x-pentax-pef",
            "srw" to "image/x-samsung-srw",
            "webp" to "image/webp",
            "avif" to "image/avif"
        )
    }
}

/** Provides free storage space in bytes for pre-import checks; injectable in tests. */
fun interface VaultAvailableBytesProvider {
    fun availableBytes(directory: File): Long
}

/**
 * Production keeps the Keystore wrapper creation behind a factory so tests can
 * substitute a pure-JVM AES-GCM wrapper without touching the Android Keystore.
 */
interface VaultKeystoreFactory {
    fun create(
        requireUserAuthentication: Boolean = true,
        alias: String? = null
    ): VaultKeyWrapper

    companion object {
        operator fun invoke(
            factory: () -> VaultKeyWrapper
        ): VaultKeystoreFactory = object : VaultKeystoreFactory {
            override fun create(
                requireUserAuthentication: Boolean,
                alias: String?
            ): VaultKeyWrapper = factory()
        }

        fun withAlias(
            factory: (requireUserAuthentication: Boolean, alias: String?) -> VaultKeyWrapper
        ): VaultKeystoreFactory = object : VaultKeystoreFactory {
            override fun create(
                requireUserAuthentication: Boolean,
                alias: String?
            ): VaultKeyWrapper = factory(requireUserAuthentication, alias)
        }
    }
}

/** Factory for hardware Keystore `HmacSHA256` PIN mixing. */
interface VaultPinMixerFactory {
    fun create(alias: String = VaultCrypto.PIN_HMAC_ALIAS): VaultPinMixer

    companion object {
        operator fun invoke(
            factory: () -> VaultPinMixer
        ): VaultPinMixerFactory = object : VaultPinMixerFactory {
            override fun create(alias: String): VaultPinMixer = factory()
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class VaultRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindVaultRepository(impl: EncryptedVaultRepository): VaultRepository

    @Binds
    @Singleton
    abstract fun bindVaultAdmin(impl: EncryptedVaultRepository): VaultAdmin

    @Binds
    @Singleton
    abstract fun bindVaultSecureLock(impl: AndroidVaultSecureLock): VaultSecureLock

    companion object {
        @Provides
        @Singleton
        fun provideKeystoreFactory(): VaultKeystoreFactory = object : VaultKeystoreFactory {
            override fun create(
                requireUserAuthentication: Boolean,
                alias: String?
            ): VaultKeyWrapper {
                val resolvedAlias = alias ?: if (requireUserAuthentication) {
                    VaultCrypto.KEYSTORE_ALIAS
                } else {
                    VaultCrypto.PIN_KEYSTORE_ALIAS
                }
                return com.nova.downloader.core.vault.crypto.AndroidKeystoreKeyWrapper(
                    alias = resolvedAlias,
                    requireUserAuthentication = requireUserAuthentication
                )
            }
        }

        @Provides
        @Singleton
        fun providePinMixerFactory(): VaultPinMixerFactory = object : VaultPinMixerFactory {
            override fun create(alias: String): VaultPinMixer = AndroidKeystorePinMixer(alias)
        }

        @Provides
        @Singleton
        fun provideAvailableBytesProvider(): VaultAvailableBytesProvider =
            VaultAvailableBytesProvider { directory ->
                val target = if (directory.exists()) directory else directory.parentFile ?: directory
                runCatching { target.usableSpace }.getOrDefault(0L)
            }

        @Provides
        @Singleton
        fun provideVaultPinLockout(
            @ApplicationContext context: Context
        ): VaultPinLockout = FileVaultPinLockout(VaultStorage(context).pinLockout)
    }
}
