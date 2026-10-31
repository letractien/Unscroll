package com.oryvii.unscroll.service

internal data class ObservedActivityEvent(
    val packageName: String,
    val activityId: String?,
    val timestampMs: Long,
    val isResumed: Boolean,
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
            } else {
                activeActivities.remove(key)
            }
        }
    }

    private fun activityKey(packageName: String, activityId: String?): String {
        return "$packageName/${activityId.orEmpty()}"
    }
}
