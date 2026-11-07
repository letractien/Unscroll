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
        get() = activeActivities.values.maxByOrNull { it.resumedAtMs }?.packageName

    /**
     * The foreground package, but when several activities are resumed at once (split screen) one that
     * satisfies [preferred] wins over a more recently resumed one, so a limited app cannot hide next to
     * an unlimited one.
     */
    fun foregroundPackage(preferred: (String) -> Boolean): String? =
        activeActivities.values.filter { preferred(it.packageName) }.maxByOrNull { it.resumedAtMs }?.packageName
            ?: foregroundPackage

    fun reset() {
        activeActivities.clear()
    }

    fun observe(events: List<ObservedActivityEvent>) {
        events.forEach { event ->
            val key = activityKey(event.packageName, event.activityId)
            if (event.endsAllActivities) {
                activeActivities.clear()
            } else if (event.isResumed) {
                activeActivities[key] = ActiveActivity(event.packageName, event.timestampMs)
            } else if (event.activityId.isNullOrBlank()) {
                activeActivities.entries.removeAll { it.value.packageName == event.packageName }
            } else if (!event.isStop) {
                activeActivities.remove(key)
            }
        }
    }

    private fun activityKey(packageName: String, activityId: String?): String {
        return "$packageName/${activityId.orEmpty()}"
    }
}
