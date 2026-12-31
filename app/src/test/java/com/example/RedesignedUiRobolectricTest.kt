package com.example

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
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
import com.example.ui.screens.DailyCheckTimePickerDialog
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InAppUpdateDialog
import com.example.ui.screens.ReleaseNotesContent
import com.example.updates.InstallState
import com.example.ui.screens.RemoteNotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StationnementBlainvilleTheme
import com.example.ui.theme.OledSurfaceContainer
import com.example.ui.theme.withDarkContrast
import com.example.ui.viewmodel.HistoryDisplayMode
import com.example.ui.viewmodel.HistoryUiState
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.MonthlySummaryStats
import com.example.ui.viewmodel.SettingsUiState
import com.example.ui.viewmodel.recentNights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RedesignedUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun darkSwitch_separatesThumbTrackAndCard_withoutChangingLightOrActiveColors() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance() + 0.05f
            val y = b.luminance() + 0.05f
            return maxOf(x, y) / minOf(x, y)
        }
        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                val base = SwitchDefaults.colors()
                val colors = base.withDarkContrast()
                assertEquals(base.checkedTrackColor, colors.checkedTrackColor)
                assertEquals(base.checkedThumbColor, colors.checkedThumbColor)
                assertTrue(contrast(colors.uncheckedThumbColor, colors.uncheckedTrackColor) >= 7f)
                assertTrue(contrast(colors.uncheckedBorderColor, OledSurfaceContainer) >= 3f)
                assertTrue(contrast(colors.disabledCheckedThumbColor, colors.disabledCheckedTrackColor) >= 4.5f)
                assertTrue(contrast(colors.disabledUncheckedThumbColor, colors.disabledUncheckedTrackColor) >= 4.5f)
            }
            StationnementBlainvilleTheme(themeMode = AppThemeMode.LIGHT) {
                val base = SwitchDefaults.colors()
                assertEquals(base, base.withDarkContrast())
            }
        }
    }

    @Test
    fun mainActivity_requestsPortraitForAllAppScreens() {
        val app = ApplicationProvider.getApplicationContext<StationnementApplication>()
        val activity = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.screenOrientation)
    }

    @Test
    fun dailyCheckTime_showsVerticalDialOnPhone() {
        checkTimeDialog("time_picker_vertical")
    }

    @Test
    @Config(qualifiers = "w760dp-h342dp-land-xhdpi")
    fun dailyCheckTime_usesCompactInputWhenAndroidForcesAShortWindow() {
        checkTimeDialog("time_picker_compact")
    }

    private fun checkTimeDialog(expectedPicker: String) {
        var saved: Pair<Int, Int>? = null
        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                DailyCheckTimePickerDialog(
                    initialHour = 17,
                    initialMinute = 2,
                    onDismiss = {},
                    onConfirm = { hour, minute -> saved = hour to minute },
                )
            }
        }
        composeRule.onNodeWithTag(expectedPicker).assertIsDisplayed()
        composeRule.onNodeWithText("Annuler").assertIsDisplayed()
        composeRule.onNodeWithTag("time_picker_confirm_button").assertIsDisplayed().performClick()
        assertEquals(17 to 2, saved)
    }

    @Test
    fun inAppUpdate_requiresPermissionBeforeDownloadingAndCanBeCancelled() {
        val app = ApplicationProvider.getApplicationContext<StationnementApplication>()
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        val updater = app.container.updater
        composeRule.setContent { InAppUpdateDialog(updater) }
        composeRule.runOnIdle { updater.request(GitHubUpdateClient.DEFAULT_REPO_SLUG, "v3.0") }
        composeRule.onNodeWithText("Ouvrir les paramètres").assertExists()
        composeRule.onNodeWithText("Annuler").performClick()
        composeRule.runOnIdle {
            assertTrue(updater.status.value == InstallState.Idle)
            updater.request(GitHubUpdateClient.DEFAULT_REPO_SLUG, "v3.0")
            updater.afterSettings()
            assertTrue(updater.status.value is InstallState.Error)
            updater.dismiss()
        }
    }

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
    fun recentHistoryKeepsSevenDatesAcrossNewYearAndSkipsUnconfirmedNights() {
        val target = LocalDate.of(2027, 1, 3)
        fun record(ago: Long, status: ParkingStatus) = ParkingRecordEntity(
            dateIso = target.minusDays(ago).toString(), status = status.name,
            rawStatusText = "", rawDateText = "", updatedAtEpochMillis = 1L,
        )
        val ignored = listOf(record(8, ParkingStatus.PROHIBITED), record(2, ParkingStatus.UNAVAILABLE),
            record(0, ParkingStatus.AUTHORIZED_EVEN), record(-1, ParkingStatus.AUTHORIZED_ODD))
        assertTrue(recentNights(ignored, target).isEmpty())
        val days = recentNights(ignored + listOf(record(7, ParkingStatus.AUTHORIZED_ODD),
            record(1, ParkingStatus.PROHIBITED)), target)
        assertEquals(listOf(27, 28, 29, 30, 31, 1, 2), days.map { it.date.dayOfMonth })
        assertEquals(listOf(ParkingStatus.AUTHORIZED_ODD, null, null, null, null, null,
            ParkingStatus.PROHIBITED), days.map { it.status })
    }

    @Test
    fun homeScreen_authorizedOdd_rendersRefinedHierarchyAndDetailsBottomSheet() {
        var historyOpened = false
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
                    onOpenHistory = { historyOpened = true },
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

        composeRule.onNodeWithTag("nav_history").performScrollTo().performClick()
        assertTrue(historyOpened)
        composeRule.onNodeWithTag("home_details_info_button").performScrollTo().performClick()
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
        var returnedToParking = false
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
                    onBack = { returnedToParking = true },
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
        composeRule.onNodeWithTag("history_back").performClick()
        assertTrue(returnedToParking)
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

        composeRule.onNodeWithText("ALERTES DE STATIONNEMENT").assertExists()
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
            tagName = "v99.0",
            releaseName = "Stationnement Blainville v99.0",
            notesPreview = "Corrections mineures et amélioration de la lisibilité.",
            fullReleaseNotes = """
                Stationnement Blainville v99.0 (versionCode: 8)
                ### Affichage
                Corrections mineures et amélioration de la **lisibilité**.
                Consultez le [guide](https://github.com/imBigo/Stationnement-Blainville).
                Certificat de signature SHA-256 : `0123456789`
            """.trimIndent(),
            releasePageUrl = "https://github.com/imBigo/Stationnement-Blainville/releases/tag/v99.0",
            apkDownloadUrl = "https://github.com/imBigo/Stationnement-Blainville/releases/download/v99.0/Stationnement-Blainville.apk",
            apkAssetName = "Stationnement-Blainville.apk",
            publishedAtIso = "2026-12-22T18:00:00Z",
            remoteVersionCode = BuildConfig.VERSION_CODE + 1,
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
        composeRule.onNodeWithText("Mettre à jour").assertExists()
        composeRule.onNodeWithTag("about_share_app_button").performScrollTo().assertExists()
        composeRule.onNodeWithTag("about_github_repo_button").performScrollTo().assertExists()
        composeRule.onNodeWithTag("about_report_issue_button").performScrollTo().assertExists()

        // Open release notes bottom sheet
        composeRule.onNodeWithTag("github_release_notes_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nouveautés · 99.0").assertExists()
        composeRule.onNodeWithText("Affichage").assertExists()
        composeRule.onNodeWithText("Consultez le guide.").assertExists()
        composeRule.onNodeWithText("versionCode", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("SHA-256", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Corrections mineures et amélioration de la lisibilité.").assertExists()
    }

    @Test
    fun installedVersion_showsBundledNotesWhenOffline() {
        val version = BuildConfig.VERSION_NAME
        val assets = ApplicationProvider.getApplicationContext<StationnementApplication>().assets
        val firstLine = runCatching {
            assets.open("releases/$version.txt").bufferedReader().use { it.readLine() }
        }.getOrNull() ?: "Aucune nouveauté détaillée pour cette version."
        composeRule.setContent { ReleaseNotesContent(version, null) }
        composeRule.onNodeWithText("Nouveautés · $version").assertExists()
        composeRule.onNodeWithText(firstLine).assertExists()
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
        composeRule.onNodeWithText("Vérifier").assertExists()
    }

    @Test
    fun homeScreen_pendingStates_showSimplifiedCopyBeforeAndAfter17h() {
        val pendingBefore17h = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 24),
            status = ParkingStatus.PENDING_PUBLICATION,
            rawMunicipalText = null,
            phase = NightPhase.POST_WINDOW_WAITING_PUBLICATION,
            nextSeasonStartDate = null,
            previousEndedDate = LocalDate.of(2026, 12, 23),
            expectedPublicationTime = null,
            verifiedAtEpochMillis = System.currentTimeMillis(),
            isFromCache = false,
            errorMessage = null,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(resolvedState = pendingBefore17h),
                    notificationSystemStatus = grantedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("En attente").assertExists()
        composeRule.onNodeWithText("Résultat disponible dès 17\u00A0h").assertExists()
        composeRule.onNodeWithText("À l'instant").assertExists()
    }

    @Test
    fun homeScreen_pendingAfter17h_showsMunicipalPublicationWaitingMessage() {
        val pendingAfter17h = ResolvedParkingState(
            targetDate = LocalDate.of(2026, 12, 24),
            status = ParkingStatus.PENDING_PUBLICATION,
            rawMunicipalText = null,
            phase = NightPhase.EVENING_PUBLISHED_WINDOW,
            nextSeasonStartDate = null,
            previousEndedDate = null,
            expectedPublicationTime = null,
            verifiedAtEpochMillis = System.currentTimeMillis(),
            isFromCache = false,
            errorMessage = null,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HomeScreen(
                    uiState = HomeUiState(resolvedState = pendingAfter17h),
                    notificationSystemStatus = grantedNotificationStatus,
                    onAuthorizeNotifications = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("En attente").assertExists()
        composeRule.onNodeWithText("Publication municipale en attente").assertExists()
    }

    @Test
    fun historyScreen_heatmap29Authorized1Prohibited_andClickableStatsFilters() {
        val month = YearMonth.of(2026, 12)
        val prohibitedDay = LocalDate.of(2026, 12, 23)
        val records = (1..30).associate { day ->
            val date = month.atDay(day)
            val status = when {
                date == prohibitedDay -> ParkingStatus.PROHIBITED
                day % 2 == 0 -> ParkingStatus.AUTHORIZED_EVEN
                else -> ParkingStatus.AUTHORIZED_ODD
            }
            date to ParkingRecordEntity(
                dateIso = date.toString(),
                status = status.name,
                rawStatusText = status.displayTitle,
                rawDateText = "$day décembre 2026",
                updatedAtEpochMillis = 1_798_000_000_000L,
            )
        }
        var toggledFilter: com.example.ui.viewmodel.HistoryStatusFilter? = null
        val dec23Morning = java.time.ZonedDateTime.of(
            2026, 12, 23, 8, 13, 0, 0,
            com.example.domain.BlainvilleTimeRules.BLAINVILLE_ZONE,
        )

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                HistoryScreen(
                    uiState = HistoryUiState(
                        selectedMonth = month,
                        selectedDate = prohibitedDay,
                        todayDate = prohibitedDay,
                        upcomingRestrictionDate = LocalDate.of(2026, 12, 24),
                        evaluatedNow = dec23Morning,
                        isViewingDefaultMonth = true,
                        displayMode = HistoryDisplayMode.CALENDAR,
                        monthRecordsByDate = records,
                        monthRecordsList = records.values.toList(),
                        allRecordsCount = records.size,
                        summary = MonthlySummaryStats(
                            authorizedCount = 29,
                            partialCount = 0,
                            prohibitedCount = 1,
                        ),
                    ),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onJumpToToday = {},
                    onSelectDate = {},
                    onDisplayModeChange = {},
                    onToggleStatusFilter = { toggledFilter = it },
                    onRefresh = {},
                    onLeaveScreen = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("calendar_day_2026-12-23").assertExists()
        composeRule.onNodeWithText("29 autorisées").assertExists()
        composeRule.onNodeWithText("1 interdite").assertExists()
        composeRule.onNodeWithText("Nuit du 22 au 23 décembre").assertExists()
        composeRule.onNodeWithText("Interdit · Période terminée").assertExists()

        // Tapping the prohibited stat chip triggers filter toggle
        composeRule.onNodeWithTag("history_stat_prohibited").performClick()
        composeRule.waitForIdle()
        assertTrue(toggledFilter == com.example.ui.viewmodel.HistoryStatusFilter.PROHIBITED)
    }

    @Test
    fun remoteNotificationsScreen_showsShareToIphonePasteButtonAndPostSaveTestPrompt() {
        val savedRecipient = com.example.data.bark.BarkRecipient(
            id = 42L,
            localUuid = "uuid-42",
            name = "iPhone Alex",
            maskedKeyPreview = "••••••••5678",
            enabled = true,
            filterMode = NotificationFilterMode.ALL_NIGHTS,
            lastAcceptedAtEpochMillis = null,
            lastErrorMessage = null,
            lastErrorAtEpochMillis = null,
            updatedAtEpochMillis = 1_798_000_000_000L,
        )
        var testTriggeredForId: Long? = null

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RemoteNotificationsScreen(
                    barkSettings = BarkLocalSettings(remoteNotificationsEnabled = true),
                    recipients = emptyList(),
                    testingRecipientId = null,
                    recentlySavedRecipient = savedRecipient,
                    feedbackMessage = null,
                    onBack = {},
                    onToggleRemoteEnabled = {},
                    onToggleRemoteFailureWarnings = {},
                    onAddRecipient = { _, _, _ -> },
                    onUpdateRecipient = { _, _, _, _ -> },
                    onDeleteRecipient = {},
                    onToggleRecipientEnabled = { _, _ -> },
                    onLoadKeyForEdit = { _, _ -> },
                    onSendTestToRecipient = { testTriggeredForId = it },
                    onDismissPostSaveTestPrompt = {},
                    onDismissFeedback = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Post-save explicit confirmation prompt appears and triggers test on confirmation
        composeRule.onNodeWithTag("bark_post_save_test_dialog").assertExists()
        composeRule.onNodeWithText("Envoyer une notification de test").assertExists()
        composeRule.onNodeWithTag("bark_confirm_post_save_test_button").performClick()
        composeRule.waitForIdle()
        assertTrue(testTriggeredForId == 42L)
    }

    @Test
    fun remoteNotificationsScreen_guideShowsShareToIphonePrimaryButtonAndEditorHasPasteButton() {
        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                RemoteNotificationsScreen(
                    barkSettings = BarkLocalSettings(remoteNotificationsEnabled = false),
                    recipients = emptyList(),
                    testingRecipientId = null,
                    feedbackMessage = null,
                    onBack = {},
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

        composeRule.onNodeWithTag("bark_setup_guide_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bark_share_iphone_link_button").assertExists()
        composeRule.onNodeWithText("Envoyer le lien à l'iPhone").assertExists()
        composeRule.onNodeWithTag("bark_app_store_button").assertExists()

        // Open add-recipient sheet -> explicit Paste button exists beside key field
        composeRule.onNodeWithTag("bark_setup_guide_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_bark_recipient_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bark_paste_key_button").assertExists()
    }

    @Test
    fun diagnosticsScreen_rendersHealthCardRepairAndIsolatedBackgroundTestActions() {
        var repairClicked = false
        var bgTestClicked = false

        composeRule.setContent {
            StationnementBlainvilleTheme(themeMode = AppThemeMode.DARK) {
                com.example.ui.screens.DiagnosticsScreen(
                    uiState = SettingsUiState(
                        preferences = UserPreferences(notificationsEnabled = true),
                        backgroundDiagnostics = com.example.domain.BackgroundServiceDiagnostics(
                            healthLevel = com.example.domain.ServiceHealthLevel.ACTIVE,
                            healthSummaryFr = "Vérification quotidienne active et planifiée dans WorkManager.",
                            expectedExecutionEpochMillis = 1_798_000_000_000L,
                            dailyWorkStateLabelFr = "Planifiée (ENQUEUED)",
                            hasActiveDailyWork = true,
                        ),
                    ),
                    onBack = {},
                    onRefreshDiagnostics = {},
                    onRepairScheduling = { repairClicked = true },
                    onScheduleBackgroundTest = { bgTestClicked = true },
                    onSendTestNotification = {},
                    onSelectInspectionDate = {},
                    onRunDateInspection = {},
                    onClearLogs = {},
                    onDismissFeedback = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diagnostics_health_card").assertExists()
        composeRule.onNodeWithText("Service actif").assertExists()
        composeRule.onNodeWithText("Planifiée (ENQUEUED)").assertExists()

        composeRule.onNodeWithTag("repair_scheduling_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("test_background_worker_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(repairClicked)
        assertTrue(bgTestClicked)
    }
}
