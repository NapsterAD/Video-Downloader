package com.nova.downloader

import com.nova.downloader.core.vault.crypto.Hkdf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** RFC 5869 test vector 1 plus an empty-salt sanity check. */
class HkdfTest {

    @Test
    fun `rfc5869 test case 1`() {
        val ikm = hex("0b".repeat(22))
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        val expected = hex(
            "3cb25f25faacd57a90434f64d0362f2a" +
                "2d2d0a90cf1a5a4c5db02d56ecc4c5bf" +
                "34007208d5b887185865"
        )

        val actual = Hkdf.deriveSha256(ikm, salt, info, 42)

        assertArrayEquals(expected, actual)
    }

    @Test
    fun `empty salt is a 32-byte zero salt and output is deterministic`() {
        val ikm = hex("0102030405060708")
        val first = Hkdf.deriveSha256(ikm, ByteArray(0), "info".toByteArray(), 32)
        val second = Hkdf.deriveSha256(ikm, ByteArray(32), "info".toByteArray(), 32)

        assertEquals(32, first.size)
        assertArrayEquals(first, second)
    }

    private fun hex(value: String): ByteArray =
        value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
