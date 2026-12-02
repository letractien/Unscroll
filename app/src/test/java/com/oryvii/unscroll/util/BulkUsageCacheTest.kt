package com.oryvii.unscroll.util

import com.oryvii.unscroll.data.TimePeriod
import org.junit.Assert.assertEquals
import org.junit.Test

class BulkUsageCacheTest {
    @Test
    fun `seeded entries serve multiple apps without rescanning`() {
        val cache = BulkUsageCache(maxAgeMs = 60_000L)
        val appA = mapOf(TimePeriod.MORNING to 120) to 120_000L
        val appB = mapOf(TimePeriod.MORNING to 300) to 300_000L
        cache.put("com.a", hourly = false, period = TimePeriod.MORNING, value = appA, nowElapsed = 1_000L, day = "d1")
        cache.put("com.b", hourly = false, period = TimePeriod.MORNING, value = appB, nowElapsed = 1_000L, day = "d1")

        var loads = 0
        assertEquals(appA, cache.getOrLoad("com.a", false, TimePeriod.MORNING, "d1", 10_000L) { loads++; emptyMap<TimePeriod, Int>() to 0L })
        assertEquals(appB, cache.getOrLoad("com.b", false, TimePeriod.MORNING, "d1", 10_000L) { loads++; emptyMap<TimePeriod, Int>() to 0L })
        assertEquals(0, loads)
    }

    @Test
    fun `expires after maxAge, day change, or invalidate`() {
        val cache = BulkUsageCache(maxAgeMs = 10_000L)
        val initial = mapOf(TimePeriod.MORNING to 10) to 10_000L
        val refreshed = mapOf(TimePeriod.MORNING to 20) to 20_000L
        var loads = 0

        cache.put("com.a", false, TimePeriod.MORNING, initial, nowElapsed = 1_000L, day = "d1")
        // Expired by TTL
        assertEquals(refreshed, cache.getOrLoad("com.a", false, TimePeriod.MORNING, "d1", 11_000L) { loads++; refreshed })
        assertEquals(1, loads)
        // New day forces a reload even within TTL
        assertEquals(initial, cache.getOrLoad("com.a", false, TimePeriod.MORNING, "d2", 12_000L) { loads++; initial })
        assertEquals(2, loads)
        // Explicit invalidate drops all cached entries
        cache.invalidate()
        assertEquals(refreshed, cache.getOrLoad("com.a", false, TimePeriod.MORNING, "d2", 12_500L) { loads++; refreshed })
        assertEquals(3, loads)
    }

    @Test
    fun `evicts least recently used entry when capacity is exceeded`() {
        val cache = BulkUsageCache(maxAgeMs = 60_000L)
        val payload = mapOf(TimePeriod.MORNING to 1) to 1_000L
        for (i in 0 until 32) {
            cache.put("com.app.$i", false, TimePeriod.MORNING, payload, nowElapsed = 1_000L, day = "d1")
        }
        // Touch app 0 so app 1 becomes the eldest entry.
        var loads = 0
        cache.getOrLoad("com.app.0", false, TimePeriod.MORNING, "d1", 2_000L) { loads++; payload }
        assertEquals(0, loads)

        // Adding a 33rd entry evicts app 1, not app 0.
        cache.put("com.app.32", false, TimePeriod.MORNING, payload, nowElapsed = 2_000L, day = "d1")
        cache.getOrLoad("com.app.0", false, TimePeriod.MORNING, "d1", 3_000L) { loads++; payload }
        assertEquals(0, loads)
        cache.getOrLoad("com.app.1", false, TimePeriod.MORNING, "d1", 3_000L) { loads++; payload }
        assertEquals(1, loads)
    }
}
