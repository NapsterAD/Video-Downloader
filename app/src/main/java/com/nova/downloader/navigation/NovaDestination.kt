package com.nova.downloader.navigation

import com.nova.downloader.R

/**
 * The four content destinations. Settings is a fifth bottom-bar slot wired
 * through Routes.SETTINGS, not a NovaDestination, because its drill-down
 * children (Appearance, Downloads, Permissions, Storage) share one tab root.
 */
enum class NovaDestination(val route: String, val label: String, val labelRes: Int) {
    Home("home", "Home", R.string.nav_home),
    Browser("browser", "Browser", R.string.nav_browser),
    Downloads("downloads", "Downloads", R.string.nav_downloads),
    Library("library", "Library", R.string.nav_library);

    companion object {
        /** Parent tab for every route, including detail/settings sub-routes. */
        fun fromRoute(route: String?): NovaDestination? = when {
            route == null -> null
            route == Routes.BROWSER_SETTINGS -> Browser
            route == Routes.VAULT || route == Routes.PLAYER -> Library
            route.startsWith(Routes.DOWNLOAD_DETAILS.substringBefore('{')) -> Downloads
            else -> entries.firstOrNull { it.route == route }
        }
    }
}
