package com.nova.downloader.core.common

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Clears cookies, web storage, cache and history for the in-app browser. */
object BrowsingData {

    suspend fun clear(context: Context, webViews: Collection<WebView>): Boolean =
        withContext(Dispatchers.Main.immediate) {
            runCatching {
                val cookies = CookieManager.getInstance()
                suspendCancellableCoroutine { continuation ->
                    cookies.removeAllCookies { removed ->
                        if (continuation.isActive) continuation.resume(removed)
                    }
                }
                cookies.flush()
                WebStorage.getInstance().deleteAllData()
                WebViewDatabase.getInstance(context.applicationContext).apply {
                    // clearFormData() on WebViewDatabase is a deprecated no-op
                    // (API 26+); per-WebView form data is cleared below.
                    clearHttpAuthUsernamePassword()
                }
                webViews.forEach { view ->
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.clearHistory()
                    view.clearCache(true)
                    view.clearFormData()
                    view.removeJavascriptInterface("NovaMediaBridge")
                    view.destroy()
                }
                true
            }.getOrDefault(false)
        }

    /** Clears private-session cookies, storage and per-tab caches without destroying open tabs. */
    suspend fun clearPrivateSession(context: Context, webViews: Collection<WebView>): Boolean =
        withContext(Dispatchers.Main.immediate) {
            runCatching {
                val cookies = CookieManager.getInstance()
                suspendCancellableCoroutine { continuation ->
                    cookies.removeAllCookies { removed ->
                        if (continuation.isActive) continuation.resume(removed)
                    }
                }
                cookies.flush()
                WebStorage.getInstance().deleteAllData()
                WebViewDatabase.getInstance(context.applicationContext).clearHttpAuthUsernamePassword()
                webViews.forEach { view ->
                    view.clearHistory()
                    view.clearCache(true)
                    view.clearFormData()
                }
                true
            }.getOrDefault(false)
        }
}
