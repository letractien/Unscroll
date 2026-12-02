package com.oryvii.unscroll.data

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import androidx.room.ColumnInfo

@Immutable
@Entity(tableName = "app_limits")
data class AppLimit(
    @PrimaryKey val packageName: String,
    val appName: String,
    val dailyLimitDuration: Long, // in milliseconds
    val restrictedSessions: List<Session> = emptyList(),
    /** Days of week when limit applies. Calendar.SUNDAY=1 .. SATURDAY=7. Empty = all days. */
    val enabledDays: List<Int> = emptyList(),
    val enabled: Boolean = true,
    val timePeriodLimits: List<TimePeriodLimit> = emptyList(),
    val distributionMode: LimitDistributionMode = LimitDistributionMode.SESSIONS,
    /** Optional launcher app to open after this app reaches its limit. */
    val redirectPackageName: String? = null,
    @ColumnInfo(defaultValue = "0")
    val autoResumeDelayMs: Long = 0,
    val resumeAt: Long? = null,
    /** Local epoch day that [pauseCount] belongs to. */
    @ColumnInfo(defaultValue = "0")
    val pauseDay: Long = 0,
    /** Timed pauses started on [pauseDay]. */
    @ColumnInfo(defaultValue = "0")
    val pauseCount: Int = 0,
    val lastModified: Long = System.currentTimeMillis()
) {
    fun pausesUsedOn(day: Long): Int = if (pauseDay == day) pauseCount else 0

    /** Whether the limit applies on [dayOfWeek] (a Calendar.DAY_OF_WEEK value). */
    fun isEnabledOn(dayOfWeek: Int): Boolean = enabledDays.isEmpty() || dayOfWeek in enabledDays

    /**
     * Whether a restricted session blocks the app at [secondOfDay] on [dayOfWeek]. A session that wraps
     * midnight belongs to the day it started on: with "school nights" 22:00-06:00 enabled Sunday to
     * Thursday, 03:00 on Friday is still Thursday night and is blocked, while 03:00 on Sunday is the end
     * of Saturday night and is not.
     */
    fun isRestrictedAt(dayOfWeek: Int, secondOfDay: Int): Boolean = restrictedSessions.any { session ->
        session.containsSecond(secondOfDay) &&
            isEnabledOn(if (session.startedYesterday(secondOfDay)) previousDayOfWeek(dayOfWeek) else dayOfWeek)
    }

    /**
     * Validates the AppLimit data for security and data integrity
     * @return true if data is valid, false otherwise
     */
    fun isValid(): Boolean {
        if (autoResumeDelayMs != 0L && autoResumeDelayMs !in 60_000L..86_400_000L) return false
        if (resumeAt != null && (resumeAt < 0 || enabled)) return false
        if (pauseCount < 0) return false
        // Validate package name is not blank
        if (packageName.isBlank() || appName.isBlank()) return false

        // A redirect must point to a different, valid package.
        if (redirectPackageName != null &&
            (redirectPackageName.isBlank() || redirectPackageName == packageName)
        ) return false
        
        // Validate daily limit is non-negative and reasonable
        if (dailyLimitDuration < 0 || dailyLimitDuration > LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * 60_000L) {
            return false
        }
        
        // Validate enabled days are in valid range (1-7)
        if (enabledDays.any { it !in LimitConfigConstants.MIN_DAY_OF_WEEK..LimitConfigConstants.MAX_DAY_OF_WEEK }) {
            return false
        }
        
        // Validate restricted sessions have valid time ranges
        if (restrictedSessions.any { 
            !it.isValid()
        }) {
            return false
        }
        if (restrictedSessions.indices.any { i ->
                restrictedSessions.drop(i + 1).any { restrictedSessions[i].overlaps(it) }
            }) {
            return false
        }
        
        // Validate time period limits have non-negative values
        if (timePeriodLimits.map { it.period }.distinct().size != timePeriodLimits.size) return false
        if (timePeriodLimits.any { it.limitSeconds !in 0..LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * 60 }) {
            return false
        }
        if (timePeriodLimits.any {
                it.period.isHourly() && it.limitSeconds > LimitConfigConstants.SECONDS_PER_HOUR
            }
        ) {
            return false
        }
        
        // lastModified is not checked: it only orders the list, and a row saved while the clock was ahead
        // (before network time sync, or after a manual change) would otherwise become impossible to switch off.
        return true
    }
}

@Immutable
data class Session(
    val startTime: Int, // Minutes from midnight (e.g., 19*60 + 0 = 1140 for 19:00)
    val endTime: Int    // Minutes from midnight
) {
    fun isValid() = startTime in 0..1439 && endTime in 0..1440 && startTime != endTime

    private fun ranges(): List<Pair<Int, Int>> = if (endTime > startTime) {
        listOf(startTime to endTime)
    } else listOf(startTime to 1440, 0 to endTime)

    fun overlaps(other: Session): Boolean = ranges().any { a ->
        other.ranges().any { b -> maxOf(a.first, b.first) < minOf(a.second, b.second) }
    }

    fun containsSecond(second: Int): Boolean = ranges().any { (start, end) ->
        second >= start * 60 && second < end * 60
    }

    val wrapsMidnight: Boolean get() = endTime < startTime

    /** True when [second] lies in the after-midnight part of a session that began the previous evening. */
    fun startedYesterday(second: Int): Boolean = wrapsMidnight && second < endTime * 60
}

/** The Calendar.DAY_OF_WEEK value of the day before [dayOfWeek]. */
fun previousDayOfWeek(dayOfWeek: Int): Int =
    if (dayOfWeek == LimitConfigConstants.MIN_DAY_OF_WEEK) LimitConfigConstants.MAX_DAY_OF_WEEK else dayOfWeek - 1

enum class LimitDistributionMode {
    SESSIONS,
    HOURLY,
    FULL_DAY
}

enum class TimePeriod {
    // Session-based
    MORNING,    // 6:00 - 12:00
    AFTERNOON,  // 12:00 - 18:00
    EVENING,    // 18:00 - 22:00
    NIGHT,      // 22:00 - 6:00
    
    // Hour-based
    HOUR_0, HOUR_1, HOUR_2, HOUR_3, HOUR_4, HOUR_5,
    HOUR_6, HOUR_7, HOUR_8, HOUR_9, HOUR_10, HOUR_11,
    HOUR_12, HOUR_13, HOUR_14, HOUR_15, HOUR_16, HOUR_17,
    HOUR_18, HOUR_19, HOUR_20, HOUR_21, HOUR_22, HOUR_23;

    fun isHourly(): Boolean = ordinal >= HOUR_0.ordinal
    fun isSession(): Boolean = ordinal < HOUR_0.ordinal

    /** Hour index 0..23 for hourly periods, or -1 for session periods (O(1), zero allocation). */
    fun hourOfDay(): Int = if (isHourly()) ordinal - HOUR_0.ordinal else -1
}

@Immutable
data class TimePeriodLimit(
    val period: TimePeriod,
    val limitSeconds: Int = LimitConfigConstants.DEFAULT_PERIOD_LIMIT_MINUTES * 60,
    val enabled: Boolean = false,
    val autoSkipIfNotUsed: Boolean = true
)
