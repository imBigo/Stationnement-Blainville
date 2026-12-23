package com.example.data.bark

import com.example.domain.NotificationFilterMode
import com.example.security.AndroidKeystoreDeviceKeyCipher
import com.example.security.DeviceKeyCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.UUID

class BarkRecipientRepository(
    private val settingsDao: BarkLocalSettingsDao,
    private val recipientDao: BarkRecipientDao,
    private val deliveryDao: BarkDeliveryDao,
    private val cipher: DeviceKeyCipher,
) {
    val settingsFlow: Flow<BarkLocalSettings> = settingsDao.observeSettings().map { entity ->
        if (entity == null) {
            BarkLocalSettings(
                remoteNotificationsEnabled = false,
                remoteFailureWarningsEnabled = false,
            )
        } else {
            BarkLocalSettings(
                remoteNotificationsEnabled = entity.remoteNotificationsEnabled,
                remoteFailureWarningsEnabled = entity.remoteFailureWarningsEnabled,
            )
        }
    }

    val recipientsFlow: Flow<List<BarkRecipient>> = recipientDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    suspend fun getSettings(): BarkLocalSettings {
        val entity = settingsDao.getSettings()
        return if (entity == null) {
            BarkLocalSettings(
                remoteNotificationsEnabled = false,
                remoteFailureWarningsEnabled = false,
            )
        } else {
            BarkLocalSettings(
                remoteNotificationsEnabled = entity.remoteNotificationsEnabled,
                remoteFailureWarningsEnabled = entity.remoteFailureWarningsEnabled,
            )
        }
    }

    suspend fun setRemoteNotificationsEnabled(enabled: Boolean) {
        val current = getSettings()
        settingsDao.upsert(
            BarkLocalSettingsEntity(
                id = BarkLocalSettingsEntity.SINGLETON_ID,
                remoteNotificationsEnabled = enabled,
                remoteFailureWarningsEnabled = current.remoteFailureWarningsEnabled,
            ),
        )
    }

    suspend fun setRemoteFailureWarningsEnabled(enabled: Boolean) {
        val current = getSettings()
        settingsDao.upsert(
            BarkLocalSettingsEntity(
                id = BarkLocalSettingsEntity.SINGLETON_ID,
                remoteNotificationsEnabled = current.remoteNotificationsEnabled,
                remoteFailureWarningsEnabled = enabled,
            ),
        )
    }

    suspend fun getAllRecipients(): List<BarkRecipient> = recipientDao.getAll().map { it.toDomain() }

    suspend fun getRecipientById(id: Long): BarkRecipient? = recipientDao.getById(id)?.toDomain()

    suspend fun getDecryptedDeviceKey(id: Long): String? {
        val entity = recipientDao.getById(id) ?: return null
        return cipher.decrypt(entity.encryptedDeviceKey)
    }

    private suspend fun ensureNoDuplicateDeviceKey(cleanKey: String, excludeRecipientId: Long? = null) {
        val existing = recipientDao.getAll()
        val duplicate = existing.firstOrNull { entity ->
            if (excludeRecipientId != null && entity.id == excludeRecipientId) {
                false
            } else {
                val decrypted = runCatching { cipher.decrypt(entity.encryptedDeviceKey) }.getOrNull()
                decrypted != null && decrypted == cleanKey
            }
        }
        require(duplicate == null) {
            "Cette clé Bark est déjà configurée pour « ${duplicate?.name} »."
        }
    }

    suspend fun addRecipient(
        name: String,
        rawDeviceKey: String,
        filterMode: NotificationFilterMode,
    ): Long {
        val cleanName = name.trim()
        val cleanKey = extractDeviceKeyFromInput(rawDeviceKey)
        require(cleanName.isNotEmpty()) { "Le nom du destinataire est requis." }
        require(cleanKey != null) { "Clé ou URL Bark (https://api.day.app/...) invalide." }
        ensureNoDuplicateDeviceKey(cleanKey)

        val encrypted = cipher.encrypt(cleanKey)
        val preview = AndroidKeystoreDeviceKeyCipher.maskKeyPreview(cleanKey)
        val now = System.currentTimeMillis()

        return recipientDao.insert(
            BarkRecipientEntity(
                localUuid = UUID.randomUUID().toString(),
                name = cleanName,
                encryptedDeviceKey = encrypted,
                maskedKeyPreview = preview,
                enabled = true,
                filterMode = filterMode.name,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
        )
    }

    suspend fun updateRecipient(
        id: Long,
        name: String,
        rawDeviceKey: String,
        filterMode: NotificationFilterMode,
    ) {
        val cleanName = name.trim()
        val cleanKey = extractDeviceKeyFromInput(rawDeviceKey)
        require(cleanName.isNotEmpty()) { "Le nom du destinataire est requis." }
        require(cleanKey != null) { "Clé ou URL Bark (https://api.day.app/...) invalide." }
        ensureNoDuplicateDeviceKey(cleanKey, excludeRecipientId = id)

        val encrypted = cipher.encrypt(cleanKey)
        val preview = AndroidKeystoreDeviceKeyCipher.maskKeyPreview(cleanKey)

        recipientDao.updateRecipientDetails(
            id = id,
            name = cleanName,
            encryptedKey = encrypted,
            maskedPreview = preview,
            filterMode = filterMode.name,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    suspend fun setRecipientEnabled(id: Long, enabled: Boolean) {
        recipientDao.setEnabled(id, enabled)
    }

    suspend fun setRecipientFilterMode(id: Long, mode: NotificationFilterMode) {
        recipientDao.setFilterMode(id, mode.name)
    }

    suspend fun deleteRecipient(id: Long) {
        recipientDao.deleteById(id)
    }

    suspend fun tryAcquireDeliverySlot(
        recipientLocalId: String,
        targetDate: LocalDate,
        parkingStatusKey: String,
        nowMillis: Long,
        recipientUpdatedAtMillis: Long,
    ): DeliverySlotClaim = deliveryDao.tryAcquireDeliverySlot(
        recipientLocalId = recipientLocalId,
        targetDateIso = targetDate.toString(),
        parkingStatus = parkingStatusKey,
        nowMillis = nowMillis,
        recipientUpdatedAtMillis = recipientUpdatedAtMillis,
    )

    suspend fun finalizeDeliveryRecord(
        recipientId: Long,
        recipientLocalId: String,
        targetDate: LocalDate,
        parkingStatusKey: String,
        result: BarkSubmissionResult,
        timestampMillis: Long,
        errorMessage: String? = null,
    ) {
        deliveryDao.updateResult(
            recipientLocalId = recipientLocalId,
            targetDateIso = targetDate.toString(),
            parkingStatus = parkingStatusKey,
            result = result.name,
            timestampMillis = timestampMillis,
            errorMessage = errorMessage,
        )
        when (result) {
            BarkSubmissionResult.ACCEPTED_BY_API -> {
                recipientDao.recordSubmissionAccepted(recipientId, timestampMillis)
            }
            BarkSubmissionResult.UNCERTAIN_TIMEOUT,
            BarkSubmissionResult.TEMPORARY_FAILURE,
            BarkSubmissionResult.PERMANENT_FAILURE,
            -> {
                if (!errorMessage.isNullOrBlank()) {
                    recipientDao.recordDeliveryError(recipientId, errorMessage, timestampMillis)
                }
            }
            BarkSubmissionResult.IN_FLIGHT -> Unit
        }
    }

    suspend fun recordTestSubmissionAccepted(id: Long, acceptedAtEpochMillis: Long) {
        recipientDao.recordSubmissionAccepted(id, acceptedAtEpochMillis)
    }

    suspend fun recordDeliveryError(id: Long, errorMessage: String, errorAtEpochMillis: Long) {
        recipientDao.recordDeliveryError(id, errorMessage, errorAtEpochMillis)
    }

    suspend fun getDeliveryRecordsForRecipientAndDate(
        recipientLocalId: String,
        targetDate: LocalDate,
    ): List<BarkDeliveryRecordEntity> =
        deliveryDao.getRecordsForRecipientAndDate(recipientLocalId, targetDate.toString())

    suspend fun getAllDeliveryRecords(): List<BarkDeliveryRecordEntity> = deliveryDao.getAllRecords()

    private fun BarkRecipientEntity.toDomain(): BarkRecipient = BarkRecipient(
        id = id,
        localUuid = localUuid,
        name = name,
        maskedKeyPreview = maskedKeyPreview,
        enabled = enabled,
        filterMode = NotificationFilterMode.fromNameOrDefault(filterMode),
        lastAcceptedAtEpochMillis = lastAcceptedAtEpochMillis,
        lastErrorMessage = lastErrorMessage,
        lastErrorAtEpochMillis = lastErrorAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
    )

    companion object {
        const val BARK_APP_STORE_URL =
            "https://apps.apple.com/ca/app/bark-custom-notifications/id1403753865"

        private val VALID_KEY_REGEX = Regex("^[A-Za-z0-9_\\-]{8,128}$")
        private val BARK_HTTPS_URL_REGEX = Regex(
            "^https://api\\.day\\.app/([A-Za-z0-9_\\-]{8,128})(?:/.*|\\?.*)?$",
            RegexOption.IGNORE_CASE,
        )

        /**
         * Extracts and validates a Bark device key locally from either:
         * - A raw Bark device key (8..128 alphanumeric / _ / - characters), or
         * - A complete HTTPS Bark URL on api.day.app (e.g. https://api.day.app/<key>/...).
         * Never fetches or executes the pasted URL. Rejects http:// and non-api.day.app hosts.
         */
        fun extractDeviceKeyFromInput(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith("https://", ignoreCase = true)) {
                val match = BARK_HTTPS_URL_REGEX.matchEntire(trimmed) ?: return null
                val extracted = match.groupValues[1]
                if (extracted.equals("push", ignoreCase = true)) return null
                return extracted.takeIf { VALID_KEY_REGEX.matches(it) }
            }

            if (trimmed.contains("://") || trimmed.contains("/") || trimmed.contains(" ")) {
                return null
            }

            return trimmed.takeIf { VALID_KEY_REGEX.matches(it) }
        }

        fun isValidBarkDeviceKey(rawKey: String): Boolean =
            extractDeviceKeyFromInput(rawKey) != null
    }
}
