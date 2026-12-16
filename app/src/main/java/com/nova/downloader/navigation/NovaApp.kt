package com.nova.downloader.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.nova.downloader.feature.design.AnimatedSplashScreen

@Composable
fun NovaApp() {
    var showSplash by rememberSaveable { mutableStateOf(true) }

    Box(Modifier.fillMaxSize()) {
        // Compose the destination underneath the intro: the splash wordmark
        // docks onto the real Home header, so the cross-dissolve reveals a
        // screen that is already laid out at the same coordinates.
        NovaNavHost(navController = rememberNavController())
        if (showSplash) {
            AnimatedSplashScreen(onFinished = { showSplash = false })
        }
    }
}
