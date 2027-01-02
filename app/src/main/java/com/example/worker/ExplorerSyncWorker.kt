package com.example.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.StationnementApplication
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class ExplorerSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as StationnementApplication).container.explorer
        val complete = try {
            repo.daily()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        return if (!complete && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        // Two opportunities per day. The repository skips sources already verified today.
        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<ExplorerSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "explorer.municipal.v1", ExistingPeriodicWorkPolicy.KEEP, work,
            )
        }
    }
}
