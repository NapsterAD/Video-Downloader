package com.nova.downloader

import com.nova.downloader.engine.dash.MpdParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MpdParserTest {

    @Test
    fun `single file representation resolves against mpd url`() {
        val mpd = """
            <?xml version="1.0"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="720" bandwidth="800000">
                    <BaseURL>720p/video.mp4</BaseURL>
                  </Representation>
                  <Representation id="1080" bandwidth="2400000">
                    <BaseURL>https://cdn.example.com/1080/video.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val url = MpdParser.singleFileUrl(mpd, "https://example.com/stream/manifest.mpd")
        assertEquals("https://cdn.example.com/1080/video.mp4", url)
    }

    @Test
    fun `segmented dash is refused`() {
        val mpd = """
            <MPD>
              <Period>
                <AdaptationSet>
                  <SegmentTemplate media="seg-${'$'}Number${'$'}.m4s" initialization="init.mp4"/>
                  <Representation id="1" bandwidth="1000">
                    <BaseURL>video.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        assertNull(MpdParser.singleFileUrl(mpd, "https://example.com/manifest.mpd"))
    }

    @Test
    fun `mpd without base url returns null`() {
        val mpd = "<MPD><Period><AdaptationSet><Representation id=\"1\" bandwidth=\"5\"/></AdaptationSet></Period></MPD>"
        assertNull(MpdParser.singleFileUrl(mpd, "https://example.com/manifest.mpd"))
    }

    @Test
    fun `segmented template mpd exposes init and numbered segments per representation`() {
        val mpd = """
            <MPD>
              <Period duration="PT12.0S">
                <AdaptationSet contentType="video">
                  <SegmentTemplate media="video/${'$'}RepresentationID$/seg_${'$'}Number$.m4s" initialization="video/${'$'}RepresentationID$/init.mp4" duration="4" timescale="1" startNumber="1"/>
                  <Representation id="v720" bandwidth="800000"/>
                  <Representation id="v1080" bandwidth="2400000"/>
                </AdaptationSet>
                <AdaptationSet contentType="audio">
                  <SegmentTemplate media="audio/${'$'}RepresentationID${'$'}_${'$'}Number${'$'}.m4s" initialization="audio/${'$'}RepresentationID${'$'}/init.mp4" duration="6"/>
                  <Representation id="a128" bandwidth="128000"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = MpdParser.parse(mpd, "https://cdn.example.com/dash/manifest.mpd")

        // Highest-bandwidth video representation wins.
        val video = parsed.bestVideo()
        assertEquals("video", video?.contentType)
        assertEquals("https://cdn.example.com/dash/video/v1080/init.mp4", video?.segments?.initUrl)
        assertEquals(
            listOf(
                "https://cdn.example.com/dash/video/v1080/seg_1.m4s",
                "https://cdn.example.com/dash/video/v1080/seg_2.m4s",
                "https://cdn.example.com/dash/video/v1080/seg_3.m4s"
            ),
            video?.segments?.urls
        )
        assertEquals(null, video?.url)
        // Audio derives its own count from the shared period duration.
        val audio = parsed.bestAudio()
        assertEquals("audio", audio?.contentType)
        assertEquals("https://cdn.example.com/dash/audio/a128/init.mp4", audio?.segments?.initUrl)
        assertEquals(
            listOf(
                "https://cdn.example.com/dash/audio/a128_1.m4s",
                "https://cdn.example.com/dash/audio/a128_2.m4s"
            ),
            audio?.segments?.urls
        )
    }

    @Test
    fun `segment list mpd exposes initialization and media urls`() {
        val mpd = """
            <MPD>
              <Period>
                <AdaptationSet contentType="video">
                  <Representation id="v1" bandwidth="900000">
                    <SegmentList>
                      <Initialization sourceURL="init/v1.mp4"/>
                      <SegmentURL media="seg/v1_1.m4s"/>
                      <SegmentURL media="seg/v1_2.m4s"/>
                      <SegmentURL media="seg/v1_3.m4s"/>
                    </SegmentList>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = MpdParser.parse(mpd, "https://example.com/manifest.mpd")

        val video = parsed.bestVideo()
        assertEquals("https://example.com/init/v1.mp4", video?.segments?.initUrl)
        assertEquals(
            listOf(
                "https://example.com/seg/v1_1.m4s",
                "https://example.com/seg/v1_2.m4s",
                "https://example.com/seg/v1_3.m4s"
            ),
            video?.segments?.urls
        )
        assertEquals(null, video?.url)
        assertEquals(null, parsed.bestAudio())
    }

    @Test
    fun `content type falls back to the adaptation set mime type`() {
        val mpd = """
            <MPD>
              <Period duration="PT1M30S">
                <AdaptationSet mimeType="audio/mp4">
                  <SegmentTemplate media="a_${'$'}Number$.m4s" duration="2" timescale="1"/>
                  <Representation id="a1" bandwidth="64000"/>
                </AdaptationSet>
                <AdaptationSet mimeType="video/mp4">
                  <SegmentTemplate media="v_${'$'}Number$.m4s" duration="30" timescale="1"/>
                  <Representation id="v1" bandwidth="500000"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = MpdParser.parse(mpd, "https://example.com/m.mpd")

        assertEquals("audio", parsed.bestAudio()?.contentType)
        assertEquals("video", parsed.bestVideo()?.contentType)
        // "PT1M30S" -> 90 s: 45 audio segments, 3 video segments.
        assertEquals(45, parsed.bestAudio()?.segments?.urls?.size)
        assertEquals(3, parsed.bestVideo()?.segments?.urls?.size)
        assertEquals("https://example.com/a_1.m4s", parsed.bestAudio()?.segments?.urls?.first())
    }

    @Test
    fun `segment template without a derivable count yields null segments`() {
        val mpd = """
            <MPD>
              <Period>
                <AdaptationSet contentType="video">
                  <SegmentTemplate media="v_${'$'}Number$.m4s" duration="4"/>
                  <Representation id="v1" bandwidth="500000"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val parsed = MpdParser.parse(mpd, "https://example.com/manifest.mpd")

        // The representation is modeled, but with nothing derivable to download.
        assertEquals(1, parsed.representations.size)
        assertEquals(null, parsed.representations[0].segments)
        assertEquals(null, parsed.representations[0].url)
        assertEquals(null, parsed.bestVideo())
    }
}
