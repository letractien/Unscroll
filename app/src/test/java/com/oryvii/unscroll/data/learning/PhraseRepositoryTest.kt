package com.oryvii.unscroll.data.learning

import com.oryvii.unscroll.ui.learning.TodayCardStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import kotlin.random.Random

class PhraseRepositoryTest {
    private val catalog = TestCatalog.catalog
    private val first = catalog.languages[0]
    private val second = catalog.languages[1]

    private class FakeDao : PhraseProgressDao {
        val rows = mutableMapOf<Pair<String, String>, PhraseProgress>()
        override suspend fun getAll(language: String) = rows.values.filter { it.language == language }
        override suspend fun get(phraseId: String, language: String) = rows[phraseId to language]
        override fun observeFavorites(): Flow<List<PhraseProgress>> = flowOf(rows.values.filter { it.favorite })
        override fun observeSeenSince(sinceMs: Long): Flow<List<PhraseProgress>> =
            flowOf(rows.values.filter { it.lastSeenAt >= sinceMs })
        override fun observeSeenKeys(): Flow<List<PhraseIdAndLanguage>> =
            flowOf(rows.values.filter { it.seenCount > 0 }.map { PhraseIdAndLanguage(it.phraseId, it.language) })
        override suspend fun upsert(progress: PhraseProgress) {
            rows[progress.phraseId to progress.language] = progress
        }
    }

    private val dao = FakeDao()
    private var settings = LearningSettings.default(catalog.languages)
    private var now = 1_700_000_000_000L

    private fun repository() = PhraseRepository(
        dao = dao,
        catalog = { catalog },
        settings = { settings },
        random = Random(7),
        clock = { now }
    )

    @Before
    fun resetProcessState() = PhraseRepository.forgetRecent()

    @Test
    fun doesNothingWhileDisabled() = runBlocking {
        settings = settings.copy(enabled = false)
        assertNull(repository().next())
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun recordsTheFirstViewInTheChosenLanguage() = runBlocking {
        settings = LearningSettings(true, setOf(second.tag))
        val shown = repository().next()!!
        assertEquals(second, shown.language)
        assertTrue(shown.references.isEmpty())
        val stored = dao.rows.getValue(shown.phrase.id to second.tag)
        assertEquals(1, stored.seenCount)
        assertEquals(now, stored.firstSeenAt)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun firstSessionAlternatesVocabularyAndSentences() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })
        val shown = List(12) {
            val phrase = checkNotNull(repo.next()).phrase
            repo.rate(phrase.id, chinese.tag, true)
            now++
            phrase
        }
        assertEquals(CategoryKind.WORD, shown[0].category.kind)
        // A sentence opens only once every course word it contains has been introduced.
        val lexicon = SentenceUnlock.lexicon(full.studyTrack(chinese, LearningSource.SAMPLES), chinese)
        shown.forEachIndexed { index, phrase ->
            if (phrase.isSentence) {
                val before = shown.take(index).map { it.id }.toSet()
                assertTrue(phrase.id, before.containsAll(SentenceUnlock.requiredWordIds(phrase, chinese, lexicon)))
            }
        }
        val firstWord = shown.first()
        assertTrue(shown.any { it.category.kind == CategoryKind.TYPING && it.text(chinese) == firstWord.text(chinese) })
    }

    @Test
    fun savedProgressResumesWithTheFirstUnseenPrioritizedWord() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val course = full.studyTrack(chinese, LearningSource.SAMPLES)
        val lessonWords = course.filter { it.category.lesson == 5 && it.category.kind == CategoryKind.WORD }
        val previouslySeen = lessonWords.take(1) + lessonWords.last()
        val yesterday = startOfStudyDay(now) - 60_000L
        for (card in course.filter { checkNotNull(it.category.lesson) < 5 } + previouslySeen) {
            dao.upsert(ReviewSchedule.firstSeen(card.id, chinese.tag, yesterday).copy(nextReviewAt = Long.MAX_VALUE))
        }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })

        val freshWords = List(12) {
            val shown = checkNotNull(repo.next())
            val isNew = shown.progress.seenCount == 1
            // Give an incorrect answer to confirm advancement is based on being shown the word.
            repo.rate(shown.phrase.id, chinese.tag, remembered = false)
            now += 1000L
            shown.phrase.takeIf { isNew && it.category.kind == CategoryKind.WORD }
        }.filterNotNull()

        assertTrue(freshWords.size >= 2)
        assertEquals(lessonWords.filter { it !in previouslySeen }.take(freshWords.size), freshWords)
        assertTrue(previouslySeen.all { dao.rows.getValue(it.id to chinese.tag).firstSeenAt == yesterday })
    }

    @Test
    fun thirtyCardsDoesNotOpenTheNextLessonBeforeTheLastReading() = runBlocking {
        now = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 1)
        }.timeInMillis
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val course = full.studyTrack(chinese, LearningSource.SAMPLES)
        val firstLesson = course.filter { it.category.lesson == 1 }
        val lastReading = firstLesson.last { it.category.kind == CategoryKind.TYPING }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })
        // Saved progress from later lessons does not skip missing cards in the current lesson.
        val futureCards = course.filter { it.category.lesson == 3 }.groupBy { it.category.kind }.values.flatMap { it.take(3) }
        (firstLesson.filter { it != lastReading } + futureCards).forEach {
            val progress = ReviewSchedule.firstSeen(it.id, chinese.tag, now - ReviewSchedule.intervalMs(1))
            dao.upsert(progress.copy(
                lastSeenAt = if (it.isSentence) now - 3 * 60 * 60 * 1000L else progress.lastSeenAt,
                reviewStage = 1,
                nextReviewAt = Long.MAX_VALUE
            ))
        }

        // The current lesson remains open while its vocabulary still has a reading to introduce.
        val seen = dao.rows.values.mapTo(HashSet()) { it.phraseId }
        // Sentences do not hold a lesson back: it is vocabulary and readings that open the next one.
        val items = firstLesson.count { it.introducesStudyItem && !it.isSentence }
        assertEquals(CourseLesson(1, items, items), CourseLesson.active(course, seen))
        val shown = checkNotNull(repo.next()).phrase
        assertEquals(lastReading.id, shown.id)
        repo.rate(shown.id, chinese.tag, true)
        assertEquals(2, checkNotNull(repo.next()).phrase.category.lesson)
        assertTrue(futureCards.all { dao.rows.getValue(it.id to chinese.tag).seenCount == 1 })
    }

    @Test
    fun laterLessonsSupplyOnlyDueReviewsWhileTheFirstLessonIsOpen() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val course = full.studyTrack(chinese, LearningSource.SAMPLES)
        val laterSentences = course.filter { it.category.lesson == 3 && it.isSentence }.take(2)
        val yesterday = startOfStudyDay(now) - 60_000L
        val due = ReviewSchedule.firstSeen(laterSentences[0].id, chinese.tag, yesterday).copy(nextReviewAt = now)
        val notDue = ReviewSchedule.firstSeen(laterSentences[1].id, chinese.tag, yesterday).copy(nextReviewAt = Long.MAX_VALUE)
        dao.upsert(due)
        dao.upsert(notDue)
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })

        val laterReviews = mutableListOf<String>()
        repeat(18) {
            val shown = checkNotNull(repo.next())
            if (shown.progress.seenCount == 1) {
                assertEquals(1, shown.phrase.category.lesson)
            } else if (shown.phrase.category.lesson != 1) {
                laterReviews += shown.phrase.id
            }
            repo.rate(shown.phrase.id, chinese.tag, true)
            now += 1_000L
        }
        assertEquals(listOf(due.phraseId), laterReviews)
        assertEquals(notDue, dao.get(notDue.phraseId, chinese.tag))
    }

    @Test
    fun completingALessonAtTheDailyLimitKeepsEarlierPracticeAvailable() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val firstLesson = full.studyTrack(chinese, LearningSource.SAMPLES).filter { it.category.lesson == 1 }
        val dayStart = startOfStudyDay(now)
        // Both allowances are used up: 30 new words and 30 new sentences.
        val newToday = (firstLesson.filter { it.category.kind == CategoryKind.WORD }.take(30) +
            firstLesson.filter { it.isSentence }.take(30)).mapTo(HashSet()) { it.id }
        for (phrase in firstLesson) {
            val firstSeen = if (phrase.id in newToday) dayStart else dayStart - 1
            dao.upsert(ReviewSchedule.firstSeen(phrase.id, chinese.tag, firstSeen).copy(nextReviewAt = Long.MAX_VALUE))
        }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })

        val practice = checkNotNull(repo.next())
        assertEquals(1, practice.phrase.category.lesson)
        assertEquals(2, practice.progress.seenCount)
        assertEquals(firstLesson.size, dao.rows.size)
    }

    @Test
    fun thirtyNewItemsPerDayStillAllowsPracticeAndDueReviews() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })
        val day = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val today = day.timeInMillis
        now = today + 60_000L
        val review = full.studyTrack(chinese, LearningSource.SAMPLES).first { it.isSentence }
        dao.upsert(ReviewSchedule.firstSeen(review.id, chinese.tag, today - ReviewSchedule.intervalMs(1)).copy(
            nextReviewAt = today + 2 * 60 * 60 * 1000L
        ))

        suspend fun pick(): Phrase {
            val card = checkNotNull(repo.next()).phrase
            repo.rate(card.id, chinese.tag, true)
            now += 1_000L
            return card
        }

        // The allowance counts new words; new sentences have an allowance of their own and open with their words.
        fun introductionsSince(start: Long) = dao.rows.values.filter {
            it.firstSeenAt >= start && full.phrase(it.phraseId)?.let { card -> card.introducesStudyItem && !card.isSentence } == true
        }.mapTo(HashSet()) { it.phraseId }

        val shown = mutableListOf<Phrase>()
        while (introductionsSince(today).size < 30 && shown.size < 300) shown += pick()
        assertEquals(30, introductionsSince(today).size)
        assertEquals(CategoryKind.entries.toSet(), shown.map { it.category.kind }.toSet())
        val earlier = shown.mapTo(HashSet()) { it.id }

        // An old sentence becomes due after the learner has used the whole allowance.
        now = today + 3 * 60 * 60 * 1000L
        val afterLimit = List(20) { pick() }
        assertTrue(review in afterLimit)
        assertTrue(afterLimit.any { !it.isSentence && it.id in earlier })
        assertEquals(30, introductionsSince(today).size)

        day.add(Calendar.DAY_OF_YEAR, 1)
        now = day.timeInMillis
        repeat(10) { pick() }
        assertTrue(introductionsSince(day.timeInMillis).isNotEmpty())
    }

    @Test
    fun theReadingOfAnIntroducedWordCanStartAfterTheNewItemLimit() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val course = full.studyTrack(chinese, LearningSource.SAMPLES)
        val word = course.first { it.category.kind == CategoryKind.WORD }
        val reading = course.first { it.category.kind == CategoryKind.TYPING && it.text(chinese) == word.text(chinese) }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 1) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })
        val today = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis
        now = today + 120_000L
        (listOf(word) + course.filter { it.isSentence }.take(2)).forEachIndexed { index, card ->
            dao.upsert(ReviewSchedule.firstSeen(card.id, chinese.tag, today + index).copy(
                reviewStage = 1,
                nextReviewAt = Long.MAX_VALUE
            ))
        }

        val pinyinPractice = checkNotNull(repo.next())
        assertEquals(reading.id, pinyinPractice.phrase.id)
        assertNull(TodayCardStatus.of(reading, pinyinPractice.progress, today))
        val seen = dao.rows.values.mapTo(HashSet()) { it.phraseId }
        assertEquals(CourseLesson(1, 1, course.count { it.category.lesson == 1 && it.introducesStudyItem && !it.isSentence }), CourseLesson.active(course, seen))
        repo.rate(reading.id, chinese.tag, true)
        val repeat = checkNotNull(repo.next())
        assertTrue(repeat.phrase.isSentence)
        assertTrue(repeat.progress.seenCount > 1)
        assertEquals(TodayCardStatus.NEW, TodayCardStatus.of(repeat.phrase, repeat.progress, today))
        val repeatedRating = checkNotNull(repo.rate(repeat.phrase.id, chinese.tag, true))
        assertEquals(repeat.progress.reviewStage, repeatedRating.reviewStage)
        assertEquals(repeat.progress.nextReviewAt, repeatedRating.nextReviewAt)
        assertEquals(3, dao.rows.values.count { full.phrase(it.phraseId)?.introducesStudyItem == true })
    }

    @Test
    fun aboveLimitHistoryStaysVisibleWithoutIntroducingMoreItems() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val course = full.studyTrack(chinese, LearningSource.SAMPLES)
        val dayStart = startOfStudyDay(now)
        now = dayStart + 120_000L
        val oldIntroductions = course.filter { it.category.kind == CategoryKind.WORD }.take(48) +
            course.filter { it.isSentence }.take(48)
        val pinyin = course.first { it.category.kind == CategoryKind.TYPING }
        for (phrase in oldIntroductions + pinyin) {
            dao.upsert(ReviewSchedule.firstSeen(phrase.id, chinese.tag, dayStart))
        }
        val config = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
        val repo = PhraseRepository(dao, { full }, { config }, Random(7), { now })

        repeat(12) {
            val shown = checkNotNull(repo.next())
            assertTrue(shown.phrase in oldIntroductions || !shown.phrase.introducesStudyItem)
            repo.rate(shown.phrase.id, chinese.tag, true)
            now += 1_000L
        }

        val statuses = dao.rows.values.groupingBy { row ->
            TodayCardStatus.of(checkNotNull(full.phrase(row.phraseId)), row, dayStart)
        }.eachCount()
        assertEquals(96, statuses[TodayCardStatus.NEW])
        assertTrue(checkNotNull(statuses[null]) >= 1)
        assertNull(statuses[TodayCardStatus.REVIEW])

        val earlierCard = ReviewSchedule.firstSeen(oldIntroductions.first().id, chinese.tag, dayStart - 1)
            .copy(lastSeenAt = now)
        assertEquals(TodayCardStatus.REVIEW, TodayCardStatus.of(oldIntroductions.first(), earlierCard, dayStart))
    }

    @Test
    fun reopeningWithinAMinuteKeepsThePhraseWithoutNewWrites() = runBlocking {
        val repo = repository()
        val firstShown = repo.next()!!
        now += 30_000
        val again = repo.next()!!
        assertEquals(firstShown.phrase, again.phrase)
        assertEquals(1, dao.rows.getValue(firstShown.phrase.id to first.tag).seenCount)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun picksANewPhraseOnceTheWindowHasPassed() = runBlocking {
        val repo = repository()
        val firstShown = repo.next()!!
        now += PhraseRepository.REUSE_WINDOW_MS + 1
        assertNotEquals(firstShown.phrase, repo.next()!!.phrase)
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun dismissingAnUnheardSentenceClearsReuseWithoutRatingIt() = runBlocking {
        val repo = repository()
        val shown = checkNotNull(repo.next())
        val otherLanguage = if (shown.language.tag == first.tag) second.tag else first.tag
        repo.dismissUnheard(shown.phrase.id, otherLanguage)
        assertEquals(shown.phrase, PhraseRepository.peekRecent(now)?.phrase)

        repo.dismissUnheard(shown.phrase.id, shown.language.tag)
        assertNull(PhraseRepository.peekRecent(now))
        assertEquals(shown.progress, repo.progress(shown.phrase.id, shown.language.tag))
        assertNotEquals(shown.phrase, repo.next()?.phrase)
    }

    @Test
    fun changingTheLanguageInvalidatesTheKeptPhrase() = runBlocking {
        val repo = repository()
        assertEquals(first, repo.next()!!.language)
        settings = LearningSettings(true, setOf(second.tag))
        now += 5_000
        val shown = repo.next()!!
        assertEquals(second, shown.language)
        assertNotNull(dao.rows[shown.phrase.id to second.tag])
    }

    @Test
    fun changingTheSourceInvalidatesTheKeptPhrase() = runBlocking {
        settings = LearningSettings(true, setOf(first.tag))
        val own = CustomPhrase("mine-1", first.tag, "My own sentence.", "Câu của tôi.")
        val merged = CustomPhrases.merge(catalog, listOf(own), "My sentences")
        val repo = PhraseRepository(dao, { merged }, { settings }, Random(7), { now })
        val sample = checkNotNull(repo.next())
        assertTrue(!sample.phrase.isCustom)

        settings = settings.withSettings(first.tag) { it.copy(source = LearningSource.MINE) }
        now += 5_000

        assertTrue(checkNotNull(repo.next()).phrase.isCustom)
        assertEquals(1, dao.get(sample.phrase.id, first.tag)?.seenCount)
    }

    @Test
    fun turningTheFeatureOffAndOnAgainWorks() = runBlocking {
        val repo = repository()
        repo.next()
        settings = settings.copy(enabled = false)
        assertNull(repo.next())
        settings = settings.copy(enabled = true)
        now += 5_000
        assertNotNull(repo.next())
    }

    @Test
    fun aLanguageThatLeftTheRegistryShowsNothingInsteadOfCrashing() = runBlocking {
        settings = LearningSettings(true, setOf("zz-ZZ"))
        assertNull(repository().next())
    }

    @Test
    fun bothLanguagesAlternateAndEachCardShowsOneLanguageOnly() = runBlocking {
        settings = LearningSettings(true, catalog.languages.map { it.tag }.toSet())
        val repo = repository()
        val shown = (1..6).map {
            now += PhraseRepository.REUSE_WINDOW_MS + 1
            repo.next()!!
        }
        shown.forEach { assertEquals(emptyList<StudyLanguage>(), it.references) }
        assertEquals(3, shown.count { it.language == first })
        assertEquals(3, shown.count { it.language == second })
    }

    @Test
    fun progressIsTrackedPerLanguage() = runBlocking {
        settings = LearningSettings(true, catalog.languages.map { it.tag }.toSet())
        val repo = repository()
        val shown = repo.next()!!
        repo.rate(shown.phrase.id, shown.language.tag, remembered = true)
        val other = if (shown.language == first) second else first
        assertNull(dao.rows[shown.phrase.id to other.tag])
        assertEquals(1, dao.rows.getValue(shown.phrase.id to shown.language.tag).reviewStage)
    }

    @Test
    fun rowsOfRemovedPhrasesDoNotSkewTheLanguageBalance() = runBlocking {
        settings = LearningSettings(true, catalog.languages.map { it.tag }.toSet())
        // Five rows of deleted sentences "seen today" in the first language. If they were counted, the
        // second language would look less used and win every time; ignored, the choice is a fair coin.
        val chosen = (1..40).map { seed ->
            PhraseRepository.forgetRecent()
            val staleDao = FakeDao()
            repeat(5) { staleDao.upsert(ReviewSchedule.firstSeen("deleted_$it", first.tag, now)) }
            PhraseRepository(staleDao, { catalog }, { settings }, Random(seed), { now }).next()!!.language
        }.toSet()
        assertEquals(setOf(first, second), chosen)
    }

    @Test
    fun ratingMovesTheScheduleAndPicksADifferentPhraseNext() = runBlocking {
        val repo = repository()
        val shown = repo.next()!!
        val rated = repo.rate(shown.phrase.id, first.tag, remembered = true)!!
        assertEquals(1, rated.reviewStage)
        assertEquals(now + 24 * 60 * 60 * 1000L, rated.nextReviewAt)
        now += 5_000
        assertNotEquals(shown.phrase, repo.next()!!.phrase)
    }

    @Test
    fun favoritesPersistAndCanBeCleared() = runBlocking {
        val repo = repository()
        val shown = repo.next()!!
        assertEquals(true, repo.setFavorite(shown.phrase.id, first.tag, true)!!.favorite)
        assertEquals(true, dao.rows.getValue(shown.phrase.id to first.tag).favorite)
        assertEquals(false, repo.setFavorite(shown.phrase.id, first.tag, false)!!.favorite)
        assertNull(repo.setFavorite("unknown_001", first.tag, true))
    }

    @Test
    fun eachLanguageOnlyShowsSentencesOfItsOwnTrack() = runBlocking {
        val tracked = catalog.languages.map { it.copy(levels = listOf(Level.A1)) }
        val trackedCatalog = Catalog(catalog.meaningLanguage, tracked, catalog.pools, catalog.categories, catalog.phrases)
        settings = LearningSettings(true, tracked.map { it.tag }.toSet())
        tracked.forEach { language -> settings = settings.withSettings(language.tag) { it.copy(dailyNew = 30) } }
        val repo = PhraseRepository(
            dao = dao, catalog = { trackedCatalog }, settings = { settings }, random = Random(5), clock = { now }
        )
        repeat(30) {
            now += PhraseRepository.REUSE_WINDOW_MS + 1
            val shown = repo.next()!!
            assertTrue("${shown.phrase.id} is level ${shown.phrase.level} for ${shown.language.tag}", shown.language.allows(shown.phrase.level(shown.language)))
        }
    }

    @Test
    fun newSentencesComeLessonByLessonAndTheGroupsOfOneLessonTakeTurns() = runBlocking {
        val withLessons = catalog.languages.first { it.startWith.isNotEmpty() }
        settings = LearningSettings(true, setOf(withLessons.tag))
        settings = settings.withSettings(withLessons.tag) { it.copy(dailyNew = LearningSettings.DAILY_CHOICES.last()) }
        val repository = repository()
        val lessonOf = catalog.categories.associate { it.id to it.lesson }
        val firstLesson = lessonOf.values.filterNotNull().min()
        val inFirstLesson = catalog.phrases.count { lessonOf[it.category.id] == firstLesson }
        val shownCategories = mutableListOf<String>()
        // Fewer new sentences than the first lesson has, within the first days (nothing is due for review yet).
        repeat(minOf(inFirstLesson, LearningSettings.DAILY_CHOICES.last())) {
            val shown = repository.next()!!
            shownCategories += shown.phrase.category.id
            repository.rate(shown.phrase.id, shown.language.tag, true)
            PhraseRepository.forgetRecent()
            now += 125 * 60 * 1000L // past the repeat cooldown, before the first reviews fall due
        }
        assertTrue(shownCategories.all { lessonOf[it] == firstLesson })
        assertTrue(shownCategories.toSet().size >= 5) // the groups of the lesson take turns
    }

    @Test
    fun twoLanguagesTakeTurnsAcrossDays() = runBlocking {
        settings = LearningSettings(true, setOf(first.tag, second.tag))
        val repository = repository()
        val languages = mutableListOf<String>()
        repeat(24) {
            val shown = repository.next()!!
            languages += shown.language.tag
            repository.rate(shown.phrase.id, shown.language.tag, true)
            PhraseRepository.forgetRecent()
            now += 3 * 60 * 60 * 1000L
        }
        // Strictly one after the other when both have room in their daily limits.
        assertTrue(languages.zipWithNext().all { (a, b) -> a != b })
        assertEquals(languages.size / 2, languages.count { it == first.tag })
    }
}
