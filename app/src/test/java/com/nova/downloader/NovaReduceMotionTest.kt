package com.nova.downloader

import android.provider.Settings
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.designsystem.reduceAwareSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The platform motion preference must have exactly one reading in the app:
 * [LocalReduceMotion], provided by [NovaTheme]. These tests pin the detection
 * rules and the spec helper so screens cannot silently drift back to their own
 * `Settings.Global` reads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NovaReduceMotionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val resolver
        get() = RuntimeEnvironment.getApplication().contentResolver

    @Test
    fun animationsEnabledByDefault() {
        assertFalse(NovaMotion.isReduceMotionEnabled(RuntimeEnvironment.getApplication()))
    }

    @Test
    fun transitionScaleZeroCountsAsReducedMotion() {
        Settings.Global.putFloat(
            resolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            0f
        )
        assertTrue(NovaMotion.isReduceMotionEnabled(RuntimeEnvironment.getApplication()))
    }

    @Test
    fun animatorScaleZeroCountsAsReducedMotion() {
        // Some OEM builds only zero the animator scale, so it must be honoured
        // even when the transition scale is untouched.
        Settings.Global.putFloat(
            resolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        assertTrue(NovaMotion.isReduceMotionEnabled(RuntimeEnvironment.getApplication()))
    }

    @Test
    fun themeProvidesTheFlagToItsSubtree() {
        var captured: Boolean? = null
        composeRule.setContent {
            NovaTheme(darkTheme = false) {
                captured = LocalReduceMotion.current
            }
        }
        composeRule.waitForIdle()
        assertEquals(false, captured)
    }

    @Test
    fun themePropagatesReducedMotion() {
        Settings.Global.putFloat(
            resolver,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            0f
        )
        var captured: Boolean? = null
        composeRule.setContent {
            NovaTheme(darkTheme = false) {
                captured = LocalReduceMotion.current
            }
        }
        composeRule.waitForIdle()
        assertEquals(true, captured)
    }

    @Test
    fun specsSnapWhenReducedAndTweenOtherwise() {
        assertTrue(reduceAwareSpec<Float>(true, NovaMotion.Standard) is SnapSpec)
        assertTrue(reduceAwareSpec<Float>(false, NovaMotion.Standard) is TweenSpec)
    }

    @Test
    fun defaultValueIsAnimationEnabled() {
        // Previews and bare compositions must not accidentally freeze motion.
        var captured: Boolean? = null
        composeRule.setContent {
            CaptureLocal { captured = it }
        }
        composeRule.waitForIdle()
        assertEquals(false, captured)
    }

    @Composable
    private fun CaptureLocal(onValue: (Boolean) -> Unit) {
        onValue(LocalReduceMotion.current)
    }
}
