package com.nova.downloader.feature.browser

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The new-tab page de-duplicates pinned shortcuts against the supported-source
 * chips. Only the host matters, so scheme, path, port and the common mobile/www
 * prefixes must normalize away.
 */
class BrowserSourceHostTest {

    @Test
    fun mobile_and_desktop_hosts_normalize_to_the_same_key() {
        assertEquals("youtube.com", normalizeSourceHost("https://m.youtube.com/watch?v=abc"))
        assertEquals("youtube.com", normalizeSourceHost("https://youtube.com"))
        assertEquals("youtube.com", normalizeSourceHost("youtube.com"))
        assertEquals("youtube.com", normalizeSourceHost("https://www.youtube.com:443/"))
    }

    @Test
    fun social_and_audio_hosts_keep_their_registrable_name() {
        assertEquals("instagram.com", normalizeSourceHost("https://www.instagram.com/p/1"))
        assertEquals("soundcloud.com", normalizeSourceHost("https://m.soundcloud.com/artist"))
    }

    @Test
    fun blank_and_relative_values_do_not_crash() {
        assertEquals("", normalizeSourceHost(""))
        assertEquals("example.com", normalizeSourceHost("example.com/path"))
    }
}
