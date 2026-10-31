package com.oryvii.unscroll.util

import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.os.Build

/**
 * Reads usage events of only the requested types (and packages).
 *
 * On Android 15+ the filtering happens inside the system service, so it never builds, parcels
 * and hands over the thousands of unrelated events a day produces. Older versions fall back to
 * the unfiltered query and filter on our side; callers get the same events either way.
 */
internal object UsageEventSource {
    /** Package that device-level events (shutdown, startup) are reported under. */
    const val SYSTEM_PACKAGE = "android"

    // Callers only pass UsageEvents.Event constants; lint cannot check values inside an IntArray.
    @SuppressLint("WrongConstant")
    fun query(
        usageStatsManager: UsageStatsManager,
        startMs: Long,
        endMs: Long,
        eventTypes: IntArray,
        packageNames: Array<String>? = null,
        onEvent: (UsageEvents.Event) -> Unit
    ) {
        if (startMs >= endMs) return
        val events = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val query = UsageEventsQuery.Builder(startMs, endMs).setEventTypes(*eventTypes)
            if (packageNames != null) query.setPackageNames(*packageNames)
            usageStatsManager.queryEvents(query.build())
        } else {
            usageStatsManager.queryEvents(startMs, endMs)
        } ?: return

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType !in eventTypes) continue
            if (packageNames != null && event.packageName !in packageNames) continue
            onEvent(event)
        }
    }
}
