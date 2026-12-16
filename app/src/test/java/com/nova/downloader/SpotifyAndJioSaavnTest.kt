package com.nova.downloader

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.core.datastore.SettingsDataStore
import com.nova.downloader.engine.extraction.CompositePlaylistResolver
import com.nova.downloader.engine.extraction.MediaUrlClassifier
import com.nova.downloader.engine.extraction.NewPipeRuntime
import com.nova.downloader.engine.extraction.PlaylistEntrySnapshot
import com.nova.downloader.engine.extraction.PlaylistResolver
import com.nova.downloader.engine.extraction.PlaylistSnapshot
import com.nova.downloader.engine.extraction.SpotifyMatcher
import com.nova.downloader.engine.extraction.SpotifyPlaylistExtractor
import com.nova.downloader.engine.extraction.site.JioSaavnParser
import com.nova.downloader.engine.extraction.site.SiteFetchResult
import com.nova.downloader.engine.extraction.site.SiteFetcher
import com.nova.downloader.engine.extraction.site.SiteParseResult
import com.nova.downloader.engine.extraction.site.SiteSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpotifyAndJioSaavnTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun spotifyEmbedParser_extractsArtistsArtworkDurationAlbumYearAndPreview() {
        val matcher = SpotifyMatcher(
            runtime = object : NewPipeRuntime {
                override val versionTag: String = "v0.26.5"
                override fun ensureInitialized() = Unit
                override fun supportedBy(pageUrl: String) = false
                override fun serviceFor(pageUrl: String) = null
            }
        )
        val html = """
            <html><head><meta property="og:image" content="https://i.scdn.co/image/og_fallback"></head>
            <body><script id="__NEXT_DATA__" type="application/json">
            {
              "props":{"pageProps":{"state":{"data":{"entity":{
                "type":"track",
                "name":"Blinding Lights",
                "duration":200040,
                "artists":[{"name":"The Weeknd"},{"name":"Chromatics"}],
                "albumOfTrack":{"name":"After Hours"},
                "releaseDate":{"isoString":"2020-03-20T00:00:00Z"},
                "coverArt":{"sources":[{"url":"https://i.scdn.co/image/ab67616d0000b2738863bc11d2aa12b54f5aeb36"}]},
                "audioPreview":{"url":"https://p.scdn.co/mp3-preview/sample123"}
              }}}}}
            }
            </script></body></html>
        """.trimIndent()

        val meta = matcher.parseEmbedHtml(html)
        assertNotNull(meta)
        assertEquals("Blinding Lights", meta!!.title)
        assertEquals("The Weeknd, Chromatics", meta.artist)
        assertEquals(200L, meta.durationSec)
        assertEquals("After Hours", meta.album)
        assertEquals("2020", meta.releaseYear)
        assertEquals(
            "https://i.scdn.co/image/ab67616d0000b2738863bc11d2aa12b54f5aeb36",
            meta.thumbUrl
        )
        assertEquals("https://p.scdn.co/mp3-preview/sample123", meta.previewUrl)
    }

    @Test
    fun spotifyScoreTrackMatch_prefersTopicAudioCloseDurationOverSlowedOrLongMv() {
        val studioScore = SpotifyMatcher.scoreTrackMatch(
            candidateTitle = "Blinding Lights",
            candidateUploader = "The Weeknd - Topic",
            candidateDurationSec = 200L,
            targetTitle = "Blinding Lights",
            targetArtist = "The Weeknd",
            targetDurationSec = 200L
        )
        val slowedScore = SpotifyMatcher.scoreTrackMatch(
            candidateTitle = "The Weeknd - Blinding Lights (Slowed + Reverb)",
            candidateUploader = "Lofi Vault",
            candidateDurationSec = 248L,
            targetTitle = "Blinding Lights",
            targetArtist = "The Weeknd",
            targetDurationSec = 200L
        )
        val longMvScore = SpotifyMatcher.scoreTrackMatch(
            candidateTitle = "The Weeknd - Blinding Lights (Official Video)",
            candidateUploader = "The Weeknd",
            candidateDurationSec = 420L,
            targetTitle = "Blinding Lights",
            targetArtist = "The Weeknd",
            targetDurationSec = 200L
        )

        assertTrue("Studio Topic should beat slowed mix: $studioScore vs $slowedScore", studioScore > slowedScore)
        assertTrue("Studio Topic should beat long MV: $studioScore vs $longMvScore", studioScore > longMvScore)
    }

    @Test
    fun spotifyPlaylistExtractor_parsesAlbumAndPlaylistEmbedTracks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val prefsFile = File(context.filesDir, "spotify-pl-test.preferences_pb").apply { delete() }
        val settings = SettingsDataStore.forTest(
            PreferenceDataStoreFactory.create(scope = scope) { prefsFile }
        )
        try {
            val extractor = SpotifyPlaylistExtractor(settings)
            val embedHtml = """
                <html><head><meta property="og:image" content="https://i.scdn.co/image/albumcov"></head>
                <body><script id="__NEXT_DATA__">
                {
                  "entity":{
                    "type":"album",
                    "name":"After Hours",
                    "releaseDate":{"isoString":"2020-03-20T00:00:00Z"},
                    "coverArt":{"sources":[{"url":"https://i.scdn.co/image/albumcov"}]},
                    "trackList":[
                      {"uid":"track1","uri":"spotify:track:0VjIjW4GlUZAMYd2vXMi3b","title":"Blinding Lights","subtitle":"The Weeknd","duration":200040},
                      {"uid":"track2","uri":"spotify:track:7szuecWAPqGoV1e5vGu8tl","title":"In Your Eyes","subtitle":"The Weeknd","duration":237520}
                    ]
                  }
                }
                </script></body></html>
            """.trimIndent()

            val snapshot = extractor.parsePlaylistEmbed(
                html = embedHtml,
                pageUrl = "https://open.spotify.com/album/4yP0hdKOZPNshxUOjY0cZj",
                isAlbum = true
            )
            assertNotNull(snapshot)
            assertEquals("After Hours", snapshot!!.title)
            assertEquals(2, snapshot.entries.size)
            assertEquals("https://open.spotify.com/track/0VjIjW4GlUZAMYd2vXMi3b", snapshot.entries[0].url)
            assertEquals("The Weeknd", snapshot.entries[0].uploader)
            assertEquals(200L, snapshot.entries[0].durationSec)
            assertEquals("After Hours", snapshot.entries[0].album)
            assertEquals("2020", snapshot.entries[0].releaseYear)
            assertEquals(1, snapshot.entries[0].trackNumber)
            assertEquals(2, snapshot.entries[1].trackNumber)

            val fallbackSnap = PlaylistSnapshot(
                title = "YT",
                pageUrl = "https://youtube.com/playlist?list=123",
                entries = listOf(PlaylistEntrySnapshot("Clip", "https://youtube.com/watch?v=1"))
            )
            val composite = CompositePlaylistResolver(
                listOf(
                    PlaylistResolver { null },
                    PlaylistResolver { fallbackSnap }
                )
            )
            assertEquals(fallbackSnap, composite.extract("https://youtube.com/playlist?list=123"))
        } finally {
            scope.cancel()
            prefsFile.delete()
        }
    }

    @Test
    fun jioSaavnParser_decryptsEncryptedMediaUrlAndEmits320kAudioTiers() = runBlocking {
        assertTrue(MediaUrlClassifier.isMusicSite("https://www.jiosaavn.com/song/kesariya/NTIpBS4EdX0"))
        assertTrue(MediaUrlClassifier.isMusicSite("https://saavn.com/s/song/hindi/kesariya/NTIpBS4EdX0"))

        val plainCdnUrl = "https://aac.saavncdn.com/123/abc_96.mp4"
        val encrypted = encryptJioSaavnUrl(plainCdnUrl)
        assertEquals(plainCdnUrl, JioSaavnParser.decryptMediaUrl(encrypted))

        val payloadJson = """
            {
              "songs":[
                {
                  "id":"NTIpBS4EdX0",
                  "title":"Kesariya",
                  "image":"https://c.saavncdn.com/191/Kesariya-Hindi-2022_150x150.jpg",
                  "year":"2022",
                  "more_info":{
                    "album":"Brahmastra",
                    "duration":"268",
                    "singers":"Arijit Singh",
                    "320kbps":"true",
                    "encrypted_media_url":"$encrypted"
                  }
                }
              ]
            }
        """.trimIndent()

        val fetcher = object : SiteFetcher {
            override suspend fun get(url: String, session: SiteSession, maxBytes: Int): SiteFetchResult? {
                return if (url.contains("api.php") && url.contains("token=NTIpBS4EdX0")) {
                    SiteFetchResult(body = payloadJson, finalUrl = url, statusCode = 200)
                } else null
            }
        }
        val parser = JioSaavnParser(fetcher)
        assertTrue(parser.matches("https://www.jiosaavn.com/song/kesariya/NTIpBS4EdX0"))

        val result = parser.parse(
            "https://www.jiosaavn.com/song/kesariya/NTIpBS4EdX0",
            SiteSession(cookieHeader = null, userAgent = "Test")
        )
        assertTrue(result is SiteParseResult.Media)
        val media = result as SiteParseResult.Media
        assertEquals("Kesariya", media.title)
        assertEquals("Arijit Singh", media.artist)
        assertEquals("Brahmastra", media.album)
        assertEquals("2022", media.releaseYear)
        assertEquals(268L, media.durationSec)
        assertEquals("https://c.saavncdn.com/191/Kesariya-Hindi-2022_500x500.jpg", media.thumbUrl)
        assertEquals(
            listOf(
                "https://aac.saavncdn.com/123/abc_320.mp4",
                "https://aac.saavncdn.com/123/abc_160.mp4",
                "https://aac.saavncdn.com/123/abc_96.mp4"
            ),
            media.formats.map { it.url }
        )
        assertEquals("Audio · 320 kbps · M4A", media.formats.first().label)
    }

    private fun encryptJioSaavnUrl(url: String): String {
        val secretKey = SecretKeySpec("38346591".toByteArray(StandardCharsets.US_ASCII), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val encrypted = cipher.doFinal(url.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }
}
