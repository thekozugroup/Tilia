package com.paion.health.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.paion.health.ui.common.PaionDestination
import com.paion.health.ui.dashboard.DashboardScreen
import com.paion.health.ui.insights.InsightDetailScreen
import com.paion.health.ui.insights.InsightsScreen
import com.paion.health.ui.onboarding.OnboardingScreen
import com.paion.health.ui.settings.SettingsScreen
import com.paion.health.ui.trends.TrendsScreen

object PaionRoutes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val TRENDS = "trends"
    const val INSIGHTS = "insights"
    const val INSIGHT_DETAIL = "insight/{id}"
    const val SETTINGS = "settings"

    fun insightDetail(id: String): String = "insight/$id"
}

@Composable
fun PaionNavHost(
    navController: NavHostController,
    startDestination: String = PaionRoutes.ONBOARDING,
    modifier: Modifier = Modifier,
    onRequestHealthPermission: () -> Unit = {},
    onRevokeHealthPermission: () -> Unit = {},
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier.fillMaxSize(),
        enterTransition = {
            slideInHorizontally(tween(350)) { it / 6 } + fadeIn(tween(350))
        },
        exitTransition = { fadeOut(tween(200)) },
        popEnterTransition = { fadeIn(tween(200)) },
        popExitTransition = {
            slideOutHorizontally(tween(350)) { it / 6 } + fadeOut(tween(300))
        }
    ) {
        composable(PaionRoutes.ONBOARDING) {
            OnboardingScreen(
                onComplete = {
                    navController.navigate(PaionRoutes.DASHBOARD) {
                        popUpTo(PaionRoutes.ONBOARDING) { inclusive = true }
                    }
                },
                onRequestHealthPermission = onRequestHealthPermission,
            )
        }
        composable(PaionRoutes.DASHBOARD) {
            DashboardScreen(onNavigate = { navController.navigateTop(it) })
        }
        composable(PaionRoutes.TRENDS) {
            TrendsScreen(onNavigate = { navController.navigateTop(it) })
        }
        composable(PaionRoutes.INSIGHTS) {
            InsightsScreen(
                onNavigate = { navController.navigateTop(it) },
                onOpenInsight = { id ->
                    navController.navigate(PaionRoutes.insightDetail(id))
                },
            )
        }
        composable(
            route = PaionRoutes.INSIGHT_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) {
            InsightDetailScreen(onBack = { navController.popBackStack() })
        }
        composable(PaionRoutes.SETTINGS) {
            SettingsScreen(
                onNavigate = { navController.navigateTop(it) },
                onRevokeHealthPermission = onRevokeHealthPermission,
            )
        }
    }
}

private fun NavHostController.navigateTop(dest: PaionDestination) {
    val route = when (dest) {
        PaionDestination.Dashboard -> PaionRoutes.DASHBOARD
        PaionDestination.Trends -> PaionRoutes.TRENDS
        PaionDestination.Insights -> PaionRoutes.INSIGHTS
        PaionDestination.Settings -> PaionRoutes.SETTINGS
    }
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
