package com.oryvii.unscroll.util

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class QuotaPolicyTest {
    @Test fun dailyLimitBlocksAtExactThresholdAndZeroDisablesDailyCeiling() {
        assertEquals(1, QuotaPolicy.dailyRemaining(60, 59))
        assertEquals(0, QuotaPolicy.dailyRemaining(60, 60))
        assertEquals(-1, QuotaPolicy.dailyRemaining(60, 61))
        assertEquals(Int.MAX_VALUE, QuotaPolicy.dailyRemaining(0, 86400))
    }
    @Test fun zeroPeriodBlocksUnlessCarryOverRemains() {
        assertEquals(0, QuotaPolicy.periodRemaining(0, 0, 0))
        assertEquals(-1, QuotaPolicy.periodRemaining(0, 0, 1))
        assertEquals(29, QuotaPolicy.periodRemaining(0, 30, 1))
        assertEquals(0, QuotaPolicy.periodRemaining(75, 0, 75))
    }
    @Test fun midnightChangesDayEvenWithinNightPeriod() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Taipei")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 31, 23, 59, 59)
        }
        val before = QuotaPolicy.dayKey(cal)
        cal.add(Calendar.SECOND, 1)
        assertNotEquals(before, QuotaPolicy.dayKey(cal))
    }
}
