package com.nova.downloader.core.vault.crypto

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Binary codec for `NOVAENV1` (v1 screen-lock), `NOVAENV2` (v2 PIN+Keystore),
 * and `NOVAENV3` (v3 Keystore-HMAC-mixed PIN + parallel L1 System Lock + L2
 * Recovery).
 */
object VaultEnvelopeCodec {

    private val MAGIC_V1_BYTES = VaultEnvelopeFormat.MAGIC.toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_V2_BYTES = VaultEnvelopeFormat.MAGIC_V2.toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_V3_BYTES = VaultEnvelopeFormat.MAGIC_V3.toByteArray(StandardCharsets.US_ASCII)

    /** 8 magic + 2 version + 2 flags + 4 headerLength + 16 id + 8 + 8 timestamps. */
    private const val FIXED_BYTES = 8 + 2 + 2 + 4 + 16 + 8 + 8

    /** Fixed bytes after the timestamps: format + aliasLen + kdf + codeFormat + saltLen + iterations + nonceLens + blobLens. */
    private const val TRAILING_FIXED_BYTES = 1 + 2 + 1 + 1 + 1 + 4 + 1 + 1 + 4 + 4

    /** Fixed PIN header bytes present in v2/v3: pinKdf + pinFormat + pinSaltLen + pinIterations. */
    private const val PIN_FIXED_BYTES = 1 + 1 + 1 + 4

    fun encode(envelope: VaultEnvelope): ByteArray {
        validate(envelope)
        val hasPinFields = envelope.version == VaultEnvelopeFormat.VERSION_PIN ||
            envelope.version == VaultEnvelopeFormat.VERSION_LADDER
        val isLadderV3 = envelope.version == VaultEnvelopeFormat.VERSION_LADDER
        val magicBytes = when (envelope.version) {
            VaultEnvelopeFormat.VERSION_LADDER -> MAGIC_V3_BYTES
            VaultEnvelopeFormat.VERSION_PIN -> MAGIC_V2_BYTES
            else -> MAGIC_V1_BYTES
        }
        val aliasBytes = envelope.keystoreAlias.toByteArray(StandardCharsets.UTF_8)
        val hmacAliasBytes = if (isLadderV3) envelope.hmacAlias.toByteArray(StandardCharsets.UTF_8) else ByteArray(0)
        val l1AliasBytes = if (isLadderV3 && envelope.hasL1Slot) {
            envelope.l1KeystoreAlias.toByteArray(StandardCharsets.UTF_8)
        } else {
            ByteArray(0)
        }
        val l1Bytes = if (isLadderV3 && envelope.hasL1Slot) {
            2 + l1AliasBytes.size + 1 + envelope.l1Nonce.size + 4 + envelope.l1WrappedKeyset.size
        } else {
            0
        }
        val hmacHeaderBytes = if (isLadderV3) 2 + hmacAliasBytes.size else 0
        val pinHeaderBytes = if (hasPinFields) PIN_FIXED_BYTES + envelope.pinSalt.size else 0
        val total = FIXED_BYTES + TRAILING_FIXED_BYTES +
            aliasBytes.size +
            hmacHeaderBytes +
            pinHeaderBytes +
            envelope.recoverySalt.size +
            envelope.keystoreNonce.size +
            envelope.recoveryNonce.size +
            envelope.keystoreWrappedKeyset.size +
            envelope.recoveryWrappedKeyset.size +
            l1Bytes
        if (total > VaultEnvelopeFormat.MAX_HEADER_BYTES) {
            throw VaultFormatException("Envelope header is too large")
        }

        val buffer = ByteBuffer.allocate(total).order(ByteOrder.BIG_ENDIAN)
        buffer.put(magicBytes)
        buffer.putShort(envelope.version.toShort())
        buffer.putShort(envelope.flags.toShort())
        buffer.putInt(total)
        buffer.put(envelope.envelopeId)
        buffer.putLong(envelope.createdAtMillis)
        buffer.putLong(envelope.updatedAtMillis)
        buffer.put(envelope.keysetFormat.toByte())
        buffer.putShort(aliasBytes.size.toShort())
        buffer.put(aliasBytes)
        if (isLadderV3) {
            buffer.putShort(hmacAliasBytes.size.toShort())
            buffer.put(hmacAliasBytes)
        }
        if (hasPinFields) {
            buffer.put(envelope.pinKdf.toByte())
            buffer.put(envelope.pinFormat.toByte())
            buffer.put(envelope.pinSalt.size.toByte())
            buffer.put(envelope.pinSalt)
            buffer.putInt(envelope.pinIterations)
        }
        buffer.put(envelope.recoveryKdf.toByte())
        buffer.put(envelope.recoveryCodeFormat.toByte())
        buffer.put(envelope.recoverySalt.size.toByte())
        buffer.put(envelope.recoverySalt)
        buffer.putInt(envelope.recoveryIterations)
        buffer.put(envelope.keystoreNonce.size.toByte())
        buffer.put(envelope.keystoreNonce)
        buffer.put(envelope.recoveryNonce.size.toByte())
        buffer.put(envelope.recoveryNonce)
        buffer.putInt(envelope.keystoreWrappedKeyset.size)
        buffer.put(envelope.keystoreWrappedKeyset)
        buffer.putInt(envelope.recoveryWrappedKeyset.size)
        buffer.put(envelope.recoveryWrappedKeyset)
        if (isLadderV3 && envelope.hasL1Slot) {
            buffer.putShort(l1AliasBytes.size.toShort())
            buffer.put(l1AliasBytes)
            buffer.put(envelope.l1Nonce.size.toByte())
            buffer.put(envelope.l1Nonce)
            buffer.putInt(envelope.l1WrappedKeyset.size)
            buffer.put(envelope.l1WrappedKeyset)
        }
        check(buffer.remaining() == 0) { "envelope size calculation drifted" }
        return buffer.array()
    }

    fun decode(bytes: ByteArray): VaultEnvelope {
        if (bytes.size < FIXED_BYTES + TRAILING_FIXED_BYTES + 1 + 1 + 1 + 1) {
            throw VaultFormatException("Envelope is truncated")
        }
        if (bytes.size > VaultEnvelopeFormat.MAX_HEADER_BYTES) {
            throw VaultFormatException("Envelope is too large")
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        return try {
            val magic = ByteArray(MAGIC_V1_BYTES.size)
            buffer.get(magic)
            val expectedVersion = when {
                magic.contentEquals(MAGIC_V1_BYTES) -> VaultEnvelopeFormat.VERSION
                magic.contentEquals(MAGIC_V2_BYTES) -> VaultEnvelopeFormat.VERSION_PIN
                magic.contentEquals(MAGIC_V3_BYTES) -> VaultEnvelopeFormat.VERSION_LADDER
                else -> throw VaultFormatException("Not a NOVA vault envelope")
            }
            val version = buffer.short.toInt() and 0xFFFF
            if (version != expectedVersion) {
                throw VaultFormatException("Unsupported envelope version $version")
            }
            val flags = buffer.short.toInt() and 0xFFFF
            val headerLength = buffer.int
            if (headerLength != bytes.size) {
                throw VaultFormatException("Envelope length mismatch")
            }
            val envelopeId = ByteArray(VaultEnvelopeFormat.ENVELOPE_ID_BYTES)
            buffer.get(envelopeId)
            val createdAt = buffer.long
            val updatedAt = buffer.long
            val keysetFormat = buffer.get().toInt() and 0xFF

            val aliasBytes = ByteArray(readU16Length(buffer, "keystore alias"))
            buffer.get(aliasBytes)
            val alias = decodeUtf8(aliasBytes)

            val isLadderV3 = version == VaultEnvelopeFormat.VERSION_LADDER
            val hasPinFields = version == VaultEnvelopeFormat.VERSION_PIN || isLadderV3
            val hmacAlias = if (isLadderV3) {
                val hmacBytes = ByteArray(readU16Length(buffer, "hmac alias"))
                buffer.get(hmacBytes)
                decodeUtf8(hmacBytes)
            } else {
                ""
            }

            var pinKdf = VaultEnvelopeFormat.PIN_FORMAT_NONE
            var pinFormat = VaultEnvelopeFormat.PIN_FORMAT_NONE
            var pinSalt = ByteArray(0)
            var pinIterations = 0
            if (hasPinFields) {
                pinKdf = buffer.get().toInt() and 0xFF
                pinFormat = buffer.get().toInt() and 0xFF
                pinSalt = ByteArray(readU8Length(buffer, "pin salt"))
                buffer.get(pinSalt)
                pinIterations = buffer.int
            }

            val recoveryKdf = buffer.get().toInt() and 0xFF
            val codeFormat = buffer.get().toInt() and 0xFF
            val salt = ByteArray(readU8Length(buffer, "recovery salt"))
            buffer.get(salt)
            val iterations = buffer.int

            val keystoreNonce = ByteArray(readU8Length(buffer, "keystore nonce"))
            buffer.get(keystoreNonce)
            val recoveryNonce = ByteArray(readU8Length(buffer, "recovery nonce"))
            buffer.get(recoveryNonce)

            val keystoreBlob = ByteArray(readBlobLength(buffer, "keystore blob"))
            buffer.get(keystoreBlob)
            val recoveryBlob = ByteArray(readBlobLength(buffer, "recovery blob"))
            buffer.get(recoveryBlob)

            var l1Alias = ""
            var l1Nonce = ByteArray(0)
            var l1Blob = ByteArray(0)
            if (isLadderV3 && (flags and VaultEnvelopeFormat.FLAG_HAS_L1) != 0) {
                val l1AliasBytes = ByteArray(readU16Length(buffer, "l1 keystore alias"))
                buffer.get(l1AliasBytes)
                l1Alias = decodeUtf8(l1AliasBytes)
                l1Nonce = ByteArray(readU8Length(buffer, "l1 nonce"))
                buffer.get(l1Nonce)
                l1Blob = ByteArray(readBlobLength(buffer, "l1 blob"))
                buffer.get(l1Blob)
            }

            if (buffer.hasRemaining()) {
                throw VaultFormatException("Envelope has trailing bytes")
            }
            VaultEnvelope(
                version = version,
                flags = flags,
                envelopeId = envelopeId,
                createdAtMillis = createdAt,
                updatedAtMillis = updatedAt,
                keysetFormat = keysetFormat,
                keystoreAlias = alias,
                recoveryKdf = recoveryKdf,
                recoveryCodeFormat = codeFormat,
                recoverySalt = salt,
                recoveryIterations = iterations,
                keystoreNonce = keystoreNonce,
                keystoreWrappedKeyset = keystoreBlob,
                recoveryNonce = recoveryNonce,
                recoveryWrappedKeyset = recoveryBlob,
                pinKdf = pinKdf,
                pinFormat = pinFormat,
                pinSalt = pinSalt,
                pinIterations = pinIterations,
                hmacAlias = hmacAlias,
                l1KeystoreAlias = l1Alias,
                l1Nonce = l1Nonce,
                l1WrappedKeyset = l1Blob
            ).also(::validate)
        } catch (error: BufferUnderflowException) {
            throw VaultFormatException("Envelope is truncated", error)
        }
    }

    /** AAD for the v1 auth-bound Android Keystore wrapper. */
    fun keystoreAad(envelope: VaultEnvelope): ByteArray =
        buildAad(envelope, VaultEnvelopeFormat.WRAPPER_KEYSTORE)

    /** AAD for the v2/v3 outer hardware Keystore wrap over the PIN-encrypted keyset. */
    fun pinKeystoreAad(envelope: VaultEnvelope): ByteArray =
        buildAad(envelope, VaultEnvelopeFormat.WRAPPER_PIN_KEYSTORE)

    /** AAD for the v2/v3 inner PIN AES-GCM encryption of the serialized Tink keyset. */
    fun pinInnerAad(envelope: VaultEnvelope): ByteArray =
        buildAad(envelope, VaultEnvelopeFormat.WRAPPER_PIN_INNER)

    /** AAD for the parallel v3 L1 device-credential Keystore slot. */
    fun l1Aad(envelope: VaultEnvelope): ByteArray =
        buildAad(envelope, VaultEnvelopeFormat.WRAPPER_L1_KEYSTORE)

    /**
     * AAD for the recovery wrapper (L2). Excludes timestamps, aliases, L1 slot,
     * and PIN parameters so adding L1 or resetting PIN never invalidates L2.
     */
    fun recoveryAad(envelope: VaultEnvelope): ByteArray =
        buildAad(envelope, VaultEnvelopeFormat.WRAPPER_RECOVERY)

    private fun buildAad(envelope: VaultEnvelope, wrapper: Int): ByteArray {
        val magicBytes = when (envelope.version) {
            VaultEnvelopeFormat.VERSION -> MAGIC_V1_BYTES
            VaultEnvelopeFormat.VERSION_PIN -> MAGIC_V2_BYTES
            VaultEnvelopeFormat.VERSION_LADDER -> MAGIC_V3_BYTES
            else -> throw VaultFormatException("Unsupported envelope version ${envelope.version}")
        }
        if (envelope.envelopeId.size != VaultEnvelopeFormat.ENVELOPE_ID_BYTES) {
            throw VaultFormatException("Envelope id must be 16 bytes")
        }
        if (envelope.recoverySalt.size !in
            VaultEnvelopeFormat.MIN_SALT_BYTES..VaultEnvelopeFormat.MAX_SALT_BYTES
        ) {
            throw VaultFormatException("Recovery salt has an invalid length")
        }
        val hasPin = envelope.version == VaultEnvelopeFormat.VERSION_PIN ||
            envelope.version == VaultEnvelopeFormat.VERSION_LADDER
        val includePinFields = hasPin && (
            wrapper == VaultEnvelopeFormat.WRAPPER_PIN_KEYSTORE ||
                wrapper == VaultEnvelopeFormat.WRAPPER_PIN_INNER
            )
        if (includePinFields &&
            envelope.pinSalt.size !in VaultEnvelopeFormat.MIN_SALT_BYTES..VaultEnvelopeFormat.MAX_SALT_BYTES
        ) {
            throw VaultFormatException("PIN salt has an invalid length")
        }
        // Exclude optional L1 presence flag from AAD in v3 so attaching/removing L1
        // never breaks existing PIN or recovery ciphertexts.
        val aadFlags = if (envelope.version == VaultEnvelopeFormat.VERSION_LADDER) {
            envelope.flags and VaultEnvelopeFormat.FLAG_HAS_L1.inv()
        } else {
            envelope.flags
        }
        val out = ByteArrayOutputStream(160)
        DataOutputStream(out).use { data ->
            data.write(magicBytes)
            data.writeShort(envelope.version)
            data.writeShort(aadFlags)
            data.write(envelope.envelopeId)
            data.writeByte(envelope.keysetFormat)
            data.writeByte(wrapper)
            if (includePinFields) {
                if (envelope.version == VaultEnvelopeFormat.VERSION_LADDER) {
                    val hmacBytes = envelope.hmacAlias.toByteArray(StandardCharsets.UTF_8)
                    data.writeShort(hmacBytes.size)
                    data.write(hmacBytes)
                }
                data.writeByte(envelope.pinKdf)
                data.writeByte(envelope.pinFormat)
                data.writeByte(envelope.pinSalt.size)
                data.write(envelope.pinSalt)
                data.writeInt(envelope.pinIterations)
            }
            if (wrapper == VaultEnvelopeFormat.WRAPPER_RECOVERY) {
                data.writeByte(envelope.recoveryKdf)
                data.writeByte(envelope.recoveryCodeFormat)
                data.writeByte(envelope.recoverySalt.size)
                data.write(envelope.recoverySalt)
                data.writeInt(envelope.recoveryIterations)
            }
        }
        return out.toByteArray()
    }

    /** Structural and KDF-policy validation; called by encode/decode and unlock. */
    fun validate(envelope: VaultEnvelope) {
        if (envelope.version != VaultEnvelopeFormat.VERSION &&
            envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("Unsupported envelope version ${envelope.version}")
        }
        val allowedFlags = if (envelope.version == VaultEnvelopeFormat.VERSION_LADDER) {
            VaultEnvelopeFormat.FLAG_HAS_L1
        } else {
            0
        }
        if ((envelope.flags and allowedFlags.inv()) != 0) {
            throw VaultFormatException("Unsupported envelope flags ${envelope.flags}")
        }
        if (envelope.envelopeId.size != VaultEnvelopeFormat.ENVELOPE_ID_BYTES) {
            throw VaultFormatException("Envelope id must be 16 bytes")
        }
        if (envelope.createdAtMillis < 0 || envelope.updatedAtMillis < 0) {
            throw VaultFormatException("Envelope timestamps must not be negative")
        }
        if (envelope.keysetFormat != VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO) {
            throw VaultFormatException("Unsupported keyset format ${envelope.keysetFormat}")
        }
        validateAlias(envelope.keystoreAlias, "Keystore alias")

        when (envelope.version) {
            VaultEnvelopeFormat.VERSION -> {
                if (envelope.pinKdf != 0 || envelope.pinFormat != 0 ||
                    envelope.pinSalt.isNotEmpty() || envelope.pinIterations != 0 ||
                    envelope.hmacAlias.isNotEmpty() || envelope.l1KeystoreAlias.isNotEmpty() ||
                    envelope.l1Nonce.isNotEmpty() || envelope.l1WrappedKeyset.isNotEmpty()
                ) {
                    throw VaultFormatException("Envelope v1 cannot carry PIN or L1 parameters")
                }
            }

            VaultEnvelopeFormat.VERSION_PIN -> {
                validatePinCommon(envelope, VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256)
                if (envelope.hmacAlias.isNotEmpty() || envelope.l1KeystoreAlias.isNotEmpty() ||
                    envelope.l1Nonce.isNotEmpty() || envelope.l1WrappedKeyset.isNotEmpty()
                ) {
                    throw VaultFormatException("Envelope v2 cannot carry v3 fields")
                }
            }

            VaultEnvelopeFormat.VERSION_LADDER -> {
                validateAlias(envelope.hmacAlias, "HMAC alias")
                validatePinCommon(envelope, VaultEnvelopeFormat.KDF_KEYSTORE_HMAC_PBKDF2)
                if ((envelope.flags and VaultEnvelopeFormat.FLAG_HAS_L1) != 0) {
                    validateAlias(envelope.l1KeystoreAlias, "L1 keystore alias")
                    if (envelope.l1Nonce.size !in
                        VaultEnvelopeFormat.MIN_NONCE_BYTES..VaultEnvelopeFormat.MAX_NONCE_BYTES
                    ) {
                        throw VaultFormatException("L1 nonce has an invalid length")
                    }
                    if (envelope.l1WrappedKeyset.isEmpty() ||
                        envelope.l1WrappedKeyset.size > VaultEnvelopeFormat.MAX_WRAPPED_BYTES
                    ) {
                        throw VaultFormatException("L1 blob has an invalid length")
                    }
                } else if (envelope.l1KeystoreAlias.isNotEmpty() ||
                    envelope.l1Nonce.isNotEmpty() ||
                    envelope.l1WrappedKeyset.isNotEmpty()
                ) {
                    throw VaultFormatException("L1 blobs present without L1 flag")
                }
            }
        }
        validateRecoverySlot(envelope)
        if (envelope.keystoreNonce.size !in
            VaultEnvelopeFormat.MIN_NONCE_BYTES..VaultEnvelopeFormat.MAX_NONCE_BYTES
        ) {
            throw VaultFormatException("Keystore nonce has an invalid length")
        }
        if (envelope.keystoreWrappedKeyset.isEmpty() ||
            envelope.keystoreWrappedKeyset.size > VaultEnvelopeFormat.MAX_WRAPPED_BYTES
        ) {
            throw VaultFormatException("Keystore blob has an invalid length")
        }
    }

    /** Validates recovery-only envelope fields carried inside a `NOVABAK1` archive. */
    fun validateRecoveryHeader(envelope: VaultEnvelope) {
        if (envelope.version != VaultEnvelopeFormat.VERSION &&
            envelope.version != VaultEnvelopeFormat.VERSION_PIN &&
            envelope.version != VaultEnvelopeFormat.VERSION_LADDER
        ) {
            throw VaultFormatException("Unsupported envelope version ${envelope.version}")
        }
        if (envelope.flags != 0) {
            throw VaultFormatException("Backup envelope must not carry local slot flags")
        }
        if (envelope.envelopeId.size != VaultEnvelopeFormat.ENVELOPE_ID_BYTES) {
            throw VaultFormatException("Envelope id must be 16 bytes")
        }
        if (envelope.createdAtMillis < 0 || envelope.updatedAtMillis < 0) {
            throw VaultFormatException("Envelope timestamps must not be negative")
        }
        if (envelope.keysetFormat != VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO) {
            throw VaultFormatException("Unsupported keyset format ${envelope.keysetFormat}")
        }
        validateRecoverySlot(envelope)
    }

    private fun validateRecoverySlot(envelope: VaultEnvelope) {
        if (envelope.recoverySalt.size !in
            VaultEnvelopeFormat.MIN_SALT_BYTES..VaultEnvelopeFormat.MAX_SALT_BYTES
        ) {
            throw VaultFormatException("Recovery salt has an invalid length")
        }
        when (envelope.recoveryCodeFormat) {
            VaultEnvelopeFormat.CODE_CROCKFORD_160 -> {
                if (envelope.recoveryKdf != VaultEnvelopeFormat.KDF_HKDF_SHA256) {
                    throw VaultFormatException("Generated recovery codes require HKDF")
                }
                if (envelope.recoveryIterations != 0) {
                    throw VaultFormatException("HKDF must not carry an iteration count")
                }
            }

            VaultEnvelopeFormat.CODE_CUSTOM_PASSPHRASE -> {
                if (envelope.recoveryKdf != VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256) {
                    throw VaultFormatException("Custom passphrases require PBKDF2")
                }
                if (envelope.recoveryIterations !in
                    VaultEnvelopeFormat.PBKDF2_MIN_ITERATIONS..
                    VaultEnvelopeFormat.PBKDF2_MAX_ITERATIONS
                ) {
                    throw VaultFormatException("PBKDF2 iteration count is out of range")
                }
            }

            else -> throw VaultFormatException(
                "Unsupported recovery code format ${envelope.recoveryCodeFormat}"
            )
        }
        if (envelope.recoveryNonce.size !in
            VaultEnvelopeFormat.MIN_NONCE_BYTES..VaultEnvelopeFormat.MAX_NONCE_BYTES
        ) {
            throw VaultFormatException("Recovery nonce has an invalid length")
        }
        if (envelope.recoveryWrappedKeyset.isEmpty() ||
            envelope.recoveryWrappedKeyset.size > VaultEnvelopeFormat.MAX_WRAPPED_BYTES
        ) {
            throw VaultFormatException("Recovery blob has an invalid length")
        }
    }

    private fun validateAlias(alias: String, label: String) {
        val bytes = alias.toByteArray(StandardCharsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > VaultEnvelopeFormat.MAX_ALIAS_BYTES) {
            throw VaultFormatException("$label has an invalid length")
        }
        if (alias != decodeUtf8(bytes)) {
            throw VaultFormatException("$label is not valid UTF-8")
        }
    }

    private fun validatePinCommon(envelope: VaultEnvelope, expectedKdf: Int) {
        if (envelope.pinFormat != VaultEnvelopeFormat.PIN_FORMAT_6_DIGIT) {
            throw VaultFormatException("Unsupported PIN format ${envelope.pinFormat}")
        }
        if (envelope.pinKdf != expectedKdf) {
            throw VaultFormatException("Unsupported PIN KDF ${envelope.pinKdf}")
        }
        if (envelope.pinSalt.size !in
            VaultEnvelopeFormat.MIN_SALT_BYTES..VaultEnvelopeFormat.MAX_SALT_BYTES
        ) {
            throw VaultFormatException("PIN salt has an invalid length")
        }
        if (envelope.pinIterations !in
            VaultEnvelopeFormat.PBKDF2_MIN_ITERATIONS..
            VaultEnvelopeFormat.PBKDF2_MAX_ITERATIONS
        ) {
            throw VaultFormatException("PIN PBKDF2 iteration count is out of range")
        }
    }

    private fun readU8Length(buffer: ByteBuffer, what: String): Int {
        if (!buffer.hasRemaining()) throw VaultFormatException("Missing $what length")
        val length = buffer.get().toInt() and 0xFF
        if (length > buffer.remaining()) throw VaultFormatException("Truncated $what")
        return length
    }

    private fun readU16Length(buffer: ByteBuffer, what: String): Int {
        if (buffer.remaining() < 2) throw VaultFormatException("Missing $what length")
        val length = buffer.short.toInt() and 0xFFFF
        if (length > buffer.remaining()) throw VaultFormatException("Truncated $what")
        return length
    }

    private fun readBlobLength(buffer: ByteBuffer, what: String): Int {
        if (buffer.remaining() < 4) throw VaultFormatException("Missing $what length")
        val length = buffer.int
        if (length <= 0 || length > VaultEnvelopeFormat.MAX_WRAPPED_BYTES) {
            throw VaultFormatException("$what has an invalid length")
        }
        if (length > buffer.remaining()) throw VaultFormatException("Truncated $what")
        return length
    }

    private fun decodeUtf8(bytes: ByteArray): String {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (error: Exception) {
            throw VaultFormatException("Keystore alias is not valid UTF-8", error)
        }
    }
}
