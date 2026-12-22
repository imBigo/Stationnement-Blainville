package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ParkingDao {

    @Query("SELECT * FROM parking_records ORDER BY dateIso DESC")
    fun observeAllRecords(): Flow<List<ParkingRecordEntity>>

    @Query("SELECT * FROM parking_records WHERE dateIso >= :startIso AND dateIso <= :endIso ORDER BY dateIso DESC")
    fun observeRecordsInRange(startIso: String, endIso: String): Flow<List<ParkingRecordEntity>>

    @Query("SELECT * FROM parking_records WHERE dateIso = :dateIso LIMIT 1")
    fun observeRecordByDate(dateIso: String): Flow<ParkingRecordEntity?>

    @Query("SELECT * FROM parking_records WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getRecordByDate(dateIso: String): ParkingRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<ParkingRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: ParkingRecordEntity)
}

@Dao
interface DiagnosticLogDao {

    @Query("SELECT * FROM diagnostic_logs ORDER BY timestampEpochMillis DESC, id DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 150): Flow<List<DiagnosticLogEntity>>

    @Insert
    suspend fun insert(entry: DiagnosticLogEntity)

    @Query(
        "DELETE FROM diagnostic_logs WHERE id NOT IN " +
            "(SELECT id FROM diagnostic_logs ORDER BY timestampEpochMillis DESC, id DESC LIMIT :keepCount)",
    )
    suspend fun trimToLatest(keepCount: Int = 200)

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearAll()
}
