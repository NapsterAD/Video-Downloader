package com.nova.downloader

import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultEnvelope
import com.nova.downloader.core.vault.crypto.VaultEnvelopeCodec
import com.nova.downloader.core.vault.crypto.VaultEnvelopeFormat
import com.nova.downloader.core.vault.crypto.VaultEnvelopeStore
import com.nova.downloader.core.vault.crypto.VaultFormatException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultEnvelopeTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `codec round-trips every field`() {
        val envelope = sample()
        val decoded = VaultEnvelopeCodec.decode(VaultEnvelopeCodec.encode(envelope))

        assertEquals(envelope, decoded)
    }

    @Test
    fun `magic version flags and truncation fail closed`() {
        val encoded = VaultEnvelopeCodec.encode(sample())

        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encoded.copyOf().also { it[0] = 'X'.code.toByte() })
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encoded.copyOf().also { it[9] = 2 })
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encoded.copyOf().also { it[11] = 1 })
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encoded.copyOf(encoded.size - 1))
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encoded + 0)
        }
    }

    @Test
    fun `invalid sizes and KDF pairing are rejected before writing`() {
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(
                sample().copy(
                    keystoreWrappedKeyset = ByteArray(VaultEnvelopeFormat.MAX_WRAPPED_BYTES + 1)
                )
            )
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(sample().copy(recoverySalt = ByteArray(1)))
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(sample().copy(keystoreNonce = ByteArray(1)))
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(
                sample().copy(
                    recoveryKdf = VaultEnvelopeFormat.KDF_HKDF_SHA256,
                    recoveryCodeFormat = VaultEnvelopeFormat.CODE_CUSTOM_PASSPHRASE,
                    recoveryIterations = VaultCrypto.CUSTOM_PASSPHRASE_ITERATIONS
                )
            )
        }
    }

    @Test
    fun `keystore AAD ignores recovery fields while recovery AAD binds them`() {
        val original = sample()
        val changedRecovery = original.copy(
            recoverySalt = ByteArray(16) { 0x66 },
            updatedAtMillis = original.updatedAtMillis + 1
        )

        assertArrayEquals(
            VaultEnvelopeCodec.keystoreAad(original),
            VaultEnvelopeCodec.keystoreAad(changedRecovery)
        )
        assertFalse(
            VaultEnvelopeCodec.recoveryAad(original)
                .contentEquals(VaultEnvelopeCodec.recoveryAad(changedRecovery))
        )
        assertFalse(
            VaultEnvelopeCodec.keystoreAad(original)
                .contentEquals(VaultEnvelopeCodec.recoveryAad(original))
        )
    }

    @Test
    fun `store writes reads replaces and deletes atomically`() {
        val directory = temporaryFolder.newFolder("vault")
        val store = VaultEnvelopeStore(directory)
        assertFalse(store.exists())
        assertNull(store.read())

        val first = sample()
        store.write(first)
        assertTrue(store.exists())
        assertEquals(first, store.read())

        val second = first.copy(updatedAtMillis = first.updatedAtMillis + 5)
        store.write(second)
        assertEquals(second, store.read())

        store.delete()
        assertFalse(store.exists())
        assertNull(store.read())
    }

    @Test
    fun `store rejects a corrupt envelope`() {
        val directory = temporaryFolder.newFolder("corrupt")
        val store = VaultEnvelopeStore(directory)
        store.envelopeFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        assertThrows(VaultFormatException::class.java) { store.read() }
    }

    @Test
    fun `v2 pin codec round-trips every field`() {
        val envelope = sampleV2()
        val decoded = VaultEnvelopeCodec.decode(VaultEnvelopeCodec.encode(envelope))

        assertEquals(envelope, decoded)
    }

    @Test
    fun `v2 pin AAD and recovery AAD are isolated and prevent downgrade`() {
        val original = sampleV2()
        val changedRecovery = original.copy(
            recoverySalt = ByteArray(16) { 0x66 },
            updatedAtMillis = original.updatedAtMillis + 10
        )
        val changedPin = original.copy(
            pinSalt = ByteArray(16) { 0x77 },
            pinIterations = VaultCrypto.PIN_PBKDF2_ITERATIONS - 10_000
        )

        assertArrayEquals(
            VaultEnvelopeCodec.pinKeystoreAad(original),
            VaultEnvelopeCodec.pinKeystoreAad(changedRecovery)
        )
        assertArrayEquals(
            VaultEnvelopeCodec.pinInnerAad(original),
            VaultEnvelopeCodec.pinInnerAad(changedRecovery)
        )
        assertArrayEquals(
            VaultEnvelopeCodec.recoveryAad(original),
            VaultEnvelopeCodec.recoveryAad(changedPin)
        )
        assertFalse(
            VaultEnvelopeCodec.pinInnerAad(original)
                .contentEquals(VaultEnvelopeCodec.pinInnerAad(changedPin))
        )
        assertFalse(
            VaultEnvelopeCodec.pinKeystoreAad(original)
                .contentEquals(VaultEnvelopeCodec.pinInnerAad(original))
        )
    }

    @Test
    fun `v2 invalid pin policy and v1 pin field smuggling are rejected`() {
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(
                sample().copy(pinSalt = ByteArray(16) { 0x11 })
            )
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(
                sampleV2().copy(pinIterations = VaultEnvelopeFormat.PBKDF2_MIN_ITERATIONS - 1)
            )
        }
        val encodedV2 = VaultEnvelopeCodec.encode(sampleV2())
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.decode(encodedV2.copyOf().also { it[9] = 1 })
        }
    }

    private fun sample(): VaultEnvelope = VaultEnvelope(
        version = VaultEnvelopeFormat.VERSION,
        flags = 0,
        envelopeId = ByteArray(16) { it.toByte() },
        createdAtMillis = 1_700_000_000_000,
        updatedAtMillis = 1_700_000_001_000,
        keysetFormat = VaultEnvelopeFormat.KEYSET_FORMAT_TINK_PROTO,
        keystoreAlias = "nova.vault.kek.v1",
        recoveryKdf = VaultEnvelopeFormat.KDF_HKDF_SHA256,
        recoveryCodeFormat = VaultEnvelopeFormat.CODE_CROCKFORD_160,
        recoverySalt = ByteArray(16) { 0x11 },
        recoveryIterations = 0,
        keystoreNonce = ByteArray(12) { 0x22 },
        keystoreWrappedKeyset = ByteArray(48) { 0x33 },
        recoveryNonce = ByteArray(12) { 0x44 },
        recoveryWrappedKeyset = ByteArray(48) { 0x55 }
    )

    private fun sampleV2(): VaultEnvelope = sample().copy(
        version = VaultEnvelopeFormat.VERSION_PIN,
        keystoreAlias = VaultCrypto.PIN_KEYSTORE_ALIAS,
        pinKdf = VaultEnvelopeFormat.KDF_PBKDF2_HMAC_SHA256,
        pinFormat = VaultEnvelopeFormat.PIN_FORMAT_6_DIGIT,
        pinSalt = ByteArray(16) { 0x66 },
        pinIterations = VaultCrypto.PIN_PBKDF2_ITERATIONS
    )

    private fun sampleV3(withL1: Boolean = false): VaultEnvelope = sampleV2().copy(
        version = VaultEnvelopeFormat.VERSION_LADDER,
        flags = if (withL1) VaultEnvelopeFormat.FLAG_HAS_L1 else 0,
        pinKdf = VaultEnvelopeFormat.KDF_KEYSTORE_HMAC_PBKDF2,
        hmacAlias = VaultCrypto.PIN_HMAC_ALIAS,
        l1KeystoreAlias = if (withL1) VaultCrypto.L1_KEYSTORE_ALIAS else "",
        l1Nonce = if (withL1) ByteArray(12) { 0x77 } else ByteArray(0),
        l1WrappedKeyset = if (withL1) ByteArray(48) { 0x88.toByte() } else ByteArray(0)
    )

    @Test
    fun `v3 ladder codec round-trips without and with parallel L1 slot`() {
        val noL1 = sampleV3(withL1 = false)
        assertEquals(noL1, VaultEnvelopeCodec.decode(VaultEnvelopeCodec.encode(noL1)))

        val withL1 = sampleV3(withL1 = true)
        assertEquals(withL1, VaultEnvelopeCodec.decode(VaultEnvelopeCodec.encode(withL1)))
    }

    @Test
    fun `v3 recovery and pin AAD ignore L1 flag attachment`() {
        val withoutL1 = sampleV3(withL1 = false)
        val withL1 = sampleV3(withL1 = true)

        assertArrayEquals(
            VaultEnvelopeCodec.pinInnerAad(withoutL1),
            VaultEnvelopeCodec.pinInnerAad(withL1)
        )
        assertArrayEquals(
            VaultEnvelopeCodec.pinKeystoreAad(withoutL1),
            VaultEnvelopeCodec.pinKeystoreAad(withL1)
        )
        assertArrayEquals(
            VaultEnvelopeCodec.recoveryAad(withoutL1),
            VaultEnvelopeCodec.recoveryAad(withL1)
        )
    }

    @Test
    fun `v3 rejects missing hmac alias or mismatched L1 flag`() {
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(sampleV3().copy(hmacAlias = ""))
        }
        assertThrows(VaultFormatException::class.java) {
            VaultEnvelopeCodec.encode(sampleV3(withL1 = true).copy(flags = 0))
        }
    }
}
