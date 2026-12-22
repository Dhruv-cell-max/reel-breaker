package com.reelguard.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.reelguard.app.R
import com.reelguard.app.ui.dashboard.DashboardScreen
import com.reelguard.app.ui.insights.InsightsScreen
import com.reelguard.app.ui.permissions.PermissionsScreen
import com.reelguard.app.ui.protect.AllowanceScreen
import com.reelguard.app.ui.protect.ChangePinScreen
import com.reelguard.app.ui.protect.CheckpointScreen
import com.reelguard.app.ui.protect.CheckpointSettingsScreen
import com.reelguard.app.ui.settings.AboutScreen
import com.reelguard.app.ui.settings.AnalysisSettingsScreen
import com.reelguard.app.ui.settings.DetectionScreen
import com.reelguard.app.ui.settings.HistoryScreen
import com.reelguard.app.ui.settings.PreviewScreen
import com.reelguard.app.ui.settings.PrivacyScreen
import com.reelguard.app.ui.settings.SettingsScreen
import com.reelguard.app.ui.stats.DayScreen
import com.reelguard.app.ui.stats.StatisticsScreen
import kotlinx.coroutines.launch

object Routes {
    const val TODAY = "today"
    const val STATISTICS = "statistics"
    const val INSIGHTS = "insights"
    const val SETTINGS = "settings"
    const val ALLOWANCE = "allowance"
    const val CHECKPOINT_RAISE = "checkpoint/raise"
    const val CHECKPOINT_SETTINGS = "checkpoint/settings"
    const val CHECKPOINT_WEAKEN = "checkpoint/weaken"
    const val CHANGE_PIN = "pin"
    const val PERMISSIONS = "permissions"
    const val PRIVACY = "privacy"
    const val HISTORY = "history"
    const val DETECTION = "detection"
    const val ANALYSIS = "analysis"
    const val ABOUT = "about"
    const val PREVIEW = "preview/{kind}"
    const val DAY = "day/{epochDay}"

    fun preview(kind: String) = "preview/$kind"
    fun day(epochDay: Long) = "day/$epochDay"
}

/** Shows short confirmations that outlive the screen that caused them. */
class Messages(private val show: (String) -> Unit) {
    fun show(message: String) = show.invoke(message)
}

val LocalMessages = staticCompositionLocalOf { Messages {} }

private data class Tab(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int)

private val TABS = listOf(
    Tab(Routes.TODAY, R.string.nav_today, R.drawable.ic_today),
    Tab(Routes.STATISTICS, R.string.nav_statistics, R.drawable.ic_statistics),
    Tab(Routes.INSIGHTS, R.string.nav_insights, R.drawable.ic_insights),
    Tab(Routes.SETTINGS, R.string.nav_settings, R.drawable.ic_settings),
)

@Composable
fun MainNavigation(navController: androidx.navigation.NavHostController = rememberNavController()) {
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messages = remember {
        Messages { text ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(text)
            }
        }
    }

    CompositionLocalProvider(LocalMessages provides messages) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (TABS.any { it.route == route }) {
                    NavigationBar {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { navController.openTab(tab.route) },
                                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                label = { Text(stringResource(tab.label)) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Graph(navController, Modifier.padding(padding).consumeWindowInsets(padding))
        }
    }
}

private fun NavController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun Graph(nav: androidx.navigation.NavHostController, modifier: Modifier) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    NavHost(
        navController = nav,
        startDestination = Routes.TODAY,
        modifier = modifier,
        enterTransition = { fadeIn(tween(220)) },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(120)) },
    ) {
        composable(Routes.TODAY) { DashboardScreen(go = go, openTab = nav::openTab) }
        composable(Routes.STATISTICS) { StatisticsScreen(go = go) }
        composable(Routes.INSIGHTS) { InsightsScreen(go = go) }
        composable(Routes.SETTINGS) { SettingsScreen(go = go) }
        composable(Routes.ALLOWANCE) { AllowanceScreen(onBack = back, go = go) }
        composable(Routes.CHECKPOINT_RAISE) { CheckpointScreen(weaken = false, onClose = back) }
        composable(Routes.CHECKPOINT_WEAKEN) {
            // The proposed (easier) checkpoint is held by the settings screen underneath.
            val parent = remember(it) { nav.getBackStackEntry(Routes.CHECKPOINT_SETTINGS) }
            CheckpointScreen(
                weaken = true,
                onClose = { nav.popBackStack(Routes.SETTINGS, inclusive = false) },
                draftOwner = parent,
            )
        }
        composable(Routes.CHECKPOINT_SETTINGS) { CheckpointSettingsScreen(onBack = back, go = go) }
        composable(Routes.CHANGE_PIN) { ChangePinScreen(onBack = back) }
        composable(Routes.PERMISSIONS) { PermissionsScreen(onBack = back) }
        composable(Routes.PRIVACY) { PrivacyScreen(onBack = back) }
        composable(Routes.HISTORY) { HistoryScreen(onBack = back) }
        composable(Routes.DETECTION) { DetectionScreen(onBack = back) }
        composable(Routes.ANALYSIS) { AnalysisSettingsScreen(onBack = back) }
        composable(Routes.ABOUT) { AboutScreen(onBack = back) }
        composable(Routes.PREVIEW, arguments = listOf(navArgument("kind") { type = NavType.StringType })) {
            PreviewScreen(kind = it.arguments?.getString("kind").orEmpty(), onClose = back)
        }
        composable(Routes.DAY, arguments = listOf(navArgument("epochDay") { type = NavType.LongType })) {
            DayScreen(epochDay = it.arguments?.getLong("epochDay") ?: 0L, onBack = back)
        }
    }
}
