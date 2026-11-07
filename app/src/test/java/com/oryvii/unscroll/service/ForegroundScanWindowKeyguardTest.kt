package com.oryvii.unscroll.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** The screen comes on at the lock screen: no app can be in front yet, so no 24-hour scan is needed. */
class ForegroundScanWindowKeyguardTest {
    private val day = 86_400_000L
    private fun window() = ForegroundScanWindow(deepLookbackMs = day, overlapMs = 2_000L)

    private fun windowAfterScreenOn(): ForegroundScanWindow {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        w.reset(deep = false, screenOffAtMs = 1_200_000L)
        return w
    }

    @Test
    fun `nothing found on the lock screen does not trigger a deep scan`() {
        val w = windowAfterScreenOn()
        w.onScanned(5_000_000L, foundApp = false, keyguardLocked = true)
        assertEquals(5_000_000L - 2_000L, w.startFor(5_001_000L))
        w.onScanned(5_001_000L, foundApp = false, keyguardLocked = true)
        assertEquals(5_001_000L - 2_000L, w.startFor(5_002_000L))
    }

    @Test
    fun `still nothing after the lock screen is gone falls back to one deep scan`() {
        val w = windowAfterScreenOn()
        w.onScanned(5_000_000L, foundApp = false, keyguardLocked = true)
        w.onScanned(6_000_000L, foundApp = false, keyguardLocked = false)
        assertEquals(6_001_000L - day, w.startFor(6_001_000L))
        // A deep scan that finds nothing does not repeat.
        w.onScanned(6_001_000L, foundApp = false, keyguardLocked = false)
        assertEquals(6_001_000L - 2_000L, w.startFor(6_002_000L))
        w.onScanned(6_002_000L, foundApp = false, keyguardLocked = false)
        assertEquals(6_002_000L - 2_000L, w.startFor(6_003_000L))
    }

    @Test
    fun `finding an app after unlock ends the wait without any deep scan`() {
        val w = windowAfterScreenOn()
        w.onScanned(5_000_000L, foundApp = false, keyguardLocked = true)
        w.onScanned(7_000_000L, foundApp = true, keyguardLocked = false)
        w.onScanned(7_001_000L, foundApp = false, keyguardLocked = false)
        assertEquals(7_001_000L - 2_000L, w.startFor(7_002_000L))
    }

    @Test
    fun `a deep reset in the middle of the wait forgets it`() {
        val w = windowAfterScreenOn()
        w.onScanned(5_000_000L, foundApp = false, keyguardLocked = true)
        w.reset(deep = true, screenOffAtMs = 0L)
        assertEquals(6_000_000L - day, w.startFor(6_000_000L))
        w.onScanned(6_000_000L, foundApp = false, keyguardLocked = false)
        assertEquals(6_000_000L - 2_000L, w.startFor(6_001_000L))
    }
}
