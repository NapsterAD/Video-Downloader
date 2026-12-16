package com.nova.downloader

import com.nova.downloader.core.vault.crypto.RecoveryCode
import com.nova.downloader.core.vault.crypto.VaultFormatException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom

class RecoveryCodeTest {

    @Test
    fun `20 bytes encode to 32 symbols in eight groups`() {
        val bytes = ByteArray(20) { it.toByte() }
        val encoded = RecoveryCode.encode(bytes)

        assertEquals(39, encoded.length) // 32 symbols + 7 hyphens
        assertEquals(8, encoded.split("-").size)
        assertEquals(32, RecoveryCode.normalize(encoded).length)
        assertArrayEquals(bytes, RecoveryCode.decode(encoded))
    }

    @Test
    fun `decoding tolerates case spaces and ambiguous characters`() {
        val bytes = ByteArray(20) { (it * 7 + 3).toByte() }
        val encoded = RecoveryCode.encode(bytes)
        val messy = encoded
            .lowercase()
            .replace('1', 'I')
            .replace('0', 'O')
            .replace('V', 'U')
            .replace("-", "  ")

        assertArrayEquals(bytes, RecoveryCode.decode(messy))
    }

    @Test
    fun `char array decoding avoids a string copy`() {
        val bytes = ByteArray(20) { (255 - it).toByte() }
        val encoded = RecoveryCode.encode(bytes).toCharArray()

        assertArrayEquals(bytes, RecoveryCode.decode(encoded))
    }

    @Test
    fun `wrong length and invalid symbol fail closed`() {
        assertThrows(VaultFormatException::class.java) {
            RecoveryCode.decode("ABCD")
        }
        assertThrows(VaultFormatException::class.java) {
            RecoveryCode.decode("!".repeat(32))
        }
    }

    @Test
    fun `generated codes are 160 bits and differ`() {
        val random = SecureRandom()
        val first = RecoveryCode.generate(random)
        val second = RecoveryCode.generate(random)

        assertEquals(20, first.size)
        assertFalse(first.contentEquals(second))
        assertEquals(32, RecoveryCode.normalize(RecoveryCode.encode(first)).length)
    }
}
