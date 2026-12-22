package com.example.notifications

import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import com.example.domain.UserPreferences
import java.time.LocalDate

enum class NotificationDecision {
    SEND_STATUS,
    SEND_FALLBACK_UNCONFIRMED,
    SKIP_DISABLED,
    SKIP_DUPLICATE,
    SKIP_FILTERED_OUT,
    SKIP_NOT_APPLICABLE,
}

object NotificationDecisionEngine {

    /**
     * Decides whether to post a daily status notification for [targetDate] and [status].
     * - Prevents duplicates for the same date AND same status.
     * - Allows re-notifying if a subsequent check detects a CHANGED official status for the same date.
     * - Respects user's filter preference (All nights / Prohibited & partial / Prohibited only).
     */
    fun evaluateStatusNotification(
        targetDate: LocalDate,
        status: ParkingStatus,
        preferences: UserPreferences,
    ): NotificationDecision {
        if (!preferences.notificationsEnabled) {
            return NotificationDecision.SKIP_DISABLED
        }
        if (!status.isConfirmedOfficial) {
            return NotificationDecision.SKIP_NOT_APPLICABLE
        }

        val targetIso = targetDate.toString()
        if (
            preferences.lastNotifiedDateIso == targetIso &&
            preferences.lastNotifiedStatus == status.name
        ) {
            return NotificationDecision.SKIP_DUPLICATE
        }

        val allowedByFilter = when (preferences.notificationFilterMode) {
            NotificationFilterMode.ALL_NIGHTS -> true
            NotificationFilterMode.PROHIBITED_AND_PARTIAL ->
                status.isProhibited || status.isPartiallyAuthorized
            NotificationFilterMode.PROHIBITED_ONLY ->
                status.isProhibited
        }

        return if (allowedByFilter) {
            NotificationDecision.SEND_STATUS
        } else {
            NotificationDecision.SKIP_FILTERED_OUT
        }
    }

    /**
     * Decides whether the independent ~19:00 local fallback notification should be sent
     * when no confirmed official status has been obtained for [targetDate].
     */
    fun evaluateFallbackNotification(
        targetDate: LocalDate,
        hasConfirmedRecordForDate: Boolean,
        preferences: UserPreferences,
    ): NotificationDecision {
        if (!preferences.notificationsEnabled || !preferences.failureNotificationsEnabled) {
            return NotificationDecision.SKIP_DISABLED
        }
        if (hasConfirmedRecordForDate) {
            return NotificationDecision.SKIP_NOT_APPLICABLE
        }
        val targetIso = targetDate.toString()
        if (preferences.lastNotifiedDateIso == targetIso) {
            return NotificationDecision.SKIP_DUPLICATE
        }
        if (preferences.lastFallbackNotifiedDateIso == targetIso) {
            return NotificationDecision.SKIP_DUPLICATE
        }
        return NotificationDecision.SEND_FALLBACK_UNCONFIRMED
    }
}
