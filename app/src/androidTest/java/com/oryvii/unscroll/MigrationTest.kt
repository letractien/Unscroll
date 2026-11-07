package com.oryvii.unscroll

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the real migrations on a real SQLite database and lets Room validate the result against the
 * exported schema. The limit-enforcement service opens this same database, so a bad migration
 * would stop every limit from being enforced.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val limitV9 = "INSERT INTO app_limits (packageName, appName, dailyLimitDuration, restrictedSessions, " +
        "enabledDays, enabled, timePeriodLimits, distributionMode, redirectPackageName, autoResumeDelayMs, " +
        "resumeAt, lastModified) VALUES ('test.app', 'Test', 60000, '[]', '[]', 1, '[]', 'FULL_DAY', NULL, 0, NULL, 1)"

    @Test
    fun migrating11To12KeepsLimitsAndReplacesTheProgressTable() {
        helper.createDatabase(DB, 11).apply {
            execSQL(limitV9.replace("resumeAt, lastModified", "resumeAt, pauseDay, pauseCount, lastModified")
                .replace("NULL, 1)", "NULL, 0, 0, 1)"))
            execSQL("INSERT INTO english_progress VALUES ('daily_01', 1, 2, 3, 1, 4, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(DB, 12, true, *AppDatabase.migrations())

        db.query("SELECT packageName, appName FROM app_limits").use {
            assertTrue(it.moveToFirst())
            assertEquals("test.app", it.getString(0))
            assertEquals("Test", it.getString(1))
        }
        db.query("SELECT COUNT(*) FROM phrase_progress").use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'english_progress'").use {
            assertFalse("the old table must be gone", it.moveToFirst())
        }
        db.close()
    }

    @Test
    fun migrating12To13ConvertsStoredLanguagesToTags() {
        helper.createDatabase(DB, 12).apply {
            execSQL("INSERT INTO phrase_progress VALUES ('daily_001', 'ENGLISH', 1, 2, 3, 1, 4, 1)")
            execSQL("INSERT INTO phrase_progress VALUES ('daily_001', 'TRADITIONAL_CHINESE', 1, 2, 3, 1, 4, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(DB, 13, true, *AppDatabase.migrations())

        db.query("SELECT language, favorite FROM phrase_progress ORDER BY language").use {
            assertTrue(it.moveToFirst())
            assertEquals("en-US", it.getString(0))
            assertEquals(1, it.getInt(1))
            assertTrue(it.moveToNext())
            assertEquals("zh-Hant-TW", it.getString(0))
            assertEquals(0, it.getInt(1))
            assertFalse(it.moveToNext())
        }
        db.close()
    }

    @Test
    fun migratingFromVersion9ThroughEveryStepKeepsTheLimits() {
        helper.createDatabase(DB, 9).apply {
            execSQL(limitV9)
            close()
        }

        val db = helper.runMigrationsAndValidate(DB, 13, true, *AppDatabase.migrations())

        db.query("SELECT packageName, pauseDay, pauseCount FROM app_limits").use {
            assertTrue(it.moveToFirst())
            assertEquals("test.app", it.getString(0))
            assertEquals(0, it.getInt(1))
            assertEquals(0, it.getInt(2))
        }
        db.close()
    }

    private companion object {
        const val DB = "migration-test"
    }
}
