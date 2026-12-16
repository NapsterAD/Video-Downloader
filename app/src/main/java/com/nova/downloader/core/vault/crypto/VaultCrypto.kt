package com.nova.downloader.core.vault.crypto

import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.streamingaead.PredefinedStreamingAeadParameters
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import java.security.GeneralSecurityException
import java.security.SecureRandom

/**
 * Creates and opens the vault envelope (`NOVAENV1` v1 screen-lock and
 * `NOVAENV2` v2 6-digit PIN + hardware Keystore).
 *
 * One Tink `AES256_GCM_HKDF_4KB` streaming keyset encrypts every vault file.
 * In v2 the serialized keyset is protected by two independent paths:
 *  - PIN + Hardware Keystore slot: the 6-digit PIN derives an AES-256 key via
 *    PBKDF2-HMAC-SHA256 ([PIN_PBKDF2_ITERATIONS]) that wraps the keyset, and a
 *    non-auth-bound Android Keystore key wraps that inner ciphertext so offline
 *    disk extraction cannot brute-force the 6-digit space without the TEE key.
 *  - Mandatory 160-bit recovery slot (HKDF-SHA256 + AES-256-GCM) for recovery
 *    or PIN reset.
 *
 * No raw DEK exists in either envelope format.
 */
object VaultCrypto {

    const val KEYSTORE_ALIAS = "nova.vault.kek.v1"
    const val PIN_KEYSTORE_ALIAS = "nova.vault.kek.pin.v2"
    const val PIN_HMAC_ALIAS = "nova.vault.hmac.pin.v3"
    const val L1_KEYSTORE_ALIAS = "nova.vault.kek.l1.v3"
    const val CUSTOM_PASSPHRASE_ITERATIONS = 600_000
    const val PIN_PBKDF2_ITERATIONS = 150_000
    const val RECOVERY_SALT_BYTES = 16
    const val PIN_SALT_BYTES = 16

    private val PIN_HMAC_DOMAIN = "nova-vault:pin-hmac:v3".toByteArray(Charsets.US_ASCII)
    private val BACKUP_MANIFEST_INFO = "nova-vault:backup-manifest:v1".toByteArray(Charsets.US_ASCII)
    private val random = SecureRandom()

    data class CreatedVault(
        val envelope: VaultEnvelope,
        /** Display-once code; null when the caller supplied a custom passphrase. */
        val recoveryCode: String?
    )

    /**
     * Creates a new envelope around a fresh Tink streaming keyset.
     *
     * The caller owns [customPassphrase] and should clear it after this call.
     * When it is null a generated code is returned in
     * [CreatedVault.recoveryCode] exactly once; NOVA does not store it.
     */
    fun create(
        keystore: VaultKeyWrapper,
        customPassphrase: CharArray? = null
    ): CreatedVault {
        val serialized = generateSerializedKeyset()
        val now = System.currentTimeMillis()
        val base = withRecoveryParams(
            envelope = VaultEnvelope(
                version = VaultEnvelopeFormat.VERSION,
                flags = 0,
                envelopeId = randomBytes(VaultEnvelopeFormat.ENVELOPE_ID_BYTES),
                createdAtMillis = now,
                updatedAtMillis = now,
                keysetFormat = VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO,
                keystoreAlias = keystore.alias,
                recoveryKdf = VaultEnvelopeFormat.KDF_HKDF_SHA256,
                recoveryCodeFormat = VaultEnvelopeFormat.CODE_CROCKFORD_160,
                recoverySalt = ByteArray(0),
                recoveryIterations = 0,
                keystoreNonce = ByteArray(0),
                keystoreWrappedKeyset = ByteArray(0),
                recoveryNonce = ByteArray(0),
                recoveryWrappedKeyset = ByteArray(0)
            ),
            customPassphrase = customPassphrase
        )
        return try {
            val keystoreWrapped = keystore.wrap(
                serialized,
                VaultEnvelopeCodec.keystoreAad(base)
            )
            wrapRecoverySlot(
                base.copy(
                    keystoreNonce = keystoreWrapped.nonce,
                    keystoreWrappedKeyset = keystoreWrapped.ciphertext
                ),
                serialized,
                customPassphrase
            )
        } finally {
            serialized.fill(0)
        }
    }

    /** Returns true when [pin] consists of exactly 6 ASCII digits (`0`-`9`). */
    fun isValidPinFormat(pin: CharArray): Boolean =
        pin.size == VaultEnvelopeFormat.PIN_LENGTH && pin.all { it in '0'..'9' }

    fun validatePinFormat(pin: CharArray) {
        if (!isValidPinFormat(pin)) {
            throw VaultFormatException("Vault PIN must be 6 ASCII digits")
        }
    }

    /**
     * Creates a PIN-protected vault envelope.
     *
     * When [pinMixer] is supplied (production path), creates `NOVAENV3` where
     * the 6-digit PIN is mixed inside hardware Android Keystore (`HmacSHA256`)
     * before PBKDF2 and outer AES-GCM Keystore wrapping, and optionally
     * attaches a parallel L1 system-lock slot if [l1Keystore] is provided.
     * When [pinMixer] is null, creates `NOVAENV2` for legacy/v2 tests.
     */
    fun createWithPin(
        keystore: VaultKeyWrapper,
        pin: CharArray,
        customPassphrase: CharArray? = null,
        pinMixer: VaultPinMixer? = null,
        l1Keystore: VaultKeyWrapper? = null,
        l1Optional: Boolean = false
    ): CreatedVault {
        validatePinFormat(pin)
        val serialized = generateSerializedKeyset()
        return try {
            wrapNewPinEnvelope(
                serializedKeyset = serialized,
                keystore = keystore,
                pinMixer = pinMixer,
                l1Keystore = l1Keystore,
                l1Optional = l1Optional,
                pin = pin,
                customPassphrase = customPassphrase
            )
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks a v1 auth-bound Keystore vault. May require recent device
     * credential confirmation.
     */
    fun openWithKeystore(
        envelope: VaultEnvelope,
        keystore: VaultKeyWrapper
    ): StreamingAead {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION) {
            throw VaultFormatException("Keystore-only unlock requires envelope v1")
        }
        registerTink()
        val serialized = unwrapKeystore(envelope, keystore)
        return try {
            parseStreamingAead(serialized)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks a `NOVAENV2` or `NOVAENV3` vault using the 6-digit [pin]
     * combined with the hardware [keystore] key and (for v3) [pinMixer].
     *
     * Throws [VaultKeyUnavailableException] when hardware Keystore keys are
     * missing/invalidated (caller falls back without charging PIN failures),
     * and [VaultAuthenticationException] when the PIN is wrong.
     */
    fun openWithPin(
        envelope: VaultEnvelope,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer? = null
    ): StreamingAead {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("PIN unlock requires envelope v2 or v3")
        }
        registerTink()
        val serialized = unwrapPinAndKeystore(envelope, pin, keystore, pinMixer)
        return try {
            parseStreamingAead(serialized)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks a `NOVAENV3` vault through the parallel L1 auth-bound Keystore
     * slot (device screen lock). Fails with [VaultKeyUnavailableException] if
     * the slot is absent, unauthenticated, or invalidated.
     */
    fun openWithL1(
        envelope: VaultEnvelope,
        l1Keystore: VaultKeyWrapper
    ): StreamingAead {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER || !envelope.hasL1Slot) {
            throw VaultKeyUnavailableException("System lock recovery slot is not configured")
        }
        registerTink()
        val serialized = unwrapL1(envelope, l1Keystore)
        return try {
            parseStreamingAead(serialized)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks with the generated recovery code or the advanced passphrase.
     * Works identically for v1, v2, and v3 envelopes.
     */
    fun openWithRecovery(
        envelope: VaultEnvelope,
        secret: CharArray
    ): StreamingAead {
        VaultEnvelopeCodec.validate(envelope)
        registerTink()
        val serialized = unwrapRecovery(envelope, secret)
        return try {
            parseStreamingAead(serialized)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Rotates the 6-digit PIN on a `NOVAENV2`/`NOVAENV3` envelope while keeping
     * encrypted media, any parallel L1 slot, and the L2 recovery slot valid.
     */
    fun changePin(
        envelope: VaultEnvelope,
        currentPin: CharArray,
        newPin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer? = null
    ): VaultEnvelope {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("PIN change requires envelope v2 or v3")
        }
        validatePinFormat(newPin)
        val serialized = unwrapPinAndKeystore(envelope, currentPin, keystore, pinMixer)
        return try {
            rewrapPinSlot(envelope, serialized, newPin, keystore, pinMixer)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks a `NOVAENV3` vault via the parallel L1 system-lock slot and binds
     * a new 6-digit PIN + hardware [keystore]/[pinMixer] slot, keeping the
     * existing L1 and L2 slots intact.
     */
    fun resetPinWithL1(
        envelope: VaultEnvelope,
        l1Keystore: VaultKeyWrapper,
        newPin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer
    ): VaultEnvelope {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER || !envelope.hasL1Slot) {
            throw VaultKeyUnavailableException("System lock recovery slot is not configured")
        }
        validatePinFormat(newPin)
        val serialized = unwrapL1(envelope, l1Keystore)
        return try {
            rewrapPinSlot(envelope, serialized, newPin, keystore, pinMixer)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Unlocks a PIN vault with the L2 recovery secret and binds a new 6-digit PIN
     * plus fresh hardware keys (and optional parallel L1 slot), preserving
     * encrypted media and the L2 recovery slot.
     */
    fun resetPinWithRecovery(
        envelope: VaultEnvelope,
        recoverySecret: CharArray,
        newPin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer? = null,
        l1Keystore: VaultKeyWrapper? = null,
        l1Optional: Boolean = false
    ): VaultEnvelope {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("PIN recovery reset requires envelope v2 or v3")
        }
        validatePinFormat(newPin)
        val serialized = unwrapRecovery(envelope, recoverySecret)
        return try {
            val upgraded = if (envelope.version == VaultEnvelopeFormat.VERSION_PIN && pinMixer != null) {
                val baseV3 = envelope.copy(
                    version = VaultEnvelopeFormat.VERSION_LADDER,
                    recoverySalt = randomBytes(RECOVERY_SALT_BYTES)
                )
                val recoveryWrapped = wrapRecoverySlotWithSecret(baseV3, serialized, recoverySecret)
                rewrapPinSlot(recoveryWrapped, serialized, newPin, keystore, pinMixer)
            } else {
                rewrapPinSlot(envelope, serialized, newPin, keystore, pinMixer)
            }
            if (upgraded.version == VaultEnvelopeFormat.VERSION_LADDER) {
                maybeAttachL1Slot(upgraded, serialized, l1Keystore, l1Optional)
            } else {
                upgraded
            }
        } finally {
            serialized.fill(0)
        }
    }

    /** Attaches or refreshes the parallel L1 system-lock slot using the current PIN. */
    fun attachL1WithPin(
        envelope: VaultEnvelope,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer,
        l1Keystore: VaultKeyWrapper
    ): VaultEnvelope {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER) {
            throw VaultFormatException("Parallel L1 slot requires envelope v3")
        }
        val serialized = unwrapPinAndKeystore(envelope, pin, keystore, pinMixer)
        return try {
            attachL1SlotInternal(envelope, serialized, l1Keystore)
        } finally {
            serialized.fill(0)
        }
    }

    /** Upgrades v1 (`NOVAENV1`) screen-lock envelope to PIN envelope without re-encrypting files. */
    fun upgradeV1ToPin(
        envelope: VaultEnvelope,
        v1Keystore: VaultKeyWrapper,
        newPin: CharArray,
        pinKeystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer? = null,
        l1Keystore: VaultKeyWrapper? = null,
        l1Optional: Boolean = false
    ): CreatedVault {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION) {
            throw VaultFormatException("V1-to-PIN upgrade requires envelope v1")
        }
        validatePinFormat(newPin)
        val serialized = unwrapKeystore(envelope, v1Keystore)
        return try {
            wrapNewPinEnvelope(
                serializedKeyset = serialized,
                keystore = pinKeystore,
                pinMixer = pinMixer,
                l1Keystore = l1Keystore,
                l1Optional = l1Optional,
                pin = newPin,
                customPassphrase = null,
                createdAtMillis = envelope.createdAtMillis
            )
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Replaces the recovery secret on a v1 envelope without re-encrypting media.
     */
    fun changeRecovery(
        envelope: VaultEnvelope,
        keystore: VaultKeyWrapper,
        newPassphrase: CharArray? = null
    ): CreatedVault {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION) {
            throw VaultFormatException("Keystore-only recovery rotation requires envelope v1")
        }
        val serialized = unwrapKeystore(envelope, keystore)
        return try {
            rotateRecoverySlot(envelope, serialized, newPassphrase)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Replaces the L2 recovery secret on a PIN envelope after verifying [pin]
     * + hardware [keystore] (and [pinMixer] for v3).
     */
    fun changeRecoveryWithPin(
        envelope: VaultEnvelope,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        newPassphrase: CharArray? = null,
        pinMixer: VaultPinMixer? = null
    ): CreatedVault {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("PIN recovery rotation requires envelope v2 or v3")
        }
        val serialized = unwrapPinAndKeystore(envelope, pin, keystore, pinMixer)
        return try {
            rotateRecoverySlot(envelope, serialized, newPassphrase)
        } finally {
            serialized.fill(0)
        }
    }

    /**
     * Recreates the v1 Keystore wrapper after key invalidation, using the
     * recovery secret.
     */
    fun repairKeystore(
        envelope: VaultEnvelope,
        recoverySecret: CharArray,
        newKeystore: VaultKeyWrapper
    ): VaultEnvelope {
        VaultEnvelopeCodec.validate(envelope)
        if (envelope.version != VaultEnvelopeFormat.VERSION) {
            throw VaultFormatException("Keystore repair requires envelope v1")
        }
        val serialized = unwrapRecovery(envelope, recoverySecret)
        val base = envelope.copy(
            updatedAtMillis = System.currentTimeMillis(),
            keystoreAlias = newKeystore.alias
        )
        return try {
            val wrapped = newKeystore.wrap(
                serialized,
                VaultEnvelopeCodec.keystoreAad(base)
            )
            base.copy(
                keystoreNonce = wrapped.nonce,
                keystoreWrappedKeyset = wrapped.ciphertext
            )
        } finally {
            serialized.fill(0)
        }
    }

    private fun generateSerializedKeyset(): ByteArray {
        registerTink()
        val configuration = RegistryConfiguration.get()
        val handle = try {
            KeysetHandle.generateNew(
                PredefinedStreamingAeadParameters.AES256_GCM_HKDF_4KB,
                configuration
            )
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("Tink keyset generation failed", error)
        }
        return try {
            TinkProtoKeysetFormat.serializeKeyset(
                handle,
                InsecureSecretKeyAccess.get(),
                configuration
            )
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("Tink keyset serialization failed", error)
        }
    }

    private fun wrapNewPinEnvelope(
        serializedKeyset: ByteArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer?,
        l1Keystore: VaultKeyWrapper?,
        l1Optional: Boolean,
        pin: CharArray,
        customPassphrase: CharArray?,
        createdAtMillis: Long = System.currentTimeMillis()
    ): CreatedVault {
        val now = System.currentTimeMillis()
        val isLadderV3 = pinMixer != null
        val base = withRecoveryParams(
            envelope = VaultEnvelope(
                version = if (isLadderV3) VaultEnvelopeFormat.VERSION_LADDER else VaultEnvelopeFormat.VERSION_PIN,
                flags = 0,
                envelopeId = randomBytes(VaultEnvelopeFormat.ENVELOPE_ID_BYTES),
                createdAtMillis = createdAtMillis,
                updatedAtMillis = now,
                keysetFormat = VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO,
                keystoreAlias = keystore.alias,
                recoveryKdf = VaultEnvelopeFormat.KDF_HKDF_SHA256,
                recoveryCodeFormat = VaultEnvelopeFormat.CODE_CROCKFORD_160,
                recoverySalt = ByteArray(0),
                recoveryIterations = 0,
                keystoreNonce = ByteArray(0),
                keystoreWrappedKeyset = ByteArray(0),
                recoveryNonce = ByteArray(0),
                recoveryWrappedKeyset = ByteArray(0),
                pinKdf = if (isLadderV3) {
                    VaultEnvelopeFormat.KDF_KEYSTORE_HMAC_PBKDF2
                } else {
                    VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256
                },
                pinFormat = VaultEnvelopeFormat.PIN_FORMAT_6_DIGIT,
                pinSalt = randomBytes(PIN_SALT_BYTES),
                pinIterations = PIN_PBKDF2_ITERATIONS,
                hmacAlias = pinMixer?.alias.orEmpty()
            ),
            customPassphrase = customPassphrase
        )
        val keystoreWrapped = wrapPinAndKeystore(base, serializedKeyset, pin, keystore, pinMixer)
        var envelopeWithPin = base.copy(
            keystoreNonce = keystoreWrapped.nonce,
            keystoreWrappedKeyset = keystoreWrapped.ciphertext
        )
        if (isLadderV3) {
            envelopeWithPin = maybeAttachL1Slot(
                envelopeWithPin,
                serializedKeyset,
                l1Keystore,
                l1Optional
            )
        }
        return wrapRecoverySlot(envelopeWithPin, serializedKeyset, customPassphrase)
    }

    private fun maybeAttachL1Slot(
        envelope: VaultEnvelope,
        serializedKeyset: ByteArray,
        l1Keystore: VaultKeyWrapper?,
        l1Optional: Boolean
    ): VaultEnvelope {
        if (l1Keystore == null) return envelope
        return try {
            attachL1SlotInternal(envelope, serializedKeyset, l1Keystore)
        } catch (error: VaultCryptoException) {
            if (l1Optional) {
                runCatching { l1Keystore.deleteKey() }
                envelope
            } else {
                throw error
            }
        }
    }

    private fun rewrapPinSlot(
        envelope: VaultEnvelope,
        serializedKeyset: ByteArray,
        newPin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer?
    ): VaultEnvelope {
        val isLadderV3 = envelope.version == VaultEnvelopeFormat.VERSION_LADDER
        if (isLadderV3 && pinMixer == null) {
            throw VaultKeyUnavailableException("Keystore HMAC mixer is unavailable")
        }
        val base = envelope.copy(
            updatedAtMillis = System.currentTimeMillis(),
            keystoreAlias = keystore.alias,
            pinKdf = if (isLadderV3) {
                VaultEnvelopeFormat.KDF_KEYSTORE_HMAC_PBKDF2
            } else {
                VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256
            },
            pinFormat = VaultEnvelopeFormat.PIN_FORMAT_6_DIGIT,
            pinSalt = randomBytes(PIN_SALT_BYTES),
            pinIterations = PIN_PBKDF2_ITERATIONS,
            hmacAlias = if (isLadderV3) pinMixer!!.alias else ""
        )
        val wrapped = wrapPinAndKeystore(base, serializedKeyset, newPin, keystore, pinMixer)
        return base.copy(
            keystoreNonce = wrapped.nonce,
            keystoreWrappedKeyset = wrapped.ciphertext
        )
    }

    private fun attachL1SlotInternal(
        envelope: VaultEnvelope,
        serializedKeyset: ByteArray,
        l1Keystore: VaultKeyWrapper
    ): VaultEnvelope {
        val base = envelope.copy(
            flags = envelope.flags or VaultEnvelopeFormat.FLAG_HAS_L1,
            updatedAtMillis = System.currentTimeMillis(),
            l1KeystoreAlias = l1Keystore.alias
        )
        val l1Wrapped = l1Keystore.wrap(serializedKeyset, VaultEnvelopeCodec.l1Aad(base))
        return base.copy(
            l1Nonce = l1Wrapped.nonce,
            l1WrappedKeyset = l1Wrapped.ciphertext
        )
    }

    private fun rotateRecoverySlot(
        envelope: VaultEnvelope,
        serializedKeyset: ByteArray,
        newPassphrase: CharArray?
    ): CreatedVault {
        val base = withRecoveryParams(
            envelope = envelope.copy(updatedAtMillis = System.currentTimeMillis()),
            customPassphrase = newPassphrase
        )
        return wrapRecoverySlot(base, serializedKeyset, newPassphrase)
    }

    private fun withRecoveryParams(
        envelope: VaultEnvelope,
        customPassphrase: CharArray?
    ): VaultEnvelope = envelope.copy(
        recoveryKdf = if (customPassphrase == null) {
            VaultEnvelopeFormat.KDF_HKDF_SHA256
        } else {
            VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256
        },
        recoveryCodeFormat = if (customPassphrase == null) {
            VaultEnvelopeFormat.CODE_CROCKFORD_160
        } else {
            VaultEnvelopeFormat.CODE_CUSTOM_PASSPHRASE
        },
        recoverySalt = randomBytes(RECOVERY_SALT_BYTES),
        recoveryIterations = if (customPassphrase == null) 0 else CUSTOM_PASSPHRASE_ITERATIONS
    )

    private fun wrapRecoverySlot(
        base: VaultEnvelope,
        serializedKeyset: ByteArray,
        customPassphrase: CharArray?
    ): CreatedVault {
        val generatedCode = if (customPassphrase == null) RecoveryCode.generate(random) else null
        return try {
            val recoveryKey = if (generatedCode != null) {
                RecoveryKdf.fromGeneratedCode(generatedCode, base.recoverySalt)
            } else {
                RecoveryKdf.fromPassphrase(
                    customPassphrase!!,
                    base.recoverySalt,
                    base.recoveryIterations
                )
            }
            val recoveryWrapped = try {
                AesGcm.wrap(
                    recoveryKey,
                    serializedKeyset,
                    VaultEnvelopeCodec.recoveryAad(base)
                )
            } finally {
                recoveryKey.fill(0)
            }
            CreatedVault(
                envelope = base.copy(
                    recoveryNonce = recoveryWrapped.nonce,
                    recoveryWrappedKeyset = recoveryWrapped.ciphertext
                ),
                recoveryCode = generatedCode?.let(RecoveryCode::encode)
            )
        } finally {
            generatedCode?.fill(0)
        }
    }

    private fun wrapPinAndKeystore(
        envelopeBase: VaultEnvelope,
        serializedKeyset: ByteArray,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer?
    ): WrappedKey {
        validatePinFormat(pin)
        val pinKey = derivePinKey(envelopeBase, pin, pinMixer)
        val inner = try {
            AesGcm.wrap(
                key = pinKey,
                plaintext = serializedKeyset,
                aad = VaultEnvelopeCodec.pinInnerAad(envelopeBase),
                random = random
            )
        } finally {
            pinKey.fill(0)
        }
        val innerPayload = packInnerPinPayload(inner)
        return try {
            keystore.wrap(innerPayload, VaultEnvelopeCodec.pinKeystoreAad(envelopeBase))
        } finally {
            inner.nonce.fill(0)
            inner.ciphertext.fill(0)
            innerPayload.fill(0)
        }
    }

    private fun unwrapPinAndKeystore(
        envelope: VaultEnvelope,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer?
    ): ByteArray {
        validatePinFormat(pin)
        if (envelope.version == VaultEnvelopeFormat.VERSION_LADDER && pinMixer == null) {
            throw VaultKeyUnavailableException("Keystore HMAC mixer is unavailable")
        }
        val innerPayload = try {
            keystore.unwrap(
                WrappedKey(envelope.keystoreWrappedKeyset, envelope.keystoreNonce),
                VaultEnvelopeCodec.pinKeystoreAad(envelope)
            )
        } catch (error: VaultKeyUnavailableException) {
            throw error
        } catch (error: VaultAuthenticationException) {
            throw VaultKeyUnavailableException(
                "Keystore key could not unwrap PIN slot; use recovery",
                error
            )
        }
        val inner = try {
            unpackInnerPinPayload(innerPayload)
        } finally {
            innerPayload.fill(0)
        }
        val pinKey = derivePinKey(envelope, pin, pinMixer)
        return try {
            AesGcm.unwrap(pinKey, inner, VaultEnvelopeCodec.pinInnerAad(envelope))
        } finally {
            pinKey.fill(0)
            inner.nonce.fill(0)
            inner.ciphertext.fill(0)
        }
    }

    private fun derivePinKey(
        envelope: VaultEnvelope,
        pin: CharArray,
        pinMixer: VaultPinMixer?
    ): ByteArray {
        if (envelope.version != VaultEnvelopeFormat.VERSION_LADDER) {
            return AesGcm.derivePassphraseKey(pin, envelope.pinSalt, envelope.pinIterations)
        }
        val mixer = pinMixer
            ?: throw VaultKeyUnavailableException("Keystore HMAC mixer is unavailable")
        val pinBytes = ByteArray(pin.size) { idx -> pin[idx].code.toByte() }
        val context = ByteArray(PIN_HMAC_DOMAIN.size + envelope.envelopeId.size + envelope.pinSalt.size).also { out ->
            var offset = 0
            PIN_HMAC_DOMAIN.copyInto(out, offset)
            offset += PIN_HMAC_DOMAIN.size
            envelope.envelopeId.copyInto(out, offset)
            offset += envelope.envelopeId.size
            envelope.pinSalt.copyInto(out, offset)
        }
        val hmacMixed = try {
            mixer.mix(pinBytes, context)
        } catch (error: VaultCryptoException) {
            throw error
        } catch (error: Exception) {
            throw VaultKeyUnavailableException("Keystore HMAC mix failed", error)
        } finally {
            pinBytes.fill(0)
            context.fill(0)
        }
        val mixedHex = bytesToAsciiHexChars(hmacMixed)
        return try {
            AesGcm.derivePassphraseKey(mixedHex, envelope.pinSalt, envelope.pinIterations)
        } finally {
            hmacMixed.fill(0)
            mixedHex.fill('\u0000')
        }
    }

    private fun bytesToAsciiHexChars(bytes: ByteArray): CharArray {
        val alphabet = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = alphabet[v ushr 4]
            out[i * 2 + 1] = alphabet[v and 0x0F]
        }
        return out
    }

    private fun unwrapL1(
        envelope: VaultEnvelope,
        l1Keystore: VaultKeyWrapper
    ): ByteArray = l1Keystore.unwrap(
        WrappedKey(envelope.l1WrappedKeyset, envelope.l1Nonce),
        VaultEnvelopeCodec.l1Aad(envelope)
    )

    internal fun backupManifestKey(serializedKeyset: ByteArray, envelopeId: ByteArray): ByteArray =
        Hkdf.deriveSha256(
            inputKeyMaterial = serializedKeyset,
            salt = envelopeId,
            info = BACKUP_MANIFEST_INFO,
            outputLength = 32
        )

    internal fun unwrapRecoveryRaw(envelope: VaultEnvelope, secret: CharArray): ByteArray {
        VaultEnvelopeCodec.validate(envelope)
        registerTink()
        return unwrapRecovery(envelope, secret)
    }

    internal fun unwrapBackupRecoveryRaw(recoveryHeader: VaultEnvelope, secret: CharArray): ByteArray {
        VaultEnvelopeCodec.validateRecoveryHeader(recoveryHeader)
        registerTink()
        return unwrapRecovery(recoveryHeader, secret)
    }

    internal fun unwrapPinRaw(
        envelope: VaultEnvelope,
        pin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer?
    ): ByteArray {
        VaultEnvelopeCodec.validate(envelope)
        registerTink()
        return unwrapPinAndKeystore(envelope, pin, keystore, pinMixer)
    }

    internal fun parseStreamingAeadPublic(serializedKeyset: ByteArray): StreamingAead {
        registerTink()
        return parseStreamingAead(serializedKeyset)
    }

    private fun wrapRecoverySlotWithSecret(
        base: VaultEnvelope,
        serializedKeyset: ByteArray,
        recoverySecret: CharArray
    ): VaultEnvelope {
        val recoveryKey = recoveryKey(base, recoverySecret)
        val recoveryWrapped = try {
            AesGcm.wrap(
                recoveryKey,
                serializedKeyset,
                VaultEnvelopeCodec.recoveryAad(base)
            )
        } finally {
            recoveryKey.fill(0)
        }
        return base.copy(
            recoveryNonce = recoveryWrapped.nonce,
            recoveryWrappedKeyset = recoveryWrapped.ciphertext
        )
    }

    internal fun buildV3FromBackupKeyset(
        serializedKeyset: ByteArray,
        recoveryEnvelope: VaultEnvelope,
        recoverySecret: CharArray,
        newPin: CharArray,
        keystore: VaultKeyWrapper,
        pinMixer: VaultPinMixer,
        l1Keystore: VaultKeyWrapper? = null,
        l1Optional: Boolean = false
    ): VaultEnvelope {
        validatePinFormat(newPin)
        val now = System.currentTimeMillis()
        val alreadyV3 = recoveryEnvelope.version == VaultEnvelopeFormat.VERSION_LADDER
        val base = VaultEnvelope(
            version = VaultEnvelopeFormat.VERSION_LADDER,
            flags = 0,
            envelopeId = recoveryEnvelope.envelopeId.copyOf(),
            createdAtMillis = recoveryEnvelope.createdAtMillis,
            updatedAtMillis = now,
            keysetFormat = VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO,
            keystoreAlias = keystore.alias,
            recoveryKdf = recoveryEnvelope.recoveryKdf,
            recoveryCodeFormat = recoveryEnvelope.recoveryCodeFormat,
            recoverySalt = if (alreadyV3) {
                recoveryEnvelope.recoverySalt.copyOf()
            } else {
                randomBytes(RECOVERY_SALT_BYTES)
            },
            recoveryIterations = recoveryEnvelope.recoveryIterations,
            keystoreNonce = ByteArray(0),
            keystoreWrappedKeyset = ByteArray(0),
            recoveryNonce = if (alreadyV3) recoveryEnvelope.recoveryNonce.copyOf() else ByteArray(0),
            recoveryWrappedKeyset = if (alreadyV3) recoveryEnvelope.recoveryWrappedKeyset.copyOf() else ByteArray(0),
            pinKdf = VaultEnvelopeFormat.KDF_KEYSTORE_HMAC_PBKDF2,
            pinFormat = VaultEnvelopeFormat.PIN_FORMAT_6_DIGIT,
            pinSalt = randomBytes(PIN_SALT_BYTES),
            pinIterations = PIN_PBKDF2_ITERATIONS,
            hmacAlias = pinMixer.alias
        )
        val envelopeWithRecovery = if (alreadyV3) {
            base
        } else {
            wrapRecoverySlotWithSecret(base, serializedKeyset, recoverySecret)
        }
        val wrappedPin = wrapPinAndKeystore(envelopeWithRecovery, serializedKeyset, newPin, keystore, pinMixer)
        val withPin = envelopeWithRecovery.copy(
            keystoreNonce = wrappedPin.nonce,
            keystoreWrappedKeyset = wrappedPin.ciphertext
        )
        return maybeAttachL1Slot(withPin, serializedKeyset, l1Keystore, l1Optional)
    }

    private fun packInnerPinPayload(inner: WrappedKey): ByteArray {
        val nonceSize = inner.nonce.size
        require(nonceSize in VaultEnvelopeFormat.MIN_NONCE_BYTES..VaultEnvelopeFormat.MAX_NONCE_BYTES) {
            "Unexpected inner nonce length: $nonceSize"
        }
        return ByteArray(1 + nonceSize + inner.ciphertext.size).apply {
            this[0] = nonceSize.toByte()
            inner.nonce.copyInto(this, destinationOffset = 1)
            inner.ciphertext.copyInto(this, destinationOffset = 1 + nonceSize)
        }
    }

    private fun unpackInnerPinPayload(payload: ByteArray): WrappedKey {
        if (payload.size < 1 + VaultEnvelopeFormat.MIN_NONCE_BYTES + 1) {
            throw VaultFormatException("PIN slot payload is truncated")
        }
        val nonceLength = payload[0].toInt() and 0xFF
        if (nonceLength !in VaultEnvelopeFormat.MIN_NONCE_BYTES..VaultEnvelopeFormat.MAX_NONCE_BYTES ||
            1 + nonceLength >= payload.size
        ) {
            throw VaultFormatException("PIN slot payload has an invalid nonce length")
        }
        val nonce = payload.copyOfRange(1, 1 + nonceLength)
        val ciphertext = payload.copyOfRange(1 + nonceLength, payload.size)
        return WrappedKey(ciphertext = ciphertext, nonce = nonce)
    }

    private fun unwrapKeystore(
        envelope: VaultEnvelope,
        keystore: VaultKeyWrapper
    ): ByteArray = keystore.unwrap(
        WrappedKey(envelope.keystoreWrappedKeyset, envelope.keystoreNonce),
        VaultEnvelopeCodec.keystoreAad(envelope)
    )

    private fun unwrapRecovery(
        envelope: VaultEnvelope,
        secret: CharArray
    ): ByteArray {
        val key = recoveryKey(envelope, secret)
        return try {
            AesGcm.unwrap(
                key,
                WrappedKey(envelope.recoveryWrappedKeyset, envelope.recoveryNonce),
                VaultEnvelopeCodec.recoveryAad(envelope)
            )
        } finally {
            key.fill(0)
        }
    }

    private fun recoveryKey(envelope: VaultEnvelope, secret: CharArray): ByteArray =
        when (envelope.recoveryCodeFormat) {
            VaultEnvelopeFormat.CODE_CROCKFORD_160 -> {
                val code = RecoveryCode.decode(secret)
                try {
                    RecoveryKdf.fromGeneratedCode(code, envelope.recoverySalt)
                } finally {
                    code.fill(0)
                }
            }

            VaultEnvelopeFormat.CODE_CUSTOM_PASSPHRASE -> RecoveryKdf.fromPassphrase(
                passphrase = secret,
                salt = envelope.recoverySalt,
                iterations = envelope.recoveryIterations
            )

            else -> throw VaultFormatException(
                "Unsupported recovery code format ${envelope.recoveryCodeFormat}"
            )
        }

    private fun parseStreamingAead(serializedKeyset: ByteArray): StreamingAead {
        return try {
            val configuration = RegistryConfiguration.get()
            val handle = TinkProtoKeysetFormat.parseKeyset(
                serializedKeyset,
                InsecureSecretKeyAccess.get(),
                configuration
            )
            handle.getPrimitive(configuration, StreamingAead::class.java)
        } catch (error: GeneralSecurityException) {
            throw VaultFormatException("Wrapped Tink keyset is invalid", error)
        }
    }

    private fun registerTink() {
        try {
            StreamingAeadConfig.register()
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("Tink streaming AEAD is unavailable", error)
        }
    }

    private fun randomBytes(size: Int): ByteArray =
        ByteArray(size).also(random::nextBytes)
}
