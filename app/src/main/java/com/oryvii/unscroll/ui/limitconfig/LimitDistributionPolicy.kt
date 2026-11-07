package com.oryvii.unscroll.ui.limitconfig

import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.TimePeriodLimit

internal object LimitDistributionPolicy {
    fun clampPeriodSeconds(requested: Int, dailySeconds: Int, otherAllocatedSeconds: Long, hourly: Boolean): Int {
        val maximum = if (hourly) LimitConfigConstants.SECONDS_PER_HOUR
            else LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * 60
        // A daily limit of 0 means "no daily limit": it is no ceiling for the period quotas.
        val available = if (dailySeconds <= 0) maximum.toLong()
            else (dailySeconds.toLong() - otherAllocatedSeconds.coerceAtLeast(0)).coerceAtLeast(0)
        return requested.coerceIn(0, minOf(available, maximum.toLong()).toInt())
    }

    /** Quota given to a period that is enabled while there is no daily limit to share out. */
    const val QUOTA_WITHOUT_DAILY_LIMIT_SECONDS = LimitConfigConstants.DEFAULT_DAILY_LIMIT_MINUTES * 60

    /** Largest quota one period may take, given the other periods' sum. No daily limit = no ceiling but the maximum. */
    fun periodCeilingSeconds(dailySeconds: Int, otherAllocatedSeconds: Long, hourly: Boolean): Int =
        clampPeriodSeconds(Int.MAX_VALUE, dailySeconds, otherAllocatedSeconds, hourly)

    fun afterDailyLimitChange(
        limits: List<TimePeriodLimit>,
        previousDailyLimitSeconds: Int,
        newDailyLimitSeconds: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        if (mode == LimitDistributionMode.FULL_DAY) return limits
        // Dragging the slider to 0 removes the daily limit; it must not turn every period into 0 seconds,
        // which the monitor enforces as "exhausted".
        if (newDailyLimitSeconds <= 0) return limits
        // Share out again only when the quotas no longer fit. Comparing with the previous limit is not enough:
        // 0 means "no daily limit", so going from 0 to a positive limit is a decrease in what is allowed.
        val allocated = limits.filter { it.enabled && it.matchesMode(mode) }.sumOf { it.limitSeconds.toLong() }
        if (allocated <= newDailyLimitSeconds) {
            // The quotas used the whole previous limit (the default split of a new app): raising the daily limit
            // raises them in the same proportions, or "2h a day" would still block after a few minutes per part.
            if (previousDailyLimitSeconds in 1 until newDailyLimitSeconds && allocated == previousDailyLimitSeconds.toLong()) {
                return scale(limits, newDailyLimitSeconds, previousDailyLimitSeconds, mode)
            }
            return limits
        }
        return distribute(limits, newDailyLimitSeconds, mode)
    }

    private fun scale(
        limits: List<TimePeriodLimit>,
        newTotal: Int,
        oldTotal: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        val scaled = limits.map { limit ->
            if (!limit.enabled || !limit.matchesMode(mode)) return@map limit
            val value = (limit.limitSeconds.toLong() * newTotal / oldTotal).toInt()
            limit.copy(limitSeconds = value.coerceAtMost(capOf(limit)))
        }.toMutableList()
        // Hand the rounding remainder, and whatever the hourly cap cut off, to the quotas that still have room,
        // largest first, never above the new total or the hourly cap.
        var remainder = newTotal.toLong() - scaled.filter { it.enabled && it.matchesMode(mode) }.sumOf { it.limitSeconds.toLong() }
        val order = scaled.indices
            .filter { scaled[it].enabled && scaled[it].matchesMode(mode) }
            .sortedByDescending { scaled[it].limitSeconds }
        for (index in order) {
            if (remainder <= 0) break
            val limit = scaled[index]
            val extra = minOf(remainder, (capOf(limit) - limit.limitSeconds).toLong()).toInt()
            if (extra > 0) {
                scaled[index] = limit.copy(limitSeconds = limit.limitSeconds + extra)
                remainder -= extra
            }
        }
        return scaled
    }

    private fun capOf(limit: TimePeriodLimit): Int =
        if (limit.period.isHourly()) LimitConfigConstants.SECONDS_PER_HOUR else Int.MAX_VALUE

    fun distribute(
        limits: List<TimePeriodLimit>,
        totalSeconds: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        if (mode == LimitDistributionMode.FULL_DAY) return limits

        // No daily limit means nothing to share out: 0 seconds per period would be enforced as "exhausted",
        // so a period that has no quota yet gets a usable default and the others keep theirs.
        if (totalSeconds <= 0) {
            return limits.map { limit ->
                if (limit.enabled && limit.matchesMode(mode) && limit.limitSeconds == 0) {
                    limit.copy(limitSeconds = minOf(
                        QUOTA_WITHOUT_DAILY_LIMIT_SECONDS,
                        if (limit.period.isHourly()) LimitConfigConstants.SECONDS_PER_HOUR else Int.MAX_VALUE
                    ))
                } else limit
            }
        }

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
