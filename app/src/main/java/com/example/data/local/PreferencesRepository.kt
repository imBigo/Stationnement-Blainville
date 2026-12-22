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

class PreferencesRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.stationnementDataStore)

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val rawHour = prefs[KEY_DAILY_CHECK_HOUR] ?: BlainvilleTimeRules.DEFAULT_CHECK_HOUR
        val rawMinute = prefs[KEY_DAILY_CHECK_MINUTE] ?: BlainvilleTimeRules.DEFAULT_CHECK_MINUTE
        val clamped = BlainvilleTimeRules.clampCheckTime(rawHour, rawMinute)

        UserPreferences(
            notificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: true,
            dailyCheckHour = clamped.hour,
            dailyCheckMinute = clamped.minute,
            notificationFilterMode = NotificationFilterMode.fromNameOrDefault(prefs[KEY_NOTIFICATION_FILTER]),
            failureNotificationsEnabled = prefs[KEY_FAILURE_NOTIFICATIONS_ENABLED] ?: true,
            themeMode = AppThemeMode.fromNameOrDefault(prefs[KEY_THEME_MODE]),
            lastNotifiedDateIso = prefs[KEY_LAST_NOTIFIED_DATE],
            lastNotifiedStatus = prefs[KEY_LAST_NOTIFIED_STATUS],
            lastFallbackNotifiedDateIso = prefs[KEY_LAST_FALLBACK_NOTIFIED_DATE],
            lastBackgroundRunEpochMillis = prefs[KEY_LAST_BG_RUN],
            lastSuccessfulFetchEpochMillis = prefs[KEY_LAST_SUCCESS_FETCH],
            nextScheduledRunEpochMillis = prefs[KEY_NEXT_SCHEDULED_RUN],
            lastErrorMessage = prefs[KEY_LAST_ERROR],
        )
    }

    suspend fun getPreferences(): UserPreferences = preferencesFlow.first()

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

    suspend fun recordNotificationSent(targetDate: LocalDate, status: ParkingStatus) {
        dataStore.edit {
            it[KEY_LAST_NOTIFIED_DATE] = targetDate.toString()
            it[KEY_LAST_NOTIFIED_STATUS] = status.name
        }
    }

    suspend fun recordFallbackNotificationSent(targetDate: LocalDate) {
        dataStore.edit {
            it[KEY_LAST_FALLBACK_NOTIFIED_DATE] = targetDate.toString()
        }
    }

    suspend fun recordBackgroundExecution(epochMillis: Long) {
        dataStore.edit { it[KEY_LAST_BG_RUN] = epochMillis }
    }

    suspend fun recordSuccessfulFetch(epochMillis: Long) {
        dataStore.edit {
            it[KEY_LAST_SUCCESS_FETCH] = epochMillis
            it.remove(KEY_LAST_ERROR)
        }
    }

    suspend fun recordFetchError(errorMessage: String) {
        dataStore.edit { it[KEY_LAST_ERROR] = errorMessage }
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
        private val KEY_NOTIFICATION_FILTER = stringPreferencesKey("notification_filter")
        private val KEY_FAILURE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("failure_notifications_enabled")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_LAST_NOTIFIED_DATE = stringPreferencesKey("last_notified_date")
        private val KEY_LAST_NOTIFIED_STATUS = stringPreferencesKey("last_notified_status")
        private val KEY_LAST_FALLBACK_NOTIFIED_DATE = stringPreferencesKey("last_fallback_notified_date")
        private val KEY_LAST_BG_RUN = longPreferencesKey("last_bg_run")
        private val KEY_LAST_SUCCESS_FETCH = longPreferencesKey("last_success_fetch")
        private val KEY_NEXT_SCHEDULED_RUN = longPreferencesKey("next_scheduled_run")
        private val KEY_LAST_ERROR = stringPreferencesKey("last_error")
    }
}
