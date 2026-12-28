package com.example

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.bark.BarkBatchDeliveryReport
import com.example.data.local.PreferencesRepository
import com.example.domain.BlainvilleTimeRules
import com.example.domain.ParkingStatus
import com.example.domain.ServiceHealthLevel
import com.example.notifications.ConfirmedStatusDelivery
import com.example.notifications.NotificationSystemStatus
import com.example.worker.WorkScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZonedDateTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkDiagnosticsAndUpgradeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var workScheduler: WorkScheduler

    private val grantedNotificationStatus = NotificationSystemStatus(
        hasRuntimePermission = true,
        areAppNotificationsEnabled = true,
        isStatusChannelBlocked = false,
        isAlertsChannelBlocked = false,
    )

    private val blockedNotificationStatus = NotificationSystemStatus(
        hasRuntimePermission = false,
        areAppNotificationsEnabled = false,
        isStatusChannelBlocked = true,
        isAlertsChannelBlocked = true,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dataStoreFile = File(tempFolder.newFolder(), "prefs_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(UnconfinedTestDispatcher()),
            produceFile = { dataStoreFile },
        )
        preferencesRepository = PreferencesRepository(dataStore)
        workScheduler = WorkScheduler(
            context = context,
            preferencesRepository = preferencesRepository,
            isRemoteNotificationsEnabled = { false },
        )
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        WorkManager.getInstance(context).pruneWork().result.get()
    }

    @Test
    fun `inspectWorkManagerDiagnostics reports all four health states accurately`() = runTest {
        val now = ZonedDateTime.of(2026, 12, 22, 16, 0, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)

        // 1. DISABLED when both Android and Bark notifications are off
        preferencesRepository.setNotificationsEnabled(false)
        val disabledDiag = workScheduler.inspectWorkManagerDiagnostics(
            prefs = preferencesRepository.getPreferences(),
            remoteNotificationsEnabled = false,
            notificationSystemStatus = grantedNotificationStatus,
            now = now,
        )
        assertEquals(ServiceHealthLevel.DISABLED, disabledDiag.healthLevel)
        assertFalse(disabledDiag.hasActiveDailyWork)

        // 2. NOT_SCHEDULED when enabled in preferences but WorkManager has no enqueued daily task
        preferencesRepository.setNotificationsEnabled(true)
        val notScheduledDiag = workScheduler.inspectWorkManagerDiagnostics(
            prefs = preferencesRepository.getPreferences(),
            remoteNotificationsEnabled = false,
            notificationSystemStatus = grantedNotificationStatus,
            now = now,
        )
        assertEquals(ServiceHealthLevel.NOT_SCHEDULED, notScheduledDiag.healthLevel)
        assertFalse(notScheduledDiag.hasActiveDailyWork)

        // 3. ACTIVE once WorkScheduler actually enqueues the unique daily check task
        val scheduledRun = workScheduler.scheduleNextDailyCheck(now)
        assertNotNull(scheduledRun)
        val activeDiag = workScheduler.inspectWorkManagerDiagnostics(
            prefs = preferencesRepository.getPreferences(),
            remoteNotificationsEnabled = false,
            notificationSystemStatus = grantedNotificationStatus,
            now = now,
        )
        assertEquals(ServiceHealthLevel.ACTIVE, activeDiag.healthLevel)
        assertTrue(activeDiag.hasActiveDailyWork)
        assertTrue(activeDiag.dailyWorkStateLabelFr.contains("ENQUEUED"))

        // 4a. CHECK_CONFIG when scheduled but Android blocks notifications
        val blockedDiag = workScheduler.inspectWorkManagerDiagnostics(
            prefs = preferencesRepository.getPreferences(),
            remoteNotificationsEnabled = false,
            notificationSystemStatus = blockedNotificationStatus,
            now = now,
        )
        assertEquals(ServiceHealthLevel.CHECK_CONFIG, blockedDiag.healthLevel)

        // 4b. CHECK_CONFIG when scheduled and permitted, but last background run recorded an error
        preferencesRepository.recordBackgroundError("Échec réseau en arrière-plan")
        val bgErrorDiag = workScheduler.inspectWorkManagerDiagnostics(
            prefs = preferencesRepository.getPreferences(),
            remoteNotificationsEnabled = false,
            notificationSystemStatus = grantedNotificationStatus,
            now = now,
        )
        assertEquals(ServiceHealthLevel.CHECK_CONFIG, bgErrorDiag.healthLevel)
    }

    @Test
    fun `repairScheduling recreates missing daily task without duplicating workers or resetting preferences`() = runTest {
        val now = ZonedDateTime.of(2026, 12, 22, 16, 0, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)
        preferencesRepository.setNotificationsEnabled(true)
        preferencesRepository.setDailyCheckTime(17, 20)

        // WorkManager starts empty -> repairScheduling must create exactly 1 unique ENQUEUED daily worker
        val repairedTime = workScheduler.repairScheduling(now)
        assertNotNull(repairedTime)
        val infos1 = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME_DAILY_CHECK)
            .get()
        assertEquals(1, infos1.count { it.state == WorkInfo.State.ENQUEUED })

        // Calling repairScheduling a second time must keep a single active worker and preserve check time
        workScheduler.repairScheduling(now)
        val infos2 = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME_DAILY_CHECK)
            .get()
        assertEquals(1, infos2.count { it.state == WorkInfo.State.ENQUEUED })

        val prefsAfter = preferencesRepository.getPreferences()
        assertEquals(17, prefsAfter.dailyCheckHour)
        assertEquals(20, prefsAfter.dailyCheckMinute)
    }

    @Test
    fun `scheduleBackgroundDiagnosticTest enforces minimum 60s delay and stays isolated from daily work`() = runTest {
        val enforcedDelay = workScheduler.scheduleBackgroundDiagnosticTest(delaySeconds = 10L)
        assertEquals(WorkScheduler.DIAGNOSTIC_TEST_MIN_DELAY_SECONDS, enforcedDelay)

        val diagInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME_DIAGNOSTIC_TEST)
            .get()
        assertEquals(1, diagInfos.count { it.state == WorkInfo.State.ENQUEUED })

        // Production daily work was NOT touched or scheduled by the diagnostic test
        val dailyInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME_DAILY_CHECK)
            .get()
        assertTrue(
            dailyInfos.none {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
            },
        )
    }

    @Test
    fun `post-upgrade release notes never trigger on fresh install, trigger once on upgrade, and history view mode persists`() = runTest {
        // Fresh install: initializeVersionTrackingIfFirstInstall records current versionCode silently
        preferencesRepository.initializeVersionTrackingIfFirstInstall(BuildConfig.VERSION_CODE)
        val freshPrefs = preferencesRepository.getPreferences()
        assertEquals(BuildConfig.VERSION_CODE, freshPrefs.lastSeenAppVersionCode)
        assertFalse(
            "Fresh installation must NOT show upgrade release notes",
            freshPrefs.lastSeenAppVersionCode != null && freshPrefs.lastSeenAppVersionCode < BuildConfig.VERSION_CODE,
        )

        // Simulate upgrading from an earlier installed version (versionCode 1 -> BuildConfig.VERSION_CODE)
        preferencesRepository.markUpgradeReleaseNotesSeen(1)
        val upgradedPrefs = preferencesRepository.getPreferences()
        assertTrue(
            "Upgraded installation must show release notes once",
            upgradedPrefs.lastSeenAppVersionCode != null && upgradedPrefs.lastSeenAppVersionCode < BuildConfig.VERSION_CODE,
        )

        // Dismissing marks current versionCode seen -> won't show again
        preferencesRepository.markUpgradeReleaseNotesSeen(BuildConfig.VERSION_CODE)
        val afterDismiss = preferencesRepository.getPreferences()
        assertEquals(BuildConfig.VERSION_CODE, afterDismiss.lastSeenAppVersionCode)

        // Preferred history display mode persists across reads
        assertEquals("CALENDAR", afterDismiss.historyDisplayMode)
        preferencesRepository.setHistoryDisplayMode("LIST")
        assertEquals("LIST", preferencesRepository.getPreferences().historyDisplayMode)
        preferencesRepository.setHistoryDisplayMode("CALENDAR")
        assertEquals("CALENDAR", preferencesRepository.getPreferences().historyDisplayMode)
    }

    @Test
    fun `offline daily check keeps an independent reminder and one connected retry in ten seconds`() = runTest {
        val now = ZonedDateTime.of(2026, 12, 28, 17, 2, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)
        val target = now.toLocalDate().plusDays(1)
        val wm = WorkManager.getInstance(context)
        fun active(name: String) = wm.getWorkInfosForUniqueWork(name).get().filterNot { it.state.isFinished }
        workScheduler.scheduleNextDailyCheck(now)
        workScheduler.scheduleFallbackReminder(target, now)
        preferencesRepository.recordBackgroundError("Connexion indisponible")
        repeat(2) {
            assertEquals(now.plusSeconds(10), workScheduler.scheduleNextRetry(target, now, connectionFailure = true))
        }
        val retry = active(WorkScheduler.WORK_NAME_RETRY_CHECK).single()
        assertEquals(10_000L, retry.initialDelayMillis)
        assertEquals(NetworkType.CONNECTED, retry.constraints.requiredNetworkType)
        val daily = active(WorkScheduler.WORK_NAME_DAILY_CHECK).single()
        val reminder = active(WorkScheduler.WORK_NAME_FALLBACK_REMINDER).single()
        assertEquals(NetworkType.NOT_REQUIRED, daily.constraints.requiredNetworkType)
        assertEquals(NetworkType.NOT_REQUIRED, reminder.constraints.requiredNetworkType)
        val diag = workScheduler.inspectWorkManagerDiagnostics(
            preferencesRepository.getPreferences(), false, grantedNotificationStatus, now,
        )
        assertEquals(ServiceHealthLevel.ACTIVE, diag.healthLevel)
        assertTrue(diag.healthSummaryFr.contains("essai automatique"))
        // A successful retry must not cancel itself before Android can post the notification.
        workScheduler.finishConfirmedCheck(fromRetry = true)
        assertEquals(retry.id, active(WorkScheduler.WORK_NAME_RETRY_CHECK).single().id)
        assertTrue(active(WorkScheduler.WORK_NAME_FALLBACK_REMINDER).isEmpty())
        assertEquals(daily.id, active(WorkScheduler.WORK_NAME_DAILY_CHECK).single().id)
    }

    @Test
    fun `manual refresh and reconnect racing after a failure post one Android alert and clear diagnostics`() = runTest {
        var now = ZonedDateTime.of(2026, 12, 28, 17, 1, 0, 0, BlainvilleTimeRules.BLAINVILLE_ZONE)
        val date = now.toLocalDate().plusDays(1)
        preferencesRepository.setDailyCheckTime(17, 2)
        val receipts = mutableListOf<Boolean>()
        val delivery = ConfirmedStatusDelivery(
            preferencesRepository, workScheduler,
            postAndroid = { _, _, update -> receipts.add(update) },
            sendBark = { _, _, _ -> BarkBatchDeliveryReport(emptyList()) },
            log = { _, _, _ -> },
            clock = { now },
        )
        delivery.deliver(date, ParkingStatus.AUTHORIZED_ODD)
        assertTrue(receipts.isEmpty())
        now = now.withMinute(2)
        preferencesRepository.recordBackgroundError("Connexion indisponible")
        workScheduler.scheduleNextRetry(date, now, connectionFailure = true)
        workScheduler.scheduleFallbackReminder(date, now)
        now = now.withMinute(4)
        val manual = launch { delivery.deliver(date, ParkingStatus.AUTHORIZED_ODD) }
        val retry = launch { delivery.deliver(date, ParkingStatus.AUTHORIZED_ODD, fromRetry = true) }
        manual.join()
        retry.join()
        assertEquals(listOf(false), receipts)
        val prefs = preferencesRepository.getPreferences()
        assertEquals(date.toString(), prefs.lastNotifiedDateIso)
        assertNotNull(prefs.lastAndroidNotificationEpochMillis)
        assertTrue(prefs.lastBackgroundErrorMessage == null && prefs.lastBackgroundErrorEpochMillis == null)
        val wm = WorkManager.getInstance(context)
        for (name in listOf(WorkScheduler.WORK_NAME_RETRY_CHECK, WorkScheduler.WORK_NAME_FALLBACK_REMINDER)) {
            assertTrue(wm.getWorkInfosForUniqueWork(name).get().all { it.state.isFinished })
        }
        delivery.deliver(date, ParkingStatus.PROHIBITED)
        assertEquals(listOf(false, true), receipts)
        now = date.atTime(7, 0).atZone(BlainvilleTimeRules.BLAINVILLE_ZONE)
        delivery.deliver(date, ParkingStatus.AUTHORIZED_EVEN)
        assertEquals(listOf(false, true), receipts)
    }
}
