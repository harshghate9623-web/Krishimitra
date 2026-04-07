package com.krishimitra.data.local

import androidx.room.TypeConverter
import android.util.Log
import java.util.Date

/**
 * Room TypeConverters for complex data types.
 * Converts between database-storable types and Kotlin/Java objects.
 *
 * Conversions:
 * - Date ↔ Long (milliseconds since epoch)
 * - DetectionMode enum ↔ String (name)
 */
class Converters {

    // ── Date Conversions ──────────────────────────────────────────────────────

    /**
     * Convert millisecond timestamp to Date object.
     * Used when reading from database.
     *
     * @param value Milliseconds since epoch (0 if null)
     * @return Date object, or null if input is null
     */
    @TypeConverter
    fun fromTimestamp(value: Long?): Date? = value?.let { Date(it) }

    /**
     * Convert Date object to millisecond timestamp.
     * Used when writing to database.
     *
     * @param date Date object
     * @return Milliseconds since epoch, or null if date is null
     */
    @TypeConverter
    fun dateToTimestamp(date: Date?): Long? = date?.time

    // ── DetectionMode Conversions ─────────────────────────────────────────────

    /**
     * Convert DetectionMode enum to String for database storage.
     * Stores enum name (e.g., "AR", "UPLOAD", "UNKNOWN").
     *
     * @param mode DetectionMode enum value
     * @return Enum name as String
     */
    @TypeConverter
    fun fromDetectionMode(mode: DetectionMode): String = mode.name

    /**
     * Convert String back to DetectionMode enum.
     * Used when reading from database.
     *
     * ✅ SAFE: Falls back to UNKNOWN if string doesn't match any enum value.
     * Prevents crashes on corrupted or unknown mode strings.
     *
     * @param value Mode name as String from database
     * @return DetectionMode enum, or UNKNOWN if parse fails
     */
    @TypeConverter
    fun toDetectionMode(value: String): DetectionMode =
        runCatching { DetectionMode.valueOf(value) }
            .getOrDefault(DetectionMode.UNKNOWN)
}