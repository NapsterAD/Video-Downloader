package com.nova.downloader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.unit.dp
import com.nova.downloader.core.designsystem.NovaTheme
import com.nova.downloader.navigation.NovaBottomBar
import com.nova.downloader.navigation.NovaDestination
import com.nova.downloader.navigation.Routes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies the browser-first, four-destination navigation shell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NovaNavigationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottom_bar_switches_between_destinations() {
        composeRule.setContent {
            NovaTheme {
                val navController = rememberNavController()
                Scaffold(
                    bottomBar = { NovaBottomBar(navController) }
                ) { padding ->
                    NavHost(navController, NovaDestination.Home.route, Modifier.padding(padding)) {
                        composable(NovaDestination.Home.route) { Text("Home screen") }
                        composable(NovaDestination.Browser.route) { Text("Browser screen") }
                        composable(NovaDestination.Downloads.route) { Text("Downloads screen") }
                        composable(NovaDestination.Library.route) { Text("Library screen") }
                        composable(Routes.SETTINGS) { Text("Settings screen") }
                    }
                }
            }
        }

        composeRule.onNodeWithText("Home screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Home").assertIsSelected()
        composeRule.onNodeWithContentDescription("Home").assertHeightIsEqualTo(48.dp)
        // Only the selected destination expands into an icon + label pill; the
        // other four stay icon-only so the dock keeps its five-slot geometry.
        composeRule.onAllNodesWithText("Home").assertCountEquals(1)
        composeRule.onAllNodesWithText("Browser").assertCountEquals(0)
        composeRule.onAllNodesWithText("Downloads").assertCountEquals(0)
        composeRule.onAllNodesWithText("Library").assertCountEquals(0)
        composeRule.onAllNodesWithText("Settings").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Downloads").performClick()
        composeRule.onNodeWithText("Downloads screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Downloads").assertIsSelected()
        composeRule.onAllNodesWithText("Downloads").assertCountEquals(1)
        composeRule.onAllNodesWithText("Home").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Home").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Library").performClick()
        composeRule.onNodeWithText("Library screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Library").assertIsSelected()
        composeRule.onNodeWithContentDescription("Settings").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Settings screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsSelected()
        composeRule.onNodeWithContentDescription("Library").assertIsNotSelected()
        // Regression: returning through the adjacent Library slot must never
        // dispatch the Settings route or leave Settings selected.
        composeRule.onNodeWithContentDescription("Library").performClick()
        composeRule.onNodeWithText("Library screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Library").assertIsSelected()
        composeRule.onNodeWithContentDescription("Settings").assertIsNotSelected()
        composeRule.onNodeWithContentDescription("Browser").performClick()
        composeRule.onNodeWithText("Browser screen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Home").performClick()
        composeRule.onNodeWithText("Home screen").assertIsDisplayed()
    }

    @Test
    fun tab_reselect_pops_a_child_route_back_to_its_root() {
        composeRule.setContent {
            NovaTheme {
                val navController = rememberNavController()
                Scaffold(
                    bottomBar = { NovaBottomBar(navController) }
                ) { padding ->
                    NavHost(navController, NovaDestination.Home.route, Modifier.padding(padding)) {
                        composable(NovaDestination.Home.route) { Text("Home screen") }
                        composable(NovaDestination.Library.route) {
                            Column {
                                Text("Library screen")
                                Button(onClick = { navController.navigate(Routes.VAULT) }) {
                                    Text("Open vault")
                                }
                            }
                        }
                        composable(Routes.VAULT) { Text("Vault screen") }
                    }
                }
            }
        }

        composeRule.onNodeWithContentDescription("Library").performClick()
        composeRule.onNodeWithText("Library screen").assertIsDisplayed()
        composeRule.onNodeWithText("Open vault").performClick()
        composeRule.onNodeWithText("Vault screen").assertIsDisplayed()
        // The Library slot stays highlighted on its Vault child, so a second
        // tap used to do nothing. It must pop back to Library now.
        composeRule.onNodeWithContentDescription("Library").performClick()
        composeRule.onNodeWithText("Library screen").assertIsDisplayed()
        composeRule.onNodeWithText("Vault screen").assertDoesNotExist()
    }

    @Test
    fun theme_renders_in_dark_mode() {
        composeRule.setContent {
            NovaTheme(darkTheme = true) { Text("Dark NOVA") }
        }
        composeRule.onNodeWithText("Dark NOVA").assertIsDisplayed()
    }
}
