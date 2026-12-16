package com.nova.downloader

import com.nova.downloader.core.vault.crypto.AesGcm
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultKeyWrapper
import com.nova.downloader.core.vault.crypto.VaultPinMixer
import com.nova.downloader.core.vault.crypto.WrappedKey
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM stand-in for Android Keystore. The real wrapper is exercised only on
 * a device/instrumentation test because Robolectric has no AndroidKeyStore.
 */
class AesGcmTestKeyWrapper(
    override val alias: String = "test-keystore",
    private val key: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)
) : VaultKeyWrapper {

    override fun wrap(plaintext: ByteArray, aad: ByteArray): WrappedKey =
        AesGcm.wrap(key, plaintext, aad)

    override fun unwrap(wrapped: WrappedKey, aad: ByteArray): ByteArray =
        AesGcm.unwrap(key, wrapped, aad)
}

/** Pure-JVM stand-in for Android Keystore `HmacSHA256` PIN mixing. */
class HmacTestPinMixer(
    override val alias: String = VaultCrypto.PIN_HMAC_ALIAS,
    private val secret: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)
) : VaultPinMixer {

    override fun mix(pinBytes: ByteArray, context: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        mac.update(context)
        mac.update(pinBytes)
        return mac.doFinal()
    }
}
