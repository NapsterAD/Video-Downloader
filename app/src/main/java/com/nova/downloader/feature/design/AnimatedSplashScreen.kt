package com.nova.downloader.feature.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nova.downloader.R
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaBoneCanvas
import com.nova.downloader.core.designsystem.NovaOnAccent
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaPapayaFill
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * NOVA's cold-start intro, adapted from the approved Splash Studio v2 motion
 * spec without importing its studio chrome:
 *
 * 1. Full-bleed lime canvas + a breathing hairline ring.
 * 2. "NOVA" reveals letter by letter in the ink colour.
 * 3. A black ribbon rises from the bottom with a lime arrow orb.
 * 4. The ribbon expands into a full-bleed curtain while the wordmark flies to
 *    the top-left and lands exactly on the Home header slot; the curtain
 *    dissolves into the main screen.
 *
 * The intro lasts 2.05 s (the studio's post-splash Home micro-motions are
 * intentionally not included). With "Remove animations" enabled the app goes
 * straight to the main screen so motion-sensitive users never see a frame.
 */
@Composable
fun AnimatedSplashScreen(onFinished: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }
    val timeline = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        timeline.animateTo(
            targetValue = SplashTimelineSeconds,
            animationSpec = tween(SplashTimelineMillis, easing = LinearEasing)
        )
        onFinished()
    }
    SplashChoreography(seconds = timeline.value)
}

private const val SplashTimelineMillis = 2_050
private const val SplashTimelineSeconds = 2.05f
private const val RibbonStartSeconds = 0.60f
private const val RibbonLandedSeconds = 1.05f
private const val OrbExitSeconds = 1.42f
private const val HomeHandoffSeconds = 1.80f
private const val WordmarkDockSeconds = 1.65f
private const val WordmarkCurtainSeconds = 1.53f
private const val WordmarkHandoffInkSeconds = 1.92f
private const val StatusBarCoverSeconds = 1.48f
private const val StatusBarRevealSeconds = 1.92f

private val EmphDecel = CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.00f)
private val KineticShoot = CubicBezierEasing(0.32f, 0.02f, 0.14f, 1.00f)
private val OutExpo = CubicBezierEasing(0.16f, 1.00f, 0.30f, 1.00f)

@Composable
private fun SplashChoreography(seconds: Float) {
    val density = LocalDensity.current
    val appName = stringResource(R.string.app_name)
    val themeInk = novaPrimaryInk()
    val homeStyle = MaterialTheme.typography.headlineLarge.copy(
        letterSpacing = (-0.64).sp
    )
    // The splash wordmark is a brand mark, not body copy: keep it at a fixed
    // 44dp so a 200% font scale cannot push it into the ribbon strip. The dock
    // still scales it to whatever width the (scaled) Home header uses.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.01f)
    val splashStyle = homeStyle.copy(
        fontSize = (44f / fontScale).sp,
        lineHeight = (52f / fontScale).sp,
        letterSpacing = 0.sp
    )
    val measurer = rememberTextMeasurer()
    val homeWidthPx = remember(measurer, appName, homeStyle) {
        measurer.measure(AnnotatedString(appName), homeStyle).size.width
    }
    val wordmarkInk by animateColorAsState(
        targetValue = when {
            // Ink reads on the lime canvas.
            seconds < WordmarkCurtainSeconds -> NovaOnAccent
            // The dark curtain now sits behind the wordmark; keep it visible
            // until the Home surface starts showing through.
            seconds < WordmarkHandoffInkSeconds -> NovaBoneCanvas
            // Match the real Home header as the curtain dissolves.
            else -> themeInk
        },
        animationSpec = tween(70),
        label = "splashWordmarkInk"
    )

    val p2 = EmphDecel.transform(
        invLerp(RibbonStartSeconds, RibbonLandedSeconds, seconds)
    )
    val p3 = KineticShoot.transform(
        invLerp(RibbonLandedSeconds, OrbExitSeconds, seconds)
    )
    val p4 = OutExpo.transform(
        invLerp(OrbExitSeconds, HomeHandoffSeconds, seconds)
    )
    val statusTopPx = WindowInsets.statusBars.getTop(density)

    // The curtain paints over the system bars before Home returns. Flip the
    // icon appearance so the clock, battery and nav glyphs stay readable, then
    // restore the app theme's appearance as the curtain dissolves.
    val context = LocalContext.current
    val darkTheme = LocalNovaDarkTheme.current
    // The splash has its own two backdrops, so the system icons cannot simply
    // follow the app theme: dark icons on lime, light icons on the curtain,
    // then the app theme once Home shows through.
    val chromePhase = when {
        seconds < StatusBarCoverSeconds -> 0
        seconds < StatusBarRevealSeconds -> 1
        else -> 2
    }
    DisposableEffect(context, darkTheme) {
        val window = context.findActivity()?.window
        val bars = window?.let {
            WindowCompat.getInsetsController(it, it.decorView)
        }
        @Suppress("DEPRECATION")
        val previousNavColor = window?.navigationBarColor
        val previousNavContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window?.isNavigationBarContrastEnforced
        } else {
            null
        }
        onDispose {
            bars?.isAppearanceLightStatusBars = !darkTheme
            bars?.isAppearanceLightNavigationBars = !darkTheme
            if (window != null && previousNavColor != null) {
                @Suppress("DEPRECATION")
                window.navigationBarColor = previousNavColor
            }
            if (window != null && previousNavContrast != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            ) {
                window.isNavigationBarContrastEnforced = previousNavContrast
            }
        }
    }
    // MainActivity re-asserts the app-theme appearance when settings emit, so
    // the splash re-applies its own phase on every frame it renders. The nav
    // bar goes transparent for the intro so its system scrim does not show as
    // a bone strip under the lime canvas or the dark curtain.
    SideEffect {
        val window = context.findActivity()?.window ?: return@SideEffect
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val lightIcons = when (chromePhase) {
            0 -> true
            1 -> false
            else -> !darkTheme
        }
        if (bars.isAppearanceLightStatusBars != lightIcons) {
            bars.isAppearanceLightStatusBars = lightIcons
        }
        if (bars.isAppearanceLightNavigationBars != lightIcons) {
            bars.isAppearanceLightNavigationBars = lightIcons
        }
        @Suppress("DEPRECATION")
        if (window.navigationBarColor != android.graphics.Color.TRANSPARENT) {
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            window.isNavigationBarContrastEnforced
        ) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            // The intro owns the screen: swallow touches so an impatient tap
            // cannot activate a control on the Home screen underneath.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                            .changes
                            .forEach { it.consume() }
                    }
                }
            }
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val containerWidth = maxWidth
        var wordmarkWidth by remember { mutableIntStateOf(0) }
        var wordmarkHeight by remember { mutableIntStateOf(0) }

        if (seconds < HomeHandoffSeconds) {
            Box(Modifier.fillMaxSize().background(novaPapayaFill()))
        }

        if (seconds < RibbonLandedSeconds) {
            val ringPulse = 1f + sin(seconds * PI.toFloat() * 3.2f) * 0.08f
            val ringFade = (1f - invLerp(0.55f, 0.85f, seconds)) * 0.75f
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(148.dp)
                    .graphicsLayer {
                        scaleX = ringPulse
                        scaleY = ringPulse
                        alpha = ringFade
                    }
                    .border(1.dp, NovaOnAccent.copy(alpha = 0.20f), CircleShape)
            )
        }

        val stripWidth = maxWidth * 0.30f
        val baseSide = (maxWidth - stripWidth) / 2f
        val leadY = when {
            seconds < RibbonLandedSeconds ->
                lerpDp(maxHeight + 14.dp, maxHeight * 0.62f, p2)
            else -> lerpDp(maxHeight * 0.62f, (-110).dp, p3)
        }

        if (seconds >= RibbonStartSeconds && seconds < SplashTimelineSeconds) {
            val ribbonTop = if (seconds < OrbExitSeconds) {
                if (leadY > 0.dp) leadY else 0.dp
            } else {
                0.dp
            }
            val side = lerpDp(baseSide, 0.dp, p4)
            val ribbonWidth = (maxWidth - side * 2f).coerceAtLeast(0.dp)
            val ribbonHeight = (maxHeight - ribbonTop).coerceAtLeast(0.dp)
            val capBase = if (leadY > 0.dp) {
                54.dp
            } else {
                (54.dp * (1f + leadY.value / 50f)).coerceAtLeast(0.dp)
            }
            val cap = if (seconds < OrbExitSeconds) {
                capBase
            } else {
                (54.dp * (1f - p4)).coerceAtLeast(0.dp)
            }
            val dissolve = invLerp(HomeHandoffSeconds, HomeHandoffSeconds + 0.24f, seconds)
            val shape = RoundedCornerShape(topStart = cap, topEnd = cap)
            Box(
                Modifier
                    .offset(x = side, y = ribbonTop)
                    .width(ribbonWidth)
                    .height(ribbonHeight)
                    .graphicsLayer {
                        alpha = 1f - dissolve
                        val settle = 1f + 0.035f * dissolve
                        scaleX = settle
                        scaleY = settle
                    }
                    .clip(shape)
                    .background(NovaOnAccent)
            ) {
                if (seconds >= OrbExitSeconds && seconds <= HomeHandoffSeconds + 0.08f) {
                    val sheenP = invLerp(OrbExitSeconds, HomeHandoffSeconds, seconds)
                    val sheenAlpha = sin(sheenP * PI.toFloat())
                    val sheenBrush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.5f to Color.White.copy(alpha = 0.22f),
                        1f to Color.Transparent
                    )
                    val sheenModifier = Modifier
                        .fillMaxHeight()
                        .width(containerWidth * 0.9f)
                        .offset(
                            x = lerpDp(-containerWidth * 0.5f, containerWidth * 1.05f, sheenP)
                        )
                        .graphicsLayer { alpha = sheenAlpha }
                        .background(sheenBrush)
                    Box(sheenModifier)
                }
            }
        }

        if (seconds >= RibbonStartSeconds + 0.02f && seconds < OrbExitSeconds) {
            val orbIn = EmphDecel.transform(
                invLerp(RibbonStartSeconds + 0.02f, RibbonStartSeconds + 0.16f, seconds)
            )
            val stretchBell = sin(p3 * PI.toFloat())
            val orbScaleX = lerp(0.75f, 1f, orbIn) * (1f - 0.09f * stretchBell)
            val orbScaleY = lerp(0.75f, 1f, orbIn) * (1f + 0.16f * stretchBell)
            val flip = EmphDecel.transform(invLerp(0.45f, 0.90f, p3))
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = leadY + 14.dp)
                    .size(76.dp)
                    .graphicsLayer {
                        alpha = orbIn
                        scaleX = orbScaleX
                        scaleY = orbScaleY
                    }
                    .clip(CircleShape)
                    .background(novaPapayaFill()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = NovaOnAccent,
                    modifier = Modifier
                        .size(32.dp)
                        .graphicsLayer { rotationZ = flip * 180f }
                )
            }
        }

        if (seconds < HomeHandoffSeconds) {
            val dockP = EmphDecel.transform(
                invLerp(RibbonLandedSeconds, WordmarkDockSeconds, seconds)
            )
            val arc = sin(dockP * PI.toFloat())
            val startX = (widthPx - wordmarkWidth) / 2f
            // Sit the wordmark at the exact centre of the 148dp breathing ring;
            // the earlier 0.46h offset read as "above the circle".
            val startY = heightPx * 0.5f - wordmarkHeight / 2f
            val endX = with(density) { 20.dp.toPx() }
            val endY = statusTopPx + with(density) { 12.dp.toPx() }
            val wx = lerp(startX, endX, dockP) - arc * with(density) { 18.dp.toPx() }
            val wy = lerp(startY, endY, dockP) - arc * with(density) { 24.dp.toPx() }
            val endScale = if (wordmarkWidth > 0 && homeWidthPx > 0) {
                homeWidthPx.toFloat() / wordmarkWidth
            } else {
                1f
            }
            val wordmarkScale = lerp(1f, endScale, dockP)
            Row(
                Modifier
                    .offset { IntOffset(wx.roundToInt(), wy.roundToInt()) }
                    .graphicsLayer {
                        scaleX = wordmarkScale
                        scaleY = wordmarkScale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .onSizeChanged {
                        wordmarkWidth = it.width
                        wordmarkHeight = it.height
                    }
                    .semantics(mergeDescendants = true) {
                        contentDescription = appName
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                appName.forEachIndexed { index, letter ->
                    val letterP = EmphDecel.transform(
                        invLerp(index * 0.035f, index * 0.035f + 0.24f, seconds)
                    )
                    Text(
                        text = letter.toString(),
                        style = splashStyle,
                        color = wordmarkInk,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer {
                            alpha = letterP
                            translationY = (1f - letterP) * 36.dp.toPx()
                        }
                    )
                }
            }
        }
    }
}

private fun invLerp(start: Float, end: Float, value: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    return ((value - start) / (end - start)).coerceIn(0f, 1f)
}

private fun lerp(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private fun lerpDp(start: Dp, end: Dp, fraction: Float): Dp =
    (start.value + (end.value - start.value) * fraction).dp

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
