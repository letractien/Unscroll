package com.oryvii.unscroll.util

import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import org.junit.Assert.assertEquals
import org.junit.Test

/** Before 06:00 the running session cycle began yesterday: the night limit must not change at midnight. */
class EarlyMorningCycleTest {
    private val hourMs = 3_600_000L
    private val dayMs = 24 * hourMs
    private val startOfDay = 100 * dayMs
    private val sessions = listOf(TimePeriod.MORNING, TimePeriod.AFTERNOON, TimePeriod.EVENING, TimePeriod.NIGHT)

    private fun ranges(currentHour: Int, hourly: Boolean = false) = TimePeriodUtils.getPeriodRanges(
        if (hourly) TimePeriod.values().filter { it.isHourly() } else sessions,
        startOfDay, currentHour, hourly
    )

    @Test
    fun `before six the earlier periods are yesterday's and the night began yesterday evening`() {
        val r = ranges(currentHour = 2)
        assertEquals(startOfDay - dayMs + 6 * hourMs to startOfDay - dayMs + 12 * hourMs, r.getValue(TimePeriod.MORNING))
        assertEquals(startOfDay - dayMs + 18 * hourMs to startOfDay - dayMs + 22 * hourMs, r.getValue(TimePeriod.EVENING))
        assertEquals(startOfDay - dayMs + 22 * hourMs to startOfDay + 6 * hourMs, r.getValue(TimePeriod.NIGHT))
    }

    @Test
    fun `from six on everything belongs to today and the night ends tomorrow`() {
        val r = ranges(currentHour = 7)
        assertEquals(startOfDay + 6 * hourMs to startOfDay + 12 * hourMs, r.getValue(TimePeriod.MORNING))
        assertEquals(startOfDay + 22 * hourMs to startOfDay + dayMs + 6 * hourMs, r.getValue(TimePeriod.NIGHT))
    }

    @Test
    fun `hourly periods never shift`() {
        val r = ranges(currentHour = 2, hourly = true)
        assertEquals(startOfDay + 3 * hourMs to startOfDay + 4 * hourMs, r.getValue(TimePeriod.HOUR_3))
    }

    @Test
    fun `the periods feeding the night carry-over do not move at midnight`() {
        // 23:00 on day D and 02:00 on day D+1 are in the same session cycle: the morning, afternoon and
        // evening it carries over from are yesterday's both times, as absolute time ranges.
        val before = TimePeriodUtils.getPeriodRanges(sessions, startOfDay, 23, false)
        val after = TimePeriodUtils.getPeriodRanges(sessions, startOfDay + dayMs, 2, false)
        assertEquals(before, after)
    }

    @Test
    fun `an empty early morning map means yesterday's periods were unused, not future quota`() {
        val limits = listOf(TimePeriod.MORNING, TimePeriod.AFTERNOON, TimePeriod.EVENING).map {
            TimePeriodLimit(it, limitSeconds = 600, enabled = true, autoSkipIfNotUsed = false)
        }
        assertEquals(1800, TimePeriodUtils.calculateCarryOverFromUsageMap(TimePeriod.NIGHT, limits, emptyMap(), false))
    }

    @Test
    fun `carry-over resets on a disabled period, never goes negative and honours auto skip`() {
        val morning = TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 600, enabled = true, autoSkipIfNotUsed = false)
        val disabledAfternoon = TimePeriodLimit(TimePeriod.AFTERNOON, limitSeconds = 600, enabled = false, autoSkipIfNotUsed = false)
        assertEquals(
            0,
            TimePeriodUtils.calculateCarryOverFromUsageMap(TimePeriod.EVENING, listOf(morning, disabledAfternoon), emptyMap(), false)
        )
        assertEquals(
            0,
            TimePeriodUtils.calculateCarryOverFromUsageMap(TimePeriod.AFTERNOON, listOf(morning), mapOf(TimePeriod.MORNING to 900), false)
        )
        assertEquals(
            0,
            TimePeriodUtils.calculateCarryOverFromUsageMap(
                TimePeriod.AFTERNOON, listOf(morning.copy(autoSkipIfNotUsed = true)), mapOf(TimePeriod.MORNING to 100), false
            )
        )
    }
}
