package com.oryvii.unscroll.service

import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

/** Quota checks halve the remaining time; foreground detection stays responsive. */
internal object MonitorTiming {
    fun quotaDelayMs(remainingSeconds: Int): Long =
        if (remainingSeconds <= LimitConfigConstants.THRESHOLD_HIGH_ALERT_SECONDS) 500L else remainingSeconds.toLong() * 500L

    /** The wallet can drain at most one millisecond per millisecond on a target. */
    fun rewardSettleIntervalMs(inTarget: Boolean, remainingMs: Long): Long = when {
        !inTarget -> 30_000L
        remainingMs > 0 -> minOf(remainingMs, 5_000L)
        else -> 5_000L
    }
    fun rewardSettleDue(inTarget: Boolean, appChanged: Boolean, remainingMs: Long, elapsedMs: Long): Boolean =
        (inTarget && appChanged) || elapsedMs < 0L || elapsedMs >= rewardSettleIntervalMs(inTarget, remainingMs)
}
