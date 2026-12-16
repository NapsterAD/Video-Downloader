package com.nova.downloader.engine.browser

import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-wide Service Worker request observer. WebView owns one global
 * controller, so the browser screen registers a short-lived listener while it
 * is composed; installation happens in Application.onCreate before any page
 * can activate a worker.
 */
object ServiceWorkerSniffer {
    data class Event(
        val url: String,
        val method: String,
        val headers: Map<String, String>
    )

    fun interface Listener {
        /** Return true to replace this worker subresource with an empty response. */
        fun onRequest(event: Event): Boolean
    }

    private val installed = AtomicBoolean(false)
    private val listener = AtomicReference<Listener?>(null)

    fun install() {
        if (!installed.compareAndSet(false, true)) return
        runCatching {
            ServiceWorkerController.getInstance().setServiceWorkerClient(
                object : ServiceWorkerClient() {
                    override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url?.toString().orEmpty()
                        if (url.isBlank()) return null
                        val block = listener.get()?.onRequest(
                            Event(url, request.method, request.requestHeaders)
                        ) == true
                        return if (block) {
                            WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                ByteArrayInputStream(ByteArray(0))
                            )
                        } else {
                            null
                        }
                    }
                }
            )
        }.onFailure { installed.set(false) }
    }

    fun register(value: Listener?) {
        listener.set(value)
    }
}
