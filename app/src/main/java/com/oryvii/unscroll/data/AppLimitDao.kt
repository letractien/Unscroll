package com.oryvii.unscroll.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppLimitDao {
    @Query("SELECT * FROM app_limits ORDER BY lastModified DESC")
    fun getAllLimits(): Flow<List<AppLimit>>
    
    @Query("SELECT * FROM app_limits WHERE enabled = 1 ORDER BY lastModified DESC")
    fun getEnabledLimits(): Flow<List<AppLimit>>

    @Query("SELECT * FROM app_limits WHERE packageName = :packageName")
    suspend fun getLimit(packageName: String): AppLimit?

    @Query("SELECT MIN(resumeAt) FROM app_limits WHERE enabled = 0 AND resumeAt IS NOT NULL")
    fun nextResumeAt(): Flow<Long?>

    @Query("UPDATE app_limits SET enabled = 1, resumeAt = NULL WHERE enabled = 0 AND resumeAt IS NOT NULL AND resumeAt <= :now")
    suspend fun resumeDueLimits(now: Long)

    // One atomic update prevents stale UI toggles from overwriting edits or extending a pending pause.
    @Query("""UPDATE app_limits SET enabled = :enabled, lastModified = :now,
        resumeAt = CASE WHEN :enabled = 1 OR autoResumeDelayMs = 0 THEN NULL
            WHEN enabled = 0 AND resumeAt IS NOT NULL THEN resumeAt
            ELSE :now + autoResumeDelayMs END
        WHERE packageName = :packageName
            AND NOT (:enabled = 0 AND enabled = 1 AND autoResumeDelayMs > 0)""")
    suspend fun setEnabled(packageName: String, enabled: Boolean, now: Long)

    // The only way to switch off a limit that auto-resumes, so the daily quota cannot be bypassed.
    @Query("""UPDATE app_limits SET enabled = 0, lastModified = :now, resumeAt = :now + autoResumeDelayMs,
        pauseCount = CASE WHEN pauseDay = :today THEN pauseCount + 1 ELSE 1 END, pauseDay = :today
        WHERE packageName = :packageName AND enabled = 1 AND autoResumeDelayMs > 0
            AND (pauseDay != :today OR pauseCount < :maxPerDay)""")
    suspend fun startPause(packageName: String, now: Long, today: Long, maxPerDay: Int): Int

    @Upsert
    suspend fun upsertLimit(appLimit: AppLimit)

    @Delete
    suspend fun deleteLimit(appLimit: AppLimit)
}
