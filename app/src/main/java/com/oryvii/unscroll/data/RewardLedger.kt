package com.oryvii.unscroll.data

/** STOP (ACTIVITY_STOPPED) never ends the foreground: the instance already logged PAUSE, and a stop can belong to an older instance of the same class. */
enum class RewardEventKind { RESUME, PAUSE, STOP, INACTIVE }
data class RewardEvent(val time: Long, val kind: RewardEventKind, val app: String? = null, val activity: String? = null)
data class RewardLedger(
    val cursor: Long,
    val balance: Long = 0,
    val foreground: String? = null,
    val activity: String? = null,
    val milestoneProgressMs: Long = 0
) {
    fun advance(now: Long, events: List<RewardEvent>, config: RewardConfig): RewardLedger {
        // Clock set back (or a gap of more than a day): events logged under the old clock cannot be trusted, so
        // start afresh rather than invent credit. The foreground app is known again at its next RESUME.
        if (now < cursor || now - cursor > 86_400_000L) return copy(cursor = now, foreground = null, activity = null)
        var result = this
        for (event in events.sortedBy { it.time }) {
            if (event.time < result.cursor || event.time >= now) continue
            result = result.accrueTo(event.time, config)
            result = when (event.kind) {
                RewardEventKind.RESUME -> result.copy(foreground = event.app, activity = event.activity)
                RewardEventKind.PAUSE -> if (event.app == result.foreground &&
                    (event.activity == null || event.activity == result.activity))
                    result.copy(foreground = null, activity = null) else result
                RewardEventKind.STOP -> result
                RewardEventKind.INACTIVE -> result.copy(foreground = null, activity = null)
            }
        }
        return result.accrueTo(now, config)
    }

    private fun accrueTo(now: Long, config: RewardConfig): RewardLedger {
        val duration = now - cursor
        if (config.enabled && config.isValid() && config.mode == RewardMode.MILESTONE &&
            foreground in config.sources && duration > 0) {
            val threshold = config.milestoneMinutes * 60_000L
            val progress = milestoneProgressMs + duration
            val earned = (progress / threshold) * config.rewardMinutes * 60_000L * 100
            return copy(cursor = now, milestoneProgressMs = progress % threshold,
                balance = if (balance > Long.MAX_VALUE - earned) Long.MAX_VALUE else balance + earned)
        }
        return copy(cursor = now,
            balance = RewardPolicy.accrue(balance, duration, foreground, config))
    }
}
