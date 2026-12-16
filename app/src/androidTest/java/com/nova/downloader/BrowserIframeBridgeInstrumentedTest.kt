package com.nova.downloader

import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nova.downloader.engine.extraction.BrowserMediaEvent
import com.nova.downloader.engine.extraction.NovaMediaBridge
import com.nova.downloader.engine.extraction.PageDetectionScript
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserIframeBridgeInstrumentedTest {

    @Test
    fun documentStartHook_reportsDistinctFrameInventories() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val events = CopyOnWriteArrayList<BrowserMediaEvent.Inventory>()
        val latch = CountDownLatch(2)
        lateinit var webView: WebView

        instrumentation.runOnMainSync {
            webView = WebView(instrumentation.targetContext).apply {
                settings.javaScriptEnabled = true
                addJavascriptInterface(
                    NovaMediaBridge(
                        onBrowserMediaEvent = { event ->
                            if (event is BrowserMediaEvent.Inventory && event.count > 0) {
                                events += event
                                latch.countDown()
                            }
                        },
                        onMedia = {}
                    ),
                    "NovaMediaBridge"
                )
                WebViewCompat.addDocumentStartJavaScript(this, PageDetectionScript.JS, setOf("*"))
                loadDataWithBaseURL(
                    "https://fixture.test/",
                    """
                    <html><body>
                      <video src="https://cdn.test/a.mp4"></video>
                      <iframe srcdoc='<video src="https://cdn.test/b.mp4"></video>'></iframe>
                    </body></html>
                    """.trimIndent(),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        }

        assertTrue("main document and iframe should both report", latch.await(10, TimeUnit.SECONDS))
        assertTrue(events.map { it.frameId }.distinct().size >= 2)
        assertTrue(events.sumOf { it.count } >= 2)

        instrumentation.runOnMainSync { webView.destroy() }
    }
}
