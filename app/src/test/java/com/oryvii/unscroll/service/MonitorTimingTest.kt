package com.oryvii.unscroll.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class MonitorTimingTest {
    @Test fun quotaChecksConvergeToDeadline() {
        assertEquals(37_500L, MonitorTiming.quotaDelayMs(75))
        assertEquals(15_000L, MonitorTiming.quotaDelayMs(30))
        assertEquals(5_500L, MonitorTiming.quotaDelayMs(11))
        assertEquals(500L, MonitorTiming.quotaDelayMs(10))
        assertEquals(500L, MonitorTiming.quotaDelayMs(0))
    }

    @Test fun rewardLedgerChecksSlowDownOnlyWhenTheBalanceAllowsIt() {
        assertEquals(30_000L, MonitorTiming.rewardSettleIntervalMs(inTarget = false, remainingMs = 700))
        assertEquals(5_000L, MonitorTiming.rewardSettleIntervalMs(inTarget = true, remainingMs = 60_000))
        assertEquals(700L, MonitorTiming.rewardSettleIntervalMs(inTarget = true, remainingMs = 700))
        assertEquals(5_000L, MonitorTiming.rewardSettleIntervalMs(inTarget = true, remainingMs = 0))
    }

    @Test fun rewardSettlesOnTargetEntryAtTheDeadlineAndAfterClockRollback() {
        assertTrue(MonitorTiming.rewardSettleDue(true, true, 60_000, 100))
        assertFalse(MonitorTiming.rewardSettleDue(true, false, 60_000, 1_000))
        assertTrue(MonitorTiming.rewardSettleDue(true, false, 60_000, 5_000))
        assertFalse(MonitorTiming.rewardSettleDue(true, false, 700, 699))
        assertTrue(MonitorTiming.rewardSettleDue(true, false, 700, 700))
        assertTrue(MonitorTiming.rewardSettleDue(true, false, 60_000, -1))
        assertFalse(MonitorTiming.rewardSettleDue(false, true, 60_000, 5_000))
    }
}
