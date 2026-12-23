package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules

/**
 * Isolated diagnostic worker scheduled on demand with a >= 60-second delay to verify
 * that WorkManager executes properly in the background on the user's device.
 *
 * Strictly isolated from production state:
 * - Does NOT alter daily/retry/fallback parking schedules.
 * - Does NOT send Bark iPhone notifications.
 * - Does NOT modify parking history or notification deduplication records.
 * - Does NOT overwrite production lastBackgroundRunEpochMillis.
 */
class BackgroundDiagnosticTestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StationnementApplication).container
        val prefsRepo = container.preferencesRepository
        val notificationManager = container.notificationManager
        val repository = container.parkingRepository
        val executedAt = System.currentTimeMillis()

        return try {
            val posted = notificationManager.showBackgroundDiagnosticTestNotification(executedAt)
            val timeLabel = BlainvilleTimeRules.formatEpochTimeShortFr(executedAt)
            val message = if (posted) {
                "Exécution arrière-plan réussie à $timeLabel (notification de test affichée)."
            } else {
                "Exécution arrière-plan réussie à $timeLabel, mais notification bloquée par Android."
            }
            prefsRepo.recordDiagnosticTestResult(
                epochMillis = executedAt,
                succeeded = posted,
                message = message,
            )
            repository.log(if (posted) "INFO" else "WARN", "DIAG_TEST", message)
            Result.success()
        } catch (e: Exception) {
            val msg = "Échec du test en arrière-plan : ${e.message ?: e.javaClass.simpleName}"
            prefsRepo.recordDiagnosticTestResult(
                epochMillis = executedAt,
                succeeded = false,
                message = msg,
            )
            repository.log("ERROR", "DIAG_TEST", msg)
            Result.success()
        }
    }
}
