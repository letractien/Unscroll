package com.oryvii.unscroll.util

import android.content.Context
import android.os.SystemClock
import com.oryvii.unscroll.data.TimePeriod

/**
 * Reuses one [TimePeriodUtils.getBulkUsageStats] scan while it is fresh.
 *
 * Screens that show another app's usage refresh every few seconds, but while one of our own
 * screens is in front that usage cannot grow, so re-scanning the usage log each time only costs
 * battery. A new scan happens for another app, mode or period, after [maxAgeMs] (covers split
 * screen), or after [invalidate] (e.g. when the screen becomes visible again).
 */
internal class BulkUsageCache(private val maxAgeMs: Long = DEFAULT_MAX_AGE_MS) {
    private data class Key(val packageName: String, val hourly: Boolean, val period: TimePeriod)

    private var key: Key? = null
    private var value: Pair<Map<TimePeriod, Int>, Long>? = null
    private var takenAtElapsed = 0L

    @Synchronized
    fun get(
        context: Context,
        packageName: String,
        hourly: Boolean,
        period: TimePeriod,
        nowElapsed: Long = SystemClock.elapsedRealtime()
    ): Pair<Map<TimePeriod, Int>, Long> {
        val requested = Key(packageName, hourly, period)
        value?.let { cached ->
            if (requested == key && nowElapsed - takenAtElapsed < maxAgeMs) return cached
        }
        return TimePeriodUtils.getBulkUsageStats(context, packageName, hourly).also {
            key = requested
            value = it
            takenAtElapsed = nowElapsed
        }
    }

    @Synchronized
    fun invalidate() {
        value = null
    }

    private companion object {
        const val DEFAULT_MAX_AGE_MS = 60_000L
    }
}
