package com.nova.downloader.engine.hls

import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-128 segment decryption for HLS (RFC 8216 §4.3.2.4). Pure JVM crypto —
 * no platform or network dependency, so it is directly unit-testable.
 */
object HlsCipher {

    /**
     * The IV for one segment: the playlist's explicit hexadecimal IV when
     * present, otherwise the RFC 8216 default — the segment's media sequence
     * number as a 16-byte big-endian integer.
     */
    fun ivFor(ivHex: String?, mediaSequence: Long, segmentIndex: Int): ByteArray {
        if (!ivHex.isNullOrBlank()) return parseIvHex(ivHex)
        return sequenceIv(mediaSequence + segmentIndex)
    }

    /** "0x"/"0X" + 32 hex characters -> 16 bytes. */
    fun parseIvHex(hex: String): ByteArray {
        val cleaned = hex.trim().let {
            when {
                it.startsWith("0x") -> it.removePrefix("0x")
                it.startsWith("0X") -> it.removePrefix("0X")
                else -> it
            }
        }
        if (cleaned.length != IV_BYTES * 2 || cleaned.any { Character.digit(it, 16) < 0 }) {
            throw IOException("Malformed HLS IV: $hex")
        }
        return ByteArray(IV_BYTES) { index ->
            val high = Character.digit(cleaned[2 * index], 16)
            val low = Character.digit(cleaned[2 * index + 1], 16)
            ((high shl 4) or low).toByte()
        }
    }

    /** [value] as a big-endian integer, left-padded to one AES block. */
    fun sequenceIv(value: Long): ByteArray {
        val iv = ByteArray(IV_BYTES)
        var rest = value
        for (index in IV_BYTES - 1 downTo 0) {
            iv[index] = (rest and 0xFF).toByte()
            rest = rest ushr 8
        }
        return iv
    }

    /** AES/CBC/PKCS5Padding decryption of one downloaded segment. */
    fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        if (key.size != IV_BYTES) {
            throw IOException("AES-128 key must be 16 bytes, was ${key.size}")
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private const val IV_BYTES = 16
}
