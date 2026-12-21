package com.healthtrackai.app.core.navigation

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.healthtrackai.app.feature.account.AccountRoute
import com.healthtrackai.app.feature.auth.AuthRoute
import com.healthtrackai.app.feature.dashboard.DashboardRoute
import com.healthtrackai.app.core.designsystem.ThemeMode

private const val DASHBOARD_ROUTE = "dashboard"
private const val AUTH_ROUTE = "auth"
private const val ACCOUNT_ROUTE = "account"

@Composable
fun HealthTrackNavHost(
    navController: NavHostController = rememberNavController(),
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    smartAlertId: String? = null,
) {
    NavHost(
        navController = navController,
        startDestination = DASHBOARD_ROUTE,
        enterTransition = { fadeIn(animationSpec = tween(220)) },
        exitTransition = { fadeOut(animationSpec = tween(220)) },
        popEnterTransition = { fadeIn(animationSpec = tween(220)) },
        popExitTransition = { fadeOut(animationSpec = tween(220)) },
    ) {
        composable(DASHBOARD_ROUTE) {
            DashboardRoute(
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                smartAlertId = smartAlertId,
                onNavigate = { destination ->
                    when (destination) {
                        RootNavigationDestination.AUTH -> navController.navigate(AUTH_ROUTE) {
                            launchSingleTop = true
                        }
                        RootNavigationDestination.ACCOUNT -> navController.navigate(ACCOUNT_ROUTE) {
                            launchSingleTop = true
                        }
                    }
                },
            )
        }
        composable(AUTH_ROUTE,
            enterTransition = { slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(250)) },
            exitTransition = { fadeOut(tween(220)) },
            popEnterTransition = { fadeIn(tween(250)) },
            popExitTransition = { slideOutHorizontally(tween(320)) { it / 5 } + fadeOut(tween(250)) },
        ) {
            AuthRoute(
                onAuthenticated = {
                    val popped = navController.popBackStack(DASHBOARD_ROUTE, inclusive = false)
                    if (!popped) {
                        navController.navigate(DASHBOARD_ROUTE) {
                            popUpTo(DASHBOARD_ROUTE) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
            )
        }
        composable(ACCOUNT_ROUTE,
            enterTransition = { slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(250)) },
            exitTransition = { fadeOut(tween(220)) },
            popEnterTransition = { fadeIn(tween(250)) },
            popExitTransition = { slideOutHorizontally(tween(320)) { it / 5 } + fadeOut(tween(250)) },
        ) {
            AccountRoute(
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(AUTH_ROUTE) },
                onSignedOut = {
                    navController.popBackStack(DASHBOARD_ROUTE, inclusive = false)
                },
            )
        }
    }
}
