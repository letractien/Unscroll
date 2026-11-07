package com.oryvii.unscroll.util

/** A normalized activity lifecycle event used by usage-time calculations. */
internal data class AppActivityEvent(
    val activityId: String?,
    val timestampMs: Long,
    val isResumed: Boolean,
    /** ACTIVITY_STOPPED. See [UsageEventAccumulator] for why a stop alone never ends a session. */
    val isStop: Boolean = false
)

internal data class ForegroundInterval(
    val startMs: Long,
    val endMs: Long
)

/**
 * Reconstructs the intervals where at least one activity from an app was resumed.
 *
 * Android can resume the next activity before sending STOPPED for the previous one.
 * Tracking the package with a single boolean therefore truncates sessions in apps
 * that contain multiple activities. This accumulator tracks each activity instead.
 *
 * Events carry no instance id, so two instances of the same activity class look identical. A live
 * instance logs PAUSED before its own STOPPED; a STOPPED that arrives while the class is resumed again
 * (PAUSED, RESUMED, STOPPED) belongs to the earlier instance and is ignored, otherwise the time spent in
 * the newer instance would be lost.
 */
internal object UsageEventAccumulator {
    private const val UNKNOWN_ACTIVITY = "<unknown>"

    fun foregroundIntervals(
        events: List<AppActivityEvent>,
        rangeStartMs: Long,
        rangeEndMs: Long
    ): List<ForegroundInterval> {
        if (rangeStartMs >= rangeEndMs) return emptyList()

        val activeActivities = mutableSetOf<String>()
        val intervals = mutableListOf<ForegroundInterval>()
        var foregroundStartedAt: Long? = null

        events.forEach { event ->
            val activityId = event.activityId?.takeIf(String::isNotBlank) ?: UNKNOWN_ACTIVITY

            if (event.isResumed) {
                if (activeActivities.isEmpty()) {
                    foregroundStartedAt = event.timestampMs
                }
                activeActivities += activityId
            } else if (event.isStop && activityId != UNKNOWN_ACTIVITY) {
                // Ignored on purpose: the same instance's PAUSED already ended this activity.
            } else {
                if (activityId == UNKNOWN_ACTIVITY) {
                    activeActivities.clear()
                } else {
                    activeActivities -= activityId
                }

                if (activeActivities.isEmpty()) {
                    foregroundStartedAt?.let { sessionStart ->
                        addClippedInterval(
                            intervals = intervals,
                            sessionStartMs = sessionStart,
                            sessionEndMs = event.timestampMs,
                            rangeStartMs = rangeStartMs,
                            rangeEndMs = rangeEndMs
                        )
                    }
                    foregroundStartedAt = null
                }
            }
        }

        if (activeActivities.isNotEmpty()) {
            foregroundStartedAt?.let { sessionStart ->
                addClippedInterval(
                    intervals = intervals,
                    sessionStartMs = sessionStart,
                    sessionEndMs = rangeEndMs,
                    rangeStartMs = rangeStartMs,
                    rangeEndMs = rangeEndMs
                )
            }
        }

        return intervals
    }

    fun overlapDurationMs(
        intervals: List<ForegroundInterval>,
        rangeStartMs: Long,
        rangeEndMs: Long
    ): Long {
        if (rangeStartMs >= rangeEndMs) return 0L
        return intervals.sumOf { interval ->
            val start = maxOf(interval.startMs, rangeStartMs)
            val end = minOf(interval.endMs, rangeEndMs)
            (end - start).coerceAtLeast(0L)
        }
    }

    private fun addClippedInterval(
        intervals: MutableList<ForegroundInterval>,
        sessionStartMs: Long,
        sessionEndMs: Long,
        rangeStartMs: Long,
        rangeEndMs: Long
    ) {
        val start = maxOf(sessionStartMs, rangeStartMs)
        val end = minOf(sessionEndMs, rangeEndMs)
        if (end > start) {
            intervals += ForegroundInterval(start, end)
        }
    }
}
