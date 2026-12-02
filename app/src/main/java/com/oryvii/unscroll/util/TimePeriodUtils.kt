package com.oryvii.unscroll.util

import android.annotation.SuppressLint
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import java.util.Calendar
import java.util.Locale
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/**
 * Utility class to manage auto-skip logic for time periods
 */
object TimePeriodUtils {
    private val SESSION_PERIODS: List<TimePeriod> = TimePeriod.entries.filter { it.isSession() }
    private val HOURLY_PERIODS: List<TimePeriod> = TimePeriod.entries.filter { it.isHourly() }
    private val HOURLY_BY_HOUR: Array<TimePeriod> = Array(24) { hour ->
        HOURLY_PERIODS.firstOrNull { it.name == "HOUR_$hour" } ?: TimePeriod.HOUR_0
    }
    private val SORTED_SESSION_PERIODS: List<TimePeriod> =
        SESSION_PERIODS.sortedBy { getTimePeriodRange(it).first }
    private val SORTED_HOURLY_PERIODS: List<TimePeriod> =
        HOURLY_PERIODS.sortedBy { getTimePeriodRange(it).first }

    /**
     * Get current TimePeriod based on current time
     */
    fun getCurrentTimePeriod(calendar: Calendar = Calendar.getInstance()): TimePeriod {
        val currentSecond = calendar.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR +
            calendar.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE +
            calendar.get(Calendar.SECOND)

        return when {
            currentSecond >= LimitConfigConstants.MORNING_START * LimitConfigConstants.SECONDS_PER_MINUTE &&
                currentSecond < LimitConfigConstants.MORNING_END * LimitConfigConstants.SECONDS_PER_MINUTE -> TimePeriod.MORNING

            currentSecond >= LimitConfigConstants.AFTERNOON_START * LimitConfigConstants.SECONDS_PER_MINUTE &&
                currentSecond < LimitConfigConstants.AFTERNOON_END * LimitConfigConstants.SECONDS_PER_MINUTE -> TimePeriod.AFTERNOON

            currentSecond >= LimitConfigConstants.EVENING_START * LimitConfigConstants.SECONDS_PER_MINUTE &&
                currentSecond < LimitConfigConstants.EVENING_END * LimitConfigConstants.SECONDS_PER_MINUTE -> TimePeriod.EVENING

            else -> TimePeriod.NIGHT
        }
    }

    /**
     * Get current hourly period based on current hour
     */
    fun getCurrentHourlyPeriod(calendar: Calendar = Calendar.getInstance()): TimePeriod {
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        return HOURLY_BY_HOUR.getOrElse(currentHour) { TimePeriod.HOUR_0 }
    }

    /**
     * Get current period based on mode (session or hourly)
     */
    fun getCurrentPeriodForMode(isHourlyMode: Boolean, calendar: Calendar = Calendar.getInstance()): TimePeriod {
        return if (isHourlyMode) {
            getCurrentHourlyPeriod(calendar)
        } else {
            getCurrentTimePeriod(calendar)
        }
    }
    
    /**
     * Get time range (minutes from midnight) for a TimePeriod
     */
    fun getTimePeriodRange(period: TimePeriod): Pair<Int, Int> {
        if (period.isHourly()) {
            val hour = try { period.name.removePrefix("HOUR_").toInt() } catch (e: Exception) { 0 }
            return Pair(hour * LimitConfigConstants.MINUTES_PER_HOUR, (hour + 1) * LimitConfigConstants.MINUTES_PER_HOUR)
        }
        return when (period) {
            TimePeriod.MORNING -> Pair(LimitConfigConstants.MORNING_START, LimitConfigConstants.MORNING_END)
            TimePeriod.AFTERNOON -> Pair(LimitConfigConstants.AFTERNOON_START, LimitConfigConstants.AFTERNOON_END)
            TimePeriod.EVENING -> Pair(LimitConfigConstants.EVENING_START, LimitConfigConstants.EVENING_END)
            TimePeriod.NIGHT -> Pair(LimitConfigConstants.NIGHT_START, LimitConfigConstants.NIGHT_END)
            else -> Pair(0, 0)
        }
    }
    
    /**
     * Check if a TimePeriod has passed
     */
    fun isPeriodPassed(period: TimePeriod): Boolean {
        val calendar = Calendar.getInstance()
        val currentSecond = calendar.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR + 
                           calendar.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE + 
                           calendar.get(Calendar.SECOND)
        
        if (period.isHourly()) {
            val hour = try { period.name.removePrefix("HOUR_").toInt() } catch (e: Exception) { 0 }
            val hourEndSeconds = (hour + 1) * LimitConfigConstants.SECONDS_PER_HOUR
            return currentSecond >= hourEndSeconds
        }

        return when (period) {
            TimePeriod.MORNING -> currentSecond >= LimitConfigConstants.MORNING_END * LimitConfigConstants.SECONDS_PER_MINUTE
            TimePeriod.AFTERNOON -> currentSecond >= LimitConfigConstants.AFTERNOON_END * LimitConfigConstants.SECONDS_PER_MINUTE
            TimePeriod.EVENING -> currentSecond >= LimitConfigConstants.EVENING_END * LimitConfigConstants.SECONDS_PER_MINUTE
            TimePeriod.NIGHT -> {
                // Night period wraps around midnight
                val nightEndSeconds = LimitConfigConstants.NIGHT_END * LimitConfigConstants.SECONDS_PER_MINUTE
                currentSecond >= nightEndSeconds && currentSecond < LimitConfigConstants.MORNING_END * LimitConfigConstants.SECONDS_PER_MINUTE
            }
            else -> false
        }
    }
    
    /**
     * Calculate usage time for a specific period
     * @param period Period to check
     * @param usageByPeriod Map of usage time by period
     * @return Usage time in this period (seconds)
     */
    fun getUsageForPeriod(
        period: TimePeriod,
        usageByPeriod: Map<TimePeriod, Long>
    ): Int {
        val usageMs = usageByPeriod[period] ?: 0L
        return (usageMs / 1000).toInt()
    }
    
    /**
     * Check if a period should be auto-skipped
     * @param periodLimit Period limit settings
     * @param usageInPeriod Usage time in this period (seconds)
     * @return true if should skip (not used and period has passed)
     */
    fun shouldAutoSkipPeriod(
        periodLimit: TimePeriodLimit,
        usageInPeriod: Int
    ): Boolean {
        // Auto-skip only if:
        // 1. Auto-skip feature is enabled
        // 2. Period has passed
        // 3. No usage in this period
        return periodLimit.autoSkipIfNotUsed && 
               isPeriodPassed(periodLimit.period) && 
               usageInPeriod == 0
    }
    

    
    
    /**
     * Get current period end time in seconds from midnight
     */
    fun getCurrentPeriodEndTime(isHourlyMode: Boolean = false): Int {
        val calendar = Calendar.getInstance()
        val currentSecond = calendar.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR + 
                           calendar.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE + 
                           calendar.get(Calendar.SECOND)
        
        if (isHourlyMode) {
            val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
            return (currentHour + 1) * LimitConfigConstants.SECONDS_PER_HOUR
        }
        
        return when {
            currentSecond >= LimitConfigConstants.MORNING_START * LimitConfigConstants.SECONDS_PER_MINUTE && 
            currentSecond < LimitConfigConstants.MORNING_END * LimitConfigConstants.SECONDS_PER_MINUTE -> 
                LimitConfigConstants.MORNING_END * LimitConfigConstants.SECONDS_PER_MINUTE
            
            currentSecond >= LimitConfigConstants.AFTERNOON_START * LimitConfigConstants.SECONDS_PER_MINUTE && 
            currentSecond < LimitConfigConstants.AFTERNOON_END * LimitConfigConstants.SECONDS_PER_MINUTE -> 
                LimitConfigConstants.AFTERNOON_END * LimitConfigConstants.SECONDS_PER_MINUTE
            
            currentSecond >= LimitConfigConstants.EVENING_START * LimitConfigConstants.SECONDS_PER_MINUTE && 
            currentSecond < LimitConfigConstants.EVENING_END * LimitConfigConstants.SECONDS_PER_MINUTE -> 
                LimitConfigConstants.EVENING_END * LimitConfigConstants.SECONDS_PER_MINUTE
            
            else -> {
                // Night period wraps around midnight
                // If we are in the early morning (before morning start), the period ends TODAY at 6:00
                if (currentSecond < LimitConfigConstants.MORNING_START * LimitConfigConstants.SECONDS_PER_MINUTE) {
                    LimitConfigConstants.NIGHT_END * LimitConfigConstants.SECONDS_PER_MINUTE
                } else {
                    // If we are in the late night (after night start), the period ends TOMORROW at 6:00
                    LimitConfigConstants.NIGHT_END * LimitConfigConstants.SECONDS_PER_MINUTE + LimitConfigConstants.SECONDS_PER_DAY
                }
            }
        }
    }
    
    /**
     * Get next enabled period and its start time
     * Returns Pair<TimePeriod?, Int> where Int is start time in seconds from midnight
     */
    fun getNextEnabledPeriod(
        periodLimits: List<TimePeriodLimit>,
        isHourlyMode: Boolean = false
    ): Pair<TimePeriodLimit?, Int> {
        val calendar = Calendar.getInstance()
        val currentSecond = calendar.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR + 
                           calendar.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE + 
                           calendar.get(Calendar.SECOND)
        
        val sortedPeriods = if (isHourlyMode) HOURLY_PERIODS else SESSION_PERIODS
        
        // Find next enabled period after current time
        for (period in sortedPeriods) {
            val periodLimit = periodLimits.find { it.period == period && it.enabled }
            if (periodLimit != null) {
                val (startMinutes, _) = getTimePeriodRange(period)
                val startSeconds = startMinutes * LimitConfigConstants.SECONDS_PER_MINUTE
                
                if (startSeconds > currentSecond) {
                    return Pair(periodLimit, startSeconds)
                }
            }
        }
        
        // If no period found after current time, return first enabled period (next day)
        for (period in sortedPeriods) {
            val periodLimit = periodLimits.find { it.period == period && it.enabled }
            if (periodLimit != null) {
                val (startMinutes, _) = getTimePeriodRange(period)
                return Pair(periodLimit, startMinutes * LimitConfigConstants.SECONDS_PER_MINUTE + LimitConfigConstants.SECONDS_PER_DAY) // Next day
            }
        }
        
        return Pair(null, 0)
    }

    /**
     * Format a duration in seconds using compact hour, minute, and second units.
     */
    fun formatDuration(totalSeconds: Int): String {
        val seconds = totalSeconds.coerceAtLeast(0)
        val hours = seconds / LimitConfigConstants.SECONDS_PER_HOUR
        val minutes = (seconds % LimitConfigConstants.SECONDS_PER_HOUR) / LimitConfigConstants.SECONDS_PER_MINUTE
        val secs = seconds % LimitConfigConstants.SECONDS_PER_MINUTE
        // Zero units add nothing but noise ("1h 0m 0s" -> "1h").
        return listOfNotNull(
            "${hours}h".takeIf { hours > 0 },
            "${minutes}m".takeIf { minutes > 0 },
            "${secs}s".takeIf { secs > 0 }
        ).joinToString(" ").ifEmpty { "0s" }
    }

    /**
     * The time range of every period in the cycle that is running. Before 06:00 the NIGHT period began
     * at 22:00 yesterday, so the other session periods are taken from yesterday too; today's morning,
     * afternoon and evening have not happened yet and would otherwise count as unused quota.
     */
    internal fun getPeriodRanges(
        periods: List<TimePeriod>,
        startOfDay: Long,
        currentHour: Int,
        isHourlyMode: Boolean
    ): Map<TimePeriod, Pair<Long, Long>> {
        val dayMs = LimitConfigConstants.SECONDS_PER_DAY * 1000L
        val previousCycle = !isHourlyMode && currentHour < LimitConfigConstants.MORNING_START / LimitConfigConstants.MINUTES_PER_HOUR
        return periods.associateWith { period ->
            val anchor = if (previousCycle && period != TimePeriod.NIGHT) startOfDay - dayMs else startOfDay
            getPeriodTimestampRange(period, anchor, currentHour)
        }
    }

    internal fun getPeriodTimestampRange(
        period: TimePeriod,
        startOfDay: Long,
        currentHour: Int
    ): Pair<Long, Long> {
        val (startMin, endMin) = getTimePeriodRange(period)
        val minuteMs = LimitConfigConstants.SECONDS_PER_MINUTE * 1000L
        val dayMs = LimitConfigConstants.SECONDS_PER_DAY * 1000L
        val isEarlyMorningNight = period == TimePeriod.NIGHT &&
            currentHour < LimitConfigConstants.MORNING_START / LimitConfigConstants.MINUTES_PER_HOUR
        val startTime = if (isEarlyMorningNight) {
            startOfDay - dayMs + startMin * minuteMs
        } else {
            startOfDay + startMin * minuteMs
        }
        var endTime = startOfDay + endMin * minuteMs
        if (endMin < startMin && !isEarlyMorningNight) {
            endTime += dayMs
        }
        return startTime to endTime
    }
    
    /**
     * Format time in seconds from midnight to HH:MM format
     */
    fun formatTimeFromSeconds(seconds: Int): String {
        val adjustedSeconds = seconds % LimitConfigConstants.SECONDS_PER_DAY // Handle next day times
        val hours = adjustedSeconds / LimitConfigConstants.SECONDS_PER_HOUR
        val minutes = (adjustedSeconds % LimitConfigConstants.SECONDS_PER_HOUR) / LimitConfigConstants.SECONDS_PER_MINUTE
        return String.format(Locale.getDefault(), "%02d:%02d", hours, minutes)
    }
    
    /**
     * Get time remaining in current period (in seconds)
     */
    fun getTimeRemainingInCurrentPeriod(isHourlyMode: Boolean = false): Int {
        val calendar = Calendar.getInstance()
        val currentSecond = calendar.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR + 
                           calendar.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE + 
                           calendar.get(Calendar.SECOND)
        
        val periodEndTime = getCurrentPeriodEndTime(isHourlyMode)
        return (periodEndTime - currentSecond).coerceAtLeast(0)
    }
    
    /**
     * Get display name for a period
     * For hourly periods, returns "HH:00 - HH:00" format
     * For session periods, returns the period name (Morning, Afternoon, etc.)
     */
    fun getPeriodDisplayName(period: TimePeriod): String {
        if (period.isHourly()) {
            val hour = try { 
                period.name.removePrefix("HOUR_").toInt() 
            } catch (e: Exception) { 
                0 
            }
            return String.format(Locale.getDefault(), "%02d:00 - %02d:00", hour, (hour + 1) % 24)
        }
        
        // For session periods, return the period name
        // This will be localized in the UI layer
        return period.name
    }
    
 

    /**
     * Version of calculateAccumulatedCarryOver that uses a pre-computed usage map for efficiency.
     *
     * [usageMap] must hold the usage of the cycle that is running (see [getPeriodRanges]); before 06:00
     * that cycle began yesterday, so the periods ahead of NIGHT are yesterday's and the carry-over does
     * not change at midnight.
     */
    fun calculateCarryOverFromUsageMap(
        currentPeriod: TimePeriod,
        periodLimits: List<TimePeriodLimit>,
        usageMap: Map<TimePeriod, Int>,
        isHourlyMode: Boolean
    ): Int {
        var accumulatedCarryOver = 0
        
        val sortedPeriods = if (isHourlyMode) SORTED_HOURLY_PERIODS else SORTED_SESSION_PERIODS
        
        for (period in sortedPeriods) {
            if (period == currentPeriod) break
            
            val periodLimit = periodLimits.find { it.period == period }
            if (periodLimit == null || !periodLimit.enabled) {
                accumulatedCarryOver = 0
                continue
            }
            
            val usageSeconds = usageMap[period] ?: 0
            val totalCapacity = periodLimit.limitSeconds + accumulatedCarryOver
            val remaining = (totalCapacity - usageSeconds).coerceAtLeast(0)
            
            if (periodLimit.autoSkipIfNotUsed) {
                accumulatedCarryOver = 0
            } else {
                accumulatedCarryOver = remaining
            }
        }
        
        return accumulatedCarryOver
    }

    /**
     * Batch calculation for all periods of the day to avoid multiple scans of UsageStatsManager.
     * Returns a Map of TimePeriod to usage in seconds, and the total usage for the day.
     */
    fun getBulkUsageStats(
        context: Context,
        packageName: String,
        isHourlyMode: Boolean
    ): Pair<Map<TimePeriod, Int>, Long> {
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) 
            as? UsageStatsManager ?: return Pair(emptyMap(), 0L)
            
        val now = System.currentTimeMillis()
        val currentHour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = calendar.timeInMillis
        
        // Define periods we care about
        val periods = if (isHourlyMode) HOURLY_PERIODS else SESSION_PERIODS
        val periodRanges = getPeriodRanges(periods, startOfDay, currentHour, isHourlyMode)

        val analysisStart = minOf(
            startOfDay,
            periodRanges.values.minOfOrNull { it.first } ?: startOfDay
        )
        val appEvents = queryAppActivityEvents(
            usageStatsManager = usageStatsManager,
            packageName = packageName,
            queryStartMs = analysisStart - LimitConfigConstants.USAGE_LOOKBACK_MS,
            queryEndMs = now
        )
        val foregroundIntervals = UsageEventAccumulator.foregroundIntervals(
            events = appEvents,
            rangeStartMs = analysisStart,
            rangeEndMs = now
        )

        val totalUsageTodayMs = UsageEventAccumulator.overlapDurationMs(
            intervals = foregroundIntervals,
            rangeStartMs = startOfDay,
            rangeEndMs = now
        )
        val usageMapSeconds = periodRanges.mapValues { (_, range) ->
            val usageMs = UsageEventAccumulator.overlapDurationMs(
                intervals = foregroundIntervals,
                rangeStartMs = range.first,
                rangeEndMs = minOf(range.second, now)
            )
            (usageMs / 1000L).toInt()
        }

        return Pair(usageMapSeconds, totalUsageTodayMs)
    }

    // Compile-time int constants; on Android 8-9 the system simply never emits the newer ones.
    @SuppressLint("InlinedApi")
    private val ACTIVITY_EVENT_TYPES = intArrayOf(
        UsageEvents.Event.ACTIVITY_RESUMED,
        UsageEvents.Event.ACTIVITY_PAUSED,
        UsageEvents.Event.ACTIVITY_STOPPED,
        UsageEvents.Event.DEVICE_SHUTDOWN,
        UsageEvents.Event.DEVICE_STARTUP
    )

    private fun queryAppActivityEvents(
        usageStatsManager: UsageStatsManager,
        packageName: String,
        queryStartMs: Long,
        queryEndMs: Long
    ): List<AppActivityEvent> {
        val result = mutableListOf<AppActivityEvent>()
        UsageEventSource.query(
            usageStatsManager,
            queryStartMs,
            queryEndMs,
            ACTIVITY_EVENT_TYPES,
            arrayOf(packageName, UsageEventSource.SYSTEM_PACKAGE)
        ) { event ->
            toAppActivityEvent(packageName, event.packageName, event.eventType, event.className, event.timeStamp)
                ?.let { result += it }
        }
        return result
    }

    /**
     * Maps a raw usage event to an accumulator event, or null when it is not about [packageName].
     * The query also names the system package so power-cycle events arrive, but system activities
     * (the share sheet, "open with") are not time spent in the app and must not count as its usage.
     */
    // Compile-time int constants; on Android 8-9 the system simply never emits the newer ones.
    @SuppressLint("InlinedApi")
    internal fun toAppActivityEvent(
        packageName: String,
        eventPackage: String?,
        eventType: Int,
        className: String?,
        timestampMs: Long
    ): AppActivityEvent? {
        val powerCycle = eventType == UsageEvents.Event.DEVICE_SHUTDOWN || eventType == UsageEvents.Event.DEVICE_STARTUP
        if (!powerCycle && eventPackage != packageName) return null
        return when (eventType) {
            UsageEvents.Event.ACTIVITY_RESUMED ->
                AppActivityEvent(activityId = className, timestampMs = timestampMs, isResumed = true)
            UsageEvents.Event.ACTIVITY_PAUSED ->
                AppActivityEvent(activityId = className, timestampMs = timestampMs, isResumed = false)
            UsageEvents.Event.ACTIVITY_STOPPED ->
                AppActivityEvent(activityId = className, timestampMs = timestampMs, isResumed = false, isStop = true)
            // A power cycle ends every session, even when the app never logged a pause.
            else -> AppActivityEvent(activityId = null, timestampMs = timestampMs, isResumed = false)
        }
    }
}
