package com.oryvii.unscroll.util

import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import org.junit.Test
import org.junit.Assert.*
import java.util.Calendar

/**
 * Unit tests for TimePeriodUtils to ensure time period logic works correctly
 */
class TimePeriodUtilsTest {
    // Early-morning carry-over (the night period began yesterday) is covered by EarlyMorningCycleTest.

    @Test
    fun testGetTimePeriodRange_Morning() {
        val (start, end) = TimePeriodUtils.getTimePeriodRange(TimePeriod.MORNING)
        assertEquals(LimitConfigConstants.MORNING_START, start)
        assertEquals(LimitConfigConstants.MORNING_END, end)
    }

    @Test
    fun testGetTimePeriodRange_Afternoon() {
        val (start, end) = TimePeriodUtils.getTimePeriodRange(TimePeriod.AFTERNOON)
        assertEquals(LimitConfigConstants.AFTERNOON_START, start)
        assertEquals(LimitConfigConstants.AFTERNOON_END, end)
    }

    @Test
    fun testGetTimePeriodRange_Evening() {
        val (start, end) = TimePeriodUtils.getTimePeriodRange(TimePeriod.EVENING)
        assertEquals(LimitConfigConstants.EVENING_START, start)
        assertEquals(LimitConfigConstants.EVENING_END, end)
    }

    @Test
    fun testGetTimePeriodRange_Night() {
        val (start, end) = TimePeriodUtils.getTimePeriodRange(TimePeriod.NIGHT)
        assertEquals(LimitConfigConstants.NIGHT_START, start)
        assertEquals(LimitConfigConstants.NIGHT_END, end)
    }

    @Test
    fun testTimePeriodRanges_NoOverlap() {
        // Verify that time periods don't overlap (except at boundaries)
        // Morning ends at 720 (12:00 PM)
        // Afternoon starts at 720 (12:00 PM)
        // This is acceptable as we use < for end comparison in getCurrentTimePeriod
        
        assertEquals(LimitConfigConstants.MORNING_END, LimitConfigConstants.AFTERNOON_START)
        assertEquals(LimitConfigConstants.AFTERNOON_END, LimitConfigConstants.EVENING_START)
        assertEquals(LimitConfigConstants.EVENING_END, LimitConfigConstants.NIGHT_START)
    }

    @Test
    fun testNightTimestampRange_AfterMidnightStartsPreviousDay() {
        val startOfDay = 1_000_000_000L
        val (start, end) = TimePeriodUtils.getPeriodTimestampRange(TimePeriod.NIGHT, startOfDay, 2)

        assertEquals(
            startOfDay - 2 * LimitConfigConstants.SECONDS_PER_HOUR * 1000L,
            start
        )
        assertEquals(
            startOfDay + 6 * LimitConfigConstants.SECONDS_PER_HOUR * 1000L,
            end
        )
    }

    @Test
    fun testNightTimestampRange_BeforeMidnightEndsNextDay() {
        val startOfDay = 1_000_000_000L
        val (start, end) = TimePeriodUtils.getPeriodTimestampRange(TimePeriod.NIGHT, startOfDay, 23)

        assertEquals(
            startOfDay + 22 * LimitConfigConstants.SECONDS_PER_HOUR * 1000L,
            start
        )
        assertEquals(
            startOfDay + 30 * LimitConfigConstants.SECONDS_PER_HOUR * 1000L,
            end
        )
    }

    @Test
    fun testFormatDuration_OnlySeconds() {
        val result = TimePeriodUtils.formatDuration(45)
        assertEquals("45s", result)
    }

    @Test
    fun testFormatDuration_MinutesAndSeconds() {
        val result = TimePeriodUtils.formatDuration(125) // 2m 5s
        assertEquals("2m 5s", result)
    }

    @Test
    fun testFormatDuration_HoursMinutesSeconds() {
        val result = TimePeriodUtils.formatDuration(3665) // 1h 1m 5s
        assertEquals("1h 1m 5s", result)
    }

    @Test
    fun testFormatDuration_ExactHour() {
        val result = TimePeriodUtils.formatDuration(3600) // exactly one hour
        assertEquals("1h", result)
    }

    @Test
    fun testFormatDuration_SkipsZeroUnitsInTheMiddle() {
        assertEquals("1h 5s", TimePeriodUtils.formatDuration(3605))
        assertEquals("0s", TimePeriodUtils.formatDuration(0))
    }

    @Test
    fun testFormatDuration_ExactMinute() {
        val result = TimePeriodUtils.formatDuration(60) // 0m 60s = 1m 0s
        assertEquals("1m", result)
    }

    @Test
    fun testGetUsageForPeriod_NoUsage() {
        val usage = TimePeriodUtils.getUsageForPeriod(
            TimePeriod.MORNING,
            emptyMap()
        )
        assertEquals(0, usage)
    }

    @Test
    fun testGetUsageForPeriod_WithUsage() {
        val usageMap = mapOf(
            TimePeriod.MORNING to 120000L // 120 seconds in milliseconds
        )
        val usage = TimePeriodUtils.getUsageForPeriod(
            TimePeriod.MORNING,
            usageMap
        )
        assertEquals(120, usage)
    }

    @Test
    fun testShouldAutoSkipPeriod_Disabled() {
        val periodLimit = com.oryvii.unscroll.data.TimePeriodLimit(
            period = TimePeriod.MORNING,
            limitSeconds = 1800,
            enabled = true,
            autoSkipIfNotUsed = false
        )
        
        // Should not auto-skip when feature is disabled
        assertFalse(TimePeriodUtils.shouldAutoSkipPeriod(periodLimit, 0))
    }

    @Test
    fun testHourlyMetadataAndPrecomputedRanges() {
        for (period in TimePeriod.entries) {
            val hour = period.hourOfDay()
            if (period.isHourly()) {
                assertFalse(period.isSession())
                assertTrue(hour in 0..23)
                assertEquals("HOUR_$hour", period.name)
                assertEquals(hour * 60 to (hour + 1) * 60, TimePeriodUtils.getTimePeriodRange(period))
            } else {
                assertTrue(period.isSession())
                assertEquals(-1, hour)
            }
        }
    }

    @Test
    fun testCalendarOverloadsResolveExpectedPeriods() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
        }
        assertEquals(TimePeriod.AFTERNOON, TimePeriodUtils.getCurrentPeriodForMode(false, cal))
        assertEquals(TimePeriod.HOUR_14, TimePeriodUtils.getCurrentPeriodForMode(true, cal))
        assertEquals(18 * 3600, TimePeriodUtils.getCurrentPeriodEndTime(false, cal))
        assertEquals(15 * 3600, TimePeriodUtils.getCurrentPeriodEndTime(true, cal))
        assertEquals("0s", TimePeriodUtils.formatDuration(-5))
    }
}
