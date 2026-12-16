package com.nova.downloader.core.vault.crypto

/**
 * Parsed `envelope.v1` metadata (`NOVAENV1` v1 screen-lock, `NOVAENV2` v2
 * PIN+Keystore, or `NOVAENV3` v3 Keystore-HMAC-mixed PIN + parallel L1 System
 * Lock + L2 Recovery) and wrapped copies of one serialized Tink streaming keyset.
 */
data class VaultEnvelope(
    val version: Int,
    val flags: Int,
    val envelopeId: ByteArray,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val keysetFormat: Int,
    val keystoreAlias: String,
    val recoveryKdf: Int,
    val recoveryCodeFormat: Int,
    val recoverySalt: ByteArray,
    val recoveryIterations: Int,
    val keystoreNonce: ByteArray,
    val keystoreWrappedKeyset: ByteArray,
    val recoveryNonce: ByteArray,
    val recoveryWrappedKeyset: ByteArray,
    val pinKdf: Int = VaultEnvelopeFormat.PIN_FORMAT_NONE,
    val pinFormat: Int = VaultEnvelopeFormat.PIN_FORMAT_NONE,
    val pinSalt: ByteArray = ByteArray(0),
    val pinIterations: Int = 0,
    val hmacAlias: String = "",
    val l1KeystoreAlias: String = "",
    val l1Nonce: ByteArray = ByteArray(0),
    val l1WrappedKeyset: ByteArray = ByteArray(0)
) {

    val hasL1Slot: Boolean
        get() = (flags and VaultEnvelopeFormat.FLAG_HAS_L1) != 0 &&
            l1KeystoreAlias.isNotBlank() &&
            l1Nonce.isNotEmpty() &&
            l1WrappedKeyset.isNotEmpty()

    /** Content-based equality; the generated data-class version compares arrays by identity. */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultEnvelope) return false
        return version == other.version &&
            flags == other.flags &&
            envelopeId.contentEquals(other.envelopeId) &&
            createdAtMillis == other.createdAtMillis &&
            updatedAtMillis == other.updatedAtMillis &&
            keysetFormat == other.keysetFormat &&
            keystoreAlias == other.keystoreAlias &&
            recoveryKdf == other.recoveryKdf &&
            recoveryCodeFormat == other.recoveryCodeFormat &&
            recoverySalt.contentEquals(other.recoverySalt) &&
            recoveryIterations == other.recoveryIterations &&
            keystoreNonce.contentEquals(other.keystoreNonce) &&
            keystoreWrappedKeyset.contentEquals(other.keystoreWrappedKeyset) &&
            recoveryNonce.contentEquals(other.recoveryNonce) &&
            recoveryWrappedKeyset.contentEquals(other.recoveryWrappedKeyset) &&
            pinKdf == other.pinKdf &&
            pinFormat == other.pinFormat &&
            pinSalt.contentEquals(other.pinSalt) &&
            pinIterations == other.pinIterations &&
            hmacAlias == other.hmacAlias &&
            l1KeystoreAlias == other.l1KeystoreAlias &&
            l1Nonce.contentEquals(other.l1Nonce) &&
            l1WrappedKeyset.contentEquals(other.l1WrappedKeyset)
    }

    override fun hashCode(): Int {
        var result = version
        result = 31 * result + flags
        result = 31 * result + envelopeId.contentHashCode()
        result = 31 * result + createdAtMillis.hashCode()
        result = 31 * result + updatedAtMillis.hashCode()
        result = 31 * result + keysetFormat
        result = 31 * result + keystoreAlias.hashCode()
        result = 31 * result + recoveryKdf
        result = 31 * result + recoveryCodeFormat
        result = 31 * result + recoverySalt.contentHashCode()
        result = 31 * result + recoveryIterations
        result = 31 * result + keystoreNonce.contentHashCode()
        result = 31 * result + keystoreWrappedKeyset.contentHashCode()
        result = 31 * result + recoveryNonce.contentHashCode()
        result = 31 * result + recoveryWrappedKeyset.contentHashCode()
        result = 31 * result + pinKdf
        result = 31 * result + pinFormat
        result = 31 * result + pinSalt.contentHashCode()
        result = 31 * result + pinIterations
        result = 31 * result + hmacAlias.hashCode()
        result = 31 * result + l1KeystoreAlias.hashCode()
        result = 31 * result + l1Nonce.contentHashCode()
        result = 31 * result + l1WrappedKeyset.contentHashCode()
        return result
    }

    /** Never prints wrapped key bytes or salt bytes; a log line must not become a key oracle. */
    override fun toString(): String = "VaultEnvelope(" +
        "version=$version, flags=$flags, " +
        "envelopeId=${envelopeId.size}B, createdAt=$createdAtMillis, updatedAt=$updatedAtMillis, " +
        "keysetFormat=$keysetFormat, alias=$keystoreAlias, hmacAlias=$hmacAlias, " +
        "pinKdf=$pinKdf, pinFormat=$pinFormat, pinSalt=${pinSalt.size}B, pinIterations=$pinIterations, " +
        "recoveryKdf=$recoveryKdf, recoveryCodeFormat=$recoveryCodeFormat, " +
        "recoverySalt=${recoverySalt.size}B, iterations=$recoveryIterations, " +
        "keystoreBlob=${keystoreWrappedKeyset.size}B, recoveryBlob=${recoveryWrappedKeyset.size}B, " +
        "l1Blob=${l1WrappedKeyset.size}B)"
}

/** On-disk and AAD constants for envelope formats v1, v2, and v3. */
object VaultEnvelopeFormat {
    const val MAGIC = "NOVAENV1"
    const val MAGIC_V2 = "NOVAENV2"
    const val MAGIC_V3 = "NOVAENV3"
    const val VERSION = 1
    const val VERSION_PIN = 2
    const val VERSION_LADDER = 3

    const val FLAG_HAS_L1 = 1 shl 0

    /** The wrapped payload is a serialized Tink proto keyset. */
    const val KEYSET_FORMAT_TINK_PROTO = 1

    const val KDF_HKDF_SHA256 = 1
    const val KDF_PBKDF2_HMAC_SHA256 = 2
    /** Reserved; not implemented yet. */
    const val KDF_ARGON2ID = 3
    /** v3 hardware Keystore HMAC-SHA256 mixed into PBKDF2-HMAC-SHA256. */
    const val KDF_KEYSTORE_HMAC_PBKDF2 = 4

    /** 160-bit Crockford Base32 code, 32 characters in eight groups of four. */
    const val CODE_CROCKFORD_160 = 1
    const val CODE_CUSTOM_PASSPHRASE = 2

    const val PIN_FORMAT_NONE = 0
    const val PIN_FORMAT_6_DIGIT = 1
    const val PIN_LENGTH = 6

    const val ENVELOPE_ID_BYTES = 16
    const val MAX_ALIAS_BYTES = 256
    const val MIN_SALT_BYTES = 16
    const val MAX_SALT_BYTES = 64
    const val MIN_NONCE_BYTES = 12
    const val MAX_NONCE_BYTES = 32
    const val MAX_WRAPPED_BYTES = 64 * 1024
    const val MAX_HEADER_BYTES = 128 * 1024

    const val PBKDF2_MIN_ITERATIONS = 100_000
    const val PBKDF2_MAX_ITERATIONS = 10_000_000

    /** Wrapper labels included in each wrapper's AAD, so blobs cannot be swapped. */
    const val WRAPPER_KEYSTORE = 1
    const val WRAPPER_RECOVERY = 2
    const val WRAPPER_PIN_KEYSTORE = 3
    const val WRAPPER_PIN_INNER = 4
    const val WRAPPER_L1_KEYSTORE = 5
}
