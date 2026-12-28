package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.time.Duration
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
        val runType = inputData.getString(WorkScheduler.KEY_RUN_TYPE) ?: WorkScheduler.RUN_TYPE_DAILY
        val fromRetry = runType == WorkScheduler.RUN_TYPE_RETRY
        val now = BlainvilleTimeRules.nowBlainville()
        val night = BlainvilleTimeRules.resolveNightContext(now)
        val targetDate = inputData.getString(WorkScheduler.KEY_TARGET_DATE_ISO)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: night.targetRestrictionDate

        try {
            // A constrained retry can be released hours or even days later.
            if (targetDate != night.targetRestrictionDate ||
                (night.phase != NightPhase.EVENING_PUBLISHED_WINDOW && night.phase != NightPhase.ACTIVE_NIGHT)
            ) {
                repository.log("INFO", "WORKER", "Vérification ignorée hors de la nuit du $targetDate.")
                return Result.success()
            }
            val prefs = prefsRepo.getPreferences()
            val barkSettings = container.barkRecipientRepository.getSettings()
            if (!prefs.notificationsEnabled && !barkSettings.remoteNotificationsEnabled) return Result.success()

            prefsRepo.recordBackgroundExecution(System.currentTimeMillis())
            repository.log("INFO", "WORKER", "Exécution en arrière-plan ($runType) démarrée.")

            val shouldArmFallback = (prefs.notificationsEnabled && prefs.failureNotificationsEnabled) ||
                (barkSettings.remoteNotificationsEnabled && barkSettings.remoteFailureWarningsEnabled)
            if (!fromRetry && shouldArmFallback) scheduler.scheduleFallbackReminder(targetDate, now)

            val outcome = repository.refreshFromOfficialSource(
                source = if (fromRetry) "RETRY" else "WORKER",
                forceNetwork = true,
                now = now,
            )
            val state = outcome.resolvedState
            if (outcome.confirmedForTargetNight && state.status.isConfirmedOfficial && state.targetDate == targetDate) {
                container.confirmedStatusDelivery.deliver(targetDate, state.status, fromRetry)
                return Result.success()
            }

            // Measure delays from the end of the HTTP request, after any DNS or socket timeout.
            val finished = BlainvilleTimeRules.nowBlainville()
            if (BlainvilleTimeRules.isRestrictionDateExpired(targetDate, finished)) return Result.success()
            if (!outcome.networkSucceeded || !outcome.errorMessage.isNullOrBlank()) {
                prefsRepo.recordBackgroundError(outcome.errorMessage ?: "Statut non confirmé pour $targetDate.")
            }
            val offline = !outcome.networkSucceeded && state.isConnectionFailure
            val next = scheduler.scheduleNextRetry(
                targetRestrictionDate = targetDate,
                now = finished,
                connectionFailure = offline,
                consecutiveRetries = inputData.getInt(WorkScheduler.KEY_CONNECTION_RETRIES, 0),
                fromRetry = fromRetry,
            )
            val message = when {
                next == null -> "Fin des reprises pour la nuit du $targetDate."
                offline -> "Connexion interrompue. Reprise dans ${Duration.between(finished, next).seconds} s " +
                    "si Internet est disponible, sinon au retour du réseau."
                else -> "Statut non confirmé pour $targetDate. Nouvel essai prévu à ${BlainvilleTimeRules.formatTime24h(next)}."
            }
            repository.log("WARN", "WORKER", message)
            return Result.success()
        } catch (e: CancellationException) {
            // Let WorkManager handle constraint loss without recording a false error.
            throw e
        } catch (e: Exception) {
            prefsRepo.recordBackgroundError("Erreur inattendue en arrière-plan : ${e.message ?: e.javaClass.simpleName}")
            repository.log("ERROR", "WORKER", "Exception inattendue : ${e.message}")
            return Result.success()
        } finally {
            if (!fromRetry && currentCoroutineContext().isActive) {
                scheduler.scheduleNextDailyCheck(BlainvilleTimeRules.nowBlainville())
            }
        }
    }
}
