package com.nova.downloader

import com.nova.downloader.core.vault.crypto.VaultCrypto
import com.nova.downloader.core.vault.crypto.VaultFileAad
import com.nova.downloader.core.vault.crypto.VaultFileCipher
import com.nova.downloader.core.vault.crypto.VaultItemMetadata
import com.nova.downloader.core.vault.crypto.VaultMetadataStore
import com.nova.downloader.engine.hls.HlsPlaylistParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

/**
 * Deterministic performance budgets (`R-008`) catching catastrophic O(N^2)
 * parser or Vault crypto regressions on standard JVM CI runners.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NovaPerformanceBudgetTest {

    @Test
    fun `hls 500-segment playlist parses well under budget`() {
        val sb = StringBuilder("#EXTM3U\n#EXT-X-TARGETDURATION:4\n")
        repeat(500) { idx ->
            sb.append("#EXTINF:4.0,\nseg-$idx.ts\n")
        }
        sb.append("#EXT-X-ENDLIST\n")
        val text = sb.toString()

        val startNs = System.nanoTime()
        val playlist = HlsPlaylistParser.parse(text, "https://cdn.example.com/live/index.m3u8")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(500, playlist.segments.size)
        assertTrue("500-segment HLS parse took ${elapsedMs}ms", elapsedMs < 1_500L)
    }

    @Test
    fun `vault 1MB stream encryption and metadata round-trip stay well under budget`() {
        val created = VaultCrypto.create(AesGcmTestKeyWrapper())
        val aead = VaultCrypto.openWithRecovery(created.envelope, created.recoveryCode!!.toCharArray())
        val dir = Files.createTempDirectory("nova-perf").toFile()
        try {
            val payload = ByteArray(1024 * 1024) { (it and 0xFF).toByte() }
            val cipherFile = File(dir, "1mb.nova")
            val metaFile = File(dir, "1mb.meta")
            val metaTmp = File(dir, "1mb.meta.tmp")

            val startNs = System.nanoTime()
            VaultFileCipher.encryptFromStream(
                streamingAead = aead,
                input = ByteArrayInputStream(payload),
                destination = cipherFile,
                aad = VaultFileAad.forFile("perf-1")
            )
            VaultMetadataStore.write(
                streamingAead = aead,
                destination = metaFile,
                tempFile = metaTmp,
                taskId = "perf-1",
                metadata = VaultItemMetadata(
                    title = "Benchmark Clip",
                    fileName = "benchmark.mp4",
                    sourceUrl = "https://cdn.example.com/benchmark.mp4",
                    pageUrl = null,
                    mimeType = "video/mp4"
                )
            )
            val readMeta = VaultMetadataStore.read(aead, metaFile, "perf-1")
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

            assertEquals("Benchmark Clip", readMeta?.title)
            assertTrue("1MB vault encrypt + metadata took ${elapsedMs}ms", elapsedMs < 3_000L)
        } finally {
            dir.deleteRecursively()
        }
    }
}
