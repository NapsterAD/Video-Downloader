package com.nova.downloader

import com.nova.downloader.engine.browser.MediaSniffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSnifferTest {

    @Test
    fun `youtube dash stream is sniffed with quality and range stripped`() {
        val url = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1&itag=137" +
            "&mime=video%2Fmp4&range=0-1258291&rn=10&rbuf=1&sig=abc"
        val sniffed = MediaSniffer.sniff(url)

        assertEquals("1080p video only", sniffed?.label)
        assertEquals("1080p", sniffed?.quality)
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals(false, sniffed?.isAudio)
        assertFalse(sniffed?.url.orEmpty().contains("range="))
        assertFalse(sniffed?.url.orEmpty().contains("rn="))
        assertTrue(sniffed?.url.orEmpty().contains("itag=137"))
    }

    @Test
    fun `youtube progressive itag 18 is labelled with audio`() {
        val url = "https://rr1---sn-x.googlevideo.com/videoplayback?itag=18&mime=video%2Fmp4"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals("360p · video + audio", sniffed?.label)
        assertEquals("360p", sniffed?.quality)
    }

    @Test
    fun `youtube audio-only stream is flagged as audio`() {
        val url = "https://rr1---sn-x.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals(true, sniffed?.isAudio)
        assertEquals("Audio", sniffed?.quality)
    }

    @Test
    fun `fbcdn byte ranges are stripped`() {
        val base = "https://video.xx.fbcdn.net/v/t42/video%20clip.mp4"
        val url = "$base?bytestart=0&token=abc%2Fxyz&byteend=524287&token=next%2Bvalue"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("$base?token=abc%2Fxyz&token=next%2Bvalue", sniffed?.url)
    }

    @Test
    fun `plain media extension is sniffed`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/clip.mp4")
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("Video · MP4", sniffed?.label)
    }

    @Test
    fun `hls playlist is sniffed`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/live/index.m3u8?token=1")
        assertEquals(true, sniffed?.isHls)
    }

    @Test
    fun `blob urls and ad hosts are ignored`() {
        assertNull(MediaSniffer.sniff("blob:https://www.youtube.com/1234"))
        assertNull(MediaSniffer.sniff("https://doubleclick.net/ad.mp4"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/thumb.png"))
    }

    @Test
    fun `query mime hint is used when there is no extension`() {
        val sniffed = MediaSniffer.sniff(
            "https://cdn.example.com/stream?id=1&mime=video%2Fmp4"
        )
        assertEquals("video/mp4", sniffed?.mimeType)
    }

    @Test
    fun `youtube audio itags are labelled with bitrate and codec`() {
        fun sniffItag(itag: Int) = MediaSniffer.sniff(
            "https://rr1---sn-x.googlevideo.com/videoplayback?itag=$itag&mime=audio%2Fmp4"
        )
        assertEquals("Audio · 48K · AAC", sniffItag(139)?.label)
        assertEquals("Audio · 128K · AAC", sniffItag(140)?.label)
        assertEquals("Audio · 256K · AAC", sniffItag(141)?.label)
        assertEquals("Audio · 192K · AAC", sniffItag(256)?.label)
        assertEquals("Audio · 256K · AAC", sniffItag(258)?.label)
        assertEquals("Audio · 70K · Opus", sniffItag(249)?.label)
        assertEquals("Audio · 70K · Opus", sniffItag(250)?.label)
        assertEquals("Audio · 128K · Opus", sniffItag(251)?.label)
        // Quality stays "Audio" so the sheet's grouping and the queued task's
        // quality field are unchanged; the tier lives in the label only.
        assertEquals("Audio", sniffItag(140)?.quality)
        assertEquals(true, sniffItag(140)?.isAudio)
    }

    @Test
    fun `unknown youtube audio itag keeps the plain audio-only label`() {
        val sniffed = MediaSniffer.sniff(
            "https://rr1---sn-x.googlevideo.com/videoplayback?itag=599&mime=audio%2Fwebm"
        )
        assertEquals("Audio only", sniffed?.label)
        assertEquals("Audio", sniffed?.quality)
        assertEquals(true, sniffed?.isAudio)
    }

    @Test
    fun `uppercase extension is sniffed case insensitively`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/CLIP.MP4")
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("Video · MP4", sniffed?.label)
    }

    @Test
    fun `extensionless type hint is used and non media hints are ignored`() {
        val video = MediaSniffer.sniff("https://cdn.example.com/stream?type=video%2Fwebm")
        assertEquals("video/webm", video?.mimeType)
        assertEquals("Video", video?.label)

        val audio = MediaSniffer.sniff("https://cdn.example.com/stream?mime=audio%2Fmp3")
        assertEquals("audio/mp3", audio?.mimeType)
        assertEquals(true, audio?.isAudio)

        assertNull(MediaSniffer.sniff("https://cdn.example.com/stream?mime=text%2Fhtml"))
    }

    @Test
    fun `videoplayback range params are stripped while fragment and opaque token survive`() {
        val url = "https://synth-rr9.googlevideo.com/videoplayback?itag=136" +
            "&mime=video%2Fwebm&range=0-99&rn=7&rbuf=2&sig=a%2Fb%3D%3D#frag%20ment"
        val sniffed = MediaSniffer.sniff(url)

        assertEquals("720p", sniffed?.quality)
        assertEquals("720p video only", sniffed?.label)
        assertEquals("video/webm", sniffed?.mimeType)
        assertEquals(
            "https://synth-rr9.googlevideo.com/videoplayback?itag=136" +
                "&mime=video%2Fwebm&sig=a%2Fb%3D%3D#frag%20ment",
            sniffed?.url
        )
    }

    @Test
    fun `videoplayback without a mime hint defaults to video mp4`() {
        val sniffed = MediaSniffer.sniff(
            "https://synth-rr9.googlevideo.com/videoplayback?itag=137&range=0-9"
        )
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("1080p", sniffed?.quality)
        assertFalse(sniffed?.url.orEmpty().contains("range="))
    }

    @Test
    fun `neutral ad hosts from the skip list are ignored`() {
        assertNull(MediaSniffer.sniff("https://doubleclick.fixture.invalid/ad.mp4"))
        assertNull(MediaSniffer.sniff("https://ads.popads.example.test/a.mp4"))
        assertNull(MediaSniffer.sniff("https://cdn.googlesyndication.example.test/v.webm"))
    }

    @Test
    fun `image extensions and non http schemes are ignored`() {
        assertNull(MediaSniffer.sniff("https://cdn.example.com/poster.WEBP"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/thumb.jpeg"))
        assertNull(MediaSniffer.sniff("ftp://cdn.example.com/clip.mp4"))
        assertNull(MediaSniffer.sniff("javascript:alert(1)"))
    }

    @Test
    fun `observed response mime can prove media behind an image suffix`() {
        val sniffed = MediaSniffer.sniff(
            "https://cdn.example.com/disguised.jpg?token=opaque",
            mimeEvidence = "video/mp4; charset=binary"
        )

        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("Video", sniffed?.label)
        assertNull(
            MediaSniffer.sniff(
                "https://cdn.example.com/unproven.jpg?mime=video%2Fmp4"
            )
        )
    }

    @Test
    fun `fbcdn byte ranges are stripped from an audio track too`() {
        val sniffed = MediaSniffer.sniff(
            "https://video-cdn.fbcdn.example.net/v/t42/track.m4a?bytestart=0&byteend=99&token=opaque"
        )
        assertEquals("audio/mp4", sniffed?.mimeType)
        assertEquals(true, sniffed?.isAudio)
        val stripped = sniffed?.url.orEmpty()
        assertFalse(stripped.contains("bytestart"))
        assertFalse(stripped.contains("byteend"))
        assertTrue(stripped.contains("token=opaque"))
    }

    // ---- synthetic URL-shape tests ----

    @Test
    fun `synthetic video-cdn mp4 path is sniffed`() {
        val url = "https://video-cdn.test/v/12345/clip-trailer.mp4"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals("video/mp4", sniffed?.mimeType)
    }

    @Test
    fun `synthetic media example stream mime hint is sniffed`() {
        val url = "https://media.example.test/stream/99?mime=video%2Fmp4"
        assertEquals("video/mp4", MediaSniffer.sniff(url)?.mimeType)
    }

    @Test
    fun `synthetic host v path with mime and itag is sniffed`() {
        val url = "https://host.test/v/7?mime=video%2Fmp4&itag=140"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals("Video", sniffed?.label)
    }

    @Test
    fun `synthetic googlevideo style audio stream is sniffed`() {
        val url = "https://synth-rr9.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-10"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals("audio/mp4", sniffed?.mimeType)
        assertEquals(true, sniffed?.isAudio)
        assertFalse(sniffed?.url.orEmpty().contains("range="))
        assertTrue(sniffed?.url.orEmpty().contains("itag=140"))
    }

    @Test
    fun `unknown host without media signal returns null`() {
        assertNull(MediaSniffer.sniff("https://unknown.fixture.invalid/watch/42"))
    }

    // ---- neutral domain robustness ----

    @Test
    fun `extension with signature like query is sniffed`() {
        val url = "https://cdn.example.com/clip.mp4?sig=opaque&expire=123"
        assertEquals("video/mp4", MediaSniffer.sniff(url)?.mimeType)
    }

    @Test
    fun `googlevideo range rn rbuf stripping leaves other params`() {
        val url = "https://synth-rr9.googlevideo.com/videoplayback?itag=136&mime=video%2Fwebm&range=0-99&rn=7&rbuf=2&sig=opaque#frag"
        val sniffed = MediaSniffer.sniff(url)
        val stripped = sniffed?.url.orEmpty()
        assertFalse(stripped.contains("range="))
        assertFalse(stripped.contains("rn="))
        assertFalse(stripped.contains("rbuf="))
        assertTrue(stripped.contains("itag=136"))
        assertTrue(stripped.contains("sig=opaque"))
        assertTrue(stripped.endsWith("#frag"))
    }

    @Test
    fun `ad host containing adservice is skipped but ad alone is not`() {
        assertNull(MediaSniffer.sniff("https://adservice.example.test/clip.mp4"))
        assertNotNull(MediaSniffer.sniff("https://ad.example.test/clip.mp4"))
    }

    @Test
    fun `fbcdn bytestart byteend stripping preserves other params`() {
        val url = "https://video.fbcdn.example.net/v/t42/track.m4a?bytestart=0&byteend=9&token=opaque&sig=xyz"
        val sniffed = MediaSniffer.sniff(url)
        val stripped = sniffed?.url.orEmpty()
        assertFalse(stripped.contains("bytestart"))
        assertFalse(stripped.contains("byteend"))
        assertTrue(stripped.contains("token=opaque"))
        assertTrue(stripped.contains("sig=xyz"))
    }

    @Test
    fun `cdninstagram bytestart byteend stripping preserves other params`() {
        val sniffed = MediaSniffer.sniff("https://scontent.cdninstagram.example.com/v/t50.1/clip.mp4?bytestart=1&byteend=2&token=opaque")
        val stripped = sniffed?.url.orEmpty()
        assertFalse(stripped.contains("bytestart"))
        assertFalse(stripped.contains("byteend"))
        assertTrue(stripped.contains("token=opaque"))
    }

    @Test
    fun `mime audio mpeg charset hint is sniffed as audio`() {
        val url = "https://cdn.example.com/stream?mime=audio%2Fmpeg;%20charset=utf-8"
        val sniffed = MediaSniffer.sniff(url)
        assertEquals(true, sniffed?.isAudio)
        assertTrue(sniffed?.mimeType.orEmpty().startsWith("audio/mpeg"))
    }

    @Test
    fun `type hint instead of mime is used`() {
        val video = MediaSniffer.sniff("https://cdn.example.com/stream?type=video%2Fwebm")
        assertEquals("video/webm", video?.mimeType)
        val audio = MediaSniffer.sniff("https://cdn.example.com/stream?type=audio%2Fopus")
        assertEquals("audio/opus", audio?.mimeType)
        assertEquals(true, audio?.isAudio)
    }

    @Test
    fun `extensionless hls path hints are sniffed when strong`() {
        val hlsDir = MediaSniffer.sniff("https://cdn.example.com/hls/master?token=1")
        assertEquals(true, hlsDir?.isHls)
        assertEquals("application/x-mpegURL", hlsDir?.mimeType)

        val format = MediaSniffer.sniff("https://cdn.example.com/stream?format=m3u8&token=1")
        assertEquals(true, format?.isHls)

        val queryValue = MediaSniffer.sniff("https://cdn.example.com/proxy?src=https://origin.test/live.m3u8&sig=x")
        assertEquals(true, queryValue?.isHls)
    }

    @Test
    fun `extensionless dash path hints are sniffed when strong`() {
        val dashDir = MediaSniffer.sniff("https://cdn.example.com/dash/manifest?token=1")
        assertEquals("application/dash+xml", dashDir?.mimeType)
        assertEquals(false, dashDir?.isHls)

        val format = MediaSniffer.sniff("https://cdn.example.com/stream?format=mpd&token=1")
        assertEquals("application/dash+xml", format?.mimeType)

        val queryValue = MediaSniffer.sniff("https://cdn.example.com/proxy?src=https://origin.test/v.mpd&sig=x")
        assertEquals("application/dash+xml", queryValue?.mimeType)
    }

    @Test
    fun `weak manifest-like paths are not guessed as media`() {
        assertNull(MediaSniffer.sniff("https://api.example.com/video/manifest"))
        assertNull(MediaSniffer.sniff("https://api.example.com/playlist"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/media/12345"))
    }

    @Test
    fun `dom declared source type classifies extensionless source`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/stream?id=1", declaredType = "video/mp4")
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals(false, sniffed?.isHls)
        assertEquals(false, sniffed?.isDash)
    }

    @Test
    fun `transport segments are never offered as downloads`() {
        assertNull(MediaSniffer.sniff("https://cdn.example.com/hls/seg-0001.ts"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/dash/chunk-9.m4s?mime=video%2Fmp4"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/v/init.mp4?range=0-999"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/a/seg-3.aac"))
        assertNull(MediaSniffer.sniff("https://cdn.example.com/frag/1.cmfv"))
    }

    @Test
    fun `full aac audio file is still a candidate`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/audio/track.aac")
        assertEquals(true, sniffed?.isAudio)
        assertEquals("audio/aac", sniffed?.mimeType)
    }

    @Test
    fun `uppercase mime hint with charset is normalized`() {
        val sniffed = MediaSniffer.sniff(
            "https://cdn.example.com/stream?mime=VIDEO%2FMP4%3B%20charset%3DUTF-8"
        )
        assertEquals("video/mp4", sniffed?.mimeType)
        assertEquals(false, sniffed?.isAudio)
    }

    @Test
    fun `dash manifest is marked dash not hls`() {
        val sniffed = MediaSniffer.sniff("https://cdn.example.com/dash/manifest?token=1")
        assertEquals("application/dash+xml", sniffed?.mimeType)
        assertEquals(true, sniffed?.isDash)
        assertEquals(false, sniffed?.isHls)
    }

    @Test
    fun `format query aliases for hls are accepted`() {
        assertEquals(true, MediaSniffer.sniff("https://cdn.example.com/stream?format=hls")?.isHls)
        assertEquals(true, MediaSniffer.sniff("https://cdn.example.com/stream?output=m3u8")?.isHls)
        assertEquals(true, MediaSniffer.sniff("https://cdn.example.com/stream?type=m3u8")?.isHls)
    }
}
