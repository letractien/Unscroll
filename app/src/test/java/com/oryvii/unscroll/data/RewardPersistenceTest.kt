package com.oryvii.unscroll.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reward ledger is written to disk only every few seconds. That is safe because replaying the
 * events since an older persisted state gives exactly the ledger that settling every second would.
 */
class RewardPersistenceTest {
    private val percent = RewardConfig("study", setOf("video"), 20, true)
    private val milestone = percent.copy(mode = RewardMode.MILESTONE, milestoneMinutes = 25, rewardMinutes = 5)

    private fun event(time: Long, kind: RewardEventKind, app: String) = RewardEvent(time, kind, app, "main")

    private val events = listOf(
        event(0, RewardEventKind.RESUME, "study"),
        event(700_000, RewardEventKind.RESUME, "video"),
        event(900_000, RewardEventKind.PAUSE, "video"),
        event(1_000_000, RewardEventKind.RESUME, "study"),
        event(1_400_000, RewardEventKind.INACTIVE, "android")
    )

    private fun everySecond(config: RewardConfig, end: Long): RewardLedger {
        var ledger = RewardLedger(0)
        var now = 1_000L
        while (now <= end) {
            ledger = ledger.advance(now, events, config)
            now += 1_000L
        }
        return ledger
    }

    @Test
    fun `replaying from the start equals settling every second in percent mode`() {
        val end = 1_800_000L
        assertEquals(everySecond(percent, end), RewardLedger(0).advance(end, events, percent))
    }

    @Test
    fun `replaying from the start equals settling every second in milestone mode`() {
        val end = 1_800_000L
        assertEquals(everySecond(milestone, end), RewardLedger(0).advance(end, events, milestone))
    }

    @Test
    fun `replaying from a state persisted some seconds ago gives the same result`() {
        val persisted = RewardLedger(0).advance(695_000, events, percent)
        val now = 960_000L
        assertEquals(RewardLedger(0).advance(now, events, percent), persisted.advance(now, events, percent))
    }

    @Test
    fun `a stop of an older instance does not end the foreground`() {
        val sequence = listOf(
            event(0, RewardEventKind.RESUME, "study"),
            event(10, RewardEventKind.PAUSE, "study"),
            event(10, RewardEventKind.RESUME, "study"),
            event(20, RewardEventKind.STOP, "study")
        )
        val ledger = RewardLedger(0).advance(1_000, sequence, percent)
        assertEquals("study", ledger.foreground)
        // 990 ms in front after the stray stop still earn 20 %.
        assertEquals(1_000L * 20, ledger.balance)
    }

    @Test
    fun `the state is written when forced, on schedule or when the balance just ran out`() {
        val last = 10_000_000L
        val before = RewardLedger(last, balance = 500)
        val spent = before.copy(cursor = last + 1_000, balance = 400)
        assertFalse(RewardRepository.shouldPersist(last + 1_000, last, before, spent, force = false))
        assertTrue(RewardRepository.shouldPersist(last + 1_000, last, before, spent, force = true))
        assertTrue(RewardRepository.shouldPersist(last + RewardRepository.PERSIST_INTERVAL_MS, last, before, spent, force = false))
        assertTrue(RewardRepository.shouldPersist(last + 1_000, last, before, spent.copy(balance = 0), force = false))
        // Already at zero: a long wait for the schedule is fine.
        assertFalse(RewardRepository.shouldPersist(last + 1_000, last, before.copy(balance = 0), spent.copy(balance = 0), force = false))
    }

    @Test
    fun `a state that only moved its cursor is not rewritten until the cursor is old`() {
        val last = 10_000_000L
        val before = RewardLedger(last, balance = 500)
        val idle = before.copy(cursor = last + 30_000)
        assertFalse(RewardRepository.shouldPersist(last + 30_000, last, before, idle, force = false))
        assertFalse(RewardRepository.shouldPersist(last + RewardRepository.IDLE_PERSIST_INTERVAL_MS - 1, last, before, idle, force = false))
        assertTrue(RewardRepository.shouldPersist(last + RewardRepository.IDLE_PERSIST_INTERVAL_MS, last, before, idle, force = false))
    }

    @Test
    fun `after the clock is set back the state is still written on schedule`() {
        val ledger = RewardLedger(0)
        val last = 10_000_000L
        assertTrue(RewardRepository.shouldPersist(last - RewardRepository.PERSIST_INTERVAL_MS, last, ledger, ledger, force = false))
        assertFalse(RewardRepository.shouldPersist(last - 1_000, last, ledger, ledger, force = false))
    }

    @Test
    fun `a cursor that went backwards is written at once`() {
        val last = 10_000_000L
        val before = RewardLedger(cursor = last)
        val after = RewardLedger(cursor = last - 60_000)
        assertTrue(RewardRepository.shouldPersist(last + 1_000, last, before, after, force = false))
    }

    @Test
    fun `switching to an app that is neither focus nor reward is not worth a write`() {
        val last = 10_000_000L
        val before = RewardLedger(cursor = last, foreground = null)
        val unrelated = before.copy(cursor = last + 30_000, foreground = "chat", activity = "main")
        val relevant = setOf("study", "video")
        assertFalse(RewardRepository.shouldPersist(last + 30_000, last, before, unrelated, force = false, relevantApps = relevant))
        val focus = before.copy(cursor = last + 30_000, foreground = "study", activity = "main")
        assertTrue(RewardRepository.shouldPersist(last + 30_000, last, before, focus, force = false, relevantApps = relevant))
    }
}
