package com.nova.downloader.engine.extraction.site

import com.nova.downloader.core.common.MiniJson
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject

/**
 * Clean-room parser for JioSaavn song pages (`jiosaavn.com/song/...`,
 * `saavn.com/s/song/...`). Fetches the public song detail contract and decrypts
 * `encrypted_media_url` (`DES/ECB/PKCS5Padding`) into direct AAC/M4A tiers up
 * to 320 kbps with full album, artist, release year, and 500x500 cover art.
 */
class JioSaavnParser @Inject constructor(
    private val http: SiteFetcher
) : SiteParser {

    override val id = "jiosaavn"

    private val songUrlTokenRegex = Regex(
        """/(?:song|s/song)/(?:[^/]+/)*([^/?#]+)$"""
    )
    private val qualitySuffixRegex = Regex("""_(?:12|48|96|160|320)(\.[a-z0-9]+(?:\?.*)?)$""", RegexOption.IGNORE_CASE)
    private val imageSizeRegex = Regex("""_(?:50|150)x(?:50|150)(\.[a-z0-9]+)$""", RegexOption.IGNORE_CASE)

    override fun matches(url: String): Boolean {
        if (!SiteParseSupport.matchesHost(url, "jiosaavn.com", "saavn.com")) return false
        val path = SiteParseSupport.pathOf(url)
        return songUrlTokenRegex.containsMatchIn(path)
    }

    override suspend fun parse(url: String, session: SiteSession): SiteParseResult {
        val path = SiteParseSupport.pathOf(url).trimEnd('/')
        val token = songUrlTokenRegex.find(path)?.groupValues?.get(1) ?: return SiteParseResult.Unsupported

        val encoded = URLEncoder.encode(token, StandardCharsets.UTF_8.name())
        val apiUrl = "https://www.jiosaavn.com/api.php?__call=webapi.get&token=$encoded" +
            "&type=song&includeMetaTags=0&ctx=web6dot0&api_version=4&_format=json&_marker=0"
        val apiResp = http.get(apiUrl, session)
        if (apiResp != null && apiResp.statusCode in 200..299 && apiResp.body.isNotBlank()) {
            parsePayload(apiResp.body)?.let { return it }
        }

        val htmlResp = http.get(url, session) ?: return SiteParseResult.Unsupported
        if (htmlResp.statusCode == 401 || htmlResp.statusCode == 403) return SiteParseResult.AuthRequired
        if (htmlResp.statusCode !in 200..299 || htmlResp.body.isBlank()) return SiteParseResult.Unsupported
        return parsePayload(htmlResp.body) ?: SiteParseResult.Unsupported
    }

    internal fun parsePayload(body: String): SiteParseResult.Media? {
        val candidates = MiniJson.objectLiterals(body)
            .filter { it.contains("encrypted_media_url") }
        val songObj = candidates.firstOrNull {
            MiniJson.stringField(it, "encrypted_media_url") != null
        } ?: candidates.firstOrNull() ?: return null

        val innerMediaObj = MiniJson.objectLiterals(songObj)
            .firstOrNull { MiniJson.stringField(it, "encrypted_media_url") != null }
            ?: songObj

        val encrypted = SiteParseSupport.unescape(
            MiniJson.stringField(innerMediaObj, "encrypted_media_url") ?: return null
        ).trim()
        val decryptedBase = decryptMediaUrl(encrypted)
            ?.takeIf { SiteParseSupport.isSafeUrl(it) }
            ?: return null

        val has320 = (MiniJson.stringField(innerMediaObj, "320kbps")
            ?: MiniJson.stringField(songObj, "320kbps"))
            ?.equals("true", ignoreCase = true) == true

        val formats = buildQualityTiers(decryptedBase, has320)
        if (formats.isEmpty()) return null

        val rawTitle = MiniJson.stringField(songObj, "title")
            ?: MiniJson.stringField(songObj, "song")
            ?: "JioSaavn Audio"
        val title = SiteParseSupport.unescape(rawTitle).trim().ifBlank { "JioSaavn Audio" }

        val artist = extractArtist(songObj, innerMediaObj)
        val album = SiteParseSupport.unescape(
            MiniJson.stringField(innerMediaObj, "album")
                ?: MiniJson.stringField(songObj, "album")
                ?: ""
        ).trim()
        val releaseYear = (MiniJson.stringField(songObj, "year")
            ?: MiniJson.stringField(innerMediaObj, "release_date")?.take(4)
            ?: "").trim()
        val durationSec = MiniJson.intField(innerMediaObj, "duration")
            ?: MiniJson.stringField(innerMediaObj, "duration")?.toLongOrNull()
            ?: MiniJson.intField(songObj, "duration")
            ?: MiniJson.stringField(songObj, "duration")?.toLongOrNull()
            ?: 0L

        val thumbUrl = (MiniJson.stringField(songObj, "image")
            ?: MiniJson.stringField(innerMediaObj, "image"))
            ?.let(SiteParseSupport::unescape)
            ?.replace(imageSizeRegex, "_500x500$1")
            ?.takeIf { SiteParseSupport.isSafeUrl(it) }

        return SiteParseResult.Media(
            title = title,
            formats = formats,
            durationSec = durationSec.coerceAtLeast(0L),
            thumbUrl = thumbUrl,
            artist = artist,
            album = album,
            releaseYear = releaseYear
        )
    }

    private fun extractArtist(songObj: String, innerObj: String): String {
        val raw = MiniJson.stringField(innerObj, "singers")
            ?: MiniJson.stringField(innerObj, "music")
            ?: MiniJson.stringField(songObj, "primary_artists")
            ?: MiniJson.stringField(songObj, "subtitle")
            ?: ""
        return SiteParseSupport.unescape(raw)
            .substringBefore(" - ")
            .trim()
    }

    private fun buildQualityTiers(baseUrl: String, has320: Boolean): List<SiteFormat> {
        val tiers = if (has320) listOf(320, 160, 96) else listOf(160, 96)
        val hasSuffix = qualitySuffixRegex.containsMatchIn(baseUrl)
        if (!hasSuffix) {
            return listOf(
                SiteFormat(
                    url = baseUrl,
                    mimeType = "audio/mp4",
                    label = if (has320) "Audio · 320 kbps · M4A" else "Audio · M4A",
                    quality = "Audio"
                )
            )
        }
        return tiers.map { kbps ->
            val variantUrl = baseUrl.replace(qualitySuffixRegex, "_${kbps}$1")
            SiteFormat(
                url = variantUrl,
                mimeType = "audio/mp4",
                label = "Audio · $kbps kbps · M4A",
                quality = "Audio"
            )
        }.distinctBy { it.url }
    }

    companion object {
        private const val DES_KEY = "38346591"

        internal fun decryptMediaUrl(encryptedMediaUrl: String): String? = runCatching {
            val encryptedBytes = Base64.getDecoder().decode(encryptedMediaUrl.trim())
            val secretKey = SecretKeySpec(DES_KEY.toByteArray(StandardCharsets.US_ASCII), "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey)
            val decryptedBytes = cipher.doFinal(encryptedBytes)
            String(decryptedBytes, StandardCharsets.UTF_8).trim()
        }.getOrNull()
    }
}
