package com.oryvii.unscroll.service

internal data class ObservedActivityEvent(
    val packageName: String,
    val activityId: String?,
    val timestampMs: Long,
    val isResumed: Boolean,
    /**
     * ACTIVITY_STOPPED, as opposed to ACTIVITY_PAUSED. A live instance always logs its own pause before
     * its stop, so a stop for an activity that is resumed again belongs to an earlier instance of the
     * same class (the events carry no instance id) and must not end the newer one.
     */
    val isStop: Boolean = false,
    /** The device shut down or started up, so nothing is in the foreground any more. */
    val endsAllActivities: Boolean = false
)

/** Maintains foreground state without confusing one activity stopping with an app closing. */
internal class ForegroundActivityTracker {
    private data class ActiveActivity(
        val packageName: String,
        val resumedAtMs: Long
    )

    private val activeActivities = mutableMapOf<String, ActiveActivity>()

    val foregroundPackage: String?
        get() {
            var latest: ActiveActivity? = null
            for (activity in activeActivities.values) {
                if (latest == null || activity.resumedAtMs > latest.resumedAtMs) {
                    latest = activity
                }
            }
            return latest?.packageName
        }

    /**
     * The foreground package, but when several activities are resumed at once (split screen) one that
     * satisfies [preferred] wins over a more recently resumed one, so a limited app cannot hide next to
     * an unlimited one.
     */
    fun foregroundPackage(preferred: (String) -> Boolean): String? {
        var bestPreferred: ActiveActivity? = null
        var bestAny: ActiveActivity? = null
        for (activity in activeActivities.values) {
            if (bestAny == null || activity.resumedAtMs > bestAny.resumedAtMs) {
                bestAny = activity
            }
            if (preferred(activity.packageName) &&
                (bestPreferred == null || activity.resumedAtMs > bestPreferred.resumedAtMs)
            ) {
                bestPreferred = activity
            }
        }
        return (bestPreferred ?: bestAny)?.packageName
    }

    fun reset() {
        activeActivities.clear()
    }

    /** Processes one raw usage event directly without allocating a list or event wrapper per monitor tick. */
    fun observeEvent(
        packageName: String,
        activityId: String?,
        timestampMs: Long,
        isResumed: Boolean,
        isStop: Boolean = false,
        endsAllActivities: Boolean = false
    ) {
        when {
            endsAllActivities -> activeActivities.clear()
            isResumed -> activeActivities[activityKey(packageName, activityId)] = ActiveActivity(packageName, timestampMs)
            activityId.isNullOrBlank() -> activeActivities.entries.removeAll { it.value.packageName == packageName }
            !isStop -> activeActivities.remove(activityKey(packageName, activityId))
        }
    }

    fun observe(events: List<ObservedActivityEvent>) {
        for (event in events) {
            observeEvent(
                packageName = event.packageName,
                activityId = event.activityId,
                timestampMs = event.timestampMs,
                isResumed = event.isResumed,
                isStop = event.isStop,
                endsAllActivities = event.endsAllActivities
            )
        }
    }

    private fun activityKey(packageName: String, activityId: String?): String {
        return "$packageName/${activityId.orEmpty()}"
    }
}
