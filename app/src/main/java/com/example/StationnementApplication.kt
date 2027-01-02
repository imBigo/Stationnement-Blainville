package com.example

import android.app.Application
import android.content.Context
import com.example.data.bark.BarkApiClient
import com.example.data.bark.BarkDatabase
import com.example.data.bark.BarkRecipientRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.network.BlainvilleWebClient
import com.example.data.network.GitHubUpdateClient
import com.example.data.parser.BlainvilleHtmlParser
import com.example.data.repository.ParkingRepository
import com.example.notifications.BarkDeliveryManager
import com.example.notifications.ConfirmedStatusDelivery
import com.example.notifications.ParkingNotificationManager
import com.example.security.AndroidKeystoreDeviceKeyCipher
import com.example.security.DeviceKeyCipher
import com.example.updates.InAppUpdater
import com.example.widget.ParkingWidgetUpdater
import com.example.worker.WorkScheduler
import com.example.loisirs.ExplorerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(private val appContext: Context) {

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val barkDatabase: BarkDatabase by lazy { BarkDatabase.getInstance(appContext) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val okHttpClient: OkHttpClient by lazy { BlainvilleWebClient.defaultOkHttpClient() }
    internal val explorer by lazy { ExplorerRepository(appContext, okHttpClient) }
    val webClient: BlainvilleWebClient by lazy { BlainvilleWebClient(okHttpClient = okHttpClient) }
    val htmlParser: BlainvilleHtmlParser by lazy { BlainvilleHtmlParser() }
    val notificationManager: ParkingNotificationManager by lazy { ParkingNotificationManager(appContext) }
    val workScheduler: WorkScheduler by lazy {
        WorkScheduler(
            context = appContext,
            preferencesRepository = preferencesRepository,
            isRemoteNotificationsEnabled = { barkRecipientRepository.getSettings().remoteNotificationsEnabled },
        )
    }
    val deviceKeyCipher: DeviceKeyCipher by lazy { AndroidKeystoreDeviceKeyCipher() }

    val barkRecipientRepository: BarkRecipientRepository by lazy {
        BarkRecipientRepository(
            settingsDao = barkDatabase.barkLocalSettingsDao(),
            recipientDao = barkDatabase.barkRecipientDao(),
            deliveryDao = barkDatabase.barkDeliveryDao(),
            cipher = deviceKeyCipher,
        )
    }

    val barkApiClient: BarkApiClient by lazy {
        BarkApiClient(okHttpClient = okHttpClient)
    }

    val gitHubUpdateClient: GitHubUpdateClient by lazy {
        GitHubUpdateClient(okHttpClient = okHttpClient)
    }
    internal val updater by lazy { InAppUpdater(appContext, gitHubUpdateClient, okHttpClient) }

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

    val barkDeliveryManager: BarkDeliveryManager by lazy {
        BarkDeliveryManager(
            recipientRepository = barkRecipientRepository,
            barkPushClient = barkApiClient,
            logSink = { level, source, message ->
                parkingRepository.log(level, source, message)
            },
        )
    }

    val confirmedStatusDelivery by lazy {
        ConfirmedStatusDelivery(
            preferences = preferencesRepository,
            scheduler = workScheduler,
            postAndroid = { date, status, update ->
                notificationManager.showStatusNotification(date, status, isUpdate = update)
            },
            sendBark = barkDeliveryManager::deliverStatusToEnabledRecipients,
            log = { level, source, message -> parkingRepository.log(level, source, message) },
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

    // Keep a refresh alive when switching tabs or recreating the activity.
    internal fun checkExplorerOnOpen() {
        appScope.launch { container.explorer.onAppOpen() }
    }

    internal fun refreshExplorer() {
        appScope.launch { container.explorer.refreshMap() }
    }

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
                container.preferencesRepository.migrateGithubRepoIfNeeded()
                container.preferencesRepository.initializeVersionTrackingIfFirstInstall(BuildConfig.VERSION_CODE)
                val prefs = container.preferencesRepository.getPreferences()
                val barkSettings = container.barkRecipientRepository.getSettings()
                if ((prefs.notificationsEnabled || barkSettings.remoteNotificationsEnabled) &&
                    prefs.nextScheduledRunEpochMillis == null
                ) {
                    container.workScheduler.scheduleNextDailyCheck()
                }
                if (prefs.autoUpdateChecksEnabled) {
                    container.workScheduler.schedulePeriodicUpdateChecks()
                } else {
                    container.workScheduler.cancelPeriodicUpdateChecks()
                }
            }
        }
    }
}
