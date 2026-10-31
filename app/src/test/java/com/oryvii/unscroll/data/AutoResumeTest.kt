package com.oryvii.unscroll.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class AutoResumeTest {
    private class TimerDao(deadline: Long?) : AppLimitDao {
        val deadline = MutableStateFlow(deadline)
        val resumed = CompletableDeferred<Long>()
        override fun nextResumeAt(): Flow<Long?> = deadline
        override suspend fun resumeDueLimits(now: Long) { resumed.complete(now) }
        override fun getAllLimits(): Flow<List<AppLimit>> = flowOf(emptyList())
        override fun getEnabledLimits(): Flow<List<AppLimit>> = flowOf(emptyList())
        override suspend fun getLimit(packageName: String): AppLimit? = null
        override suspend fun setEnabled(packageName: String, enabled: Boolean, now: Long) = Unit
        override suspend fun startPause(packageName: String, now: Long, today: Long, maxPerDay: Int) = 0
        override suspend fun upsertLimit(appLimit: AppLimit) = Unit
        override suspend fun deleteLimit(appLimit: AppLimit) = Unit
    }

    @Test fun overdueDeadlineRestoredEvenWithoutAnyEnabledApp() = runBlocking<Unit> {
        val dao = TimerDao(System.currentTimeMillis() - 60_000)
        val job = launch { AppLimitRepository(dao).monitorAutoResume() }
        try { withTimeout(2000) { dao.resumed.await() } } finally { job.cancelAndJoin() }
    }

    @Test fun futureDeadlineDoesNotResumeEarly() = runBlocking<Unit> {
        val deadline = System.currentTimeMillis() + 60
        val dao = TimerDao(deadline)
        val job = launch { AppLimitRepository(dao).monitorAutoResume() }
        try {
            val resumedAt = withTimeout(2000) { dao.resumed.await() }
            assertTrue(resumedAt >= deadline)
        } finally { job.cancelAndJoin() }
    }

    @Test fun cancelledDeadlineDoesNotEnableAgain() = runBlocking<Unit> {
        val dao = TimerDao(System.currentTimeMillis() + 60_000)
        val job = launch { AppLimitRepository(dao).monitorAutoResume() }
        try {
            yield()
            dao.deadline.value = null
            delay(30)
            assertFalse(dao.resumed.isCompleted)
            dao.deadline.value = System.currentTimeMillis() - 1
            withTimeout(2000) { dao.resumed.await() }
        } finally { job.cancelAndJoin() }
    }

    @Test fun pausesFromPreviousDaysDoNotCount() {
        val limit = AppLimit("facebook", "Facebook", 60_000, pauseDay = 100, pauseCount = 3)
        assertEquals(3, limit.pausesUsedOn(100))
        assertEquals(0, limit.pausesUsedOn(101))
        assertFalse(limit.copy(pauseCount = -1).isValid())
    }

    @Test fun validatesPauseConfiguration() {
        val limit = AppLimit("facebook", "Facebook", 60_000)
        assertTrue(limit.isValid())
        assertTrue(limit.copy(autoResumeDelayMs = 300_000, enabled = false, resumeAt = 1000).isValid())
        assertFalse(limit.copy(autoResumeDelayMs = -1).isValid())
        assertFalse(limit.copy(autoResumeDelayMs = 86_400_001).isValid())
        assertFalse(limit.copy(resumeAt = 1000).isValid())
        assertFalse(limit.copy(autoResumeDelayMs = 300_000, resumeAt = 1000).isValid())
    }
}
