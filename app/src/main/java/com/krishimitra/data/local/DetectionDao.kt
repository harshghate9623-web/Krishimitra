package com.krishimitra.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for DetectionHistory.
 * Provides reactive (Flow-based) and suspension-based queries.
 *
 * WRITE OPERATIONS:
 * - insert(): Add new detection record
 * - deleteById(): Remove specific detection
 * - clearAll(): Wipe all history (requires confirmation in UI)
 *
 * READ OPERATIONS:
 * - getAll(): All detections, newest first (Flow — auto-updates UI)
 * - getRecent(): Last N detections (default 50)
 * - getByCrop(): Filter by crop name
 * - getByDateRange(): Range queries for date filters
 *
 * ✅ REACTIVE:
 * All queries return Flow<> — UI automatically updates whenever DB changes.
 * No manual reload() calls needed.
 */
@Dao
interface DetectionDao {

    // ═════════════════════════════════════════════════════════════════════════
    // WRITE OPERATIONS
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Insert or replace a detection record.
     * Suspending function — call from coroutine.
     *
     * @param detection DetectionHistory object to insert
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(detection: DetectionHistory)

    /**
     * Delete detection by ID.
     * Suspending function — call from coroutine.
     *
     * @param id Primary key of detection to delete
     */
    @Query("DELETE FROM detection_history WHERE id = :id")
    suspend fun deleteById(id: Int)

    /**
     * Clear all detection history.
     * Suspending function — call from coroutine.
     * ⚠️ DESTRUCTIVE — requires confirmation dialog in UI before calling.
     */
    @Query("DELETE FROM detection_history")
    suspend fun clearAll()

    // ═════════════════════════════════════════════════════════════════════════
    // REACTIVE READ OPERATIONS (Flow — auto-update UI)
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Get all detections, newest first.
     * Returns Flow — subscriber receives updated list whenever DB changes.
     *
     * ✅ USAGE:
     * ```
     * viewLifecycleOwner.lifecycleScope.launch {
     *     db.detectionDao().getAll().collect { list ->
     *         adapter.submitList(list)
     *     }
     * }
     * ```
     *
     * @return Flow<List<DetectionHistory>> ordered by timestamp descending
     */
    @Query("SELECT * FROM detection_history ORDER BY timestamp DESC")
    fun getAll(): Flow<List<DetectionHistory>>

    /**
     * Get most recent detections (limited).
     * Useful for showing only recent detections on dashboard.
     *
     * @param limit Maximum records to return (default 50)
     * @return Flow<List<DetectionHistory>> newest first
     */
    @Query("SELECT * FROM detection_history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecent(limit: Int = 50): Flow<List<DetectionHistory>>

    // ═════════════════════════════════════════════════════════════════════════
    // FILTERED READ OPERATIONS (Flow)
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Get all detections for a specific crop.
     * Filters by crop_name field.
     *
     * ✅ USAGE: Show detection history for selected farm's crop
     *
     * @param crop Crop name to filter by (e.g., "Wheat")
     * @return Flow<List<DetectionHistory>> for that crop, newest first
     */
    @Query("SELECT * FROM detection_history WHERE crop_name = :crop ORDER BY timestamp DESC")
    fun getByCrop(crop: String): Flow<List<DetectionHistory>>

    /**
     * Get detections within a date range.
     * Useful for filtering by week/month/year.
     *
     * ✅ USAGE: "Show me detections from last 7 days"
     *
     * @param startMs Start timestamp in milliseconds
     * @param endMs End timestamp in milliseconds
     * @return Flow<List<DetectionHistory>> in date range, newest first
     */
    @Query(
        """
        SELECT * FROM detection_history
        WHERE timestamp BETWEEN :startMs AND :endMs
        ORDER BY timestamp DESC
        """
    )
    fun getByDateRange(startMs: Long, endMs: Long): Flow<List<DetectionHistory>>
}