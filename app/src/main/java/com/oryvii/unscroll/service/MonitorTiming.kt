package com.oryvii.unscroll.service

import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

/** Quota checks halve the remaining time; foreground detection stays responsive. */
internal object MonitorTiming {
    fun quotaDelayMs(remainingSeconds: Int): Long =
        if (remainingSeconds <= LimitConfigConstants.THRESHOLD_HIGH_ALERT_SECONDS) 500L else remainingSeconds.toLong() * 500L
}
