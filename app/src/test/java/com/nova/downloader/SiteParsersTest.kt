package com.nova.downloader

import com.nova.downloader.core.common.BrowserRequestHeaders
import com.nova.downloader.engine.extraction.site.BeegParser
import com.nova.downloader.engine.extraction.site.DailymotionParser
import com.nova.downloader.engine.extraction.site.EpornerParser
import com.nova.downloader.engine.extraction.site.FacebookParser
import com.nova.downloader.engine.extraction.site.GenericTubeParser
import com.nova.downloader.engine.extraction.site.InstagramParser
import com.nova.downloader.engine.extraction.site.KvsParser
import com.nova.downloader.engine.extraction.site.MindgeekParser
import com.nova.downloader.engine.extraction.site.RedditParser
import com.nova.downloader.engine.extraction.site.SiteFetchResult
import com.nova.downloader.engine.extraction.site.SiteFetcher
import com.nova.downloader.engine.extraction.site.SiteParseResult
import com.nova.downloader.engine.extraction.site.SiteParser
import com.nova.downloader.engine.extraction.site.SiteParserRegistry
import com.nova.downloader.engine.extraction.site.SiteSession
import com.nova.downloader.engine.extraction.site.TikTokParser
import com.nova.downloader.engine.extraction.site.TwitterParser
import com.nova.downloader.engine.extraction.site.TxxxParser
import com.nova.downloader.engine.extraction.site.VimeoParser
import com.nova.downloader.engine.extraction.site.XvideosParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixture tests for the site-parser stack: every parser is fed the *public
 * page contract* it targets (a saved config/metadata/page payload) and must
 * produce honest formats — no network, no Robolectric, no JSON library.
 */
class SiteParsersTest {

    private val session = SiteSession(cookieHeader = null, userAgent = "test-ua")

    /** URL→payload fixture map; exact match first, then prefix match. */
    private class FakeFetcher(private val routes: Map<String, SiteFetchResult>) : SiteFetcher {
        override suspend fun get(url: String, session: SiteSession, maxBytes: Int): SiteFetchResult? =
            routes[url] ?: routes.entries.firstOrNull { url.startsWith(it.key) }?.value
    }

    private fun ok(body: String, url: String = "https://example.com/page"): SiteFetchResult =
        SiteFetchResult(body, url, 200)

    // --- Vimeo -----------------------------------------------------------

    @Test
    fun `vimeo config yields progressive renditions and the HLS master`() = runTest {
        // Error labels precede the video object in the real config — the
        // parser must not pick "Stream limit" as the title.
        val config = """
            {"errors":[{"title":"Stream limit"},{"title":"Unable to play video."}],
             "video":{"id":76979871,"title":"The New Vimeo Player","duration":60,
                      "thumbnail_url":"https://i.vimeocdn.com/thumb.jpg"},
             "request":{"files":{
               "progressive":[
                 {"height":360,"quality":"360p","url":"https://cdn.vimeo.com/a-360.mp4"},
                 {"height":720,"quality":"720p","url":"https://cdn.vimeo.com/a-720.mp4"}],
               "hls":{"cdns":{"akamai":{"url":"https://cdn.vimeo.com/hls/master.m3u8"}}}}}}
        """.trimIndent()
        val parser = VimeoParser(FakeFetcher(mapOf(
            "https://player.vimeo.com/video/76979871/config" to ok(config)
        )))

        val result = parser.parse("https://vimeo.com/76979871", session)

        assertTrue(result is SiteParseResult.Media)
        val media = result as SiteParseResult.Media
        assertEquals("The New Vimeo Player", media.title)
        assertEquals(60L, media.durationSec)
        assertEquals("https://i.vimeocdn.com/thumb.jpg", media.thumbUrl)
        assertEquals(3, media.formats.size)
        assertEquals(
            listOf("360p", "720p", "Adaptive"),
            media.formats.map { it.quality }
        )
        assertTrue(media.formats.any { it.mimeType == "application/x-mpegURL" })
    }

    @Test
    fun `vimeo private video (403) is auth-required, not a parser failure`() = runTest {
        val parser = VimeoParser(FakeFetcher(mapOf(
            "https://player.vimeo.com/video/123/config" to SiteFetchResult("denied", "x", 403)
        )))
        assertEquals(SiteParseResult.AuthRequired, parser.parse("https://vimeo.com/123", session))
    }

    // --- Dailymotion -----------------------------------------------------

    @Test
    fun `dailymotion metadata yields HLS auto plus fixed-height MP4s`() = runTest {
        val metadata = """
            {"title":"Clip One","duration":120,"poster_url":"https://s1.dmcdn.net/p.jpg",
             "qualities":{
               "auto":[{"type":"application/x-mpegURL","url":"https://cdn.dmcdn.net/auto.m3u8"}],
               "720":[{"type":"video/mp4","url":"https://cdn.dmcdn.net/720.mp4"}],
               "480":[{"type":"video/mp4","url":"https://cdn.dmcdn.net/480.mp4"}]}}
        """.trimIndent()
        val parser = DailymotionParser(FakeFetcher(mapOf(
            "https://www.dailymotion.com/player/metadata/video/x8abc" to ok(metadata)
        )))

        val result = parser.parse("https://www.dailymotion.com/video/x8abc", session)

        val media = result as SiteParseResult.Media
        assertEquals("Clip One", media.title)
        assertEquals(120L, media.durationSec)
        assertEquals("https://s1.dmcdn.net/p.jpg", media.thumbUrl)
        assertEquals(listOf("Adaptive", "720p", "480p"), media.formats.map { it.quality })
    }

    // --- Reddit ----------------------------------------------------------

    /**
     * Reddit's own share sheet emits `/r/{sub}/s/{token}`, which carries no
     * post id. The parser must still own the URL, follow the redirect, and
     * then parse the post it lands on — otherwise "share to NOVA" silently
     * fell back to the browser for every shared Reddit post.
     */
    @Test
    fun `a reddit share link resolves through its redirect`() = runTest {
        val listing = """
            [{"data":{"children":[{"data":{"title":"Shared clip","secure_media":{"reddit_video":{
              "dash_url":"https://v.redd.it/xyz/DASHPlaylist.mpd",
              "fallback_url":"https://v.redd.it/xyz/CMAF_720.mp4?source=fallback",
              "height":720,"duration":30}}}}]}]
        """.trimIndent()
        val parser = RedditParser(FakeFetcher(mapOf(
            "https://www.reddit.com/r/videos/s/AbCdEf" to SiteFetchResult(
                "<html>redirecting</html>",
                "https://www.reddit.com/r/videos/comments/xyz789/shared_clip/",
                200
            ),
            "https://www.reddit.com/comments/xyz789.json" to ok(listing)
        )))

        assertTrue(parser.matches("https://www.reddit.com/r/videos/s/AbCdEf"))

        val result = parser.parse("https://www.reddit.com/r/videos/s/AbCdEf", session)

        val media = result as SiteParseResult.Media
        assertEquals("Shared clip", media.title)
        assertEquals("reddit-xyz789", media.formats.first().groupKey)
    }

    @Test
    fun `a reddit share link that does not resolve is unsupported`() = runTest {
        val parser = RedditParser(FakeFetcher(mapOf(
            "https://www.reddit.com/s/NoRedirect" to SiteFetchResult(
                "<html>not found</html>", "https://www.reddit.com/s/NoRedirect", 404
            )
        )))

        assertTrue(parser.matches("https://www.reddit.com/s/NoRedirect"))
        assertEquals(SiteParseResult.Unsupported, parser.parse("https://www.reddit.com/s/NoRedirect", session))
    }

    /**
     * Dailymotion URLs reach NOVA as iframe/player links too, not only the
     * canonical page. Both forms carry the same video id and metadata.
     */
    @Test
    fun `dailymotion embed and player urls resolve to the same metadata`() = runTest {
        val metadata = """
            {"title":"Embedded Clip","duration":60,
             "qualities":{"720":[{"type":"video/mp4","url":"https://cdn.dmcdn.net/e720.mp4"}]}}
        """.trimIndent()
        val fetcher = FakeFetcher(mapOf(
            "https://www.dailymotion.com/player/metadata/video/x8embed" to ok(metadata)
        ))
        val parser = DailymotionParser(fetcher)

        val embed = "https://www.dailymotion.com/embed/video/x8embed"
        val player = "https://geo.dailymotion.com/player/x8embed?video=x8embed"
        assertTrue(parser.matches(embed))
        assertTrue(parser.matches(player))

        assertEquals(
            "Embedded Clip",
            (parser.parse(embed, session) as SiteParseResult.Media).title
        )
        assertEquals(
            "Embedded Clip",
            (parser.parse(player, session) as SiteParseResult.Media).title
        )
    }

    @Test
    fun `dailymotion still ignores non-video pages`() {
        val parser = DailymotionParser(FakeFetcher(emptyMap()))
        assertTrue(!parser.matches("https://www.dailymotion.com/channel/music"))
        assertTrue(!parser.matches("https://example.com/video/x8abc"))
    }

    @Test
    fun `reddit listing yields the merged DASH manifest before the video-only fallback`() = runTest {
        val listing = """
            [{"data":{"children":[{"data":{"title":"My clip","secure_media":{"reddit_video":{
              "dash_url":"https://v.redd.it/abc/DASHPlaylist.mpd",
              "hls_url":"https://v.redd.it/abc/HLSPlaylist.m3u8",
              "fallback_url":"https://v.redd.it/abc/CMAF_720.mp4?source=fallback",
              "height":720,"duration":42}}}}]}]
        """.trimIndent()
        val parser = RedditParser(FakeFetcher(mapOf(
            "https://www.reddit.com/comments/abc123.json" to ok(listing)
        )))

        val result = parser.parse(
            "https://www.reddit.com/r/videos/comments/abc123/my_clip/", session
        )

        val media = result as SiteParseResult.Media
        assertEquals("My clip", media.title)
        assertEquals(42L, media.durationSec)
        assertEquals("application/dash+xml", media.formats[0].mimeType)
        assertEquals("reddit-abc123", media.formats[0].groupKey)
        assertTrue(media.formats.any { it.mimeType == "application/x-mpegURL" })
        assertTrue(media.formats.any { it.label.contains("video only") })
    }

    // --- X / Twitter -----------------------------------------------------

    @Test
    fun `twitter variants parse into bitrate-labelled MP4s and an HLS master`() = runTest {
        val page = """
            <html><head><title>A user on X: "look" / X</title></head><body>
            <script>{"variants":[
              {"bitrate":832000,"content_type":"video/mp4","url":"https:\/\/video.twimg.com\/a-832.mp4"},
              {"bitrate":256000,"content_type":"video/mp4","url":"https:\/\/video.twimg.com\/a-256.mp4"},
              {"content_type":"application/x-mpegURL","url":"https:\/\/video.twimg.com\/a.m3u8"}]}</script>
            </body></html>
        """.trimIndent()
        val parser = TwitterParser(FakeFetcher(mapOf(
            "https://x.com/user/status/123" to ok(page, "https://x.com/user/status/123")
        )))

        val result = parser.parse("https://x.com/user/status/123", session)

        val media = result as SiteParseResult.Media
        assertEquals(3, media.formats.size)
        // JSON-escaped URLs are unescaped for the engine.
        assertTrue(media.formats.any { it.url == "https://video.twimg.com/a-832.mp4" })
        assertTrue(media.formats.any { it.label == "MP4 · 832K" })
        assertTrue(media.formats.any { it.mimeType == "application/x-mpegURL" })
    }

    @Test
    fun `twitter login wall is auth-required`() = runTest {
        val page = "<html><body>Please log in to continue</body></html>"
        val parser = TwitterParser(FakeFetcher(mapOf(
            "https://x.com/user/status/9" to SiteFetchResult(page, "https://x.com/i/flow/login", 200)
        )))
        assertEquals(SiteParseResult.AuthRequired, parser.parse("https://x.com/user/status/9", session))
    }

    // --- Facebook --------------------------------------------------------

    @Test
    fun `facebook page yields HD and SD native URLs`() = runTest {
        val page = """
            <html><head><title>Reel | Facebook</title>
            <meta property="og:image" content="https://scontent.xx.fbcdn.net/thumb.jpg"></head>
            <body><script>{"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/v\/hd.mp4",
            "browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/v\/sd.mp4"}</script></body></html>
        """.trimIndent()
        val parser = FacebookParser(FakeFetcher(mapOf(
            "https://www.facebook.com/reel/123" to ok(page, "https://www.facebook.com/reel/123")
        )))

        val result = parser.parse("https://www.facebook.com/reel/123", session)

        val media = result as SiteParseResult.Media
        assertEquals(2, media.formats.size)
        assertEquals("https://video.xx.fbcdn.net/v/hd.mp4", media.formats[0].url)
        assertEquals(listOf("HD", "SD"), media.formats.map { it.quality })
    }

    @Test
    fun `facebook login wall is auth-required`() = runTest {
        val page = "<html><body>{\"login_required\":true}</body></html>"
        val parser = FacebookParser(FakeFetcher(mapOf(
            "https://www.facebook.com/watch/?v=1" to ok(page, "https://www.facebook.com/login/?next=1")
        )))
        assertEquals(
            SiteParseResult.AuthRequired,
            parser.parse("https://www.facebook.com/watch/?v=1", session)
        )
    }

    // --- Instagram -------------------------------------------------------

    @Test
    fun `instagram video_versions parse with their real heights`() = runTest {
        val page = """
            <html><head><title>Reel by user on Instagram</title></head><body>
            <script>{"video_versions":[
              {"width":720,"height":1280,"url":"https:\/\/scontent.cdninstagram.com\/v\/720.mp4"},
              {"width":480,"height":854,"url":"https:\/\/scontent.cdninstagram.com\/v\/480.mp4"}],
              "video_duration":12.5}</script></body></html>
        """.trimIndent()
        val parser = InstagramParser(FakeFetcher(mapOf(
            "https://www.instagram.com/reel/ABC123/" to ok(page)
        )))

        val result = parser.parse("https://www.instagram.com/reel/ABC123/", session)

        val media = result as SiteParseResult.Media
        assertEquals(2, media.formats.size)
        assertEquals(listOf("1280p", "854p"), media.formats.map { it.quality })
        assertEquals(12L, media.durationSec)
    }

    /**
     * Instagram's share sheet emits `/share/reel/{code}/`. The link redirects
     * to the canonical post, so the same parse applies — but only if the
     * matcher accepts the share shape at all.
     */
    @Test
    fun `instagram share links are owned and parsed`() = runTest {
        val page = """
            <html><head><title>Reel by someone on Instagram</title></head><body>
            <script>{"video_versions":[
              {"width":1080,"height":1920,"url":"https:\/\/scontent.cdninstagram.com\/v\/1080.mp4"}]}</script>
            </body></html>
        """.trimIndent()
        val parser = InstagramParser(FakeFetcher(mapOf(
            "https://www.instagram.com/share/reel/SHARE1/" to ok(page)
        )))

        val shared = "https://www.instagram.com/share/reel/SHARE1/"
        assertTrue(parser.matches(shared))

        val media = parser.parse(shared, session) as SiteParseResult.Media
        assertEquals(listOf("1920p"), media.formats.map { it.quality })
    }

    @Test
    fun `instagram still ignores profile and explore pages`() {
        val parser = InstagramParser(FakeFetcher(emptyMap()))
        assertTrue(!parser.matches("https://www.instagram.com/someuser/"))
        assertTrue(!parser.matches("https://www.instagram.com/explore/tags/cats/"))
    }

    // --- TikTok ----------------------------------------------------------

    @Test
    fun `tiktok play address plus oembed title`() = runTest {
        val page = """
            <html><head><title>TikTok</title></head><body>
            <script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">
            {"playAddr":"https:\/\/v16-webapp.tiktok.com\/video\/tos\/abc"}
            </script></body></html>
        """.trimIndent()
        val oembed = """{"title":"TikTok title","thumbnail_url":"https://p16.tiktokcdn.com/t.jpg"}"""
        val parser = TikTokParser(FakeFetcher(mapOf(
            "https://www.tiktok.com/@user/video/123" to ok(page, "https://www.tiktok.com/@user/video/123"),
            "https://www.tiktok.com/oembed" to ok(oembed)
        )))

        val result = parser.parse("https://www.tiktok.com/@user/video/123", session)

        val media = result as SiteParseResult.Media
        assertEquals("TikTok title", media.title)
        assertEquals("https://v16-webapp.tiktok.com/video/tos/abc", media.formats[0].url)
        assertEquals("https://p16.tiktokcdn.com/t.jpg", media.thumbUrl)
    }

    @Test
    fun `tiktok page without a play address is unsupported (sniffer takes over)`() = runTest {
        val page = "<html><head><title>TikTok</title></head><body>app shell</body></html>"
        val parser = TikTokParser(FakeFetcher(mapOf(
            "https://www.tiktok.com/@user/video/9" to ok(page)
        )))
        assertEquals(SiteParseResult.Unsupported, parser.parse("https://www.tiktok.com/@user/video/9", session))
    }

    @Test
    fun `tiktok UrlList array and desc fallback extract clean formats and title`() = runTest {
        val page = """
            <html><head><title>TikTok</title></head><body>
            <script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">
            {"desc":"Street food tour","PlayAddr":{"UrlList":["https:\/\/v16.tiktokcdn.com\/hd.mp4"]}}
            </script></body></html>
        """.trimIndent()
        val parser = TikTokParser(FakeFetcher(mapOf(
            "https://www.tiktok.com/@user/video/555" to ok(page, "https://www.tiktok.com/@user/video/555")
        )))
        val media = parser.parse("https://www.tiktok.com/@user/video/555", session) as SiteParseResult.Media
        assertEquals("Street food tour", media.title)
        assertEquals(listOf("https://v16.tiktokcdn.com/hd.mp4"), media.formats.map { it.url })
    }

    // --- xvideos ---------------------------------------------------------

    @Test
    fun `xvideos flashvars yield high low and HLS urls`() = runTest {
        val page = """
            <html><head><title>Some Title - XVIDEOS.COM</title></head><body><script>
            html5player.setVideoUrlHigh('https://cdn77.xvideos.com/videos/1/high.mp4');
            html5player.setVideoUrlLow('https://cdn77.xvideos.com/videos/1/low.mp4');
            html5player.setVideoHLS('https://cdn77.xvideos.com/videos/1/hls.m3u8');
            html5player.setVideoTitle('Some Title');
            </script></body></html>
        """.trimIndent()
        val parser = XvideosParser(FakeFetcher(mapOf(
            "https://www.xvideos.com/video12345/slug" to ok(page)
        )))

        val result = parser.parse("https://www.xvideos.com/video12345/slug", session)

        val media = result as SiteParseResult.Media
        assertEquals("Some Title", media.title)
        assertEquals(listOf("High", "Low", "Adaptive"), media.formats.map { it.quality })
    }

    // --- Eporner ---------------------------------------------------------

    @Test
    fun `eporner uses the player XHR sources instead of dload html links`() = runTest {
        val page = """
            <html><head><title>Fixture video - EPORNER</title>
            <meta property="og:image" content="https://static.example/t.jpg"></head><body>
            <video data-vid="ABC123/ABC123.mp4" poster="https://static.example/t.jpg"></video>
            <script>var hash = '00000001000000020000000300000004';
            {"duration":"PT0H20M0S"}</script>
            <a href="/dload/ABC123/720/111-720p.mp4">720</a>
            </body></html>
        """.trimIndent()
        val xhr = """
            {"available":true,"sources":{"mp4":{
              "1080p HD":{"labelShort":"1080p","src":"https://cdn.example/178683-1080p.mp4","type":"video/mp4"},
              "720p HD":{"labelShort":"720p","src":"https://cdn.example/178683-720p.mp4","type":"video/mp4"},
              "480p":{"labelShort":"480p","src":"https://cdn.example/178683-480p.mp4","type":"video/mp4"},
              "1080p AV1":{"labelShort":"1080p","src":"https://cdn.example/178683-1080p-av1.mp4"}
            }}}
        """.trimIndent()
        val pageUrl = "https://www.eporner.com/video-ABC123/fixture/"
        // 00000001|00000002|00000003|00000004 in base36 = 1|2|3|4.
        val xhrUrl = "https://www.eporner.com/xhr/video/ABC123" +
            "?hash=1234&device=generic&domain=www.eporner.com&fallback=false"
        val parser = EpornerParser(FakeFetcher(mapOf(
            pageUrl to ok(page),
            xhrUrl to ok(xhr, xhrUrl)
        )))

        val result = parser.parse(pageUrl, session)

        val media = result as SiteParseResult.Media
        assertEquals("Fixture video", media.title)
        assertEquals(1200L, media.durationSec) // PT0H20M0S
        assertEquals(
            listOf("1080p", "720p", "480p"),
            media.formats.map { it.quality }
        )
        assertTrue(media.formats.none { it.url.contains("-av1") })
        assertTrue(media.formats.all { it.url.startsWith("https://cdn.example/") })
        assertTrue(media.formats.none { it.url.contains("/dload/") })
    }

    // --- MindGeek family (Pornhub / RedTube / YouPorn) -------------------

    @Test
    fun `mindgeek mediaDefinitions yields HLS and MP4 renditions`() = runTest {
        val page = """
            <html><head><title>Fixture | Pornhub.com</title>
            <meta property="og:video" content="https://ev.example/240P_1000K_1.mp4?validfrom=1"></head><body>
            <script>var flashvars = {"videoDuration":1081,"mediaDefinitions":[
              {"height":1080,"format":"hls","videoUrl":"https:\/\/hls.example\/1080\/master.m3u8?h=x","quality":"1080"},
              {"height":720,"format":"mp4","videoUrl":"https:\/\/www.pornhub.org\/video\/get_media?s=abc","quality":"720"}
            ]};</script></body></html>
        """.trimIndent()
        val parser = MindgeekParser(FakeFetcher(mapOf(
            "https://www.pornhub.org/view_video.php?viewkey=x" to ok(page)
        )))

        val result = parser.parse("https://www.pornhub.org/view_video.php?viewkey=x", session)

        val media = result as SiteParseResult.Media
        // 2 mediaDefinitions + the og:video direct fallback.
        assertEquals(3, media.formats.size)
        assertEquals("application/x-mpegURL", media.formats[0].mimeType)
        assertEquals("1080p", media.formats[0].quality)
        assertEquals("https://hls.example/1080/master.m3u8?h=x", media.formats[0].url)
        assertEquals("video/mp4", media.formats[1].mimeType)
        assertEquals("720p", media.formats[1].quality)
        // Page metadata travels with the sheet (duration badge).
        assertEquals(1081L, media.durationSec)
        val direct = media.formats.last()
        assertEquals("https://ev.example/240P_1000K_1.mp4?validfrom=1", direct.url)
        assertEquals("240p", direct.quality)
        assertTrue(direct.label.contains("direct"))
    }

    @Test
    fun `mindgeek also owns redtube and youporn hosts`() {
        val parser = MindgeekParser(FakeFetcher(emptyMap()))
        assertTrue(parser.matches("https://www.redtube.com/191397851"))
        assertTrue(parser.matches("https://www.youporn.com/watch/123/x/"))
        assertTrue(parser.matches("https://www.thumbzilla.com/video/x/y"))
        assertTrue(!parser.matches("https://example.com/video"))
    }

    // --- KVS family (xmishti + allowlisted tubes) ------------------------

    @Test
    fun `kvs parses video_url and video_alt with their text labels`() = runTest {
        val page = """
            <html><head><title>Fixture page</title>
            <meta property="og:image" content="https://media.example/t.jpg"></head><body>
            <script>var flashvars = {
              video_url: 'https://media.example/get_file/1/a/0/191/191.mp4/?v-acctoken=abc',
              video_alt: 'https://media.example/get_file/1/b/0/191/191_720.mp4/?v-acctoken=abc',
              video_url_text: '480p',
              video_alt_text: '720p',
              video_title: 'Fixture video',
            };</script>
            <script type="application/ld+json">{"duration":"PT0H3M57S"}</script>
            </body></html>
        """.trimIndent()
        val parser = KvsParser(FakeFetcher(mapOf(
            "https://www.xmishti.com/video/fixture/" to ok(page)
        )))

        val result = parser.parse("https://www.xmishti.com/video/fixture/", session)

        val media = result as SiteParseResult.Media
        assertEquals("Fixture video", media.title)
        assertEquals(237L, media.durationSec) // PT0H3M57S
        assertEquals(listOf("480p", "720p"), media.formats.map { it.quality })
        assertTrue(media.formats.all { it.mimeType == "video/mp4" })
    }

    // --- Generic tube fallback ------------------------------------------

    @Test
    fun `generic tube harvests og video, source tags and JSON urls while filtering junk`() = runTest {
        val page = """
            <html><head><title>Fixture clip</title>
            <meta property="og:video" content="https://cdn.example/v/full.mp4">
            <meta property="og:video:duration" content="42"></head><body>
            <video><source src="https://cdn.example/v/alt.mp4"></video>
            <script>{"url":"https:\/\/cdn.example\/v\/hls\/master.m3u8",
                     "thumb":"https:\/\/cdn.example\/v\/thumb-preview.mp4"}</script>
            </body></html>
        """.trimIndent()
        val parser = GenericTubeParser(FakeFetcher(mapOf(
            "https://xhamster.com/videos/fixture-123" to ok(page)
        )))

        val result = parser.parse("https://xhamster.com/videos/fixture-123", session)

        val media = result as SiteParseResult.Media
        val urls = media.formats.map { it.url }
        assertTrue("https://cdn.example/v/full.mp4" in urls)
        assertTrue("https://cdn.example/v/alt.mp4" in urls)
        assertTrue("https://cdn.example/v/hls/master.m3u8" in urls)
        // Thumbnail/preview MP4s never become download candidates.
        assertTrue(urls.none { it.contains("thumb") || it.contains("preview") })
        // Page duration rides along for the hero badge.
        assertEquals(42L, media.durationSec)
    }

    // --- Xvideos: stale-slug recovery ------------------------------------

    @Test
    fun `xvideos recovers from the outdated-url page via the canonical hint`() = runTest {
        val outdated = """
            <h2>Sorry, this URL is outdated.
            <!-- Url : /video.abc123/fixture-slug -->
            </h2>
        """.trimIndent()
        val canonical = """
            <html><head><title>Fixture - XVIDEOS.COM</title></head><body><script>
            html5player.setVideoUrlHigh('https://mp4.example/high.mp4');
            html5player.setVideoUrlLow('https://mp4.example/low.mp4');
            html5player.setVideoTitle('Fixture video');
            </script></body></html>
        """.trimIndent()
        val parser = XvideosParser(FakeFetcher(mapOf(
            "https://www.xvideos.com/video.olkdumvd1b0/old_slug" to ok(outdated),
            "https://www.xvideos.com/video.abc123/fixture-slug" to ok(canonical)
        )))

        val result = parser.parse("https://www.xvideos.com/video.olkdumvd1b0/old_slug", session)

        val media = result as SiteParseResult.Media
        assertEquals("Fixture video", media.title)
        assertEquals(listOf("High", "Low"), media.formats.map { it.quality })
    }

    // --- beeg: page -> embed -> resolver files ---------------------------

    @Test
    fun `beeg resolves the embed u parameter through the resolver into every rendition`() = runTest {
        val pageUrl = "https://beeg.porn/play/123/fixture-clip"
        val page = """
            <html><head><title>Fixture Clip - Beeg.Porn</title>
            <meta property="og:image" content="https://thumb.example/clip.jpg"></head><body>
            <script>
            var video_data = {"title":"Fixture Clip","duration":95};
            var video_embed = 'https:\/\/vp.privatez.link\/player\/?u=https%3A%2F%2Fbeeg.porn%2Fvideo%2F123%2Ffixture-clip&x=1';
            </script></body></html>
        """.trimIndent()
        val apiUrl = "https://get.privatez.link/mp4/fetch/" +
            "?u=https%3A%2F%2Fbeeg.porn%2Fvideo%2F123%2Ffixture-clip"
        val api = """
            {"files":[
              {"label":"1080p","src":"https:\/\/cdn.example\/clip-1080.mp4","type":"video\/mp4"},
              {"label":"720p","src":"https:\/\/cdn.example\/clip-720.mp4","type":"video\/mp4"},
              {"label":"1080p","src":"https:\/\/cdn.example\/clip-1080.m3u8","type":"application\/x-mpegURL"}
            ]}
        """.trimIndent()
        val parser = BeegParser(FakeFetcher(mapOf(
            pageUrl to ok(page, pageUrl),
            apiUrl to ok(api, apiUrl)
        )))

        val result = parser.parse(pageUrl, session)

        val media = result as SiteParseResult.Media
        assertEquals("Fixture Clip", media.title)
        assertEquals(95L, media.durationSec)
        assertEquals("https://thumb.example/clip.jpg", media.thumbUrl)
        assertEquals(listOf("1080p", "1080p", "720p"), media.formats.map { it.quality })
        assertEquals(
            "https://cdn.example/clip-1080.m3u8",
            media.formats.first { it.mimeType == "application/x-mpegURL" }.url
        )
        assertTrue(media.formats.all { it.url.startsWith("https://cdn.example/") })
        // Progressive files register the player-origin referer; HLS does not.
        assertEquals(
            "https://cdn.example/",
            BrowserRequestHeaders.headersFor("https://cdn.example/clip-1080.mp4")["Referer"]
        )
        assertNull(
            BrowserRequestHeaders.headersFor("https://cdn.example/clip-1080.m3u8")["Referer"]
        )
    }

    @Test
    fun `beeg follows the first play link on a listing page`() = runTest {
        val listingUrl = "https://beeg.com/"
        val playUrl = "https://beeg.com/play/456/listed-clip"
        val listing = """
            <html><body><a href="/play/456/listed-clip">Fixture</a>
            <a href="/play/789/other">Other</a></body></html>
        """.trimIndent()
        val play = """
            <html><head><title>Listed Clip</title></head><body><script>
            var video_data = {"title":"Listed Clip"};
            var video_embed = "https://vp.privatez.link/player/?u=https://beeg.com/video/456/listed-clip";
            </script></body></html>
        """.trimIndent()
        val apiUrl = "https://get.privatez.link/mp4/fetch/" +
            "?u=https%3A%2F%2Fbeeg.com%2Fvideo%2F456%2Flisted-clip"
        val api = """
            {"files":[{"label":"720p","src":"https://cdn.example/listed-720.mp4","type":"video/mp4"}]}
        """.trimIndent()
        val parser = BeegParser(FakeFetcher(mapOf(
            listingUrl to ok(listing, listingUrl),
            playUrl to ok(play, playUrl),
            apiUrl to ok(api, apiUrl)
        )))

        val result = parser.parse(listingUrl, session)

        val media = result as SiteParseResult.Media
        assertEquals("Listed Clip", media.title)
        assertEquals(listOf("720p"), media.formats.map { it.quality })
    }

    @Test
    fun `beeg treats a 403 as auth-required and an empty payload as unsupported`() = runTest {
        val parser = BeegParser(FakeFetcher(mapOf(
            "https://beeg.porn/play/1/blocked" to SiteFetchResult("", "https://beeg.porn/play/1/blocked", 403),
            "https://beeg.porn/play/2/no-embed" to ok("<html><title>No embed</title></html>")
        )))

        assertTrue(parser.parse("https://beeg.porn/play/1/blocked", session) is SiteParseResult.AuthRequired)
        assertEquals(
            SiteParseResult.Unsupported,
            parser.parse("https://beeg.porn/play/2/no-embed", session)
        )
    }

    @Test
    fun `beeg owns beeg com and beeg porn but not lookalike hosts`() {
        val parser = BeegParser(FakeFetcher(emptyMap()))
        assertTrue(parser.matches("https://www.beeg.com/play/1/x"))
        assertTrue(parser.matches("https://beeg.porn/play/1/x"))
        assertFalse(parser.matches("https://notbeeg.com/play/1/x"))
        assertFalse(parser.matches("https://beeg.com.evil.example/play/1/x"))
    }

    // --- txxx: page URL directly into the shared privatez feed -----------

    @Test
    fun `txxx resolves the page url through the shared privatez feed`() = runTest {
        val pageUrl = "https://txxx.com/videos/4517995/fixture-clip-title/"
        val apiUrl = "https://get.privatez.link/mp4/fetch/?u=" +
            "https%3A%2F%2Ftxxx.com%2Fvideos%2F4517995%2Ffixture-clip-title%2F"
        val api = """
            {"files":[
              {"label":"1080p","src":"https:\/\/cdn.example\/txxx-1080.mp4","type":"video\/mp4"},
              {"label":"720p","src":"https:\/\/cdn.example\/txxx-720.mp4","type":"video\/mp4"},
              {"label":"1080p","src":"https:\/\/cdn.example\/txxx-1080.m3u8","type":"application\/x-mpegURL"},
              {"label":"1080p","src":"https:\/\/cdn.example\/txxx-1080.mp4","type":"video\/mp4"}
            ]}
        """.trimIndent()
        val parser = TxxxParser(FakeFetcher(mapOf(apiUrl to ok(api, apiUrl))))

        val result = parser.parse(pageUrl, session)

        val media = result as SiteParseResult.Media
        assertEquals("Fixture Clip Title", media.title)
        assertEquals(3, media.formats.size) // duplicate MP4 collapsed
        assertEquals(listOf("1080p", "1080p", "720p"), media.formats.map { it.quality })
        assertTrue(media.formats.any { it.mimeType == "application/x-mpegURL" })
        assertEquals(
            "https://cdn.example/",
            BrowserRequestHeaders.headersFor("https://cdn.example/txxx-1080.mp4")["Referer"]
        )
    }

    @Test
    fun `txxx 403 is auth-required and an empty feed is unsupported`() = runTest {
        val pageUrl = "https://txxx.com/videos/2/fixture/"
        val apiUrl = "https://get.privatez.link/mp4/fetch/?u=" +
            "https%3A%2F%2Ftxxx.com%2Fvideos%2F2%2Ffixture%2F"
        val blocked = TxxxParser(FakeFetcher(mapOf(
            apiUrl to SiteFetchResult("", apiUrl, 403)
        )))
        assertTrue(blocked.parse(pageUrl, session) is SiteParseResult.AuthRequired)

        val empty = TxxxParser(FakeFetcher(mapOf(apiUrl to ok("""{"files":[]}"""))))
        assertEquals(SiteParseResult.Unsupported, empty.parse(pageUrl, session))
    }

    @Test
    fun `txxx owns videotxxx and rejects lookalike hosts`() {
        val parser = TxxxParser(FakeFetcher(emptyMap()))
        assertTrue(parser.matches("https://www.txxx.com/videos/1/fixture/"))
        assertTrue(parser.matches("https://videotxxx.com/videos/1/fixture/"))
        assertFalse(parser.matches("https://notxxx.com/videos/1/fixture/"))
        assertFalse(parser.matches("https://txxx.com.evil.example/videos/1/fixture/"))
    }

    // --- Registry: matching + circuit breaker ----------------------------

    private class StubParser(
        override val id: String,
        private val owns: (String) -> Boolean
    ) : SiteParser {
        var calls = 0
        override fun matches(url: String): Boolean = owns(url)
        override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
            calls++
            return SiteParseResult.Unsupported
        }
    }

    @Test
    fun `registry dispatches to the owning parser only`() {
        val a = StubParser("a") { it.contains("alpha.com") }
        val b = StubParser("b") { it.contains("beta.com") }
        val registry = SiteParserRegistry(listOf(a, b))

        assertEquals("a", registry.parserFor("https://alpha.com/v/1")?.id)
        assertEquals("b", registry.parserFor("https://beta.com/v/2")?.id)
        assertNull(registry.parserFor("https://gamma.com/v/3"))
    }

    @Test
    fun `three consecutive failures cool the parser down and success resets`() {
        val parser = StubParser("flaky") { true }
        val registry = SiteParserRegistry(listOf(parser))

        assertNotNull(registry.parserFor("https://flaky.com/1"))
        repeat(SiteParserRegistry.FAILURE_THRESHOLD) { registry.recordFailure("flaky") }

        // Circuit open: the parser is skipped without a network attempt.
        assertNull(registry.parserFor("https://flaky.com/2"))
        val health = registry.health().single { it.id == "flaky" }
        assertTrue(health.blockedUntilMillis > System.currentTimeMillis())

        registry.recordSuccess("flaky")
        assertTrue(registry.available("flaky"))
        assertNotNull(registry.parserFor("https://flaky.com/3"))
    }
}
