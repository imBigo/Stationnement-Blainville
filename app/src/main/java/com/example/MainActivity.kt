package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.example.loisirs.ExplorerRoute
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.example.ui.components.rememberAnimationsEnabled
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InAppUpdateDialog
import com.example.ui.screens.ReleaseNotesContent
import com.example.ui.screens.RemoteNotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ExplorerSettings
import com.example.ui.theme.StationnementBlainvilleTheme
import com.example.ui.viewmodel.HistoryViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel

const val ROUTE_EXPLORE = "explore"
const val ROUTE_HOME = "home"
const val ROUTE_HISTORY = "history"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_SETTINGS_IPHONE = "settings_iphone"
const val ROUTE_SETTINGS_DIAGNOSTICS = "settings_diagnostics"
const val ROUTE_SETTINGS_ABOUT = "settings_about"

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
        label = "Stationnement",
        selectedIcon = Icons.Filled.LocalParking,
        unselectedIcon = Icons.Outlined.LocalParking,
        testTag = "nav_home",
    ),
    NavDestination(
        route = ROUTE_EXPLORE,
        label = "Explorer",
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_explore",
    ),
    NavDestination(
        route = ROUTE_SETTINGS,
        label = "Réglages",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings",
    ),
)

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_SHOW_PARKING = "com.example.action.SHOW_PARKING"
        const val ACTION_SHOW_UPDATES = "com.example.action.SHOW_UPDATES"
    }

    private var requestedAction by mutableStateOf<String?>(null)

    override fun onStart() {
        super.onStart()
        (application as StationnementApplication).checkExplorerOnOpen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedAction = intent.action
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestedAction = intent?.action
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
                StationnementBlainvilleApp(container, requestedAction) { requestedAction = null }
                InAppUpdateDialog(container.updater)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationnementBlainvilleApp(
    container: AppContainer,
    requestedAction: String? = null,
    onActionHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val animationsEnabled = rememberAnimationsEnabled()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME
    val selectedTab = when (currentRoute) {
        ROUTE_HISTORY -> ROUTE_HOME
        in SETTINGS_SUB_ROUTES -> ROUTE_SETTINGS
        else -> currentRoute
    }
    var parkingRequest by rememberSaveable { mutableIntStateOf(0) }

    val historyViewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.factory(container))
    val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))

    val historyState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    var notificationSystemStatus by remember {
        mutableStateOf(container.notificationManager.inspectSystemNotificationStatus())
    }
    var hasRequestedRuntimePermission by rememberSaveable { mutableStateOf(false) }

    // Re-check actual Android permission + notification channel status whenever app resumes
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationSystemStatus = container.notificationManager.inspectSystemNotificationStatus()
        settingsViewModel.refreshBackgroundDiagnostics()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        hasRequestedRuntimePermission = true
        notificationSystemStatus = container.notificationManager.inspectSystemNotificationStatus()
        settingsViewModel.refreshBackgroundDiagnostics()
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
        } else if (route != currentRoute) {
            // History belongs to the parking screen. Never restore it over tonight’s status.
            if (currentRoute == ROUTE_HISTORY) navController.popBackStack()
            if (route != ROUTE_HOME || currentRoute != ROUTE_HISTORY) navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    // Status notifications always open the applicable night, even with a warm task.
    LaunchedEffect(requestedAction) {
        when (requestedAction) {
            MainActivity.ACTION_SHOW_UPDATES -> {
                navController.navigate(ROUTE_SETTINGS_ABOUT) { launchSingleTop = true }
                settingsViewModel.checkForGitHubUpdate()
            }
            MainActivity.ACTION_SHOW_PARKING -> {
                if (navController.currentDestination?.route != ROUTE_HOME) {
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                }
                parkingRequest++
            }
        }
        if (requestedAction != null) onActionHandled()
    }

    // Display release notes ONCE after an application upgrade (never on first installation)
    if (settingsState.shouldShowUpgradeReleaseNotes) {
        PostUpgradeReleaseNotesSheet(
            versionName = BuildConfig.VERSION_NAME,
            cachedReleaseTag = settingsState.preferences.cachedLatestReleaseTag,
            cachedReleaseNotes = settingsState.preferences.cachedLatestReleaseNotes,
            onDismiss = settingsViewModel::dismissUpgradeReleaseNotes,
        )
    }

    val navAnimMs = if (animationsEnabled) 200 else 0
    val barAnimMs = if (animationsEnabled) 160 else 0
    val hasUpdateBadge = settingsState.hasAvailableAppUpdate

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                AnimatedVisibility(
                    visible = !useNavigationRail && currentRoute !in SETTINGS_SUB_ROUTES,
                    enter = fadeIn(tween(barAnimMs)) + slideInVertically(tween(barAnimMs)) { it / 2 },
                    exit = fadeOut(tween(barAnimMs)) + slideOutVertically(tween(barAnimMs)) { it / 2 },
                ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 0.dp,
                    ) {
                        APP_DESTINATIONS.forEach { dest ->
                            val selected = selectedTab == dest.route
                            val showBadge = dest.route == ROUTE_SETTINGS && hasUpdateBadge
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    DestinationNavIcon(
                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        label = dest.label,
                                        showUpdateBadge = showBadge,
                                    )
                                },
                                label = { Text(dest.label, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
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
                        modifier = Modifier.widthIn(min = 120.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        APP_DESTINATIONS.forEach { dest ->
                            val selected = selectedTab == dest.route
                            val showBadge = dest.route == ROUTE_SETTINGS && hasUpdateBadge
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopLevel(dest.route) },
                                icon = {
                                    DestinationNavIcon(
                                        icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        label = dest.label,
                                        showUpdateBadge = showBadge,
                                    )
                                },
                                label = { Text(dest.label, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.weight(1f),
                    enterTransition = {
                        fadeIn(animationSpec = tween(navAnimMs, easing = FastOutSlowInEasing))
                    },
                    exitTransition = {
                        fadeOut(animationSpec = tween(navAnimMs, easing = FastOutSlowInEasing))
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(navAnimMs, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(navAnimMs, easing = FastOutSlowInEasing))
                    },
                ) {
                    composable(ROUTE_EXPLORE) {
                        ExplorerRoute(container.explorer)
                    }

                    composable(ROUTE_HOME) {
                        val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
                        val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
                        HomeScreen(
                            uiState = homeState,
                            notificationSystemStatus = notificationSystemStatus,
                            onAuthorizeNotifications = authorizeNotifications,
                            onRefresh = { homeViewModel.refreshNow("MANUAL") },
                            recentNights = historyState.recentNights,
                            parkingRequest = parkingRequest,
                            onOpenHistory = {
                                navController.navigate(ROUTE_HISTORY) { launchSingleTop = true }
                            },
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
                            onToggleStatusFilter = historyViewModel::toggleStatusFilter,
                            onClearStatusFilters = historyViewModel::clearStatusFilters,
                            onRefresh = historyViewModel::refreshHistory,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        val app = context.applicationContext as StationnementApplication
                        SettingsScreen(
                            explorerSettings = {
                                val status by container.explorer.map.collectAsStateWithLifecycle()
                                ExplorerSettings(status, app::refreshExplorer)
                            },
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

                    composable(
                        route = ROUTE_SETTINGS_IPHONE,
                        enterTransition = {
                            fadeIn(tween(navAnimMs)) + slideInHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                        popExitTransition = {
                            fadeOut(tween(navAnimMs)) + slideOutHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                    ) {
                        RemoteNotificationsScreen(
                            barkSettings = settingsState.barkSettings,
                            recipients = settingsState.barkRecipients,
                            testingRecipientId = settingsState.testingRecipientId,
                            recentlySavedRecipient = settingsState.recentlySavedBarkRecipient,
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
                            onDismissPostSaveTestPrompt = settingsViewModel::dismissPostSaveBarkTestPrompt,
                            onDismissFeedback = settingsViewModel::clearFeedback,
                        )
                    }

                    composable(
                        route = ROUTE_SETTINGS_DIAGNOSTICS,
                        enterTransition = {
                            fadeIn(tween(navAnimMs)) + slideInHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                        popExitTransition = {
                            fadeOut(tween(navAnimMs)) + slideOutHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                    ) {
                        DiagnosticsScreen(
                            uiState = settingsState,
                            onBack = { navController.popBackStack() },
                            onRefreshDiagnostics = settingsViewModel::refreshBackgroundDiagnostics,
                            onRepairScheduling = settingsViewModel::repairBackgroundScheduling,
                            onScheduleBackgroundTest = settingsViewModel::scheduleBackgroundDiagnosticTest,
                            onSendTestNotification = settingsViewModel::sendTestNotification,
                            onSelectInspectionDate = settingsViewModel::selectInspectionDate,
                            onRunDateInspection = settingsViewModel::runDateInspection,
                            onClearLogs = settingsViewModel::clearDiagnosticLogs,
                            onDismissFeedback = settingsViewModel::clearFeedback,
                        )
                    }

                    composable(
                        route = ROUTE_SETTINGS_ABOUT,
                        enterTransition = {
                            fadeIn(tween(navAnimMs)) + slideInHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                        popExitTransition = {
                            fadeOut(tween(navAnimMs)) + slideOutHorizontally(tween(navAnimMs)) { it / 10 }
                        },
                    ) {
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

@Composable
private fun DestinationNavIcon(
    icon: ImageVector,
    label: String,
    showUpdateBadge: Boolean,
) {
    if (showUpdateBadge) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .semantics { contentDescription = "Mise à jour disponible" }
                        .testTag("settings_update_badge"),
                )
            },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
            )
        }
    } else {
        Icon(
            imageVector = icon,
            contentDescription = label,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostUpgradeReleaseNotesSheet(
    versionName: String,
    cachedReleaseTag: String?,
    cachedReleaseNotes: String?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cleanCachedTag = cachedReleaseTag?.trim()?.removePrefix("v")?.removePrefix("V")
    val notesBody = cachedReleaseNotes.takeIf { cleanCachedTag == versionName }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag("post_upgrade_release_notes_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ReleaseNotesContent(versionName, notesBody)

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("post_upgrade_release_notes_dismiss_button"),
            ) {
                Text("Continuer")
            }
        }
    }
}
