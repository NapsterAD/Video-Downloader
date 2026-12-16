package com.nova.downloader

import com.nova.downloader.core.media.CoverArt
import com.nova.downloader.core.media.IsoBmffMetadataTagger
import com.nova.downloader.core.media.IsoBmffTagUpdate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

class IsoBmffMetadataTaggerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writeTags_moovAtEnd_writesMetadataAndCoverAndKeepsChunkPayloads() {
        val chunkA = "VIDEO_FRAME_0001".toByteArray(StandardCharsets.US_ASCII)
        val chunkB = "AUDIO_FRAME_0002".toByteArray(StandardCharsets.US_ASCII)
        val jpegBytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0xFF.toByte(), 0xD9.toByte()
        )
        val file = tempFolder.newFile("moov-end.mp4")
        val initialOffsets = writeSyntheticMp4(
            dest = file,
            moovBeforeMdat = false,
            chunkA = chunkA,
            chunkB = chunkB
        )

        val updated = IsoBmffMetadataTagger.writeTags(
            file = file,
            update = IsoBmffTagUpdate(
                title = "Café Live — Session 01",
                artist = "Studio NOVA",
                tool = "NOVA",
                coverArt = CoverArt(jpegBytes, CoverArt.Format.JPEG),
                album = "Midnight Sessions",
                releaseYear = "2026",
                trackNumber = 4
            )
        )

        assertTrue(updated)
        val readBack = IsoBmffMetadataTagger.readTags(file)
        assertNotNull(readBack)
        assertEquals("Café Live — Session 01", readBack!!.title)
        assertEquals("Studio NOVA", readBack.artist)
        assertEquals("NOVA", readBack.tool)
        assertEquals("Midnight Sessions", readBack.album)
        assertEquals("2026", readBack.releaseYear)
        assertEquals(4, readBack.trackNumber)
        assertNotNull(readBack.coverArt)
        assertEquals(CoverArt.Format.JPEG, readBack.coverArt!!.format)
        assertArrayEquals(jpegBytes, readBack.coverArt!!.bytes)

        // Chunk offsets before moov stay exact and point to intact payload bytes.
        val afterOffsets = readChunkOffsets(file)
        assertEquals(initialOffsets.stcoOffsets, afterOffsets.stcoOffsets)
        assertEquals(initialOffsets.co64Offsets, afterOffsets.co64Offsets)
        assertChunkBytesAt(file, afterOffsets.stcoOffsets[0], chunkA)
        assertChunkBytesAt(file, afterOffsets.co64Offsets[1], chunkB)
    }

    @Test
    fun writeTags_moovBeforeMdat_shiftsStcoAndCo64OffsetsByMoovDelta() {
        val chunkA = "FASTSTART_CHUNK_1".toByteArray(StandardCharsets.US_ASCII)
        val chunkB = "FASTSTART_CHUNK_2".toByteArray(StandardCharsets.US_ASCII)
        val pngBytes = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        )
        val file = tempFolder.newFile("fast-start.m4a")
        val beforeOffsets = writeSyntheticMp4(
            dest = file,
            moovBeforeMdat = true,
            chunkA = chunkA,
            chunkB = chunkB
        )
        val oldSize = file.length()

        val updated = IsoBmffMetadataTagger.writeTags(
            file = file,
            update = IsoBmffTagUpdate(
                title = "Midnight Mix",
                artist = "DJ Nova",
                tool = "NOVA",
                coverArt = CoverArt(pngBytes, CoverArt.Format.PNG)
            )
        )

        assertTrue(updated)
        val delta = file.length() - oldSize
        assertTrue("Added metadata must expand fast-start moov", delta > 0L)

        val readBack = IsoBmffMetadataTagger.readTags(file)!!
        assertEquals("Midnight Mix", readBack.title)
        assertEquals("DJ Nova", readBack.artist)
        assertEquals("NOVA", readBack.tool)
        assertEquals(CoverArt.Format.PNG, readBack.coverArt?.format)
        assertArrayEquals(pngBytes, readBack.coverArt?.bytes)

        val afterOffsets = readChunkOffsets(file)
        assertEquals(
            beforeOffsets.stcoOffsets.map { it + delta },
            afterOffsets.stcoOffsets
        )
        assertEquals(
            beforeOffsets.co64Offsets.map { it + delta },
            afterOffsets.co64Offsets
        )
        assertChunkBytesAt(file, afterOffsets.stcoOffsets[0], chunkA)
        assertChunkBytesAt(file, afterOffsets.stcoOffsets[1], chunkB)
        assertChunkBytesAt(file, afterOffsets.co64Offsets[0], chunkA)
        assertChunkBytesAt(file, afterOffsets.co64Offsets[1], chunkB)
    }

    @Test
    fun writeTags_renameTitleOnly_preservesArtistToolAndCoverArt() {
        val jpegBytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(),
            0x01, 0x02, 0x03, 0xFF.toByte(), 0xD9.toByte()
        )
        val file = tempFolder.newFile("rename.mp4")
        writeSyntheticMp4(
            dest = file,
            moovBeforeMdat = true,
            chunkA = "AAA".toByteArray(),
            chunkB = "BBB".toByteArray()
        )

        assertTrue(
            IsoBmffMetadataTagger.writeTags(
                file,
                IsoBmffTagUpdate(
                    title = "Initial Title",
                    artist = "Original Creator",
                    tool = "NOVA",
                    coverArt = CoverArt(jpegBytes, CoverArt.Format.JPEG)
                )
            )
        )

        assertTrue(
            IsoBmffMetadataTagger.writeTags(
                file,
                IsoBmffTagUpdate(title = "Renamed Title")
            )
        )

        val tags = IsoBmffMetadataTagger.readTags(file)!!
        assertEquals("Renamed Title", tags.title)
        assertEquals("Original Creator", tags.artist)
        assertEquals("NOVA", tags.tool)
        assertArrayEquals(jpegBytes, tags.coverArt?.bytes)
    }

    @Test
    fun writeTags_nonIsoBmffFile_returnsFalseAndLeavesBytesUntouched() {
        val raw = "TS-PACKET-NON-MP4-BYTES".toByteArray(StandardCharsets.UTF_8)
        val file = tempFolder.newFile("stream.ts").apply { writeBytes(raw) }

        val updated = IsoBmffMetadataTagger.writeTags(
            file,
            IsoBmffTagUpdate(title = "Should Not Modify", artist = "Author")
        )

        assertFalse(updated)
        assertNull(IsoBmffMetadataTagger.readTags(file))
        assertArrayEquals(raw, file.readBytes())
    }

    // ---------------------------------------------------------------------
    // Synthetic ISO-BMFF builders & box readers
    // ---------------------------------------------------------------------

    private data class RecordedOffsets(
        val stcoOffsets: List<Long>,
        val co64Offsets: List<Long>
    )

    private fun writeSyntheticMp4(
        dest: File,
        moovBeforeMdat: Boolean,
        chunkA: ByteArray,
        chunkB: ByteArray
    ): RecordedOffsets {
        val ftyp = wrap("ftyp", "isom".toAscii() + int32(0x200) + "isomiso2".toAscii())
        val mvhd = wrap("mvhd", ByteArray(96))
        val mdat = wrap("mdat", chunkA + chunkB)

        fun buildMoov(offsetA: Long, offsetB: Long): ByteArray {
            val stco = wrap("stco", ByteArray(8) + int32(offsetA.toInt()) + int32(offsetB.toInt())).also {
                writeInt32(it, 12, 2)
            }
            val co64 = wrap("co64", ByteArray(8) + int64(offsetA) + int64(offsetB)).also {
                writeInt32(it, 12, 2)
            }
            val stbl = wrap("stbl", stco + co64)
            val minf = wrap("minf", stbl)
            val mdia = wrap("mdia", minf)
            val trak = wrap("trak", mdia)
            return wrap("moov", mvhd + trak)
        }

        val placeholderMoov = buildMoov(0L, 0L)
        val mdatPayloadStart = if (moovBeforeMdat) {
            ftyp.size.toLong() + placeholderMoov.size.toLong() + 8L
        } else {
            ftyp.size.toLong() + 8L
        }
        val offA = mdatPayloadStart
        val offB = mdatPayloadStart + chunkA.size
        val realMoov = buildMoov(offA, offB)
        assertEquals(placeholderMoov.size, realMoov.size)

        val out = ByteArrayOutputStream().apply {
            write(ftyp)
            if (moovBeforeMdat) {
                write(realMoov)
                write(mdat)
            } else {
                write(mdat)
                write(realMoov)
            }
        }.toByteArray()
        dest.writeBytes(out)
        return RecordedOffsets(listOf(offA, offB), listOf(offA, offB))
    }

    private fun readChunkOffsets(file: File): RecordedOffsets {
        val all = file.readBytes()
        val stco = mutableListOf<Long>()
        val co64 = mutableListOf<Long>()
        fun scanBoxes(start: Int, end: Int) {
            var pos = start
            while (pos + 8 <= end) {
                val size = readInt32(all, pos)
                val type = String(all, pos + 4, 4, StandardCharsets.ISO_8859_1)
                val next = pos + size
                when (type) {
                    "moov", "trak", "mdia", "minf", "stbl" -> scanBoxes(pos + 8, next)
                    "stco" -> {
                        val count = readInt32(all, pos + 12)
                        for (i in 0 until count) {
                            stco += (readInt32(all, pos + 16 + i * 4).toLong() and 0xFFFFFFFFL)
                        }
                    }
                    "co64" -> {
                        val count = readInt32(all, pos + 12)
                        for (i in 0 until count) {
                            co64 += readInt64(all, pos + 16 + i * 8)
                        }
                    }
                }
                pos = next
            }
        }
        scanBoxes(0, all.size)
        return RecordedOffsets(stco, co64)
    }

    private fun assertChunkBytesAt(file: File, offset: Long, expected: ByteArray) {
        val actual = ByteArray(expected.size)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            raf.readFully(actual)
        }
        assertArrayEquals("Payload at offset $offset shifted out of alignment", expected, actual)
    }

    private fun wrap(type: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        writeInt32(out, 0, out.size)
        val ascii = type.toAscii()
        System.arraycopy(ascii, 0, out, 4, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    private fun String.toAscii() = toByteArray(StandardCharsets.ISO_8859_1)

    private fun int32(v: Int): ByteArray = ByteArray(4).also { writeInt32(it, 0, v) }

    private fun int64(v: Long): ByteArray = ByteArray(8).also { writeInt64(it, 0, v) }

    private fun readInt32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun readInt64(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFFL) shl 56) or
            ((b[o + 1].toLong() and 0xFFL) shl 48) or
            ((b[o + 2].toLong() and 0xFFL) shl 40) or
            ((b[o + 3].toLong() and 0xFFL) shl 32) or
            ((b[o + 4].toLong() and 0xFFL) shl 24) or
            ((b[o + 5].toLong() and 0xFFL) shl 16) or
            ((b[o + 6].toLong() and 0xFFL) shl 8) or
            (b[o + 7].toLong() and 0xFFL)

    private fun writeInt32(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 24) and 0xFF).toByte()
        b[o + 1] = ((v ushr 16) and 0xFF).toByte()
        b[o + 2] = ((v ushr 8) and 0xFF).toByte()
        b[o + 3] = (v and 0xFF).toByte()
    }

    private fun writeInt64(b: ByteArray, o: Int, v: Long) {
        b[o] = ((v ushr 56) and 0xFFL).toByte()
        b[o + 1] = ((v ushr 48) and 0xFFL).toByte()
        b[o + 2] = ((v ushr 40) and 0xFFL).toByte()
        b[o + 3] = ((v ushr 32) and 0xFFL).toByte()
        b[o + 4] = ((v ushr 24) and 0xFFL).toByte()
        b[o + 5] = ((v ushr 16) and 0xFFL).toByte()
        b[o + 6] = ((v ushr 8) and 0xFFL).toByte()
        b[o + 7] = (v and 0xFFL).toByte()
    }
}
