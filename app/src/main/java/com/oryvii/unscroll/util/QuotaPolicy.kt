package com.oryvii.unscroll.util

import java.util.Calendar

object QuotaPolicy {
    /** Zero preserves the existing schedule-only setting: no daily ceiling. */
    fun dailyRemaining(limitSeconds: Int, usedSeconds: Int): Int =
        if (limitSeconds <= 0) Int.MAX_VALUE else limitSeconds - usedSeconds

    /** An enabled period with zero capacity is exhausted immediately. */
    fun periodRemaining(limitSeconds: Int, carryOverSeconds: Int, usedSeconds: Int): Int =
        limitSeconds + carryOverSeconds - usedSeconds

    fun dayKey(calendar: Calendar): String =
        "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.DAY_OF_YEAR)}-${calendar.timeZone.id}"
}
