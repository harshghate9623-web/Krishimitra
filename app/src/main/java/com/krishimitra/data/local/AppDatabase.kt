package com.krishimitra.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room Database for KrishiMitra.
 * Stores detection history (disease detections from AR/Upload modes).
 *
 * Schema:
 * - detection_history: Plant disease detection records
 *
 * MIGRATIONS:
 * - v1 → v2: confidence Float→Double, added crop_name, image_uri, mode columns
 *
 * FEATURES:
 * - Automatic migrations with fallback to destructive
 * - TypeConverters for Date and enum support
 * - Flow-based reactive queries
 * - Singleton instance with double-checked locking
 */
@Database(
    entities = [DetectionHistory::class],
    version = 2,  // ✅ Bumped from 1 → 2 (confidence Float→Double, new columns)
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun detectionDao(): DetectionDao

    companion object {
        private const val TAG = "AppDatabase"
        private const val DB_NAME = "krishimitra_db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * ✅ MIGRATION 1→2: confidence Float→Double, added crop_name, image_uri, mode
         *
         * REASON:
         * - confidence: Double provides better precision for model confidence scores
         * - crop_name: Filter detections by crop (wheat, rice, etc.)
         * - image_uri: Store URI of captured/uploaded image
         * - mode: Track detection method (AR, UPLOAD, UNKNOWN)
         *
         * APPROACH:
         * - SQLite doesn't support ALTER COLUMN (unlike PostgreSQL)
         * - Must recreate table with new schema
         * - Data migrated from old to new table
         * - Indexes added for fast queries
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                Log.d(TAG, "Running migration 1→2")

                try {
                    // ✅ Create new table with updated schema
                    db.execSQL(
                        """
                        CREATE TABLE detection_history_new (
                            id           INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            disease_name TEXT    NOT NULL DEFAULT '',
                            confidence   REAL    NOT NULL DEFAULT 0.0,
                            timestamp    INTEGER NOT NULL DEFAULT 0,
                            mode         TEXT    NOT NULL DEFAULT 'UNKNOWN',
                            crop_name    TEXT    NOT NULL DEFAULT 'Unknown',
                            image_uri    TEXT
                        )
                        """.trimIndent()
                    )

                    // ✅ Migrate data from old table (confidence stays as REAL — SQLite type system)
                    db.execSQL(
                        """
                        INSERT INTO detection_history_new 
                        (id, disease_name, confidence, timestamp, mode)
                        SELECT id, diseaseName, confidence, timestamp, mode
                        FROM detection_history
                        """.trimIndent()
                    )

                    // ✅ Drop old table and rename new one
                    db.execSQL("DROP TABLE detection_history")
                    db.execSQL("ALTER TABLE detection_history_new RENAME TO detection_history")

                    // ✅ Add index for fast timestamp-based queries
                    db.execSQL(
                        "CREATE INDEX index_detection_history_timestamp ON detection_history (timestamp)"
                    )

                    Log.d(TAG, "Migration 1→2 completed successfully")
                } catch (e: Exception) {
                    Log.e(TAG, "Migration 1→2 failed: ${e.message}", e)
                    throw e
                }
            }
        }

        /**
         * Get or create singleton AppDatabase instance.
         * Double-checked locking for thread-safe lazy initialization.
         *
         * @param context Application context
         * @return AppDatabase singleton
         */
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    /**
                     * ✅ Fallback to destructive migration for unhandled versions.
                     * WARNING: This clears user data on schema changes!
                     * Only acceptable for local Room databases (not critical data).
                     *
                     * For production, define explicit migrations for every version bump.
                     */
                    .fallbackToDestructiveMigration()
                    .build()
                    .also {
                        INSTANCE = it
                        Log.d(TAG, "AppDatabase created")
                    }
            }
        }
    }
}