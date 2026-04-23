package com.kozudigital.tilia.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.kozudigital.tilia.ui.common.PaionBottomBarOverlay
import com.kozudigital.tilia.ui.common.PaionDestination
import com.kozudigital.tilia.ui.dashboard.DashboardScreen
import com.kozudigital.tilia.ui.insights.InsightDetailScreen
import com.kozudigital.tilia.ui.insights.InsightsScreen
import com.kozudigital.tilia.ui.onboarding.OnboardingScreen
import com.kozudigital.tilia.ui.settings.SettingsScreen
import com.kozudigital.tilia.ui.trends.TrendsScreen

object PaionRoutes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val TRENDS = "trends"
    const val INSIGHTS = "insights"
    const val INSIGHT_DETAIL = "insight/{id}"
    const val SETTINGS = "settings"

    fun insightDetail(id: String): String = "insight/$id"
}

/**
 * Left-to-right ordering of the bottom-bar tabs. Used by the nav transitions
 * to pick slide direction — forward (R→L) when moving to a tab *after* the
 * current one, backward (L→R) when moving to a tab *before* it. Settings,
 * Onboarding, and InsightDetail sit "off-track" and animate as a fade so they
 * don't imply a tab shift.
 */
private val TAB_ORDER = listOf(
    PaionRoutes.DASHBOARD,
    PaionRoutes.TRENDS,
    PaionRoutes.INSIGHTS,
)

private const val SLIDE_DURATION_MS = 320
private const val FADE_DURATION_MS = 220

private fun NavBackStackEntry?.tabIndex(): Int? =
    this?.destination?.route?.let { TAB_ORDER.indexOf(it).takeIf { idx -> idx >= 0 } }

/**
 * Returns the horizontal direction a new entry should slide in from. Null when
 * either side isn't on the tab track (→ caller should fall back to fade only).
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSlideDirection(): SlideDirection? {
    val from = initialState.tabIndex() ?: return null
    val to = targetState.tabIndex() ?: return null
    if (from == to) return null
    return if (to > from) SlideDirection.Left else SlideDirection.Right
}

@Composable
fun PaionNavHost(
    navController: NavHostController,
    startDestination: String = PaionRoutes.ONBOARDING,
    modifier: Modifier = Modifier,
    onRequestHealthPermission: () -> Unit = {},
    onRevokeHealthPermission: () -> Unit = {},
) {
    val slideTween = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = SLIDE_DURATION_MS,
        easing = FastOutSlowInEasing,
    )
    val fadeTween = tween<Float>(
        durationMillis = FADE_DURATION_MS,
        easing = FastOutSlowInEasing,
    )

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Wrap the NavHost in a Box and overlay the bottom bar OUTSIDE the
    // animated area — this keeps the pill nav mounted & still while the
    // NavHost cross-fades / slides its destinations underneath it.
    Box(modifier = modifier.fillMaxSize()) {
        NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = Modifier.fillMaxSize(),
        enterTransition = {
            val dir = tabSlideDirection()
            if (dir != null) {
                slideIntoContainer(dir, slideTween) + fadeIn(fadeTween)
            } else {
                fadeIn(fadeTween)
            }
        },
        exitTransition = {
            val dir = tabSlideDirection()
            if (dir != null) {
                slideOutOfContainer(dir, slideTween) + fadeOut(fadeTween)
            } else {
                fadeOut(fadeTween)
            }
        },
        popEnterTransition = {
            val dir = tabSlideDirection()
            if (dir != null) {
                slideIntoContainer(dir, slideTween) + fadeIn(fadeTween)
            } else {
                fadeIn(fadeTween)
            }
        },
        popExitTransition = {
            val dir = tabSlideDirection()
            if (dir != null) {
                slideOutOfContainer(dir, slideTween) + fadeOut(fadeTween)
            } else {
                fadeOut(fadeTween)
            }
        },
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
            DashboardScreen(
                onNavigate = { navController.navigateTop(it) },
                onOpenSettings = { navController.navigate(PaionRoutes.SETTINGS) },
            )
        }
        composable(PaionRoutes.TRENDS) {
            TrendsScreen(
                onNavigate = { navController.navigateTop(it) },
                onOpenSettings = { navController.navigate(PaionRoutes.SETTINGS) },
            )
        }
        composable(PaionRoutes.INSIGHTS) {
            InsightsScreen(
                onNavigate = { navController.navigateTop(it) },
                onOpenInsight = { id ->
                    navController.navigate(PaionRoutes.insightDetail(id))
                },
                onOpenSettings = { navController.navigate(PaionRoutes.SETTINGS) },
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
        // Bottom nav rendered ABOVE the NavHost so transitions slide under it.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            PaionBottomBarOverlay(
                currentRoute = currentRoute,
                onNavigate = { navController.navigateTop(it) },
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

// Suppress the unused-import lint on [EnterTransition] / [ExitTransition] —
// kept so callers can reference the types when swapping spec overrides in.
@Suppress("unused")
private val KeepTransitionImports: Pair<EnterTransition?, ExitTransition?> = null to null
