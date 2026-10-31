package com.oryvii.unscroll.data

import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.core.content.edit
import com.oryvii.unscroll.util.UsageEventSource
import kotlinx.coroutines.flow.MutableStateFlow

data class RewardSnapshot(val config: RewardConfig, val balanceUnits: Long, val milestoneProgressMs: Long = 0) {
    val remainingMs: Long get() = balanceUnits / 100
}

/** Config, event cursor and wallet are committed together; reopening cannot replay earnings. */
class RewardRepository(context: Context) {
    private val prefs = context.getSharedPreferences("earned_time", Context.MODE_PRIVATE)
    private val usage = context.getSystemService(UsageStatsManager::class.java)

    fun snapshot(): RewardSnapshot = synchronized(lock) {
        RewardSnapshot(readConfig(), prefs.getLong("balance", 0), prefs.getLong("milestoneProgress", 0))
    }

    private fun readConfig(): RewardConfig {
        val legacySource = prefs.getString("source", null)?.takeIf { it.isNotBlank() }
        val savedSources = prefs.getStringSet("sources", null)
        val sources = savedSources ?: (legacySource?.let { setOf(it) } ?: emptySet())

        return RewardConfig(
            sources = sources.toSet(),
            targets = prefs.getStringSet("targets", emptySet()).orEmpty().toSet(),
            percent = prefs.getInt("percent", 20),
            enabled = prefs.getBoolean("enabled", false),
            mode = prefs.getString("mode", null)
                ?.let { saved -> RewardMode.entries.firstOrNull { it.name == saved } }
                ?: RewardMode.PERCENT,
            milestoneMinutes = prefs.getInt("milestoneMinutes", 25),
            rewardMinutes = prefs.getInt("rewardMinutes", 5),
            countTowardsDailyLimit = prefs.getBoolean("countTowardsDailyLimit", false)
        )
    }

    fun save(config: RewardConfig) = synchronized(lock) {
        require(!config.enabled || config.isValid())
        val previous = settle()
        prefs.edit(commit = true) {
            putStringSet("sources", config.sources.toSet())
            putString("source", config.sources.firstOrNull().orEmpty())
            putStringSet("targets", config.targets.toSet())
            putInt("percent", config.percent)
            putBoolean("enabled", config.enabled)
            putString("mode", config.mode.name)
            putInt("milestoneMinutes", config.milestoneMinutes)
            putInt("rewardMinutes", config.rewardMinutes)
            putBoolean("countTowardsDailyLimit", config.countTowardsDailyLimit)
            putLong("milestoneProgress", if (config.keepsProgressFrom(previous.config)) previous.milestoneProgressMs else 0)
        }
        changes.value += 1
    }

    fun settle(): RewardSnapshot = synchronized(lock) {
        val now = System.currentTimeMillis()
        val config = readConfig()
        val ledger = RewardLedger(
            prefs.getLong("cursor", now), prefs.getLong("balance", 0),
            prefs.getString("foreground", null), prefs.getString("activity", null),
            prefs.getLong("milestoneProgress", 0)
        )
        val observed = mutableListOf<RewardEvent>()
        val queryStart = minOf(ledger.cursor, now)
        if (now - queryStart <= 86_400_000L && now > queryStart) {
            UsageEventSource.query(usage, queryStart, now, LEDGER_EVENT_TYPES) { event ->
                val kind = when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> RewardEventKind.RESUME
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> RewardEventKind.PAUSE
                    else -> RewardEventKind.INACTIVE
                }
                observed += RewardEvent(event.timeStamp, kind, event.packageName, event.className)
            }
        }
        val updated = ledger.advance(now, observed, config)
        // Cursor and wallet are still written together, so a lost write replays from a
        // consistent earlier state. apply() keeps the 1 Hz settle off the disk's critical path.
        prefs.edit {
            putLong("cursor", updated.cursor)
            putLong("balance", updated.balance)
            putLong("milestoneProgress", updated.milestoneProgressMs)
            putString("foreground", updated.foreground)
            putString("activity", updated.activity)
        }
        RewardSnapshot(config, updated.balance, updated.milestoneProgressMs)
    }

    companion object {
        private val lock = Any()
        // Compile-time int constants; on Android 8-9 the system simply never emits the newer ones.
        @SuppressLint("InlinedApi")
        private val LEDGER_EVENT_TYPES = intArrayOf(
            UsageEvents.Event.ACTIVITY_RESUMED,
            UsageEvents.Event.ACTIVITY_PAUSED,
            UsageEvents.Event.ACTIVITY_STOPPED,
            UsageEvents.Event.SCREEN_NON_INTERACTIVE,
            UsageEvents.Event.KEYGUARD_SHOWN,
            UsageEvents.Event.DEVICE_SHUTDOWN,
            UsageEvents.Event.DEVICE_STARTUP
        )
        val changes = MutableStateFlow(0L)
    }
}
