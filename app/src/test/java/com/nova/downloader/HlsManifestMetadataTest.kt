package com.nova.downloader

import com.nova.downloader.engine.hls.HlsManifestMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HlsManifestMetadataTest {

    @Test
    fun `reads an explicit session title`() {
        val manifest = """
            #EXTM3U
            #EXT-X-SESSION-DATA:DATA-ID="com.example.video.title",VALUE="Big Buck Bunny"
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            720.m3u8
        """.trimIndent()

        assertEquals("Big Buck Bunny", HlsManifestMetadata.title(manifest))
    }

    @Test
    fun `ignores unrelated session data`() {
        val manifest = """
            #EXTM3U
            #EXT-X-SESSION-DATA:DATA-ID="com.example.analytics.id",VALUE="not-a-title"
        """.trimIndent()

        assertNull(HlsManifestMetadata.title(manifest))
    }
}
