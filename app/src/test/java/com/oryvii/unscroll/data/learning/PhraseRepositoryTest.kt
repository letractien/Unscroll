package com.oryvii.unscroll.data.learning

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
    fun everyWordThenEveryReadingThenTheSentencesAndWordsIgnoreTheDailyAmount() = runBlocking {
        val full = TestCatalog.full
        val chinese = full.languages.first { it.readingSystem == "pinyin" }
        val repo = PhraseRepository(dao, { full }, { LearningSettings(true, setOf(chinese.tag)) }, Random(7), { now })
        val words = full.phrases.count { it.category.kind == CategoryKind.WORD }
        val shown = List(words * 2 + 3) {
            val phrase = checkNotNull(repo.next()).phrase
            repo.rate(phrase.id, chinese.tag, true)
            PhraseRepository.forgetRecent()
            now += 1_000L // all within the first days: nothing is due for review yet
            phrase
        }
        // Far more cards than a day's amount of new sentences, and not one sentence among them.
        assertTrue(shown.take(words).all { it.category.kind == CategoryKind.WORD })
        assertEquals(words, shown.take(words).distinctBy { it.id }.size)
        assertTrue(shown.drop(words).take(words).all { it.category.kind == CategoryKind.TYPING })
        assertEquals(words, shown.drop(words).take(words).distinctBy { it.id }.size)
        assertTrue(shown.drop(words * 2).any { it.isSentence })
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
    fun aLanguageWithLessonsInterleavesAcrossItsStarterLessons() = runBlocking {
        val withLessons = catalog.languages.first { it.startWith.isNotEmpty() }
        settings = LearningSettings(true, setOf(withLessons.tag))
        // Enough new sentences a day to reach every lesson, however many there are.
        settings = settings.withSettings(withLessons.tag) { it.copy(dailyNew = LearningSettings.DAILY_CHOICES.last()) }
        val repository = repository()
        val shownCategories = mutableListOf<String>()
        // A day brings at most the largest daily amount of new sentences, so that many lessons can be reached.
        val reachable = minOf(withLessons.startWith.size, LearningSettings.DAILY_CHOICES.last())
        repeat(reachable) {
            val shown = repository.next()!!
            shownCategories += shown.phrase.category.id
            // An unanswered sentence stays due and would take every later turn.
            repository.rate(shown.phrase.id, shown.language.tag, true)
            PhraseRepository.forgetRecent()
            now += 1000L
        }
        assertTrue(shownCategories.all { it in withLessons.startWith })
        assertEquals(withLessons.startWith.first(), shownCategories.first())
        assertTrue(shownCategories.toSet().size >= reachable - 2)
    }

    @Test
    fun twoLanguagesTakeTurnsOneSentenceEachAndKeepComingBackAfterTheirNewSentencesAreUsedUp() = runBlocking {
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
        // Strictly one after the other, also after the 5 new sentences of each language of the day are used up.
        assertTrue(languages.zipWithNext().all { (a, b) -> a != b })
        assertEquals(languages.size / 2, languages.count { it == first.tag })
    }
}
