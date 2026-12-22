package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class WorkScheduler(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val isRemoteNotificationsEnabled: suspend () -> Boolean = { false },
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context.applicationContext)

    /**
     * Schedules the next uniquely named OneTimeWorkRequest for the configured daily time
     * in America/Toronto, automatically respecting winter season boundaries and DST changes.
     */
    suspend fun scheduleNextDailyCheck(
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): ZonedDateTime? {
        val prefs = preferencesRepository.getPreferences()
        val remoteEnabled = runCatching { isRemoteNotificationsEnabled() }.getOrDefault(false)
        if (!prefs.notificationsEnabled && !remoteEnabled) {
            cancelAllScheduledChecks()
            return null
        }

        val nextRun = BlainvilleTimeRules.calculateNextDailyCheck(
            now = now,
            checkHour = prefs.dailyCheckHour,
            checkMinute = prefs.dailyCheckMinute,
        )
        val delayMillis = BlainvilleTimeRules.delayUntil(now, nextRun).toMillis()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_RUN_TYPE, RUN_TYPE_DAILY)
            .build()

        val request = OneTimeWorkRequestBuilder<DailyParkingCheckWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_PARKING_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_DAILY_CHECK,
            ExistingWorkPolicy.REPLACE,
            request,
        )

        preferencesRepository.recordNextScheduledRun(nextRun.toInstant().toEpochMilli())
        return nextRun
    }

    /**
     * Schedules the next retry check (17:15, 17:30, 18:00, 18:30, 19:00 America/Toronto)
     * when the target date is missing or network/parsing failed.
     */
    fun scheduleNextRetry(
        targetRestrictionDate: LocalDate,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): ZonedDateTime? {
        val nextSlot = BlainvilleTimeRules.nextRetrySlotAfter(now, targetRestrictionDate) ?: return null
        val delayMillis = BlainvilleTimeRules.delayUntil(now, nextSlot).toMillis()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_RUN_TYPE, RUN_TYPE_RETRY)
            .putString(KEY_TARGET_DATE_ISO, targetRestrictionDate.toString())
            .build()

        val request = OneTimeWorkRequestBuilder<DailyParkingCheckWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_PARKING_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_RETRY_CHECK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return nextSlot
    }

    /**
     * Schedules an independent local fallback reminder around 19:00 America/Toronto
     * that executes even when the device is completely offline.
     */
    fun scheduleFallbackReminder(
        targetRestrictionDate: LocalDate,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): ZonedDateTime? {
        val fallbackTime = BlainvilleTimeRules.fallbackReminderTime(targetRestrictionDate)
        val localNow = now.withZoneSameInstant(BlainvilleTimeRules.BLAINVILLE_ZONE)
        // If we are already well past 21:00 on the check evening or past midnight, do not schedule
        if (localNow.isAfter(fallbackTime.plusHours(2))) return null

        val delayMillis = BlainvilleTimeRules.delayUntil(localNow, fallbackTime).toMillis()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_TARGET_DATE_ISO, targetRestrictionDate.toString())
            .build()

        val request = OneTimeWorkRequestBuilder<FallbackReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_PARKING_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_FALLBACK_REMINDER,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return fallbackTime
    }

    /**
     * Schedules an exponential-backoff retry for temporary Bark remote delivery failures.
     * Skips scheduling if the target night has already expired (past 07:00 America/Toronto).
     */
    fun scheduleBarkStatusRetry(
        targetRestrictionDate: LocalDate,
        status: ParkingStatus,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): Boolean {
        if (!status.isConfirmedOfficial || BlainvilleTimeRules.isRestrictionDateExpired(targetRestrictionDate, now)) {
            return false
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_TARGET_DATE_ISO, targetRestrictionDate.toString())
            .putString(KEY_BARK_STATUS_NAME, status.name)
            .putBoolean(KEY_BARK_IS_FALLBACK, false)
            .build()

        val request = OneTimeWorkRequestBuilder<BarkRemoteDeliveryWorker>()
            .setInitialDelay(BARK_INITIAL_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BARK_INITIAL_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_BARK_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_BARK_RETRY,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return true
    }

    /**
     * Schedules an exponential-backoff retry for temporary Bark remote failure warning delivery.
     */
    fun scheduleBarkFallbackRetry(
        targetRestrictionDate: LocalDate,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): Boolean {
        if (BlainvilleTimeRules.isRestrictionDateExpired(targetRestrictionDate, now)) {
            return false
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_TARGET_DATE_ISO, targetRestrictionDate.toString())
            .putBoolean(KEY_BARK_IS_FALLBACK, true)
            .build()

        val request = OneTimeWorkRequestBuilder<BarkRemoteDeliveryWorker>()
            .setInitialDelay(BARK_INITIAL_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BARK_INITIAL_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_BARK_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_BARK_RETRY,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return true
    }

    fun cancelBarkRetries() {
        workManager.cancelUniqueWork(WORK_NAME_BARK_RETRY)
    }

    fun cancelRetriesAndFallback() {
        workManager.cancelUniqueWork(WORK_NAME_RETRY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_FALLBACK_REMINDER)
    }

    suspend fun cancelAllScheduledChecks() {
        workManager.cancelUniqueWork(WORK_NAME_DAILY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_RETRY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_FALLBACK_REMINDER)
        workManager.cancelUniqueWork(WORK_NAME_BARK_RETRY)
        preferencesRepository.recordNextScheduledRun(null)
    }

    /**
     * Schedules an independent unique periodic task (every 24 hours) for GitHub update checks.
     * Completely isolated from parking notification WorkManager tasks.
     */
    fun schedulePeriodicUpdateChecks() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = androidx.work.PeriodicWorkRequestBuilder<UpdateCheckWorker>(
            24L,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .addTag(TAG_UPDATE_WORK)
            .build()

        workManager.enqueueUniquePeriodicWork(
            WORK_NAME_APP_UPDATE_CHECK,
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelPeriodicUpdateChecks() {
        workManager.cancelUniqueWork(WORK_NAME_APP_UPDATE_CHECK)
    }

    companion object {
        const val WORK_NAME_DAILY_CHECK = "blainville_daily_parking_check"
        const val WORK_NAME_RETRY_CHECK = "blainville_retry_parking_check"
        const val WORK_NAME_FALLBACK_REMINDER = "blainville_fallback_reminder"
        const val WORK_NAME_BARK_RETRY = "blainville_bark_remote_delivery"
        const val WORK_NAME_APP_UPDATE_CHECK = "blainville_github_update_check"
        const val TAG_PARKING_WORK = "stationnement_blainville_work"
        const val TAG_BARK_WORK = "stationnement_blainville_bark_work"
        const val TAG_UPDATE_WORK = "stationnement_blainville_update_work"

        const val KEY_RUN_TYPE = "run_type"
        const val KEY_TARGET_DATE_ISO = "target_date_iso"
        const val KEY_BARK_STATUS_NAME = "bark_status_name"
        const val KEY_BARK_IS_FALLBACK = "bark_is_fallback"
        const val RUN_TYPE_DAILY = "DAILY"
        const val RUN_TYPE_RETRY = "RETRY"

        const val BARK_INITIAL_BACKOFF_SECONDS = 60L
    }
}
