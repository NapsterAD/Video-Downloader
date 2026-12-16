package com.nova.downloader

import com.nova.downloader.engine.extraction.ExtractionContext
import com.nova.downloader.engine.extraction.GenericHtmlMediaExtractor
import com.nova.downloader.engine.extraction.site.SiteFetchResult
import com.nova.downloader.engine.extraction.site.SiteFetcher
import com.nova.downloader.engine.extraction.site.SiteSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenericHtmlMediaExtractorTest {

    private val extractor = GenericHtmlMediaExtractor()

    @Test
    fun `json ld VideoObject contentUrl is extracted`() {
        val html = """
            <html><head>
            <script type="application/ld+json">
            {"@type":"VideoObject","name":"Demo","contentUrl":"https://cdn.example.com/video.mp4","encodingFormat":"video/mp4"}
            </script>
            </head></html>
        """.trimIndent()
        val formats = extractor.extract(ExtractionContext("https://page.example/watch", html = html))
        assertEquals(1, formats.size)
        assertEquals("https://cdn.example.com/video.mp4", formats[0].url)
    }

    @Test
    fun `embedUrl is not treated as direct media`() {
        val html = """
            <script type="application/ld+json">
            {"@type":"VideoObject","embedUrl":"https://player.example.com/embed/1"}
            </script>
        """.trimIndent()
        val formats = extractor.extract(ExtractionContext("https://page.example/watch", html = html))
        assertTrue(formats.isEmpty())
    }

    @Test
    fun `data video src attribute is extracted`() {
        val html = """<div data-video-src="https://cdn.example.com/clip.mp4"></div>"""
        val formats = extractor.extract(ExtractionContext("https://page.example/watch", html = html))
        assertEquals("https://cdn.example.com/clip.mp4", formats.single().url)
    }

    @Test
    fun `relative data source resolves against page URL`() {
        val html = """<div data-video-src="../media/clip.mp4?token=a&amp;b=2"></div>"""
        val formats = extractor.extract(
            ExtractionContext("https://page.example/watch/episode/", html = html)
        )
        assertEquals("https://page.example/watch/media/clip.mp4?token=a&b=2", formats.single().url)
    }

    @Test
    fun `escaped JSON URL is normalized before classification`() {
        val html = """
            <script>setup({file:"https:\/\/cdn.example.com\/master.m3u8?sig=a\u0026part=2"});</script>
        """.trimIndent()
        val formats = extractor.extract(ExtractionContext("https://page.example/watch", html = html))
        assertEquals("https://cdn.example.com/master.m3u8?sig=a&part=2", formats.single().url)
    }

    @Test
    fun `jwplayer style config file url is extracted`() {
        val html = """
            <script>jwplayer('x').setup({file:"https://cdn.example.com/master.m3u8",image:"/poster.jpg"});</script>
        """.trimIndent()
        val formats = extractor.extract(ExtractionContext("https://page.example.com/watch", html = html))
        assertTrue(formats.any { it.url == "https://cdn.example.com/master.m3u8" })
    }

    @Test
    fun `async fallback fetches bounded html and resolves against final url`() = runTest {
        var requestedMax = 0
        val fetcher = object : SiteFetcher {
            override suspend fun get(
                url: String,
                session: SiteSession,
                maxBytes: Int
            ): SiteFetchResult {
                requestedMax = maxBytes
                return SiteFetchResult(
                    body = """<div data-video-src="media/clip.mp4"></div>""",
                    finalUrl = "https://final.example/player/",
                    statusCode = 200
                )
            }
        }
        val formats = GenericHtmlMediaExtractor(fetcher).extractAsync(
            ExtractionContext("https://short.example/watch")
        )

        assertEquals("https://final.example/player/media/clip.mp4", formats.single().url)
        assertEquals(2 * 1024 * 1024, requestedMax)
    }
}
