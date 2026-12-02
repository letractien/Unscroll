package com.oryvii.unscroll.util

import android.content.Context
import android.os.SystemClock
import com.oryvii.unscroll.data.TimePeriod

/**
 * Reuses [TimePeriodUtils.getBulkUsageStats] scans while they are fresh.
 *
 * Screens that show another app's usage refresh every few seconds, but while one of our own
 * screens is in front that usage cannot grow, so re-scanning the usage log each time only costs
 * battery. Keeping a small bounded map per (package, mode, period, day) also lets the dashboard
 * reuse the scans performed while ranking apps when the user switches between them.
 */
internal class BulkUsageCache(private val maxAgeMs: Long = DEFAULT_MAX_AGE_MS) {
    private data class Key(val packageName: String, val hourly: Boolean, val period: TimePeriod, val day: String)
    private data class Entry(val value: Pair<Map<TimePeriod, Int>, Long>, val takenAtElapsed: Long)

    private val entries = object : LinkedHashMap<Key, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(
        context: Context,
        packageName: String,
        hourly: Boolean,
        period: TimePeriod,
        nowElapsed: Long = SystemClock.elapsedRealtime()
    ): Pair<Map<TimePeriod, Int>, Long> = getOrLoad(
        packageName = packageName,
        hourly = hourly,
        period = period,
        day = QuotaPolicy.dayKey(java.util.Calendar.getInstance()),
        nowElapsed = nowElapsed
    ) {
        TimePeriodUtils.getBulkUsageStats(context, packageName, hourly)
    }

    @Synchronized
    internal fun getOrLoad(
        packageName: String,
        hourly: Boolean,
        period: TimePeriod,
        day: String,
        nowElapsed: Long,
        load: () -> Pair<Map<TimePeriod, Int>, Long>
    ): Pair<Map<TimePeriod, Int>, Long> {
        // The day (with its time zone) is part of the key: a screen left open across midnight must not keep
        // showing yesterday's total as today's.
        val requested = Key(packageName, hourly, period, day)
        entries[requested]?.let { cached ->
            if (nowElapsed - cached.takenAtElapsed < maxAgeMs) return cached.value
        }
        return load().also {
            entries[requested] = Entry(it, nowElapsed)
        }
    }

    @Synchronized
    fun put(
        packageName: String,
        hourly: Boolean,
        period: TimePeriod,
        value: Pair<Map<TimePeriod, Int>, Long>,
        nowElapsed: Long = SystemClock.elapsedRealtime(),
        day: String = QuotaPolicy.dayKey(java.util.Calendar.getInstance())
    ) {
        val key = Key(packageName, hourly, period, day)
        entries[key] = Entry(value, nowElapsed)
    }

    @Synchronized
    fun invalidate() {
        entries.clear()
    }

    private companion object {
        const val DEFAULT_MAX_AGE_MS = 10 * 60_000L
        const val MAX_ENTRIES = 32
    }
}
