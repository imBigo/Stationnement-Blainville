package com.example.notifications

import com.example.data.bark.BarkBatchDeliveryReport
import com.example.data.local.PreferencesRepository
import com.example.data.repository.RefreshOutcome
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NightPhase
import com.example.domain.ParkingStatus
import com.example.worker.WorkScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZonedDateTime

/** One instance per process, shared by the foreground refresh and the scheduled checks. */
class ConfirmedStatusDelivery(
    private val preferences: PreferencesRepository,
    private val scheduler: WorkScheduler,
    private val postAndroid: (LocalDate, ParkingStatus, Boolean) -> Boolean,
    private val sendBark: suspend (LocalDate, ParkingStatus, ZonedDateTime) -> BarkBatchDeliveryReport,
    private val log: suspend (String, String, String) -> Unit,
    private val clock: () -> ZonedDateTime = BlainvilleTimeRules::nowBlainville,
) {
    private val deliveryMutex = Mutex()

    suspend fun deliverIfConfirmed(outcome: RefreshOutcome) {
        if (outcome.confirmedForTargetNight) {
            deliver(outcome.resolvedState.targetDate, outcome.resolvedState.status)
        }
    }

    suspend fun deliver(
        date: LocalDate,
        status: ParkingStatus,
        fromRetry: Boolean = false,
    ) = deliveryMutex.withLock {
        val now = clock()
        val night = BlainvilleTimeRules.resolveNightContext(now)
        if (!status.isConfirmedOfficial || date != night.targetRestrictionDate ||
            (night.phase != NightPhase.EVENING_PUBLISHED_WINDOW && night.phase != NightPhase.ACTIVE_NIGHT)
        ) return@withLock

        // Always reread the persisted receipt *inside* the lock. A manual refresh and
        // a reconnect can both complete before either one has recorded the alert.
        val prefs = preferences.getPreferences()
        if (!BlainvilleTimeRules.isCheckDue(now, prefs.dailyCheckHour, prefs.dailyCheckMinute)) return@withLock

        val decision = NotificationDecisionEngine.evaluateStatusNotification(date, status, prefs)
        if (decision == NotificationDecision.SEND_STATUS) {
            val update = prefs.lastNotifiedDateIso == date.toString() && prefs.lastNotifiedStatus != null
            if (postAndroid(date, status, update)) {
                // Never lose the receipt if Android stops this job just after notify().
                withContext(NonCancellable) { preferences.recordNotificationSent(date, status) }
                log("INFO", "NOTIF", "Notification envoyée pour $date (${status.officialCodeLabel}).")
            } else {
                log("WARN", "NOTIF", "Notification non affichée. Vérifiez les permissions Android.")
            }
        } else {
            log("INFO", "NOTIF", "Notification ignorée : $decision.")
        }
        if (prefs.lastBackgroundErrorMessage != null) preferences.clearBackgroundError()

        // Preserve Bark's per-recipient filters, persisted claims and uncertain-timeout handling.
        try {
            val report = sendBark(date, status, now)
            if (report.hasRetryableFailures) {
                scheduler.scheduleBarkStatusRetry(date, status, clock())
            } else if (report.outcomes.isNotEmpty()) {
                scheduler.cancelBarkRetries()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("WARN", "BARK", "Erreur lors de l'envoi distant : ${e.javaClass.simpleName}")
        }
        scheduler.finishConfirmedCheck(fromRetry)
    }
}
