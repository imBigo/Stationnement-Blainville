package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.domain.BackgroundServiceDiagnostics
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.domain.ServiceHealthLevel
import com.example.domain.UserPreferences
import com.example.notifications.NotificationSystemStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

        // Run even during a handoff between Wi-Fi and cellular. This arms the offline
        // reminder and the network-constrained retry even if the first request fails.
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val inputData = Data.Builder()
            .putString(KEY_RUN_TYPE, RUN_TYPE_DAILY)
            .putString(KEY_TARGET_DATE_ISO, nextRun.toLocalDate().plusDays(1).toString())
            .build()

        val request = OneTimeWorkRequestBuilder<DailyParkingCheckWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_PARKING_WORK)
            .build()

        // REPLACE can stop the worker that is currently scheduling tomorrow's check.
        preferencesRepository.recordNextScheduledRun(nextRun.toInstant().toEpochMilli())
        workManager.enqueueUniqueWork(
            WORK_NAME_DAILY_CHECK,
            ExistingWorkPolicy.REPLACE,
            request,
        )

        return nextRun
    }

    /**
     * Queries the actual WorkManager state for all unique parking & diagnostic tasks
     * and derives a 4-state health status without relying solely on cached timestamps.
     */
    suspend fun inspectWorkManagerDiagnostics(
        prefs: UserPreferences,
        remoteNotificationsEnabled: Boolean,
        notificationSystemStatus: NotificationSystemStatus,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): BackgroundServiceDiagnostics = withContext(Dispatchers.IO) {
        val dailyInfos = queryUniqueWorkSafe(WORK_NAME_DAILY_CHECK)
        val retryInfos = queryUniqueWorkSafe(WORK_NAME_RETRY_CHECK)
        val fallbackInfos = queryUniqueWorkSafe(WORK_NAME_FALLBACK_REMINDER)
        val diagTestInfos = queryUniqueWorkSafe(WORK_NAME_DIAGNOSTIC_TEST)

        val anyServiceEnabled = prefs.notificationsEnabled || remoteNotificationsEnabled
        val hasActiveDaily = dailyInfos.any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
        }
        val isDiagPending = diagTestInfos.any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
        }

        val expectedNextEpoch = if (anyServiceEnabled) {
            prefs.nextScheduledRunEpochMillis ?: BlainvilleTimeRules.calculateNextDailyCheck(
                now = now,
                checkHour = prefs.dailyCheckHour,
                checkMinute = prefs.dailyCheckMinute,
            ).toInstant().toEpochMilli()
        } else {
            null
        }

        val (healthLevel, summaryFr) = when {
            !anyServiceEnabled -> ServiceHealthLevel.DISABLED to
                "Les notifications Android et iPhone (Bark) sont désactivées."

            !hasActiveDaily -> ServiceHealthLevel.NOT_SCHEDULED to
                "Aucune tâche quotidienne active dans WorkManager. Utilisez « Réparer la planification »."

            prefs.notificationsEnabled && notificationSystemStatus.isBlockedByAndroid ->
                ServiceHealthLevel.CHECK_CONFIG to
                    "Tâche planifiée, mais Android bloque actuellement les notifications."

            !prefs.lastBackgroundErrorMessage.isNullOrBlank() && retryInfos.any { !it.state.isFinished } ->
                ServiceHealthLevel.ACTIVE to
                    "Nouvel essai automatique prévu dès que la connexion le permettra."

            !prefs.lastBackgroundErrorMessage.isNullOrBlank() ->
                ServiceHealthLevel.CHECK_CONFIG to
                    "Tâche planifiée, mais la dernière exécution en arrière-plan a signalé une erreur."

            else -> ServiceHealthLevel.ACTIVE to
                "Vérification quotidienne active et planifiée dans WorkManager."
        }

        BackgroundServiceDiagnostics(
            healthLevel = healthLevel,
            healthSummaryFr = summaryFr,
            expectedExecutionEpochMillis = expectedNextEpoch,
            dailyWorkStateLabelFr = formatWorkInfosStateFr(dailyInfos, emptyLabel = "Aucune tâche planifiée"),
            retryWorkStateLabelFr = formatWorkInfosStateFr(retryInfos, emptyLabel = "Aucune reprise active"),
            fallbackWorkStateLabelFr = formatWorkInfosStateFr(fallbackInfos, emptyLabel = "Aucun rappel planifié"),
            diagnosticTestWorkStateLabelFr = formatWorkInfosStateFr(diagTestInfos, emptyLabel = "Aucun test en cours"),
            hasActiveDailyWork = hasActiveDaily,
            isDiagnosticTestPending = isDiagPending,
            inspectedAtEpochMillis = System.currentTimeMillis(),
        )
    }

    /**
     * Safely recreates missing or invalid scheduled background work without duplicating workers,
     * resetting user preferences, or sending unnecessary notifications.
     */
    suspend fun repairScheduling(
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): ZonedDateTime? {
        val prefs = preferencesRepository.getPreferences()
        val remoteEnabled = runCatching { isRemoteNotificationsEnabled() }.getOrDefault(false)
        if (!prefs.notificationsEnabled && !remoteEnabled) {
            cancelAllScheduledChecks()
            return null
        }

        val dailyInfos = withContext(Dispatchers.IO) { queryUniqueWorkSafe(WORK_NAME_DAILY_CHECK) }
        val activeDailyCount = dailyInfos.count {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
        }
        val expectedNext = BlainvilleTimeRules.calculateNextDailyCheck(
            now = now,
            checkHour = prefs.dailyCheckHour,
            checkMinute = prefs.dailyCheckMinute,
        )

        // Recreate cleanly using ExistingWorkPolicy.REPLACE to guarantee a single valid unique worker
        val scheduled = if (activeDailyCount != 1 || prefs.nextScheduledRunEpochMillis == null) {
            scheduleNextDailyCheck(now)
        } else {
            val recorded = prefs.nextScheduledRunEpochMillis
            if (recorded < now.toInstant().toEpochMilli()) {
                scheduleNextDailyCheck(now)
            } else {
                // Already healthy single worker — still refresh recorded expected timestamp safely
                preferencesRepository.recordNextScheduledRun(expectedNext.toInstant().toEpochMilli())
                expectedNext
            }
        }

        if (prefs.autoUpdateChecksEnabled) {
            schedulePeriodicUpdateChecks()
        }
        return scheduled
    }

    /**
     * Schedules an isolated one-time diagnostic worker with a minimum 60-second delay.
     * Completely separate from daily parking checks, Bark delivery, and parking history.
     */
    fun scheduleBackgroundDiagnosticTest(delaySeconds: Long = DIAGNOSTIC_TEST_MIN_DELAY_SECONDS): Long {
        val safeDelay = delaySeconds.coerceAtLeast(DIAGNOSTIC_TEST_MIN_DELAY_SECONDS)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresCharging(false)
            .setRequiresBatteryNotLow(false)
            .setRequiresStorageNotLow(false)
            .setRequiresDeviceIdle(false)
            .build()

        val request = OneTimeWorkRequestBuilder<BackgroundDiagnosticTestWorker>()
            .setInitialDelay(safeDelay, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .addTag(TAG_DIAGNOSTIC_TEST_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_DIAGNOSTIC_TEST,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return safeDelay
    }

    private fun queryUniqueWorkSafe(uniqueWorkName: String): List<WorkInfo> =
        runCatching { workManager.getWorkInfosForUniqueWork(uniqueWorkName).get() }
            .getOrDefault(emptyList())

    private fun formatWorkInfosStateFr(infos: List<WorkInfo>, emptyLabel: String): String {
        if (infos.isEmpty()) return emptyLabel
        val primary = infos.firstOrNull {
            it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
        } ?: infos.first()
        return when (primary.state) {
            WorkInfo.State.ENQUEUED -> "Planifiée (ENQUEUED)"
            WorkInfo.State.RUNNING -> "En cours d'exécution (RUNNING)"
            WorkInfo.State.SUCCEEDED -> "Terminée avec succès (SUCCEEDED)"
            WorkInfo.State.FAILED -> "Échouée (FAILED)"
            WorkInfo.State.BLOCKED -> "En attente (BLOCKED)"
            WorkInfo.State.CANCELLED -> "Annulée (CANCELLED)"
        }
    }

    /**
     * Persist the retry number across process restarts. A missing publication keeps
     * the normal slots. Only a connection failure uses the faster schedule.
     */
    fun scheduleNextRetry(
        targetRestrictionDate: LocalDate,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
        connectionFailure: Boolean = false,
        consecutiveRetries: Int = 0,
        fromRetry: Boolean = false,
    ): ZonedDateTime? {
        val nextSlot = if (connectionFailure) {
            BlainvilleTimeRules.nextConnectionRetry(now, targetRestrictionDate, consecutiveRetries)
        } else {
            BlainvilleTimeRules.nextRetrySlotAfter(now, targetRestrictionDate)
        } ?: return null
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
            .putInt(KEY_CONNECTION_RETRIES, if (connectionFailure) consecutiveRetries + 1 else 0)
            .build()

        val request = OneTimeWorkRequestBuilder<DailyParkingCheckWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(TAG_PARKING_WORK)
            .build()

        workManager.enqueueUniqueWork(
            WORK_NAME_RETRY_CHECK,
            if (fromRetry) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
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

    fun finishConfirmedCheck(fromRetry: Boolean) {
        // A retry must be allowed to finish normally, including any pending Bark submission.
        if (!fromRetry) workManager.cancelUniqueWork(WORK_NAME_RETRY_CHECK)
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
        const val WORK_NAME_DIAGNOSTIC_TEST = "blainville_bg_diagnostic_test"
        const val TAG_PARKING_WORK = "stationnement_blainville_work"
        const val TAG_BARK_WORK = "stationnement_blainville_bark_work"
        const val TAG_UPDATE_WORK = "stationnement_blainville_update_work"
        const val TAG_DIAGNOSTIC_TEST_WORK = "stationnement_blainville_diag_test_work"

        const val KEY_RUN_TYPE = "run_type"
        const val KEY_TARGET_DATE_ISO = "target_date_iso"
        const val KEY_CONNECTION_RETRIES = "connection_retries"
        const val KEY_BARK_STATUS_NAME = "bark_status_name"
        const val KEY_BARK_IS_FALLBACK = "bark_is_fallback"
        const val RUN_TYPE_DAILY = "DAILY"
        const val RUN_TYPE_RETRY = "RETRY"

        const val BARK_INITIAL_BACKOFF_SECONDS = 15L
        const val DIAGNOSTIC_TEST_MIN_DELAY_SECONDS = 60L
    }
}
