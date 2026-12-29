package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.network.GitHubReleaseInfo
import com.example.data.network.GitHubUpdateClient
import com.example.domain.AppThemeMode
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.stationnementDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "stationnement_blainville_prefs",
)

class PreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val enableParkingAlertsByDefault: Boolean = true,
) {

    constructor(context: Context) : this(context.applicationContext.stationnementDataStore, enableParkingAlertsByDefault = false)

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val rawHour = prefs[KEY_DAILY_CHECK_HOUR] ?: BlainvilleTimeRules.DEFAULT_CHECK_HOUR
        val rawMinute = prefs[KEY_DAILY_CHECK_MINUTE] ?: BlainvilleTimeRules.DEFAULT_CHECK_MINUTE
        val clamped = BlainvilleTimeRules.clampCheckTime(rawHour, rawMinute)

        val effectiveRepo = GitHubUpdateClient.resolveEffectiveRepoSlug(prefs[KEY_GITHUB_REPO_SLUG])

        UserPreferences(
            notificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: enableParkingAlertsByDefault,
            dailyCheckHour = clamped.hour,
            dailyCheckMinute = clamped.minute,
            notificationFilterMode = NotificationFilterMode.fromNameOrDefault(prefs[KEY_NOTIFICATION_FILTER]),
            failureNotificationsEnabled = prefs[KEY_FAILURE_NOTIFICATIONS_ENABLED] ?: true,
            themeMode = AppThemeMode.fromNameOrDefault(prefs[KEY_THEME_MODE]),
            historyDisplayMode = prefs[KEY_HISTORY_DISPLAY_MODE] ?: "CALENDAR",
            lastNotifiedDateIso = prefs[KEY_LAST_NOTIFIED_DATE],
            lastNotifiedStatus = prefs[KEY_LAST_NOTIFIED_STATUS],
            lastAndroidNotificationEpochMillis = prefs[KEY_LAST_ANDROID_NOTIF_EPOCH],
            lastFallbackNotifiedDateIso = prefs[KEY_LAST_FALLBACK_NOTIFIED_DATE],
            lastBackgroundRunEpochMillis = prefs[KEY_LAST_BG_RUN],
            lastSuccessfulFetchEpochMillis = prefs[KEY_LAST_SUCCESS_FETCH],
            nextScheduledRunEpochMillis = prefs[KEY_NEXT_SCHEDULED_RUN],
            lastErrorMessage = prefs[KEY_LAST_ERROR],
            lastBackgroundErrorMessage = prefs[KEY_LAST_BG_ERROR],
            lastBackgroundErrorEpochMillis = prefs[KEY_LAST_BG_ERROR_EPOCH],
            lastDiagnosticTestEpochMillis = prefs[KEY_LAST_DIAG_TEST_EPOCH],
            lastDiagnosticTestMessage = prefs[KEY_LAST_DIAG_TEST_MESSAGE],
            lastDiagnosticTestSucceeded = prefs[KEY_LAST_DIAG_TEST_SUCCEEDED],
            lastSeenAppVersionCode = prefs[KEY_LAST_SEEN_APP_VERSION_CODE],
            githubRepoSlug = effectiveRepo,
            autoUpdateChecksEnabled = false, // No production update channel for the preview.
            lastUpdateCheckEpochMillis = prefs[KEY_LAST_UPDATE_CHECK_EPOCH],
            lastNotifiedUpdateTag = prefs[KEY_LAST_NOTIFIED_UPDATE_TAG],
            cachedLatestReleaseTag = prefs[KEY_CACHED_RELEASE_TAG],
            cachedLatestReleaseName = prefs[KEY_CACHED_RELEASE_NAME],
            cachedLatestReleaseNotes = prefs[KEY_CACHED_RELEASE_NOTES],
            cachedLatestReleasePageUrl = prefs[KEY_CACHED_RELEASE_PAGE_URL],
            cachedLatestApkDownloadUrl = prefs[KEY_CACHED_APK_DOWNLOAD_URL],
            cachedLatestApkAssetName = prefs[KEY_CACHED_APK_ASSET_NAME],
            cachedLatestPublishedAtIso = prefs[KEY_CACHED_RELEASE_PUBLISHED_AT],
        )
    }

    suspend fun getPreferences(): UserPreferences = preferencesFlow.first()

    /**
     * Migrates missing, blank, invalid, or placeholder GitHub repo preferences to the official
     * default repository without resetting valid custom repositories or other settings.
     */
    suspend fun migrateGithubRepoIfNeeded() {
        dataStore.edit { prefs ->
            val current = prefs[KEY_GITHUB_REPO_SLUG]
            val resolved = GitHubUpdateClient.resolveEffectiveRepoSlug(current)
            if (current != resolved) {
                prefs[KEY_GITHUB_REPO_SLUG] = resolved
            }
        }
    }

    /**
     * Initializes version tracking on first installation so release notes are NEVER shown
     * on a brand-new install, while preserving an older stored versionCode on genuine upgrades.
     */
    suspend fun initializeVersionTrackingIfFirstInstall(currentVersionCode: Int) {
        dataStore.edit { prefs ->
            if (prefs[KEY_LAST_SEEN_APP_VERSION_CODE] == null) {
                prefs[KEY_LAST_SEEN_APP_VERSION_CODE] = currentVersionCode
            }
        }
    }

    suspend fun markUpgradeReleaseNotesSeen(currentVersionCode: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SEEN_APP_VERSION_CODE] = currentVersionCode
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setDailyCheckTime(hour: Int, minute: Int) {
        val clamped = BlainvilleTimeRules.clampCheckTime(hour, minute)
        dataStore.edit {
            it[KEY_DAILY_CHECK_HOUR] = clamped.hour
            it[KEY_DAILY_CHECK_MINUTE] = clamped.minute
        }
    }

    suspend fun setNotificationFilterMode(mode: NotificationFilterMode) {
        dataStore.edit { it[KEY_NOTIFICATION_FILTER] = mode.name }
    }

    suspend fun setFailureNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_FAILURE_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setHistoryDisplayMode(modeName: String) {
        val normalized = if (modeName == "LIST") "LIST" else "CALENDAR"
        dataStore.edit { it[KEY_HISTORY_DISPLAY_MODE] = normalized }
    }

    suspend fun setGithubRepoSlug(repoSlug: String) {
        val resolved = GitHubUpdateClient.resolveEffectiveRepoSlug(repoSlug)
        dataStore.edit {
            it[KEY_GITHUB_REPO_SLUG] = resolved
            // Clear cached release metadata when switching repository source
            it.remove(KEY_CACHED_RELEASE_TAG)
            it.remove(KEY_CACHED_RELEASE_NAME)
            it.remove(KEY_CACHED_RELEASE_NOTES)
            it.remove(KEY_CACHED_RELEASE_PAGE_URL)
            it.remove(KEY_CACHED_APK_DOWNLOAD_URL)
            it.remove(KEY_CACHED_APK_ASSET_NAME)
            it.remove(KEY_CACHED_RELEASE_PUBLISHED_AT)
        }
    }

    suspend fun resetGithubRepoToDefault() {
        setGithubRepoSlug(GitHubUpdateClient.DEFAULT_REPO_SLUG)
    }

    suspend fun setAutoUpdateChecksEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_UPDATE_CHECKS_ENABLED] = enabled }
    }

    suspend fun recordUpdateCheckSuccess(release: GitHubReleaseInfo, checkedAtEpochMillis: Long) {
        dataStore.edit {
            it[KEY_LAST_UPDATE_CHECK_EPOCH] = checkedAtEpochMillis
            it[KEY_CACHED_RELEASE_TAG] = release.tagName
            it[KEY_CACHED_RELEASE_NAME] = release.releaseName
            it[KEY_CACHED_RELEASE_NOTES] = release.fullReleaseNotes
            it[KEY_CACHED_RELEASE_PAGE_URL] = release.releasePageUrl
            if (release.apkDownloadUrl != null) {
                it[KEY_CACHED_APK_DOWNLOAD_URL] = release.apkDownloadUrl
            } else {
                it.remove(KEY_CACHED_APK_DOWNLOAD_URL)
            }
            if (release.apkAssetName != null) {
                it[KEY_CACHED_APK_ASSET_NAME] = release.apkAssetName
            } else {
                it.remove(KEY_CACHED_APK_ASSET_NAME)
            }
            if (release.publishedAtIso != null) {
                it[KEY_CACHED_RELEASE_PUBLISHED_AT] = release.publishedAtIso
            } else {
                it.remove(KEY_CACHED_RELEASE_PUBLISHED_AT)
            }
        }
    }

    suspend fun recordUpdateNotificationSent(tagName: String) {
        dataStore.edit { it[KEY_LAST_NOTIFIED_UPDATE_TAG] = tagName }
    }

    suspend fun recordNotificationSent(
        targetDate: LocalDate,
        status: ParkingStatus,
        sentAtEpochMillis: Long = System.currentTimeMillis(),
    ) {
        dataStore.edit {
            it[KEY_LAST_NOTIFIED_DATE] = targetDate.toString()
            it[KEY_LAST_NOTIFIED_STATUS] = status.name
            it[KEY_LAST_ANDROID_NOTIF_EPOCH] = sentAtEpochMillis
        }
    }

    suspend fun recordFallbackNotificationSent(targetDate: LocalDate) {
        dataStore.edit {
            it[KEY_LAST_FALLBACK_NOTIFIED_DATE] = targetDate.toString()
            it[KEY_LAST_ANDROID_NOTIF_EPOCH] = System.currentTimeMillis()
        }
    }

    suspend fun recordBackgroundExecution(epochMillis: Long) {
        dataStore.edit { it[KEY_LAST_BG_RUN] = epochMillis }
    }

    suspend fun recordBackgroundError(message: String, epochMillis: Long = System.currentTimeMillis()) {
        dataStore.edit {
            it[KEY_LAST_BG_ERROR] = message
            it[KEY_LAST_BG_ERROR_EPOCH] = epochMillis
        }
    }

    suspend fun clearBackgroundError() {
        dataStore.edit {
            it.remove(KEY_LAST_BG_ERROR)
            it.remove(KEY_LAST_BG_ERROR_EPOCH)
        }
    }

    suspend fun recordDiagnosticTestResult(
        epochMillis: Long,
        succeeded: Boolean,
        message: String,
    ) {
        dataStore.edit {
            it[KEY_LAST_DIAG_TEST_EPOCH] = epochMillis
            it[KEY_LAST_DIAG_TEST_SUCCEEDED] = succeeded
            it[KEY_LAST_DIAG_TEST_MESSAGE] = message
        }
    }

    suspend fun recordSuccessfulFetch(epochMillis: Long) {
        dataStore.edit {
            it[KEY_LAST_SUCCESS_FETCH] = epochMillis
            it.remove(KEY_LAST_ERROR)
        }
    }

    suspend fun recordFetchError(message: String) {
        dataStore.edit { it[KEY_LAST_ERROR] = message }
    }

    suspend fun recordNextScheduledRun(epochMillis: Long?) {
        dataStore.edit {
            if (epochMillis == null) {
                it.remove(KEY_NEXT_SCHEDULED_RUN)
            } else {
                it[KEY_NEXT_SCHEDULED_RUN] = epochMillis
            }
        }
    }

    companion object {
        private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        private val KEY_DAILY_CHECK_HOUR = intPreferencesKey("daily_check_hour")
        private val KEY_DAILY_CHECK_MINUTE = intPreferencesKey("daily_check_minute")
        private val KEY_NOTIFICATION_FILTER = stringPreferencesKey("notification_filter_mode")
        private val KEY_FAILURE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("failure_notifications_enabled")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_HISTORY_DISPLAY_MODE = stringPreferencesKey("history_display_mode")
        private val KEY_LAST_NOTIFIED_DATE = stringPreferencesKey("last_notified_date_iso")
        private val KEY_LAST_NOTIFIED_STATUS = stringPreferencesKey("last_notified_status")
        private val KEY_LAST_ANDROID_NOTIF_EPOCH = longPreferencesKey("last_android_notif_epoch")
        private val KEY_LAST_FALLBACK_NOTIFIED_DATE = stringPreferencesKey("last_fallback_notified_date_iso")
        private val KEY_LAST_BG_RUN = longPreferencesKey("last_background_run_epoch")
        private val KEY_LAST_SUCCESS_FETCH = longPreferencesKey("last_successful_fetch_epoch")
        private val KEY_NEXT_SCHEDULED_RUN = longPreferencesKey("next_scheduled_run_epoch")
        private val KEY_LAST_ERROR = stringPreferencesKey("last_error_message")
        private val KEY_LAST_BG_ERROR = stringPreferencesKey("last_background_error_message")
        private val KEY_LAST_BG_ERROR_EPOCH = longPreferencesKey("last_background_error_epoch")
        private val KEY_LAST_DIAG_TEST_EPOCH = longPreferencesKey("last_diagnostic_test_epoch")
        private val KEY_LAST_DIAG_TEST_MESSAGE = stringPreferencesKey("last_diagnostic_test_message")
        private val KEY_LAST_DIAG_TEST_SUCCEEDED = booleanPreferencesKey("last_diagnostic_test_succeeded")
        private val KEY_LAST_SEEN_APP_VERSION_CODE = intPreferencesKey("last_seen_app_version_code")
        private val KEY_GITHUB_REPO_SLUG = stringPreferencesKey("github_repo_slug")
        private val KEY_AUTO_UPDATE_CHECKS_ENABLED = booleanPreferencesKey("auto_update_checks_enabled")
        private val KEY_LAST_UPDATE_CHECK_EPOCH = longPreferencesKey("last_update_check_epoch")
        private val KEY_LAST_NOTIFIED_UPDATE_TAG = stringPreferencesKey("last_notified_update_tag")
        private val KEY_CACHED_RELEASE_TAG = stringPreferencesKey("cached_release_tag")
        private val KEY_CACHED_RELEASE_NAME = stringPreferencesKey("cached_release_name")
        private val KEY_CACHED_RELEASE_NOTES = stringPreferencesKey("cached_release_notes")
        private val KEY_CACHED_RELEASE_PAGE_URL = stringPreferencesKey("cached_release_page_url")
        private val KEY_CACHED_APK_DOWNLOAD_URL = stringPreferencesKey("cached_apk_download_url")
        private val KEY_CACHED_APK_ASSET_NAME = stringPreferencesKey("cached_apk_asset_name")
        private val KEY_CACHED_RELEASE_PUBLISHED_AT = stringPreferencesKey("cached_release_published_at")
    }
}
