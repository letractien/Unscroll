package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BonusBankTest {
    private val minute = 60_000L

    @Test
    fun aRightAnswerPutsTimeInTheSharedBank() {
        val (bank, added) = BonusBank("d1").credit(4_000, 30 * minute)
        assertEquals(4_000L, added)
        assertEquals(4_000L, bank.balanceMs)
        assertEquals(4_000L, bank.earnedTodayMs)
    }

    @Test
    fun whatIsEarnedInADayIsCappedButTheBalanceIsNot() {
        val cap = 10 * minute
        val (first, _) = BonusBank("d1").credit(8 * minute, cap)
        val (second, added) = first.credit(8 * minute, cap)
        assertEquals(2 * minute, added)
        assertEquals(10 * minute, second.earnedTodayMs)
        assertEquals(0L, second.credit(1_000, cap).second)
    }

    @Test
    fun spendingTakesTimeOutOfTheBankAndNeverGoesBelowZero() {
        val bank = BonusBank("d1", 5_000, 5_000)
        assertEquals(3_000L, bank.spend(2_000).balanceMs)
        assertEquals(0L, bank.spend(60_000).balanceMs)
        assertEquals(5_000L, bank.spend(-1).balanceMs)
        // Spending does not change what was earned: the daily cap stays what it was.
        assertEquals(5_000L, bank.spend(2_000).earnedTodayMs)
    }

    @Test
    fun theBalanceCarriesOverToTheNextDayAndTheDailyCapStartsAgain() {
        val yesterday = BonusBank("d1", earnedTodayMs = 30 * minute, balanceMs = 7_000)
        val today = yesterday.forDay("d2")
        assertEquals(7_000L, today.balanceMs)
        assertEquals(0L, today.earnedTodayMs)
        assertEquals(yesterday, yesterday.forDay("d1"))
        assertTrue(today.credit(4_000, 30 * minute).second > 0)
    }

    @Test
    fun onlyAQuickCorrectAnswerEarnsTheFullBonusAndASlowOneEarnsLess() {
        // At 0 s a question starts at full bonus (20 s at 1:1, 10 s at 2:1, 4 s at 5:1, 2 s at 10:1)
        // and counts down linearly to 10% at 40 s.
        assertEquals(20_000L, ExerciseEngine.choiceBonusMs(true, 0, 1))
        assertEquals(10_000L, ExerciseEngine.choiceBonusMs(true, 0, 2))
        assertEquals(4_000L, ExerciseEngine.choiceBonusMs(true, 0, 5))
        assertEquals(2_000L, ExerciseEngine.choiceBonusMs(true, 0, 10))
        // Half way (20 s) the share is 55% (2.2 s at 5:1).
        assertEquals(2_200L, ExerciseEngine.choiceBonusMs(true, 20_000, 5))
        // Letting the screen sit gives the least (10%), not more.
        assertEquals(400L, ExerciseEngine.choiceBonusMs(true, 40_000, 5))
        assertEquals(400L, ExerciseEngine.choiceBonusMs(true, 600_000, 5))
        assertEquals(0L, ExerciseEngine.choiceBonusMs(false, 5_000, 5))
    }

    @Test
    fun theBonusSecondsOnOfferAreValidSettings() {
        BonusSettings.BONUS_SECONDS_CHOICES.forEach { BonusSettings(enabled = true, bonusSeconds = it) }
        assertEquals(listOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20), BonusSettings.BONUS_SECONDS_CHOICES)
        assertEquals(10, BonusSettings.normalised(true, 30, 10).bonusSeconds)
        assertEquals(BonusSettings.DEFAULT_BONUS_SECONDS, BonusSettings.normalised(true, 30, 99).bonusSeconds)
        assertEquals(20, BonusSettings.secondsFromLegacyRatio(1))
        assertEquals(4, BonusSettings.secondsFromLegacyRatio(5))
        assertEquals(2, BonusSettings.secondsFromLegacyRatio(10))
        assertEquals(10_000L, ExerciseEngine.choiceBonusMsForSeconds(true, 0, 10))
        assertEquals(5_500L, ExerciseEngine.choiceBonusMsForSeconds(true, 20_000, 10))
        assertEquals(1_000L, ExerciseEngine.choiceBonusMsForSeconds(true, 40_000, 10))
    }

    @Test
    fun anAnswerWithoutHintsEarnsHalfAgainAsMuch() {
        assertEquals(4, ExerciseEngine.bonusSecondsFor(4, hintFree = false))
        assertEquals(6, ExerciseEngine.bonusSecondsFor(4, hintFree = true))
        assertEquals(30, ExerciseEngine.bonusSecondsFor(20, hintFree = true))
        BonusSettings.BONUS_SECONDS_CHOICES.forEach {
            assertTrue(ExerciseEngine.bonusSecondsFor(it, hintFree = true) > it)
        }
        // The credit uses the same amount as the ticker: a hint-free right answer at once pays the boosted seconds.
        assertEquals(6_000L, ExerciseEngine.choiceBonusMsForSeconds(true, 0, ExerciseEngine.bonusSecondsFor(4, true)))
        assertEquals(0L, ExerciseEngine.choiceBonusMsForSeconds(false, 0, ExerciseEngine.bonusSecondsFor(4, true)))
    }

    @Test
    fun onlyTheTimeBetweenTwoCloseChecksIsSpent() {
        assertEquals(0L, BonusSpending.spentMs(null, 10_000))
        assertEquals(1_000L, BonusSpending.spentMs(9_000, 10_000))
        assertEquals(BonusSpending.MAX_GAP_MS, BonusSpending.spentMs(5_000, 5_000 + BonusSpending.MAX_GAP_MS))
        // The screen was off or another app was in front: nothing was spent here.
        assertEquals(0L, BonusSpending.spentMs(5_000, 5_000 + BonusSpending.MAX_GAP_MS + 1))
        assertEquals(0L, BonusSpending.spentMs(10_000, 9_000))
    }
}
