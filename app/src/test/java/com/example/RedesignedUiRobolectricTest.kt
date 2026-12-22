package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.example.data.bark.BarkLocalSettings
import com.example.data.local.ParkingRecordEntity
import com.example.data.network.GitHubReleaseInfo
import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import com.example.domain.AppThemeMode
import com.example.domain.NightPhase
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.ResolvedParkingState
import com.example.domain.UserPreferences
import com.example.notifications.NotificationSystemStatus
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RemoteNotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StationnementBlainvilleTheme
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryUiState
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.MonthlySummaryStats
import com.example.ui.viewmodel.SettingsUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RedesignedUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val grantedNotificationStatus = NotificationSystemStatus(
        hasRuntimePermission = true,
        areAppNotificationsEnabled = true,
        isStatusChannelBlocked = false,
        isAlertsChannelBlocked = false,
    )

    private val blockedNotificationStatus = NotificationSystemStatus(
        hasRuntimePermission = false,
        areAppNotificationsEnabled = false,
        isStatusChannelBlocked = true,
        isAlertsChannelBlocked = true,
    )

    @Test
    fun homeScreen_authorizedOdd_rendersRefinedHierarchyAndDetailsBottomSheet() {
        val resolved = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.AUTHORIZED_ODD,
            rawMunicipalText = "AUTORISÉ - ADRESSES IMPAIRES",
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = 1_798_000_000_000L,
            isFromCache = false,
            errorMessage = null,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(
                        resolvedState = resolved,
                        preferences = UserPreferences(notificationsEnabled = true),
                    ),
                    notificationSystemStatus = grantedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("status_hero_card").assertExists()
        composeRule.onNodeWithText("Stationnement autorisé").assertExists()
        composeRule.onNodeWithText("Côté impair").assertExists()
        composeRule.onNodeWithTag("official_site_button").assertExists()
        composeRule.onNodeWithTag("notifications_blocked_banner").assertDoesNotExist()

        composeRule.onNodeWithTag("home_details_info_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Détails de vérification").assertExists()
        composeRule.onNodeWithText("Dernière vérification").assertExists()
        composeRule.onNodeWithText("Prochaine vérification").assertExists()
        composeRule.onNodeWithText("Source officielle").assertExists()
        composeRule.onNodeWithText("« AUTORISÉ - ADRESSES IMPAIRES »").assertExists()
    }

    @Test
    fun homeScreen_partialAndLargeAccessibilityFontScaleInLightMode_rendersCleanly() {
        val resolved = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
            rawMunicipalText = "AUTORISÉ PARTIELLEMENT - ADRESSES PAIRES",
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = 1_798_000_000_000L,
            isFromCache = false,
            errorMessage = null,
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 3f, fontScale = 1.5f)) {
                StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                    HomeScreen(
                        uiState = HomeUiState(
                            resolvedState = resolved,
                            preferences = UserPreferences(notificationsEnabled = true),
                        ),
                        notificationSystemStatus = grantedNotificationStatus,
                        onAuthorizeNotifications = {},
                        onRefresh = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Autorisé partiellement").assertExists()
        composeRule.onNodeWithText("Côté pair").assertExists()
        composeRule.onNodeWithTag("excluded_streets_button").assertExists()
    }

    @Test
    fun homeScreen_notificationPermissionBanner_onlyAppearsWhenEnabledInAppAndBlockedByAndroid() {
        val resolved = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.PROHIBITED,
            rawMunicipalText = "INTERDIT",
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = 1_798_000_000_000L,
            isFromCache = false,
            errorMessage = null,
        )
        var authorizeClicked = false

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(
                        resolvedState = resolved,
                        preferences = UserPreferences(notificationsEnabled = true),
                    ),
                    notificationSystemStatus = blockedNotificationStatus,
                    onAuthorizeNotifications = { authorizeClicked = true },
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stationnement interdit").assertExists()
        composeRule.onNodeWithTag("notifications_blocked_banner").assertExists()
        composeRule.onNodeWithText("Notifications bloquées par Android").assertExists()
        composeRule.onNodeWithTag("grant_notifications_button").performClick()
        assertTrue(authorizeClicked)
    }

    @Test
    fun homeScreen_hidesBlockedBannerWhenUserDisabledNotificationsAndShowsOfflineState() {
        val offlineResolved = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.UNAVAILABLE,
            rawMunicipalText = null,
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = 1_798_000_000_000L,
            isFromCache = false,
            errorMessage = "Connexion Internet indisponible.",
            isConnectionFailure = true,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(
                        resolvedState = offlineResolved,
                        preferences = UserPreferences(notificationsEnabled = false),
                    ),
                    notificationSystemStatus = blockedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Connexion indisponible").assertExists()
        composeRule.onNodeWithTag("notifications_blocked_banner").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
    fun homeScreen_compactPhoneDimensions_rendersCleanly() {
        val resolved = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 23),
            status = ParkingStatus.AUTHORIZED_EVEN,
            rawMunicipalText = "AUTORISÉ - ADRESSES PAIRES",
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = 1_798_000_000_000L,
            isFromCache = false,
            errorMessage = null,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(resolvedState = resolved),
                    notificationSystemStatus = grantedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stationnement autorisé").assertExists()
        composeRule.onNodeWithText("Côté pair").assertExists()
        composeRule.onNodeWithTag("official_site_button").assertExists()
    }

    @Test
    fun historyScreen_rendersFrenchPluralsTodayJumpButtonAndListToggle() {
        var requestedMode: HistoryDisplayMode? = null
        var jumpedToToday = false
        val sampleDate = LocalDate.of(2026, 12, 22)
        val record = ParkingRecordEntity(
            dateIso = sampleDate.toString(),
            status = ParkingStatus.AUTHORIZED_EVEN.name,
            rawStatusText = "AUTORISÉ - ADRESSES PAIRES",
            rawDateText = "22 décembre 2026",
            updatedAtEpochMillis = 1_798_000_000_000L,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HistoryScreen(
                    uiState = HistoryUiState(
                        selectedMonth = YearMonth.of(2026, 12),
                        selectedDate = sampleDate,
                        todayDate = LocalDate.of(2027, 1, 15),
                        upcomingRestrictionDate = LocalDate.of(2027, 1, 16),
                        isViewingDefaultMonth = false,
                        displayMode = HistoryDisplayMode.LIST,
                        monthRecordsByDate = mapOf(sampleDate to record),
                        monthRecordsList = listOf(record),
                        allRecordsCount = 1,
                        summary = MonthlySummaryStats(
                            authorizedCount = 0,
                            partialCount = 1,
                            prohibitedCount = 2,
                        ),
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onJumpToToday = { jumpedToToday = true },
                    onSelectDate = {},
                    onDisplayModeChange = { requestedMode = it },
                    onRefresh = {},
                    onLeaveScreen = {},
                )
            }
        }
        composeRule.waitForIdle()

        // French plurals must be grammatically accurate regardless of device OS locale
        composeRule.onNodeWithText("0 autorisée").assertExists()
        composeRule.onNodeWithText("1 partielle").assertExists()
        composeRule.onNodeWithText("2 interdites").assertExists()

        // "Aujourd'hui" jump button appears when browsing another month
        composeRule.onNodeWithTag("history_today_button").performClick()
        assertTrue(jumpedToToday)

        composeRule.onNodeWithTag("history_row_2026-12-22").assertExists()
        composeRule.onNodeWithText("Côté pair").assertExists()
        composeRule.onNodeWithTag("history_mode_calendar").performClick()
        composeRule.waitForIdle()
        assertTrue(requestedMode == HistoryDisplayMode.CALENDAR)
    }

    @Test
    fun settingsScreen_pixelStructure_usesTypesAlertesAndOpensAndroidModalSheet() {
        var openedIphone = false
        var openedDiagnostics = false
        var openedAbout = false

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                SettingsScreen(
                    uiState = SettingsUiState(
                        preferences = UserPreferences(
                            notificationsEnabled = true,
                            dailyCheckHour = 17,
                            dailyCheckMinute = 5,
                            notificationFilterMode = NotificationFilterMode.ALL_NIGHTS,
                            themeMode = AppThemeMode.DARK,
                        ),
                        barkSettings = BarkLocalSettings(remoteNotificationsEnabled = false),
                    ),
                    notificationSystemStatus = grantedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onToggleNotifications = {},
                    onChangeDailyCheckTime = { _, _ -> },
                    onChangeFilterMode = {},
                    onToggleFailureNotifications = {},
                    onChangeThemeMode = {},
                    onOpenRemoteNotifications = { openedIphone = true },
                    onOpenDiagnostics = { openedDiagnostics = true },
                    onOpenAbout = { openedAbout = true },
                    onDismissFeedback = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("NOTIFICATIONS").assertExists()
        composeRule.onNodeWithText("Types d'alertes").assertExists()
        composeRule.onNodeWithText("Notifications iPhone").assertExists()

        composeRule.onNodeWithTag("settings_remote_notifications_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_diagnostics_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_about_row").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(openedIphone)
        assertTrue(openedDiagnostics)
        assertTrue(openedAbout)

        // Opening Android settings row displays the modal bottom sheet directly
        composeRule.onNodeWithTag("settings_android_row").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("android_notif_settings_button").assertExists()
        composeRule.onNodeWithTag("android_battery_settings_button").assertExists()
        composeRule.onNodeWithText("Optimisation de la batterie").assertExists()
    }

    @Test
    fun remoteNotificationsScreen_firstTimeSetup_showsGuideAndDeviceSpecificNote() {
        var backPressed = false

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RemoteNotificationsScreen(
                    barkSettings = BarkLocalSettings(remoteNotificationsEnabled = false),
                    recipients = emptyList(),
                    testingRecipientId = null,
                    feedbackMessage = null,
                    onBack = { backPressed = true },
                    onToggleRemoteEnabled = {},
                    onToggleRemoteFailureWarnings = {},
                    onAddRecipient = { _, _, _ -> },
                    onUpdateRecipient = { _, _, _, _ -> },
                    onDeleteRecipient = {},
                    onToggleRecipientEnabled = { _, _ -> },
                    onLoadKeyForEdit = { _, _ -> },
                    onSendTestToRecipient = {},
                    onDismissFeedback = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Notifications iPhone").assertExists()
        composeRule.onNodeWithText("Configuration propre à ce téléphone").assertExists()
        composeRule.onNodeWithTag("remote_notifications_switch").assertExists()
        composeRule.onNodeWithTag("add_bark_recipient_button").assertExists()

        composeRule.onNodeWithTag("bark_setup_guide_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bark_app_store_button").assertExists()

        composeRule.onNodeWithTag("remote_back_button").performClick()
        composeRule.waitForIdle()
        assertTrue(backPressed)
    }

    @Test
    fun aboutScreen_rendersDeveloperVersionUpdateAvailableReleaseNotesAndSourceDisclosure() {
        val release = GitHubReleaseInfo(
            tagName = "v2.1",
            releaseName = "Stationnement Blainville v2.1",
            notesPreview = "Corrections mineures et amélioration de la lisibilité.",
            fullReleaseNotes = "Corrections mineures et amélioration de la lisibilité.",
            releasePageUrl = "https://github.com/imBigo/Stationnement-Blainville/releases/tag/v2.1",
            apkDownloadUrl = "https://github.com/imBigo/Stationnement-Blainville/releases/download/v2.1/Stationnement-Blainville.apk",
            apkAssetName = "Stationnement-Blainville.apk",
            publishedAtIso = "2026-12-22T18:00:00Z",
            remoteVersionCode = 3,
            isUpdateAvailable = true,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                AboutScreen(
                    preferences = UserPreferences(
                        githubRepoSlug = GitHubUpdateClient.DEFAULT_REPO_SLUG,
                        autoUpdateChecksEnabled = true,
                        lastUpdateCheckEpochMillis = 1_798_000_000_000L,
                    ),
                    isCheckingGithubUpdate = false,
                    githubUpdateResult = GitHubUpdateCheckResult.Success(release),
                    onCheckForGitHubUpdate = {},
                    onToggleAutoUpdateChecks = {},
                    onChangeGithubRepoSource = {},
                    onRestoreDefaultGithubRepo = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stationnement Blainville").assertExists()
        composeRule.onNodeWithText("Développé par imBigo").assertExists()
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertExists()
        composeRule.onNodeWithText("Mise à jour disponible").assertExists()
        composeRule.onNodeWithTag("about_share_app_button").performScrollTo().assertExists()
        composeRule.onNodeWithTag("about_github_repo_button").performScrollTo().assertExists()
        composeRule.onNodeWithTag("about_report_issue_button").performScrollTo().assertExists()

        // Open release notes bottom sheet
        composeRule.onNodeWithTag("github_release_notes_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Corrections mineures et amélioration de la lisibilité.").assertExists()
    }

    @Test
    fun aboutScreen_onUpdateError_neverClaimsAppIsUpToDate() {
        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                AboutScreen(
                    preferences = UserPreferences(
                        githubRepoSlug = GitHubUpdateClient.DEFAULT_REPO_SLUG,
                    ),
                    isCheckingGithubUpdate = false,
                    githubUpdateResult = GitHubUpdateCheckResult.Error(
                        "Impossible de joindre GitHub pour le moment.",
                    ),
                    onCheckForGitHubUpdate = {},
                    onToggleAutoUpdateChecks = {},
                    onChangeGithubRepoSource = {},
                    onRestoreDefaultGithubRepo = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("github_update_error_box").assertExists()
        composeRule.onNodeWithText("Impossible de joindre GitHub pour le moment.").assertExists()
        composeRule.onNodeWithTag("github_up_to_date_label").assertDoesNotExist()
    }
}
