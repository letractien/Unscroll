package com.oryvii.unscroll.service

import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundScanWindowTest {
    private val day = 86_400_000L
    private fun window() = ForegroundScanWindow(deepLookbackMs = day, overlapMs = 2_000L)

    @Test
    fun `first scan reads a whole day, later scans only new events plus overlap`() {
        val w = window()
        assertEquals(1_000_000L - day, w.startFor(1_000_000L))
        w.onScanned(1_000_000L, foundApp = true)
        assertEquals(1_000_000L - 2_000L, w.startFor(1_001_000L))
    }

    @Test
    fun `a stalled loop still reads every event since its previous scan`() {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        assertEquals(1_000_000L - 2_000L, w.startFor(1_100_000L))
    }

    @Test
    fun `an incremental scan never reaches further back than the deep window`() {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        assertEquals(1_000_000L + 3 * day - day, w.startFor(1_000_000L + 3 * day))
    }

    @Test
    fun `after the screen turns back on only events since it went off are read`() {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        w.reset(deep = false, screenOffAtMs = 1_200_000L)
        assertEquals(1_200_000L - 2_000L, w.startFor(5_000_000L))
        w.onScanned(5_000_000L, foundApp = true)
        assertEquals(5_000_000L - 2_000L, w.startFor(5_001_000L))
    }

    @Test
    fun `nothing found since the screen came on falls back to one deep scan`() {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        w.reset(deep = false, screenOffAtMs = 1_200_000L)
        w.onScanned(5_000_000L, foundApp = false)
        assertEquals(5_001_000L - day, w.startFor(5_001_000L))
        // A deep scan that finds nothing does not repeat: the next scans are incremental.
        w.onScanned(5_001_000L, foundApp = false)
        assertEquals(5_001_000L - 2_000L, w.startFor(5_002_000L))
    }

    @Test
    fun `unknown screen-off time and explicit deep resets read a whole day`() {
        val w = window()
        w.onScanned(1_000_000L, foundApp = true)
        w.reset(deep = false, screenOffAtMs = 0L)
        assertEquals(2_000_000L - day, w.startFor(2_000_000L))
        w.onScanned(2_000_000L, foundApp = true)
        w.reset(deep = true, screenOffAtMs = 1_900_000L)
        assertEquals(3_000_000L - day, w.startFor(3_000_000L))
    }
}
