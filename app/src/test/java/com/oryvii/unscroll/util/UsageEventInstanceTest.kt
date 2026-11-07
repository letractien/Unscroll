package com.oryvii.unscroll.util

import android.app.usage.UsageEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageEventInstanceTest {
    private fun resumed(activity: String, time: Long) = AppActivityEvent(activity, time, isResumed = true)
    private fun paused(activity: String, time: Long) = AppActivityEvent(activity, time, isResumed = false)
    private fun stopped(activity: String, time: Long) = AppActivityEvent(activity, time, isResumed = false, isStop = true)

    private fun usage(events: List<AppActivityEvent>, end: Long) =
        UsageEventAccumulator.overlapDurationMs(UsageEventAccumulator.foregroundIntervals(events, 0, end), 0, end)

    @Test
    fun `time in the second instance of an activity class is counted`() {
        // Instance 1 pauses, instance 2 of the same class resumes, then instance 1 is stopped.
        val events = listOf(
            resumed("Profile", 0),
            paused("Profile", 10),
            resumed("Profile", 10),
            stopped("Profile", 11),
            paused("Profile", 100)
        )
        assertEquals(100L, usage(events, 200))
    }

    @Test
    fun `a normal pause then stop is counted once`() {
        val events = listOf(resumed("Feed", 0), paused("Feed", 50), stopped("Feed", 51))
        assertEquals(50L, usage(events, 200))
    }

    @Test
    fun `a power cycle still ends a session that never logged a pause`() {
        val events = listOf(resumed("Feed", 0), AppActivityEvent(null, 30, isResumed = false))
        assertEquals(30L, usage(events, 200))
    }

    // --- mapping of raw events (system-package activities must not count as app usage) -------

    private val app = "app.example"

    @Test
    fun `system activities such as the share sheet are not time in the app`() {
        listOf(
            UsageEvents.Event.ACTIVITY_RESUMED,
            UsageEvents.Event.ACTIVITY_PAUSED,
            UsageEvents.Event.ACTIVITY_STOPPED
        ).forEach { type ->
            assertNull(TimePeriodUtils.toAppActivityEvent(app, "android", type, "ChooserActivity", 1L))
            assertNull(TimePeriodUtils.toAppActivityEvent(app, "other.app", type, "Main", 1L))
        }
    }

    @Test
    fun `the app's own events map and a stop is flagged`() {
        val resume = TimePeriodUtils.toAppActivityEvent(app, app, UsageEvents.Event.ACTIVITY_RESUMED, "Main", 5L)!!
        assertTrue(resume.isResumed)
        assertFalse(resume.isStop)
        val pause = TimePeriodUtils.toAppActivityEvent(app, app, UsageEvents.Event.ACTIVITY_PAUSED, "Main", 6L)!!
        assertFalse(pause.isResumed)
        assertFalse(pause.isStop)
        val stop = TimePeriodUtils.toAppActivityEvent(app, app, UsageEvents.Event.ACTIVITY_STOPPED, "Main", 7L)!!
        assertFalse(stop.isResumed)
        assertTrue(stop.isStop)
        assertEquals("Main", stop.activityId)
    }

    @Test
    fun `power cycle events from the system package end every session`() {
        listOf(UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP).forEach { type ->
            val event = TimePeriodUtils.toAppActivityEvent(app, "android", type, null, 9L)!!
            assertNull(event.activityId)
            assertFalse(event.isResumed)
            assertFalse(event.isStop)
        }
    }
}
