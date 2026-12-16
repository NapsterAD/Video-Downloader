package com.nova.downloader

import com.nova.downloader.core.common.DownloadFormats
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Container mapping is the file extension: an audio/mp4 stream must download
 * as `.m4a`, never a mislabelled `.mp3` (the sheet's old FORMAT chip bug).
 */
class DownloadFormatsTest {

    @Test
    fun `audio and video mimes map to their real containers`() {
        assertEquals("MP4", DownloadFormats.containerFor("video/mp4"))
        assertEquals("WEBM", DownloadFormats.containerFor("video/webm"))
        assertEquals("MKV", DownloadFormats.containerFor("video/x-matroska"))
        assertEquals("MOV", DownloadFormats.containerFor("video/quicktime"))
        assertEquals("MP3", DownloadFormats.containerFor("audio/mpeg"))
        assertEquals("M4A", DownloadFormats.containerFor("audio/mp4"))
        assertEquals("AAC", DownloadFormats.containerFor("audio/aac"))
        assertEquals("OGG", DownloadFormats.containerFor("audio/ogg"))
        assertEquals("OPUS", DownloadFormats.containerFor("audio/opus"))
        assertEquals("FLAC", DownloadFormats.containerFor("audio/flac"))
        assertEquals("WAV", DownloadFormats.containerFor("audio/x-wav"))
        assertEquals("OGV", DownloadFormats.containerFor("video/ogg"))
        assertEquals("AVI", DownloadFormats.containerFor("video/x-msvideo"))
        assertEquals("MPG", DownloadFormats.containerFor("video/mpeg"))
        assertEquals("3GP", DownloadFormats.containerFor("video/3gpp"))
        assertEquals("TS", DownloadFormats.containerFor("video/mp2t"))
    }

    @Test
    fun `mime parameters and case are tolerated`() {
        assertEquals("MP4", DownloadFormats.containerFor("Video/MP4; codecs=avc1"))
        assertEquals("M4A", DownloadFormats.containerFor(" audio/mp4 "))
    }

    @Test
    fun `unknown audio falls back to m4a rather than mp3`() {
        assertEquals("M4A", DownloadFormats.containerFor("audio/x-unknown"))
        assertEquals("MP4", DownloadFormats.containerFor("application/octet-stream"))
    }
}
