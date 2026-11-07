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

    @Test
    fun garbageOrWrongShapedJsonReadsAsAnEmptyList() {
        listOf("not json", "{\"a\":1}", "[1.5, \"x\"]", "", "null").forEach { bad ->
            assertTrue("sessions: $bad", converters.toSessionList(bad).isEmpty())
            assertTrue("days: $bad", converters.toIntList(bad).isEmpty())
            assertTrue("limits: $bad", converters.toTimePeriodLimitList(bad).isEmpty())
        }
    }

    @Test
    fun nullElementsAndUnknownPeriodsAreDropped() {
        assertEquals(listOf(1, 3), converters.toIntList("[1, null, 3]"))
        assertEquals(1, converters.toSessionList("[null, {\"startTime\":60,\"endTime\":120}]").size)
        val limits = converters.toTimePeriodLimitList(
            """[{"period":"LATE_NIGHT","limitSeconds":60},null,{"period":"EVENING","limitSeconds":600}]"""
        )
        assertEquals(listOf(TimePeriod.EVENING), limits.map { it.period })
    }

    @Test
    fun invalidSessionsDuplicatePeriodsAndUnknownModesAreRepaired() {
        assertTrue(converters.toSessionList("""[{"startTime":60,"endTime":60},{"startTime":-5,"endTime":10}]""").isEmpty())
        assertEquals(
            1,
            converters.toTimePeriodLimitList(
                """[{"period":"EVENING","limitSeconds":60},{"period":"EVENING","limitSeconds":120}]"""
            ).size
        )
        assertEquals(LimitDistributionMode.SESSIONS, converters.toDistributionMode("WEEKLY"))
        assertEquals(LimitDistributionMode.HOURLY, converters.toDistributionMode("HOURLY"))
    }
}
