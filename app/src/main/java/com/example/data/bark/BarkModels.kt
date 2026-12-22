package com.example.data.bark

import com.example.domain.NotificationFilterMode

/**
 * Strictly device-local Bark activation preferences, stored inside the backup-excluded
 * BarkDatabase so they default to OFF on every new installation and never transfer across devices.
 */
data class BarkLocalSettings(
    val remoteNotificationsEnabled: Boolean = false,
    val remoteFailureWarningsEnabled: Boolean = false,
)

data class BarkRecipient(
    val id: Long,
    val localUuid: String,
    val name: String,
    val maskedKeyPreview: String,
    val enabled: Boolean,
    val filterMode: NotificationFilterMode,
    val lastAcceptedAtEpochMillis: Long?,
    val lastErrorMessage: String?,
    val lastErrorAtEpochMillis: Long?,
    val updatedAtEpochMillis: Long = 0L,
) {
    override fun toString(): String =
        "BarkRecipient(id=$id, localUuid='$localUuid', name='$name', enabled=$enabled, filterMode=$filterMode)"
}

data class BarkPushRequest(
    val deviceKey: String,
    val title: String,
    val body: String,
    val group: String = DEFAULT_GROUP,
    val sound: String = DEFAULT_SOUND,
    val url: String,
) {
    /**
     * Always redacts deviceKey so credentials can never leak into logs or crash reports.
     */
    override fun toString(): String =
        "BarkPushRequest(deviceKey=[REDACTED], title='$title', group='$group', url='$url')"

    companion object {
        const val DEFAULT_GROUP = "Stationnement Blainville"
        const val DEFAULT_SOUND = "minuet"
    }
}

sealed interface BarkApiResult {
    /**
     * Bark HTTPS API accepted the push request (HTTP 200 & code == 200).
     * Note: Confirms API acceptance by Bark, not final APNs reception on the iPhone.
     */
    data class Accepted(
        val httpCode: Int,
        val serverMessage: String,
        val acceptedAtEpochMillis: Long,
    ) : BarkApiResult

    /**
     * Request timed out or connection dropped after the request may have already reached Bark.
     * Recorded as UNCERTAIN_TIMEOUT in Room so we NEVER blindly resend and cause duplicates.
     */
    data class UncertainTimeout(
        val userMessageFr: String,
        val technicalDetail: String,
    ) : BarkApiResult

    /**
     * Definite transient error before acceptance (DNS/connect failure, HTTP 429/500/502/503)
     * eligible for WorkManager exponential backoff retry.
     */
    data class TemporaryFailure(
        val userMessageFr: String,
        val technicalDetail: String,
    ) : BarkApiResult

    /**
     * Non-retryable error (invalid key, HTTP 4xx, malformed payload).
     */
    data class PermanentFailure(
        val userMessageFr: String,
        val technicalDetail: String,
    ) : BarkApiResult
}

enum class BarkSubmissionResult {
    IN_FLIGHT,
    ACCEPTED_BY_API,
    UNCERTAIN_TIMEOUT,
    TEMPORARY_FAILURE,
    PERMANENT_FAILURE,
}

enum class RecipientDeliveryStatus {
    ACCEPTED_BY_API,
    UNCERTAIN_TIMEOUT,
    SKIPPED_DISABLED,
    SKIPPED_FILTERED_OUT,
    SKIPPED_DUPLICATE,
    SKIPPED_IN_FLIGHT,
    SKIPPED_EXPIRED,
    FAILED_TEMPORARY,
    FAILED_PERMANENT,
}

data class BarkRecipientDeliveryOutcome(
    val recipientId: Long,
    val recipientName: String,
    val outcome: RecipientDeliveryStatus,
    val messageFr: String,
)

data class BarkBatchDeliveryReport(
    val outcomes: List<BarkRecipientDeliveryOutcome>,
) {
    /**
     * Only definite temporary failures are eligible for automatic retry.
     * UNCERTAIN_TIMEOUT is explicitly excluded so we never blindly resend.
     */
    val hasRetryableFailures: Boolean
        get() = outcomes.any { it.outcome == RecipientDeliveryStatus.FAILED_TEMPORARY }

    val acceptedCount: Int
        get() = outcomes.count { it.outcome == RecipientDeliveryStatus.ACCEPTED_BY_API }
}
