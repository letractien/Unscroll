package com.oryvii.unscroll.data

import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import com.oryvii.unscroll.util.UsageEventSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

@Immutable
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
        // Forced: the new config must never be applied to events that happened under the old one.
        val previous = settle(forcePersist = true)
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

    /**
     * Brings the ledger up to date. The state is written to disk at most every [PERSIST_INTERVAL_MS]
     * (a write rewrites the whole XML file and syncs it, which used to happen every second), but at once
     * when [forcePersist] is set or the balance has just run out. Skipping a write is safe: the
     * persisted cursor, balance and foreground app are one consistent older state, and the events since
     * then are replayed from it, giving exactly the same result (see RewardLedgerTest).
     */
    fun settle(forcePersist: Boolean = false): RewardSnapshot = synchronized(lock) {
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
                    UsageEvents.Event.ACTIVITY_PAUSED -> RewardEventKind.PAUSE
                    UsageEvents.Event.ACTIVITY_STOPPED -> RewardEventKind.STOP
                    else -> RewardEventKind.INACTIVE
                }
                observed += RewardEvent(event.timeStamp, kind, event.packageName, event.className)
            }
        }
        val updated = ledger.advance(now, observed, config)
        if (shouldPersist(now, lastPersistMs, ledger, updated, forcePersist, config.sources + config.targets)) {
            lastPersistMs = now
            // Cursor and wallet are written together, so a lost write replays from a
            // consistent earlier state. apply() keeps the write off the calling thread.
            prefs.edit {
                putLong("cursor", updated.cursor)
                putLong("balance", updated.balance)
                putLong("milestoneProgress", updated.milestoneProgressMs)
                putString("foreground", updated.foreground)
                putString("activity", updated.activity)
            }
        }
        RewardSnapshot(config, updated.balance, updated.milestoneProgressMs)
    }

    companion object {
        private val lock = Any()
        const val PERSIST_INTERVAL_MS = 15_000L

        /** A state that did not change is refreshed this rarely: only its cursor moves, and replay is cheap. */
        const val IDLE_PERSIST_INTERVAL_MS = 2 * 60_000L

        /** When the state was last written; shared by every repository instance, like the preferences file. */
        private var lastPersistMs = 0L

        /**
         * Whether a settled ledger must be written now. abs(): after the clock is set back the plain
         * difference would stay negative and nothing would be written until the old time came round.
         */
        internal fun shouldPersist(
            nowMs: Long,
            lastPersistMs: Long,
            before: RewardLedger,
            after: RewardLedger,
            force: Boolean,
            relevantApps: Set<String>? = null
        ): Boolean {
            if (force || (before.balance > 0L && after.balance <= 0L)) return true
            // The wall clock went back: the reset dropped the foreground app; persist it so the reset sticks.
            if (after.cursor < before.cursor) return true
            if (abs(nowMs - lastPersistMs) < PERSIST_INTERVAL_MS) return false
            // Balance, progress and foreground app are what matter. When only the cursor moved there is
            // nothing to lose: the events since the older cursor replay to the same state. Rewriting the
            // file every 30 s for that would be disk wear for nothing.
            // A foreground app that is neither a focus nor a reward app changes nothing a replay could lose.
            fun RewardLedger.normalised() = if (relevantApps == null || foreground in relevantApps) this
                else copy(foreground = null, activity = null)
            val changed = before.normalised().copy(cursor = after.cursor) != after.normalised()
            return changed || abs(nowMs - before.cursor) >= IDLE_PERSIST_INTERVAL_MS
        }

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
