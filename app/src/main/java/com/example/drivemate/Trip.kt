package com.example.drivemate

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trips",
    indices = [
        Index(value = ["startTime"]),
        Index(value = ["carId"]),
        Index(value = ["status"])
    ]
)
data class Trip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val carId: Int,
    val carName: String,
    val startTime: Long,
    val endTime: Long? = null,
    val distanceKm: Double = 0.0,
    val durationMs: Long = 0,
    val maxSpeedKmh: Float = 0f,
    val status: String = STATUS_IN_PROGRESS
) {
    companion object {
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_INTERRUPTED = "INTERRUPTED"
    }
}
