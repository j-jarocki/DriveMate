package com.example.drivemate

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.drivemate.data.CarDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Creates an isolated version-3 database, then opens it through the production
 * Room database builder. Uses the instrumentation APK context so it cannot
 * delete or overwrite the user's real application database.
 */
@RunWith(AndroidJUnit4::class)
class RoomMigrationTest {

    @Test
    fun migration3To6_preservesCarsAndCreatesTripTableAndIndexes() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "drivemate_migration_test.db"
        appContext.deleteDatabase(databaseName)

        val legacy = appContext.openOrCreateDatabase(
            databaseName,
            android.content.Context.MODE_PRIVATE,
            null
        )
        legacy.execSQL(
            """
            CREATE TABLE cars (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                mileage REAL NOT NULL,
                lastInspectionDate INTEGER NOT NULL,
                inspectionIntervalMonths INTEGER NOT NULL,
                oilChangeMileage REAL NOT NULL DEFAULT 0.0,
                oilIntervalKm INTEGER NOT NULL DEFAULT 0,
                lastOilNotificationDate INTEGER,
                lastInspectionNotificationDate INTEGER,
                engineLevel INTEGER NOT NULL,
                suspensionLevel INTEGER NOT NULL,
                hasNitro INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        legacy.execSQL(
            """
            INSERT INTO cars (
                id, name, mileage, lastInspectionDate, inspectionIntervalMonths,
                oilChangeMileage, oilIntervalKm, lastOilNotificationDate,
                lastInspectionNotificationDate, engineLevel, suspensionLevel, hasNitro
            ) VALUES (42, 'Migration Test Car', 123456.5, 1760000000000, 12,
                      120000.0, 10000, NULL, NULL, 1, 1, 0)
            """.trimIndent()
        )
        legacy.version = 3
        legacy.close()

        val migrated = Room.databaseBuilder(
            appContext,
            CarDatabase::class.java,
            databaseName
        )
            .addMigrations(
                CarDatabase.MIGRATION_1_2,
                CarDatabase.MIGRATION_2_3,
                CarDatabase.MIGRATION_3_4,
                CarDatabase.MIGRATION_4_5,
                CarDatabase.MIGRATION_5_6
            )
            .build()

        try {
            val car = kotlinx.coroutines.runBlocking {
                migrated.carDao().getCarById(42)
            }
            assertNotNull("Existing car must survive the migration", car)
            assertEquals("Migration Test Car", car?.name)
            assertEquals(123456.5, car?.mileage ?: 0.0, 0.001)
            assertEquals(0, car?.powerHp)
            assertEquals("FWD", car?.drivetrain)
            assertEquals(null, car?.photoPath)

            val db = migrated.openHelper.readableDatabase
            val tripTable = db.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='trips'"
            )
            try {
                assertEquals(true, tripTable.moveToFirst())
            } finally {
                tripTable.close()
            }

            val indexes = mutableSetOf<String>()
            val cursor = db.query("PRAGMA index_list('trips')")
            try {
                while (cursor.moveToNext()) indexes += cursor.getString(1)
            } finally {
                cursor.close()
            }
            assertEquals(
                setOf("index_trips_startTime", "index_trips_carId", "index_trips_status"),
                indexes
            )
        } finally {
            migrated.close()
            appContext.deleteDatabase(databaseName)
        }
    }

}
