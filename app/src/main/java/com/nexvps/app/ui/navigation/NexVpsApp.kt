package com.nexvps.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nexvps.app.ui.screens.HomeScreen
import com.nexvps.app.ui.screens.OnboardingScreen
import com.nexvps.app.ui.screens.PlaceholderScreen
import com.nexvps.app.ui.screens.SplashScreen
import com.nexvps.app.ui.theme.Accent
import com.nexvps.app.ui.theme.SurfaceDark
import com.nexvps.app.ui.theme.SurfaceVariantDark

sealed class Route(val route: String, val label: String) {
    data object Splash : Route("splash", "Splash")
    data object Onboarding : Route("onboarding", "Onboarding")
    data object Home : Route("home", "Home")
    data object Terminal : Route("terminal", "Terminal")
    data object Files : Route("files", "Files")
    data object Apps : Route("apps", "Apps")
    data object More : Route("more", "More")
}

val bottomTabs = listOf(Route.Home, Route.Terminal, Route.Files, Route.Apps, Route.More)

@Composable
fun NexVpsApp() {
    val navController = rememberNavController()
    var onboardingDone by rememberSaveable { mutableStateOf(false) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = bottomTabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                BottomBar(currentRoute = currentRoute, navController = navController)
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Route.Splash.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Route.Splash.route) {
                SplashScreen(
                    onFinished = {
                        val next = if (onboardingDone) Route.Home.route else Route.Onboarding.route
                        navController.navigate(next) {
                            popUpTo(Route.Splash.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(Route.Onboarding.route) {
                OnboardingScreen(
                    onFinish = {
                        onboardingDone = true
                        navController.navigate(Route.Home.route) {
                            popUpTo(Route.Onboarding.route) { inclusive = true }
                        }
                    }
                )
            }
            composable(Route.Home.route) { HomeScreen() }
            composable(Route.Terminal.route) {
                PlaceholderScreen(
                    title = "Terminal",
                    message = "GNU Bash terminal dijadwalkan di Fase 3."
                )
            }
            composable(Route.Files.route) {
                PlaceholderScreen(
                    title = "Files",
                    message = "File manager dijadwalkan di Fase 4."
                )
            }
            composable(Route.Apps.route) {
                PlaceholderScreen(
                    title = "Apps",
                    message = "Package manager Alpine dijadwalkan di Fase 6."
                )
            }
            composable(Route.More.route) {
                PlaceholderScreen(
                    title = "More",
                    message = "Memory Manager, Service Manager, AI Manager, Settings, dan About dijadwalkan di fase berikutnya."
                )
            }
        }
    }
}

@Composable
private fun BottomBar(currentRoute: String?, navController: NavHostController) {
    NavigationBar(containerColor = SurfaceDark) {
        bottomTabs.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = {
                    navController.navigate(tab.route) {
                        popUpTo(Route.Home.route) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Text(text = tab.label.first().toString(), fontWeight = FontWeight.Bold) },
                label = { Text(text = tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent,
                    selectedTextColor = Accent,
                    indicatorColor = SurfaceVariantDark
                )
            )
        }
    }
}
