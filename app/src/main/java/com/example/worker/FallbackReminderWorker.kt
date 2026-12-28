package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import com.example.domain.ParkingStatus
import com.example.notifications.NotificationDecision
import com.example.notifications.NotificationDecisionEngine
import java.time.LocalDate

/**
 * Independent local fallback reminder executed around 19:00 America/Toronto (even if offline)
 * whenever no confirmed official parking status has been obtained for the upcoming night.
 */
class FallbackReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StationnementApplication).container
        val repository = container.parkingRepository
        val prefsRepo = container.preferencesRepository
        val notificationManager = container.notificationManager

        val now = BlainvilleTimeRules.nowBlainville()
        val nightContext = BlainvilleTimeRules.resolveNightContext(now)
        if (nightContext.phase == NightPhase.OFF_SEASON) {
            return Result.success()
        }

        val targetDate = inputData.getString(WorkScheduler.KEY_TARGET_DATE_ISO)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: nightContext.targetRestrictionDate

        if (targetDate != nightContext.targetRestrictionDate ||
            BlainvilleTimeRules.isRestrictionDateExpired(targetDate, now)
        ) return Result.success()

        val record = repository.getRecordForDate(targetDate)
        val hasConfirmed = record?.toParkingStatus()?.isConfirmedOfficial == true
        val prefs = prefsRepo.getPreferences()

        val decision = NotificationDecisionEngine.evaluateFallbackNotification(
            targetDate = targetDate,
            hasConfirmedRecordForDate = hasConfirmed,
            preferences = prefs,
        )

        if (decision == NotificationDecision.SEND_FALLBACK_UNCONFIRMED) {
            val posted = notificationManager.showStatusNotification(
                targetDate = targetDate,
                status = ParkingStatus.UNAVAILABLE,
            )
            if (posted) {
                prefsRepo.recordFallbackNotificationSent(targetDate)
                repository.log(
                    "WARN",
                    "FALLBACK",
                    "Rappel local de 19 h envoyé : statut non confirmé pour $targetDate.",
                )
            } else {
                repository.log("WARN", "FALLBACK", "Rappel local non affiché (permission refusée).")
            }
        } else {
            repository.log("INFO", "FALLBACK", "Rappel local ignoré pour $targetDate ($decision).")
        }

        // Optional remote failure warnings via Bark (completely isolated from local fallback)
        val barkSettings = container.barkRecipientRepository.getSettings()
        if (!hasConfirmed && barkSettings.remoteNotificationsEnabled && barkSettings.remoteFailureWarningsEnabled) {
            try {
                val report = container.barkDeliveryManager.deliverFailureWarningToEnabledRecipients(
                    targetDate = targetDate,
                    now = now,
                )
                if (report.hasRetryableFailures) {
                    container.workScheduler.scheduleBarkFallbackRetry(targetDate, now)
                }
            } catch (e: Exception) {
                repository.log(
                    "WARN",
                    "BARK",
                    "Erreur isolée lors de l'avertissement d'échec distant : ${e.javaClass.simpleName}",
                )
            }
        }

        container.updateAllWidgets()
        return Result.success()
    }
}
