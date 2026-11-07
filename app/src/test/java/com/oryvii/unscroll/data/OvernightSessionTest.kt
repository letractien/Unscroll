package com.oryvii.unscroll.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** A session that wraps midnight belongs to the day it started on. */
class OvernightSessionTest {
    private val hour = 3600

    // "School nights": 22:00 to 06:00, applied Sunday to Thursday.
    private val schoolNights = AppLimit(
        packageName = "app.example",
        appName = "Example",
        dailyLimitDuration = 0,
        restrictedSessions = listOf(Session(22 * 60, 6 * 60)),
        enabledDays = listOf(Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY)
    )

    @Test
    fun `the evening part counts on the day it is on`() {
        assertTrue(schoolNights.isRestrictedAt(Calendar.SUNDAY, 23 * hour))
        assertTrue(schoolNights.isRestrictedAt(Calendar.THURSDAY, 22 * hour))
        assertFalse(schoolNights.isRestrictedAt(Calendar.FRIDAY, 23 * hour))
        assertFalse(schoolNights.isRestrictedAt(Calendar.SATURDAY, 23 * hour))
    }

    @Test
    fun `the part after midnight counts on the day the night began`() {
        assertTrue(schoolNights.isRestrictedAt(Calendar.MONDAY, 3 * hour)) // Sunday night
        assertTrue(schoolNights.isRestrictedAt(Calendar.FRIDAY, 3 * hour)) // Thursday night: still a school night
        assertFalse(schoolNights.isRestrictedAt(Calendar.SATURDAY, 3 * hour)) // Friday night
        assertFalse(schoolNights.isRestrictedAt(Calendar.SUNDAY, 3 * hour)) // Saturday night: the end of the weekend
    }

    @Test
    fun `outside the session nothing is restricted`() {
        assertFalse(schoolNights.isRestrictedAt(Calendar.MONDAY, 12 * hour))
        assertFalse(schoolNights.isRestrictedAt(Calendar.MONDAY, 6 * hour))
    }

    @Test
    fun `a session that does not wrap midnight uses the day it is on`() {
        val limit = schoolNights.copy(restrictedSessions = listOf(Session(9 * 60, 17 * 60)))
        assertTrue(limit.isRestrictedAt(Calendar.MONDAY, 10 * hour))
        assertFalse(limit.isRestrictedAt(Calendar.SATURDAY, 10 * hour))
    }

    @Test
    fun `no enabled days means every day`() {
        val everyDay = schoolNights.copy(enabledDays = emptyList())
        assertTrue(everyDay.isEnabledOn(Calendar.SATURDAY))
        assertTrue(everyDay.isRestrictedAt(Calendar.SUNDAY, 3 * hour))
    }

    @Test
    fun `previous day of week wraps around the week`() {
        assertEquals(Calendar.SATURDAY, previousDayOfWeek(Calendar.SUNDAY))
        assertEquals(Calendar.SUNDAY, previousDayOfWeek(Calendar.MONDAY))
        assertEquals(Calendar.FRIDAY, previousDayOfWeek(Calendar.SATURDAY))
    }

    @Test
    fun `only a wrapping session started yesterday after midnight`() {
        val night = Session(22 * 60, 6 * 60)
        assertTrue(night.wrapsMidnight)
        assertTrue(night.startedYesterday(3 * hour))
        assertFalse(night.startedYesterday(23 * hour))
        val day = Session(9 * 60, 17 * 60)
        assertFalse(day.wrapsMidnight)
        assertFalse(day.startedYesterday(10 * hour))
        assertFalse(Session(1380, 1440).wrapsMidnight)
    }
}
