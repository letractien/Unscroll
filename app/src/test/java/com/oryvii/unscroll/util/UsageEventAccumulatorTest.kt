package com.oryvii.unscroll.util

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageEventAccumulatorTest {
    @Test
    fun `shutdown ends a session that never logged a pause`() {
        val events = listOf(
            AppActivityEvent("FeedActivity", 0L, isResumed = true),
            AppActivityEvent(null, 30_000L, isResumed = false),
            AppActivityEvent(null, 3_600_000L, isResumed = false)
        )

        val intervals = UsageEventAccumulator.foregroundIntervals(events, 0L, 7_200_000L)

        assertEquals(30_000L, UsageEventAccumulator.overlapDurationMs(intervals, 0L, 7_200_000L))
    }

    @Test
    fun `old activity stopping does not truncate newer activity session`() {
        val events = listOf(
            AppActivityEvent("FeedActivity", 0L, isResumed = true),
            AppActivityEvent("DetailActivity", 10_000L, isResumed = true),
            AppActivityEvent("FeedActivity", 20_000L, isResumed = false),
            AppActivityEvent("DetailActivity", 70_000L, isResumed = false)
        )

        val intervals = UsageEventAccumulator.foregroundIntervals(events, 0L, 100_000L)

        assertEquals(70_000L, UsageEventAccumulator.overlapDurationMs(intervals, 0L, 100_000L))
    }

    @Test
    fun `paused and stopped duplicates only close a session once`() {
        val events = listOf(
            AppActivityEvent("FeedActivity", 5_000L, isResumed = true),
            AppActivityEvent("FeedActivity", 25_000L, isResumed = false),
            AppActivityEvent("FeedActivity", 30_000L, isResumed = false)
        )

        val intervals = UsageEventAccumulator.foregroundIntervals(events, 0L, 100_000L)

        assertEquals(20_000L, UsageEventAccumulator.overlapDurationMs(intervals, 0L, 100_000L))
    }

    @Test
    fun `sessions are clipped to requested range`() {
        val events = listOf(
            AppActivityEvent("FeedActivity", 0L, isResumed = true),
            AppActivityEvent("FeedActivity", 90_000L, isResumed = false)
        )

        val intervals = UsageEventAccumulator.foregroundIntervals(events, 30_000L, 60_000L)

        assertEquals(30_000L, UsageEventAccumulator.overlapDurationMs(intervals, 30_000L, 60_000L))
    }
}
