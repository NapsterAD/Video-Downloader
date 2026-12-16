package com.nova.downloader.core.vault.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Minimal RFC 5869 HKDF-SHA256. Only the 32-byte output used by the vault is
 * needed today, but the length is kept explicit for test vectors.
 *
 * The generated recovery code is 160 bits of entropy, so HKDF (not PBKDF2) is
 * enough for the default path. The advanced custom-passphrase path uses
 * PBKDF2-HMAC-SHA256 instead; Argon2id would need BouncyCastle or a native
 * binding and is not part of B1.
 */
object Hkdf {

    private const val HASH_LENGTH = 32
    private const val MAX_OUTPUT = 255 * HASH_LENGTH

    fun deriveSha256(
        inputKeyMaterial: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        outputLength: Int
    ): ByteArray {
        require(outputLength in 1..MAX_OUTPUT) { "HKDF output length out of range" }
        val effectiveSalt = if (salt.isEmpty()) ByteArray(HASH_LENGTH) else salt
        val prk = hmacSha256(effectiveSalt, inputKeyMaterial)
        try {
            val output = ByteArray(outputLength)
            var previous = ByteArray(0)
            var offset = 0
            var counter = 1
            while (offset < outputLength) {
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(prk, "HmacSHA256"))
                if (previous.isNotEmpty()) mac.update(previous)
                mac.update(info)
                mac.update(counter.toByte())
                val block = mac.doFinal()
                previous.fill(0)
                previous = block
                val take = minOf(block.size, outputLength - offset)
                block.copyInto(output, offset, 0, take)
                offset += take
                counter++
            }
            previous.fill(0)
            return output
        } finally {
            prk.fill(0)
        }
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}
