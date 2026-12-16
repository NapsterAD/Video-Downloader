package com.nova.downloader.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaShimmerHighlight
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaWash
import com.nova.downloader.core.designsystem.novaTextSecondary
import kotlinx.coroutines.delay

/**
 * NOVA's shared motion vocabulary.
 *
 * The app is an Operate surface: motion explains feedback, state and
 * continuity. It is deliberately quiet — one authored "capture" sweep on the
 * Home grab action, plus short supporting transitions. Every animation here
 * degrades to an instant state change when the platform asks for reduced
 * motion.
 */

/**
 * Scales the element slightly while a finger is down without consuming the
 * pointer event, so the element's own clickable/scroll gesture still works.
 * Apply it to cards, rows and pills that already own a click action.
 */
@Composable
fun Modifier.novaPressScale(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f
): Modifier {
    val reduceMotion = LocalReduceMotion.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) pressedScale else 1f,
        animationSpec = tween(NovaMotion.Fast, easing = FastOutSlowInEasing),
        label = "novaPressScale"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial
                )
                pressed = true
                waitForUpOrCancellation()
                pressed = false
            }
        }
}

/**
 * One-shot fade-and-rise used for a surface's first appearance. Keep the
 * index small: this is an entrance, not page-load choreography.
 */
@Composable
fun NovaStaggeredReveal(
    modifier: Modifier = Modifier,
    index: Int = 0,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            delay((index.coerceIn(0, 6) * 40).toLong())
        }
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reduceMotion) {
            EnterTransition.None
        } else {
            fadeIn(
                animationSpec = tween(
                    NovaMotion.Standard,
                    easing = FastOutSlowInEasing
                )
            ) + slideInVertically(
                initialOffsetY = { it / 8 },
                animationSpec = tween(
                    NovaMotion.Standard,
                    easing = FastOutSlowInEasing
                )
            )
        },
        exit = ExitTransition.None
    ) {
        content()
    }
}

/**
 * Moving highlight for live progress fills. Only the fill itself carries the
 * shimmer, so the track stays calm. Reduced motion leaves a solid fill.
 */
@Composable
fun Modifier.novaShimmer(
    active: Boolean = true,
    highlight: Color = NovaShimmerHighlight
): Modifier {
    val reduceMotion = LocalReduceMotion.current
    if (!active || reduceMotion) return this
    val transition = rememberInfiniteTransition(label = "novaShimmer")
    val x by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "novaShimmerX"
    )
    return this.drawWithContent {
        drawContent()
        val band = size.width * 0.32f
        val center = size.width * x
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, highlight, Color.Transparent),
                start = Offset(center - band, 0f),
                end = Offset(center + band, size.height)
            )
        )
    }
}

/**
 * Percent readout that follows progress with the same easing as the bar.
 * [text] receives the rounded integer so callers keep their localized format.
 */
@Composable
fun NovaAnimatedPercent(
    progress: Float,
    text: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    val reduceMotion = LocalReduceMotion.current
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            tween(NovaMotion.Emphasis, easing = FastOutSlowInEasing)
        },
        label = "novaPercent"
    )
    Text(
        text = text((animated * 100).toInt()),
        modifier = modifier,
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * The focal motion of the Home grab action: a single warm band sweeps across
 * the search well when a link is submitted. [trigger] is an incrementing
 * counter; 0 means "never fired".
 */
@Composable
fun NovaCaptureSweep(
    trigger: Int,
    modifier: Modifier = Modifier,
    color: Color = novaPapaya()
) {
    val reduceMotion = LocalReduceMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger <= 0 || reduceMotion) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(620, easing = FastOutSlowInEasing)
        )
    }
    Canvas(modifier) {
        val p = progress.value
        if (p <= 0f || p >= 1f) return@Canvas
        val band = size.width * 0.34f
        val center = -band + (size.width + band * 2f) * p
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    color.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                start = Offset(center - band, 0f),
                end = Offset(center + band, size.height)
            )
        )
    }
}

/**
 * Slow, quiet ring behind the Vault lock. It communicates "secure and
 * waiting"; it is not a decorative loop on ordinary content. Reduced motion
 * removes it entirely.
 */
@Composable
fun NovaPulseRing(
    modifier: Modifier = Modifier,
    color: Color = novaPapaya(),
    ringWidth: Dp = 1.5.dp
) {
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) return
    val transition = rememberInfiniteTransition(label = "novaPulseRing")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "novaPulseRingValue"
    )
    Canvas(modifier) {
        val radius = size.minDimension * (0.28f + 0.22f * pulse)
        drawCircle(
            color = color.copy(alpha = 0.20f * (1f - pulse)),
            radius = radius,
            style = Stroke(width = ringWidth.toPx())
        )
    }
}

/** Geometric empty-state illustrations; no bitmap assets and no sketch style. */
enum class NovaEmptyArtKind {
    Downloads,
    Library,
    Search,
    Vault,
    VaultOpen,
    Error
}

/**
 * A crisp vector vignette built from the design-system palette. It fades and
 * scales in once, then rests; emptiness should feel composed, not animated.
 * [width]/[height] let a compact note reuse the same drawing at a smaller size.
 */
@Composable
fun NovaEmptyArt(
    kind: NovaEmptyArtKind,
    modifier: Modifier = Modifier,
    width: Dp = 148.dp,
    height: Dp = 112.dp
) {
    val reduceMotion = LocalReduceMotion.current
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(360, easing = FastOutSlowInEasing)
            )
        }
    }
    val accent = novaPapaya()
    val wash = novaPapayaWash()
    val clay = novaClayWell()
    val ink = novaTextSecondary()
    val card = novaCardPedestal()
    Canvas(
        modifier
            .size(width, height)
            .graphicsLayer {
                alpha = reveal.value
                val scale = 0.94f + 0.06f * reveal.value
                scaleX = scale
                scaleY = scale
            }
    ) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(
            width = 2.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        drawCircle(wash, radius = h * 0.42f, center = Offset(w / 2f, h / 2f))
        when (kind) {
            NovaEmptyArtKind.Downloads -> {
                val tray = Path().apply {
                    moveTo(w * 0.28f, h * 0.54f)
                    lineTo(w * 0.28f, h * 0.68f)
                    quadraticTo(w * 0.28f, h * 0.74f, w * 0.34f, h * 0.74f)
                    lineTo(w * 0.66f, h * 0.74f)
                    quadraticTo(w * 0.72f, h * 0.74f, w * 0.72f, h * 0.68f)
                    lineTo(w * 0.72f, h * 0.54f)
                }
                drawPath(tray, ink, style = stroke)
                drawLine(
                    accent,
                    Offset(w * 0.50f, h * 0.26f),
                    Offset(w * 0.50f, h * 0.56f),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    accent,
                    Offset(w * 0.42f, h * 0.48f),
                    Offset(w * 0.50f, h * 0.56f),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    accent,
                    Offset(w * 0.58f, h * 0.48f),
                    Offset(w * 0.50f, h * 0.56f),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.70f, h * 0.30f))
                drawCircle(clay, radius = 2.dp.toPx(), center = Offset(w * 0.30f, h * 0.38f))
            }

            NovaEmptyArtKind.Library -> {
                drawRoundRect(
                    color = wash,
                    topLeft = Offset(w * 0.34f, h * 0.24f),
                    size = Size(w * 0.34f, h * 0.42f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke
                )
                drawRoundRect(
                    color = clay,
                    topLeft = Offset(w * 0.29f, h * 0.31f),
                    size = Size(w * 0.34f, h * 0.42f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke
                )
                drawRoundRect(
                    color = card,
                    topLeft = Offset(w * 0.24f, h * 0.38f),
                    size = Size(w * 0.34f, h * 0.42f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke
                )
                val play = Path().apply {
                    moveTo(w * 0.37f, h * 0.50f)
                    lineTo(w * 0.37f, h * 0.66f)
                    lineTo(w * 0.50f, h * 0.58f)
                    close()
                }
                drawPath(play, accent)
                drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.70f, h * 0.30f))
            }

            NovaEmptyArtKind.Search -> {
                drawCircle(
                    color = ink,
                    radius = w * 0.17f,
                    center = Offset(w * 0.45f, h * 0.47f),
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawLine(
                    color = ink,
                    start = Offset(w * 0.57f, h * 0.59f),
                    end = Offset(w * 0.70f, h * 0.72f),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.70f, h * 0.30f))
                drawCircle(clay, radius = 2.dp.toPx(), center = Offset(w * 0.30f, h * 0.68f))
            }

            NovaEmptyArtKind.Vault -> {
                drawArc(
                    color = ink,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.38f, h * 0.27f),
                    size = Size(w * 0.24f, h * 0.30f),
                    style = stroke
                )
                drawRoundRect(
                    color = card,
                    topLeft = Offset(w * 0.34f, h * 0.45f),
                    size = Size(w * 0.32f, h * 0.28f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke
                )
                drawCircle(accent, radius = 3.2.dp.toPx(), center = Offset(w * 0.50f, h * 0.57f))
                drawLine(
                    color = accent,
                    start = Offset(w * 0.50f, h * 0.59f),
                    end = Offset(w * 0.50f, h * 0.65f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.70f, h * 0.30f))
            }

            NovaEmptyArtKind.VaultOpen -> {
                // Open shackle: the right leg stops above the body so the
                // unlocked vault never reads as a closed padlock.
                val shackle = Path().apply {
                    moveTo(w * 0.42f, h * 0.46f)
                    lineTo(w * 0.42f, h * 0.33f)
                    quadraticTo(w * 0.42f, h * 0.20f, w * 0.52f, h * 0.20f)
                    quadraticTo(w * 0.62f, h * 0.20f, w * 0.62f, h * 0.33f)
                    lineTo(w * 0.62f, h * 0.39f)
                }
                drawPath(shackle, ink, style = stroke)
                drawRoundRect(
                    color = card,
                    topLeft = Offset(w * 0.34f, h * 0.45f),
                    size = Size(w * 0.32f, h * 0.28f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke
                )
                drawCircle(accent, radius = 3.2.dp.toPx(), center = Offset(w * 0.50f, h * 0.57f))
                drawLine(
                    color = accent,
                    start = Offset(w * 0.50f, h * 0.59f),
                    end = Offset(w * 0.50f, h * 0.65f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(accent, radius = 3.dp.toPx(), center = Offset(w * 0.70f, h * 0.30f))
            }

            NovaEmptyArtKind.Error -> {
                drawRoundRect(
                    color = card,
                    topLeft = Offset(w * 0.32f, h * 0.28f),
                    size = Size(w * 0.36f, h * 0.44f),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = stroke
                )
                drawLine(
                    color = accent,
                    start = Offset(w * 0.50f, h * 0.39f),
                    end = Offset(w * 0.50f, h * 0.54f),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(accent, radius = 2.4.dp.toPx(), center = Offset(w * 0.50f, h * 0.62f))
                drawCircle(clay, radius = 2.dp.toPx(), center = Offset(w * 0.68f, h * 0.34f))
            }
        }
    }
}

/**
 * Compact illustrated note for a section that is empty inside an otherwise
 * populated screen (for example "nothing queued" under the Active tab). The
 * drawing is the same vector language as [NovaEmptyArt], sized down so it sits
 * in a clay well without pushing the next section off-screen.
 */
@Composable
fun NovaEmptyNote(
    kind: NovaEmptyArtKind,
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = novaClayWell(),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(NovaSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.md)
        ) {
            NovaEmptyArt(kind = kind, width = 84.dp, height = 64.dp)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = novaTextSecondary(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
