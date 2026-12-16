package com.nova.downloader

import com.nova.downloader.engine.browser.AdBlocker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockerTest {

    private val rules = AdBlocker.parseForTest(
        """
        [Adblock Plus 2.0]
        ||ads.example^${'$'}third-party,script
        @@||ads.example/allowed.js${'$'}domain=news.example
        ||media.example^${'$'}media,domain=video.example|~premium.video.example
        /tracking-[0-9]+/
        example.com##.cosmetic-only
        """.trimIndent()
    )

    @Test
    fun easylist_network_rule_honors_third_party_and_resource_type() {
        assertTrue(rules.matches("https://ads.example/banner.js", "https://news.example/article"))
        assertFalse(rules.matches("https://ads.example/banner.png", "https://news.example/article"))
        assertFalse(rules.matches("https://ads.example/banner.js", "https://ads.example/article"))
    }

    @Test
    fun exception_rule_wins_over_a_matching_block_rule() {
        assertFalse(rules.matches("https://ads.example/allowed.js", "https://news.example/article"))
        assertTrue(rules.matches("https://ads.example/allowed.js", "https://other.example/article"))
    }

    @Test
    fun domain_constraints_regex_rules_and_cosmetic_ignoring_work() {
        assertTrue(rules.matches("https://media.example/movie.mp4", "https://video.example/watch"))
        assertFalse(rules.matches("https://media.example/movie.mp4", "https://premium.video.example/watch"))
        assertTrue(rules.matches("https://cdn.example/tracking-123/pixel", "https://news.example"))
        assertFalse(rules.matches("https://example.com/page", "https://news.example"))
    }
}
