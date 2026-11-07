package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PhraseSelectorTest {
    private val day = 24 * 60 * 60 * 1000L
    private val hour = 60 * 60 * 1000L
    private val now = 400 * day + 12 * hour
    private val dayStart = 400 * day

    private val catalog = TestCatalog.catalog
    private val tag = catalog.languages.first().tag

    private fun row(id: String, firstSeen: Long, nextReview: Long, lastSeen: Long = firstSeen) =
        PhraseProgress(id, tag, firstSeen, lastSeen, seenCount = 1, reviewStage = 0, nextReviewAt = nextReview)

    private fun pick(seed: Int, progress: List<PhraseProgress>, phrases: List<Phrase> = catalog.phrases) =
        PhraseSelector(catalog.poolWeights, Random(seed)).pick(phrases, progress.associateBy { it.phraseId }, now, dayStart)

    @Test
    fun dueReviewIsPickedOverNewPhrases() {
        val target = catalog.phrases.first()
        val progress = listOf(row(target.id, firstSeen = now - 5 * day, nextReview = now - 1))
        repeat(20) { seed -> assertEquals(target, pick(seed, progress)) }
    }

    @Test
    fun recentlySeenPhrasesAreNotRepeated() {
        val phrases = catalog.phrases.take(2)
        val recent = phrases[0]
        val progress = listOf(row(recent.id, firstSeen = now - 5 * day, nextReview = now - 1, lastSeen = now - 60_000))
        repeat(20) { seed -> assertNotEquals(recent, pick(seed, progress, phrases)) }
    }

    @Test
    fun newPhrasesStopAfterTheDailyQuota() {
        val seenToday = catalog.phrases.take(PhraseSelector.DAILY_NEW).map {
            row(it.id, firstSeen = dayStart + 1, nextReview = now + day)
        }
        val seenIds = seenToday.map { it.phraseId }.toSet()
        repeat(20) { seed -> assertTrue(pick(seed, seenToday).id in seenIds) }
    }

    @Test
    fun whenEverySeenSentenceIsCoolingDownTheOneShownLastIsNotRepeatedAtOnce() {
        val seenToday = catalog.phrases.take(PhraseSelector.DAILY_NEW).mapIndexed { index, phrase ->
            row(phrase.id, firstSeen = dayStart + 1, nextReview = now + day, lastSeen = now - 10 * 60_000 + index * 1_000L)
        }
        val shownLast = seenToday.maxBy { it.lastSeenAt }.phraseId
        repeat(50) { seed -> assertNotEquals(shownLast, pick(seed, seenToday).id) }
    }

    @Test
    fun quotaStillHasRoomJustBelowTheLimit() {
        val seenToday = catalog.phrases.take(PhraseSelector.DAILY_NEW - 1).map {
            row(it.id, firstSeen = dayStart + 1, nextReview = now + day)
        }
        val seenIds = seenToday.map { it.phraseId }.toSet()
        repeat(20) { seed -> assertFalse(pick(seed, seenToday).id in seenIds) }
    }

    @Test
    fun afterTheQuotaASentenceStillCoolingDownIsRepeatedBeforeAnyNewOneIsAdded() {
        // Install day: five sentences were all shown within the last two hours.
        val seenJustNow = catalog.phrases.take(PhraseSelector.DAILY_NEW).map {
            row(it.id, firstSeen = now - hour, nextReview = now + day, lastSeen = now - hour)
        }
        val seenIds = seenJustNow.map { it.phraseId }.toSet()
        repeat(50) { seed -> assertTrue(pick(seed, seenJustNow).id in seenIds) }
    }

    @Test
    fun rowsOfRemovedPhrasesDoNotConsumeTheQuota() {
        val seenToday = catalog.phrases.take(PhraseSelector.DAILY_NEW - 1).map {
            row(it.id, firstSeen = dayStart + 1, nextReview = now + day)
        }
        val removed = (1..6).map { row("deleted_$it", firstSeen = dayStart + 1, nextReview = now + day) }
        val seenIds = seenToday.map { it.phraseId }.toSet()
        // Exactly one slot of new phrases is left: a new phrase must come out despite the stale rows.
        repeat(20) { seed -> assertFalse(pick(seed, seenToday + removed).id in seenIds) }
    }

    @Test
    fun masteredPhrasesAppearLessOftenThanFreshOnes() {
        val phrases = catalog.phrases.take(2)
        val strong = row(phrases[0].id, firstSeen = now - 90 * day, nextReview = now + day, lastSeen = now - 5 * hour)
            .copy(reviewStage = ReviewSchedule.MASTERED_STAGE)
        val weak = row(phrases[1].id, firstSeen = now - 90 * day, nextReview = now + day, lastSeen = now - 5 * hour)
        // The daily new quota is used up and nothing is due: weight is frequency / (1 + stage).
        val fillers = catalog.phrases.drop(2).take(PhraseSelector.DAILY_NEW)
        val dailyFiller = fillers.map { row(it.id, firstSeen = dayStart + 1, nextReview = now + 10 * day, lastSeen = now - 5 * hour) }
        val picks = (1..3000).map { seed -> pick(seed, listOf(strong, weak) + dailyFiller, phrases + fillers).id }
        val strongCount = picks.count { it == phrases[0].id }
        val weakCount = picks.count { it == phrases[1].id }
        assertTrue("mastered $strongCount vs weak $weakCount", weakCount > strongCount)
    }

    @Test
    fun newPhrasesFollowThePoolWeightsFromTheManifest() {
        val selector = PhraseSelector(catalog.poolWeights, Random(42))
        val counts = (1..5000).map { selector.pickNew(catalog.phrases).poolId }.groupingBy { it }.eachCount()
        catalog.pools.forEach { pool ->
            val share = counts.getOrDefault(pool.id, 0) / 5000.0 * 100
            assertEquals("${pool.id} share", pool.weight.toDouble(), share, 3.0)
        }
    }

    @Test
    fun favoritesAreReviewedMoreOften() {
        val phrases = catalog.phrases.take(2)
        val progress = listOf(
            row(phrases[0].id, firstSeen = now - 5 * day, nextReview = now - 1).copy(favorite = true),
            row(phrases[1].id, firstSeen = now - 5 * day, nextReview = now - 1)
        )
        val picks = (1..3000).map { seed -> pick(seed, progress, phrases) }
        val favorite = picks.count { it.id == phrases[0].id } / phrases[0].frequency.toDouble()
        val other = picks.count { it.id == phrases[1].id } / phrases[1].frequency.toDouble()
        assertTrue("favorite $favorite vs other $other", favorite > other)
    }

    @Test
    fun aReviewTurnDrawsOnlyAmongTheLongestWaitingDueSentences() {
        val due = catalog.phrases.take(PhraseSelector.REVIEW_WINDOW * 3)
        val progress = due.mapIndexed { index, phrase ->
            // Lower index = shown longer ago.
            row(phrase.id, firstSeen = now - 90 * day, nextReview = now - 1, lastSeen = now - 80 * day + index * day)
        }
        val oldest = due.take(PhraseSelector.REVIEW_WINDOW).map { it.id }.toSet()
        repeat(100) { seed -> assertTrue(pick(seed, progress, due).id in oldest) }
    }
}
