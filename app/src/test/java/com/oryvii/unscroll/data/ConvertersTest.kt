package com.oryvii.unscroll.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun missingFieldsKeepKotlinDefaults() {
        val limits = converters.toTimePeriodLimitList("""[{"period":"EVENING","limitSeconds":600}]""")

        assertEquals(TimePeriod.EVENING, limits.single().period)
        assertEquals(600, limits.single().limitSeconds)
        assertFalse(limits.single().enabled)
        assertTrue(limits.single().autoSkipIfNotUsed)
    }

    @Test
    fun timePeriodLimitsRoundTrip() {
        val original = listOf(
            TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 300, enabled = true, autoSkipIfNotUsed = false),
            TimePeriodLimit(TimePeriod.HOUR_5)
        )

        assertEquals(original, converters.toTimePeriodLimitList(converters.fromTimePeriodLimitList(original)))
    }
}
