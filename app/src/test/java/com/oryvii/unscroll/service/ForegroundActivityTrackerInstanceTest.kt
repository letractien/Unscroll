package com.oryvii.unscroll.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Usage events carry no instance id, so two instances of one activity class look identical. */
class ForegroundActivityTrackerInstanceTest {
    private fun resumed(app: String, activity: String, time: Long) =
        ObservedActivityEvent(app, activity, time, isResumed = true)

    private fun paused(app: String, activity: String, time: Long) =
        ObservedActivityEvent(app, activity, time, isResumed = false)

    private fun stopped(app: String, activity: String, time: Long) =
        ObservedActivityEvent(app, activity, time, isResumed = false, isStop = true)

    @Test
    fun `a stop from an earlier instance of the same class does not end the newer instance`() {
        val tracker = ForegroundActivityTracker()
        // Opening a profile from a profile: instance 2 resumes before instance 1 is stopped.
        tracker.observe(
            listOf(
                resumed("social.app", "Profile", 1L),
                paused("social.app", "Profile", 2L),
                resumed("social.app", "Profile", 3L),
                stopped("social.app", "Profile", 4L)
            )
        )

        assertEquals("social.app", tracker.foregroundPackage)
    }

    @Test
    fun `the newer instance still ends on its own pause`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(
            listOf(
                resumed("social.app", "Profile", 1L),
                paused("social.app", "Profile", 2L),
                resumed("social.app", "Profile", 3L),
                stopped("social.app", "Profile", 4L),
                paused("social.app", "Profile", 5L)
            )
        )

        assertNull(tracker.foregroundPackage)
    }

    @Test
    fun `a normal pause then stop leaves nothing in front`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(
            listOf(
                resumed("social.app", "Feed", 1L),
                paused("social.app", "Feed", 2L),
                stopped("social.app", "Feed", 3L)
            )
        )

        assertNull(tracker.foregroundPackage)
    }

    @Test
    fun `a limited app wins over a newer unlimited app when both are resumed`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(listOf(resumed("limited.app", "Main", 1L), resumed("other.app", "Main", 2L)))

        assertEquals("other.app", tracker.foregroundPackage)
        assertEquals("limited.app", tracker.foregroundPackage { it == "limited.app" })
        assertEquals("other.app", tracker.foregroundPackage { false })
    }

    @Test
    fun `preferring an app that is not in front changes nothing`() {
        val tracker = ForegroundActivityTracker()
        tracker.observe(listOf(resumed("other.app", "Main", 1L)))

        assertEquals("other.app", tracker.foregroundPackage { it == "limited.app" })
    }
}
