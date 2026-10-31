package com.oryvii.unscroll.ui.limitconfig

import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.TimePeriodLimit

internal object LimitDistributionPolicy {
    fun clampPeriodSeconds(requested: Int, dailySeconds: Int, otherAllocatedSeconds: Long, hourly: Boolean): Int {
        val available = (dailySeconds.toLong() - otherAllocatedSeconds.coerceAtLeast(0)).coerceAtLeast(0)
        val maximum = if (hourly) LimitConfigConstants.SECONDS_PER_HOUR
            else LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * 60
        return requested.coerceIn(0, minOf(available, maximum.toLong()).toInt())
    }

    fun afterDailyLimitChange(
        limits: List<TimePeriodLimit>,
        previousDailyLimitSeconds: Int,
        newDailyLimitSeconds: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        if (newDailyLimitSeconds >= previousDailyLimitSeconds) return limits
        return distribute(limits, newDailyLimitSeconds, mode)
    }

    fun distribute(
        limits: List<TimePeriodLimit>,
        totalSeconds: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        if (mode == LimitDistributionMode.FULL_DAY) return limits

        var remaining = totalSeconds.coerceAtLeast(0)
        var periodsLeft = limits.count { it.enabled && it.matchesMode(mode) }

        if (periodsLeft == 0) return limits

        return limits.map { limit ->
            if (!limit.enabled || !limit.matchesMode(mode)) {
                return@map limit
            }

            val requestedShare = remaining / periodsLeft
            val share = if (limit.period.isHourly()) {
                requestedShare.coerceAtMost(LimitConfigConstants.SECONDS_PER_HOUR)
            } else {
                requestedShare
            }
            remaining -= share
            periodsLeft--
            limit.copy(limitSeconds = share)
        }
    }

    private fun TimePeriodLimit.matchesMode(mode: LimitDistributionMode): Boolean {
        return when (mode) {
            LimitDistributionMode.SESSIONS -> period.isSession()
            LimitDistributionMode.HOURLY -> period.isHourly()
            LimitDistributionMode.FULL_DAY -> false
        }
    }
}
