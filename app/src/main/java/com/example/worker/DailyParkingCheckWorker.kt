package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import com.example.notifications.NotificationDecision
import com.example.notifications.NotificationDecisionEngine
import java.time.LocalDate

class DailyParkingCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StationnementApplication).container
        val repository = container.parkingRepository
        val prefsRepo = container.preferencesRepository
        val scheduler = container.workScheduler
        val notificationManager = container.notificationManager

        val runType = inputData.getString(WorkScheduler.KEY_RUN_TYPE) ?: WorkScheduler.RUN_TYPE_DAILY
        val now = BlainvilleTimeRules.nowBlainville()
        val nowMillis = System.currentTimeMillis()

        prefsRepo.recordBackgroundExecution(nowMillis)
        repository.log("INFO", "WORKER", "Exécution en arrière-plan ($runType) démarrée.")

        return try {
            val prefs = prefsRepo.getPreferences()
            val nightContext = BlainvilleTimeRules.resolveNightContext(now)

            if (nightContext.phase == NightPhase.OFF_SEASON) {
                prefsRepo.clearBackgroundError()
                repository.log("INFO", "WORKER", "Hors saison hivernale — aucune vérification requise.")
                container.updateAllWidgets()
                Result.success()
            } else {
                val targetDate = inputData.getString(WorkScheduler.KEY_TARGET_DATE_ISO)
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: nightContext.targetRestrictionDate

                // Ensure independent ~19:00 fallback reminder is armed when local or remote failure warnings are enabled
                val barkSettings = container.barkRecipientRepository.getSettings()
                val shouldArmFallback = (prefs.notificationsEnabled && prefs.failureNotificationsEnabled) ||
                    (barkSettings.remoteNotificationsEnabled && barkSettings.remoteFailureWarningsEnabled)
                if (runType == WorkScheduler.RUN_TYPE_DAILY && shouldArmFallback) {
                    scheduler.scheduleFallbackReminder(targetDate, now)
                }

                val outcome = repository.refreshFromOfficialSource(
                    source = if (runType == WorkScheduler.RUN_TYPE_RETRY) "RETRY" else "WORKER",
                    forceNetwork = true,
                    now = now,
                )

                val currentState = outcome.resolvedState
                if (outcome.confirmedForTargetNight && currentState.status.isConfirmedOfficial) {
                    prefsRepo.clearBackgroundError()
                    // Valid status obtained -> stop retrying and cancel fallback reminder
                    scheduler.cancelRetriesAndFallback()

                    val latestPrefs = prefsRepo.getPreferences()
                    val isStatusChange = latestPrefs.lastNotifiedDateIso == currentState.targetDate.toString() &&
                        latestPrefs.lastNotifiedStatus != null &&
                        latestPrefs.lastNotifiedStatus != currentState.status.name

                    val decision = NotificationDecisionEngine.evaluateStatusNotification(
                        targetDate = currentState.targetDate,
                        status = currentState.status,
                        preferences = latestPrefs,
                    )

                    if (decision == NotificationDecision.SEND_STATUS) {
                        val posted = notificationManager.showStatusNotification(
                            targetDate = currentState.targetDate,
                            status = currentState.status,
                            isUpdate = isStatusChange,
                        )
                        if (posted) {
                            prefsRepo.recordNotificationSent(currentState.targetDate, currentState.status)
                            repository.log(
                                "INFO",
                                "NOTIF",
                                "Notification envoyée pour ${currentState.targetDate} (${currentState.status.officialCodeLabel}).",
                            )
                        } else {
                            repository.log("WARN", "NOTIF", "Permission de notification refusée — alerte non affichée.")
                        }
                    } else {
                        repository.log("INFO", "NOTIF", "Notification ignorée : $decision.")
                    }

                    // Independent remote iPhone (Bark) delivery — isolated so failures never block native alerts or future checks
                    val latestBarkSettings = container.barkRecipientRepository.getSettings()
                    if (latestBarkSettings.remoteNotificationsEnabled) {
                        try {
                            val barkReport = container.barkDeliveryManager.deliverStatusToEnabledRecipients(
                                targetDate = currentState.targetDate,
                                status = currentState.status,
                                now = now,
                            )
                            if (barkReport.hasRetryableFailures) {
                                scheduler.scheduleBarkStatusRetry(
                                    targetRestrictionDate = currentState.targetDate,
                                    status = currentState.status,
                                    now = now,
                                )
                            } else {
                                scheduler.cancelBarkRetries()
                            }
                        } catch (e: Exception) {
                            repository.log(
                                "ERROR",
                                "BARK",
                                "Erreur isolée lors de l'envoi distant : ${e.javaClass.simpleName}",
                            )
                        }
                    }
                } else {
                    if (!outcome.networkSucceeded || !outcome.errorMessage.isNullOrBlank()) {
                        prefsRepo.recordBackgroundError(
                            message = outcome.errorMessage ?: "Statut non confirmé pour $targetDate.",
                            epochMillis = System.currentTimeMillis(),
                        )
                    }
                    // Missing target date or fetch/parse error -> schedule next retry slot
                    val nextRetry = scheduler.scheduleNextRetry(targetDate, now)
                    if (nextRetry != null) {
                        repository.log(
                            "WARN",
                            "WORKER",
                            "Statut non confirmé pour $targetDate. Nouvel essai planifié à ${BlainvilleTimeRules.formatTime24h(nextRetry)}.",
                        )
                    } else {
                        repository.log(
                            "WARN",
                            "WORKER",
                            "Statut non confirmé pour $targetDate et tous les essais jusqu'à 19 h ont été effectués.",
                        )
                    }
                }
                Result.success()
            }
        } catch (e: Exception) {
            prefsRepo.recordBackgroundError(
                message = "Erreur inattendue en arrière-plan : ${e.message ?: e.javaClass.simpleName}",
                epochMillis = System.currentTimeMillis(),
            )
            repository.log("ERROR", "WORKER", "Exception inattendue : ${e.message}")
            Result.success()
        } finally {
            // Always schedule the next day's check on DAILY runs, even if today failed
            if (runType == WorkScheduler.RUN_TYPE_DAILY) {
                val afterNow = BlainvilleTimeRules.nowBlainville().plusSeconds(65)
                val nextRun = scheduler.scheduleNextDailyCheck(afterNow)
                if (nextRun != null) {
                    repository.log(
                        "INFO",
                        "WORKER",
                        "Prochaine vérification quotidienne planifiée : ${BlainvilleTimeRules.formatFullDateFr(nextRun.toLocalDate())} à ${BlainvilleTimeRules.formatTime24h(nextRun)}.",
                    )
                }
            }
        }
    }
}
