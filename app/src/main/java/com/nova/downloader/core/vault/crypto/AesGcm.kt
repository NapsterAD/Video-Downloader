package com.nova.downloader.core.vault.crypto

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM with a 96-bit random IV and a 128-bit tag.
 *
 * Used for the recovery wrapper and for the JVM test wrapper. Android Keystore
 * intentionally uses its own `Cipher` path because the IV is generated inside
 * the keystore and must be read back with `Cipher.getIV()`.
 */
internal object AesGcm {

    const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 32

    fun wrap(
        key: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
        random: SecureRandom = SecureRandom()
    ): WrappedKey {
        require(key.size == KEY_BYTES) { "AES-256 key must be 32 bytes" }
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, nonce)
            )
            cipher.updateAAD(aad)
            WrappedKey(cipher.doFinal(plaintext), nonce)
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("AES-GCM wrap failed", error)
        }
    }

    fun unwrap(key: ByteArray, wrapped: WrappedKey, aad: ByteArray): ByteArray {
        require(key.size == KEY_BYTES) { "AES-256 key must be 32 bytes" }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, wrapped.nonce)
            )
            cipher.updateAAD(aad)
            cipher.doFinal(wrapped.ciphertext)
        } catch (error: AEADBadTagException) {
            throw VaultAuthenticationException("Wrapped key authentication failed", error)
        } catch (error: GeneralSecurityException) {
            throw VaultAuthenticationException("Wrapped key could not be decrypted", error)
        }
    }

    fun derivePassphraseKey(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int
    ): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("PBKDF2 derivation failed", error)
        } finally {
            spec.clearPassword()
        }
    }
}

/** Recovery-key derivation for both recovery-secret formats. */
internal object RecoveryKdf {

    private val INFO = "nova-vault:recovery:v1".toByteArray(Charsets.US_ASCII)
    private const val KEY_BYTES = 32

    fun fromGeneratedCode(code: ByteArray, salt: ByteArray): ByteArray {
        require(code.size == RecoveryCode.CODE_BYTES) { "Recovery code must be 20 bytes" }
        return Hkdf.deriveSha256(
            inputKeyMaterial = code,
            salt = salt,
            info = INFO,
            outputLength = KEY_BYTES
        )
    }

    fun fromPassphrase(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray =
        AesGcm.derivePassphraseKey(passphrase, salt, iterations)
}
