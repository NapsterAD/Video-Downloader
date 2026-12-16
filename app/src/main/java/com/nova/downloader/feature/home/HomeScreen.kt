package com.nova.downloader.feature.home

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.common.RecognizedSource
import com.nova.downloader.core.common.SourceHostRecognition
import com.nova.downloader.core.designsystem.components.NovaBadge
import com.nova.downloader.navigation.clipboardUrl
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaMotion
import com.nova.downloader.core.designsystem.NovaNightInk
import com.nova.downloader.core.designsystem.NovaObsidian
import com.nova.downloader.core.designsystem.NovaSerifDisplayLarge
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaStatMetricSmall
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.designsystem.components.NovaAnimatedPercent
import com.nova.downloader.core.designsystem.components.NovaCaptureSweep
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaProgressBar
import com.nova.downloader.core.designsystem.components.NovaStaggeredReveal
import com.nova.downloader.core.designsystem.components.NovaStatusColor
import com.nova.downloader.core.designsystem.components.NovaThumbnail
import com.nova.downloader.core.designsystem.components.novaStatusInk
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.novaPressScale
import com.nova.downloader.core.designsystem.components.novaSectionHeadingStyle
import com.nova.downloader.core.designsystem.components.novaShimmer
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.novaTextTertiary
import com.nova.downloader.core.designsystem.novaThumbContainer
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.feature.downloads.rememberTaskSpeeds

/**
 * Home is deliberately a single, grab-first surface: wordmark, the empty-state
 * promise, the search well, the clipboard cue, and — only while a transfer is
 * actually running — one live download card. No recent-media rail, no sites
 * grid, no storage widgets; the user asked for exactly this screen.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    /** The search well is the grab surface: paste a link → download directly. */
    onGrabLink: (String) -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Incrementing counter for the one authored Home motion: a warm capture
    // sweep across the search well when a link is submitted. 0 means "never".
    var captureTick by remember { mutableIntStateOf(0) }
    // Focus drives the hero collapse: while the user is typing, the art and
    // copy step aside so the well stays above the keyboard.
    var searchFocused by remember { mutableStateOf(false) }
    // Collapse only while the keyboard is actually up. A field can keep focus
    // after the IME is dismissed (submit, back gesture); keying the collapse
    // to focus alone would strand the hero in its compact position.
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val typing = searchFocused && imeVisible
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The same smoothed per-task speed the Downloads dashboard uses. Home's
    // card had a hardcoded dash where this metric belongs.
    val speeds = rememberTaskSpeeds(state.active)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var clipboardSource by remember { mutableStateOf<RecognizedSource?>(null) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context) {
        clipboardSource = clipboardUrl(context)?.let(SourceHostRecognition::recognize)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                clipboardSource = clipboardUrl(context)?.let(SourceHostRecognition::recognize)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val typedSource = remember(query) { SourceHostRecognition.recognize(query) }

    // Both the IME "Search" key and the lime grab button submit through
    // here, so the keyboard and focus always leave together with the grab.
    // The delayed fallback matters: Gboard can re-show the IME right after it
    // delivers the search action, so one immediate hide is not always enough.
    fun dismissInput() {
        searchFocused = false
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        view.postDelayed({
            keyboard?.hide()
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(view.windowToken, 0)
            }
        }, 120)
    }

    fun submitQuery() {
        if (query.isNotBlank()) {
            captureTick += 1
            onGrabLink(query)
            // The grab banner / options sheet is the feedback; the field
            // resets so the next paste starts clean.
            query = ""
            dismissInput()
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            // Edge-to-edge means the window no longer resizes for the IME:
            // inset the content ourselves so the focused well is never buried.
            .imePadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = NovaSpacing.screenMargin,
                end = NovaSpacing.screenMargin,
                top = NovaSpacing.md,
                bottom = NovaSpacing.bottomBarClearance
            ),
            verticalArrangement = Arrangement.spacedBy(NovaSpacing.lg)
        ) {
            item(key = "header") { HomeHeader() }

            item(key = "grab-panel") {
                HomeGrabPanel(
                    query = query,
                    onValueChange = { query = it },
                    onSubmit = { submitQuery() },
                    hint = homeSearchHint(),
                    captureTrigger = captureTick,
                    onFocusChange = { searchFocused = it },
                    showHero = !typing && state.active.isEmpty()
                )
            }

            item(key = "clipboard-hint") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
                ) {
                    if (typedSource != null) {
                        Box(Modifier.testTag("home-source-badge")) {
                            NovaBadge(
                                text = stringResource(
                                    R.string.home_source_detected,
                                    stringResource(typedSource.labelRes)
                                )
                            )
                        }
                    }
                    AnimatedVisibility(visible = !typing, enter = heroEnter(), exit = heroExit()) {
                        ClipboardHint(clipboardSource = clipboardSource)
                    }
                }
            }

            if (state.active.isNotEmpty()) {
                item(key = "active-download") {
                    NovaStaggeredReveal(index = 1) {
                        Column {
                            HomeSectionTitle(
                                text = stringResource(R.string.home_active_section),
                                trailing = if (state.active.size > 1) {
                                    stringResource(R.string.home_active_more, state.active.size - 1)
                                } else if (state.queued > 0) {
                                    stringResource(R.string.home_queued_count, state.queued)
                                } else null
                            )
                            Spacer(Modifier.height(NovaSpacing.sm))
                            ActiveDownloadCard(
                                task = state.active.first(),
                                speed = speeds[state.active.first().id] ?: 0f,
                                onClick = onOpenDownloads
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun heroEnter(): EnterTransition {
    return if (LocalReduceMotion.current) {
        EnterTransition.None
    } else {
        fadeIn(tween(NovaMotion.Fast)) +
            expandVertically(tween(NovaMotion.Standard), expandFrom = Alignment.Top)
    }
}

@Composable
private fun heroExit(): ExitTransition {
    return if (LocalReduceMotion.current) {
        ExitTransition.None
    } else {
        fadeOut(tween(NovaMotion.Fast)) +
            shrinkVertically(tween(NovaMotion.Standard), shrinkTowards = Alignment.Top)
    }
}

/** Bold NOVA wordmark over a one-line subtitle. Settings lives in the bar. */
@Composable
private fun HomeHeader() {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(
                letterSpacing = (-0.64).sp
            ),
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(NovaSpacing.xs))
        Text(
            text = stringResource(R.string.home_brand_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = novaTextSecondary(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** At 200% the full hint ellipsizes into "Search or past…"; a shorter one
 *  still says what the well does without a meaningless cut. */
@Composable
private fun homeSearchHint(): String {
    val largeText = LocalDensity.current.fontScale > 1.5f
    return stringResource(
        if (largeText) R.string.p2fix_home_search_hint_large else R.string.p2fix_home_search_hint
    )
}

/**
 * The signature lime grab panel: one acid-lime field, black editorial copy and
 * a black-outlined URL pill with a black circular go action. The hero copy
 * collapses while the user types or a transfer is live, leaving a compact lime
 * grab bar; the panel itself never disappears, so the screen keeps its one
 * bold move in every state.
 */
@Composable
private fun HomeGrabPanel(
    query: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    hint: String,
    captureTrigger: Int,
    onFocusChange: (Boolean) -> Unit,
    showHero: Boolean
) {
    NovaStaggeredReveal(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = novaPapayaFill(),
            contentColor = novaPapayaInk()
        ) {
            Column(Modifier.padding(NovaSpacing.modulePadding)) {
                AnimatedVisibility(
                    visible = showHero,
                    enter = heroEnter(),
                    exit = heroExit()
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.home_hero_title),
                            style = NovaSerifDisplayLarge,
                            color = novaPapayaInk(),
                            textAlign = TextAlign.Start,
                            // The promise needs a third line at 200% instead of
                            // ending in "Ready to…"; normal text fits two.
                            maxLines = if (LocalDensity.current.fontScale > 1.5f) 3 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(NovaSpacing.xs))
                        Text(
                            text = stringResource(R.string.home_hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            // 80% on-accent ink still clears AA on lime; the
                            // subtitle recedes without becoming a second colour.
                            color = novaPapayaInk().copy(alpha = 0.80f),
                            textAlign = TextAlign.Start,
                            maxLines = if (LocalDensity.current.fontScale > 1.5f) 3 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(NovaSpacing.lg))
                    }
                }
                HomeSearchWell(
                    value = query,
                    onValueChange = onValueChange,
                    onSubmit = onSubmit,
                    hint = hint,
                    captureTrigger = captureTrigger,
                    onFocusChange = onFocusChange,
                    onLime = true,
                    trailing = { GrabCircleButton(onClick = onSubmit, onLime = true) }
                )
            }
        }
    }
}

@Composable
private fun ClipboardHint(clipboardSource: RecognizedSource? = null) {
    // The 5dp dot only reads as a bullet on one line; once the cue wraps it
    // would sit detached to the left, so large text drops the dot.
    val largeText = LocalDensity.current.fontScale > 1.5f
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
    ) {
        if (clipboardSource != null) {
            Box(Modifier.testTag("home-clipboard-source-badge")) {
                NovaBadge(
                    text = stringResource(
                        R.string.home_source_clipboard_tag,
                        stringResource(clipboardSource.labelRes)
                    )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            if (!largeText) {
                Box(
                    Modifier
                        .size(4.dp)
                        .background(novaTextSecondary(), CircleShape)
                )
                Spacer(Modifier.width(NovaSpacing.xs))
            }
            Text(
                text = stringResource(R.string.home_clipboard_hint),
                style = MaterialTheme.typography.labelSmall,
                color = novaTextSecondary(),
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Section heading with an optional quiet trailing metric. */
@Composable
private fun HomeSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = novaSectionHeadingStyle(),
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(NovaSpacing.sm))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = novaAccentText(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Clay search well (kit input field): 56dp pill, warm-clay container with the
 * lime cursor. The IME "Search" key calls [onSubmit], and the owner of the
 * well clears focus and hides the keyboard once the grab is accepted.
 */
@Composable
private fun HomeSearchWell(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    hint: String,
    captureTrigger: Int = 0,
    onFocusChange: (Boolean) -> Unit = {},
    onLime: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    // Quiet clay well on paper; a black-framed well when the well sits on the
    // lime grab panel. The lime variant keeps the field inside the panel
    // instead of introducing a second surface.
    val idleBorder = if (onLime) novaPapayaInk().copy(alpha = 0.55f) else Color.Transparent
    // Focus is a state change, not a decoration: the ring darkens while the
    // field owns the keyboard. The clay variant uses the theme's AA accent;
    // the lime variant uses full on-accent black, which is the highest
    // contrast available on the fill (WCAG 1.4.11).
    val focusAccent = if (onLime) novaPapayaInk() else novaAccentText()
    val contentInk = if (onLime) novaPapayaInk() else novaPrimaryInk()
    val mutedInk = if (onLime) novaPapayaInk().copy(alpha = 0.72f) else novaTextSecondary()
    val reduceMotion = LocalReduceMotion.current
    val borderColor by animateColorAsState(
        targetValue = if (focused) focusAccent else idleBorder,
        animationSpec = reduceAwareSpec(reduceMotion, NovaMotion.Fast),
        label = "searchWellBorder"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Text-bearing well: grow with scaled text instead of clipping it.
            .heightIn(min = 56.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            color = if (onLime) Color.Transparent else novaClayWell(),
            border = BorderStroke(if (focused) 2.dp else 1.dp, borderColor)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodyMedium,
                            // The hint is the field's only visible label, so it
                            // must meet 4.5:1, not the decorative tertiary tone.
                            color = mutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = mutedInk,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    // Submitting from the IME goes through the same path as the
                    // circular button: grab, clear focus, hide the keyboard.
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = if (onLime) novaPapayaInk() else novaPapaya()
                    ),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = contentInk
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = NovaSpacing.xs)
                        .onFocusChanged {
                            focused = it.isFocused
                            onFocusChange(it.isFocused)
                        }
                )
                if (trailing != null) {
                    Row(
                        modifier = Modifier.padding(end = NovaSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) { trailing() }
                }
            }
        }
        // The one authored "capture" moment: a warm band crosses the well
        // once per submitted link. It is an overlay so it never blocks the
        // text field or the grab button.
        NovaCaptureSweep(
            trigger = captureTrigger,
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
        )
    }
}

/**
 * Submit action attached to the search well (48dp touch target). On paper it
 * is a lime dot; on the lime grab panel it inverts to a black dot with a lime
 * arrow, so the panel keeps a single accent field instead of a lime-on-lime
 * edge.
 */
@Composable
private fun GrabCircleButton(onClick: () -> Unit, onLime: Boolean = false) {
    val fill = if (onLime) novaPapayaInk() else novaPapayaFill()
    val ink = if (onLime) novaPapayaFill() else novaPapayaInk()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = fill,
        // AA pair in both directions: on-accent ink on lime, lime on ink.
        contentColor = ink,
        modifier = Modifier
            .size(48.dp)
            .novaPressScale(pressedScale = 0.92f)
            // Accent glow only on paper; the inverted dot sits flat on lime.
            .shadow(
                elevation = if (onLime) 0.dp else 6.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = novaPapayaFill().copy(alpha = 0.35f),
                spotColor = novaPapayaFill().copy(alpha = 0.35f)
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.design_grab_action),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Real active transfer: honest bytes/progress/destination and live speed. */
@Composable
private fun ActiveDownloadCard(task: DownloadTask, speed: Float, onClick: () -> Unit) {
    val statusColor = NovaStatusColor(task.status)
    val statusInk = novaStatusInk(statusColor)
    val context = LocalContext.current
    // Same derivation as the Downloads transfer card: only show an ETA once
    // the smoothed sample is meaningful and a total length is known.
    val etaText = if (speed > 1024f && task.totalBytes > task.downloadedBytes) {
        NovaFormatters.remainingTime(
            ((task.totalBytes - task.downloadedBytes) / speed).toLong().coerceAtLeast(0L),
            context
        )
    } else {
        ""
    }
    val speedText = if (speed > 0f) NovaFormatters.speed(speed.toLong()) else ""
    NovaGhostCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .novaPressScale()
    ) {
        Column(Modifier.padding(NovaSpacing.modulePadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NovaThumbnail(
                    tint = novaThumbContainer(task.id),
                    icon = Icons.Rounded.FileDownload,
                    iconTint = statusInk,
                    size = 48.dp,
                    radius = 16.dp
                )
                Spacer(Modifier.width(NovaSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task.quality.ifBlank {
                            if (task.totalBytes > 0L) NovaFormatters.bytes(task.totalBytes)
                            else stringResource(R.string.download_size_unknown)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = novaPrimaryInk(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.design_active_destination, task.destinationPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Percent only with a known total length: progress is pinned
                // to 0 while the bytes flow when totalBytes is unknown, so the
                // number would lie.
                if (task.totalBytes > 0L) {
                    Spacer(Modifier.width(NovaSpacing.sm))
                    NovaAnimatedPercent(
                        progress = task.progress,
                        text = { stringResource(R.string.progress_percent, it) },
                        style = NovaStatMetricSmall,
                        color = statusInk
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            NovaProgressBar(
                progress = task.progress,
                // Thin rail: the darkened ink stays visible on the light track
                // (raw lime on clay is only ~1.1:1); dark mode passes lime through.
                color = statusInk,
                modifier = Modifier.novaShimmer(active = task.isActive)
            )
            Spacer(Modifier.height(NovaSpacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bytesLabel = if (task.totalBytes > 0L) {
                    stringResource(
                        R.string.download_details_progress_of,
                        NovaFormatters.bytes(task.downloadedBytes),
                        NovaFormatters.bytes(task.totalBytes)
                    )
                } else {
                    NovaFormatters.bytes(task.downloadedBytes)
                }
                Text(
                    text = bytesLabel,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = novaTextSecondary(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(NovaSpacing.sm))
                Text(
                    // Speed is the live signal; the dash only survives until
                    // the first tracker sample lands (or while paused/queued).
                    text = when {
                        speedText.isNotBlank() && etaText.isNotBlank() ->
                            stringResource(R.string.download_meta_join, speedText, etaText)
                        speedText.isNotBlank() -> speedText
                        else -> stringResource(R.string.design_peak_speed_unknown)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = novaAccentText(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** All surfaces read shared novaPrimaryInk(). */
