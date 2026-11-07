package com.oryvii.unscroll.ui.limitconfig

import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LimitDistributionPolicyTest {
    @Test fun periodEditsCannotExceedRemainingBudgetOrHourlyMaximum() {
        assertEquals(0, LimitDistributionPolicy.clampPeriodSeconds(-1, 3600, 0, false))
        assertEquals(1, LimitDistributionPolicy.clampPeriodSeconds(1, 3600, 3599, false))
        assertEquals(0, LimitDistributionPolicy.clampPeriodSeconds(60, 3600, 3600, false))
        assertEquals(0, LimitDistributionPolicy.clampPeriodSeconds(60, 3600, Long.MAX_VALUE, false))
        assertEquals(3600, LimitDistributionPolicy.clampPeriodSeconds(Int.MAX_VALUE, 21600, 0, true))
        assertEquals(21600, LimitDistributionPolicy.clampPeriodSeconds(Int.MAX_VALUE, 21600, 0, false))
    }

    @Test fun distributionPreservesEverySecondWithinCapacity() {
        for (mode in listOf(LimitDistributionMode.SESSIONS, LimitDistributionMode.HOURLY)) {
            val periods = TimePeriod.values().filter { if (mode == LimitDistributionMode.HOURLY) it.isHourly() else it.isSession() }
                .map { TimePeriodLimit(it, limitSeconds = 0, enabled = true) }
            for (budget in listOf(1, 59, 60, 61, 3599, 3600, 21600)) {
                val result = LimitDistributionPolicy.distribute(periods, budget, mode)
                assertEquals(budget, result.sumOf { it.limitSeconds })
                org.junit.Assert.assertTrue(result.all { it.limitSeconds >= 0 })
            }
        }
    }

    @Test
    fun `decreasing daily limit redistributes enabled periods in selected mode`() {
        val morning = TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 3_600, enabled = true)
        val afternoon = TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 3_600, enabled = true)
        val disabledEvening = TimePeriodLimit(TimePeriod.EVENING, limitSeconds = 900, enabled = false)
        val hourly = TimePeriodLimit(TimePeriod.HOUR_9, limitSeconds = 1_200, enabled = true)
        val limits = listOf(morning, afternoon, disabledEvening, hourly)

        val updated = LimitDistributionPolicy.afterDailyLimitChange(
            limits = limits,
            previousDailyLimitSeconds = 7_200,
            newDailyLimitSeconds = 3_600,
            mode = LimitDistributionMode.SESSIONS
        )

        assertEquals(1_800, updated[0].limitSeconds)
        assertEquals(1_800, updated[1].limitSeconds)
        assertEquals(disabledEvening, updated[2])
        assertEquals(hourly, updated[3])
    }

    @Test
    fun `increasing daily limit preserves every period limit`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_200, enabled = true),
            TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 900, enabled = true)
        )

        val updated = LimitDistributionPolicy.afterDailyLimitChange(
            limits = limits,
            previousDailyLimitSeconds = 3_600,
            newDailyLimitSeconds = 7_200,
            mode = LimitDistributionMode.SESSIONS
        )

        assertSame(limits, updated)
    }

    @Test
    fun `unchanged daily limit preserves every period limit`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.HOUR_9, limitSeconds = 600, enabled = true)
        )

        val updated = LimitDistributionPolicy.afterDailyLimitChange(
            limits = limits,
            previousDailyLimitSeconds = 3_600,
            newDailyLimitSeconds = 3_600,
            mode = LimitDistributionMode.HOURLY
        )

        assertSame(limits, updated)
    }

    @Test
    fun `hourly distribution stays within sixty minutes and ignores session periods`() {
        val session = TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_500, enabled = true)
        val hourNine = TimePeriodLimit(TimePeriod.HOUR_9, limitSeconds = 300, enabled = true)
        val hourTen = TimePeriodLimit(TimePeriod.HOUR_10, limitSeconds = 300, enabled = true)

        val updated = LimitDistributionPolicy.distribute(
            limits = listOf(session, hourNine, hourTen),
            totalSeconds = 10_800,
            mode = LimitDistributionMode.HOURLY
        )

        assertEquals(session, updated[0])
        assertEquals(LimitConfigConstants.SECONDS_PER_HOUR, updated[1].limitSeconds)
        assertEquals(LimitConfigConstants.SECONDS_PER_HOUR, updated[2].limitSeconds)
    }

    @Test
    fun `full day mode never changes period configuration`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_200, enabled = true)
        )

        val updated = LimitDistributionPolicy.afterDailyLimitChange(
            limits = limits,
            previousDailyLimitSeconds = 3_600,
            newDailyLimitSeconds = 1_800,
            mode = LimitDistributionMode.FULL_DAY
        )

        assertSame(limits, updated)
    }

    @Test
    fun `removing the daily limit does not zero the period quotas`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_800, enabled = true),
            TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 900, enabled = true)
        )
        val updated = LimitDistributionPolicy.afterDailyLimitChange(limits, 3_600, 0, LimitDistributionMode.SESSIONS)
        assertSame(limits, updated)
    }

    @Test
    fun `without a daily limit a period quota can still be edited`() {
        assertEquals(1_800, LimitDistributionPolicy.clampPeriodSeconds(1_800, 0, 0, false))
        assertEquals(3_600, LimitDistributionPolicy.clampPeriodSeconds(Int.MAX_VALUE, 0, 0, true))
    }

    @Test
    fun `with no daily limit an enabled period without a quota gets a usable default`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 0, enabled = true),
            TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 900, enabled = true),
            TimePeriodLimit(TimePeriod.EVENING, limitSeconds = 0, enabled = false)
        )
        val result = LimitDistributionPolicy.distribute(limits, 0, LimitDistributionMode.SESSIONS)
        assertEquals(LimitDistributionPolicy.QUOTA_WITHOUT_DAILY_LIMIT_SECONDS, result[0].limitSeconds)
        assertEquals(900, result[1].limitSeconds)
        assertEquals(0, result[2].limitSeconds)
    }

    @Test
    fun `raising the daily limit gives what the hourly cap cuts off to hours with room`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.HOUR_9, limitSeconds = 3_000, enabled = true),
            TimePeriodLimit(TimePeriod.HOUR_10, limitSeconds = 600, enabled = true),
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_200, enabled = true)
        )
        val updated = LimitDistributionPolicy.afterDailyLimitChange(limits, 3_600, 7_200, LimitDistributionMode.HOURLY)
        assertEquals(LimitConfigConstants.SECONDS_PER_HOUR, updated[0].limitSeconds)
        assertEquals(LimitConfigConstants.SECONDS_PER_HOUR, updated[1].limitSeconds)
        assertEquals(limits[2], updated[2])
    }

    @Test
    fun `scaled hourly quotas use the whole new limit up to the hourly caps`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.HOUR_9, limitSeconds = 3_000, enabled = true),
            TimePeriodLimit(TimePeriod.HOUR_10, limitSeconds = 400, enabled = true),
            TimePeriodLimit(TimePeriod.HOUR_11, limitSeconds = 200, enabled = true)
        )
        for (newTotal in listOf(3_601, 5_000, 7_200, 9_000, 10_800, 14_400)) {
            val updated = LimitDistributionPolicy.afterDailyLimitChange(limits, 3_600, newTotal, LimitDistributionMode.HOURLY)
            assertEquals("new total $newTotal", minOf(newTotal, 3 * LimitConfigConstants.SECONDS_PER_HOUR), updated.sumOf { it.limitSeconds })
            org.junit.Assert.assertTrue(updated.all { it.limitSeconds in 0..LimitConfigConstants.SECONDS_PER_HOUR })
        }
    }

    @Test
    fun `scaled session quotas keep the rounding remainder`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_000, enabled = true),
            TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 1_300, enabled = true),
            TimePeriodLimit(TimePeriod.EVENING, limitSeconds = 1_300, enabled = true)
        )
        val updated = LimitDistributionPolicy.afterDailyLimitChange(limits, 3_600, 5_000, LimitDistributionMode.SESSIONS)
        assertEquals(5_000, updated.sumOf { it.limitSeconds })
        assertEquals(listOf(1_388, 1_807, 1_805), updated.map { it.limitSeconds })
    }

    @Test
    fun `going from no daily limit to a smaller positive one shares the quotas out again`() {
        val limits = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 1_800, enabled = true),
            TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 1_800, enabled = true)
        )
        val updated = LimitDistributionPolicy.afterDailyLimitChange(limits, 0, 900, LimitDistributionMode.SESSIONS)
        assertEquals(900, updated.sumOf { it.limitSeconds })
    }
}
