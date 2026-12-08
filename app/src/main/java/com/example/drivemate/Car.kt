package com.example.drivemate

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cars")
data class Car(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val name: String,
    var mileage: Double,
    val lastInspectionDate: Long,
    val inspectionIntervalMonths: Int,
    @ColumnInfo(defaultValue = "0.0") var oilChangeMileage: Double,
    @ColumnInfo(defaultValue = "0") var oilIntervalKm: Int,
    var lastOilNotificationDate: Long? = null,
    var lastInspectionNotificationDate: Long? = null,
    var engineLevel: Int = 1,
    var suspensionLevel: Int = 1,
    @ColumnInfo(defaultValue = "0") var hasNitro: Boolean = false,
    @ColumnInfo(defaultValue = "0") val powerHp: Int = 0,
    @ColumnInfo(defaultValue = "'FWD'") val drivetrain: String = "FWD",
    val photoPath: String? = null
)