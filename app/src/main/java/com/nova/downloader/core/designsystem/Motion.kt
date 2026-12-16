package com.nova.downloader.core.designsystem

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * True when the platform asks the app to avoid motion.
 *
 * This is the single source of truth for "Remove animations" / transition scale
 * 0. [NovaTheme] provides it, so every screen and shared component can read the
 * same flag instead of re-reading [Settings.Global] locally. Static previews and
 * unit tests default to `false` (animations enabled).
 *
 * Consumers must degrade to an instant state change, not merely a faster one:
 * `snap()` for animation specs, `EnterTransition.None` for visibility, and a
 * populated final value for one-shot intros (the splash).
 */
val LocalReduceMotion = compositionLocalOf { false }

/** Shared motion durations, so the app has one vocabulary instead of magic ms. */
object NovaMotion {
    /** Chip/icon colour changes. */
    const val Fast: Int = 180

    /** Standard surface transition (colour fades, route slide). */
    const val Standard: Int = 220

    /** Progress and emphasis animations. */
    const val Emphasis: Int = 400

    /**
     * Reads the platform motion preference.
     *
     * "Remove animations" writes `0` to all three activity scales, but some OEM
     * builds only zero the animator scale, while the developer-options
     * transition toggle only zeroes the transition scale. Either signal is
     * treated as reduced motion. Failures fall back to animations enabled.
     */
    fun isReduceMotionEnabled(context: Context): Boolean {
        val resolver = context.contentResolver
        val transition = runCatching {
            Settings.Global.getFloat(
                resolver,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        val animator = runCatching {
            Settings.Global.getFloat(
                resolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        return transition == 0f || animator == 0f
    }
}

/**
 * Observes the platform motion preference while composed, so toggling
 * "Remove animations" takes effect without restarting the app.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduceMotion by remember(context) {
        mutableStateOf(NovaMotion.isReduceMotionEnabled(context))
    }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduceMotion = NovaMotion.isReduceMotionEnabled(context)
            }
        }
        val transitionUri =
            Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE)
        val animatorUri =
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        runCatching {
            resolver.registerContentObserver(transitionUri, false, observer)
            resolver.registerContentObserver(animatorUri, false, observer)
        }
        onDispose {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    return reduceMotion
}

/**
 * Provides [LocalReduceMotion] to the subtree. [NovaTheme] already wraps its
 * content, so screens normally read [LocalReduceMotion] directly.
 */
@Composable
fun NovaMotionProvider(content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        content = content
    )
}

/**
 * Picks a snap or a tween from the reduce-motion flag, preserving the caller's
 * animation type. Returned as [FiniteAnimationSpec] so it also fits
 * `animateContentSize` and other finite-only slots. Example:
 *
 * ```
 * val reduce = LocalReduceMotion.current
 * val spec = reduceAwareSpec<Color>(reduce, NovaMotion.Fast)
 * ```
 */
fun <T> reduceAwareSpec(
    reduceMotion: Boolean,
    durationMillis: Int,
    easing: Easing = FastOutSlowInEasing
): FiniteAnimationSpec<T> = if (reduceMotion) snap() else tween(durationMillis, easing = easing)
