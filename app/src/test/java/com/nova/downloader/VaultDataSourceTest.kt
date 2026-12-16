package com.nova.downloader

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.google.crypto.tink.StreamingAead
import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.feature.player.VaultDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VaultDataSourceTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var ciphertextFile: File
    private lateinit var streamingAead: StreamingAead
    private val aad = VaultFileAad.forFile("task-42")
    private val uri: Uri = VaultDataSource.contentUri("task-42")
    private val plaintext = ByteArray(1000) { ((it * 31) and 0xFF).toByte() }

    @Before
    fun setUp() {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        streamingAead = VaultCrypto.openWithRecovery(
            created.envelope,
            requireNotNull(created.recoveryCode).toCharArray()
        )
        ciphertextFile = temporaryFolder.newFile("task-42.nova")
        FileOutputStream(ciphertextFile).use { output ->
            streamingAead.newEncryptingStream(output, aad).use { it.write(plaintext) }
        }
    }

    @Test
    fun `reads the whole plaintext from the start`() {
        val source = source()
        try {
            assertEquals(plaintext.size.toLong(), source.open(spec()))
            assertArrayEquals(plaintext, readFully(source, plaintext.size))
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
        } finally {
            source.close()
        }
    }

    @Test
    fun `honours a position and a bounded length`() {
        val source = source()
        try {
            assertEquals(75L, source.open(spec(position = 200, length = 75)))
            assertArrayEquals(
                plaintext.copyOfRange(200, 275),
                readFully(source, 75)
            )
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
        } finally {
            source.close()
        }
    }

    @Test
    fun `reads the final short range and reports EOF`() {
        val source = source()
        try {
            // Media3 contract: a bounded request reports the requested length
            // even when it extends past EOF; read() then stops at the tail.
            assertEquals(100L, source.open(spec(position = 990, length = 100)))
            assertArrayEquals(
                plaintext.copyOfRange(990, 1000),
                readFully(source, 10)
            )
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(8), 0, 8))
        } finally {
            source.close()
        }
    }

    @Test
    fun `open at the exact end succeeds and reads immediately return EOF`() {
        val source = source()
        try {
            assertEquals(
                0L,
                source.open(spec(position = plaintext.size.toLong()))
            )
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(8), 0, 8))
        } finally {
            source.close()
        }
    }

    @Test
    fun `reopens after close at a new position`() {
        val source = source()
        try {
            source.open(spec(position = 0, length = 10))
            assertArrayEquals(plaintext.copyOfRange(0, 10), readFully(source, 10))
            source.close()

            source.open(spec(position = 500, length = 10))
            assertArrayEquals(plaintext.copyOfRange(500, 510), readFully(source, 10))
        } finally {
            source.close()
        }
    }

    @Test
    fun `position beyond plaintext length is rejected`() {
        val source = source()
        try {
            val error = assertThrows(DataSourceException::class.java) {
                source.open(spec(position = plaintext.size.toLong() + 1))
            }
            assertEquals(
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                error.reason
            )
            assertTrue(DataSourceException.isCausedByPositionOutOfRange(error))
        } finally {
            source.close()
        }
    }

    @Test
    fun `close after a failed open is safe`() {
        val missing = source().copyForFile(File(ciphertextFile.parentFile, "missing.nova"))
        assertThrows(DataSourceException::class.java) {
            missing.open(spec())
        }
        missing.close()
    }

    @Test
    fun `wrong AAD fails on read, not with plaintext`() {
        val source = source(sourceAad = VaultFileAad.forFile("other-task"))
        try {
            assertThrows(DataSourceException::class.java) {
                source.open(spec())
                source.read(ByteArray(16), 0, 16)
            }
        } finally {
            runCatching { source.close() }
        }
    }

    @Test
    fun `missing ciphertext reports file-not-found`() {
        val missing = VaultDataSource(
            ciphertextFile = File(ciphertextFile.parentFile, "missing.nova"),
            streamingAead = streamingAead,
            aad = aad,
            plaintextLength = 10,
            contentUri = uri
        )
        val error = assertThrows(DataSourceException::class.java) {
            missing.open(spec())
        }
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, error.reason)
    }

    @Test
    fun `uri is opaque while open and null while closed`() {
        val source = source()
        assertNull(source.getUri())
        try {
            source.open(spec())
            val openUri = requireNotNull(source.getUri())
            assertEquals("nova-vault", openUri.scheme)
            assertFalse(openUri.toString().contains(ciphertextFile.absolutePath))
            assertTrue(openUri.toString().startsWith("nova-vault://vault/task-42"))
        } finally {
            source.close()
        }
        assertNull(source.getUri())
    }

    private fun VaultDataSource.copyForFile(file: File): VaultDataSource = VaultDataSource(
        ciphertextFile = file,
        streamingAead = streamingAead,
        aad = aad,
        plaintextLength = plaintext.size.toLong(),
        contentUri = this@VaultDataSourceTest.uri
    )

    private fun source(
        sourceAad: ByteArray = aad
    ): VaultDataSource = VaultDataSource(
        ciphertextFile = ciphertextFile,
        streamingAead = streamingAead,
        aad = sourceAad,
        plaintextLength = plaintext.size.toLong(),
        contentUri = uri
    )

    private fun spec(
        position: Long = 0,
        length: Long = C.LENGTH_UNSET.toLong()
    ): DataSpec {
        val builder = DataSpec.Builder()
            .setUri(uri)
            .setPosition(position)
        if (length != C.LENGTH_UNSET.toLong()) {
            builder.setLength(length)
        }
        return builder.build()
    }

    private fun readFully(source: VaultDataSource, expected: Int): ByteArray {
        val output = ByteArray(expected)
        var offset = 0
        while (offset < expected) {
            val read = source.read(output, offset, expected - offset)
            if (read == C.RESULT_END_OF_INPUT) break
            assertTrue("read returned $read", read > 0)
            offset += read
        }
        assertEquals(expected, offset)
        return output
    }
}
