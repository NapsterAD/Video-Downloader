package com.nova.downloader.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * Keeps the current window out of screenshots and the recent-apps preview
 * while [enabled].
 *
 * Vault content and encrypted playback can be on screen at the same time
 * during a navigation transition. A plain add/clear pair would let the
 * outgoing screen clear the flag the incoming screen just set, so ownership
 * is reference-counted per window.
 */
@Composable
fun NovaSecureWindowEffect(enabled: Boolean = true) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        if (enabled && window != null) SecureWindowFlags.acquire(window)
        onDispose {
            if (enabled && window != null) SecureWindowFlags.release(window)
        }
    }
}

private object SecureWindowFlags {
    private class Entry(var holders: Int, val addedByUs: Boolean)

    private val entries = WeakHashMap<Window, Entry>()

    @Synchronized
    fun acquire(window: Window) {
        val existing = entries[window]
        if (existing != null) {
            existing.holders++
            return
        }
        val alreadySecure =
            window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        entries[window] = Entry(holders = 1, addedByUs = !alreadySecure)
        if (!alreadySecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Synchronized
    fun release(window: Window) {
        val entry = entries[window] ?: return
        entry.holders--
        if (entry.holders > 0) return
        entries.remove(window)
        if (entry.addedByUs) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
