package com.nova.downloader

import com.nova.downloader.core.vault.crypto.RecoveryCode
import com.nova.downloader.core.vault.crypto.VaultAuthenticationException
import com.google.crypto.tink.StreamingAead
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultEnvelopeFormat
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.core.vault.crypto.VaultFormatException
import com.nova.downloader.core.vault.crypto.VaultKeyUnavailableException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class VaultCryptoTest {

    private val aad = VaultFileAad.forFile("task-1")
    private val media = "nova vault streaming payload".repeat(64).toByteArray()

    @Test
    fun `keystore and generated recovery code unlock the same keyset`() {
        val keystore = AesGcmTestKeyWrapper()
        val created = VaultCrypto.create(keystore)
        val code = requireNotNull(created.recoveryCode)

        assertEquals(32, RecoveryCode.normalize(code).length)
        assertEquals(
            VaultEnvelopeFormat.CODE_CROCKFORD_160,
            created.envelope.recoveryCodeFormat
        )

        val ciphertext = encrypt(VaultCrypto.openWithKeystore(created.envelope, keystore))
        val plaintext = decrypt(
            VaultCrypto.openWithRecovery(created.envelope, code.toCharArray()),
            ciphertext
        )

        assertArrayEquals(media, plaintext)
        assertArrayEquals(media, decrypt(VaultCrypto.openWithKeystore(created.envelope, keystore), ciphertext))
    }

    @Test
    fun `wrong recovery code fails authentication`() {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        val wrong = RecoveryCode.encode(ByteArray(20) { 0x7F })

        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithRecovery(created.envelope, wrong.toCharArray())
        }
    }

    @Test
    fun `corrupt recovery blob fails closed`() {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        val code = requireNotNull(created.recoveryCode)
        val corrupt = created.envelope.copy(
            recoveryWrappedKeyset = created.envelope.recoveryWrappedKeyset.copyOf().also {
                it[it.lastIndex] = (it.last().toInt() xor 1).toByte()
            }
        )

        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithRecovery(corrupt, code.toCharArray())
        }
    }

    @Test
    fun `changing the recovery code keeps media and the keystore wrapper`() {
        val keystore = AesGcmTestKeyWrapper()
        val created = VaultCrypto.create(keystore)
        val oldCode = requireNotNull(created.recoveryCode)
        val ciphertext = encrypt(VaultCrypto.openWithKeystore(created.envelope, keystore))

        val changed = VaultCrypto.changeRecovery(created.envelope, keystore)
        val newCode = requireNotNull(changed.recoveryCode)
        assertNotEquals(oldCode, newCode)
        assertArrayEquals(
            created.envelope.keystoreWrappedKeyset,
            changed.envelope.keystoreWrappedKeyset
        )

        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(changed.envelope, newCode.toCharArray()), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithKeystore(changed.envelope, keystore), ciphertext)
        )
        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithRecovery(changed.envelope, oldCode.toCharArray())
        }
    }

    @Test
    fun `custom passphrase is an alternative recovery secret`() {
        val keystore = AesGcmTestKeyWrapper()
        val passphrase = "correct horse battery staple".toCharArray()
        val created = VaultCrypto.create(keystore, passphrase)

        assertNull(created.recoveryCode)
        assertEquals(
            VaultEnvelopeFormat.CODE_CUSTOM_PASSPHRASE,
            created.envelope.recoveryCodeFormat
        )
        assertEquals(
            VaultCrypto.CUSTOM_PASSPHRASE_ITERATIONS,
            created.envelope.recoveryIterations
        )

        val ciphertext = encrypt(VaultCrypto.openWithKeystore(created.envelope, keystore))
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(created.envelope, passphrase), ciphertext)
        )
        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithRecovery(created.envelope, "wrong passphrase".toCharArray())
        }
    }

    @Test
    fun `repairing the keystore wrapper preserves the recovery wrapper`() {
        val originalKeystore = AesGcmTestKeyWrapper(alias = "keystore-a")
        val created = VaultCrypto.create(originalKeystore)
        val code = requireNotNull(created.recoveryCode)
        val ciphertext = encrypt(VaultCrypto.openWithKeystore(created.envelope, originalKeystore))

        val replacement = AesGcmTestKeyWrapper(alias = "keystore-b")
        val repaired = VaultCrypto.repairKeystore(
            created.envelope,
            code.toCharArray(),
            replacement
        )

        assertEquals("keystore-b", repaired.keystoreAlias)
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithKeystore(repaired, replacement), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(repaired, code.toCharArray()), ciphertext)
        )
        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithKeystore(repaired, originalKeystore)
        }
    }

    @Test
    fun `corrupt envelope header is rejected before unlock`() {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        val code = requireNotNull(created.recoveryCode)
        val broken = created.envelope.copy(recoverySalt = ByteArray(1))

        assertThrows(VaultFormatException::class.java) {
            VaultCrypto.openWithRecovery(broken, code.toCharArray())
        }
    }

    @Test
    fun `pin and keystore wrappers unlock identical keyset as recovery code`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val pin = "246810".toCharArray()
        val created = VaultCrypto.createWithPin(keystore, pin)
        val code = requireNotNull(created.recoveryCode)

        assertEquals(VaultEnvelopeFormat.VERSION_PIN, created.envelope.version)
        val ciphertext = encrypt(VaultCrypto.openWithPin(created.envelope, pin, keystore))
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(created.envelope, code.toCharArray()), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithPin(created.envelope, "246810".toCharArray(), keystore), ciphertext)
        )
    }

    @Test
    fun `wrong pin fails auth while mismatched keystore signals key unavailable`() {
        val keystoreA = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val keystoreB = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val created = VaultCrypto.createWithPin(keystoreA, "135790".toCharArray())

        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithPin(created.envelope, "999999".toCharArray(), keystoreA)
        }
        assertThrows(VaultKeyUnavailableException::class.java) {
            VaultCrypto.openWithPin(created.envelope, "135790".toCharArray(), keystoreB)
        }
        assertThrows(VaultFormatException::class.java) {
            VaultCrypto.createWithPin(keystoreA, "12345".toCharArray())
        }
        assertThrows(VaultFormatException::class.java) {
            VaultCrypto.createWithPin(keystoreA, "12ab56".toCharArray())
        }
    }

    @Test
    fun `changing or resetting pin preserves existing media and recovery code`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val created = VaultCrypto.createWithPin(keystore, "112233".toCharArray())
        val code = requireNotNull(created.recoveryCode)
        val ciphertext = encrypt(
            VaultCrypto.openWithPin(created.envelope, "112233".toCharArray(), keystore)
        )

        val changed = VaultCrypto.changePin(
            envelope = created.envelope,
            currentPin = "112233".toCharArray(),
            newPin = "445566".toCharArray(),
            keystore = keystore
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithPin(changed, "445566".toCharArray(), keystore), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(changed, code.toCharArray()), ciphertext)
        )
        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithPin(changed, "112233".toCharArray(), keystore)
        }

        val replacementKeystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val reset = VaultCrypto.resetPinWithRecovery(
            envelope = changed,
            recoverySecret = code.toCharArray(),
            newPin = "778899".toCharArray(),
            keystore = replacementKeystore
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithPin(reset, "778899".toCharArray(), replacementKeystore), ciphertext)
        )
    }

    @Test
    fun `upgrading v1 envelope to pin preserves existing media`() {
        val v1Keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.KEYSTORE_ALIAS)
        val v1 = VaultCrypto.create(v1Keystore)
        val ciphertext = encrypt(VaultCrypto.openWithKeystore(v1.envelope, v1Keystore))

        val pinKeystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val upgraded = VaultCrypto.upgradeV1ToPin(
            envelope = v1.envelope,
            v1Keystore = v1Keystore,
            newPin = "654321".toCharArray(),
            pinKeystore = pinKeystore
        )
        val newCode = requireNotNull(upgraded.recoveryCode)
        assertEquals(VaultEnvelopeFormat.VERSION_PIN, upgraded.envelope.version)
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithPin(upgraded.envelope, "654321".toCharArray(), pinKeystore), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(upgraded.envelope, newCode.toCharArray()), ciphertext)
        )
    }

    @Test
    fun `v3 pin mixes hardware HMAC, supports parallel L1 reset, and rejects wrong HMAC key`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val pinMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val wrongMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val l1Keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.L1_KEYSTORE_ALIAS)
        val created = VaultCrypto.createWithPin(
            keystore = keystore,
            pin = "135790".toCharArray(),
            pinMixer = pinMixer,
            l1Keystore = l1Keystore
        )
        val code = requireNotNull(created.recoveryCode)

        assertEquals(VaultEnvelopeFormat.VERSION_LADDER, created.envelope.version)
        assertTrue(created.envelope.hasL1Slot)

        val ciphertext = encrypt(
            VaultCrypto.openWithPin(created.envelope, "135790".toCharArray(), keystore, pinMixer)
        )
        assertThrows(VaultAuthenticationException::class.java) {
            VaultCrypto.openWithPin(created.envelope, "135790".toCharArray(), keystore, wrongMixer)
        }

        // L1 unlocks and binds a new PIN + fresh Keystore/HMAC keys without knowing the old PIN
        val freshKeystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val freshMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val resetByL1 = VaultCrypto.resetPinWithL1(
            envelope = created.envelope,
            l1Keystore = l1Keystore,
            newPin = "246810".toCharArray(),
            keystore = freshKeystore,
            pinMixer = freshMixer
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithPin(resetByL1, "246810".toCharArray(), freshKeystore, freshMixer), ciphertext)
        )
        // L2 recovery still opens seamlessly after L1 PIN reset
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(resetByL1, code.toCharArray()), ciphertext)
        )
    }

    @Test
    fun `v3 attaches parallel L1 later without invalidating existing PIN or L2 recovery`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val pinMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val l1Keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.L1_KEYSTORE_ALIAS)
        val created = VaultCrypto.createWithPin(
            keystore = keystore,
            pin = "112233".toCharArray(),
            pinMixer = pinMixer,
            l1Keystore = null
        )
        assertFalse(created.envelope.hasL1Slot)

        val withL1 = VaultCrypto.attachL1WithPin(
            envelope = created.envelope,
            pin = "112233".toCharArray(),
            keystore = keystore,
            pinMixer = pinMixer,
            l1Keystore = l1Keystore
        )
        assertTrue(withL1.hasL1Slot)
        val ciphertext = encrypt(
            VaultCrypto.openWithPin(withL1, "112233".toCharArray(), keystore, pinMixer)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithL1(withL1, l1Keystore), ciphertext)
        )
        assertArrayEquals(
            media,
            decrypt(VaultCrypto.openWithRecovery(withL1, created.recoveryCode!!.toCharArray()), ciphertext)
        )
    }

    private fun encrypt(aead: StreamingAead, plaintext: ByteArray = media): ByteArray {
        val output = ByteArrayOutputStream()
        aead.newEncryptingStream(output, aad).use { it.write(plaintext) }
        return output.toByteArray()
    }

    private fun decrypt(aead: StreamingAead, ciphertext: ByteArray): ByteArray =
        aead.newDecryptingStream(ByteArrayInputStream(ciphertext), aad).use { it.readBytes() }
}
