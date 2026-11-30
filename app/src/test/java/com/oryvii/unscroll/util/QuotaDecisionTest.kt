package com.oryvii.unscroll.util

import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.Session
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** The block decision is a pure function, so the rules of the day, the night and the quotas can be pinned. */
class QuotaDecisionTest {
    private val twoAm = 2 * 3600
    private val nineAm = 9 * 3600

    private fun limit(
        daily: Long = 0,
        days: List<Int> = emptyList(),
        periods: List<TimePeriodLimit> = emptyList(),
        sessions: List<Session> = emptyList(),
        mode: LimitDistributionMode = LimitDistributionMode.SESSIONS
    ) = AppLimit(
        packageName = "app", appName = "App", dailyLimitDuration = daily, enabledDays = days,
        timePeriodLimits = periods, restrictedSessions = sessions, distributionMode = mode, enabled = true
    )

    private fun night(seconds: Int) = TimePeriodLimit(TimePeriod.NIGHT, limitSeconds = seconds, enabled = true)
    private fun morning(seconds: Int) = TimePeriodLimit(TimePeriod.MORNING, limitSeconds = seconds, enabled = true)

    @Test
    fun `the night quota after midnight belongs to the day the night began`() {
        val thursdayNights = limit(days = listOf(Calendar.THURSDAY), periods = listOf(night(600)))
        // 02:00 on Friday is still Thursday night: enforced.
        assertEquals(
            LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED,
            QuotaPolicy.decide(thursdayNights, TimePeriod.NIGHT, Calendar.FRIDAY, twoAm, 0, 600, 0).blockReason
        )
        // 02:00 on Thursday is Wednesday night: not enabled.
        assertNull(QuotaPolicy.decide(thursdayNights, TimePeriod.NIGHT, Calendar.THURSDAY, twoAm, 0, 600, 0).blockReason)
    }

    @Test
    fun `the period blocks exactly when usage reaches quota plus carry-over`() {
        val l = limit(periods = listOf(morning(600)))
        assertNull(QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 599, 0).blockReason)
        assertEquals(
            LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 600, 0).blockReason
        )
        // Carried-over time extends the quota by exactly that much.
        assertNull(QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 659, 60).blockReason)
        assertEquals(
            LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 660, 60).blockReason
        )
    }

    @Test
    fun `the daily limit applies only on enabled days and zero means no daily limit`() {
        val weekdaysOnly = limit(daily = 60_000, days = listOf(Calendar.MONDAY))
        assertEquals(
            LimitConfigConstants.REASON_DAILY_LIMIT_REACHED,
            QuotaPolicy.decide(weekdaysOnly, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 60, 0, 0).blockReason
        )
        assertNull(QuotaPolicy.decide(weekdaysOnly, TimePeriod.MORNING, Calendar.SATURDAY, nineAm, 60, 0, 0).blockReason)
        assertNull(QuotaPolicy.decide(limit(daily = 0), TimePeriod.MORNING, Calendar.MONDAY, nineAm, 99_999, 0, 0).blockReason)
    }

    @Test
    fun `a restricted session wins over the quotas and is checked on its own days`() {
        val l = limit(daily = 3_600_000, sessions = listOf(Session(8 * 60, 10 * 60)))
        assertEquals(
            LimitConfigConstants.REASON_RESTRICTED_SESSION,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 0, 0).blockReason
        )
        assertNull(QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, 11 * 3600, 0, 0, 0).blockReason)
    }

    @Test
    fun `remaining time is the smaller of the daily and the period remaining`() {
        val l = limit(daily = 1_000_000, periods = listOf(morning(600)))
        // daily: 1000 - 100 = 900; period: 600 - 400 = 200
        assertEquals(200, QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 100, 400, 0).minRemainingSeconds)
        // nothing enforced at all
        assertEquals(Int.MAX_VALUE, QuotaPolicy.decide(limit(), TimePeriod.MORNING, Calendar.MONDAY, nineAm, 5, 5, 0).minRemainingSeconds)
    }

    @Test
    fun `full-day mode and disabled periods ignore the period quota`() {
        val periods = listOf(morning(60))
        assertNull(
            QuotaPolicy.decide(limit(periods = periods, mode = LimitDistributionMode.FULL_DAY), TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 600, 0).blockReason
        )
        val disabled = listOf(TimePeriodLimit(TimePeriod.MORNING, limitSeconds = 60, enabled = false))
        assertNull(QuotaPolicy.decide(limit(periods = disabled), TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 600, 0).blockReason)
    }

    @Test
    fun `yesterday decides only for the night and for sessions that began yesterday`() {
        val l = limit(days = listOf(Calendar.THURSDAY), periods = listOf(night(600)))
        assertTrue(QuotaPolicy.dayRules(l, TimePeriod.NIGHT, Calendar.FRIDAY, twoAm).appliesNow)
        assertFalse(QuotaPolicy.dayRules(l, TimePeriod.MORNING, Calendar.FRIDAY, nineAm).appliesNow)
        assertTrue(QuotaPolicy.dayRules(l, TimePeriod.MORNING, Calendar.THURSDAY, nineAm).appliesNow)
    }

    @Test
    fun `daily remaining counts when it is the smaller`() {
        val l = limit(daily = 300_000, periods = listOf(morning(600)))
        assertEquals(50, QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 250, 0, 0).minRemainingSeconds)
    }

    @Test
    fun `restricted session reason wins over exhausted quotas`() {
        val l = limit(daily = 60_000, periods = listOf(morning(60)), sessions = listOf(Session(8 * 60, 10 * 60)))
        assertEquals(
            LimitConfigConstants.REASON_RESTRICTED_SESSION,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 999, 999, 0).blockReason
        )
    }

    @Test
    fun `a wrapping session begun on an enabled day still applies after midnight`() {
        val l = limit(days = listOf(Calendar.THURSDAY), sessions = listOf(Session(23 * 60, 7 * 60)))
        assertTrue(QuotaPolicy.dayRules(l, TimePeriod.NIGHT, Calendar.FRIDAY, twoAm).appliesNow)
        assertTrue(QuotaPolicy.dayRules(l, TimePeriod.MORNING, Calendar.FRIDAY, 6 * 3600 + 60).appliesNow)
        assertEquals(
            LimitConfigConstants.REASON_RESTRICTED_SESSION,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.FRIDAY, 6 * 3600 + 60, 0, 0, 0).blockReason
        )
    }

    @Test
    fun `after midnight the daily ceiling follows today, not the night's day`() {
        val l = limit(daily = 60_000, days = listOf(Calendar.THURSDAY))
        assertNull(QuotaPolicy.decide(l, TimePeriod.NIGHT, Calendar.FRIDAY, twoAm, 999, 0, 0).blockReason)
    }

    @Test
    fun `carry-over extends the remaining time`() {
        val l = limit(periods = listOf(morning(600)))
        assertEquals(160, QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 500, 60).minRemainingSeconds)
    }

    @Test
    fun `bonus time earned by answering extends the daily limit by exactly that much`() {
        val l = limit(daily = 300_000)
        assertEquals(
            LimitConfigConstants.REASON_DAILY_LIMIT_REACHED,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 300, 0, 0).blockReason
        )
        val withBonus = { used: Int -> QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, used, 0, 0, bonusSeconds = 30) }
        assertNull(withBonus(329).blockReason)
        assertEquals(1, withBonus(329).minRemainingSeconds)
        assertEquals(LimitConfigConstants.REASON_DAILY_LIMIT_REACHED, withBonus(330).blockReason)
    }

    @Test
    fun `bonus time extends the period quota like carry-over`() {
        val l = limit(periods = listOf(morning(600)))
        assertEquals(
            LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 600, 0).blockReason
        )
        assertNull(QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 639, 0, bonusSeconds = 40).blockReason)
        assertEquals(
            LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 640, 0, bonusSeconds = 40).blockReason
        )
        // Carry-over and bonus add up.
        assertNull(QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 699, 60, bonusSeconds = 40).blockReason)
    }

    @Test
    fun `bonus time never creates a daily limit and never lifts a restricted session`() {
        // A limit with no daily ceiling stays without one.
        assertEquals(
            Int.MAX_VALUE,
            QuotaPolicy.decide(limit(), TimePeriod.MORNING, Calendar.MONDAY, nineAm, 5, 5, 0, bonusSeconds = 600).minRemainingSeconds
        )
        val l = limit(daily = 60_000, sessions = listOf(Session(8 * 60, 10 * 60)))
        assertEquals(
            LimitConfigConstants.REASON_RESTRICTED_SESSION,
            QuotaPolicy.decide(l, TimePeriod.MORNING, Calendar.MONDAY, nineAm, 0, 0, 0, bonusSeconds = 3_600).blockReason
        )
    }
}
