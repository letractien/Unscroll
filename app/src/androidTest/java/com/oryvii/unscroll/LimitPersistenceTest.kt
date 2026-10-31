package com.oryvii.unscroll

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.AppLimitRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LimitPersistenceTest {
    @Test fun disabledLimitAndAutoResumeRespectExactDeadline() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = database.appLimitDao()
            val repository = AppLimitRepository(dao)
            repository.upsertLimit(AppLimit("test.app", "Test", 60_000, autoResumeDelayMs = 60_000))
            // A limit that auto-resumes can only be switched off by starting a pause.
            dao.setEnabled("test.app", false, 1000)
            assertTrue(dao.getLimit("test.app")!!.enabled)
            assertEquals(1, dao.startPause("test.app", 1000, DAY, MAX))
            assertFalse(dao.getLimit("test.app")!!.enabled)
            assertTrue(dao.getEnabledLimits().first().isEmpty())
            assertEquals(61_000L, dao.getLimit("test.app")!!.resumeAt)
            dao.setEnabled("test.app", false, 2000)
            assertEquals(61_000L, dao.getLimit("test.app")!!.resumeAt)
            dao.resumeDueLimits(60_999)
            assertFalse(dao.getLimit("test.app")!!.enabled)
            dao.resumeDueLimits(61_000)
            assertTrue(dao.getLimit("test.app")!!.enabled)
            assertNull(dao.getLimit("test.app")!!.resumeAt)

            repository.upsertLimit(dao.getLimit("test.app")!!.copy(autoResumeDelayMs = 0))
            dao.setEnabled("test.app", false, 100_000)
            dao.resumeDueLimits(Long.MAX_VALUE)
            assertFalse(dao.getLimit("test.app")!!.enabled)
            assertNull(dao.getLimit("test.app")!!.resumeAt)
        } finally {
            database.close()
        }
    }

    @Test fun pausesAreLimitedPerDay() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = database.appLimitDao()
            AppLimitRepository(dao).upsertLimit(AppLimit("test.app", "Test", 60_000, autoResumeDelayMs = 60_000))
            repeat(MAX) { i ->
                assertEquals(1, dao.startPause("test.app", 1000L * i, DAY, MAX))
                dao.resumeDueLimits(Long.MAX_VALUE)
            }
            assertEquals(0, dao.startPause("test.app", 10_000, DAY, MAX))
            assertTrue(dao.getLimit("test.app")!!.enabled)

            assertEquals(1, dao.startPause("test.app", 20_000, DAY + 1, MAX))
            assertEquals(1, dao.getLimit("test.app")!!.pauseCount)
        } finally {
            database.close()
        }
    }

    private companion object {
        const val DAY = 20_000L
        const val MAX = 3
    }
}
