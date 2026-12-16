package com.nova.downloader

import com.nova.downloader.engine.hls.HlsPlaylistParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistParserTest {

    private val media = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:4
        #EXT-X-MAP:URI="init.mp4"
        #EXTINF:4.0,
        seg0.ts
        #EXTINF:3.5,
        seg1.ts
        #EXT-X-ENDLIST
    """.trimIndent()

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1920x1080,AVERAGE-BANDWIDTH=2000000
        https://cdn.example.com/1080p/index.m3u8
    """.trimIndent()

    @Test
    fun `media playlist parses segments and init segment`() {
        val playlist = HlsPlaylistParser.parse(media, "https://example.com/hls/playlist.m3u8")
        assertFalse(playlist.isMaster)
        assertEquals(2, playlist.segments.size)
        assertEquals("https://example.com/hls/seg0.ts", playlist.segments[0].url)
        assertEquals("https://example.com/hls/seg1.ts", playlist.segments[1].url)
        assertEquals(3.5, playlist.segments[1].durationSeconds, 0.001)
        assertEquals("https://example.com/hls/init.mp4", playlist.initSegmentUrl)
        assertEquals(7.5, playlist.totalDurationSeconds, 0.001)
    }

    @Test
    fun `master playlist exposes variants and picks highest bandwidth`() {
        val playlist = HlsPlaylistParser.parse(master, "https://example.com/master.m3u8")
        assertTrue(playlist.isMaster)
        assertEquals(2, playlist.variants.size)
        assertEquals("https://example.com/720p/index.m3u8", playlist.variants[0].url)
        assertEquals(1280, playlist.variants[0].width)
        assertEquals(720, playlist.variants[0].height)
        assertEquals("avc1.4d401f,mp4a.40.2", playlist.variants[0].codecs)
        assertEquals("https://cdn.example.com/1080p/index.m3u8", HlsPlaylistParser.bestVariant(playlist)?.url)
        assertEquals(1920, playlist.variants[1].width)
        assertEquals(1080, playlist.variants[1].height)
        assertEquals(2000000L, playlist.averageBandwidth)
    }

    @Test
    fun `estimated bytes uses duration and bandwidth`() {
        val playlist = HlsPlaylistParser.parse(media, "https://example.com/hls/playlist.m3u8")
        // 7.5 s at 800 kbit/s -> 750,000 bytes
        assertEquals(750000L, playlist.estimatedBytes(800000))
    }

    @Test
    fun `empty bandwidth yields zero estimate`() {
        val playlist = HlsPlaylistParser.parse(media, "https://example.com/hls/playlist.m3u8")
        assertEquals(0L, playlist.estimatedBytes(0))
    }

    private val encrypted = """
        #EXTM3U
        #EXT-X-KEY:METHOD=AES-128,URI="enc/key.bin",IV=0X0000000000000000000000000000000A
        #EXTINF:4.0,
        seg0.ts
        #EXTINF:3.0,
        seg1.ts
        #EXT-X-KEY:METHOD=NONE
        #EXTINF:2.0,
        seg2.ts
        #EXT-X-MEDIA-SEQUENCE:7
        #EXT-X-KEY:METHOD=AES-128,URI="enc/key2.bin"
        #EXTINF:1.0,
        seg3.ts
        #EXT-X-ENDLIST
    """.trimIndent()

    @Test
    fun `ext-x-key method uri and iv attach to following segments`() {
        val playlist = HlsPlaylistParser.parse(encrypted, "https://example.com/hls/playlist.m3u8")
        val first = playlist.segments[0].key
        assertEquals("AES-128", first?.method)
        assertEquals("https://example.com/hls/enc/key.bin", first?.url)
        assertEquals("0X0000000000000000000000000000000A", first?.ivHex)
        // A key applies to every segment until the next EXT-X-KEY line.
        assertEquals(first, playlist.segments[1].key)
    }

    @Test
    fun `method none clears the key and a later key re-arms it`() {
        val playlist = HlsPlaylistParser.parse(encrypted, "https://example.com/hls/playlist.m3u8")
        assertEquals(null, playlist.segments[2].key)
        val last = playlist.segments[3].key
        assertEquals("https://example.com/hls/enc/key2.bin", last?.url)
        assertEquals(null, last?.ivHex)
    }

    @Test
    fun `media sequence number is exposed on the playlist`() {
        val playlist = HlsPlaylistParser.parse(encrypted, "https://example.com/hls/playlist.m3u8")
        assertEquals(7L, playlist.mediaSequence)
        // Plain playlists keep the RFC default of zero.
        assertEquals(0L, HlsPlaylistParser.parse(media, "https://example.com/hls/playlist.m3u8").mediaSequence)
    }

    @Test
    fun `EXT-X-BYTERANGE windows are parsed with explicit and implicit offsets`() {
        val playlistText = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:5.0,
            #EXT-X-BYTERANGE:4@0
            media.ts
            #EXTINF:5.0,
            #EXT-X-BYTERANGE:4
            media.ts
        """.trimIndent()
        val playlist = HlsPlaylistParser.parse(playlistText, "https://cdn.example.com/video/index.m3u8")
        assertEquals(2, playlist.segments.size)
        assertEquals(0L, playlist.segments[0].rangeStart)
        assertEquals(3L, playlist.segments[0].rangeEnd)
        // Implicit offset continues right after the previous slice: 4..7.
        assertEquals(4L, playlist.segments[1].rangeStart)
        assertEquals(7L, playlist.segments[1].rangeEnd)
    }

    @Test
    fun `segments without BYTERANGE carry no range`() {
        val playlistText = """
            #EXTM3U
            #EXTINF:5.0,
            plain.ts
        """.trimIndent()
        val playlist = HlsPlaylistParser.parse(playlistText, "https://cdn.example.com/index.m3u8")
        assertEquals(1, playlist.segments.size)
        assertNull(playlist.segments[0].rangeStart)
        assertNull(playlist.segments[0].rangeEnd)
    }

    @Test
    fun `split audio group resolves default external audio rendition url on variant`() {
        val masterWithAudio = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="Spanish",LANGUAGE="es",AUTOSELECT=YES,URI="audio/es.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="aac"
            video/720p.m3u8
        """.trimIndent()
        val playlist = HlsPlaylistParser.parse(masterWithAudio, "https://cdn.example.com/hls/master.m3u8")
        assertEquals(1, playlist.variants.size)
        assertEquals("https://cdn.example.com/hls/video/720p.m3u8", playlist.variants.single().url)
        assertEquals("aac", playlist.variants.single().audioGroupId)
        assertEquals("https://cdn.example.com/hls/audio/en.m3u8", playlist.variants.single().audioUrl)
    }
}
