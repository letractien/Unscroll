package com.oryvii.unscroll.util

import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.previousDayOfWeek
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import java.util.Calendar

/** Outcome of evaluating a limited app's quotas at one instant. */
data class QuotaDecision(
    val blockReason: String?,
    val minRemainingSeconds: Int,
    val usageInPeriodSeconds: Int,
    val periodLimitSeconds: Int,
    /** 0..1: how much of the constraint with the least time left is used (1 when blocked). */
    val progress: Float = 0f
)

/**
 * Which of a limit's rules apply right now. The night period and sessions that wrap midnight belong to the day
 * they began on, so early in the morning the previous day's setting decides.
 */
data class DayRules(
    val enabledToday: Boolean,
    val periodDayEnabled: Boolean,
    /** false when neither today nor (for the night period / wrapping sessions) yesterday is enabled. */
    val appliesNow: Boolean
)

object QuotaPolicy {
    fun dayRules(limit: AppLimit, currentPeriod: TimePeriod, dayOfWeek: Int, secondOfDay: Int): DayRules {
        val hourly = limit.distributionMode == LimitDistributionMode.HOURLY
        val enabledToday = limit.isEnabledOn(dayOfWeek)
        val enabledYesterday = limit.isEnabledOn(previousDayOfWeek(dayOfWeek))
        val nightCarriesOver = !hourly && currentPeriod == TimePeriod.NIGHT &&
            secondOfDay < LimitConfigConstants.MORNING_START * LimitConfigConstants.SECONDS_PER_MINUTE
        val yesterdayStillMatters = enabledYesterday &&
            (nightCarriesOver || limit.restrictedSessions.any { it.startedYesterday(secondOfDay) })
        return DayRules(
            enabledToday = enabledToday,
            periodDayEnabled = if (nightCarriesOver) enabledYesterday else enabledToday,
            appliesNow = enabledToday || yesterdayStillMatters
        )
    }

    /**
     * Whether the app must be blocked now, and how close it is to that. Pure: all time inputs are arguments.
     * [bonusSeconds] is time the learner earned today by answering questions: it adds to the daily limit (when
     * there is one) and to the period quota, and never lifts a restricted session.
     */
    fun decide(
        limit: AppLimit,
        currentPeriod: TimePeriod,
        dayOfWeek: Int,
        secondOfDay: Int,
        totalTodaySeconds: Int,
        usageInPeriodSeconds: Int,
        carryOverSeconds: Int,
        bonusSeconds: Int = 0
    ): QuotaDecision {
        val rules = dayRules(limit, currentPeriod, dayOfWeek, secondOfDay)
        val baseDailySeconds = (limit.dailyLimitDuration / 1000).toInt()
        val dailyLimitSeconds = if (baseDailySeconds > 0) baseDailySeconds + bonusSeconds else baseDailySeconds
        val periodExtraSeconds = carryOverSeconds + bonusSeconds
        val periodLimit = limit.timePeriodLimits.find { it.period == currentPeriod }

        var blockReason: String? = null
        var minRemaining = Int.MAX_VALUE
        var progress = 0f

        if (rules.enabledToday && dailyLimitSeconds > 0) {
            val remainingDaily = dailyRemaining(dailyLimitSeconds, totalTodaySeconds)
            if (remainingDaily < minRemaining) progress = totalTodaySeconds.toFloat() / dailyLimitSeconds
            minRemaining = minOf(minRemaining, remainingDaily)
            if (remainingDaily <= 0) blockReason = LimitConfigConstants.REASON_DAILY_LIMIT_REACHED
        }

        if (rules.periodDayEnabled && limit.distributionMode != LimitDistributionMode.FULL_DAY &&
            periodLimit != null && periodLimit.enabled
        ) {
            val remainingPeriod = periodRemaining(periodLimit.limitSeconds, periodExtraSeconds, usageInPeriodSeconds)
            val quota = periodLimit.limitSeconds + periodExtraSeconds
            if (remainingPeriod < minRemaining) progress = if (quota > 0) usageInPeriodSeconds.toFloat() / quota else 1f
            minRemaining = minOf(minRemaining, remainingPeriod)
            if (usageInPeriodSeconds >= quota) {
                blockReason = LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED
            }
        }

        if (limit.isRestrictedAt(dayOfWeek, secondOfDay)) {
            blockReason = LimitConfigConstants.REASON_RESTRICTED_SESSION
        }
        return QuotaDecision(
            blockReason, minRemaining, usageInPeriodSeconds, periodLimit?.limitSeconds ?: 0,
            progress = if (blockReason != null) 1f else progress.coerceIn(0f, 1f)
        )
    }

    /** Zero preserves the existing schedule-only setting: no daily ceiling. */
    fun dailyRemaining(limitSeconds: Int, usedSeconds: Int): Int =
        if (limitSeconds <= 0) Int.MAX_VALUE else limitSeconds - usedSeconds

    /** An enabled period with zero capacity is exhausted immediately. */
    fun periodRemaining(limitSeconds: Int, carryOverSeconds: Int, usedSeconds: Int): Int =
        limitSeconds + carryOverSeconds - usedSeconds

    fun dayKey(calendar: Calendar): String =
        "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.DAY_OF_YEAR)}-${calendar.timeZone.id}"
}
