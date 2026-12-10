package com.example.drivemate.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.drivemate.Car
import com.example.drivemate.CarDao
import com.example.drivemate.Trip
import com.example.drivemate.TripDao

@Database(entities = [Car::class, Trip::class], version = 6, exportSchema = false)
abstract class CarDatabase : RoomDatabase() {
    abstract fun carDao(): CarDao
    abstract fun tripDao(): TripDao

    companion object {
        @Volatile
        private var INSTANCE: CarDatabase? = null

        fun getDatabase(context: Context): CarDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CarDatabase::class.java,
                    "car_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE cars ADD COLUMN oilChangeMileage REAL NOT NULL DEFAULT 0.0")
                database.execSQL("ALTER TABLE cars ADD COLUMN oilIntervalKm INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE cars ADD COLUMN lastOilNotificationDate INTEGER")
                database.execSQL("ALTER TABLE cars ADD COLUMN lastInspectionNotificationDate INTEGER")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS trips (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, carId INTEGER NOT NULL, carName TEXT NOT NULL, startTime INTEGER NOT NULL, endTime INTEGER, distanceKm REAL NOT NULL, durationMs INTEGER NOT NULL, maxSpeedKmh REAL NOT NULL, status TEXT NOT NULL)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_trips_startTime ON trips(startTime)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_trips_carId ON trips(carId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_trips_status ON trips(status)")
            }
        }

        /**
         * Normalize cars-table defaults for databases created fresh at v4.
         * Older upgrade paths already added these defaults in migrations 1->2 and 2->3,
         * while fresh v4 installs created the columns without SQL DEFAULT clauses.
         */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE cars_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "mileage REAL NOT NULL, " +
                        "lastInspectionDate INTEGER NOT NULL, " +
                        "inspectionIntervalMonths INTEGER NOT NULL, " +
                        "oilChangeMileage REAL NOT NULL DEFAULT 0.0, " +
                        "oilIntervalKm INTEGER NOT NULL DEFAULT 0, " +
                        "lastOilNotificationDate INTEGER, " +
                        "lastInspectionNotificationDate INTEGER, " +
                        "engineLevel INTEGER NOT NULL, " +
                        "suspensionLevel INTEGER NOT NULL, " +
                        "hasNitro INTEGER NOT NULL DEFAULT 0)"
                )
                database.execSQL(
                    "INSERT INTO cars_new (id, name, mileage, lastInspectionDate, " +
                        "inspectionIntervalMonths, oilChangeMileage, oilIntervalKm, " +
                        "lastOilNotificationDate, lastInspectionNotificationDate, " +
                        "engineLevel, suspensionLevel, hasNitro) " +
                        "SELECT id, name, mileage, lastInspectionDate, inspectionIntervalMonths, " +
                        "oilChangeMileage, oilIntervalKm, lastOilNotificationDate, " +
                        "lastInspectionNotificationDate, engineLevel, suspensionLevel, hasNitro FROM cars"
                )
                database.execSQL("DROP TABLE cars")
                database.execSQL("ALTER TABLE cars_new RENAME TO cars")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE cars ADD COLUMN powerHp INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE cars ADD COLUMN drivetrain TEXT NOT NULL DEFAULT 'FWD'")
                database.execSQL("ALTER TABLE cars ADD COLUMN photoPath TEXT")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE cars ADD COLUMN hasNitro INTEGER NOT NULL DEFAULT 0")
                database.execSQL("UPDATE cars SET engineLevel = 1 WHERE engineLevel = 0")
                database.execSQL("UPDATE cars SET suspensionLevel = 1 WHERE suspensionLevel = 0")
            }
        }
    }
}