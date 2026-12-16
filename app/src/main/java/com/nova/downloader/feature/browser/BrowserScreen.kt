package com.nova.downloader.feature.browser

import android.content.Context
import android.content.ComponentCallbacks2
import android.content.Intent
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Facebook
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.R
import com.nova.downloader.core.common.NovaFormatters
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.engine.extraction.MediaNames
import com.nova.downloader.core.designsystem.LocalNovaDarkTheme
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.NovaWarmShadowSoft
import com.nova.downloader.core.designsystem.NovaWarmShadowTight
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaEditorialHeader
import com.nova.downloader.core.designsystem.components.NovaGhostCard
import com.nova.downloader.core.designsystem.components.NovaMicroCaptionText
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.novaAccentText
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaClayWell
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaObsidian
import com.nova.downloader.core.designsystem.novaOnObsidian
import com.nova.downloader.core.designsystem.novaPapaya
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaPapayaInk
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.novaTextTertiary
import com.nova.downloader.core.model.Bookmark
import com.nova.downloader.core.model.MediaCandidate
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.core.model.Shortcut
import com.nova.downloader.engine.browser.AdBlocker
import com.nova.downloader.engine.browser.MediaSniffer
import com.nova.downloader.engine.browser.ServiceWorkerSniffer
import com.nova.downloader.engine.extraction.NovaMediaBridge
import com.nova.downloader.engine.extraction.PageDetectionScript
import com.nova.downloader.core.common.BrowserRequestHeaders
import android.net.Uri
import android.util.Log
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nova.downloader.BuildConfig
import com.nova.downloader.feature.download.RemoteThumbnail
import com.nova.downloader.feature.settings.SettingsViewModel
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

/**
 * Browser-first navigation hub: a real WebView, Chrome-style tabs/history and
 * the new-tab page with site shortcuts. The floating download button only
 * appears after a validated media candidate exists (here: WebView download
 * listener; full HTML5/manifest detection arrives in Phase 3).
 */
private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
private val BrowserToolbarHeight = 56.dp
private val BrowserFabSize = 56.dp
private val BrowserFabTopClearance = 124.dp
private val BrowserFabEdgeMargin = 12.dp

@Composable
fun BrowserScreen(
    onOpenBrowserSettings: () -> Unit,
    onOpenDownloadOptions: (MediaCandidate) -> Unit,
    modifier: Modifier = Modifier,
    externalUrl: String? = null,
    onExternalUrlConsumed: () -> Unit = {},
    webViews: MutableMap<String, WebView> = remember { mutableMapOf() },
    browsingDataVersion: Int = 0,
    viewModel: BrowserViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by settingsViewModel.bookmarks.collectAsStateWithLifecycle()
    val shortcuts by settingsViewModel.shortcuts.collectAsStateWithLifecycle()
    // Direct-download fallbacks resolved here and passed into the retained
    // WebView's download listener: neither the VM nor the WebView closures
    // hold hardcoded English UI copy (or a Context to resolve it with).
    val mediaLabelFallback = stringResource(R.string.label_media)
    val qualityOriginalLabel = stringResource(R.string.quality_original)
    val activeTab = state.activeTab
    var browserViewportSize by remember { mutableStateOf(IntSize.Zero) }
    var draggedFabPosition by remember { mutableStateOf<Offset?>(null) }
    val webViewRecoveryTokens = remember { mutableStateMapOf<String, Int>() }
    val playToGrabMessage = stringResource(R.string.browser_play_to_grab_hint)
    val defaultUserAgent = remember(context) { WebSettings.getDefaultUserAgent(context) }
    val adBlockEnabled = rememberUpdatedState(settings.adBlockEnabled)

    LaunchedEffect(browsingDataVersion) {
        if (browsingDataVersion > 0) viewModel.clearBrowsingDataState()
    }

    // Multi-video feeds are ambiguous until the user chooses one. A one-shot
    // native toast explains the gesture; the gray Grab button's accessibility
    // label carries the same instruction after the toast disappears.
    LaunchedEffect(activeTab.id, state.mediaSelectionMode) {
        if (state.mediaSelectionMode == BrowserMediaSelectionMode.AWAITING_PLAYBACK) {
            Toast.makeText(context, playToGrabMessage, Toast.LENGTH_LONG).show()
        }
    }

    // ServiceWorkerController is process-wide and its callback has no WebView
    // argument. Route worker traffic to the active tab while this screen is
    // alive; unregistering prevents the global singleton retaining the VM.
    DisposableEffect(viewModel) {
        ServiceWorkerSniffer.register { event ->
            val current = viewModel.state.value
            val tab = current.activeTab
            val pageUrl = tab.url.orEmpty()
            val blocked = adBlockEnabled.value && AdBlocker.shouldBlock(event.url, pageUrl)
            if (!blocked) {
                BrowserRequestHeaders.record(event.url, event.headers)
                val workerRequest = com.nova.downloader.core.common.MediaRequestReplay.sanitize(
                    com.nova.downloader.core.model.MediaRequestData(
                        method = event.method,
                        headers = event.headers
                    )
                )
                val sniffed = MediaSniffer.sniff(event.url)
                if (sniffed != null) {
                    viewModel.reportDetectedUrls(
                        listOf(
                            com.nova.downloader.engine.extraction.MediaObservation(
                                url = event.url,
                                mimeType = sniffed.mimeType,
                                trusted = true,
                                requestData = workerRequest
                            )
                        ),
                        pageUrl,
                        tab.id
                    )
                } else {
                    val accept = event.headers.entries
                        .firstOrNull { it.key.equals("Accept", true) }
                        ?.value
                        .orEmpty()
                    if (accept.startsWith("video/") || accept.startsWith("audio/") ||
                        accept.contains("mpegurl", true) || accept.contains("dash+xml", true)
                    ) {
                        viewModel.reportDetectedUrls(
                            listOf(
                                com.nova.downloader.engine.extraction.MediaObservation(
                                    url = event.url,
                                    declaredType = accept.substringBefore(','),
                                    trusted = true,
                                    requestData = workerRequest
                                )
                            ),
                            pageUrl,
                            tab.id
                        )
                    }
                }
            }
            blocked
        }
        onDispose { ServiceWorkerSniffer.register(null) }
    }

    // Some pages (captcha/verification interstitials) steal focus mid-load and
    // re-open the IME. Re-hide once the new URL has settled.
    LaunchedEffect(activeTab.url) {
        if (activeTab.url != null) {
            delay(500)
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    var input by rememberSaveable { mutableStateOf("") }
    var showTabs by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    // Source directory: supported sites, opened from the menu or "See all".
    var showSources by remember { mutableStateOf(false) }
    // Editable new-tab pins: null = closed; "add" or a specific pin = open.
    var shortcutEditor by remember { mutableStateOf<ShortcutEditorTarget?>(null) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var findActive by remember { mutableIntStateOf(0) }
    var findTotal by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeTab.id) {
        input = activeTab.url ?: ""
        findQuery = ""
        findActive = 0
        findTotal = 0
    }

    var wasPrivateSession by remember { mutableStateOf(false) }
    LaunchedEffect(state.isPrivateSession) {
        if (wasPrivateSession && !state.isPrivateSession) {
            com.nova.downloader.core.common.BrowsingData.clearPrivateSession(
                context,
                webViews.values
            )
        }
        wasPrivateSession = state.isPrivateSession
    }

    // Home → Browser hand-off (search, shortcut tiles, feed cards).
    LaunchedEffect(externalUrl) {
        val target = externalUrl ?: return@LaunchedEffect
        val url = UrlValidator.resolve(target)
        if (url != null) {
            viewModel.openUrl(url)
            input = url
        }
        onExternalUrlConsumed()
    }

    // WebViews are owned by NovaSharedViewModel and intentionally NOT destroyed
    // when leaving the tab: re-attaching the same instance avoids a full page
    // reload (and the jank that comes with it) on every tab switch.

    // Last URL the UI actually requested, per tab. The WebView's update block
    // must only load on a real navigation request: recompositions (sniff chip,
    // FAB jump, find-bar typing, menu toggles), in-page navigations and server
    // redirects may all leave the tab's recorded url stale or the WebView's
    // url mid-load (null), so comparing against either yanks the user back to
    // the originally loaded page — or spams loadUrl during a load.
    val lastRequestedUrls = remember { mutableMapOf<String, String?>() }

    // Favicons delivered by WebChromeClient.onReceivedIcon, keyed by tab id.
    // WebViews are retained, so this map outlives recompositions; the switcher
    // can show the real site icon instead of a generic globe.
    val favicons = remember { mutableStateMapOf<String, android.graphics.Bitmap>() }

    // Keep the tab and its URL, but release detached WebView renderers when
    // Android reports memory pressure. Revisiting an evicted tab recreates
    // its renderer from the saved URL.
    @Suppress("DEPRECATION")
    DisposableEffect(context) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return
                val activeId = viewModel.state.value.activeTabId
                webViews.keys
                    .filter { it != activeId }
                    .forEach { tabId ->
                        webViews.remove(tabId)?.let { browserView ->
                            (browserView.parent as? android.view.ViewGroup)?.removeView(browserView)
                            runCatching { browserView.stopLoading() }
                            browserView.destroy()
                        }
                        lastRequestedUrls.remove(tabId)
                    }
            }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onLowMemory() {
                onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            }

            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }

    fun navigate(text: String) {
        viewModel.addRecentSearch(text)
        val url = viewModel.resolveInput(text, settings.searchEngine)
        if (url != null) {
            viewModel.openUrl(url)
            input = url
        }
        // Navigation is the commit: drop keyboard focus so the detection chip
        // and FAB are not hidden behind the IME on the loaded page.
        focusManager.clearFocus()
        keyboard?.hide()
    }

    BackHandler(enabled = showTabs || showFind || showBookmarks) {
        when {
            showTabs -> if (showHistory) showHistory = false else showTabs = false
            showFind -> {
                webViews[activeTab.id]?.clearMatches()
                findQuery = ""
                showFind = false
            }
            showBookmarks -> showBookmarks = false
        }
    }

    // Graphite canvas by default (#F7F7F3 in Light mode) - the root under
    // every module.
    Box(
        modifier
            .fillMaxSize()
            .background(novaBoneCanvas())
            .imePadding()
            .onSizeChanged { browserViewportSize = it }
    ) {
        Column(Modifier.fillMaxSize()) {
            // The address field is the browser's title and primary action.
            // A separate heading consumed almost 100dp without helping the
            // browsing task, so the WebView now starts below compact chrome.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.screenMargin)
                    .padding(top = NovaSpacing.md, bottom = NovaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Clay well + 16dp radius: the Neo-Luxe address bar keeps the
                // verified submit contract (IME "Go" → resolve → hide IME).
                NeoAddressBar(
                    value = input,
                    onValueChange = { input = it },
                    onSubmit = { navigate(input) },
                    hint = stringResource(
                        if (LocalDensity.current.fontScale > 1.5f) {
                            R.string.address_hint_large
                        } else {
                            R.string.address_hint
                        }
                    ),
                    modifier = Modifier.weight(1f),
                    trailing = {
                        val currentUrl = activeTab.url
                        val isBookmarked = currentUrl != null && bookmarks.any { it.url == currentUrl }
                        val toolbarCandidate = state.mediaCandidate?.takeIf {
                            state.canShowDownload && it.formats.isNotEmpty()
                        }
                        if (toolbarCandidate != null) {
                            val streamCount = toolbarCandidate.formats.size
                            Surface(
                                onClick = { onOpenDownloadOptions(toolbarCandidate) },
                                shape = CircleShape,
                                color = novaPapayaFill(),
                                contentColor = novaPapayaInk(),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .testTag("browser-media-pill")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = stringResource(
                                            R.string.browser_media_pill_cd,
                                            streamCount
                                        ),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.browser_media_pill_ready, streamCount),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        // The bottom toolbar carries the tab count badge and the
                        // switcher once a page is loaded. On the start page the
                        // toolbar is hidden (its back/forward/reload/home/share
                        // actions are inert there), so this is the one place
                        // the tab switcher must remain reachable.
                        if (currentUrl == null) {
                            Box {
                                IconButton(
                                    onClick = {
                                        showTabs = true
                                        showHistory = false
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tab,
                                        contentDescription = stringResource(
                                            R.string.tabs_cd,
                                            state.tabs.size
                                        ),
                                        tint = novaTextSecondary(),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = novaClayWell(),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = state.tabs.size.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = novaTextSecondary(),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.browser_menu),
                                    tint = novaTextSecondary()
                                )
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_desktop_site)) },
                                    leadingIcon = { Icon(Icons.Rounded.Computer, contentDescription = null) },
                                    trailingIcon = if (settings.desktopMode) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showMenu = false
                                        settingsViewModel.setDesktopMode(!settings.desktopMode)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_find_in_page)) },
                                    leadingIcon = { Icon(Icons.Rounded.FindInPage, contentDescription = null) },
                                    // Needs a loaded page: on the new-tab page the
                                    // find bar is gated away entirely, so opening it
                                    // would leave showFind stuck true and BackHandler
                                    // eating Back with nothing on screen.
                                    enabled = currentUrl != null,
                                    onClick = {
                                        showMenu = false
                                        showFind = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (isBookmarked) R.string.browser_bookmark_remove
                                                else R.string.browser_bookmark_add
                                            )
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (isBookmarked) Icons.Rounded.Star
                                            else Icons.Rounded.StarBorder,
                                            contentDescription = null
                                        )
                                    },
                                    enabled = currentUrl != null,
                                    onClick = {
                                        showMenu = false
                                        currentUrl?.let { settingsViewModel.toggleBookmark(it, activeTab.title) }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_bookmarks)) },
                                    leadingIcon = { Icon(Icons.Rounded.Bookmarks, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showBookmarks = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_sources)) },
                                    leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showSources = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_ad_blocker)) },
                                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                    trailingIcon = if (settings.adBlockEnabled) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showMenu = false
                                        settingsViewModel.setAdBlockEnabled(!settings.adBlockEnabled)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_private_session)) },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    trailingIcon = if (state.isPrivateSession) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    modifier = Modifier.testTag("browser-menu-private-session"),
                                    onClick = {
                                        showMenu = false
                                        viewModel.setPrivateSession(!state.isPrivateSession)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_settings)) },
                                    leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        onOpenBrowserSettings()
                                    }
                                )
                            }
                        }
                    }
                )
            }

            // Load line: a fixed 2dp slot, so showing/hiding the indicator
            // never shifts the WebView. Idle (100) leaves the slot transparent.
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (state.loadingProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { state.loadingProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent
                    )
                }
            }

            if (state.isPrivateSession) {
                Surface(
                    color = novaClayWell(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("browser-private-banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NovaSpacing.md, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.browser_private_banner),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                        TextButton(
                            onClick = { viewModel.setPrivateSession(false) },
                            modifier = Modifier.testTag("browser-private-exit")
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            }

            if (showFind && activeTab.url != null) {
                FindInPageBar(
                    query = findQuery,
                    active = findActive,
                    total = findTotal,
                    onQueryChange = { query ->
                        findQuery = query
                        val webView = webViews[activeTab.id]
                        if (query.isBlank()) webView?.clearMatches() else webView?.findAllAsync(query)
                    },
                    onPrev = { webViews[activeTab.id]?.findNext(false) },
                    onNext = { webViews[activeTab.id]?.findNext(true) },
                    onClose = {
                        webViews[activeTab.id]?.clearMatches()
                        findQuery = ""
                        showFind = false
                    }
                )
            }

            // Media detection now uses ONE affordance: the contextual download
            // bar anchored above the bottom toolbar (QuickTube pattern). The
            // old MediaPreviewPanel card was removed — it duplicated the same
            // "open download sheet" action and crowded the page top.

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeTab.url == null) {
                    NewTabPage(
                        onShortcut = { navigate(it) },
                        history = state.history,
                        onHistoryClick = { navigate(it) },
                        recentSearches = state.recentSearches,
                        onClearRecentSearches = { viewModel.clearRecentSearches() },
                        shortcuts = shortcuts,
                        onAddShortcut = { shortcutEditor = ShortcutEditorTarget.Add },
                        onEditShortcut = { shortcut ->
                            shortcutEditor = ShortcutEditorTarget.Edit(shortcut)
                        },
                        onOpenSources = { showSources = true }
                    )
                } else {
                    key(activeTab.id, webViewRecoveryTokens[activeTab.id] ?: 0) {
                        // Retained WebViews outlive composition, so their bridges,
                        // clients and listeners must never capture the tab's state at
                        // creation time. The tab id is stable (it is the cache key);
                        // the current URL is resolved from the ViewModel whenever a
                        // report fires — otherwise a late report from a background
                        // tab would carry a stale pageUrl (and a stale Referer).
                        fun currentTabUrl(tabId: String): String =
                            viewModel.state.value.tabs
                                .firstOrNull { it.id == tabId }?.url.orEmpty()

                        PullToRefreshBox(
                            isRefreshing = state.loadingProgress in 1..99,
                            onRefresh = { webViews[activeTab.id]?.reload() },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    webViews.getOrPut(activeTab.id) {
                                        val tabId = activeTab.id
                                        WebView(ctx).apply {
                                            this.settings.javaScriptEnabled = true
                                            this.settings.domStorageEnabled = true
                                            this.settings.loadWithOverviewMode = true
                                            this.settings.useWideViewPort = true
                                            // Play-first capture must represent a user choice;
                                            // autoplaying ads/pages cannot select a stream.
                                            this.settings.mediaPlaybackRequiresUserGesture = true
                                            setFindListener { activeMatch, totalMatches, _ ->
                                                findActive = activeMatch
                                                findTotal = totalMatches
                                            }
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onProgressChanged(
                                                    view: WebView?,
                                                    newProgress: Int
                                                ) {
                                                    super.onProgressChanged(view, newProgress)
                                                    viewModel.setLoadingProgress(tabId, newProgress)
                                                }

                                                override fun onReceivedIcon(
                                                    view: WebView?,
                                                    icon: android.graphics.Bitmap?
                                                ) {
                                                    super.onReceivedIcon(view, icon)
                                                    if (icon != null) favicons[tabId] = icon
                                                }

                                                override fun onReceivedTitle(
                                                    view: WebView?,
                                                    title: String?
                                                ) {
                                                    super.onReceivedTitle(view, title)
                                                    val pageUrl = view?.url ?: currentTabUrl(tabId)
                                                    if (pageUrl.isNotBlank()) {
                                                        // HLS requests often arrive before
                                                        // onPageFinished. Upgrade an existing
                                                        // URL-titled candidate immediately.
                                                        viewModel.setPageTitle(
                                                            tabId,
                                                            pageUrl,
                                                            title.orEmpty()
                                                        )
                                                    }
                                                }
                                            }
                                            if (BuildConfig.DEBUG) {
                                                runCatching { WebView.setWebContentsDebuggingEnabled(true) }
                                                runCatching {
                                                    val pkg = WebViewCompat.getCurrentWebViewPackage(ctx.applicationContext)
                                                    Log.d("NovaWebView", "provider=${pkg?.packageName}@${pkg?.versionName}")
                                                }
                                            }
                                            val reportToViewModel = { urls: List<com.nova.downloader.engine.extraction.MediaObservation> ->
                                                val pageUrl = currentTabUrl(tabId)
                                                val filtered = if (adBlockEnabled.value) {
                                                    urls.filterNot { AdBlocker.shouldBlock(it.url, pageUrl) }
                                                } else {
                                                    urls
                                                }
                                                viewModel.reportDetectedUrls(filtered, pageUrl, tabId)
                                            }
                                            val mediaBridge = NovaMediaBridge(
                                                onMedia = reportToViewModel,
                                                onBrowserMediaEvent = { event ->
                                                    viewModel.reportBrowserMediaEvent(
                                                        event,
                                                        currentTabUrl(tabId),
                                                        tabId
                                                    )
                                                },
                                                onRecording = { event ->
                                                    viewModel.reportMseEvent(
                                                        event,
                                                        currentTabUrl(tabId),
                                                        tabId
                                                    )
                                                }
                                            )
                                            // Preferred modern bridge: WebMessageListener gives us
                                            // source origin/main-frame context without exposing a
                                            // JavascriptInterface on capable WebView providers.
                                            val modernBridgeInstalled =
                                                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
                                                runCatching {
                                                    val allowedOrigins = setOf("*")
                                                    WebViewCompat.addWebMessageListener(
                                                        this,
                                                        "NovaMediaPort",
                                                        allowedOrigins
                                                    ) { _, message, sourceOrigin, isMainFrame, _ ->
                                                        val payload = when (message.type) {
                                                            WebMessageCompat.TYPE_STRING -> message.data.orEmpty()
                                                            else -> return@addWebMessageListener
                                                        }
                                                        if (BuildConfig.DEBUG) {
                                                            Log.d(
                                                                "NovaBridge",
                                                                "WebMessage from $sourceOrigin main=$isMainFrame bytes=${payload.length}"
                                                            )
                                                        }
                                                        mediaBridge.report(payload)
                                                    }
                                                }.onFailure {
                                                    Log.w("NovaBridge", "WebMessageListener unavailable", it)
                                                }.isSuccess
                                            // Older providers (or a provider that rejected listener
                                            // installation) retain the bounded, report-only bridge.
                                            if (!modernBridgeInstalled) {
                                                addJavascriptInterface(mediaBridge, "NovaMediaBridge")
                                            }
                                            // Install the hooks before the page's own
                                            // scripts run. onPageFinished is too late
                                            // for players that fetch their manifest in
                                            // an inline bootstrap script. The script
                                            // is idempotent (`__novaSniffer` guard), so
                                            // the onPageFinished rescan stays harmless.
                                            if (WebViewFeature.isFeatureSupported(
                                                    WebViewFeature.DOCUMENT_START_SCRIPT
                                                )
                                            ) {
                                                runCatching {
                                                    WebViewCompat.addDocumentStartJavaScript(
                                                        this,
                                                        PageDetectionScript.JS,
                                                        setOf("*")
                                                    )
                                                }
                                            }
                                            webViewClient = object : WebViewClient() {
                                                override fun onRenderProcessGone(
                                                    view: WebView?,
                                                    detail: android.webkit.RenderProcessGoneDetail?
                                                ): Boolean {
                                                    if (webViews[tabId] === view) {
                                                        webViews.remove(tabId)
                                                    }
                                                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                                                    runCatching { view?.stopLoading() }
                                                    runCatching { view?.destroy() }
                                                    lastRequestedUrls.remove(tabId)
                                                    viewModel.setLoadingProgress(tabId, 100)
                                                    viewModel.setMediaCandidate(null, tabId)
                                                    if (viewModel.state.value.activeTabId == tabId) {
                                                        webViewRecoveryTokens[tabId] =
                                                            (webViewRecoveryTokens[tabId] ?: 0) + 1
                                                    }
                                                    // A dead renderer cannot be reused. Returning
                                                    // true lets Compose create a fresh WebView
                                                    // without Android terminating NOVA.
                                                    return true
                                                }

                                                override fun shouldOverrideUrlLoading(
                                                    view: WebView?,
                                                    request: android.webkit.WebResourceRequest?
                                                ): Boolean {
                                                    val target = request?.url ?: return false
                                                    val scheme = target.scheme ?: return false
                                                    if (scheme.equals("http", true) ||
                                                        scheme.equals("https", true)
                                                    ) {
                                                        return false
                                                    }
                                                    // spotify:/intent:/market: cannot be
                                                    // fetched by the downloader and the
                                                    // WebView renders ERR_UNKNOWN_URL_SCHEME.
                                                    // Stay on the page instead of an error.
                                                    return true
                                                }

                                                override fun onPageStarted(
                                                    view: WebView?, url: String?, favicon: android.graphics.Bitmap?
                                                ) {
                                                    super.onPageStarted(view, url, favicon)
                                                     // Track the URL WebView actually committed. This
                                                     // includes redirects and back/forward navigations.
                                                     // Keeping the load guard in sync prevents Compose's
                                                     // update block from requesting the committed URL again.
                                                     if (!url.isNullOrBlank() && UrlValidator.isSafe(url)) {
                                                         lastRequestedUrls[tabId] = url
                                                     }
                                                     viewModel.onPageStarted(tabId, url)
                                                    // The first icon may arrive here rather than
                                                    // through onReceivedIcon (cached-favicon loads).
                                                    if (favicon != null) favicons[tabId] = favicon
                                                    // Older WebView providers have no
                                                    // document-start API; inject as early as
                                                    // this callback allows (still before most
                                                    // player bootstraps, unlike onPageFinished).
                                                    if (!WebViewFeature.isFeatureSupported(
                                                            WebViewFeature.DOCUMENT_START_SCRIPT
                                                        )
                                                    ) {
                                                        view?.evaluateJavascript(
                                                            PageDetectionScript.JS,
                                                            null
                                                        )
                                                    }
                                                }

                                                override fun onReceivedError(
                                                    view: WebView?,
                                                    request: android.webkit.WebResourceRequest?,
                                                    error: android.webkit.WebResourceError
                                                ) {
                                                    super.onReceivedError(view, request, error)
                                                    viewModel.setLoadingProgress(tabId, 100)
                                                    if (request?.isForMainFrame != false) {
                                                        viewModel.setMediaCandidate(null, tabId)
                                                    }
                                                }

                                                override fun shouldInterceptRequest(
                                                    view: WebView?,
                                                    request: android.webkit.WebResourceRequest
                                                ): WebResourceResponse? {
                                                    // Never block top-level navigation, only sub-resources.
                                                    if (adBlockEnabled.value && !request.isForMainFrame &&
                                                        AdBlocker.shouldBlock(
                                                            request.url.toString(),
                                                            currentTabUrl(tabId)
                                                        )
                                                    ) {
                                                        return WebResourceResponse(
                                                            "text/plain",
                                                            "utf-8",
                                                            ByteArrayInputStream(ByteArray(0))
                                                        )
                                                    }
                                                    // Keep the browser's real Referer/Origin/
                                                    // User-Agent for this resource; the download
                                                    // engine replays them (some CDNs reject the
                                                    // page URL as a Referer but accept the embed
                                                    // origin the player actually used).
                                                    BrowserRequestHeaders.record(
                                                        request.url.toString(),
                                                        request.requestHeaders
                                                    )
                                                    // Sniff media the player fetches (MSE/DASH/blob pages
                                                    // never expose a <video src>, e.g. YouTube).
                                                    MediaSniffer.sniff(request.url.toString())?.let { sniffed ->
                                                        val requestData = com.nova.downloader.core.common.MediaRequestReplay.sanitize(
                                                            com.nova.downloader.core.model.MediaRequestData(
                                                                method = request.method,
                                                                headers = request.requestHeaders
                                                            )
                                                        )
                                                        viewModel.reportDetectedUrls(
                                                            listOf(
                                                                com.nova.downloader.engine.extraction.MediaObservation(
                                                                    url = sniffed.url,
                                                                    mimeType = sniffed.mimeType,
                                                                    trusted = true,
                                                                    requestData = requestData
                                                                )
                                                            ),
                                                            currentTabUrl(tabId),
                                                            tabId
                                                        )
                                                    }
                                                    return null
                                                }

                                                override fun onPageFinished(view: WebView?, url: String?) {
                                                    super.onPageFinished(view, url)
                                                    viewModel.setLoadingProgress(tabId, 100)
                                                    if (!url.isNullOrEmpty()) {
                                                        viewModel.setPageTitle(
                                                            tabId,
                                                            url,
                                                            view?.title.orEmpty()
                                                        )
                                                        // The manifest carries no title; read the
                                                        // document's social/video metadata so an
                                                        // HLS-only page names the actual video.
                                                        view?.evaluateJavascript(
                                                            "window.__novaMediaTitle ? encodeURIComponent(window.__novaMediaTitle()) : ''"
                                                        ) { raw ->
                                                            val mediaTitle = decodeJsString(raw)
                                                            if (mediaTitle.isNotBlank()) {
                                                                viewModel.setMediaTitle(
                                                                    tabId,
                                                                    currentTabUrl(tabId),
                                                                    mediaTitle
                                                                )
                                                            }
                                                        }
                                                        // Player-API pages (YouTube, ...): async NewPipe extraction.
                                                        viewModel.maybeDeepExtract(url, tabId)
                                                        view?.evaluateJavascript(PageDetectionScript.JS, null)
                                                    }
                                                }
                                            }
                                            setDownloadListener { url, _, _, mimeType, contentLength ->
                                                if (UrlValidator.isSafe(url)) {
                                                    // Prefer the file's own name (Big_Buck_Bunny.mp4 ->
                                                    // "Big Buck Bunny") over a raw URL for the title.
                                                    val pretty = MediaNames.prettyName(url)
                                                    viewModel.setMediaCandidate(
                                                        MediaCandidate(
                                                            pageUrl = currentTabUrl(tabId),
                                                            title = pretty ?: UrlValidator.displayUrl(url),
                                                            formats = listOf(
                                                                MediaFormat(
                                                                    id = "direct",
                                                                    label = pretty ?: (mimeType ?: mediaLabelFallback),
                                                                    mimeType = mimeType ?: "application/octet-stream",
                                                                    quality = qualityOriginalLabel,
                                                                    url = url,
                                                                    contentLength = contentLength.takeIf { it > 0 }
                                                                )
                                                            )
                                                        ),
                                                        tabId
                                                    )
                                                }
                                            }
                                        }
                                    }.also { view ->
                                        // A retained WebView may still be attached to the
                                        // previous AndroidView host; detach before reuse.
                                        (view.parent as? android.view.ViewGroup)?.removeView(view)
                                    }
                                },
                                update = { view ->
                                    // Desktop mode swaps the UA and reloads in place.
                                    val desiredUserAgent =
                                        if (settings.desktopMode) DESKTOP_USER_AGENT else defaultUserAgent
                                    if (view.settings.userAgentString != desiredUserAgent) {
                                        view.settings.userAgentString = desiredUserAgent
                                        view.reload()
                                    }
                                    val target = activeTab.url
                                    // Load only when the tab requests a URL it has not
                                    // been given yet, then remember it. view.url is not
                                    // consulted: it is null mid-load and drifts on
                                    // redirects and in-page navigation.
                                    if (lastRequestedUrls[activeTab.id] != target) {
                                        lastRequestedUrls[activeTab.id] = target
                                        view.loadUrl(target)
                                    }
                                }
                            )
                        }
                    }
                }

                // Persistent action: neutral gray with no media, lime once a
                // direct/HLS/MSE source is actionable. A two-bounce hop plus a
                // scale pop announces detection without covering the WebView
                // with a bar; the color crossfade runs on the same trigger.
                val downloadCandidate = state.mediaCandidate?.takeIf { state.canShowDownload }
                val awaitingPlayback =
                    state.mediaSelectionMode == BrowserMediaSelectionMode.AWAITING_PLAYBACK
                val downloadReady = !awaitingPlayback &&
                    (downloadCandidate != null || state.mseDetected)
                // Android "Remove animations" (transition scale 0) must also
                // silence the detection hop, not just navigation transitions.
                // The flag is provided app-wide by NovaTheme.
                val reduceMotion = LocalReduceMotion.current
                val jump = remember { Animatable(0f) }
                val pop = remember { Animatable(1f) }
                var wasDownloadReady by remember(activeTab.id) { mutableStateOf(false) }
                LaunchedEffect(activeTab.id, downloadReady, reduceMotion) {
                    if (downloadReady && !wasDownloadReady && !reduceMotion) {
                        jump.snapTo(0f)
                        pop.snapTo(1f)
                        coroutineScope {
                            launch {
                                jump.animateTo(-18f, tween(130, easing = FastOutSlowInEasing))
                                jump.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
                                jump.animateTo(-8f, tween(100, easing = FastOutSlowInEasing))
                                jump.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
                            }
                            launch {
                                pop.animateTo(0.86f, tween(90, easing = FastOutSlowInEasing))
                                pop.animateTo(1.08f, tween(140, easing = FastOutSlowInEasing))
                                pop.animateTo(1f, tween(120, easing = FastOutSlowInEasing))
                            }
                        }
                    }
                    wasDownloadReady = downloadReady
                }
                val inactiveFab = if (LocalNovaDarkTheme.current) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    novaClayWell()
                }
                val fabColor by animateColorAsState(
                    targetValue = if (downloadReady) novaPapayaFill() else inactiveFab,
                    animationSpec = if (reduceMotion) snap() else tween(220),
                    label = "browserDownloadFabColor"
                )
                val fabDescription = stringResource(
                    when {
                        awaitingPlayback -> R.string.browser_fab_play_video
                        downloadCandidate != null -> R.string.browser_fab_download
                        state.mseRecording -> R.string.browser_stop_recording
                        state.mseDetected -> R.string.browser_start_recording
                        else -> R.string.browser_fab_waiting
                    }
                )
                val density = LocalDensity.current
                val fabSizePx = with(density) { BrowserFabSize.toPx() }
                val edgeMarginPx = with(density) { BrowserFabEdgeMargin.toPx() }
                val topClearancePx = with(density) { BrowserFabTopClearance.toPx() }
                val bottomClearancePx = with(density) {
                    (BrowserToolbarHeight + NovaSpacing.md).toPx()
                }
                val maxFabX =
                    (browserViewportSize.width - fabSizePx - edgeMarginPx)
                        .coerceAtLeast(edgeMarginPx)
                val minFabY = topClearancePx
                val maxFabY =
                    (browserViewportSize.height - bottomClearancePx - fabSizePx)
                        .coerceAtLeast(minFabY)
                val persistedFabX =
                    if (settings.browserFabOnLeft) edgeMarginPx else maxFabX
                val persistedFabY = minFabY +
                    settings.browserFabYFraction.coerceIn(0f, 1f) * (maxFabY - minFabY)
                val fabPosition = draggedFabPosition
                    ?: Offset(persistedFabX, persistedFabY)

                LaunchedEffect(
                    settings.browserFabOnLeft,
                    settings.browserFabYFraction
                ) {
                    // Let a newly persisted position take over after the
                    // DataStore round-trip. During the drag this effect does
                    // not run because only local drag state changes.
                    draggedFabPosition = null
                }
                // No page, no detection target: a gray FAB is dead weight on
                // the new-tab page and covered the Sources chips.
                if (activeTab.url != null) {
                Surface(
                    onClick = {
                        when {
                            downloadCandidate != null -> onOpenDownloadOptions(downloadCandidate)
                            state.mseRecording -> webViews[activeTab.id]?.evaluateJavascript(
                                "window.__novaStopMseRecording && window.__novaStopMseRecording();",
                                null
                            )
                            state.mseDetected && viewModel.armMseRecording(activeTab.id) ->
                                webViews[activeTab.id]?.evaluateJavascript(
                                    "window.__novaStartMseRecording && window.__novaStartMseRecording();",
                                    null
                                )
                        }
                    },
                    enabled = downloadReady,
                    shape = CircleShape,
                    color = fabColor,
                    contentColor = if (downloadReady) novaPapayaInk() else novaTextSecondary(),
                    shadowElevation = if (downloadReady) 12.dp else 2.dp,
                    border = BorderStroke(1.dp, novaGhostBorderColor()),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                fabPosition.x.roundToInt(),
                                fabPosition.y.roundToInt()
                            )
                        }
                        .pointerInput(
                            browserViewportSize,
                            settings.browserFabOnLeft,
                            settings.browserFabYFraction
                        ) {
                            detectDragGestures(
                                onDragStart = {
                                    draggedFabPosition = fabPosition
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val current = draggedFabPosition ?: fabPosition
                                    draggedFabPosition = Offset(
                                        x = (current.x + amount.x)
                                            .coerceIn(edgeMarginPx, maxFabX),
                                        y = (current.y + amount.y)
                                            .coerceIn(minFabY, maxFabY)
                                    )
                                },
                                onDragCancel = {
                                    draggedFabPosition = null
                                },
                                onDragEnd = {
                                    val dropped = draggedFabPosition
                                    if (dropped != null && browserViewportSize.width > 0) {
                                        val onLeft =
                                            dropped.x + fabSizePx / 2f <
                                                browserViewportSize.width / 2f
                                        val yFraction = if (maxFabY > minFabY) {
                                            ((dropped.y - minFabY) / (maxFabY - minFabY))
                                                .coerceIn(0f, 1f)
                                        } else {
                                            0.82f
                                        }
                                        draggedFabPosition = Offset(
                                            x = if (onLeft) edgeMarginPx else maxFabX,
                                            y = dropped.y.coerceIn(minFabY, maxFabY)
                                        )
                                        settingsViewModel.setBrowserFabPosition(
                                            onLeft,
                                            yFraction
                                        )
                                    }
                                }
                            )
                        }
                        .graphicsLayer {
                            scaleX = pop.value
                            scaleY = pop.value
                        }
                        .offset(y = jump.value.dp)
                        .size(BrowserFabSize)
                        .testTag("browser-download-fab")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                awaitingPlayback -> Icons.Rounded.PlayArrow
                                state.mseDetected && downloadCandidate == null ->
                                    Icons.Rounded.PhotoCamera
                                else -> Icons.Rounded.Download
                            },
                            contentDescription = fabDescription,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                }
            }

            // The start page is a launcher, not a document: back, forward,
            // reload and share have nothing to act on, and home would no-op,
            // so the 56dp toolbar only repeated the dock and pushed content up.
            // It returns with the first loaded page; the tab switcher lives in
            // the address bar while this surface is hidden.
            if (activeTab.url != null) {
                BrowserToolbar(
                    canGoBack = webViews[activeTab.id]?.canGoBack() == true,
                    canGoForward = webViews[activeTab.id]?.canGoForward() == true,
                    tabCount = state.tabs.size,
                    onBack = {
                        webViews[activeTab.id]?.let {
                            if (it.canGoBack()) it.goBack() else navigate("")
                        }
                    },
                    onForward = { webViews[activeTab.id]?.goForward() },
                    onReload = { webViews[activeTab.id]?.reload() },
                    onHome = {
                        // Repeated Home taps used to pile up empty new tabs; from
                        // the new-tab page itself, Home is a no-op.
                        viewModel.newTab()
                        input = ""
                    },
                    onTabs = { showTabs = true; showHistory = false },
                    onShare = {
                        // Was a dead button: share the current page through the
                        // system chooser like every other mobile browser.
                        val current = webViews[activeTab.id]?.url ?: activeTab.url
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, current)
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }
                )
            }
        }

        if (showTabs) {
            TabSwitcher(
                tabs = state.tabs,
                activeId = state.activeTabId,
                history = state.history,
                showHistory = showHistory,
                favicons = favicons,
                onSelect = { viewModel.selectTab(it); showTabs = false },
                onClose = { id ->
                    webViews.remove(id)?.destroy()
                    // Forget the tab's last-requested URL with its WebView:
                    // closing the last tab recycles the "tab-1" id, and a
                    // stale entry would skip the next tab's initial load.
                    lastRequestedUrls.remove(id)
                    favicons.remove(id)
                    viewModel.closeTab(id)
                },
                onNewTab = { viewModel.newTab(); showHistory = false },
                onToggleHistory = { showHistory = !showHistory },
                onHistoryClick = { navigate(it); showTabs = false },
                onCloseAll = {
                    webViews.values.forEach { it.destroy() }
                    webViews.clear()
                    lastRequestedUrls.clear()
                    favicons.clear()
                    viewModel.closeAllTabs()
                    showHistory = false
                },
                onDismiss = { showTabs = false }
            )
        }

        if (showBookmarks) {
            BookmarksOverlay(
                bookmarks = bookmarks,
                onOpen = { url ->
                    navigate(url)
                    showBookmarks = false
                },
                onDelete = { url -> settingsViewModel.removeBookmark(url) },
                onDismiss = { showBookmarks = false }
            )
        }

        if (showSources) {
            BrowserSourcesSheet(
                onOpen = { url ->
                    showSources = false
                    navigate(url)
                },
                onDismiss = { showSources = false }
            )
        }

        // Editable new-tab pins: add a tile, or rename / reorder / remove one.
        shortcutEditor?.let { target ->
            ShortcutEditorDialog(
                target = target,
                onDismiss = { shortcutEditor = null },
                onAdd = { url, title ->
                    // A pasted bare host is resolved like any address input, so
                    // "youtube.com" pins as https://youtube.com.
                    val resolved = viewModel.resolveInput(url, settings.searchEngine) ?: url
                    settingsViewModel.addShortcut(resolved, title)
                },
                onRename = settingsViewModel::renameShortcut,
                onMove = settingsViewModel::moveShortcut,
                onRemove = settingsViewModel::removeShortcut
            )
        }
    }
}
/**
 * Address/search bar: clay well, 16dp radius, ghost hairline — the
 * shape contract of the Browser chrome, backed by shared design-system tokens.
 */
@Composable
private fun NeoAddressBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    // Navigation is the commit: drop the IME and focus here so the IME "Go"
    // key and the lime circle cannot drift into different behaviours.
    fun commit() {
        onSubmit()
        focusManager.clearFocus()
        keyboard?.hide()
        view.post {
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE)
                    as InputMethodManager
                imm.hideSoftInputFromWindow(view.windowToken, 0)
            }
        }
    }
    val showGo = focused && value.isNotBlank()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            // Text-bearing well: grow with the scaled font instead of clipping.
            .heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        color = novaClayWell(),
        border = BorderStroke(1.dp, novaGhostBorderColor()),
        tonalElevation = 0.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = novaTextSecondary(),
                        // The field is weighted; ellipsize the hint so a long
                        // URL at 200% never pushes into the trailing icons.
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = novaTextSecondary(),
                        modifier = Modifier.size(20.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { commit() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = novaAccentText()
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = novaPrimaryInk()),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = NovaSpacing.xs)
                    .onFocusChanged { focused = it.isFocused }
            )
            if (showGo) {
                // The one lime signal on Browser: while a query is being
                // edited the utility cluster steps aside and the commit
                // action becomes the lime circle from the identity brief.
                Surface(
                    onClick = { commit() },
                    shape = CircleShape,
                    color = novaPapayaFill(),
                    contentColor = novaPapayaInk(),
                    modifier = Modifier
                        .padding(end = NovaSpacing.sm)
                        .size(40.dp)
                        .testTag("browser-go")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.browser_go_action),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else if (trailing != null) {
                Row(
                    modifier = Modifier.padding(end = NovaSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) { trailing() }
            }
        }
    }
}

/** Via-style bottom toolbar: back, forward, reload, home, tabs (count) and share. */
@Composable
private fun BrowserToolbar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onHome: () -> Unit,
    onTabs: () -> Unit,
    onShare: () -> Unit
) {
    // Clay chrome bar with a hairline rule on top; the floating glass dock
    // below it keeps its clearance (the column structure is unchanged).
    Surface(
        color = novaClayWell(),
        tonalElevation = 0.dp
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(novaGhostBorderColor())
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NovaSpacing.sm, vertical = NovaSpacing.xs),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolbarAction(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.browser_back), canGoBack, onBack)
                ToolbarAction(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.browser_forward), canGoForward, onForward)
                ToolbarAction(Icons.Rounded.Refresh, stringResource(R.string.browser_reload), true, onReload)
                ToolbarAction(Icons.Rounded.Home, stringResource(R.string.browser_home), true, onHome)
                Box {
                    IconButton(onClick = onTabs, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Tab,
                            // The lime badge below is visual-only, so the
                            // icon announces the open-tab count itself.
                            contentDescription = stringResource(R.string.tabs_cd, tabCount),
                            tint = novaTextSecondary(),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    // Neutral tab counter: a utility count, not an unread
                    // notification. The lime disc read as a badge alert.
                    Surface(
                        shape = CircleShape,
                        color = novaClayWell(),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            // A 16dp circle clipped the numeral at large font scales.
                            .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tabCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = novaTextSecondary(),
                                textAlign = TextAlign.Center,
                                // One count only; the badge grows past its 24dp
                                // minimum rather than clipping the numeral.
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                ToolbarAction(Icons.Rounded.Share, stringResource(R.string.action_share), true, onShare)
            }
        }
    }
}

@Composable
private fun ToolbarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = novaTextSecondary().copy(
                alpha = if (enabled) 1f else 0.35f
            ),
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewTabPage(
    onShortcut: (String) -> Unit,
    history: List<String>,
    onHistoryClick: (String) -> Unit,
    recentSearches: List<String>,
    onClearRecentSearches: () -> Unit,
    shortcuts: List<Shortcut>,
    onAddShortcut: () -> Unit,
    onEditShortcut: (Shortcut) -> Unit,
    onOpenSources: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = NovaSpacing.screenMargin)
            .padding(top = NovaSpacing.md, bottom = NovaSpacing.lg)
    ) {
        // No page title here on purpose: the address bar is the browser's
        // header. The old two-line intro pushed the shortcuts below the fold
        // without helping the browsing task; the hint now lives inside the
        // empty-shortcuts state, where it is actually read.
        val largeText = LocalDensity.current.fontScale > 1.5f
        if (largeText) {
            // Large text: the action drops below the section title so
            // "Shortcuts" never breaks as "Shortc / uts".
            Column {
                Text(
                    text = stringResource(R.string.shortcuts_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                AddShortcutButton(onAddShortcut)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.shortcuts_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    modifier = Modifier.weight(1f)
                )
                // The old page ended with a dead "More" tile; "Add shortcut" is a
                // real action beside the section title instead.
                AddShortcutButton(onAddShortcut)
            }
        }
        Spacer(Modifier.height(NovaSpacing.md))
        if (shortcuts.isEmpty()) {
            // Compact onboarding: one card instead of a hero heading, so the
            // first screenful still belongs to the browsing task.
            NovaGhostCard(
                containerColor = novaClayWell(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(NovaSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = novaTextSecondary(),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(NovaSpacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.shortcuts_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = novaPrimaryInk()
                        )
                        Text(
                            text = stringResource(R.string.browser_ready_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = novaTextSecondary()
                        )
                    }
                }
            }
        } else {
            // 3 shortcuts used to leave a hole in a 2-column grid; pick the
            // column count that fills the last row, and go single-column at
            // large text.
            val shortcutColumns = when {
                largeText -> 1
                shortcuts.size == 3 || (shortcuts.size > 3 && shortcuts.size % 3 == 0) -> 3
                else -> 2
            }
            Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.md)) {
                shortcuts.chunked(shortcutColumns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(NovaSpacing.md)) {
                        row.forEach { shortcut ->
                            ShortcutCard(
                                icon = shortcutIcon(shortcut.url),
                                label = shortcut.title,
                                modifier = Modifier.weight(1f),
                                onClick = { onShortcut(shortcut.url) },
                                onLongClick = { onEditShortcut(shortcut) }
                            )
                        }
                        // Keep a lone trailing tile half-width instead of
                        // stretching it across the full row.
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Supported sources: the real extractor-backed sites. Chips open the
        // site directly; "See all" opens the full directory. A source already
        // pinned as a shortcut is not repeated here — that was the same three
        // tiles twice and pushed Recent history below the fold.
        val shortcutHosts = shortcuts.map { normalizeSourceHost(it.url) }.toSet()
        val uniqueSources = FeaturedBrowserSources.filterNot {
            normalizeSourceHost(it.url) in shortcutHosts
        }
        if (uniqueSources.isNotEmpty()) {
            Spacer(Modifier.height(NovaSpacing.xl))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.browser_sources),
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenSources,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sources-all")
                ) {
                    Text(
                        text = stringResource(R.string.browser_sources_all),
                        style = MaterialTheme.typography.labelLarge,
                        color = novaPrimaryInk(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
            ) {
                uniqueSources.forEach { source ->
                    BrowserSourceChip(
                        source = source,
                        onClick = { onShortcut(source.url) }
                    )
                }
            }
        }

        // Recent searches: every submitted query is kept (deduped, newest
        // first) so it can be re-run without typing it again. Hidden entirely
        // while empty — no dead empty-state on a fresh install.
        if (recentSearches.isNotEmpty()) {
            Spacer(Modifier.height(NovaSpacing.xl))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.recent_searches_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = novaPrimaryInk(),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onClearRecentSearches,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("recent-searches-clear")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.recent_searches_clear),
                        tint = novaTextSecondary(),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(NovaSpacing.md))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
            ) {
                recentSearches.forEach { query ->
                    Surface(
                        onClick = { onHistoryClick(query) },
                        shape = CircleShape,
                        color = novaClayWell(),
                        border = BorderStroke(1.dp, novaGhostBorderColor()),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(
                                horizontal = NovaSpacing.md,
                                vertical = NovaSpacing.sm
                            )
                        ) {
                            Text(
                                text = query,
                                style = MaterialTheme.typography.bodySmall,
                                color = novaPrimaryInk(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Learning OS bento: one honest module fills the old empty half of the
        // page — the three most recent pages actually visited in this browser.
        // Matching section labels and deliberate gaps keep the rhythm even.
        Spacer(Modifier.height(NovaSpacing.xl))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.history_section_title),
                style = MaterialTheme.typography.titleLarge,
                color = novaPrimaryInk(),
                modifier = Modifier.weight(1f)
            )
            // Micro-metric pill: the honest count of pages in this browser.
            Surface(
                shape = CircleShape,
                color = novaClayWell()
            ) {
                NovaMicroCaptionText(
                    text = history.size.toString(),
                    color = novaTextSecondary(),
                    modifier = Modifier.padding(horizontal = NovaSpacing.sm, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(NovaSpacing.md))
        val recent = history.take(3)
        if (recent.isEmpty()) {
            // Empty history is a state, not a dead input field. Title + body
            // read as an explanation instead of a disabled rounded pill.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = NovaSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = novaTextSecondary(),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.height(NovaSpacing.sm))
                Text(
                    text = stringResource(R.string.browser_history_empty),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = novaPrimaryInk(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(NovaSpacing.xs))
                Text(
                    text = stringResource(R.string.browser_history_new_tab_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = novaTextSecondary(),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            NovaGhostCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(horizontal = NovaSpacing.md, vertical = NovaSpacing.xs)
                ) {
                    recent.forEachIndexed { index, url ->
                        if (index > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(novaGhostBorderColor())
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onHistoryClick(url) }
                                .padding(vertical = NovaSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 44dp clay icon well — the ledger-row contract.
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(novaClayWell()),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = novaTextSecondary(),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(NovaSpacing.md))
                            Text(
                                text = UrlValidator.displayUrl(url),
                                style = MaterialTheme.typography.bodyMedium,
                                color = novaPrimaryInk(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = novaTextTertiary(),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Decodes the value `WebView.evaluateJavascript` hands back. The bridge
 * returns a JSON string literal ("…"), and the page script percent-encodes
 * its text so quotes/backslashes never need JS-string escaping.
 */
private fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    val trimmed = raw.trim()
    if (trimmed.length < 2 || !trimmed.startsWith("\"") || !trimmed.endsWith("\"")) return ""
    val body = trimmed.substring(1, trimmed.length - 1)
    return runCatching { java.net.URLDecoder.decode(body, "UTF-8") }.getOrDefault("")
}

/** "Add shortcut" action; 48dp target, ellipsis-safe label. */
@Composable
private fun AddShortcutButton(onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("shortcuts-add")
    ) {
        Icon(
            Icons.Rounded.Add,
            contentDescription = null,
            tint = novaPrimaryInk(),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(NovaSpacing.xs))
        Text(
            text = stringResource(R.string.shortcuts_add),
            style = MaterialTheme.typography.labelLarge,
            color = novaPrimaryInk(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * What the new-tab pin editor is open for: adding a brand-new tile, or editing
 * an existing one (rename / move / remove).
 */
private sealed interface ShortcutEditorTarget {
    data object Add : ShortcutEditorTarget
    data class Edit(val shortcut: Shortcut) : ShortcutEditorTarget
}

/** Best-fit glyph for a pin from its host; unknown hosts get a generic link. */
private fun shortcutIcon(url: String): androidx.compose.ui.graphics.vector.ImageVector {
    val host = runCatching { java.net.URI(url).host.orEmpty().lowercase() }.getOrDefault("")
    return when {
        host.contains("youtube") || host.contains("youtu.be") -> Icons.Rounded.PlayArrow
        host.contains("facebook") -> Icons.Rounded.Facebook
        host.contains("instagram") -> Icons.Rounded.PhotoCamera
        else -> Icons.Rounded.Link
    }
}

/**
 * Add / rename / move / remove one new-tab pin. Every mutation goes through the
 * settings ViewModel, so the list that renders is the list that is persisted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutEditorDialog(
    target: ShortcutEditorTarget,
    onDismiss: () -> Unit,
    onAdd: (url: String, title: String) -> Unit,
    onRename: (id: String, title: String) -> Unit,
    onMove: (id: String, offset: Int) -> Unit,
    onRemove: (id: String) -> Unit
) {
    val editing = target as? ShortcutEditorTarget.Edit
    var url by remember(target) { mutableStateOf(editing?.shortcut?.url.orEmpty()) }
    var title by remember(target) { mutableStateOf(editing?.shortcut?.title.orEmpty()) }

    NovaAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (editing == null) R.string.shortcuts_add_title
                    else R.string.shortcuts_edit_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.shortcuts_name)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (editing == null) {
                    // The URL is immutable once pinned: a pin that silently
                    // pointed somewhere else after an edit would be a trap.
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.shortcuts_url)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(NovaSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(NovaSpacing.xs)
                    ) {
                        TextButton(
                            onClick = { onMove(editing.shortcut.id, -1) },
                            colors = novaDialogButtonColors(),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.shortcuts_move_up))
                        }
                        TextButton(
                            onClick = { onMove(editing.shortcut.id, 1) },
                            colors = novaDialogButtonColors(),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.shortcuts_move_down))
                        }
                        TextButton(
                            onClick = {
                                onRemove(editing.shortcut.id)
                                onDismiss()
                            },
                            colors = novaDialogButtonColors(destructive = true),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_remove))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = editing != null || (url.isNotBlank() && title.isNotBlank()),
                onClick = {
                    if (editing == null) onAdd(url.trim(), title.trim())
                    else onRename(editing.shortcut.id, title.trim())
                    onDismiss()
                },
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = novaDialogButtonColors()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun ShortcutCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    // Card tile: lime glyph in a clay well, ghost border.
    // A long press opens the pin editor (rename / reorder / remove) — the tap
    // keeps its original meaning, navigating.
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .heightIn(min = 84.dp)
            .shadow(
                elevation = 4.dp,
                shape = shape,
                clip = false,
                ambientColor = NovaWarmShadowTight,
                spotColor = NovaWarmShadowTight
            )
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = NovaWarmShadowSoft,
                spotColor = NovaWarmShadowSoft
            )
            .clip(shape)
            .background(novaCardPedestal(), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .border(width = 1.dp, color = novaGhostBorderColor(), shape = shape)
    ) {
        Box(
            modifier = Modifier
                .padding(start = NovaSpacing.md, top = NovaSpacing.md)
                .size(36.dp)
                .clip(CircleShape)
                .background(novaClayWell()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = novaPapaya(),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.height(NovaSpacing.lg))
        // Bounded, weighted card text: two lines at 200% keep the whole
        // shortcut name readable instead of ellipsizing it into ambiguity.
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = novaPrimaryInk(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = NovaSpacing.md,
                    end = NovaSpacing.md,
                    bottom = NovaSpacing.md
                )
        )
    }
}

@Composable
private fun TabSwitcher(
    tabs: List<BrowserTab>,
    activeId: String,
    history: List<String>,
    showHistory: Boolean,
    favicons: Map<String, android.graphics.Bitmap>,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
    onToggleHistory: () -> Unit,
    onHistoryClick: (String) -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = novaBoneCanvas()) {
        Column(Modifier.fillMaxSize()) {
            NovaEditorialHeader(
                eyebrow = stringResource(R.string.browser_title),
                title = stringResource(
                    if (showHistory) R.string.shortcut_history else R.string.browser_tabs
                ),
                onBack = onDismiss,
                actions = {
                    TextButton(
                        onClick = onToggleHistory,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (showHistory) R.string.browser_tabs else R.string.shortcut_history
                            ),
                            color = novaPrimaryInk(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onNewTab,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.new_tab_title),
                            color = novaPrimaryInk(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            )
            Spacer(Modifier.height(NovaSpacing.sm))

            if (showHistory) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = NovaSpacing.screenMargin,
                        end = NovaSpacing.screenMargin,
                        top = NovaSpacing.sm,
                        bottom = NovaSpacing.xl
                    )
                ) {
                    if (history.isEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.browser_history_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = novaTextSecondary(),
                                modifier = Modifier.padding(vertical = NovaSpacing.md)
                            )
                        }
                    } else {
                        // openUrl dedupes history, so the URL is a stable key.
                        items(history, key = { it }) { url ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onHistoryClick(url) }
                                    .padding(vertical = NovaSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = novaTextSecondary()
                                )
                                Spacer(Modifier.width(NovaSpacing.md))
                                Text(
                                    text = UrlValidator.displayUrl(url),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = novaPrimaryInk(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    // Weighted so the URL shrinks beside the
                                    // icon instead of overlapping it at 200%.
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = NovaSpacing.screenMargin,
                        vertical = NovaSpacing.md
                    ),
                    horizontalArrangement = Arrangement.spacedBy(NovaSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    gridItems(tabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeId
                        // Blank VM titles (fresh tabs) resolve here: the
                        // placeholder is UI copy and lives at the render site.
                        val newTabLabel = stringResource(R.string.new_tab_title)
                        // Inverted luxury: active tab uses obsidian in light,
                        // raised clay after dark/AMOLED, with a lime border.
                        val activeTabBg = if (LocalNovaDarkTheme.current) {
                            novaClayWell()
                        } else {
                            novaObsidian()
                        }
                        val activeInk = if (isActive && !LocalNovaDarkTheme.current) {
                            novaOnObsidian()
                        } else {
                            novaPrimaryInk()
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isActive) activeTabBg else novaCardPedestal(),
                            border = if (isActive) BorderStroke(1.dp, novaPapaya().copy(alpha = 0.55f))
                            else BorderStroke(1.dp, novaGhostBorderColor()),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.2f)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onSelect(tab.id) }
                        ) {
                            Column(Modifier.padding(NovaSpacing.md)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val favicon = favicons[tab.id]
                                    if (favicon != null) {
                                        Image(
                                            bitmap = favicon.asImageBitmap(),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Language,
                                            contentDescription = null,
                                            tint = if (isActive) novaPapaya() else novaTextSecondary(),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(NovaSpacing.xs))
                                    Text(
                                        text = tab.title.ifBlank { newTabLabel },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = activeInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onClose(tab.id) },
                                        // 48dp touch target; the glyph stays 16dp.
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.browser_close_tab),
                                            tint = if (isActive) activeInk else novaTextSecondary(),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = tab.url?.let { UrlValidator.displayUrl(it) }
                                        ?: newTabLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isActive) activeInk.copy(alpha = 0.8f)
                                    else novaTextSecondary(),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    item {
                        NovaGhostCard(
                            onClick = onNewTab,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.2f)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.new_tab_title),
                                    tint = novaPapaya()
                                )
                                Spacer(Modifier.height(NovaSpacing.xs))
                                Text(
                                    text = stringResource(R.string.new_tab_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = novaTextSecondary()
                                )
                            }
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NovaSpacing.screenMargin)
                        .padding(top = NovaSpacing.xs, bottom = NovaSpacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onCloseAll,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            stringResource(R.string.browser_close_all),
                            color = novaTextSecondary()
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            stringResource(R.string.browser_done),
                            color = novaPrimaryInk()
                        )
                    }
                }
            }
        }
    }
}

/** In-page find bar (Via-style): live match count, previous/next, close. */
@Composable
private fun FindInPageBar(
    query: String,
    active: Int,
    total: Int,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(color = novaClayWell()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NovaSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.browser_find_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = novaTextSecondary(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = novaAccentText()
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = novaPrimaryInk()
                ),
                modifier = Modifier.weight(1f)
            )
            if (query.isNotBlank()) {
                Text(
                    text = if (total > 0) {
                        stringResource(
                            R.string.browser_find_matches,
                            active.coerceAtLeast(1),
                            total
                        )
                    } else {
                        stringResource(R.string.browser_find_none)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = novaTextSecondary()
                )
            }
            // 48dp touch targets; the glyphs stay at their default size.
            IconButton(onClick = onPrev, enabled = total > 0, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.browser_find_prev)
                )
            }
            IconButton(onClick = onNext, enabled = total > 0, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.browser_find_next)
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
    }
}

/** Saved pages overlay: open or delete a bookmark. */
@Composable
private fun BookmarksOverlay(
    bookmarks: List<Bookmark>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = novaBoneCanvas()) {
        Column(Modifier.fillMaxSize()) {
            NovaEditorialHeader(
                eyebrow = stringResource(R.string.browser_title),
                title = stringResource(R.string.browser_bookmarks),
                onBack = onDismiss
            )
            if (bookmarks.isEmpty()) {
                Text(
                    text = stringResource(R.string.browser_bookmarks_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = novaTextSecondary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.xl)
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = NovaSpacing.screenMargin,
                        end = NovaSpacing.screenMargin,
                        top = NovaSpacing.md,
                        bottom = NovaSpacing.xl
                    ),
                    verticalArrangement = Arrangement.spacedBy(NovaSpacing.sm)
                ) {
                    items(bookmarks, key = { it.url }) { bookmark ->
                        NovaGhostCard(
                            onClick = { onOpen(bookmark.url) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(NovaSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = novaPapaya()
                                )
                                Spacer(Modifier.width(NovaSpacing.md))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = bookmark.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = novaPrimaryInk(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = UrlValidator.displayUrl(bookmark.url),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = novaTextSecondary(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDelete(bookmark.url) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = novaTextSecondary()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Host-only key for de-duplicating a shortcut against a supported source.
 * Strips scheme, path/port and the common mobile/www subdomains so
 * `m.youtube.com` and `https://youtube.com` are the same site.
 */
internal fun normalizeSourceHost(url: String): String =
    url.substringAfter("://")
        .substringBefore('/')
        .substringBefore(':')
        .lowercase()
        .removePrefix("www.")
        .removePrefix("m.")
