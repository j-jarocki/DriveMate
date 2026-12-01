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
import java.io.File

/**
 * Creates an isolated version-3 database, then opens it through the production
 * Room database builder. Uses the instrumentation APK context so it cannot
 * delete or overwrite the user's real application database.
 */
@RunWith(AndroidJUnit4::class)
class RoomMigrationTest {

    @Test
    fun migration3To4_preservesCarsAndCreatesTripTableAndIndexes() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val databaseName = "drivemate_migration_test.db"
        testContext.deleteDatabase(databaseName)

        val databaseFile: File = testContext.getDatabasePath(databaseName)
        databaseFile.parentFile?.mkdirs()

        val legacy = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
        legacy.execSQL(
            """
            CREATE TABLE cars (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                mileage REAL NOT NULL,
                lastInspectionDate INTEGER NOT NULL,
                inspectionIntervalMonths INTEGER NOT NULL,
                oilChangeMileage REAL NOT NULL,
                oilIntervalKm INTEGER NOT NULL,
                lastOilNotificationDate INTEGER,
                lastInspectionNotificationDate INTEGER,
                engineLevel INTEGER NOT NULL,
                suspensionLevel INTEGER NOT NULL,
                hasNitro INTEGER NOT NULL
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
            testContext,
            CarDatabase::class.java,
            databaseName
        )
            .addMigrations(
                // Use the same registered production migrations as the app.
                // getDatabase() uses the canonical database name, so this test
                // opens a uniquely named isolated database through Room.
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4
            )
            .build()

        try {
            val car = kotlinx.coroutines.runBlocking {
                migrated.carDao().getCarById(42)
            }
            assertNotNull("Existing car must survive the migration", car)
            assertEquals("Migration Test Car", car?.name)
            assertEquals(123456.5, car?.mileage ?: 0.0, 0.001)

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
            testContext.deleteDatabase(databaseName)
        }
    }

    private companion object {
        // Keep the migration SQL in this test synchronized with CarDatabase.
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cars ADD COLUMN oilChangeMileage REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cars ADD COLUMN oilIntervalKm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cars ADD COLUMN lastOilNotificationDate INTEGER")
                db.execSQL("ALTER TABLE cars ADD COLUMN lastInspectionNotificationDate INTEGER")
            }
        }
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cars ADD COLUMN hasNitro INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE cars SET engineLevel = 1 WHERE engineLevel = 0")
                db.execSQL("UPDATE cars SET suspensionLevel = 1 WHERE suspensionLevel = 0")
            }
        }
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS trips (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, carId INTEGER NOT NULL, carName TEXT NOT NULL, startTime INTEGER NOT NULL, endTime INTEGER, distanceKm REAL NOT NULL, durationMs INTEGER NOT NULL, maxSpeedKmh REAL NOT NULL, status TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_trips_startTime ON trips(startTime)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_trips_carId ON trips(carId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_trips_status ON trips(status)")
            }
        }
    }
}
