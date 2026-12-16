package com.nova.downloader

import com.nova.downloader.engine.extraction.NovaMediaBridge
import com.nova.downloader.engine.extraction.MediaObservation
import com.nova.downloader.engine.extraction.MseRecordingEvent
import com.nova.downloader.engine.extraction.PageDetectionScript
import com.nova.downloader.engine.extraction.BrowserMediaEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NovaMediaBridgeTest {

    @Test
    fun bridge_preserves_trusted_request_evidence_and_sanitizes_transport_headers() {
        var reported: List<MediaObservation> = emptyList()
        val bridge = NovaMediaBridge { reported = it }

        bridge.report(
            """[{"u":"https://cdn.example.com/play","m":"video/mp4","x":true,"p":"  Real Video Title  ","n":5242880,"q":"post","b":"token=abc","h":{"Content-Type":"application/x-www-form-urlencoded","Authorization":"Bearer 123","Cookie":"secret","Range":"bytes=10-"}}]"""
        )

        val observation = reported.single()
        assertTrue(observation.trusted)
        assertEquals("POST", observation.requestData?.method)
        assertEquals("token=abc", observation.requestData?.body)
        assertEquals("Bearer 123", observation.requestData?.headers?.get("Authorization"))
        assertEquals("application/x-www-form-urlencoded", observation.requestData?.headers?.get("Content-Type"))
        assertTrue(observation.requestData?.headers?.containsKey("Cookie") == false)
        assertTrue(observation.requestData?.headers?.containsKey("Range") == false)
        assertEquals("Real Video Title", observation.pageTitle)
        assertEquals(5_242_880L, observation.sizeBytes)
    }

    @Test
    fun recording_control_messages_are_routed_separately_from_media() {
        val events = mutableListOf<MseRecordingEvent>()
        var mediaCalls = 0
        val bridge = NovaMediaBridge(onRecording = events::add) { mediaCalls++ }

        bridge.report("""{"kind":"mse-detected","mime":"video/webm"}""")
        bridge.report("""{"kind":"record-start","id":"session_1","mime":"video/webm"}""")
        bridge.report("""{"kind":"record-chunk","id":"session_1","data":"YWJj"}""")
        bridge.report("""{"kind":"record-end","id":"session_1"}""")
        bridge.report("""{"kind":"record-end","id":"../bad"}""")

        assertEquals(
            listOf(
                MseRecordingEvent.Detected("video/webm"),
                MseRecordingEvent.Started("session_1", "video/webm"),
                MseRecordingEvent.Chunk("session_1", "YWJj"),
                MseRecordingEvent.Finished("session_1")
            ),
            events
        )
        assertEquals(0, mediaCalls)
    }

    @Test
    fun playback_controls_and_active_urls_are_preserved() {
        val pageEvents = mutableListOf<BrowserMediaEvent>()
        var reported: List<MediaObservation> = emptyList()
        val bridge = NovaMediaBridge(
            onBrowserMediaEvent = pageEvents::add,
            onMedia = { reported = it }
        )

        bridge.report("""{"kind":"media-inventory","count":4}""")
        bridge.report(
            """{"kind":"playback-start","count":4,"src":"https://cdn.example.com/chosen.mp4","title":"Chosen clip","duration":42.9,"poster":"https://cdn.example.com/poster.jpg"}"""
        )
        bridge.report(
            """[{"u":"https://cdn.example.com/chosen.mp4","m":"video/mp4","x":true,"a":true}]"""
        )

        assertEquals(
            listOf(
                BrowserMediaEvent.Inventory(4),
                BrowserMediaEvent.PlaybackStarted(
                    4,
                    "https://cdn.example.com/chosen.mp4",
                    "Chosen clip",
                    42L,
                    "https://cdn.example.com/poster.jpg"
                )
            ),
            pageEvents
        )
        assertTrue(reported.single().activePlayback)
    }

    @Test
    fun bridge_forwards_only_safe_media_urls() {
        val received = mutableListOf<List<MediaObservation>>()
        val bridge = NovaMediaBridge { received.add(it) }

        bridge.report(
            """["https://cdn.example.com/a.mp4","javascript:alert(1)",{"u":"https://cdn.example.com/manifest","m":"application/vnd.apple.mpegurl","t":"application/x-mpegURL"}]"""
        )

        assertEquals(1, received.size)
        assertEquals(
            listOf(
                MediaObservation("https://cdn.example.com/a.mp4"),
                MediaObservation(
                    "https://cdn.example.com/manifest",
                    "application/vnd.apple.mpegurl",
                    "application/x-mpegURL"
                )
            ),
            received.first()
        )
    }

    @Test
    fun bridge_ignores_malformed_and_oversized_input() {
        var calls = 0
        val bridge = NovaMediaBridge { calls++ }
        bridge.report("not json")
        bridge.report("{}")
        bridge.report("[]")
        bridge.report("x".repeat(40_000))
        assertEquals(0, calls)
    }

    @Test
    fun bridge_caps_number_of_reported_urls() {
        var reported: List<MediaObservation> = emptyList()
        val bridge = NovaMediaBridge { reported = it }
        val many = (0 until 120).joinToString(",") { "\"https://cdn.example.com/$it.mp4\"" }
        bridge.report("[$many]")
        assertEquals(50, reported.size)
        assertTrue(reported.all { it.url.startsWith("https://") })
    }

    /**
     * Source contract for the injected script's burst dedup (adoptable 3 of
     * docs/SNAPTUBE_SNIFFER_DECODE.md): SnapTube's native bridge guards
     * `downloadVideo(url)` with a 100 ms same-URL window, and NOVA folds the
     * same window into the page JS next to the seen-set. There is no JS
     * runtime on the unit-test classpath (adding one would be a new
     * dependency), so this pins the injected source itself: the `lastAt`
     * map, the 100 ms skip guard in post(), and the timestamp write on
     * every report.
     */
    @Test
    fun page_script_carries_the_100ms_burst_dedup_window() {
        val js = PageDetectionScript.JS

        assertTrue(js.contains("var lastAt = Object.create(null);"))
        // Before reporting: a same-URL observation inside the window is skipped.
        assertTrue(js.contains("if (evidence === '||GET' && !requestSignature && lastAt[abs] && now - lastAt[abs] < 100) return;"))
        // When reporting: the window is always re-armed.
        assertTrue(js.contains("lastAt[abs] = now;"))
        // Belt-and-suspenders stays belt-and-suspenders: the seen-set still
        // exists and still marks every reported URL.
        assertTrue(js.contains("var evidenceKey = abs + '\\n' + evidence + '\\n' + requestSignature + '\\n' + mediaTitle;"))
        assertTrue(js.contains("if (seen[evidenceKey]) return;"))
        assertTrue(js.contains("seen[evidenceKey] = true;"))
        assertTrue(js.contains("window.__novaMediaTitle ? window.__novaMediaTitle() : ''"))
        assertTrue(js.contains("if (mediaTitle) obj.p = mediaTitle;"))
        assertTrue(js.contains("if (total > 0) obj.n = total;"))
        assertTrue(js.contains("post(candidate, true, ct, null, replay, false, total);"))
        assertTrue(js.contains("kind: 'media-inventory'"))
        assertTrue(js.contains("kind: 'playback-start'"))
        assertTrue(js.contains("if (activePlayback) obj.a = true;"))
        assertTrue(js.contains("lastInventoryCount = -1;"))
    }

    /**
     * Source contract for the max-capacity layers. The JS has no runtime on
     * the unit-test classpath, so these anchors pin the behaviour that matters:
     * segment filtering, response-header sniffing, player-library hooks, the
     * resource-timing sweep, the MSE marker and the bridge-sized batches.
     */
    @Test
    fun page_script_carries_the_max_capacity_sniffer_layers() {
        val js = PageDetectionScript.JS

        // Transport fragments never become sheet rows.
        assertTrue(js.contains("var SEGMENT_EXT"))
        assertTrue(js.contains("function isSegmentUrl"))
        assertTrue(js.contains("if (isSegmentUrl(abs)) return;"))

        // Response headers make an extension-less endpoint a candidate.
        assertTrue(js.contains("function ctIsMedia"))
        assertTrue(js.contains("content-range"))
        assertTrue(js.contains("if (mime) obj.m = mime;"))
        assertTrue(js.contains("if (explicitType) obj.t = explicitType;"))
        assertTrue(js.contains("!ctIsManifest(ct) && total > 0 && total < 102400"))
        assertTrue(js.contains("window.NovaMediaPort && window.NovaMediaPort.postMessage"))
        assertTrue(js.contains("[data-video-src],[data-video-url],[data-src]"))

        // Player libraries that bypass fetch/XHR.
        assertTrue(js.contains("function hookPlayerLibraries"))
        assertTrue(js.contains("H.prototype.loadSource"))
        assertTrue(js.contains("S.Player.prototype.load"))
        assertTrue(js.contains("V.Player.prototype.src"))
        assertTrue(js.contains("!H.prototype.loadSource.__novaLoadSource"))
        assertTrue(js.contains("!S.Player.prototype.load.__novaLoad"))
        assertTrue(js.contains("!V.Player.prototype.src.__novaSrc"))

        // Late-start media and MSE/blob detection.
        assertTrue(js.contains("getEntriesByType('resource')"))
        assertTrue(js.contains("__novaMse"))
        assertTrue(js.contains("addSourceBuffer"))

        // Batches stay under the bridge's 32 KB cap (12 × 2 000 chars).
        assertTrue(js.contains("pending.splice(0, 12)"))
    }
}
