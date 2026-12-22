package com.example

import android.app.Application
import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.network.BlainvilleWebClient
import com.example.data.parser.BlainvilleHtmlParser
import com.example.data.repository.ParkingRepository
import com.example.notifications.ParkingNotificationManager
import com.example.widget.ParkingWidgetUpdater
import com.example.worker.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val appContext: Context) {

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val webClient: BlainvilleWebClient by lazy { BlainvilleWebClient() }
    val htmlParser: BlainvilleHtmlParser by lazy { BlainvilleHtmlParser() }
    val notificationManager: ParkingNotificationManager by lazy { ParkingNotificationManager(appContext) }
    val workScheduler: WorkScheduler by lazy { WorkScheduler(appContext, preferencesRepository) }

    val parkingRepository: ParkingRepository by lazy {
        ParkingRepository(
            htmlFetcher = webClient,
            parser = htmlParser,
            parkingDao = database.parkingDao(),
            diagnosticLogDao = database.diagnosticLogDao(),
            preferencesRepository = preferencesRepository,
            onDataUpdated = { updateAllWidgets() },
        )
    }

    suspend fun updateAllWidgets() {
        ParkingWidgetUpdater.updateAllWidgets(appContext)
    }
}

class StationnementApplication : Application(), androidx.work.Configuration.Provider {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationManager.ensureChannelsCreated()

        appScope.launch {
            runCatching {
                val prefs = container.preferencesRepository.getPreferences()
                if (prefs.notificationsEnabled && prefs.nextScheduledRunEpochMillis == null) {
                    container.workScheduler.scheduleNextDailyCheck()
                }
            }
        }
    }
}
