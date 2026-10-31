package com.oryvii.unscroll.service

/**
 * Decides how far back each foreground scan reads usage events.
 *
 * Normally only the events since the previous scan are read (plus a small overlap). After the
 * tracker is reset it either rebuilds from when the screen went off, or does one deep rebuild
 * when an app may have been opened long before (service start, clock change, idle).
 */
internal class ForegroundScanWindow(
    private val deepLookbackMs: Long,
    private val incrementalLookbackMs: Long,
    private val overlapMs: Long
) {
    private var deepPending = true
    private var rebuildFromMs: Long? = null
    private var lastScanEndMs = 0L

    /** Start of the next scan ending at [nowMs]. */
    fun startFor(nowMs: Long): Long = when {
        deepPending -> nowMs - deepLookbackMs
        else -> rebuildFromMs ?: maxOf(lastScanEndMs - overlapMs, nowMs - incrementalLookbackMs)
    }

    /** Records a finished scan; [foundApp] tells whether anything is in the foreground. */
    fun onScanned(nowMs: Long, foundApp: Boolean) {
        // Nothing resumed since the screen came on: fall back to one deep rebuild.
        deepPending = !deepPending && rebuildFromMs != null && !foundApp
        rebuildFromMs = null
        lastScanEndMs = nowMs
    }

    /** The tracker was reset: rebuild deeply, or from [screenOffAtMs] when it is known. */
    fun reset(deep: Boolean, screenOffAtMs: Long) {
        if (deep || screenOffAtMs <= 0L) {
            deepPending = true
            rebuildFromMs = null
        } else {
            rebuildFromMs = screenOffAtMs - overlapMs
        }
    }
}
