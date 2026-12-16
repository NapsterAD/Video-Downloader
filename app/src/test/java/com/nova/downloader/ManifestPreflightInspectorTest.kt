package com.nova.downloader

import com.nova.downloader.core.model.ManifestPreflightState
import com.nova.downloader.engine.manifest.ManifestPreflightInspector
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestPreflightInspectorTest {

    private val inspector = ManifestPreflightInspector(OkHttpClient())

    @Test
    fun `dash content protection is blocked as drm`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""<MPD><ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/></MPD>"""))
        server.start()
        val result = inspector.inspect(server.url("/manifest.mpd").toString(), "application/dash+xml")
        assertEquals(ManifestPreflightState.DRM_PROTECTED, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `dynamic dash is blocked as live`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""<MPD type="dynamic" minimumUpdatePeriod="PT2S"></MPD>"""))
        server.start()
        val result = inspector.inspect(server.url("/live.mpd").toString(), "application/dash+xml")
        assertEquals(ManifestPreflightState.LIVE_STREAM, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `hls sample aes is blocked as unsupported encryption`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-KEY:METHOD=SAMPLE-AES,URI="key"
#EXTINF:6.0,
seg.ts
#EXT-X-ENDLIST
"""))
        server.start()
        val result = inspector.inspect(server.url("/master.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.UNSUPPORTED_ENCRYPTION, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `vod hls with endlist is downloadable`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:6.0,
seg.ts
#EXT-X-ENDLIST
"""))
        server.start()
        val result = inspector.inspect(server.url("/vod.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `vod hls master follows its selected media playlist`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=800000
low/vod.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2400000
high/vod.m3u8
"""))
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:6.0,
segment.ts
#EXT-X-ENDLIST
"""))
        server.start()

        val result = inspector.inspect(server.url("/master.m3u8").toString(), "application/x-mpegURL")

        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, result?.preflight?.state)
        assertEquals("/master.m3u8", server.takeRequest().path)
        assertEquals("/high/vod.m3u8", server.takeRequest().path)
        server.shutdown()
    }

    @Test
    fun `hls master follows its selected live media playlist`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=1000000
live.m3u8
"""))
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:6.0,
segment.ts
"""))
        server.start()

        val result = inspector.inspect(server.url("/master.m3u8").toString(), "application/x-mpegURL")

        assertEquals(ManifestPreflightState.LIVE_STREAM, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `redirected hls master resolves relative variant from final response url`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(302).setHeader("Location", "/cdn/session/master.m3u8")
        )
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=1000000
vod/index.m3u8
"""))
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:4.0,
segment.ts
#EXT-X-ENDLIST
"""))
        server.start()

        val result = inspector.inspect(server.url("/entry").toString(), "application/x-mpegURL")

        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, result?.preflight?.state)
        assertEquals("/entry", server.takeRequest().path)
        assertEquals("/cdn/session/master.m3u8", server.takeRequest().path)
        assertEquals("/cdn/session/vod/index.m3u8", server.takeRequest().path)
        server.shutdown()
    }

    @Test
    fun `malformed manifest is blocked`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("not a manifest"))
        server.enqueue(MockResponse().setBody("not a manifest"))
        server.start()
        val hls = inspector.inspect(server.url("/bad.m3u8").toString(), "application/x-mpegURL")
        val dash = inspector.inspect(server.url("/bad.mpd").toString(), "application/dash+xml")
        assertEquals(ManifestPreflightState.MALFORMED, hls?.preflight?.state)
        assertEquals(ManifestPreflightState.MALFORMED, dash?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `header only hls is malformed rather than live`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXT-X-VERSION:6"))
        server.start()
        val result = inspector.inspect(server.url("/empty.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.MALFORMED, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `inspect returns null for non manifest`() = runTest {
        val result = inspector.inspect("https://example.com/video.mp4", "video/mp4")
        assertTrue(result == null)
    }

    @Test
    fun `hls live media playlist without endlist is blocked`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:6.0,
seg1.ts
#EXTINF:6.0,
seg2.ts
"""))
        server.start()
        val result = inspector.inspect(server.url("/live.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.LIVE_STREAM, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `hls fairplay key is blocked as drm`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://abc",KEYFORMAT="com.apple.streamingkeydelivery"
#EXTINF:6.0,
seg.ts
#EXT-X-ENDLIST
"""))
        server.start()
        val result = inspector.inspect(server.url("/drm.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.DRM_PROTECTED, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `hls fairplay session key is blocked as drm`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="skd://abc",KEYFORMAT="com.apple.streamingkeydelivery"
#EXT-X-STREAM-INF:BANDWIDTH=1000000
video.m3u8
"""))
        server.start()
        val result = inspector.inspect(server.url("/drm-master.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.DRM_PROTECTED, result?.preflight?.state)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test
    fun `vod dash is downloadable`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""
            <MPD type="static" mediaPresentationDuration="PT10S">
              <Period><AdaptationSet contentType="video">
                <Representation id="v" bandwidth="1000000"><BaseURL>video.mp4</BaseURL></Representation>
              </AdaptationSet></Period>
            </MPD>
        """.trimIndent()))
        server.start()
        val result = inspector.inspect(server.url("/vod.mpd").toString(), "application/dash+xml")
        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `static dash without downloadable representations is malformed`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""<MPD type="static"><Period/></MPD>"""))
        server.start()
        val result = inspector.inspect(server.url("/empty.mpd").toString(), "application/dash+xml")
        assertEquals(ManifestPreflightState.MALFORMED, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `master hls with valid alternate audio is downloadable vod`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="en",DEFAULT=YES,AUTOSELECT=YES,URI="audio.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=1000000,AUDIO="audio"
video.m3u8
"""))
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:5.0,
v0.ts
#EXT-X-ENDLIST
"""))
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXTINF:5.0,
a0.aac
#EXT-X-ENDLIST
"""))
        server.start()
        val result = inspector.inspect(server.url("/master.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.DOWNLOADABLE_VOD, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `master hls with missing external audio group is blocked`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=1000000,AUDIO="missing"
video.m3u8
"""))
        server.start()
        val result = inspector.inspect(server.url("/master.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.EXTERNAL_AUDIO_REQUIRED, result?.preflight?.state)
        server.shutdown()
    }

    @Test
    fun `fetch failure returns malformed preflight`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(500))
        server.start()
        val result = inspector.inspect(server.url("/broken.m3u8").toString(), "application/x-mpegURL")
        assertEquals(ManifestPreflightState.MALFORMED, result?.preflight?.state)
        server.shutdown()
    }
}
