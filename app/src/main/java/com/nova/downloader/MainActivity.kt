package com.nova.downloader

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.downloader.core.common.UrlValidator
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.core.vault.VaultSession
import com.nova.downloader.engine.downloader.DownloadNotifications
import com.nova.downloader.feature.settings.SettingsViewModel
import com.nova.downloader.navigation.NovaApp
import com.nova.downloader.navigation.NovaSharedViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var vaultSession: VaultSession

    // Activity-scoped: the same instance NovaNavHost binds through hiltViewModel().
    private val shared: NovaSharedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Opt into the display's highest refresh rate: Compose animations and the
        // nav indicator then render at 90/120 Hz instead of being pinned to 60.
        enableHighestRefreshRate()

        // Edge-to-edge with system insets respected: the bottom bar stays above
        // gesture navigation and the floating download button clears the toolbar.
        enableEdgeToEdge()
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        // Links shared from other apps (ACTION_SEND) or opened via the system
        // chooser (ACTION_VIEW) go straight into the grab pipeline: direct
        // media starts immediately, supported pages surface their formats,
        // and only the fallback opens the browser.
        routeIncomingLink(intent)
        routeFromNotification(intent)

        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                // "dark", "amoled" and any unexpected value default to the
                // Graphite canvas instead of falling back to a light flash.
                else -> true
            }
            val amoled = settings.themeMode == "amoled"
            SideEffect {
                // Status and navigation icons track the theme together, or
                // the nav-bar glyphs stay stale after a theme switch. AMOLED
                // is a dark theme, so both light-appearance flags stay false.
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
            // In-app text size is a multiplier on top of the user's system
            // font scale — never a replacement, so accessibility settings are
            // preserved. Applied above the theme so every sp text style and
            // every dp-independent measurement scales together.
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale * settings.fontScale
                )
            ) {
                NovaTheme(darkTheme = darkTheme, amoled = amoled) {
                    NovaApp()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTask launch mode: NOVA already running → route the new link.
        routeIncomingLink(intent)
        routeFromNotification(intent)
    }

    override fun onStop() {
        // App background (including the credential sheet and screen off): drop
        // the vault keyset and let PlaybackService close any vault channel.
        // Trusted in-vault system pickers / SAF dialogs set a bounded grace window.
        val power = getSystemService(POWER_SERVICE) as? android.os.PowerManager
        val isInteractive = power?.isInteractive != false
        vaultSession.onHostStopped(isInteractive = isInteractive)
        super.onStop()
    }

    private fun routeIncomingLink(intent: Intent?) {
        val url = extractSharedUrl(intent) ?: return
        if (UrlValidator.isSafe(url)) shared.grabLink(url)
    }

    /** Notification tap → deep link handled by NovaNavHost. */
    private fun routeFromNotification(intent: Intent?) {
        val route = intent?.getStringExtra(DownloadNotifications.EXTRA_ROUTE) ?: return
        shared.requestRoute(route)
        intent.removeExtra(DownloadNotifications.EXTRA_ROUTE)
    }

    private fun extractSharedUrl(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND ->
                (intent.getStringExtra(Intent.EXTRA_TEXT) ?: "")
                    .split(Regex("\\s+"))
                    .firstOrNull { it.startsWith("http", ignoreCase = true) }
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
    }

    private fun enableHighestRefreshRate() {
        runCatching {
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                windowManager.defaultDisplay
            }
            val best = display?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
            val attributes = window.attributes
            attributes.preferredDisplayModeId = best.modeId
            attributes.preferredRefreshRate = best.refreshRate
            window.attributes = attributes
        }
    }
}
