package com.nova.downloader.core.media

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Embedded artwork payload supported by ISO-BMFF `covr` atoms.
 *
 * Apple/iTunes `data` type codes: `13` (`0x0D`) for JPEG and `14` (`0x0E`)
 * for PNG. Other image formats (e.g. WebP) should be normalized to JPEG or
 * PNG before writing so system media extractors decode them reliably.
 */
data class CoverArt(
    val bytes: ByteArray,
    val format: Format = Format.JPEG
) {
    enum class Format(val dataTypeCode: Int) {
        JPEG(13),
        PNG(14)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CoverArt) return false
        return format == other.format && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + format.hashCode()
}

/** Values read back from an MP4/M4A container's `moov -> udta -> meta -> ilst`. */
data class IsoBmffMetadata(
    val title: String? = null,
    val artist: String? = null,
    val tool: String? = null,
    val coverArt: CoverArt? = null,
    val album: String? = null,
    val releaseYear: String? = null,
    val trackNumber: Int? = null
)

/** Tag patch applied to an existing MP4/M4A file; null/blank fields preserve existing atoms. */
data class IsoBmffTagUpdate(
    val title: String? = null,
    val artist: String? = null,
    val tool: String? = null,
    val coverArt: CoverArt? = null,
    val album: String? = null,
    val releaseYear: String? = null,
    val trackNumber: Int? = null
) {
    fun hasAnyValue(): Boolean =
        !title.isNullOrBlank() ||
            !artist.isNullOrBlank() ||
            !album.isNullOrBlank() ||
            !releaseYear.isNullOrBlank() ||
            (trackNumber != null && trackNumber > 0) ||
            !tool.isNullOrBlank() ||
            (coverArt != null && coverArt.bytes.isNotEmpty())
}

/**
 * Pure-Kotlin, streaming ISO-BMFF (MP4 / M4V / M4A) metadata & cover-art writer.
 *
 * Writes standard `moov -> udta -> meta -> hdlr('mdir','appl') + ilst` items
 * (`©nam`, `©ART`, `©too`, `covr`) readable by Android's `MediaMetadataRetriever`
 * and standard desktop/mobile media players without external binary parsers.
 *
 * Works identically for:
 * - `moov`-at-end files produced by `MediaMuxer` / `Media3 Transformer`
 * - `moov`-before-`mdat` (fast-start) downloads, automatically shifting
 *   `stco` / `co64` chunk offsets (and any post-`moov` `moof/traf/tfhd` base
 *   offsets) by `newMoovSize - oldMoovSize`.
 *
 * Top-level `mdat` payloads are never buffered into heap: they stream through
 * bounded 64 KB buffers into a sibling temporary file, verified for box
 * structural integrity, and swapped atomically.
 */
object IsoBmffMetadataTagger {

    private const val MAX_MOOV_BYTES = 32L * 1024L * 1024L
    private const val MAX_MOOF_BYTES = 8L * 1024L * 1024L
    private const val COPY_BUFFER_BYTES = 64 * 1024

    private val FTYP = fourCc('f', 't', 'y', 'p')
    private val MOOV = fourCc('m', 'o', 'o', 'v')
    private val MOOF = fourCc('m', 'o', 'o', 'f')
    private val TRAF = fourCc('t', 'r', 'a', 'f')
    private val TFHD = fourCc('t', 'f', 'h', 'd')
    private val UDTA = fourCc('u', 'd', 't', 'a')
    private val META = fourCc('m', 'e', 't', 'a')
    private val HDLR = fourCc('h', 'd', 'l', 'r')
    private val ILST = fourCc('i', 'l', 's', 't')
    private val DATA = fourCc('d', 'a', 't', 'a')

    private val TRAK = fourCc('t', 'r', 'a', 'k')
    private val EDTS = fourCc('e', 'd', 't', 's')
    private val MDIA = fourCc('m', 'd', 'i', 'a')
    private val MINF = fourCc('m', 'i', 'n', 'f')
    private val DINF = fourCc('d', 'i', 'n', 'f')
    private val STBL = fourCc('s', 't', 'b', 'l')
    private val MVEX = fourCc('m', 'v', 'e', 'x')
    private val STCO = fourCc('s', 't', 'c', 'o')
    private val CO64 = fourCc('c', 'o', '6', '4')

    private val CONTAINER_BOXES_IN_MOOV = setOf(
        TRAK, EDTS, MDIA, MINF, DINF, STBL, MVEX
    )

    private val TAG_TITLE = fourCc(0xA9, 'n'.code, 'a'.code, 'm'.code)   // ©nam
    private val TAG_ARTIST = fourCc(0xA9, 'A'.code, 'R'.code, 'T'.code)  // ©ART
    private val TAG_ALBUM = fourCc(0xA9, 'a'.code, 'l'.code, 'b'.code)   // ©alb
    private val TAG_DAY = fourCc(0xA9, 'd'.code, 'a'.code, 'y'.code)     // ©day
    private val TAG_TOOL = fourCc(0xA9, 't'.code, 'o'.code, 'o'.code)    // ©too
    private val TAG_TRKN = fourCc('t', 'r', 'k', 'n')                    // trkn
    private val TAG_COVR = fourCc('c', 'o', 'v', 'r')                    // covr

    private data class TopLevelBox(
        val type: Int,
        val offset: Long,
        val size: Long,
        val headerSize: Int
    )

    private data class SliceBox(
        val type: Int,
        val start: Int,
        val end: Int,
        val payloadStart: Int
    )

    /**
     * Quick check whether [file] starts with an ISO-BMFF `ftyp` box and has
     * valid top-level `ftyp` + `moov` structure.
     */
    fun isIsoBmff(file: File): Boolean {
        if (!file.isFile || file.length() < 16L) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                parseTopLevelBoxes(raf, file.length()) != null
            }
        }.getOrDefault(false)
    }

    /**
     * Reads `©nam`, `©ART`, `©too`, and `covr` from [file], or returns null
     * if [file] is not a valid ISO-BMFF container.
     */
    fun readTags(file: File): IsoBmffMetadata? {
        if (!file.isFile || file.length() < 16L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val boxes = parseTopLevelBoxes(raf, file.length()) ?: return null
                val moov = boxes.firstOrNull { it.type == MOOV } ?: return null
                if (moov.size > MAX_MOOV_BYTES) return null
                val moovBytes = readRange(raf, moov.offset, moov.size.toInt())
                val moovChildren = parseChildBoxes(moovBytes, moov.headerSize, moovBytes.size)
                    ?: return null
                val items = extractIlstItems(moovBytes, moovChildren)
                IsoBmffMetadata(
                    title = items[TAG_TITLE]?.let { parseUtf8Data(it) },
                    artist = items[TAG_ARTIST]?.let { parseUtf8Data(it) },
                    tool = items[TAG_TOOL]?.let { parseUtf8Data(it) },
                    coverArt = items[TAG_COVR]?.let { parseCoverData(it) },
                    album = items[TAG_ALBUM]?.let { parseUtf8Data(it) },
                    releaseYear = items[TAG_DAY]?.let { parseUtf8Data(it) },
                    trackNumber = items[TAG_TRKN]?.let { parseTrknData(it) }
                )
            }
        }.getOrNull()
    }

    /**
     * Applies non-blank fields in [update] to [file] atomically while
     * preserving existing un-updated `ilst` atoms and updating chunk offsets
     * when `moov` size changes.
     *
     * Returns true if the file was updated and verified; false if skipped
     * safely (for example non-MP4 input, empty update, or I/O/framing issue).
     * Never throws; on failure [file] remains untouched.
     */
    fun writeTags(file: File, update: IsoBmffTagUpdate): Boolean {
        if (!file.isFile || !update.hasAnyValue()) return false
        val fileLen = file.length()
        if (fileLen < 16L) return false

        val tempFile = File(file.parentFile, ".${file.name}.nova-tag.tmp")
        val backupFile = File(file.parentFile, ".${file.name}.nova-tag.bak")
        return try {
            val prepared = RandomAccessFile(file, "r").use { raf ->
                val boxes = parseTopLevelBoxes(raf, fileLen) ?: return false
                val moov = boxes.firstOrNull { it.type == MOOV } ?: return false
                if (moov.size > MAX_MOOV_BYTES) return false

                val moovBytes = readRange(raf, moov.offset, moov.size.toInt())
                val newMoovBytes = buildUpdatedMoov(moovBytes, moov.headerSize, update)
                    ?: return false

                val delta = newMoovBytes.size.toLong() - moov.size
                val shiftThreshold = moov.offset + moov.size

                if (delta != 0L) {
                    val patched = patchMoovChunkOffsets(newMoovBytes, shiftThreshold, delta)
                    if (!patched) return false
                }

                streamRewrittenFile(
                    source = raf,
                    destination = tempFile,
                    boxes = boxes,
                    oldMoov = moov,
                    newMoovBytes = newMoovBytes,
                    shiftThreshold = shiftThreshold,
                    delta = delta
                )
            }
            if (!prepared) {
                tempFile.delete()
                return false
            }

            // Structural self-check before replacing the real file.
            if (readTags(tempFile) == null) {
                tempFile.delete()
                return false
            }

            replaceAtomically(tempFile = tempFile, target = file, backup = backupFile)
        } catch (_: Throwable) {
            tempFile.delete()
            false
        } finally {
            backupFile.delete()
        }
    }

    // ---------------------------------------------------------------------
    // MOOV / UDTA / META / ILST construction
    // ---------------------------------------------------------------------

    private fun buildUpdatedMoov(
        moovBytes: ByteArray,
        moovHeaderSize: Int,
        update: IsoBmffTagUpdate
    ): ByteArray? {
        val moovChildren = parseChildBoxes(moovBytes, moovHeaderSize, moovBytes.size) ?: return null
        val nonUdta = moovChildren.filter { it.type != UDTA }
        val udtaBoxes = moovChildren.filter { it.type == UDTA }

        val preservedNonMetaUdtaChildren = mutableListOf<ByteArray>()
        val items = linkedMapOf<Int, ByteArray>()

        for (udta in udtaBoxes) {
            val children = parseChildBoxes(moovBytes, udta.payloadStart, udta.end)
            if (children == null) {
                continue
            }
            for (child in children) {
                if (child.type == META) {
                    extractIlstFromMeta(moovBytes, child, items)
                } else {
                    preservedNonMetaUdtaChildren += moovBytes.copyOfRange(child.start, child.end)
                }
            }
        }

        update.title?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
            items[TAG_TITLE] = buildTextItemBox(TAG_TITLE, title)
        }
        update.artist?.trim()?.takeIf { it.isNotEmpty() }?.let { artist ->
            items[TAG_ARTIST] = buildTextItemBox(TAG_ARTIST, artist)
        }
        update.album?.trim()?.takeIf { it.isNotEmpty() }?.let { album ->
            items[TAG_ALBUM] = buildTextItemBox(TAG_ALBUM, album)
        }
        update.releaseYear?.trim()?.takeIf { it.isNotEmpty() }?.let { year ->
            items[TAG_DAY] = buildTextItemBox(TAG_DAY, year)
        }
        update.trackNumber?.takeIf { it in 1..65_535 }?.let { track ->
            items[TAG_TRKN] = buildTrknItemBox(track)
        }
        update.tool?.trim()?.takeIf { it.isNotEmpty() }?.let { tool ->
            items[TAG_TOOL] = buildTextItemBox(TAG_TOOL, tool)
        }
        update.coverArt?.takeIf { it.bytes.isNotEmpty() }?.let { cover ->
            items[TAG_COVR] = buildCoverItemBox(cover)
        }
        if (items.isEmpty()) return null

        val ilstPayload = ByteArrayOutputStream(256).apply {
            items.values.forEach { write(it) }
        }.toByteArray()
        val ilstBox = wrapBox(ILST, ilstPayload)
        val hdlrBox = buildMdirHdlrBox()

        val metaPayload = ByteArrayOutputStream(4 + hdlrBox.size + ilstBox.size).apply {
            // ISO 14496-12 FullBox version (1 byte) + flags (3 bytes) = 0
            write(0); write(0); write(0); write(0)
            write(hdlrBox)
            write(ilstBox)
        }.toByteArray()
        val metaBox = wrapBox(META, metaPayload)

        val udtaPayload = ByteArrayOutputStream(metaBox.size + 64).apply {
            preservedNonMetaUdtaChildren.forEach { write(it) }
            write(metaBox)
        }.toByteArray()
        val udtaBox = wrapBox(UDTA, udtaPayload)

        val moovContent = ByteArrayOutputStream(moovBytes.size + udtaBox.size).apply {
            nonUdta.forEach { child ->
                write(moovBytes, child.start, child.end - child.start)
            }
            write(udtaBox)
        }.toByteArray()

        return wrapBox(MOOV, moovContent)
    }

    private fun extractIlstItems(
        moovBytes: ByteArray,
        moovChildren: List<SliceBox>
    ): Map<Int, ByteArray> {
        val items = linkedMapOf<Int, ByteArray>()
        moovChildren.filter { it.type == UDTA }.forEach { udta ->
            val children = parseChildBoxes(moovBytes, udta.payloadStart, udta.end) ?: return@forEach
            children.filter { it.type == META }.forEach { meta ->
                extractIlstFromMeta(moovBytes, meta, items)
            }
        }
        return items
    }

    private fun extractIlstFromMeta(
        moovBytes: ByteArray,
        metaBox: SliceBox,
        dest: MutableMap<Int, ByteArray>
    ) {
        val metaChildren = parseMetaChildren(moovBytes, metaBox) ?: return
        metaChildren.filter { it.type == ILST }.forEach { ilst ->
            val itemBoxes = parseChildBoxes(moovBytes, ilst.payloadStart, ilst.end) ?: return@forEach
            for (item in itemBoxes) {
                dest[item.type] = moovBytes.copyOfRange(item.start, item.end)
            }
        }
    }

    private fun parseMetaChildren(moovBytes: ByteArray, metaBox: SliceBox): List<SliceBox>? {
        val start = metaBox.payloadStart
        val end = metaBox.end
        if (end - start >= 12 && readInt32BE(moovBytes, start) == 0) {
            parseChildBoxes(moovBytes, start + 4, end)?.let { return it }
        }
        return parseChildBoxes(moovBytes, start, end)
    }

    private fun buildTextItemBox(itemType: Int, value: String): ByteArray {
        val textBytes = value.toByteArray(StandardCharsets.UTF_8)
        val dataBox = buildDataBox(dataType = 1, payload = textBytes)
        return wrapBox(itemType, dataBox)
    }

    private fun buildTrknItemBox(trackNumber: Int): ByteArray {
        val payload = ByteArray(8)
        payload[2] = ((trackNumber ushr 8) and 0xFF).toByte()
        payload[3] = (trackNumber and 0xFF).toByte()
        val dataBox = buildDataBox(dataType = 0, payload = payload)
        return wrapBox(TAG_TRKN, dataBox)
    }

    private fun buildCoverItemBox(cover: CoverArt): ByteArray {
        val dataBox = buildDataBox(dataType = cover.format.dataTypeCode, payload = cover.bytes)
        return wrapBox(TAG_COVR, dataBox)
    }

    private fun buildDataBox(dataType: Int, payload: ByteArray): ByteArray {
        val total = 16 + payload.size
        val out = ByteArray(total)
        writeInt32BE(out, 0, total)
        writeInt32BE(out, 4, DATA)
        // version = 0, 24-bit type indicator = dataType (already fits 3 bytes)
        writeInt32BE(out, 8, dataType and 0x00FFFFFF)
        // locale = 0
        writeInt32BE(out, 12, 0)
        System.arraycopy(payload, 0, out, 16, payload.size)
        return out
    }

    private fun buildMdirHdlrBox(): ByteArray {
        val out = ByteArray(33)
        writeInt32BE(out, 0, 33)
        writeInt32BE(out, 4, HDLR)
        // version + flags (0), pre_defined (0)
        writeInt32BE(out, 16, fourCc('m', 'd', 'i', 'r'))
        writeInt32BE(out, 20, fourCc('a', 'p', 'p', 'l'))
        // remaining reserved (8 bytes) + empty NUL component name (1 byte) stay 0
        return out
    }

    private fun wrapBox(type: Int, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val out = ByteArray(total)
        writeInt32BE(out, 0, total)
        writeInt32BE(out, 4, type)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    // ---------------------------------------------------------------------
    // Reading parsed ilst `data` boxes back cleanly
    // ---------------------------------------------------------------------

    private fun parseUtf8Data(itemBoxBytes: ByteArray): String? {
        val payload = extractFirstDataPayload(itemBoxBytes) ?: return null
        val (type, data) = payload
        // Accept UTF-8 (1) and generic/UTF-16 fallback cleanly if encountered
        val text = when (type) {
            1, 0 -> String(data, StandardCharsets.UTF_8)
            2 -> String(data, StandardCharsets.UTF_16BE)
            else -> String(data, StandardCharsets.UTF_8)
        }.trim()
        return text.takeIf { it.isNotEmpty() }
    }

    private fun parseCoverData(itemBoxBytes: ByteArray): CoverArt? {
        val payload = extractFirstDataPayload(itemBoxBytes) ?: return null
        val (type, data) = payload
        if (data.isEmpty()) return null
        val format = when (type) {
            14 -> CoverArt.Format.PNG
            13 -> CoverArt.Format.JPEG
            else -> if (looksLikePng(data)) CoverArt.Format.PNG else CoverArt.Format.JPEG
        }
        return CoverArt(bytes = data, format = format)
    }

    private fun parseTrknData(itemBoxBytes: ByteArray): Int? {
        val payload = extractFirstDataPayload(itemBoxBytes) ?: return null
        val data = payload.second
        if (data.size < 4) return null
        val track = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        return track.takeIf { it > 0 }
    }

    private fun extractFirstDataPayload(itemBoxBytes: ByteArray): Pair<Int, ByteArray>? {
        val children = parseChildBoxes(itemBoxBytes, 8, itemBoxBytes.size) ?: return null
        val dataBox = children.firstOrNull { it.type == DATA } ?: return null
        val bodyLen = dataBox.end - dataBox.payloadStart
        if (bodyLen < 8) return null
        val typeCode = readInt32BE(itemBoxBytes, dataBox.payloadStart) and 0x00FFFFFF
        val content = itemBoxBytes.copyOfRange(dataBox.payloadStart + 8, dataBox.end)
        return typeCode to content
    }

    // ---------------------------------------------------------------------
    // Chunk-offset (stco / co64 / tfhd) patching
    // ---------------------------------------------------------------------

    private fun patchMoovChunkOffsets(
        moovBytes: ByteArray,
        shiftThreshold: Long,
        delta: Long
    ): Boolean = patchContainerBoxes(
        bytes = moovBytes,
        start = 8,
        end = moovBytes.size,
        shiftThreshold = shiftThreshold,
        delta = delta
    )

    private fun patchContainerBoxes(
        bytes: ByteArray,
        start: Int,
        end: Int,
        shiftThreshold: Long,
        delta: Long
    ): Boolean {
        val children = parseChildBoxes(bytes, start, end) ?: return true
        for (child in children) {
            when (child.type) {
                STCO -> {
                    val p = child.payloadStart
                    if (child.end - p < 8) return false
                    val countLong = readUInt32BE(bytes, p + 4)
                    if (countLong > (child.end - p - 8) / 4L) return false
                    val count = countLong.toInt()
                    for (i in 0 until count) {
                        val pos = p + 8 + i * 4
                        val offset = readUInt32BE(bytes, pos)
                        if (offset >= shiftThreshold) {
                            val updated = offset + delta
                            if (updated < 0L || updated > 0xFFFFFFFFL) return false
                            writeInt32BE(bytes, pos, updated.toInt())
                        }
                    }
                }
                CO64 -> {
                    val p = child.payloadStart
                    if (child.end - p < 8) return false
                    val countLong = readUInt32BE(bytes, p + 4)
                    if (countLong > (child.end - p - 8) / 8L) return false
                    val count = countLong.toInt()
                    for (i in 0 until count) {
                        val pos = p + 8 + i * 8
                        val offset = readInt64BE(bytes, pos)
                        if (offset >= shiftThreshold) {
                            val updated = offset + delta
                            if (updated < 0L) return false
                            writeInt64BE(bytes, pos, updated)
                        }
                    }
                }
                in CONTAINER_BOXES_IN_MOOV -> {
                    if (!patchContainerBoxes(bytes, child.payloadStart, child.end, shiftThreshold, delta)) {
                        return false
                    }
                }
            }
        }
        return true
    }

    private fun patchMoofBaseOffsets(
        moofBytes: ByteArray,
        headerSize: Int,
        shiftThreshold: Long,
        delta: Long
    ): Boolean {
        val children = parseChildBoxes(moofBytes, headerSize, moofBytes.size) ?: return true
        for (child in children) {
            if (child.type == TRAF) {
                val trafChildren = parseChildBoxes(moofBytes, child.payloadStart, child.end) ?: continue
                for (tc in trafChildren) {
                    if (tc.type == TFHD) {
                        val p = tc.payloadStart
                        if (tc.end - p < 8) return false
                        val flags = readInt32BE(moofBytes, p) and 0x00FFFFFF
                        if ((flags and 0x000001) != 0) {
                            if (tc.end - p < 16) return false
                            val baseOffset = readInt64BE(moofBytes, p + 8)
                            if (baseOffset >= shiftThreshold) {
                                val updated = baseOffset + delta
                                if (updated < 0L) return false
                                writeInt64BE(moofBytes, p + 8, updated)
                            }
                        }
                    }
                }
            }
        }
        return true
    }

    // ---------------------------------------------------------------------
    // Top-level streaming scan & file rewrite
    // ---------------------------------------------------------------------

    private fun parseTopLevelBoxes(raf: RandomAccessFile, fileLength: Long): List<TopLevelBox>? {
        val result = mutableListOf<TopLevelBox>()
        var pos = 0L
        val headerBuf = ByteArray(16)
        while (pos < fileLength) {
            if (fileLength - pos < 8L) return null
            raf.seek(pos)
            raf.readFully(headerBuf, 0, 8)
            val rawSize = readUInt32BE(headerBuf, 0)
            val type = readInt32BE(headerBuf, 4)

            val headerSize: Int
            val boxSize: Long
            when {
                rawSize == 1L -> {
                    if (fileLength - pos < 16L) return null
                    raf.readFully(headerBuf, 8, 8)
                    val large = readInt64BE(headerBuf, 8)
                    if (large < 16L || large > fileLength - pos) return null
                    headerSize = 16
                    boxSize = large
                }
                rawSize == 0L -> {
                    headerSize = 8
                    boxSize = fileLength - pos
                }
                rawSize >= 8L -> {
                    if (rawSize > fileLength - pos) return null
                    headerSize = 8
                    boxSize = rawSize
                }
                else -> return null
            }

            result += TopLevelBox(
                type = type,
                offset = pos,
                size = boxSize,
                headerSize = headerSize
            )
            pos += boxSize
        }
        if (pos != fileLength || result.isEmpty()) return null
        if (result.first().type != FTYP) return null
        if (result.count { it.type == MOOV } != 1) return null
        return result
    }

    private fun streamRewrittenFile(
        source: RandomAccessFile,
        destination: File,
        boxes: List<TopLevelBox>,
        oldMoov: TopLevelBox,
        newMoovBytes: ByteArray,
        shiftThreshold: Long,
        delta: Long
    ): Boolean {
        destination.delete()
        val buf = ByteArray(COPY_BUFFER_BYTES)
        destination.outputStream().buffered(COPY_BUFFER_BYTES).use { out ->
            for (box in boxes) {
                when {
                    box.offset == oldMoov.offset -> out.write(newMoovBytes)
                    box.type == MOOF && delta != 0L && box.offset >= shiftThreshold && box.size <= MAX_MOOF_BYTES -> {
                        val moofBytes = readRange(source, box.offset, box.size.toInt())
                        if (!patchMoofBaseOffsets(moofBytes, box.headerSize, shiftThreshold, delta)) {
                            return false
                        }
                        out.write(moofBytes)
                    }
                    else -> copyRange(source, box.offset, box.size, out, buf)
                }
            }
            out.flush()
        }
        return true
    }

    private fun replaceAtomically(tempFile: File, target: File, backup: File): Boolean {
        backup.delete()
        if (target.exists() && !target.renameTo(backup)) {
            tempFile.delete()
            return false
        }
        if (!tempFile.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            tempFile.delete()
            return false
        }
        backup.delete()
        return true
    }

    private fun parseChildBoxes(bytes: ByteArray, start: Int, end: Int): List<SliceBox>? {
        if (start < 0 || end > bytes.size || start > end) return null
        val boxes = mutableListOf<SliceBox>()
        var pos = start
        while (pos < end) {
            if (end - pos < 8) return null
            val rawSize = readUInt32BE(bytes, pos)
            val type = readInt32BE(bytes, pos + 4)

            val headerSize: Int
            val boxSizeLong: Long
            when {
                rawSize == 1L -> {
                    if (end - pos < 16) return null
                    val large = readInt64BE(bytes, pos + 8)
                    if (large < 16L || large > (end - pos).toLong()) return null
                    headerSize = 16
                    boxSizeLong = large
                }
                rawSize == 0L -> {
                    headerSize = 8
                    boxSizeLong = (end - pos).toLong()
                }
                rawSize >= 8L -> {
                    if (rawSize > (end - pos).toLong()) return null
                    headerSize = 8
                    boxSizeLong = rawSize
                }
                else -> return null
            }
            val boxEnd = pos + boxSizeLong.toInt()
            boxes += SliceBox(
                type = type,
                start = pos,
                end = boxEnd,
                payloadStart = pos + headerSize
            )
            pos = boxEnd
        }
        return if (pos == end) boxes else null
    }

    // ---------------------------------------------------------------------
    // Binary helpers
    // ---------------------------------------------------------------------

    private fun readRange(raf: RandomAccessFile, offset: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        raf.seek(offset)
        raf.readFully(out)
        return out
    }

    private fun copyRange(
        source: RandomAccessFile,
        offset: Long,
        length: Long,
        out: java.io.OutputStream,
        buffer: ByteArray
    ) {
        source.seek(offset)
        var remaining = length
        while (remaining > 0L) {
            val want = minOf(remaining, buffer.size.toLong()).toInt()
            val read = source.read(buffer, 0, want)
            if (read <= 0) throw IOException("Unexpected EOF while streaming ISO-BMFF box")
            out.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun fourCc(a: Char, b: Char, c: Char, d: Char): Int =
        fourCc(a.code, b.code, c.code, d.code)

    private fun fourCc(a: Int, b: Int, c: Int, d: Int): Int =
        ((a and 0xFF) shl 24) or ((b and 0xFF) shl 16) or ((c and 0xFF) shl 8) or (d and 0xFF)

    private fun readInt32BE(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readUInt32BE(b: ByteArray, off: Int): Long =
        readInt32BE(b, off).toLong() and 0xFFFFFFFFL

    private fun readInt64BE(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFFL) shl 56) or
            ((b[off + 1].toLong() and 0xFFL) shl 48) or
            ((b[off + 2].toLong() and 0xFFL) shl 40) or
            ((b[off + 3].toLong() and 0xFFL) shl 32) or
            ((b[off + 4].toLong() and 0xFFL) shl 24) or
            ((b[off + 5].toLong() and 0xFFL) shl 16) or
            ((b[off + 6].toLong() and 0xFFL) shl 8) or
            (b[off + 7].toLong() and 0xFFL)

    private fun writeInt32BE(b: ByteArray, off: Int, value: Int) {
        b[off] = ((value ushr 24) and 0xFF).toByte()
        b[off + 1] = ((value ushr 16) and 0xFF).toByte()
        b[off + 2] = ((value ushr 8) and 0xFF).toByte()
        b[off + 3] = (value and 0xFF).toByte()
    }

    private fun writeInt64BE(b: ByteArray, off: Int, value: Long) {
        b[off] = ((value ushr 56) and 0xFFL).toByte()
        b[off + 1] = ((value ushr 48) and 0xFFL).toByte()
        b[off + 2] = ((value ushr 40) and 0xFFL).toByte()
        b[off + 3] = ((value ushr 32) and 0xFFL).toByte()
        b[off + 4] = ((value ushr 24) and 0xFFL).toByte()
        b[off + 5] = ((value ushr 16) and 0xFFL).toByte()
        b[off + 6] = ((value ushr 8) and 0xFFL).toByte()
        b[off + 7] = (value and 0xFFL).toByte()
    }

    private fun looksLikePng(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
}
