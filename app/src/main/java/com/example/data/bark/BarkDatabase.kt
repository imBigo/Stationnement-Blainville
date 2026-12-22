package com.example.data.bark

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Strictly device-local Bark activation settings stored inside the backup-excluded database.
 * Defaults to disabled (false) on every new installation.
 */
@Entity(tableName = "bark_local_settings")
data class BarkLocalSettingsEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val remoteNotificationsEnabled: Boolean = false,
    val remoteFailureWarningsEnabled: Boolean = false,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(
    tableName = "bark_recipients",
    indices = [
        Index(value = ["localUuid"], unique = true),
    ],
)
data class BarkRecipientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val localUuid: String = UUID.randomUUID().toString(),
    val name: String,
    val encryptedDeviceKey: String,
    val maskedKeyPreview: String,
    val enabled: Boolean = true,
    val filterMode: String,
    val lastAcceptedAtEpochMillis: Long? = null,
    val lastErrorMessage: String? = null,
    val lastErrorAtEpochMillis: Long? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis(),
) {
    override fun toString(): String =
        "BarkRecipientEntity(id=$id, localUuid='$localUuid', name='$name', enabled=$enabled, encryptedDeviceKey=[REDACTED])"
}

/**
 * Persistent Room log of remote Bark notification delivery slots per recipient, target date, and status.
 * The composite UNIQUE index enforces at most one slot per (recipientLocalId, targetRestrictionDateIso, parkingStatus),
 * preventing concurrent and cross-restart/reboot duplicate submissions atomically.
 */
@Entity(
    tableName = "bark_delivery_records",
    foreignKeys = [
        ForeignKey(
            entity = BarkRecipientEntity::class,
            parentColumns = ["localUuid"],
            childColumns = ["recipientLocalId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["recipientLocalId", "targetRestrictionDateIso", "parkingStatus"],
            unique = true,
        ),
        Index(value = ["recipientLocalId", "targetRestrictionDateIso"]),
    ],
)
data class BarkDeliveryRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipientLocalId: String,
    val targetRestrictionDateIso: String,
    val parkingStatus: String,
    val submissionTimestampMillis: Long,
    val submissionResult: String,
    val errorMessage: String? = null,
)

sealed interface DeliverySlotClaim {
    data class Acquired(val isStatusUpdate: Boolean) : DeliverySlotClaim
    data object SkipAlreadyAccepted : DeliverySlotClaim
    data object SkipUncertainTimeout : DeliverySlotClaim
    data object SkipAlreadyInFlight : DeliverySlotClaim
    data object SkipPermanentFailure : DeliverySlotClaim
}

@Dao
interface BarkLocalSettingsDao {
    @Query("SELECT * FROM bark_local_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<BarkLocalSettingsEntity?>

    @Query("SELECT * FROM bark_local_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): BarkLocalSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BarkLocalSettingsEntity)
}

@Dao
interface BarkRecipientDao {

    @Query("SELECT * FROM bark_recipients ORDER BY createdAtEpochMillis ASC, id ASC")
    fun observeAll(): Flow<List<BarkRecipientEntity>>

    @Query("SELECT * FROM bark_recipients ORDER BY createdAtEpochMillis ASC, id ASC")
    suspend fun getAll(): List<BarkRecipientEntity>

    @Query("SELECT * FROM bark_recipients WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BarkRecipientEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BarkRecipientEntity): Long

    @Query(
        "UPDATE bark_recipients SET name = :name, encryptedDeviceKey = :encryptedKey, " +
            "maskedKeyPreview = :maskedPreview, filterMode = :filterMode, updatedAtEpochMillis = :updatedAtMillis " +
            "WHERE id = :id",
    )
    suspend fun updateRecipientDetails(
        id: Long,
        name: String,
        encryptedKey: String,
        maskedPreview: String,
        filterMode: String,
        updatedAtMillis: Long,
    )

    @Query("UPDATE bark_recipients SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE bark_recipients SET filterMode = :filterMode WHERE id = :id")
    suspend fun setFilterMode(id: Long, filterMode: String)

    @Query(
        "UPDATE bark_recipients SET lastAcceptedAtEpochMillis = :acceptedAtMillis, " +
            "lastErrorMessage = NULL, lastErrorAtEpochMillis = NULL WHERE id = :id",
    )
    suspend fun recordSubmissionAccepted(
        id: Long,
        acceptedAtMillis: Long,
    )

    @Query(
        "UPDATE bark_recipients SET lastErrorMessage = :errorMessage, lastErrorAtEpochMillis = :errorAtMillis " +
            "WHERE id = :id",
    )
    suspend fun recordDeliveryError(
        id: Long,
        errorMessage: String,
        errorAtMillis: Long,
    )

    @Query("DELETE FROM bark_recipients WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BarkDeliveryDao {

    @Query(
        "SELECT * FROM bark_delivery_records " +
            "WHERE recipientLocalId = :recipientLocalId " +
            "AND targetRestrictionDateIso = :targetDateIso " +
            "AND parkingStatus = :parkingStatus LIMIT 1",
    )
    suspend fun getRecord(
        recipientLocalId: String,
        targetDateIso: String,
        parkingStatus: String,
    ): BarkDeliveryRecordEntity?

    @Query(
        "SELECT * FROM bark_delivery_records " +
            "WHERE recipientLocalId = :recipientLocalId " +
            "AND targetRestrictionDateIso = :targetDateIso",
    )
    suspend fun getRecordsForRecipientAndDate(
        recipientLocalId: String,
        targetDateIso: String,
    ): List<BarkDeliveryRecordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(record: BarkDeliveryRecordEntity): Long

    @Query(
        "UPDATE bark_delivery_records SET submissionResult = :newResult, " +
            "submissionTimestampMillis = :timestampMillis, errorMessage = :errorMessage " +
            "WHERE recipientLocalId = :recipientLocalId " +
            "AND targetRestrictionDateIso = :targetDateIso " +
            "AND parkingStatus = :parkingStatus " +
            "AND submissionResult = :expectedCurrentResult",
    )
    suspend fun compareAndSwapResult(
        recipientLocalId: String,
        targetDateIso: String,
        parkingStatus: String,
        expectedCurrentResult: String,
        newResult: String,
        timestampMillis: Long,
        errorMessage: String?,
    ): Int

    @Query(
        "UPDATE bark_delivery_records SET submissionResult = :result, " +
            "submissionTimestampMillis = :timestampMillis, errorMessage = :errorMessage " +
            "WHERE recipientLocalId = :recipientLocalId " +
            "AND targetRestrictionDateIso = :targetDateIso " +
            "AND parkingStatus = :parkingStatus",
    )
    suspend fun updateResult(
        recipientLocalId: String,
        targetDateIso: String,
        parkingStatus: String,
        result: String,
        timestampMillis: Long,
        errorMessage: String?,
    )

    @Query("SELECT * FROM bark_delivery_records ORDER BY submissionTimestampMillis DESC")
    suspend fun getAllRecords(): List<BarkDeliveryRecordEntity>

    /**
     * Atomically acquires the exclusive right to submit a Bark notification for
     * (recipientLocalId, targetDateIso, parkingStatus). Prevents concurrent duplicate
     * submissions and protects against resending accepted or uncertain-timeout deliveries.
     */
    @Transaction
    suspend fun tryAcquireDeliverySlot(
        recipientLocalId: String,
        targetDateIso: String,
        parkingStatus: String,
        nowMillis: Long,
        recipientUpdatedAtMillis: Long,
    ): DeliverySlotClaim {
        val recordsForDate = getRecordsForRecipientAndDate(recipientLocalId, targetDateIso)

        // If this is a fallback failure warning, skip if ANY confirmed status was already accepted or uncertain
        if (parkingStatus == STATUS_FALLBACK_UNCONFIRMED) {
            val hasConfirmedDelivery = recordsForDate.any { rec ->
                rec.parkingStatus != STATUS_FALLBACK_UNCONFIRMED &&
                    (
                        rec.submissionResult == BarkSubmissionResult.ACCEPTED_BY_API.name ||
                            rec.submissionResult == BarkSubmissionResult.UNCERTAIN_TIMEOUT.name ||
                            rec.submissionResult == BarkSubmissionResult.IN_FLIGHT.name
                        )
            }
            if (hasConfirmedDelivery) {
                return DeliverySlotClaim.SkipAlreadyAccepted
            }
        }

        val hasPriorAcceptedDifferentStatus = parkingStatus != STATUS_FALLBACK_UNCONFIRMED &&
            recordsForDate.any { rec ->
                rec.parkingStatus != parkingStatus &&
                    rec.parkingStatus != STATUS_FALLBACK_UNCONFIRMED &&
                    rec.submissionResult == BarkSubmissionResult.ACCEPTED_BY_API.name
            }

        val existing = recordsForDate.firstOrNull { it.parkingStatus == parkingStatus }
        if (existing == null) {
            val insertedId = insertOrIgnore(
                BarkDeliveryRecordEntity(
                    recipientLocalId = recipientLocalId,
                    targetRestrictionDateIso = targetDateIso,
                    parkingStatus = parkingStatus,
                    submissionTimestampMillis = nowMillis,
                    submissionResult = BarkSubmissionResult.IN_FLIGHT.name,
                    errorMessage = null,
                ),
            )
            return if (insertedId != -1L) {
                DeliverySlotClaim.Acquired(isStatusUpdate = hasPriorAcceptedDifferentStatus)
            } else {
                DeliverySlotClaim.SkipAlreadyInFlight
            }
        }

        return when (existing.submissionResult) {
            BarkSubmissionResult.ACCEPTED_BY_API.name -> DeliverySlotClaim.SkipAlreadyAccepted

            BarkSubmissionResult.UNCERTAIN_TIMEOUT.name -> DeliverySlotClaim.SkipUncertainTimeout

            BarkSubmissionResult.IN_FLIGHT.name -> {
                if (nowMillis - existing.submissionTimestampMillis >= IN_FLIGHT_STALE_TIMEOUT_MS) {
                    // Process was likely interrupted mid-HTTP request; mark uncertain rather than blindly resending
                    compareAndSwapResult(
                        recipientLocalId = recipientLocalId,
                        targetDateIso = targetDateIso,
                        parkingStatus = parkingStatus,
                        expectedCurrentResult = BarkSubmissionResult.IN_FLIGHT.name,
                        newResult = BarkSubmissionResult.UNCERTAIN_TIMEOUT.name,
                        timestampMillis = nowMillis,
                        errorMessage = "État incertain après interruption d'envoi. Aucun renvoi automatique pour éviter un doublon.",
                    )
                    DeliverySlotClaim.SkipUncertainTimeout
                } else {
                    DeliverySlotClaim.SkipAlreadyInFlight
                }
            }

            BarkSubmissionResult.TEMPORARY_FAILURE.name -> {
                val claimed = compareAndSwapResult(
                    recipientLocalId = recipientLocalId,
                    targetDateIso = targetDateIso,
                    parkingStatus = parkingStatus,
                    expectedCurrentResult = BarkSubmissionResult.TEMPORARY_FAILURE.name,
                    newResult = BarkSubmissionResult.IN_FLIGHT.name,
                    timestampMillis = nowMillis,
                    errorMessage = null,
                )
                if (claimed == 1) {
                    DeliverySlotClaim.Acquired(isStatusUpdate = hasPriorAcceptedDifferentStatus)
                } else {
                    DeliverySlotClaim.SkipAlreadyInFlight
                }
            }

            BarkSubmissionResult.PERMANENT_FAILURE.name -> {
                // Allow a new attempt only if the user explicitly edited the recipient (e.g. fixed key) since the failure
                if (recipientUpdatedAtMillis > existing.submissionTimestampMillis) {
                    val claimed = compareAndSwapResult(
                        recipientLocalId = recipientLocalId,
                        targetDateIso = targetDateIso,
                        parkingStatus = parkingStatus,
                        expectedCurrentResult = BarkSubmissionResult.PERMANENT_FAILURE.name,
                        newResult = BarkSubmissionResult.IN_FLIGHT.name,
                        timestampMillis = nowMillis,
                        errorMessage = null,
                    )
                    if (claimed == 1) {
                        DeliverySlotClaim.Acquired(isStatusUpdate = hasPriorAcceptedDifferentStatus)
                    } else {
                        DeliverySlotClaim.SkipAlreadyInFlight
                    }
                } else {
                    DeliverySlotClaim.SkipPermanentFailure
                }
            }

            else -> DeliverySlotClaim.SkipUncertainTimeout
        }
    }

    companion object {
        const val STATUS_FALLBACK_UNCONFIRMED = "FALLBACK_UNCONFIRMED"
        const val IN_FLIGHT_STALE_TIMEOUT_MS = 60_000L
    }
}

/**
 * Dedicated Room database for encrypted Bark credentials, device-local Bark activation settings,
 * and persistent atomic duplicate-prevention records. Explicitly excluded from Android cloud
 * backups and device-to-device transfers via backup_rules.xml and data_extraction_rules.xml.
 */
@Database(
    entities = [
        BarkLocalSettingsEntity::class,
        BarkRecipientEntity::class,
        BarkDeliveryRecordEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class BarkDatabase : RoomDatabase() {
    abstract fun barkLocalSettingsDao(): BarkLocalSettingsDao
    abstract fun barkRecipientDao(): BarkRecipientDao
    abstract fun barkDeliveryDao(): BarkDeliveryDao

    companion object {
        const val DATABASE_NAME = "bark_recipients_sensitive.db"

        @Volatile
        private var instance: BarkDatabase? = null

        fun getInstance(context: Context): BarkDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BarkDatabase::class.java,
                    DATABASE_NAME,
                ).build().also { instance = it }
            }
        }
    }
}
