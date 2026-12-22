package com.example.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.domain.BlainvilleTimeRules
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class WorkScheduler(
    private val context: Context,
    private val preferencesRepository: PreferencesRepository,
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
        if (!prefs.notificationsEnabled) {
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

    fun cancelRetriesAndFallback() {
        workManager.cancelUniqueWork(WORK_NAME_RETRY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_FALLBACK_REMINDER)
    }

    suspend fun cancelAllScheduledChecks() {
        workManager.cancelUniqueWork(WORK_NAME_DAILY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_RETRY_CHECK)
        workManager.cancelUniqueWork(WORK_NAME_FALLBACK_REMINDER)
        preferencesRepository.recordNextScheduledRun(null)
    }

    companion object {
        const val WORK_NAME_DAILY_CHECK = "blainville_daily_parking_check"
        const val WORK_NAME_RETRY_CHECK = "blainville_retry_parking_check"
        const val WORK_NAME_FALLBACK_REMINDER = "blainville_fallback_reminder"
        const val TAG_PARKING_WORK = "stationnement_blainville_work"

        const val KEY_RUN_TYPE = "run_type"
        const val KEY_TARGET_DATE_ISO = "target_date_iso"
        const val RUN_TYPE_DAILY = "DAILY"
        const val RUN_TYPE_RETRY = "RETRY"
    }
}
