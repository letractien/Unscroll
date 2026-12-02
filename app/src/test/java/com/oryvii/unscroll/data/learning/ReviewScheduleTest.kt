package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewScheduleTest {
    private val day = 24 * 60 * 60 * 1000L
    private val tag = TestCatalog.catalog.languages.first().tag

    @Test
    fun followsOneThreeSevenFourteenThirtyThenSixtyDays() {
        var progress = ReviewSchedule.firstSeen("x", tag, 0)
        assertEquals(day, progress.nextReviewAt)
        // The very first rating promotes at once; every later one waits until the sentence is due.
        progress = ReviewSchedule.rate(progress, remembered = true, now = 0)
        assertEquals(day, progress.nextReviewAt)
        assertEquals(1, progress.reviewStage)
        val confirmed = ReviewSchedule.rate(progress, remembered = true, now = progress.nextReviewAt)
        assertEquals(ReviewSchedule.CONFIRMED_STAGE, confirmed.reviewStage)
        assertEquals(4 * day, confirmed.nextReviewAt)
        listOf(3, 7, 14, 30, 60).forEach { days ->
            val due = progress.nextReviewAt
            progress = ReviewSchedule.rate(progress, remembered = true, now = due)
            assertEquals(due + days * day, progress.nextReviewAt)
        }
        assertEquals(ReviewSchedule.MASTERED_STAGE, progress.reviewStage)
        // Already mastered: remembering again keeps the stage.
        assertEquals(ReviewSchedule.MASTERED_STAGE, ReviewSchedule.rate(progress, true, progress.nextReviewAt).reviewStage)
    }

    @Test
    fun gotItBeforeTheSentenceIsDueDoesNotSkipTheSpacing() {
        var progress = ReviewSchedule.firstSeen("x", tag, 0)
        progress = ReviewSchedule.rate(progress, remembered = true, now = 0)
        // Extra practice shows it again a few hours later and the learner taps Got it every time.
        repeat(5) { hour ->
            progress = ReviewSchedule.rate(progress, remembered = true, now = (hour + 1) * 3_600_000L)
        }
        assertEquals(1, progress.reviewStage)
        assertEquals(day, progress.nextReviewAt)
    }

    @Test
    fun forgettingResetsToTheStartAndReturnsSoonAfter() {
        var progress = ReviewSchedule.firstSeen("x", tag, 0)
        repeat(3) { progress = ReviewSchedule.rate(progress, true, progress.nextReviewAt) }
        val again = ReviewSchedule.rate(progress, remembered = false, now = 1000)
        assertEquals(0, again.reviewStage)
        assertEquals(1000 + ReviewSchedule.AGAIN_DELAY_MS, again.nextReviewAt)
    }

    @Test
    fun aSentenceForgottenAndRememberedAgainClimbsFromTheStart() {
        var progress = ReviewSchedule.firstSeen("x", tag, 0)
        progress = ReviewSchedule.rate(progress, true, 0)
        progress = ReviewSchedule.rate(progress, false, 10)
        val due = progress.nextReviewAt
        assertEquals(1, ReviewSchedule.rate(progress, true, due).reviewStage)
        // Tapped Got it too early (before the 4 hours are up): nothing changes.
        assertEquals(progress, ReviewSchedule.rate(progress, true, due - 1))
    }

    @Test
    fun beingShownWithoutARatingChangesNothingAboutTheSchedule() {
        val now = 100 * day
        val seen = ReviewSchedule.firstSeen("x", tag, now)
        val again = ReviewSchedule.seenAgain(seen, now + 1)
        assertEquals(seen.nextReviewAt, again.nextReviewAt)
        assertEquals(0, again.reviewStage)
        assertEquals(2, again.seenCount)
        assertEquals(now + 1, again.lastSeenAt)
        // A due sentence that only flashed by stays due, so it is offered again until it is rated.
        val due = seen.copy(reviewStage = 3, nextReviewAt = now - 1)
        assertEquals(due.nextReviewAt, ReviewSchedule.seenAgain(due, now).nextReviewAt)
        assertEquals(3, ReviewSchedule.seenAgain(due, now).reviewStage)
    }

    @Test
    fun ratingADueSentenceAfterItWasShownStillPromotesIt() {
        val now = 100 * day
        val due = ReviewSchedule.firstSeen("x", tag, now - 10 * day).copy(reviewStage = 2, nextReviewAt = now - day)
        val shown = ReviewSchedule.seenAgain(due, now)
        assertEquals(3, ReviewSchedule.rate(shown, true, now).reviewStage)
    }

    @Test
    fun daysUntilNextReviewRoundsUpAndNeverGoesNegative() {
        val base = ReviewSchedule.firstSeen("x", tag, 0)
        assertEquals(1, ReviewSchedule.daysUntilNextReview(base.copy(nextReviewAt = 1), 0))
        assertEquals(3, ReviewSchedule.daysUntilNextReview(base.copy(nextReviewAt = 3 * day), 0))
        assertEquals(0, ReviewSchedule.daysUntilNextReview(base.copy(nextReviewAt = 0), 5 * day))
    }
}
