package com.oryvii.unscroll.data

import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLimitTest {
    @Test fun dailyBoundsMatchEditor() {
        val maximum = LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * 60_000L
        for (duration in listOf(0L, 1L, maximum - 1, maximum)) {
            assertTrue(limit(null).copy(dailyLimitDuration = duration).isValid())
        }
        for (duration in listOf(-1L, maximum + 1, Long.MAX_VALUE)) {
            assertFalse(limit(null).copy(dailyLimitDuration = duration).isValid())
        }
    }

    @Test fun periodBoundsAndDuplicatePeriods() {
        for (period in TimePeriod.values()) {
            val maximum = if (period.isHourly()) 3600 else 21600
            for (seconds in listOf(0, 1, maximum - 1, maximum)) {
                assertTrue(limit(null).copy(timePeriodLimits = listOf(
                    TimePeriodLimit(period, limitSeconds = seconds))).isValid())
            }
            for (seconds in listOf(-1, maximum + 1, Int.MAX_VALUE)) {
                assertFalse(limit(null).copy(timePeriodLimits = listOf(
                    TimePeriodLimit(period, limitSeconds = seconds))).isValid())
            }
        }
        val period = TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 60)
        assertFalse(limit(null).copy(timePeriodLimits = listOf(period, period)).isValid())
    }

    private fun limit(redirectPackageName: String?) = AppLimit(
        packageName = "com.example.blocked",
        appName = "Blocked app",
        dailyLimitDuration = 60_000,
        redirectPackageName = redirectPackageName
    )

    @Test
    fun `redirect app is optional`() {
        assertTrue(limit(redirectPackageName = null).isValid())
    }

    @Test
    fun `redirect app can be a different package`() {
        assertTrue(limit(redirectPackageName = "com.example.focus").isValid())
    }

    @Test
    fun `redirect app cannot be blank or point to the blocked app`() {
        assertFalse(limit(redirectPackageName = "").isValid())
        assertFalse(limit(redirectPackageName = "com.example.blocked").isValid())
    }

    @Test
    fun `blocked sessions cannot overlap`() {
        val overlapping = limit(null).copy(
            restrictedSessions = listOf(Session(9 * 60, 12 * 60), Session(11 * 60, 13 * 60))
        )

        assertFalse(overlapping.isValid())
    }

    @Test
    fun `adjacent blocked sessions are valid`() {
        val adjacent = limit(null).copy(
            restrictedSessions = listOf(Session(9 * 60, 12 * 60), Session(12 * 60, 13 * 60))
        )

        assertTrue(adjacent.isValid())
    }

    @Test
    fun `hourly period cannot exceed sixty minutes`() {
        val oversizedHourlyLimit = limit(null).copy(
            timePeriodLimits = listOf(
                TimePeriodLimit(
                    period = TimePeriod.HOUR_9,
                    limitSeconds = LimitConfigConstants.SECONDS_PER_HOUR + 1,
                    enabled = true
                )
            )
        )

        assertFalse(oversizedHourlyLimit.isValid())
    }

    @Test
    fun `hourly period accepts exactly sixty minutes`() {
        val maximumHourlyLimit = limit(null).copy(
            timePeriodLimits = listOf(
                TimePeriodLimit(
                    period = TimePeriod.HOUR_9,
                    limitSeconds = LimitConfigConstants.SECONDS_PER_HOUR,
                    enabled = true
                )
            )
        )

        assertTrue(maximumHourlyLimit.isValid())
    }
}
