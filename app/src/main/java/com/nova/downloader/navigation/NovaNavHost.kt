package com.nova.downloader.navigation

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nova.downloader.R
import com.nova.downloader.core.common.FirstRunState
import com.nova.downloader.core.designsystem.LocalReduceMotion
import com.nova.downloader.core.designsystem.NovaOnAccent
import com.nova.downloader.core.designsystem.NovaSpacing
import com.nova.downloader.core.designsystem.novaBoneCanvas
import com.nova.downloader.core.designsystem.novaCardPedestal
import com.nova.downloader.core.designsystem.novaGhostBorderColor
import com.nova.downloader.core.designsystem.novaPapayaFill
import com.nova.downloader.core.designsystem.novaTextSecondary
import com.nova.downloader.core.designsystem.reduceAwareSpec
import com.nova.downloader.core.designsystem.components.novaPrimaryInk
import com.nova.downloader.core.designsystem.components.NovaAlertDialog
import com.nova.downloader.core.designsystem.components.NovaEmptyState
import com.nova.downloader.core.designsystem.components.NovaTopBar
import com.nova.downloader.core.designsystem.components.novaDialogButtonColors
import com.nova.downloader.core.model.DownloadStatus
import com.nova.downloader.core.model.DownloadTask
import com.nova.downloader.core.model.LibraryItem
import com.nova.downloader.core.model.MediaFormat
import com.nova.downloader.feature.browser.BrowserScreen
import com.nova.downloader.feature.browser.BrowserSettingsScreen
import com.nova.downloader.feature.download.DownloadOptionsSheet
import com.nova.downloader.feature.download.DownloadSheetSelection
import com.nova.downloader.feature.download.DownloadSheetSelectionSaver
import com.nova.downloader.feature.download.PlaylistOptionsSheet
import com.nova.downloader.feature.downloads.DownloadDetailsScreen
import com.nova.downloader.feature.downloads.DownloadsScreen
import com.nova.downloader.feature.home.HomeScreen
import com.nova.downloader.feature.library.LibraryScreen
import com.nova.downloader.feature.player.NovaMiniPlayerHost
import com.nova.downloader.feature.player.PlayerScreen
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import com.nova.downloader.feature.settings.BackgroundSetupScreen
import com.nova.downloader.feature.settings.NotificationSettingsScreen
import com.nova.downloader.feature.settings.SettingsScreen
import com.nova.downloader.feature.settings.AppearanceSettingsScreen
import com.nova.downloader.feature.settings.DownloadsSettingsScreen
import com.nova.downloader.feature.settings.PermissionsSettingsScreen
import com.nova.downloader.feature.settings.SettingsViewModel
import com.nova.downloader.feature.settings.StoragePrivacySettingsScreen
import com.nova.downloader.feature.vault.VaultScreen

private const val NavigationAnimationMillis = 240

/** Honours Android "Remove animation / animation scale 0" accessibility setting. */
@Composable
private fun navigationAnimationMillis(): Int {
    val reduceMotion = LocalReduceMotion.current
    return if (reduceMotion) 0 else NavigationAnimationMillis
}

object Routes {
    const val SETTINGS = "settings"
    const val SETTINGS_APPEARANCE = "settings_appearance"
    const val SETTINGS_DOWNLOADS = "settings_downloads"
    const val SETTINGS_PERMISSIONS = "settings_permissions"
    const val SETTINGS_STORAGE_PRIVACY = "settings_storage_privacy"
    const val BROWSER_SETTINGS = "browser_settings"
    const val PLAYER = "player"
    const val VAULT = "vault"
    const val BACKGROUND_SETUP = "background_setup"
    const val FIRST_RUN_SETUP = "first_run_setup"
    const val NOTIFICATION_SETTINGS = "notification_settings"
    const val DOWNLOAD_DETAILS = "download_details/{taskId}"

    fun downloadDetails(id: String) = "download_details/$id"
}

@Composable
fun NovaNavHost(
    navController: NavHostController = rememberNavController(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    shared: NovaSharedViewModel = hiltViewModel()
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val navAnimMillis = navigationAnimationMillis()
    val page = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    val context = androidx.compose.ui.platform.LocalContext.current
    val firstRunEligible = remember(context) { FirstRunState.isEligible(context) }
    val setupGuideCompleted by settingsViewModel.setupGuideCompleted.collectAsStateWithLifecycle()
    var firstRunRouteHandled by remember { mutableStateOf(false) }

    LaunchedEffect(setupGuideCompleted) {
        if (
            shouldOpenFirstRunGuide(
                setupGuideCompleted = setupGuideCompleted,
                firstRunEligible = firstRunEligible,
                alreadyHandledThisProcess = firstRunRouteHandled
            )
        ) {
            firstRunRouteHandled = true
            navController.navigate(Routes.FIRST_RUN_SETUP) {
                launchSingleTop = true
            }
        }
    }

    // Links from other apps (share / link-chooser) or a Home hand-off put a
    // pending URL in the shared state: drive to the Browser destination once.
    // BrowserScreen consumes and clears it, which resets this effect.
    val pendingUrl by shared.pendingBrowserUrl.collectAsStateWithLifecycle()
    LaunchedEffect(pendingUrl, setupGuideCompleted) {
        if (pendingUrl != null && setupGuideCompleted == true) {
            navController.navigate(NovaDestination.Browser.route) {
                popUpTo(NovaDestination.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    // "Grab the copied link" banner: on each resume, look for a fresh http(s)
    // link in the clipboard (only while NOVA is foreground, per Android 10+).
    // Notification taps and the internal `am start --es nova_route …` hook
    // both arrive here. Collecting the shared flow (instead of reading the
    // launch Intent once) means a tap lands on Downloads even when NOVA is
    // already running and the activity is reused via onNewIntent.
    val pendingRoute by shared.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRoute, setupGuideCompleted) {
        val route = pendingRoute ?: return@LaunchedEffect
        if (setupGuideCompleted != true) return@LaunchedEffect
        navController.navigate(route) { launchSingleTop = true }
        shared.consumePendingRoute()
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var clipboardOffer by remember { mutableStateOf<String?>(null) }
    var dismissedUrl by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf<String?>(null)
    }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val candidate = clipboardUrl(context)
                if (candidate != null && candidate != dismissedUrl && candidate != clipboardOffer) {
                    clipboardOffer = candidate
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val routeNowPlaying by shared.nowPlaying.collectAsStateWithLifecycle()

    Scaffold(
        // Matches the Neo-Luxe screen canvas so the area behind the floating
        // glass pill is bone, never a white rectangular band.
        containerColor = novaBoneCanvas(),
        bottomBar = {
            // Hub screens keep the five-destination bar. Drill-downs and the
            // first-run guide use the back affordance as their only navigation.
            val route = currentRoute
            val hideBar = route in setOf(
                Routes.SETTINGS_APPEARANCE,
                Routes.SETTINGS_DOWNLOADS,
                Routes.SETTINGS_PERMISSIONS,
                Routes.SETTINGS_STORAGE_PRIVACY,
                Routes.BROWSER_SETTINGS,
                Routes.BACKGROUND_SETUP,
                Routes.FIRST_RUN_SETUP,
                Routes.NOTIFICATION_SETTINGS,
                // The player is a full-screen route: the floating bar and the
                // clipboard/link-grab banners have no place over video.
                Routes.PLAYER
            )
            if (!hideBar) {
                @OptIn(ExperimentalLayoutApi::class)
                val imeVisible = WindowInsets.isImeVisible
                Column(Modifier.fillMaxWidth()) {
                    NovaMiniPlayerHost(
                        item = routeNowPlaying,
                        visible = !imeVisible && route != Routes.PLAYER,
                        onOpenPlayer = {
                            navController.navigate(Routes.PLAYER) {
                                launchSingleTop = true
                            }
                        },
                        onDismiss = shared::clearNowPlaying
                    )
                    NovaBottomBar(navController)
                }
            }
        }
    ) { padding ->
        // The floating bar floats OVER the destination content, so the
        // Scaffold inset alone is not a guarantee: on a short bar / small
        // bottom inset it can be less than the clearance the last scrollable
        // row needs. Lift the content by the *shared* token as a floor only —
        // when the Scaffold already reserves the clearance, this adds 0dp and
        // never double-pads screens that apply the token to their own scroll.
        // Screens own their scroll clearance via NovaSpacing.bottomBarClearance;
        // the Scaffold inset is applied below, so no extra floor is added here
        // (that would double-pad the last items).
        val extraBottomClearance = 0.dp
        // The player owns the whole window: it hides the system bars and draws
        // video edge-to-edge, so the Scaffold's system-bar inset would leave a
        // bone strip above and below the picture. Every other route keeps it.
        val contentPadding = if (currentRoute == Routes.PLAYER) {
            PaddingValues(0.dp)
        } else {
            padding
        }
        Box(
            Modifier
                .padding(contentPadding)
                .padding(bottom = extraBottomClearance)
                .fillMaxWidth()
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // "Give a link, get a download" live feedback: resolving
                // spinner while the probe/extraction runs, then the started
                // receipt (or the options sheet, via shared.candidate below).
                val linkGrab by shared.linkGrab.collectAsStateWithLifecycle()
                if (currentRoute != Routes.PLAYER) {
                    LinkGrabBanner(
                        state = linkGrab,
                        onViewDownloads = {
                            shared.clearGrab()
                            navController.navigate(NovaDestination.Downloads.route) {
                                popUpTo(NovaDestination.Home.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onFinished = shared::clearGrab,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.sm)
                    )
                }
                // The clipboard hint belongs to the grab surfaces only. On
                // Downloads, Library, Settings and the player it repeated a
                // suggestion the user had already seen and pushed the real
                // content down on every destination.
                val showClipboard = currentRoute == NovaDestination.Home.route ||
                    currentRoute == NovaDestination.Browser.route
                if (showClipboard) clipboardOffer?.let { url ->
                    ClipboardGrabBanner(
                        url = url,
                        onOpen = {
                            clipboardOffer = null
                            dismissedUrl = url
                            // Grab straight into the resolver — the banner's
                            // own feedback (grab state) takes over from here.
                            shared.grabLink(url)
                        },
                        onDismiss = {
                            dismissedUrl = url
                            clipboardOffer = null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NovaSpacing.screenMargin, vertical = NovaSpacing.sm)
                    )
                }
                // The 720dp reading measure gives lists and forms a comfortable
                // line length on tablets. The player is not a reading surface:
                // in landscape that cap left bone strips beside the video, so
                // the player route fills the window. Downloads and Library are
                // media dashboards whose split-pane inspectors need the 840dp
                // threshold to be reachable at all; inside a 720dp cap those
                // panes could never open, so those two routes also fill the
                // window while every other route keeps the comfortable measure.
                val fullBleedRoute = currentRoute == Routes.PLAYER ||
                    currentRoute == NovaDestination.Downloads.route ||
                    currentRoute == NovaDestination.Library.route
                val hostWidthModifier = if (fullBleedRoute) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.widthIn(max = 720.dp).fillMaxSize()
                }
                Box(hostWidthModifier.clipToBounds()) {
                NavHost(
                    navController = navController,
                    startDestination = NovaDestination.Home.route,
                    enterTransition = {
                        val from = NovaDestination.fromRoute(initialState.destination.route)
                        val to = NovaDestination.fromRoute(targetState.destination.route)
                        val direction = if (from != null && to != null && to.ordinal < from.ordinal) {
                            SlideDirection.End
                        } else {
                            SlideDirection.Start
                        }
                        slideIntoContainer(
                            towards = direction,
                            animationSpec = tween(navAnimMillis, easing = FastOutSlowInEasing)
                        )
                    },
                    // Keep the background page drawn while the foreground page slides over it.
                    exitTransition = { ExitTransition.KeepUntilTransitionsFinished },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = {
                        slideOutOfContainer(
                            towards = SlideDirection.End,
                            animationSpec = tween(navAnimMillis, easing = FastOutSlowInEasing)
                        )
                    }
                ) {
                    composable(NovaDestination.Home.route) {
                        HomeScreen(
                            // The search well is the primary grab surface:
                            // "paste a link → download", browser only as fallback.
                            onGrabLink = { raw -> shared.grabLink(raw) },
                            // The live transfer card opens the Downloads queue.
                            onOpenDownloads = {
                                navController.navigate(NovaDestination.Downloads.route) {
                                    popUpTo(NovaDestination.Home.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = page
                        )
                    }
                    composable(NovaDestination.Browser.route) {
                        val pendingUrl by shared.pendingBrowserUrl.collectAsStateWithLifecycle()
                        val browsingDataVersion by shared.browsingDataVersion.collectAsStateWithLifecycle()

                        BrowserScreen(
                            onOpenBrowserSettings = { navController.navigate(Routes.BROWSER_SETTINGS) },
                            onOpenDownloadOptions = shared::selectCandidate,
                            externalUrl = pendingUrl,
                            onExternalUrlConsumed = shared::consumePendingBrowserUrl,
                            webViews = shared.webViews,
                            browsingDataVersion = browsingDataVersion
                        )
                    }
                    composable(NovaDestination.Downloads.route) {
                        DownloadsScreen(
                            onOpenDetails = { id ->
                                navController.navigate(Routes.downloadDetails(id))
                            },
                            onOpenSettings = {
                                navController.navigate(Routes.SETTINGS_DOWNLOADS)
                            },
                            onBrowse = {
                                navController.navigate(NovaDestination.Browser.route) {
                                    launchSingleTop = true
                                }
                            },
                            // One-tap playback straight from a completed row:
                            // hand the task to the shared now-playing state and
                            // open the player (same hand-off Library uses).
                            onPlay = { task: DownloadTask ->
                                shared.selectItem(
                                    LibraryItem(
                                        id = task.id,
                                        title = task.title,
                                        fileName = task.fileName,
                                        mimeType = task.mimeType,
                                        sizeBytes = task.totalBytes,
                                        localPath = task.destinationPath,
                                        addedAt = task.updatedAt
                                    )
                                )
                                navController.navigate(Routes.PLAYER)
                            },
                            modifier = page
                        )
                    }
                    composable(NovaDestination.Library.route) {
                        LibraryScreen(
                            onPlay = { item: LibraryItem ->
                                shared.selectItem(item)
                                navController.navigate(Routes.PLAYER)
                            },
                            onOpenVault = { navController.navigate(Routes.VAULT) },
                            onBrowse = {
                                navController.navigate(NovaDestination.Browser.route) {
                                    launchSingleTop = true
                                }
                            },
                            modifier = page
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenAppearance = {
                                navController.navigate(Routes.SETTINGS_APPEARANCE)
                            },
                            onOpenDownloads = {
                                navController.navigate(Routes.SETTINGS_DOWNLOADS)
                            },
                            onOpenPermissions = {
                                navController.navigate(Routes.SETTINGS_PERMISSIONS)
                            },
                            onOpenStoragePrivacy = {
                                navController.navigate(Routes.SETTINGS_STORAGE_PRIVACY)
                            }
                        )
                    }
                    composable(Routes.SETTINGS_APPEARANCE) {
                        AppearanceSettingsScreen(onBack = { navController.popBackStack() }, modifier = page)
                    }
                    composable(Routes.SETTINGS_DOWNLOADS) {
                        DownloadsSettingsScreen(onBack = { navController.popBackStack() }, modifier = page)
                    }
                    composable(Routes.SETTINGS_PERMISSIONS) {
                        PermissionsSettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenBackgroundSetup = { navController.navigate(Routes.BACKGROUND_SETUP) },
                            onOpenNotificationSettings = {
                                navController.navigate(Routes.NOTIFICATION_SETTINGS)
                            },
                            modifier = page
                        )
                    }
                    composable(Routes.SETTINGS_STORAGE_PRIVACY) {
                        StoragePrivacySettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenVault = { navController.navigate(Routes.VAULT) },
                            modifier = page
                        )
                    }
                    composable(Routes.BROWSER_SETTINGS) {
                        BrowserSettingsScreen(
                            onBack = { navController.popBackStack() },
                            onClearBrowsingData = { shared.clearBrowsingData(context) }
                        )
                    }
                    composable(Routes.BACKGROUND_SETUP) {
                        BackgroundSetupScreen(
                            onBack = { navController.popBackStack() },
                            onComplete = {
                                settingsViewModel.setSetupGuideCompleted()
                                navController.popBackStack()
                            },
                            modifier = page
                        )
                    }
                    composable(Routes.FIRST_RUN_SETUP) {
                        BackgroundSetupScreen(
                            onBack = {
                                settingsViewModel.setSetupGuideCompleted()
                                navController.popBackStack()
                            },
                            onComplete = {
                                settingsViewModel.setSetupGuideCompleted()
                                navController.popBackStack()
                            },
                            autoRequestNotifications = true,
                            modifier = page
                        )
                    }
                    composable(Routes.NOTIFICATION_SETTINGS) {
                        NotificationSettingsScreen(onBack = { navController.popBackStack() }, modifier = page)
                    }
                    composable(Routes.VAULT) {
                        VaultScreen(
                            onBack = { navController.popBackStack() },
                            onOpenLibrary = {
                                navController.navigate(NovaDestination.Library.route) {
                                    popUpTo(Routes.SETTINGS) { inclusive = true }
                                }
                            },
                            onPlay = { item: LibraryItem ->
                                shared.selectItem(item)
                                navController.navigate(Routes.PLAYER)
                            },
                            modifier = page
                        )
                    }
                    composable(Routes.DOWNLOAD_DETAILS) { entry ->
                        DownloadDetailsScreen(
                            taskId = entry.arguments?.getString("taskId").orEmpty(),
                            onBack = { navController.popBackStack() },
                            onPlay = { task ->
                                shared.selectItem(
                                    LibraryItem(
                                        id = task.id,
                                        title = task.title,
                                        fileName = task.fileName,
                                        mimeType = task.mimeType,
                                        sizeBytes = task.totalBytes,
                                        localPath = task.destinationPath,
                                        addedAt = task.updatedAt
                                    )
                                )
                                navController.navigate(Routes.PLAYER)
                            },
                            modifier = page
                        )
                    }
                    composable(Routes.PLAYER) {
                        val item by shared.nowPlaying.collectAsStateWithLifecycle()
                        val preview by shared.previewStream.collectAsStateWithLifecycle()
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val stream = preview
                        if (stream != null) {
                            // Play-before-download: a stream preview has no local
                            // file — the service player fetches it with the page
                            // context replayed (Referer + cookies). The system back
                            // gesture must clear the preview state exactly like the
                            // top-bar back button, or a stale previewStream would
                            // shadow the next Library play.
                            androidx.activity.compose.BackHandler {
                                shared.clearPreview()
                                navController.popBackStack()
                            }
                            PlayerScreen(
                                item = LibraryItem(
                                    id = "preview",
                                    title = stream.title,
                                    fileName = "",
                                    mimeType = if (stream.isAudio) "audio/mpeg" else "video/mp4",
                                    sizeBytes = 0L,
                                    localPath = ""
                                ),
                                onBack = {
                                    shared.clearPreview()
                                    navController.popBackStack()
                                },
                                onShare = {},
                                onDelete = {},
                                isPreview = true,
                                modifier = page
                            )
                        } else if (item != null && item!!.localPath.isNotBlank()) {
                            PlayerScreen(
                                item = item!!,
                                onBack = { navController.popBackStack() },
                                onShare = { shared.shareIntent(context)?.let(context::startActivity) },
                                onDelete = {
                                    shared.deleteCurrent()
                                    navController.popBackStack()
                                },
                                onRename = if (item!!.inVault) {
                                    // Vault filenames are ciphertext/internal
                                    // paths; the player must not expose a
                                    // rename that would break restore names.
                                    null
                                } else {
                                    { newTitle -> shared.renameCurrent(newTitle) }
                                },
                                // Previous/next and the portrait Up-next list
                                // hand the next public row to the shared
                                // now-playing state; the route stays put and
                                // the screen re-binds to the new item.
                                onPlayItem = { next -> shared.selectItem(next) },
                                modifier = page
                            )
                        } else {
                            // Neither a preview stream nor a playable item:
                            // deep links and stale state land here. An honest
                            // empty state with the top-bar back affordance
                            // instead of a blank white page.
                            Column(page) {
                                NovaTopBar(
                                    title = stringResource(R.string.player_title),
                                    onBack = { navController.popBackStack() }
                                )
                                NovaEmptyState(
                                    icon = Icons.Rounded.PlayCircle,
                                    title = stringResource(R.string.player_empty_title),
                                    subtitle = stringResource(R.string.player_empty_subtitle),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Link-grab + browser hand-off: the options sheet lives at the
            // navigation level so a grab from ANY surface (Home address bar,
            // clipboard CTA, share-in) shows the same honest sheet — not
            // only a detection inside the Browser destination.
            val candidate by shared.candidate.collectAsStateWithLifecycle()
            val playlist by shared.playlist.collectAsStateWithLifecycle()
            val requestNotifications = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* The app stays coherent whether or not the user grants it. */ }
            // The sheet's selection outlives the sheet itself, so a preview
            // round-trip (sheet hidden while the player is on screen) comes
            // back to the exact same picked streams and "More formats" state.
            val sheetSelection = androidx.compose.runtime.saveable.rememberSaveable(
                candidate?.pageUrl,
                saver = DownloadSheetSelectionSaver
            ) {
                DownloadSheetSelection()
            }
            // The player is a full-screen route: a modal sheet left mounted
            // over it re-dims the screen and can steal the back gesture. Hide
            // it while the player route is current and re-show it on return.
            val playerOnTop = currentRoute == Routes.PLAYER
            // Duplicate prompt: the user is about to start a download that is
            // already in the queue or the library. Choosing is the point —
            // silently reusing a finished file and silently queueing a second
            // copy are both wrong defaults.
            val duplicate by shared.duplicate.collectAsStateWithLifecycle()
            duplicate?.let { prompt ->
                val existing = prompt.existing
                val completed = existing.status == DownloadStatus.COMPLETED &&
                    existing.destinationPath.isNotBlank()
                NovaAlertDialog(
                    onDismissRequest = shared::clearDuplicate,
                    title = { Text(stringResource(R.string.duplicate_title)) },
                    text = { Text(existing.title) },
                    confirmButton = {
                        if (completed) {
                            TextButton(
                                onClick = {
                                    if (shared.openDuplicate(existing)) {
                                        navController.navigate(Routes.PLAYER)
                                    }
                                },
                                colors = novaDialogButtonColors()
                            ) { Text(stringResource(R.string.duplicate_open)) }
                        } else {
                            TextButton(
                                onClick = { shared.resumeDuplicate(existing) },
                                colors = novaDialogButtonColors()
                            ) {
                                Text(stringResource(R.string.duplicate_resume))
                            }
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(
                                onClick = shared::downloadAgain,
                                colors = novaDialogButtonColors()
                            ) {
                                Text(stringResource(R.string.duplicate_again))
                            }
                            TextButton(
                                onClick = shared::clearDuplicate,
                                colors = novaDialogButtonColors()
                            ) {
                                Text(stringResource(R.string.action_keep))
                            }
                        }
                    }
                )
            }
            if (!playerOnTop) candidate?.let { selectedMedia ->
                DownloadOptionsSheet(
                    candidate = selectedMedia,
                    onDismiss = shared::clearCandidate,
                    onStart = { _, _ -> },
                    selection = sheetSelection,
                    supportedOutputProfiles = shared.supportedOutputProfiles(),
                    onStartFormatOptions = { media, format, quality, outputProfile, bitrateKbps, subtitle, burn ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        shared.startDownload(
                            format = format,
                            quality = quality,
                            media = media,
                            outputProfile = outputProfile,
                            audioBitrateKbps = bitrateKbps,
                            burnSubtitle = subtitle.takeIf { burn }
                        )
                        shared.clearCandidate()
                        navController.navigate(NovaDestination.Downloads.route) {
                            popUpTo(NovaDestination.Browser.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onStartSubtitle = shared::startSubtitleDownload,
                    // Play before download: long-press a format tile. The
                    // candidate stays set — the sheet is hidden by the route
                    // check above, not dismissed, so Back returns to it.
                    onPreview = { media ->
                        shared.preview(media)
                        navController.navigate(Routes.PLAYER)
                    }
                )
            }
            if (!playerOnTop) playlist?.let { activePlaylist ->
                PlaylistOptionsSheet(
                    playlist = activePlaylist,
                    onDismiss = shared::clearPlaylist,
                    supportedOutputProfiles = shared.supportedOutputProfiles(),
                    onQueueSelectedWithOptions = { chosen, profile, bitrateKbps ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        shared.startPlaylistDownload(
                            entries = chosen,
                            outputProfile = profile,
                            audioBitrateKbps = bitrateKbps
                        )
                        navController.navigate(NovaDestination.Downloads.route) {
                            popUpTo(NovaDestination.Browser.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            }
        }
    }
}

@Composable
fun NovaBottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val navAnimMillis = navigationAnimationMillis()
    val fontScale = LocalDensity.current.fontScale
    val currentRoute = backStackEntry?.destination?.route
    val selectedRoute = when (currentRoute) {
        Routes.SETTINGS,
        Routes.SETTINGS_APPEARANCE,
        Routes.SETTINGS_DOWNLOADS,
        Routes.SETTINGS_PERMISSIONS,
        Routes.SETTINGS_STORAGE_PRIVACY,
        Routes.FIRST_RUN_SETUP,
        Routes.NOTIFICATION_SETTINGS,
        Routes.BACKGROUND_SETUP -> Routes.SETTINGS
        else -> NovaDestination.fromRoute(currentRoute)?.route ?: NovaDestination.Home.route
    }
    // Keep all five visual slots and their click routes in the same stable
    // table. Splitting Settings into a separate composable path made the last
    // two icon-only slots needlessly easy to mis-wire during recomposition.
    val items = remember {
        listOf(
            NovaBottomBarSpec(
                route = NovaDestination.Home.route,
                labelRes = NovaDestination.Home.labelRes,
                outlineIcon = Icons.Outlined.Home
            ),
            NovaBottomBarSpec(
                route = NovaDestination.Browser.route,
                labelRes = NovaDestination.Browser.labelRes,
                outlineIcon = Icons.Outlined.Public
            ),
            NovaBottomBarSpec(
                route = NovaDestination.Downloads.route,
                labelRes = NovaDestination.Downloads.labelRes,
                outlineIcon = Icons.Outlined.Download
            ),
            NovaBottomBarSpec(
                route = NovaDestination.Library.route,
                labelRes = NovaDestination.Library.labelRes,
                outlineIcon = Icons.Outlined.VideoLibrary
            ),
            NovaBottomBarSpec(
                route = Routes.SETTINGS,
                labelRes = R.string.settings_title,
                outlineIcon = Icons.Outlined.Settings
            )
        )
    }

    // Floating capsule, per the design contract: detached from the canvas,
    // soft warm shadow, 32dp radius, 16dp side margins. The gesture inset is
    // outside the capsule so it floats above the system bar instead of being
    // stretched edge-to-edge.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = novaCardPedestal(),
            border = BorderStroke(1.dp, novaGhostBorderColor()),
            // Flat by default: the hairline does the separating, a whisper of
            // shadow keeps the dock legible over media-heavy canvases.
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 6.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    key(item.route) {
                        val isSelected = selectedRoute == item.route
                        // Re-selecting the tab that owns a sub-route (Vault,
                        // Player, Settings children, download details) must pop
                        // back to the tab root instead of doing nothing.
                        val atRoot = currentRoute == item.route
                        NovaBottomBarItem(
                            selected = isSelected,
                            label = stringResource(item.labelRes),
                            icon = item.outlineIcon,
                            fontScale = fontScale,
                            animationMillis = navAnimMillis,
                            onClick = {
                                if (!atRoot) {
                                    navController.navigateBottomBarRoute(item.route)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun NavHostController.navigateBottomBarRoute(route: String) {
    // No saveState/restoreState: the saved back stack used to restore a
    // sub-route (Vault, Player, Settings child) on top of the tab, so tapping
    // Library from Vault re-opened Vault instead of Library. A tab tap now
    // always lands on that tab's root.
    navigate(route) {
        popUpTo(NovaDestination.Home.route) { inclusive = false }
        launchSingleTop = true
    }
}

private data class NovaBottomBarSpec(
    val route: String,
    val labelRes: Int,
    val outlineIcon: ImageVector
)

@Composable
private fun NovaBottomBarItem(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    fontScale: Float,
    animationMillis: Int,
    onClick: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    // The selected destination is one full lime pill: on-accent icon + label
    // inside it. Unselected destinations keep the icon alone, so the pill is
    // the only lime signal in the dock.
    val fill by animateColorAsState(
        targetValue = if (selected) novaPapayaFill() else Color.Transparent,
        animationSpec = reduceAwareSpec(reduceMotion, animationMillis),
        label = "bottomNavFill"
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) NovaOnAccent else novaTextSecondary(),
        animationSpec = reduceAwareSpec(reduceMotion, animationMillis),
        label = "bottomNavTint"
    )
    // The expanded pill must still fit beside four icon slots on a 360dp dock
    // at 200% system text, so the visible label keeps the 12sp size floor.
    val labelSize = (12f / fontScale).coerceAtLeast(5f).sp
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(fill)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(24.dp)
            )
            AnimatedVisibility(
                visible = selected,
                enter = if (reduceMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(animationMillis)) + expandHorizontally(
                        animationSpec = tween(animationMillis),
                        expandFrom = Alignment.Start
                    )
                },
                exit = if (reduceMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(animationMillis)) + shrinkHorizontally(
                        animationSpec = tween(animationMillis),
                        shrinkTowards = Alignment.Start
                    )
                }
            ) {
                Text(
                    text = label,
                    color = contentTint,
                    fontSize = labelSize,
                    lineHeight = (labelSize.value * 1.15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
