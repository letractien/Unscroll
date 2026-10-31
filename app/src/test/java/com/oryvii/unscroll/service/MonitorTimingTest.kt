package com.oryvii.unscroll.service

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
}
