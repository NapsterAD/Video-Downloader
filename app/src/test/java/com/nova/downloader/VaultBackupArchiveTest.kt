package com.nova.downloader

import com.nova.downloader.core.vault.crypto.VaultAuthenticationException
import com.nova.downloader.core.vault.crypto.VaultBackupArchive
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultEnvelopeFormat
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.core.vault.crypto.VaultFileCipher
import com.nova.downloader.core.vault.crypto.VaultFormatException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class VaultBackupArchiveTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `export omits pin and keystore secrets and restores verified items with recovery code`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val pinMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val created = VaultCrypto.createWithPin(
            keystore = keystore,
            pin = "123456".toCharArray(),
            pinMixer = pinMixer
        )
        val recoveryCode = requireNotNull(created.recoveryCode)
        val serializedKeyset = VaultCrypto.unwrapPinRaw(
            envelope = created.envelope,
            pin = "123456".toCharArray(),
            keystore = keystore,
            pinMixer = pinMixer
        )
        val aead = VaultCrypto.parseStreamingAeadPublic(serializedKeyset)

        val itemId = "item-1"
        val mediaBytes = "secret-gallery-photo-bytes".toByteArray()
        val encryptedFile = File(tempFolder.newFolder("vault-src"), "$itemId.nova")
        VaultFileCipher.encryptFromStream(
            streamingAead = aead,
            input = ByteArrayInputStream(mediaBytes),
            destination = encryptedFile,
            aad = VaultFileAad.forFile(itemId)
        )

        val exportOut = ByteArrayOutputStream()
        val summary = VaultBackupArchive.exportToStream(
            envelope = created.envelope,
            serializedKeyset = serializedKeyset,
            sourceItems = listOf(
                VaultBackupArchive.BackupSourceItem(
                    entry = VaultBackupArchive.ManifestEntry(
                        id = itemId,
                        title = "Sunset Beach",
                        fileName = "sunset.jpg",
                        mimeType = "image/jpeg",
                        plaintextSize = mediaBytes.size.toLong(),
                        createdAt = 1_700_000_000L,
                        updatedAt = 1_700_000_100L,
                        ciphertextSize = encryptedFile.length()
                    ),
                    encryptedFile = encryptedFile
                )
            ),
            output = exportOut
        )
        serializedKeyset.fill(0)

        assertEquals(1, summary.itemCount)
        val bundleBytes = exportOut.toByteArray()
        val bundleAscii = String(bundleBytes, Charsets.ISO_8859_1)
        // Zero-knowledge check: no local Keystore alias, HMAC alias, or plaintext title/media leaks.
        assertFalse(bundleAscii.contains(VaultCrypto.PIN_KEYSTORE_ALIAS))
        assertFalse(bundleAscii.contains(VaultCrypto.PIN_HMAC_ALIAS))
        assertFalse(bundleAscii.contains("Sunset Beach"))
        assertFalse(bundleAscii.contains("secret-gallery-photo-bytes"))

        // Wrong recovery code fails closed before unpacking payloads
        val wrongStage = tempFolder.newFolder("stage-wrong")
        assertThrows(VaultAuthenticationException::class.java) {
            VaultBackupArchive.decodeAndStage(
                input = ByteArrayInputStream(bundleBytes),
                recoveryCode = "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF-GGGG-HHHH-J".toCharArray(),
                stagingDir = wrongStage
            )
        }

        // Valid recovery code unpacks and verifies payload, ready to bind a new phone's PIN/Keystore
        val stageDir = tempFolder.newFolder("stage-ok")
        val decoded = VaultBackupArchive.decodeAndStage(
            input = ByteArrayInputStream(bundleBytes),
            recoveryCode = recoveryCode.toCharArray(),
            stagingDir = stageDir
        )
        assertEquals(1, decoded.items.size)
        assertEquals("Sunset Beach", decoded.items.single().entry.title)
        assertEquals("image/jpeg", decoded.items.single().entry.mimeType)

        val newPhoneKeystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val newPhoneMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val restoredEnvelope = VaultCrypto.buildV3FromBackupKeyset(
            serializedKeyset = decoded.serializedKeyset,
            recoveryEnvelope = decoded.recoveryHeader,
            recoverySecret = recoveryCode.toCharArray(),
            newPin = "654321".toCharArray(),
            keystore = newPhoneKeystore,
            pinMixer = newPhoneMixer
        )
        decoded.serializedKeyset.fill(0)
        assertEquals(VaultEnvelopeFormat.VERSION_LADDER, restoredEnvelope.version)

        val restoredAead = VaultCrypto.openWithPin(
            envelope = restoredEnvelope,
            pin = "654321".toCharArray(),
            keystore = newPhoneKeystore,
            pinMixer = newPhoneMixer
        )
        val decryptedOut = ByteArrayOutputStream()
        VaultFileCipher.decryptToStream(
            streamingAead = restoredAead,
            source = decoded.items.single().stagedFile,
            output = decryptedOut,
            aad = VaultFileAad.forFile(itemId)
        )
        assertArrayEquals(mediaBytes, decryptedOut.toByteArray())
    }

    @Test
    fun `tampered backup payload fails verification before restore completes`() {
        val keystore = AesGcmTestKeyWrapper(alias = VaultCrypto.PIN_KEYSTORE_ALIAS)
        val pinMixer = HmacTestPinMixer(alias = VaultCrypto.PIN_HMAC_ALIAS)
        val created = VaultCrypto.createWithPin(keystore, "123456".toCharArray(), pinMixer = pinMixer)
        val serializedKeyset = VaultCrypto.unwrapPinRaw(created.envelope, "123456".toCharArray(), keystore, pinMixer)
        val aead = VaultCrypto.parseStreamingAeadPublic(serializedKeyset)

        val itemFile = File(tempFolder.newFolder("tamper-src"), "clip.nova")
        VaultFileCipher.encryptFromStream(aead, ByteArrayInputStream("video-bytes".toByteArray()), itemFile, VaultFileAad.forFile("clip"))

        val exportOut = ByteArrayOutputStream()
        VaultBackupArchive.exportToStream(
            envelope = created.envelope,
            serializedKeyset = serializedKeyset,
            sourceItems = listOf(
                VaultBackupArchive.BackupSourceItem(
                    VaultBackupArchive.ManifestEntry("clip", "Clip", "clip.mp4", "video/mp4", 11L, 1L, 2L, itemFile.length()),
                    itemFile
                )
            ),
            output = exportOut
        )
        val corrupted = exportOut.toByteArray().also { it[it.lastIndex - 3] = (it[it.lastIndex - 3].toInt() xor 0xFF).toByte() }

        val stageDir = tempFolder.newFolder("stage-corrupt")
        assertThrows(Exception::class.java) {
            VaultBackupArchive.decodeAndStage(
                input = ByteArrayInputStream(corrupted),
                recoveryCode = created.recoveryCode!!.toCharArray(),
                stagingDir = stageDir
            )
        }
        assertTrue(stageDir.listFiles().orEmpty().isEmpty())

        assertThrows(VaultFormatException::class.java) {
            VaultBackupArchive.decodeAndStage(
                input = ByteArrayInputStream("NOTABACKUP".toByteArray()),
                recoveryCode = created.recoveryCode!!.toCharArray(),
                stagingDir = tempFolder.newFolder("stage-bad-magic")
            )
        }
    }
}
