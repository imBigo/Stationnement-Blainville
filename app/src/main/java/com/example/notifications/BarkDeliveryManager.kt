package com.example.notifications

import com.example.data.bark.BarkApiResult
import com.example.data.bark.BarkBatchDeliveryReport
import com.example.data.bark.BarkDeliveryDao
import com.example.data.bark.BarkPushClient
import com.example.data.bark.BarkPushRequest
import com.example.data.bark.BarkRecipient
import com.example.data.bark.BarkRecipientDeliveryOutcome
import com.example.data.bark.BarkRecipientRepository
import com.example.data.bark.BarkSubmissionResult
import com.example.data.bark.DeliverySlotClaim
import com.example.data.bark.RecipientDeliveryStatus
import com.example.domain.BlainvilleTimeRules
import com.example.domain.NotificationFilterMode
import com.example.domain.ParkingStatus
import java.time.LocalDate
import java.time.ZonedDateTime

class BarkDeliveryManager(
    private val recipientRepository: BarkRecipientRepository,
    private val barkPushClient: BarkPushClient,
    private val logSink: suspend (level: String, source: String, message: String) -> Unit = { _, _, _ -> },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {

    /**
     * Independently delivers a confirmed parking status notification to all enabled Bark recipients
     * matching their individual filter preferences, using atomic Room slot claims to prevent
     * concurrent and cross-restart duplicate submissions, supporting status updates, and
     * rejecting expired nights.
     */
    suspend fun deliverStatusToEnabledRecipients(
        targetDate: LocalDate,
        status: ParkingStatus,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): BarkBatchDeliveryReport {
        val settings = recipientRepository.getSettings()
        if (!settings.remoteNotificationsEnabled || !status.isConfirmedOfficial) {
            return BarkBatchDeliveryReport(emptyList())
        }

        val recipients = recipientRepository.getAllRecipients()
        if (recipients.isEmpty()) {
            return BarkBatchDeliveryReport(emptyList())
        }

        if (BlainvilleTimeRules.isRestrictionDateExpired(targetDate, now)) {
            logSink("INFO", "BARK", "Envoi Bark annulé : la nuit du $targetDate est expirée (après 7 h 00).")
            return BarkBatchDeliveryReport(
                recipients.map { r ->
                    BarkRecipientDeliveryOutcome(
                        recipientId = r.id,
                        recipientName = r.name,
                        outcome = RecipientDeliveryStatus.SKIPPED_EXPIRED,
                        messageFr = "Nuit expirée — aucun envoi effectué.",
                    )
                },
            )
        }

        val outcomes = mutableListOf<BarkRecipientDeliveryOutcome>()
        for (recipient in recipients) {
            outcomes.add(deliverStatusToRecipient(recipient, targetDate, status))
        }
        return BarkBatchDeliveryReport(outcomes)
    }

    private suspend fun deliverStatusToRecipient(
        recipient: BarkRecipient,
        targetDate: LocalDate,
        status: ParkingStatus,
    ): BarkRecipientDeliveryOutcome {
        if (!recipient.enabled) {
            return BarkRecipientDeliveryOutcome(
                recipientId = recipient.id,
                recipientName = recipient.name,
                outcome = RecipientDeliveryStatus.SKIPPED_DISABLED,
                messageFr = "Destinataire désactivé.",
            )
        }

        if (!matchesFilter(status, recipient.filterMode)) {
            return BarkRecipientDeliveryOutcome(
                recipientId = recipient.id,
                recipientName = recipient.name,
                outcome = RecipientDeliveryStatus.SKIPPED_FILTERED_OUT,
                messageFr = "Filtré selon la préférence du destinataire.",
            )
        }

        val claim = recipientRepository.tryAcquireDeliverySlot(
            recipientLocalId = recipient.localUuid,
            targetDate = targetDate,
            parkingStatusKey = status.name,
            nowMillis = clockMillis(),
            recipientUpdatedAtMillis = recipient.updatedAtEpochMillis,
        )

        val isStatusUpdate = when (claim) {
            is DeliverySlotClaim.Acquired -> claim.isStatusUpdate
            DeliverySlotClaim.SkipAlreadyAccepted -> {
                return BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.SKIPPED_DUPLICATE,
                    messageFr = "Déjà soumis pour cette date et ce statut.",
                )
            }
            DeliverySlotClaim.SkipUncertainTimeout -> {
                return BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.UNCERTAIN_TIMEOUT,
                    messageFr = "Résultat précédent incertain (délai expiré) — aucun renvoi automatique.",
                )
            }
            DeliverySlotClaim.SkipAlreadyInFlight -> {
                return BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.SKIPPED_IN_FLIGHT,
                    messageFr = "Envoi déjà en cours pour ce destinataire.",
                )
            }
            DeliverySlotClaim.SkipPermanentFailure -> {
                return BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                    messageFr = "Échec permanent précédent (modifiez la clé pour réessayer).",
                )
            }
        }

        val deviceKey = recipientRepository.getDecryptedDeviceKey(recipient.id)
        if (deviceKey.isNullOrBlank()) {
            val err = "Impossible de déchiffrer la clé enregistrée. Veuillez la saisir de nouveau."
            recipientRepository.finalizeDeliveryRecord(
                recipientId = recipient.id,
                recipientLocalId = recipient.localUuid,
                targetDate = targetDate,
                parkingStatusKey = status.name,
                result = BarkSubmissionResult.PERMANENT_FAILURE,
                timestampMillis = clockMillis(),
                errorMessage = err,
            )
            logSink("ERROR", "BARK", "Échec déchiffrement pour « ${recipient.name} ».")
            return BarkRecipientDeliveryOutcome(
                recipientId = recipient.id,
                recipientName = recipient.name,
                outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                messageFr = err,
            )
        }

        val content = ParkingNotificationManager.buildContent(
            targetDate = targetDate,
            status = status,
            isUpdate = isStatusUpdate,
            isTest = false,
        )

        val request = BarkPushRequest(
            deviceKey = deviceKey,
            title = content.title,
            body = content.bigTextBody,
            group = BarkPushRequest.DEFAULT_GROUP,
            sound = BarkPushRequest.DEFAULT_SOUND,
            url = content.actionUrl,
        )

        return handleApiResultAndPersist(
            recipient = recipient,
            targetDate = targetDate,
            parkingStatusKey = status.name,
            logLabel = "$targetDate · ${status.officialCodeLabel}" + if (isStatusUpdate) " · MISE À JOUR" else "",
            result = barkPushClient.sendPush(request),
        )
    }

    /**
     * Optional remote failure warning (~19:00) when the official status could not be confirmed.
     */
    suspend fun deliverFailureWarningToEnabledRecipients(
        targetDate: LocalDate,
        now: ZonedDateTime = BlainvilleTimeRules.nowBlainville(),
    ): BarkBatchDeliveryReport {
        val settings = recipientRepository.getSettings()
        if (!settings.remoteNotificationsEnabled || !settings.remoteFailureWarningsEnabled) {
            return BarkBatchDeliveryReport(emptyList())
        }

        val recipients = recipientRepository.getAllRecipients()
        if (recipients.isEmpty() || BlainvilleTimeRules.isRestrictionDateExpired(targetDate, now)) {
            return BarkBatchDeliveryReport(emptyList())
        }

        val outcomes = mutableListOf<BarkRecipientDeliveryOutcome>()
        for (recipient in recipients) {
            if (!recipient.enabled) {
                outcomes.add(
                    BarkRecipientDeliveryOutcome(
                        recipientId = recipient.id,
                        recipientName = recipient.name,
                        outcome = RecipientDeliveryStatus.SKIPPED_DISABLED,
                        messageFr = "Destinataire désactivé.",
                    ),
                )
                continue
            }

            val claim = recipientRepository.tryAcquireDeliverySlot(
                recipientLocalId = recipient.localUuid,
                targetDate = targetDate,
                parkingStatusKey = BarkDeliveryDao.STATUS_FALLBACK_UNCONFIRMED,
                nowMillis = clockMillis(),
                recipientUpdatedAtMillis = recipient.updatedAtEpochMillis,
            )

            when (claim) {
                is DeliverySlotClaim.Acquired -> Unit
                DeliverySlotClaim.SkipAlreadyAccepted -> {
                    outcomes.add(
                        BarkRecipientDeliveryOutcome(
                            recipientId = recipient.id,
                            recipientName = recipient.name,
                            outcome = RecipientDeliveryStatus.SKIPPED_DUPLICATE,
                            messageFr = "Avertissement ou statut déjà soumis pour cette nuit.",
                        ),
                    )
                    continue
                }
                DeliverySlotClaim.SkipUncertainTimeout -> {
                    outcomes.add(
                        BarkRecipientDeliveryOutcome(
                            recipientId = recipient.id,
                            recipientName = recipient.name,
                            outcome = RecipientDeliveryStatus.UNCERTAIN_TIMEOUT,
                            messageFr = "Résultat précédent incertain — aucun renvoi automatique.",
                        ),
                    )
                    continue
                }
                DeliverySlotClaim.SkipAlreadyInFlight -> {
                    outcomes.add(
                        BarkRecipientDeliveryOutcome(
                            recipientId = recipient.id,
                            recipientName = recipient.name,
                            outcome = RecipientDeliveryStatus.SKIPPED_IN_FLIGHT,
                            messageFr = "Envoi déjà en cours.",
                        ),
                    )
                    continue
                }
                DeliverySlotClaim.SkipPermanentFailure -> {
                    outcomes.add(
                        BarkRecipientDeliveryOutcome(
                            recipientId = recipient.id,
                            recipientName = recipient.name,
                            outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                            messageFr = "Échec permanent précédent.",
                        ),
                    )
                    continue
                }
            }

            val deviceKey = recipientRepository.getDecryptedDeviceKey(recipient.id)
            if (deviceKey.isNullOrBlank()) {
                val err = "Clé d'appareil illisible. Veuillez modifier ce destinataire."
                recipientRepository.finalizeDeliveryRecord(
                    recipientId = recipient.id,
                    recipientLocalId = recipient.localUuid,
                    targetDate = targetDate,
                    parkingStatusKey = BarkDeliveryDao.STATUS_FALLBACK_UNCONFIRMED,
                    result = BarkSubmissionResult.PERMANENT_FAILURE,
                    timestampMillis = clockMillis(),
                    errorMessage = err,
                )
                outcomes.add(
                    BarkRecipientDeliveryOutcome(
                        recipientId = recipient.id,
                        recipientName = recipient.name,
                        outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                        messageFr = err,
                    ),
                )
                continue
            }

            val content = ParkingNotificationManager.buildContent(
                targetDate = targetDate,
                status = ParkingStatus.UNAVAILABLE,
                isUpdate = false,
                isTest = false,
            )

            val request = BarkPushRequest(
                deviceKey = deviceKey,
                title = content.title,
                body = content.bigTextBody,
                group = BarkPushRequest.DEFAULT_GROUP,
                sound = BarkPushRequest.DEFAULT_SOUND,
                url = content.actionUrl,
            )

            outcomes.add(
                handleApiResultAndPersist(
                    recipient = recipient,
                    targetDate = targetDate,
                    parkingStatusKey = BarkDeliveryDao.STATUS_FALLBACK_UNCONFIRMED,
                    logLabel = "$targetDate · AVERTISSEMENT ÉCHEC",
                    result = barkPushClient.sendPush(request),
                ),
            )
        }

        return BarkBatchDeliveryReport(outcomes)
    }

    private suspend fun handleApiResultAndPersist(
        recipient: BarkRecipient,
        targetDate: LocalDate,
        parkingStatusKey: String,
        logLabel: String,
        result: BarkApiResult,
    ): BarkRecipientDeliveryOutcome {
        return when (result) {
            is BarkApiResult.Accepted -> {
                recipientRepository.finalizeDeliveryRecord(
                    recipientId = recipient.id,
                    recipientLocalId = recipient.localUuid,
                    targetDate = targetDate,
                    parkingStatusKey = parkingStatusKey,
                    result = BarkSubmissionResult.ACCEPTED_BY_API,
                    timestampMillis = result.acceptedAtEpochMillis,
                    errorMessage = null,
                )
                logSink(
                    "INFO",
                    "BARK",
                    "Requête acceptée par l'API Bark pour « ${recipient.name} » ($logLabel).",
                )
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.ACCEPTED_BY_API,
                    messageFr = "Acceptée par l'API Bark (réception finale gérée par Apple/iPhone).",
                )
            }

            is BarkApiResult.UncertainTimeout -> {
                recipientRepository.finalizeDeliveryRecord(
                    recipientId = recipient.id,
                    recipientLocalId = recipient.localUuid,
                    targetDate = targetDate,
                    parkingStatusKey = parkingStatusKey,
                    result = BarkSubmissionResult.UNCERTAIN_TIMEOUT,
                    timestampMillis = clockMillis(),
                    errorMessage = result.userMessageFr,
                )
                logSink(
                    "WARN",
                    "BARK",
                    "Délai expiré (résultat incertain) pour « ${recipient.name} » ($logLabel) : ${result.technicalDetail}",
                )
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.UNCERTAIN_TIMEOUT,
                    messageFr = result.userMessageFr,
                )
            }

            is BarkApiResult.TemporaryFailure -> {
                recipientRepository.finalizeDeliveryRecord(
                    recipientId = recipient.id,
                    recipientLocalId = recipient.localUuid,
                    targetDate = targetDate,
                    parkingStatusKey = parkingStatusKey,
                    result = BarkSubmissionResult.TEMPORARY_FAILURE,
                    timestampMillis = clockMillis(),
                    errorMessage = result.userMessageFr,
                )
                logSink(
                    "WARN",
                    "BARK",
                    "Échec temporaire Bark pour « ${recipient.name} » ($logLabel) : ${result.technicalDetail}",
                )
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.FAILED_TEMPORARY,
                    messageFr = result.userMessageFr,
                )
            }

            is BarkApiResult.PermanentFailure -> {
                recipientRepository.finalizeDeliveryRecord(
                    recipientId = recipient.id,
                    recipientLocalId = recipient.localUuid,
                    targetDate = targetDate,
                    parkingStatusKey = parkingStatusKey,
                    result = BarkSubmissionResult.PERMANENT_FAILURE,
                    timestampMillis = clockMillis(),
                    errorMessage = result.userMessageFr,
                )
                logSink(
                    "ERROR",
                    "BARK",
                    "Échec permanent Bark pour « ${recipient.name} » ($logLabel) : ${result.technicalDetail}",
                )
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                    messageFr = result.userMessageFr,
                )
            }
        }
    }

    /**
     * Explicit user-triggered test notification to a single recipient.
     * Requires remote notifications to be enabled or recipient explicitly tested by the user;
     * never writes to duplicate-prevention records so the user can re-test at will.
     */
    suspend fun sendTestNotification(
        recipientId: Long,
        targetDate: LocalDate = BlainvilleTimeRules.resolveNightContext(
            BlainvilleTimeRules.nowBlainville(),
        ).targetRestrictionDate,
    ): BarkRecipientDeliveryOutcome {
        val recipient = recipientRepository.getRecipientById(recipientId)
            ?: return BarkRecipientDeliveryOutcome(
                recipientId = recipientId,
                recipientName = "Inconnu",
                outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                messageFr = "Destinataire introuvable.",
            )

        val deviceKey = recipientRepository.getDecryptedDeviceKey(recipient.id)
        if (deviceKey.isNullOrBlank()) {
            val err = "Clé d'appareil impossible à déchiffrer. Veuillez modifier ce destinataire."
            recipientRepository.recordDeliveryError(recipient.id, err, clockMillis())
            return BarkRecipientDeliveryOutcome(
                recipientId = recipient.id,
                recipientName = recipient.name,
                outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                messageFr = err,
            )
        }

        val content = ParkingNotificationManager.buildContent(
            targetDate = targetDate,
            status = ParkingStatus.AUTHORIZED_ODD,
            isUpdate = false,
            isTest = true,
        )

        val request = BarkPushRequest(
            deviceKey = deviceKey,
            title = content.title,
            body = "${content.bigTextBody}\n(Ceci est un test envoyé depuis Stationnement Blainville.)",
            group = BarkPushRequest.DEFAULT_GROUP,
            sound = BarkPushRequest.DEFAULT_SOUND,
            url = content.actionUrl,
        )

        return when (val result = barkPushClient.sendPush(request)) {
            is BarkApiResult.Accepted -> {
                recipientRepository.recordTestSubmissionAccepted(
                    id = recipient.id,
                    acceptedAtEpochMillis = result.acceptedAtEpochMillis,
                )
                logSink("INFO", "BARK", "Test accepté par l'API Bark pour « ${recipient.name} ».")
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.ACCEPTED_BY_API,
                    messageFr = "Test accepté par l'API Bark pour « ${recipient.name} ». Vérifiez la réception sur l'iPhone.",
                )
            }

            is BarkApiResult.UncertainTimeout -> {
                recipientRepository.recordDeliveryError(recipient.id, result.userMessageFr, clockMillis())
                logSink("WARN", "BARK", "Test Bark délai expiré (incertain) pour « ${recipient.name} » : ${result.technicalDetail}")
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.UNCERTAIN_TIMEOUT,
                    messageFr = result.userMessageFr,
                )
            }

            is BarkApiResult.TemporaryFailure -> {
                recipientRepository.recordDeliveryError(recipient.id, result.userMessageFr, clockMillis())
                logSink("WARN", "BARK", "Échec temporaire test Bark pour « ${recipient.name} » : ${result.technicalDetail}")
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.FAILED_TEMPORARY,
                    messageFr = result.userMessageFr,
                )
            }

            is BarkApiResult.PermanentFailure -> {
                recipientRepository.recordDeliveryError(recipient.id, result.userMessageFr, clockMillis())
                logSink("ERROR", "BARK", "Échec permanent test Bark pour « ${recipient.name} » : ${result.technicalDetail}")
                BarkRecipientDeliveryOutcome(
                    recipientId = recipient.id,
                    recipientName = recipient.name,
                    outcome = RecipientDeliveryStatus.FAILED_PERMANENT,
                    messageFr = result.userMessageFr,
                )
            }
        }
    }

    companion object {
        fun matchesFilter(status: ParkingStatus, mode: NotificationFilterMode): Boolean = when (mode) {
            NotificationFilterMode.ALL_NIGHTS -> true
            NotificationFilterMode.PROHIBITED_AND_PARTIAL ->
                status.isProhibited || status.isPartiallyAuthorized
            NotificationFilterMode.PROHIBITED_ONLY ->
                status.isProhibited
        }
    }
}
