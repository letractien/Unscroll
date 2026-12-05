package com.oryvii.unscroll.data.learning

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import com.oryvii.unscroll.util.QuotaPolicy
import java.util.Calendar
import kotlin.math.abs

data class BonusCredit(val addedMs: Long, val overCapMs: Long)

/**
 * The bonus time earned by answering questions, in milliseconds: one **bank shared by all limited apps** that carries
 * over from day to day. A right answer puts time in; time an app spends beyond its own limit is taken out
 * (see [spend]), whichever app it is. Each study language has its own daily earnings. [balanceMs] is shared
 * across languages and is never reset at midnight.
 */
data class BonusBank(
    val day: String,
    val balanceMs: Long = 0L,
    val earnedByLanguageMs: Map<String, Long> = emptyMap(),
    val legacyEarnedTodayMs: Long = 0L
) {
    /** This bank on [today]: the amount earned today starts again at 0, the balance is kept. */
    fun forDay(today: String): BonusBank = if (day == today) this else BonusBank(today, balanceMs)

    // Older versions counted all languages together. Keep that amount against each cap until midnight.
    fun earnedTodayMs(tag: String): Long = legacyEarnedTodayMs + (earnedByLanguageMs[tag] ?: 0L)

    fun remainingTodayMs(tag: String, dailyCapMs: Long): Long =
        (dailyCapMs - earnedTodayMs(tag)).coerceAtLeast(0L)

    /** Credits [tag] and reports the part of the award beyond its daily cap. */
    fun credit(tag: String, ms: Long, dailyCapMs: Long, allowOverCap: Boolean = false): Pair<BonusBank, BonusCredit> {
        val remaining = remainingTodayMs(tag, dailyCapMs)
        val requested = ms.coerceAtLeast(0L)
        val added = if (allowOverCap) requested else requested.coerceAtMost(remaining)
        val credit = BonusCredit(added, (added - remaining).coerceAtLeast(0L))
        if (added == 0L) return this to credit
        val languageTotal = (earnedByLanguageMs[tag] ?: 0L) + added
        return copy(
            balanceMs = balanceMs + added,
            earnedByLanguageMs = earnedByLanguageMs + (tag to languageTotal)
        ) to credit
    }

    /** Takes [ms] out; the balance never goes below 0. */
    fun spend(ms: Long): BonusBank = copy(balanceMs = (balanceMs - ms.coerceAtLeast(0L)).coerceAtLeast(0L))
}

/** Which part of the time that passed between two checks of a limited app is taken out of the bank. */
object BonusSpending {
    /** Longer than this between two checks means the app was not in front the whole time (screen off, another app). */
    const val MAX_GAP_MS = 5_000L

    /** [lastCheckMs] is when time was last taken out (null when none is being spent); [nowMs] the same clock now. */
    fun spentMs(lastCheckMs: Long?, nowMs: Long): Long {
        if (lastCheckMs == null) return 0L
        val gap = nowMs - lastCheckMs
        return if (gap in 0..MAX_GAP_MS) gap else 0L
    }
}

/** The bank in its own preferences file (not backed up: it is the state of a few days). */
class BonusBankStore(
    context: Context,
    private val today: () -> String = { QuotaPolicy.dayKey(Calendar.getInstance()) }
) {
    private val prefs = context.applicationContext.getSharedPreferences("bonus_bank", Context.MODE_PRIVATE)

    fun read(): BonusBank = synchronized(lock) { load().forDay(today()) }

    /** Milliseconds of bonus that can still be spent, by any app. */
    fun balanceMs(): Long = read().balanceMs

    /** Credits [tag] and returns what was actually added to the shared balance. */
    fun credit(tag: String, ms: Long, capMs: Long, allowOverCap: Boolean = false): BonusCredit = synchronized(lock) {
        val (updated, credit) = load().forDay(today()).credit(tag, ms, capMs, allowOverCap)
        if (credit.addedMs > 0L) persistNow(updated)
        credit
    }

    /**
     * Takes [ms] out and returns what is left.
     *
     * Spending ticks every second while a limited app runs past its quota: rewriting and syncing the XML
     * file on every tick burns flash & battery, so writes are coalesced to [PERSIST_INTERVAL_MS] and
     * flushed right away when the balance hits 0, on day change, or via [flush].
     */
    fun spend(ms: Long): Long = synchronized(lock) {
        val loaded = load()
        val before = loaded.forDay(today())
        val updated = before.spend(ms)
        if (ms > 0L) {
            cachedPrefs = prefs
            cachedBank = updated
            dirty = true
            val nowElapsed = SystemClock.elapsedRealtime()
            val mustFlush = updated.balanceMs == 0L ||
                updated.day != loaded.day ||
                abs(nowElapsed - lastPersistElapsed) >= PERSIST_INTERVAL_MS
            if (mustFlush) persistNow(updated, nowElapsed)
        }
        updated.balanceMs
    }

    /** Writes any throttled spend updates to disk (call when leaving a bonus session or turning screen off). */
    fun flush() = synchronized(lock) {
        val pending = cachedBank
        if (dirty && cachedPrefs === prefs && pending != null) {
            persistNow(pending)
        }
    }

    private fun load(): BonusBank {
        if (cachedPrefs === prefs) cachedBank?.let { return it }
        val languageEarnings = prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith(KEY_LANGUAGE_EARNED_PREFIX) && value is Long) {
                key.removePrefix(KEY_LANGUAGE_EARNED_PREFIX) to value
            } else null
        }.toMap()
        return BonusBank(
            day = prefs.getString(KEY_DAY, "").orEmpty(),
            balanceMs = prefs.getLong(KEY_BALANCE, 0L),
            earnedByLanguageMs = languageEarnings,
            legacyEarnedTodayMs = prefs.getLong(KEY_LEGACY_EARNED, 0L)
        ).also {
            cachedPrefs = prefs
            cachedBank = it
            dirty = false
        }
    }

    private fun persistNow(bank: BonusBank, nowElapsed: Long = SystemClock.elapsedRealtime()) {
        cachedPrefs = prefs
        cachedBank = bank
        dirty = false
        lastPersistElapsed = nowElapsed
        prefs.edit {
            if (bank.day != prefs.getString(KEY_DAY, "")) {
                prefs.all.keys.filter { it.startsWith(KEY_LANGUAGE_EARNED_PREFIX) }.forEach { remove(it) }
                remove(KEY_LEGACY_EARNED)
            }
            putString(KEY_DAY, bank.day)
            putLong(KEY_BALANCE, bank.balanceMs)
            bank.earnedByLanguageMs.forEach { (tag, earnedMs) ->
                putLong(KEY_LANGUAGE_EARNED_PREFIX + tag, earnedMs)
            }
        }
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_LEGACY_EARNED = "earned_today_ms"
        const val KEY_LANGUAGE_EARNED_PREFIX = "earned_today_ms_"
        const val KEY_BALANCE = "balance_ms"
        const val PERSIST_INTERVAL_MS = 15_000L
        val lock = Any()
        var cachedPrefs: SharedPreferences? = null
        var cachedBank: BonusBank? = null
        var dirty = false
        var lastPersistElapsed = 0L
    }
}
