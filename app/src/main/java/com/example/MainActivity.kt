package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.domain.AppThemeMode
import com.example.ui.components.openAndroidNotificationSettings
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RemoteNotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StationnementBlainvilleTheme
import com.example.ui.viewmodel.HistoryViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel

const val ROUTE_HOME = "home"
const val ROUTE_HISTORY = "history"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_SETTINGS_IPHONE = "settings_iphone"
const val ROUTE_SETTINGS_DIAGNOSTICS = "settings_diagnostics"
const val ROUTE_SETTINGS_ABOUT = "settings_about"

private val TOP_LEVEL_ROUTES = setOf(ROUTE_HOME, ROUTE_HISTORY, ROUTE_SETTINGS)
private val SETTINGS_SUB_ROUTES = setOf(
    ROUTE_SETTINGS_IPHONE,
    ROUTE_SETTINGS_DIAGNOSTICS,
    ROUTE_SETTINGS_ABOUT,
)

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val APP_DESTINATIONS = listOf(
    NavDestination(
        route = ROUTE_HOME,
        label = "Accueil",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    NavDestination(
        route = ROUTE_HISTORY,
        label = "Historique",
        selectedIcon = Icons.Filled.CalendarMonth,
        unselectedIcon = Icons.Outlined.CalendarMonth,
        testTag = "nav_history",
    ),
    NavDestination(
        route = ROUTE_SETTINGS,
        label = "Paramètres",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings",
    ),
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as StationnementApplication).container

        setContent {
            val prefs by container.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = com.example.domain.UserPreferences())

            val isDark = when (prefs.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            StationnementBlainvilleTheme(themeMode = prefs.themeMode) {
                StationnementBlainvilleApp(container = container)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun StationnementBlainvilleApp(container: AppContainer) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME
    val isTopLevelRoute = currentRoute in TOP_LEVEL_ROUTES

    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
    val historyViewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.factory(container))
    val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))

    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val historyState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    var notificationSystemStatus by remember {
        mutableStateOf(container.notificationManager.inspectSystemNotificationStatus())
    }
    var hasRequestedRuntimePermission by rememberSaveable { mutableStateOf(false) }

    // Re-check actual Android permission + notification channel status whenever app resumes
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationSystemStatus = container.notificationManager.inspectSystemNotificationStatus()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        hasRequestedRuntimePermission = true
        notificationSystemStatus = container.notificationManager.inspectSystemNotificationStatus()
    }

    val authorizeNotifications: () -> Unit = {
        val currentStatus = container.notificationManager.inspectSystemNotificationStatus()
        notificationSystemStatus = currentStatus

        val canRequestRuntimeDialog = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !currentStatus.hasRuntimePermission &&
            (
                !hasRequestedRuntimePermission ||
                    (
                        activity != null &&
                            ActivityCompat.shouldShowRequestPermissionRationale(
                                activity,
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        )
                )

        if (canRequestRuntimeDialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasRequestedRuntimePermission = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAndroidNotificationSettings(context)
        }
    }

    val navigateToTopLevel: (String) -> Unit = { route ->
        if (route == ROUTE_SETTINGS && currentRoute in SETTINGS_SUB_ROUTES) {
            navController.popBackStack(ROUTE_SETTINGS, inclusive = false)
        } else {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                AnimatedVisibility(
                    visible = !useNavigationRail && isTopLevelRoute,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 0.dp,
                    ) {
                        APP_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        APP_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route ||
                                (dest.route == ROUTE_SETTINGS && currentRoute in SETTINGS_SUB_ROUTES)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.weight(1f),
                    enterTransition = { fadeIn(animationSpec = tween(220)) },
                    exitTransition = { fadeOut(animationSpec = tween(180)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                    popExitTransition = { fadeOut(animationSpec = tween(180)) },
                ) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            uiState = homeState,
                            notificationSystemStatus = notificationSystemStatus,
                            onAuthorizeNotifications = authorizeNotifications,
                            onRefresh = { homeViewModel.refreshNow("MANUAL") },
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            uiState = historyState,
                            onPreviousMonth = historyViewModel::previousMonth,
                            onNextMonth = historyViewModel::nextMonth,
                            onSelectDate = historyViewModel::selectDate,
                            onJumpToToday = historyViewModel::jumpToToday,
                            onLeaveScreen = historyViewModel::resetManualSelectionOnLeave,
                            onDisplayModeChange = historyViewModel::setDisplayMode,
                            onRefresh = historyViewModel::refreshHistory,
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            uiState = settingsState,
                            notificationSystemStatus = notificationSystemStatus,
                            onAuthorizeNotifications = authorizeNotifications,
                            onToggleNotifications = settingsViewModel::setNotificationsEnabled,
                            onChangeDailyCheckTime = settingsViewModel::setDailyCheckTime,
                            onChangeFilterMode = settingsViewModel::setNotificationFilterMode,
                            onToggleFailureNotifications = settingsViewModel::setFailureNotificationsEnabled,
                            onChangeThemeMode = settingsViewModel::setThemeMode,
                            onOpenRemoteNotifications = {
                                navController.navigate(ROUTE_SETTINGS_IPHONE) { launchSingleTop = true }
                            },
                            onOpenDiagnostics = {
                                navController.navigate(ROUTE_SETTINGS_DIAGNOSTICS) { launchSingleTop = true }
                            },
                            onOpenAbout = {
                                navController.navigate(ROUTE_SETTINGS_ABOUT) { launchSingleTop = true }
                            },
                            onDismissFeedback = settingsViewModel::clearFeedback,
                        )
                    }

                    composable(ROUTE_SETTINGS_IPHONE) {
                        RemoteNotificationsScreen(
                            barkSettings = settingsState.barkSettings,
                            recipients = settingsState.barkRecipients,
                            testingRecipientId = settingsState.testingRecipientId,
                            feedbackMessage = settingsState.feedbackMessage,
                            onBack = { navController.popBackStack() },
                            onToggleRemoteEnabled = settingsViewModel::setRemoteNotificationsEnabled,
                            onToggleRemoteFailureWarnings = settingsViewModel::setRemoteFailureWarningsEnabled,
                            onAddRecipient = settingsViewModel::addBarkRecipient,
                            onUpdateRecipient = settingsViewModel::updateBarkRecipient,
                            onDeleteRecipient = settingsViewModel::deleteBarkRecipient,
                            onToggleRecipientEnabled = settingsViewModel::setBarkRecipientEnabled,
                            onLoadKeyForEdit = settingsViewModel::loadBarkKeyForEdit,
                            onSendTestToRecipient = settingsViewModel::sendBarkTestNotification,
                            onDismissFeedback = settingsViewModel::clearFeedback,
                        )
                    }

                    composable(ROUTE_SETTINGS_DIAGNOSTICS) {
                        DiagnosticsScreen(
                            uiState = settingsState,
                            onBack = { navController.popBackStack() },
                            onSendTestNotification = settingsViewModel::sendTestNotification,
                            onSelectInspectionDate = settingsViewModel::selectInspectionDate,
                            onRunDateInspection = settingsViewModel::runDateInspection,
                            onClearLogs = settingsViewModel::clearDiagnosticLogs,
                            onDismissFeedback = settingsViewModel::clearFeedback,
                        )
                    }

                    composable(ROUTE_SETTINGS_ABOUT) {
                        AboutScreen(
                            preferences = settingsState.preferences,
                            isCheckingGithubUpdate = settingsState.isCheckingGithubUpdate,
                            githubUpdateResult = settingsState.githubUpdateResult,
                            onCheckForGitHubUpdate = { settingsViewModel.checkForGitHubUpdate() },
                            onToggleAutoUpdateChecks = settingsViewModel::setAutoUpdateChecksEnabled,
                            onChangeGithubRepoSource = settingsViewModel::updateCustomGithubRepo,
                            onRestoreDefaultGithubRepo = settingsViewModel::resetGithubRepoToDefault,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
