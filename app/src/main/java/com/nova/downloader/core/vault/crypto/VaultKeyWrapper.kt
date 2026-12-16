package com.nova.downloader.core.vault.crypto

/**
 * A wrapped copy of the serialized Tink keyset.
 *
 * [nonce] is the AES-GCM IV. Android Keystore does not accept a caller-supplied
 * IV on encrypt, so the wrapper returns the IV it generated and the envelope
 * stores it next to the ciphertext.
 */
class WrappedKey(
    val ciphertext: ByteArray,
    val nonce: ByteArray
) {
    override fun toString(): String = "WrappedKey(ciphertext=${ciphertext.size}B, nonce=${nonce.size}B)"
}

/**
 * Encrypts/decrypts the serialized Tink keyset.
 *
 * Production has two implementations:
 * - [AndroidKeystoreKeyWrapper] for the time-bound Keystore KEK;
 * - the recovery wrapper inside [VaultCrypto], keyed by the generated code or
 *   the advanced passphrase.
 *
 * Tests use a pure-JVM AES-GCM wrapper. There is intentionally no production
 * "raw key" wrapper: a raw DEK must not exist in envelope v1.
 */
interface VaultKeyWrapper {
    /** Keystore alias stored in the envelope; a lookup hint, not a secret. */
    val alias: String

    /**
     * True when this wrapper already holds a usable key. A fresh vault setup
     * does not need it; unlock uses it to distinguish "no key at all" (go
     * straight to the recovery code) from "key exists but authentication
     * failed". Pure-JVM test wrappers answer true by default.
     */
    fun isAvailable(): Boolean = true

    /** Removes the backing key so [VaultCrypto.repairKeystore] can recreate it. */
    fun deleteKey() = Unit

    fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKey

    fun unwrap(wrapped: WrappedKey, aad: ByteArray): ByteArray
}

/**
 * Hardware-bound key mixer (`HmacSHA256`) used by `NOVAENV3` so deriving the
 * 6-digit PIN wrapping key always requires invoking the device's non-exportable
 * Keystore HMAC key in addition to disk data.
 */
interface VaultPinMixer {
    val alias: String

    fun isAvailable(): Boolean = true

    fun deleteKey() = Unit

    fun mix(pinBytes: ByteArray, context: ByteArray): ByteArray
}
