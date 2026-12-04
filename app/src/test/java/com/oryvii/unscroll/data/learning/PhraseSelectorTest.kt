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
    fun newAdvancedConversationWaitsForFoundationButDueReviewsRemainAvailable() {
        val lessonOne = catalog.phrases.filter { it.category.lesson == 1 }
        val foundation = lessonOne.first { !it.category.advanced }
        val advanced = lessonOne.first { it.category.advanced }
        val candidates = listOf(advanced, foundation)

        assertEquals(foundation, pick(1, emptyList(), candidates))
        assertEquals(advanced, pick(1, listOf(row(foundation.id, now - day, now + day)), candidates))
        assertEquals(advanced, pick(1, listOf(row(advanced.id, now - day, now - 1)), candidates))
    }

    @Test
    fun theDailyAmountOfNewSentencesCanBeChosen() {
        val picker = { amount: Int, seen: List<PhraseProgress> ->
            PhraseSelector(catalog.poolWeights, Random(3)).pick(catalog.phrases, seen.associateBy { it.phraseId }, now, dayStart, dailyNew = amount)
        }
        val three = catalog.phrases.take(3).map { row(it.id, firstSeen = dayStart + 1, nextReview = now + day) }
        // With a limit of 3 the three seen today are used up and only those are repeated; with 5 a new one still comes.
        repeat(10) { assertTrue(picker(3, three).id in three.map { p -> p.phraseId }) }
        assertTrue((0..20).any { picker(5, three).id !in three.map { p -> p.phraseId } })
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

    @Test
    fun newSentencesComeFromTheSimplestLevelThatIsNotYetSeen() {
        val a1 = catalog.phrases.filter { it.level == Level.A1 }
        val a2 = catalog.phrases.filter { it.level == Level.A2 }
        val order = listOf(Level.A1, Level.A2)
        val selector = PhraseSelector(catalog.poolWeights, Random(1))
        assertEquals(a1.toSet(), selector.simplestFirst(a1 + a2, order).toSet())
        // Once every A1 sentence has been seen, the next level opens.
        assertEquals(a2.toSet(), selector.simplestFirst(a2, order).toSet())
        // No order given: nothing is held back.
        assertEquals(a1 + a2, selector.simplestFirst(a1 + a2, emptyList()))
    }

    @Test
    fun theGroupOfTheWeekIsPreferredWhileItHasUnseenSentences() {
        val selector = PhraseSelector(catalog.poolWeights, Random(2))
        val group = catalog.categories[1]
        val unseen = catalog.phrases
        assertTrue(selector.focused(unseen, group.id).all { it.category.id == group.id })
        // A group with nothing unseen left does not block the learner.
        val others = unseen.filter { it.category.id != group.id }
        assertEquals(others, selector.focused(others, group.id))
        assertEquals(unseen, selector.focused(unseen, null))
    }

    @Test
    fun aBeginnersTrackClimbsFromTheShortestSentencesToTheLongest() {
        val selector = PhraseSelector(catalog.poolWeights, Random(3))
        val language = catalog.languages.first()
        val length = { p: Phrase -> ExerciseEngine.units(p.text(language)).size }
        val pool = catalog.phrases
        val easy = selector.easiest(pool, length)
        assertEquals((pool.size + 2) / 3, easy.size)
        assertTrue(easy.maxOf(length) <= pool.minus(easy.toSet()).minOf(length))
        // Used up, the next third opens: the climb goes on to harder sentences.
        val next = selector.easiest(pool - easy.toSet(), length)
        assertTrue(next.maxOf(length) >= easy.maxOf(length))
        assertEquals(pool, selector.easiest(pool, null))
    }

    @Test
    fun theFirstLessonsInterleaveGrammarTypesBeforeWeeklyScenesOpen() {
        val lessons = catalog.categories.take(2).map { it.id }
        val inLessons = catalog.phrases.filter { it.category.id in lessons }
        val selector = PhraseSelector(catalog.poolWeights, Random(1))
        val firstLesson = inLessons.filter { it.category.id == lessons[0] }
        val secondLesson = inLessons.filter { it.category.id == lessons[1] }
        // Nothing seen: starts from the first lesson.
        assertEquals(firstLesson.first(), selector.nextLessonSentence(catalog.phrases, lessons))
        // After 1 sentence in the first lesson, interleaves to the second lesson (fewer seen).
        assertEquals(
            secondLesson.first(),
            selector.nextLessonSentence(catalog.phrases - firstLesson.first(), lessons, mapOf(lessons[0] to 1))
        )
        // Both done: the lessons give nothing and the usual rules take over.
        assertEquals(null, selector.nextLessonSentence(catalog.phrases.filter { it.category.id !in lessons }, lessons))
        assertEquals(null, selector.nextLessonSentence(catalog.phrases, emptyList()))
    }

    @Test
    fun pickInterleavesLessonsAndAvoidsRepeatingGrammarInOneDay() {
        val lessons = catalog.categories.take(2).map { it.id }
        val firstLesson = catalog.phrases.filter { it.category.id == lessons[0] }
        val secondLesson = catalog.phrases.filter { it.category.id == lessons[1] }
        val seenFirst = row(firstLesson[0].id, firstSeen = dayStart + 1, nextReview = now + day, lastSeen = now - 3 * 3_600_000L)
        val picked = PhraseSelector(catalog.poolWeights, Random(2))
            .pick(catalog.phrases, mapOf(seenFirst.phraseId to seenFirst), now, dayStart, lessonOrder = lessons)
        assertEquals(secondLesson[0], picked)

        val language = catalog.languages.first()
        val grammarOf = { p: Phrase -> p.grammar(language) }
        val targetGrammar = grammarOf(catalog.phrases.first())
        val diverse = PhraseSelector(catalog.poolWeights, Random(2))
            .diverseGrammar(catalog.phrases, setOf(targetGrammar), grammarOf)
        assertTrue(diverse.none { grammarOf(it) == targetGrammar })
    }

    @Test
    fun skippedDueReviewDoesNotConsumeTodaysReviewQuota() {
        val skipped = catalog.phrases[0]
        val otherDue = catalog.phrases[1]
        // skipped was shown earlier today but never answered (nextReviewAt <= now), so it must not count as a completed review.
        val progress = listOf(
            row(skipped.id, firstSeen = now - 5 * day, nextReview = now - 2 * hour, lastSeen = now - 30 * 60_000L),
            row(otherDue.id, firstSeen = now - 5 * day, nextReview = now - 1 * hour, lastSeen = now - 4 * day)
        )
        repeat(20) { seed -> assertEquals(otherDue, pick(seed, progress)) }
    }

    @Test
    fun weeklyFocusAdvancesInDialogueOrderInsteadOfShuffling() {
        val sceneId = catalog.categories.first().id
        val scene = catalog.phrases.filter { it.category.id == sceneId }
        val selector = PhraseSelector(catalog.poolWeights, Random(7))
        // Turn 1: picks the opening line of the conversation.
        val first = selector.pick(catalog.phrases, emptyMap(), now, dayStart, focusCategoryId = sceneId)
        assertEquals(scene[0], first)
        // Turn 2: after turn 1 is seen, picks the direct reply in sequence.
        val seenFirst = row(scene[0].id, firstSeen = dayStart + 1, nextReview = now + day, lastSeen = now - 3 * hour)
        val second = selector.pick(catalog.phrases, mapOf(seenFirst.phraseId to seenFirst), now, dayStart, focusCategoryId = sceneId)
        assertEquals(scene[1], second)
    }

    @Test
    fun theNextLessonOpensOnlyWhenTheCurrentOneHasNoUnseenSentenceLeft() {
        val catalog = TestCatalog.catalog
        val zh = catalog.languages.first { it.startWith.isNotEmpty() }
        val sentences = catalog.phrases.filter { it.isSentence }
        val lessonOf = catalog.categories.associate { it.id to it.lesson }
        val selector = PhraseSelector(catalog.poolWeights, kotlin.random.Random(1))
        val first = selector.nextLessonSentence(sentences, zh.startWith)!!
        assertEquals(1, lessonOf[first.category.id])
        val withoutLesson1 = sentences.filter { lessonOf[it.category.id] != 1 }
        assertEquals(2, lessonOf[selector.nextLessonSentence(withoutLesson1, zh.startWith)!!.category.id])
    }
}
