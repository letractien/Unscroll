package com.oryvii.unscroll.data

import org.junit.Assert.*
import org.junit.Test

class RewardLedgerTest {
    @Test fun rewardBoundsRejectOutsideAndAcceptEndpoints() {
        for (percent in listOf(1, 100)) assertTrue(config.copy(percent = percent).isValid())
        for (percent in listOf(0, 101, Int.MAX_VALUE)) assertFalse(config.copy(percent = percent).isValid())
        for (minutes in listOf(1, 1440)) {
            assertTrue(milestone.copy(milestoneMinutes = minutes, rewardMinutes = minutes).isValid())
        }
        for (minutes in listOf(0, 1441, Int.MAX_VALUE)) {
            assertFalse(milestone.copy(milestoneMinutes = minutes).isValid())
            assertFalse(milestone.copy(rewardMinutes = minutes).isValid())
        }
    }

    @Test fun walletSaturatesAndNeverSpendsBelowZero() {
        assertEquals(Long.MAX_VALUE, RewardPolicy.accrue(Long.MAX_VALUE - 1, 1000, "study", config))
        assertEquals(0L, RewardPolicy.accrue(1, Long.MAX_VALUE, "video", config))
        assertEquals(100L, RewardPolicy.accrue(100, -1, "study", config))
    }

    private val config = RewardConfig("study", setOf("facebook", "video"), 20, true)
    private fun resume(time: Long, app: String, activity: String = "main") =
        RewardEvent(time, RewardEventKind.RESUME, app, activity)

    @Test fun multipleFocusAppsAccumulateIntoOneWallet() {
        val multiple = config.copy(sources = setOf("study", "reading"))
        val earned = RewardLedger(0).advance(1_500_000, listOf(
            resume(0, "study"), resume(600_000, "reading")
        ), multiple)
        assertEquals(300_000L, earned.balance / 100)
        assertEquals(0L, earned.advance(1_800_000,
            listOf(resume(1_500_000, "video")), multiple).balance)
    }

    @Test fun milestoneProgressCombinesAcrossFocusAppsAndRestart() {
        val multiple = config.copy(sources = setOf("study", "reading"),
            mode = RewardMode.MILESTONE, milestoneMinutes = 25, rewardMinutes = 5)
        val partial = RewardLedger(0).advance(600_000, listOf(resume(0, "study")), multiple)
        val completed = partial.copy().advance(1_500_000,
            listOf(resume(600_000, "reading")), multiple)
        assertEquals(300_000L, completed.balance / 100)
        assertEquals(0L, completed.milestoneProgressMs)
        assertFalse(multiple.copy(targets = setOf("reading")).isValid())
        assertTrue(multiple.copy(sources = setOf("reading", "study")).keepsProgressFrom(multiple))
    }

    @Test fun twentyFiveMinutesEarnFiveMinutesSharedAcrossTargets() {
        val earned = RewardLedger(0).advance(1_500_000, listOf(resume(0, "study")), config)
        assertEquals(300_000L, earned.balance / 100)
        val spent = earned.advance(1_800_000, listOf(
            resume(1_500_000, "facebook"), resume(1_620_000, "video")
        ), config)
        assertEquals(0L, spent.balance)
        assertEquals(0L, spent.advance(1_900_000, emptyList(), config).balance)
    }

    @Test fun noCreditUntilSourceUsedAndUnselectedAppsDoNotSpend() {
        val empty = RewardLedger(0).advance(1000, listOf(resume(0, "facebook")), config)
        assertEquals(0L, empty.balance)
        val unchanged = empty.copy(balance = 12345).advance(5000, listOf(resume(1000, "other")), config)
        assertEquals(12345L, unchanged.balance)
    }

    @Test fun resumedSnapshotDoesNotDoubleEarnAndRetainsFractions() {
        val first = RewardLedger(0).advance(7, listOf(resume(0, "study")), config)
        val restored = first.copy().advance(11, listOf(resume(0, "study")), config)
        assertEquals(220L, restored.balance)
        assertEquals(restored, restored.advance(11, emptyList(), config))
    }

    @Test fun screenOffAndShutdownStopEarning() {
        val stopped = RewardLedger(0).advance(10000, listOf(
            resume(0, "study"), RewardEvent(1000, RewardEventKind.INACTIVE)
        ), config)
        assertEquals(20_000L, stopped.balance)
        assertNull(stopped.foreground)
        assertEquals(stopped.balance, stopped.advance(20000, emptyList(), config).balance)
    }

    @Test fun oldActivityPauseDoesNotStopNewActivity() {
        val result = RewardLedger(0).advance(3000, listOf(
            resume(0, "study", "old"), resume(1000, "study", "new"),
            RewardEvent(1100, RewardEventKind.PAUSE, "study", "old")
        ), config)
        assertEquals(60_000L, result.balance)
    }

    @Test fun disablingPreservesWalletWithoutEarningOrSpending() {
        val state = RewardLedger(0, 50000, "study")
        assertEquals(50000L, state.advance(1000, emptyList(), config.copy(enabled = false)).balance)
        assertEquals(50000L, state.copy(foreground = "video").advance(1000, emptyList(), config.copy(enabled = false)).balance)
    }

    @Test fun clockRollbackOrMissingHistoryDoesNotInventCredit() {
        val state = RewardLedger(1000, 100, "study")
        assertEquals(100L, state.advance(500, emptyList(), config).balance)
        assertNull(state.advance(500, emptyList(), config).foreground)
        assertEquals(100L, state.advance(90_000_000, emptyList(), config).balance)
    }

    @Test fun crossingMidnightKeepsWallet() {
        val state = RewardLedger(86_399_000, 10000, "study")
        assertEquals(50000L, state.advance(86_401_000, emptyList(), config).balance)
    }

    @Test fun earningAgainAfterExhaustionUnlocksWithoutDebt() {
        val state = RewardLedger(0, 100, "facebook").advance(1000, emptyList(), config)
        assertEquals(0L, state.balance)
        assertEquals(20_000L, state.advance(2000, listOf(resume(1000, "study")), config).balance)
    }

    @Test fun validationRejectsSelfFundingEmptyTargetsAndBadRates() {
        assertTrue(config.isValid())
        assertFalse(config.copy(sources = setOf("facebook")).isValid())
        assertFalse(config.copy(targets = emptySet()).isValid())
        assertFalse(config.copy(percent = 0).isValid())
        assertFalse(config.copy(percent = 101).isValid())
    }

    @Test fun multipleSourcesEarnTimeCorrectly() {
        val multiConfig = RewardConfig(sources = setOf("duolingo", "kindle"), targets = setOf("facebook"), percent = 20, enabled = true)
        val step1 = RewardLedger(0).advance(600_000, listOf(resume(0, "duolingo")), multiConfig)
        assertEquals(120_000L, step1.balance / 100)
        val step2 = step1.advance(1_500_000, listOf(resume(600_000, "kindle")), multiConfig)
        assertEquals(300_000L, step2.balance / 100)
        val step3 = step2.advance(1_800_000, listOf(resume(1_500_000, "facebook")), multiConfig)
        assertEquals(0L, step3.balance)
    }

    private val milestone = config.copy(mode = RewardMode.MILESTONE)

    @Test fun milestonePaysOnlyAtThresholdAndDoesNotReplay() {
        val partial = RewardLedger(0).advance(1_499_999, listOf(resume(0, "study")), milestone)
        assertEquals(0L, partial.balance)
        assertEquals(1_499_999L, partial.milestoneProgressMs)
        val reached = partial.copy().advance(1_500_000, emptyList(), milestone)
        assertEquals(300_000L, reached.balance / 100)
        assertEquals(0L, reached.milestoneProgressMs)
        assertEquals(reached, reached.advance(1_500_000, emptyList(), milestone))
    }

    @Test fun multipleMilestonesKeepRemainderAndSpendSharedBalance() {
        val earned = RewardLedger(0).advance(3_600_000, listOf(resume(0, "study")), milestone)
        assertEquals(600_000L, earned.balance / 100)
        assertEquals(600_000L, earned.milestoneProgressMs)
        val spent = earned.advance(4_200_000, listOf(resume(3_600_000, "facebook"), resume(3_900_000, "video")), milestone)
        assertEquals(0L, spent.balance)
        assertEquals(600_000L, spent.milestoneProgressMs)
    }

    @Test fun milestoneProgressSurvivesPauseDisableAndResume() {
        val partial = RewardLedger(0).advance(600_000, listOf(resume(0, "study")), milestone)
        val paused = partial.advance(900_000, listOf(RewardEvent(600_000, RewardEventKind.INACTIVE)), milestone)
        val disabled = paused.advance(1_500_000, listOf(resume(900_000, "study")), milestone.copy(enabled = false))
        assertEquals(600_000L, disabled.milestoneProgressMs)
        val completed = disabled.copy().advance(2_400_000, emptyList(), milestone)
        assertEquals(300_000L, completed.balance / 100)
        assertEquals(0L, completed.milestoneProgressMs)
    }

    @Test fun milestoneValidationAndConfigurationChanges() {
        assertTrue(milestone.copy(percent = 0).isValid())
        assertFalse(milestone.copy(milestoneMinutes = 0).isValid())
        assertFalse(milestone.copy(rewardMinutes = 1441).isValid())
        assertTrue(milestone.copy(enabled = false).keepsProgressFrom(milestone))
        assertTrue(milestone.copy(targets = setOf("other")).keepsProgressFrom(milestone))
        assertFalse(milestone.copy(sources = setOf("other")).keepsProgressFrom(milestone))
        assertFalse(milestone.copy(milestoneMinutes = 30).keepsProgressFrom(milestone))
        assertFalse(milestone.copy(rewardMinutes = 10).keepsProgressFrom(milestone))
        assertFalse(config.keepsProgressFrom(milestone))
    }

    @Test fun anotherAppsPauseDoesNotEndTheFocusApp() {
        val plain = RewardLedger(0).advance(1_000, listOf(resume(0, "study")), config)
        val withStrayPause = RewardLedger(0).advance(
            1_000, listOf(resume(0, "study"), RewardEvent(100, RewardEventKind.PAUSE, "other", "main")), config
        )
        assertEquals(plain.balance, withStrayPause.balance)
    }
}
