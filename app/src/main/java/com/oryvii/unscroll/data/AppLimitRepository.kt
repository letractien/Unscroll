package com.oryvii.unscroll.data

import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onEach
import java.time.LocalDate

private const val AUTO_RESUME_RECHECK_MS = 60_000L

class AppLimitRepository(private val appLimitDao: AppLimitDao) {
    /** Latest limits seen by any collector or write, so screens can render their first frame without a query. */
    @Volatile
    private var snapshot: List<AppLimit>? = null

    val allLimits: Flow<List<AppLimit>> = appLimitDao.getAllLimits().onEach { snapshot = it }

    fun cachedLimits(): List<AppLimit>? = snapshot

    fun cachedLimit(packageName: String): AppLimit? = snapshot?.find { it.packageName == packageName }

    /** @return false when the limit stays on because today's pauses are used up. */
    suspend fun setEnabled(packageName: String, enabled: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!enabled) {
            val limit = appLimitDao.getLimit(packageName)
            if (limit != null && limit.enabled && limit.autoResumeDelayMs > 0) {
                return appLimitDao.startPause(
                    packageName, now, LocalDate.now().toEpochDay(), LimitConfigConstants.MAX_PAUSES_PER_DAY
                ) > 0
            }
        }
        appLimitDao.setEnabled(packageName, enabled, now)
        return true
    }

    /** Runs independently of foreground app and quota polling, including when all limits are off. */
    suspend fun monitorAutoResume() {
        appLimitDao.nextResumeAt().collectLatest { deadline ->
            if (deadline != null) {
                while (true) {
                    val now = System.currentTimeMillis()
                    val remaining = deadline - now
                    if (remaining <= 0) {
                        appLimitDao.resumeDueLimits(now)
                        break
                    }
                    // Sleep until the deadline, re-checking the wall clock at least once a minute
                    // (clock changes, deep sleep) instead of waking every second for hours.
                    delay(minOf(remaining, AUTO_RESUME_RECHECK_MS))
                }
            }
        }
    }

    suspend fun getLimit(packageName: String): AppLimit? {
        return appLimitDao.getLimit(packageName)
    }

    suspend fun upsertLimit(limit: AppLimit) {
        require(limit.isValid()) { "Invalid app limit" }
        appLimitDao.upsertLimit(limit)
        snapshot = snapshot?.let { limits -> limits.filter { it.packageName != limit.packageName } + limit }
    }

    suspend fun deleteLimit(limit: AppLimit) {
        appLimitDao.deleteLimit(limit)
        snapshot = snapshot?.filter { it.packageName != limit.packageName }
    }
}
