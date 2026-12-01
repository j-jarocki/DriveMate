package com.example.drivemate

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: Trip): Long

    @Update
    suspend fun update(trip: Trip)

    @Query("SELECT * FROM trips ORDER BY startTime DESC")
    suspend fun getAllTrips(): List<Trip>

    @Query("SELECT * FROM trips WHERE carId = :carId ORDER BY startTime DESC")
    suspend fun getTripsForCar(carId: Int): List<Trip>

    @Query("SELECT * FROM trips WHERE id = :tripId LIMIT 1")
    suspend fun getTripById(tripId: Long): Trip?

    @Query("SELECT * FROM trips WHERE status = 'IN_PROGRESS' ORDER BY startTime DESC LIMIT 1")
    suspend fun getActiveTrip(): Trip?

    @Query("""
        UPDATE trips SET status = 'INTERRUPTED', endTime = :endTime,
        distanceKm = :distanceKm, durationMs = :durationMs,
        maxSpeedKmh = :maxSpeedKmh
        WHERE id = :tripId AND status = 'IN_PROGRESS'
    """)
    suspend fun markInterrupted(
        tripId: Long,
        endTime: Long,
        distanceKm: Double,
        durationMs: Long,
        maxSpeedKmh: Float
    )
}
