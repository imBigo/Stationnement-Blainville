package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.StationnementApplication
import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import java.util.concurrent.TimeUnit

/**
 * Independent periodic WorkManager task that checks GitHub Releases at most once every 24 hours.
 * Never interferes with parking status scheduling and never downloads or installs APKs silently.
 */
class UpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StationnementApplication).container
        val prefsRepo = container.preferencesRepository
        val prefs = prefsRepo.getPreferences()

        if (!prefs.autoUpdateChecksEnabled) {
            return Result.success()
        }

        val nowMillis = System.currentTimeMillis()
        val lastCheck = prefs.lastUpdateCheckEpochMillis
        if (lastCheck != null && (nowMillis - lastCheck) < MIN_INTERVAL_MILLIS) {
            return Result.success()
        }

        val repoSlug = GitHubUpdateClient.resolveEffectiveRepoSlug(prefs.githubRepoSlug)
        val result = container.gitHubUpdateClient.checkLatestRelease(
            rawRepoInput = repoSlug,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
        )

        return when (result) {
            is GitHubUpdateCheckResult.Success -> {
                val release = result.release
                prefsRepo.recordUpdateCheckSuccess(release, nowMillis)
                if (release.isUpdateAvailable && prefs.lastNotifiedUpdateTag != release.tagName) {
                    val posted = container.notificationManager.showUpdateAvailableNotification(
                        tagName = release.tagName,
                        releasePageUrl = release.releasePageUrl,
                    )
                    if (posted) {
                        prefsRepo.recordUpdateNotificationSent(release.tagName)
                    }
                    container.parkingRepository.log(
                        "INFO",
                        "UPDATE",
                        "Nouvelle version détectée en arrière-plan : ${release.tagName}.",
                    )
                }
                Result.success()
            }

            is GitHubUpdateCheckResult.Error -> {
                container.parkingRepository.log(
                    "WARN",
                    "UPDATE",
                    "Vérification auto des mises à jour : ${result.messageFr}",
                )
                Result.success()
            }
        }
    }

    companion object {
        val MIN_INTERVAL_MILLIS: Long = TimeUnit.HOURS.toMillis(24)
    }
}
