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
    private val overlapMs: Long
) {
    private var deepPending = true
    private var rebuildFromMs: Long? = null

    /** The screen came back on and no app has been found in front yet. */
    private var awaitingApp = false
    private var lastScanEndMs = 0L

    /** Start of the next scan ending at [nowMs]. */
    fun startFor(nowMs: Long): Long = when {
        deepPending -> nowMs - deepLookbackMs
        // Everything since the previous scan, however long ago it ended: a stalled loop (long GC, a slow
        // database call) must not skip the app switches that happened meanwhile. Bounded by the deep window.
        else -> rebuildFromMs ?: maxOf(lastScanEndMs - overlapMs, nowMs - deepLookbackMs)
    }

    /**
     * Records a finished scan. [foundApp] tells whether anything is in the foreground and
     * [keyguardLocked] whether the lock screen is showing.
     *
     * After the screen turns on the first scan runs while the lock screen is still up, so nothing can
     * be in front yet and unlocking logs a fresh RESUMED. A deep (24 hour) rebuild is therefore only a
     * fallback for a screen that is on and unlocked and still shows no app.
     */
    fun onScanned(nowMs: Long, foundApp: Boolean, keyguardLocked: Boolean = false) {
        val wasDeep = deepPending
        deepPending = false
        if (awaitingApp) {
            when {
                foundApp -> awaitingApp = false
                keyguardLocked -> Unit // keep reading only the new events
                wasDeep -> awaitingApp = false // the deep scan found nothing either: give up
                else -> deepPending = true
            }
        }
        rebuildFromMs = null
        lastScanEndMs = nowMs
    }

    /** The tracker was reset: rebuild deeply, or from [screenOffAtMs] when it is known. */
    fun reset(deep: Boolean, screenOffAtMs: Long) {
        if (deep || screenOffAtMs <= 0L) {
            deepPending = true
            rebuildFromMs = null
            awaitingApp = false
        } else {
            rebuildFromMs = screenOffAtMs - overlapMs
            awaitingApp = true
        }
    }
}
