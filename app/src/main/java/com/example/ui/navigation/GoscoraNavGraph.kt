package com.example.ui.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.ApiSetupScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MatchDetailScreen
import com.example.ui.screens.MatchesScreen
import com.example.ui.screens.PredictionsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.state.GoscoraViewModel
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.NavyBase
import com.example.ui.theme.NavyDeepest
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

object GoscoraRoutes {
    const val SPLASH = "splash"
    const val ADMIN_API_MANAGEMENT = "admin_api_management"
    const val HOME = "home"
    const val MATCHES = "matches"
    const val PREDICTIONS = "predictions"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val MATCH_DETAIL = "match_detail/{fixtureId}"

    fun matchDetail(fixtureId: String): String = "match_detail/${Uri.encode(fixtureId)}"
}

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val MAIN_TABS = listOf(
    NavTab(GoscoraRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    NavTab(GoscoraRoutes.MATCHES, "Matches", Icons.Filled.SportsSoccer, Icons.Outlined.SportsSoccer),
    NavTab(GoscoraRoutes.PREDICTIONS, "Predictions", Icons.Filled.Analytics, Icons.Outlined.Analytics),
    NavTab(GoscoraRoutes.HISTORY, "History", Icons.Filled.History, Icons.Outlined.History),
    NavTab(GoscoraRoutes.SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun GoscoraNavRoot(
    viewModel: GoscoraViewModel,
    navController: NavHostController = rememberNavController()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showChrome = currentRoute in MAIN_TABS.map { it.route }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openMatchDetail: (String) -> Unit = { id ->
        navController.navigate(GoscoraRoutes.matchDetail(id))
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeepest)
    ) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            containerColor = NavyDeepest,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showChrome && !useRail) {
                    NavigationBar(
                        containerColor = NavyBase,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        MAIN_TABS.forEach { tab ->
                            val selected = backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = EmeraldBright,
                                    unselectedIconColor = TextTertiary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = EmeraldContainer
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showChrome && useRail) {
                    NavigationRail(
                        containerColor = NavyBase,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        MAIN_TABS.forEach { tab ->
                            val selected = backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = EmeraldBright,
                                    unselectedIconColor = TextTertiary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = EmeraldContainer
                                ),
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = GoscoraRoutes.SPLASH
                    ) {
                        // Direct app launch: Splash -> Home dashboard (no onboarding or API wizard)
                        composable(GoscoraRoutes.SPLASH) {
                            SplashScreen(
                                onFinished = {
                                    navController.navigate(GoscoraRoutes.HOME) {
                                        popUpTo(GoscoraRoutes.SPLASH) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(GoscoraRoutes.HOME) {
                            val filtered = viewModel.filteredFixtures(uiState)
                            HomeScreen(
                                uiState = uiState,
                                filteredFixtures = filtered,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectScope = { scope -> viewModel.selectDateScope(scope) },
                                onSelectCountry = viewModel::selectCountry,
                                onSelectCompetition = viewModel::selectCompetition,
                                onManualRefresh = viewModel::manualRefresh,
                                onMatchClick = openMatchDetail
                            )
                        }

                        composable(GoscoraRoutes.MATCHES) {
                            val filtered = viewModel.filteredFixtures(uiState)
                            MatchesScreen(
                                uiState = uiState,
                                filteredFixtures = filtered,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectScope = { scope, customDate -> viewModel.selectDateScope(scope, customDate) },
                                onSelectCountry = viewModel::selectCountry,
                                onSelectCompetition = viewModel::selectCompetition,
                                onManualRefresh = viewModel::manualRefresh,
                                onMatchClick = openMatchDetail
                            )
                        }

                        composable(GoscoraRoutes.PREDICTIONS) {
                            PredictionsScreen(
                                uiState = uiState,
                                onSelectMarket = viewModel::selectMarketTab,
                                onSelectConfidence = viewModel::selectConfidenceFilter,
                                onGenerateAi = viewModel::generateAiAnalysis,
                                onManualRefresh = viewModel::manualRefresh,
                                onMatchClick = openMatchDetail
                            )
                        }

                        composable(GoscoraRoutes.HISTORY) {
                            HistoryScreen(
                                uiState = uiState,
                                onSelectFilter = viewModel::selectHistoryFilter,
                                onMatchClick = openMatchDetail
                            )
                        }

                        composable(GoscoraRoutes.SETTINGS) {
                            SettingsScreen(
                                uiState = uiState,
                                onToggleAutoRefresh = viewModel::toggleAutoRefresh,
                                onSelectTimezone = viewModel::setTimezone,
                                onClearCache = viewModel::clearCache,
                                hasAdminPasscode = viewModel::hasAdminPasscode,
                                onSetAdminPasscode = viewModel::setAdminPasscode,
                                onVerifyAdminPasscode = viewModel::verifyAdminPasscode,
                                onOpenAdminApiManagement = {
                                    navController.navigate(GoscoraRoutes.ADMIN_API_MANAGEMENT)
                                }
                            )
                        }

                        // Strictly accessible only via Settings -> Administrator -> API Management
                        composable(GoscoraRoutes.ADMIN_API_MANAGEMENT) {
                            ApiSetupScreen(
                                providerStatuses = uiState.providerStatuses,
                                usageStats = uiState.providerUsageStats,
                                lastTickMs = uiState.lastUiTickMs,
                                isQueueRunning = uiState.isQueueRunning,
                                backendUrl = uiState.backendUrl,
                                backendState = uiState.backendState,
                                backendMessage = uiState.backendMessage,
                                isOnline = uiState.isOnline,
                                hasInternetPermission = uiState.hasInternetPermission,
                                lastSyncNotice = uiState.syncNotice,
                                onSaveBackendUrl = viewModel::saveBackendUrl,
                                onTestBackendUrl = viewModel::testBackendConnection,
                                onClearBackendUrl = viewModel::clearBackendUrl,
                                onSaveKeyOnly = { provider, key ->
                                    viewModel.saveProviderKeyOnly(provider, key)
                                },
                                onTestConnection = { provider, key ->
                                    viewModel.testProviderConnection(provider, key)
                                },
                                onDisconnect = { provider ->
                                    viewModel.disconnectProvider(provider)
                                },
                                onTriggerAiQueue = viewModel::triggerPredictionQueue,
                                onContinueToApp = {
                                    navController.popBackStack()
                                },
                                showBackButton = true
                            )
                        }

                        composable(
                            route = GoscoraRoutes.MATCH_DETAIL,
                            arguments = listOf(navArgument("fixtureId") { type = NavType.StringType })
                        ) { entry ->
                            val rawId = entry.arguments?.getString("fixtureId").orEmpty()
                            val decodedId = Uri.decode(rawId)
                            val detailItem by viewModel.observeFixtureDetail(decodedId)
                                .collectAsStateWithLifecycle(initialValue = uiState.allFixtures.firstOrNull { it.fixture.stableId == decodedId })
                            MatchDetailScreen(
                                item = detailItem,
                                timezoneId = uiState.timezoneId,
                                isGeneratingAi = decodedId in uiState.generatingAiIds,
                                hasGroqConfigured = uiState.hasGroqConfigured,
                                aiFeedbackMessage = uiState.aiFeedbackMessage,
                                onBack = {
                                    viewModel.dismissAiMessage()
                                    navController.popBackStack()
                                },
                                onEnrichStats = viewModel::enrichFixtureDetails,
                                onGenerateAi = viewModel::generateAiAnalysis
                            )
                        }
                    }
                }
            }
        }
    }
}
