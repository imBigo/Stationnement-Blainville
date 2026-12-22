package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.ParkingStatus
import java.time.LocalDate

@Entity(tableName = "parking_records")
data class ParkingRecordEntity(
    @PrimaryKey val dateIso: String,
    val status: String,
    val rawStatusText: String,
    val rawDateText: String,
    val updatedAtEpochMillis: Long,
) {
    fun toLocalDate(): LocalDate = LocalDate.parse(dateIso)
    fun toParkingStatus(): ParkingStatus = ParkingStatus.fromNameOrUnavailable(status)
}

@Entity(tableName = "diagnostic_logs")
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampEpochMillis: Long,
    val level: String,
    val source: String,
    val message: String,
)
