package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.core.content.edit
import com.oryvii.unscroll.util.QuotaPolicy
import java.util.Calendar

/**
 * The bonus time earned by answering questions, in milliseconds: one **bank shared by all limited apps** that carries
 * over from day to day. A right answer puts time in; time an app spends beyond its own limit is taken out
 * (see [spend]), whichever app it is. [earnedTodayMs] is what was put in on [day] and is capped per day
 * (see [credit]); [balanceMs] is what is left to spend and is never reset at midnight.
 */
data class BonusBank(val day: String, val earnedTodayMs: Long = 0L, val balanceMs: Long = 0L) {
    /** This bank on [today]: the amount earned today starts again at 0, the balance is kept. */
    fun forDay(today: String): BonusBank = if (day == today) this else BonusBank(today, 0L, balanceMs)

    /**
     * Puts [ms] in without taking what was earned today over [dailyCapMs]. Returns the new bank and the milliseconds
     * really added (0 once the day's cap is reached).
     */
    fun credit(ms: Long, dailyCapMs: Long): Pair<BonusBank, Long> {
        val added = ms.coerceIn(0L, (dailyCapMs - earnedTodayMs).coerceAtLeast(0L))
        if (added == 0L) return this to 0L
        return copy(earnedTodayMs = earnedTodayMs + added, balanceMs = balanceMs + added) to added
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

    /** Puts [ms] in under the daily [capMs]; returns what was really added. */
    fun credit(ms: Long, capMs: Long): Long = synchronized(lock) {
        val (updated, added) = load().forDay(today()).credit(ms, capMs)
        if (added > 0L) store(updated)
        added
    }

    /** Takes [ms] out and returns what is left. */
    fun spend(ms: Long): Long = synchronized(lock) {
        val updated = load().forDay(today()).spend(ms)
        if (ms > 0L) store(updated)
        updated.balanceMs
    }

    private fun load() = BonusBank(
        day = prefs.getString(KEY_DAY, "").orEmpty(),
        earnedTodayMs = prefs.getLong(KEY_EARNED, 0L),
        balanceMs = prefs.getLong(KEY_BALANCE, 0L)
    )

    private fun store(bank: BonusBank) = prefs.edit {
        putString(KEY_DAY, bank.day)
        putLong(KEY_EARNED, bank.earnedTodayMs)
        putLong(KEY_BALANCE, bank.balanceMs)
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_EARNED = "earned_today_ms"
        const val KEY_BALANCE = "balance_ms"
        val lock = Any()
    }
}
