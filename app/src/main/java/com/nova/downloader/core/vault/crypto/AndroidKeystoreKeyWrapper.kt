package com.nova.downloader.core.vault.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore wrapper for the serialized Tink keyset.
 *
 * The default key is **time-bound auth-bound**: it can be used for
 * [authValiditySeconds] after a device-credential confirmation. On API 30+
 * that is configured with `setUserAuthenticationParameters`; API 26-29 use the
 * legacy `setUserAuthenticationValidityDurationSeconds`. The existing
 * `ComponentActivity` can authorise this key with
 * `KeyguardManager.createConfirmDeviceCredentialIntent`; no `FragmentActivity`
 * is required for this path.
 *
 * If the device cannot create an auth-bound key, construct this with
 * `requireUserAuthentication = false` and keep the mandatory UI gate plus the
 * recovery code. The wrapper itself never decides whether the vault should be
 * visible.
 *
 * [deleteKey] must only be called after the recovery secret has been verified;
 * deleting the key is exactly what makes the old Keystore blob unreadable.
 */
class AndroidKeystoreKeyWrapper(
    override val alias: String = VaultCrypto.KEYSTORE_ALIAS,
    private val requireUserAuthentication: Boolean = true,
    private val authValiditySeconds: Int = DEFAULT_AUTH_VALIDITY_SECONDS
) : VaultKeyWrapper {

    override fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKey {
        val cipher = newCipher()
        try {
            cipher.init(Cipher.ENCRYPT_MODE, keyForUse())
        } catch (error: UserNotAuthenticatedException) {
            throw VaultKeyUnavailableException(
                "Device credential confirmation is required",
                error
            )
        } catch (error: KeyPermanentlyInvalidatedException) {
            throw invalidated(error)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore key could not be used", error)
        }
        val nonce = cipher.iv
            ?: throw VaultInitializationException("Keystore did not return a GCM IV")
        cipher.updateAAD(aad)
        val ciphertext = try {
            cipher.doFinal(plaintext)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore encryption failed", error)
        }
        return WrappedKey(ciphertext, nonce)
    }

    override fun unwrap(wrapped: WrappedKey, aad: ByteArray): ByteArray {
        val cipher = newCipher()
        try {
            cipher.init(
                Cipher.DECRYPT_MODE,
                keyForUse(),
                GCMParameterSpec(TAG_BITS, wrapped.nonce)
            )
        } catch (error: UserNotAuthenticatedException) {
            throw VaultKeyUnavailableException(
                "Device credential confirmation is required",
                error
            )
        } catch (error: KeyPermanentlyInvalidatedException) {
            throw invalidated(error)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore key could not be used", error)
        }
        cipher.updateAAD(aad)
        return try {
            cipher.doFinal(wrapped.ciphertext)
        } catch (error: AEADBadTagException) {
            throw VaultAuthenticationException("Keystore blob authentication failed", error)
        } catch (error: GeneralSecurityException) {
            throw VaultAuthenticationException("Keystore blob could not be decrypted", error)
        }
    }

    /** True when the alias currently has a usable key; does not prompt. */
    fun hasKey(): Boolean = try {
        keyStore().containsAlias(alias)
    } catch (_: Exception) {
        false
    }

    override fun isAvailable(): Boolean = hasKey()

    /**
     * Removes the alias. Call only after the recovery unwrap succeeded; the
     * next [wrap] creates a fresh key for [VaultCrypto.repairKeystore].
     */
    override fun deleteKey() {
        try {
            keyStore().deleteEntry(alias)
        } catch (error: Exception) {
            throw VaultKeyUnavailableException("Keystore key could not be deleted", error)
        }
    }

    private fun keyForUse(): SecretKey {
        val store = keyStore()
        return try {
            val existing = store.getKey(alias, null) as? SecretKey
            existing ?: generateKey()
        } catch (error: UnrecoverableKeyException) {
            // The key was invalidated by a lock change or biometric enrolment.
            // Regenerating here would silently strand the envelope; the caller
            // must use the recovery code and VaultCrypto.repairKeystore().
            throw invalidated(error)
        } catch (error: KeyPermanentlyInvalidatedException) {
            throw invalidated(error)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore key could not be read", error)
        }
    }

    private fun generateKey(): SecretKey {
        val generator = try {
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("Android Keystore AES is unavailable", error)
        }
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(KEY_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
        if (requireUserAuthentication) {
            builder.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(
                    authValiditySeconds,
                    KeyProperties.AUTH_DEVICE_CREDENTIAL or
                        KeyProperties.AUTH_BIOMETRIC_STRONG
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(authValiditySeconds)
            }
        }
        return try {
            generator.init(builder.build())
            generator.generateKey()
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Auth-bound Keystore key could not be created", error)
        }
    }

    private fun keyStore(): KeyStore = try {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    } catch (error: Exception) {
        throw VaultKeyUnavailableException("Android Keystore is unavailable", error)
    }

    private fun newCipher(): Cipher = try {
        Cipher.getInstance(TRANSFORMATION)
    } catch (error: GeneralSecurityException) {
        throw VaultInitializationException("AES-GCM is unavailable", error)
    }

    private fun invalidated(cause: Throwable): VaultKeyUnavailableException =
        VaultKeyUnavailableException(
            "Keystore key was invalidated; use the recovery code",
            cause
        )

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
        const val DEFAULT_AUTH_VALIDITY_SECONDS = 300
    }
}

/**
 * Hardware-backed non-auth-bound `HmacSHA256` key inside Android Keystore.
 * Works on API 26+ even on devices without a system lock screen.
 */
class AndroidKeystorePinMixer(
    override val alias: String = VaultCrypto.PIN_HMAC_ALIAS
) : VaultPinMixer {

    override fun isAvailable(): Boolean = try {
        keyStore().containsAlias(alias)
    } catch (_: Exception) {
        false
    }

    override fun deleteKey() {
        try {
            keyStore().deleteEntry(alias)
        } catch (error: Exception) {
            throw VaultKeyUnavailableException("Keystore HMAC key could not be deleted", error)
        }
    }

    override fun mix(pinBytes: ByteArray, context: ByteArray): ByteArray {
        val mac = try {
            Mac.getInstance(ALGORITHM_HMAC_SHA256)
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("HmacSHA256 is unavailable", error)
        }
        try {
            mac.init(keyForUse())
            mac.update(context)
            return mac.doFinal(pinBytes)
        } catch (error: KeyPermanentlyInvalidatedException) {
            throw VaultKeyUnavailableException("Keystore HMAC key was invalidated", error)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore HMAC key could not be used", error)
        }
    }

    private fun keyForUse(): SecretKey {
        val store = keyStore()
        return try {
            (store.getKey(alias, null) as? SecretKey) ?: generateKey()
        } catch (error: UnrecoverableKeyException) {
            throw VaultKeyUnavailableException("Keystore HMAC key was invalidated", error)
        } catch (error: KeyPermanentlyInvalidatedException) {
            throw VaultKeyUnavailableException("Keystore HMAC key was invalidated", error)
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore HMAC key could not be read", error)
        }
    }

    private fun generateKey(): SecretKey {
        val generator = try {
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
        } catch (error: GeneralSecurityException) {
            throw VaultInitializationException("Android Keystore HMAC is unavailable", error)
        }
        return try {
            generator.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build()
            )
            generator.generateKey()
        } catch (error: GeneralSecurityException) {
            throw VaultKeyUnavailableException("Keystore HMAC key could not be created", error)
        }
    }

    private fun keyStore(): KeyStore = try {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    } catch (error: Exception) {
        throw VaultKeyUnavailableException("Android Keystore is unavailable", error)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALGORITHM_HMAC_SHA256 = "HmacSHA256"
    }
}
