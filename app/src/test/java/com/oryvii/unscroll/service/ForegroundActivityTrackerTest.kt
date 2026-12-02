package com.oryvii.unscroll.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundActivityTrackerTest {
    @Test
    fun `power cycle clears an app that never logged a pause`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(
            listOf(
                event("social.app", "Feed", 1L, resumed = true),
                ObservedActivityEvent("android", null, 2L, isResumed = false, endsAllActivities = true)
            )
        )

        assertNull(tracker.foregroundPackage)
    }

    @Test
    fun `stopping old activity keeps newer activity from same app foreground`() {
        val tracker = ForegroundActivityTracker()

        tracker.observe(
            listOf(
                event("social.app", "Feed", 1L, resumed = true),
                event("social.app", "Detail", 2L, resumed = true),
                event("social.app", "Feed", 3L, resumed = false)
            )
        )

        assertEquals("social.app", tracker.foregroundPackage)
    }

    @Test
    fun `latest resumed app is foreground and closes independently`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(
            listOf(
                event("first.app", "Main", 1L, resumed = true),
                event("second.app", "Main", 2L, resumed = true)
            )
        )
        assertEquals("second.app", tracker.foregroundPackage)

        tracker.observe(listOf(event("second.app", "Main", 3L, resumed = false)))
        assertEquals("first.app", tracker.foregroundPackage)

        tracker.observe(listOf(event("first.app", "Main", 4L, resumed = false)))
        assertNull(tracker.foregroundPackage)
    }

    @Test
    fun `direct observeEvent matches list observe and prefers enforced app in split screen`() {
        val tracker = ForegroundActivityTracker()
        tracker.observeEvent("limited.app", "Feed", 10L, isResumed = true)
        tracker.observeEvent("other.app", "Main", 20L, isResumed = true)

        assertEquals("other.app", tracker.foregroundPackage)
        assertEquals("limited.app", tracker.foregroundPackage { it == "limited.app" })

        tracker.observeEvent("limited.app", "Feed", 30L, isResumed = false)
        assertEquals("other.app", tracker.foregroundPackage { it == "limited.app" })

        tracker.observeEvent("android", null, 40L, isResumed = false, endsAllActivities = true)
        assertNull(tracker.foregroundPackage { it == "limited.app" })
    }

    private fun event(
        packageName: String,
        activityId: String,
        timestampMs: Long,
        resumed: Boolean
    ) = ObservedActivityEvent(packageName, activityId, timestampMs, resumed)
}
