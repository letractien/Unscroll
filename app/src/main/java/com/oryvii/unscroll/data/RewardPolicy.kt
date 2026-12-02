package com.oryvii.unscroll.data

import androidx.compose.runtime.Immutable

enum class RewardMode { PERCENT, MILESTONE }

@Immutable
data class RewardConfig(
    val sources: Set<String> = emptySet(),
    val targets: Set<String> = emptySet(),
    val percent: Int = 20,
    val enabled: Boolean = false,
    val mode: RewardMode = RewardMode.PERCENT,
    val milestoneMinutes: Int = 25,
    val rewardMinutes: Int = 5,
    val countTowardsDailyLimit: Boolean = false
) {
    // Secondary constructor for single-source compatibility
    constructor(
        source: String,
        targets: Set<String> = emptySet(),
        percent: Int = 20,
        enabled: Boolean = false,
        mode: RewardMode = RewardMode.PERCENT,
        milestoneMinutes: Int = 25,
        rewardMinutes: Int = 5,
        countTowardsDailyLimit: Boolean = false
    ) : this(
        sources = if (source.isNotBlank()) setOf(source) else emptySet(),
        targets = targets,
        percent = percent,
        enabled = enabled,
        mode = mode,
        milestoneMinutes = milestoneMinutes,
        rewardMinutes = rewardMinutes,
        countTowardsDailyLimit = countTowardsDailyLimit
    )

    val source: String get() = sources.firstOrNull().orEmpty()

    fun isValid() = sources.isNotEmpty() && sources.none { it.isBlank() } &&
        targets.isNotEmpty() && targets.none { it.isBlank() } &&
        sources.none { it in targets } && when (mode) {
            RewardMode.PERCENT -> percent in 1..100
            RewardMode.MILESTONE -> milestoneMinutes in 1..1440 && rewardMinutes in 1..1440
        }

    fun keepsProgressFrom(previous: RewardConfig) = sources == previous.sources &&
        mode == previous.mode && milestoneMinutes == previous.milestoneMinutes &&
        rewardMinutes == previous.rewardMinutes
}

/** Units are hundredths of a millisecond, so small earnings are never rounded away. */
object RewardPolicy {
    fun accrue(balance: Long, durationMs: Long, foreground: String?, config: RewardConfig): Long {
        if (!config.enabled || !config.isValid() || durationMs <= 0) return balance
        val duration = durationMs.coerceAtMost(Long.MAX_VALUE / 100)
        return when (foreground) {
            in config.sources -> {
                if (config.mode == RewardMode.MILESTONE) return balance
                val earned = duration * config.percent
                if (balance > Long.MAX_VALUE - earned) Long.MAX_VALUE else balance + earned
            }
            in config.targets -> (balance - duration * 100).coerceAtLeast(0)
            else -> balance
        }
    }
}
