package com.lifeos.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lifeos.app.AppContainer
import com.lifeos.app.core.ui.BottomBar
import com.lifeos.app.core.ui.ProfessionBackground
import com.lifeos.app.core.ui.Tab
import com.lifeos.app.data.prefs.UserProfile
import com.lifeos.app.feature.account.AccountScreen
import com.lifeos.app.feature.assistant.AssistantScreen
import com.lifeos.app.feature.chat.ChatsScreen
import com.lifeos.app.feature.health.HealthScreen
import com.lifeos.app.feature.home.HomeScreen
import com.lifeos.app.feature.settings.SettingsScreen
import com.lifeos.app.feature.things.ScanScreen
import com.lifeos.app.feature.things.ThingsScreen

object Routes {
    const val Assistant = "assistant"
    const val Scan = "scan"
    const val Settings = "settings"
    const val Account = "account"
}

private val fullScreen = setOf(Routes.Assistant, Routes.Settings, Routes.Account)

@Composable
fun LifeOsRoot(container: AppContainer, profile: UserProfile) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    Box(Modifier.fillMaxSize()) {
        ProfessionBackground(profile.profession)
        NavHost(nav, startDestination = Tab.Home.route) {
            composable(Tab.Home.route) { HomeScreen(profile, onNavigate = { nav.go(it) }) }
            composable(Tab.Health.route) { HealthScreen(container) }
            composable(Tab.Chat.route) { ChatsScreen(onAccount = { nav.go(Routes.Account) }) }
            composable(Tab.Things.route) { ThingsScreen() }
            composable(Routes.Scan) { ScanScreen() }
            composable(Routes.Settings) { SettingsScreen(container, profile, onBack = { nav.popBackStack() }, onAccount = { nav.go(Routes.Account) }) }
            composable(Routes.Account) { AccountScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.Assistant) { AssistantScreen(onClose = { nav.popBackStack() }) }
        }
        if (route !in fullScreen) {
            Box(Modifier.align(Alignment.BottomCenter)) {
                BottomBar(profile.profession, route, onTab = { nav.go(it) }, onAssistant = { nav.navigate(Routes.Assistant) })
            }
        }
    }
}

private fun NavHostController.go(route: String) {
    if (route in fullScreen) { navigate(route); return }
    navigate(route) {
        popUpTo(Tab.Home.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
