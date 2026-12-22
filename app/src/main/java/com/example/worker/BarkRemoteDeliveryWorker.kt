package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import java.time.LocalDate

/**
 * Dedicated WorkManager worker for retrying temporary Bark API network failures with
 * exponential backoff. Never stores or receives device keys via Worker input Data,
 * never retries expired parking notifications (past 07:00 America/Toronto on targetDate),
 * and never blocks local Android notifications or daily scheduled checks.
 */
class BarkRemoteDeliveryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StationnementApplication).container
        val repository = container.parkingRepository
        val prefsRepo = container.preferencesRepository
        val barkManager = container.barkDeliveryManager

        val targetDateIso = inputData.getString(WorkScheduler.KEY_TARGET_DATE_ISO)
            ?: return Result.success()
        val targetDate = runCatching { LocalDate.parse(targetDateIso) }.getOrNull()
            ?: return Result.success()

        val now = BlainvilleTimeRules.nowBlainville()
        if (BlainvilleTimeRules.isRestrictionDateExpired(targetDate, now)) {
            repository.log(
                "INFO",
                "BARK",
                "Nouvel essai Bark annulé : la nuit du $targetDate est expirée.",
            )
            return Result.success()
        }

        val barkSettings = container.barkRecipientRepository.getSettings()
        if (!barkSettings.remoteNotificationsEnabled) {
            return Result.success()
        }

        val isFallback = inputData.getBoolean(WorkScheduler.KEY_BARK_IS_FALLBACK, false)

        return try {
            if (isFallback) {
                if (!barkSettings.remoteFailureWarningsEnabled) {
                    return Result.success()
                }
                // Do not send failure warning if an official confirmed status arrived in the meantime
                val record = repository.getRecordForDate(targetDate)
                if (record?.toParkingStatus()?.isConfirmedOfficial == true) {
                    return Result.success()
                }
                val report = barkManager.deliverFailureWarningToEnabledRecipients(
                    targetDate = targetDate,
                    now = now,
                )
                decideRetryResult(report.hasRetryableFailures, targetDate)
            } else {
                // Always prefer the latest confirmed official record in DB if available (handles status changes)
                val latestStatus = repository.getRecordForDate(targetDate)
                    ?.toParkingStatus()
                    ?.takeIf { it.isConfirmedOfficial }
                    ?: inputData.getString(WorkScheduler.KEY_BARK_STATUS_NAME)
                        ?.let { name -> runCatching { ParkingStatus.valueOf(name) }.getOrNull() }
                        ?.takeIf { it.isConfirmedOfficial }
                    ?: return Result.success()

                val report = barkManager.deliverStatusToEnabledRecipients(
                    targetDate = targetDate,
                    status = latestStatus,
                    now = now,
                )
                decideRetryResult(report.hasRetryableFailures, targetDate)
            }
        } catch (e: Exception) {
            repository.log(
                "WARN",
                "BARK",
                "Exception lors de la relance Bark : ${e.javaClass.simpleName}",
            )
            decideRetryResult(hasRetryableFailures = true, targetDate = targetDate)
        }
    }

    private fun decideRetryResult(
        hasRetryableFailures: Boolean,
        targetDate: LocalDate,
    ): Result {
        if (!hasRetryableFailures) {
            return Result.success()
        }
        val now = BlainvilleTimeRules.nowBlainville()
        if (BlainvilleTimeRules.isRestrictionDateExpired(targetDate, now)) {
            return Result.success()
        }
        return if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        const val MAX_RETRY_ATTEMPTS = 5
    }
}
