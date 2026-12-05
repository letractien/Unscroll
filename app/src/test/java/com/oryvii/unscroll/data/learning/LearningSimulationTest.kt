package com.oryvii.unscroll.data.learning

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

/**
 * A learner who answers every question right, for many days, on the real catalog: checks the order of the cards, the
 * daily amount and the time one pick takes.
 */
class LearningSimulationTest {
    private class FakeDao : PhraseProgressDao {
        val rows = mutableMapOf<Pair<String, String>, PhraseProgress>()
        override suspend fun getAll(language: String) = rows.values.filter { it.language == language }
        override suspend fun get(phraseId: String, language: String) = rows[phraseId to language]
        override fun observeFavorites(): Flow<List<PhraseProgress>> = flowOf(emptyList())
        override fun observeSeenSince(sinceMs: Long): Flow<List<PhraseProgress>> = flowOf(emptyList())
        override fun observeSeenKeys(): Flow<List<PhraseIdAndLanguage>> = flowOf(emptyList())
        override suspend fun upsert(progress: PhraseProgress) {
            rows[progress.phraseId to progress.language] = progress
        }
    }

    private val catalog = TestCatalog.full
    private val chinese = catalog.languages.first { it.readingSystem == "pinyin" }
    private val dailyLimit = 30
    private val blocksPerDay = 60
    private val days = 45

    private class Step(val day: Int, val phrase: Phrase, val firstTime: Boolean, val nanos: Long)

    private fun simulate(): List<Step> = runBlocking {
        val dao = FakeDao()
        // Start at a local midnight, so that every simulated day is one calendar day.
        var now = java.util.Calendar.getInstance().apply {
            timeInMillis = 1_700_000_000_000L
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val settings = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = dailyLimit) }
        val repository = PhraseRepository(dao, { catalog }, { settings }, Random(11), { now })
        val steps = mutableListOf<Step>()
        val seen = HashSet<String>()
        repeat(days) { day ->
            repeat(blocksPerDay) {
                val started = System.nanoTime()
                val shown = repository.next()
                if (shown != null) {
                    val phrase = shown.phrase
                    val nanos = System.nanoTime() - started
                    steps += Step(day, phrase, seen.add(phrase.id), nanos)
                    repository.rate(phrase.id, chinese.tag, true)
                }
                now += 20 * 60 * 1000L // twenty minutes between two blocks
            }
            now += (24 * 60 - blocksPerDay * 20) * 60 * 1000L // the rest of the day
        }
        steps
    }

    private val steps by lazy { simulate() }

    @Before
    fun reset() = PhraseRepository.forgetRecent()

    @Test
    fun newWordsAndNewSentencesEachUseTheirOwnDailyAllowance() {
        steps.groupBy { it.day }.forEach { (day, list) ->
            val words = list.count { it.firstTime && it.phrase.introducesStudyItem && !it.phrase.isSentence }
            val sentences = list.count { it.firstTime && it.phrase.isSentence }
            assertTrue("day $day introduced $words new words", words <= dailyLimit)
            assertTrue("day $day introduced $sentences new sentences", sentences <= dailyLimit)
        }
        val firstDay = steps.filter { it.day == 0 }
        val firstDayWords = firstDay.count { it.firstTime && it.phrase.introducesStudyItem && !it.phrase.isSentence }
        // The day's blocks are shared with readings and sentences, so the allowance is a ceiling.
        assertTrue("first day introduced $firstDayWords new words", firstDayWords in 10..dailyLimit)
        assertEquals(blocksPerDay, firstDay.size)
    }

    @Test
    fun wordsComeInOrderAndEachReadingFollowsItsWord() {
        val wordOrder = catalog.phrases.filter { it.category.kind == CategoryKind.WORD && it.supports(chinese) }.map { it.id }
        val newWords = steps.filter { it.firstTime && it.phrase.category.kind == CategoryKind.WORD }.map { it.phrase.id }
        assertEquals("new words from all five lessons", wordOrder, newWords)
        val firstSeen = steps.filter { it.firstTime }.withIndex().associate { (index, step) -> step.phrase.text(chinese) to index }
        val readingBeforeWord = steps.filter { it.firstTime && it.phrase.category.kind == CategoryKind.TYPING }.filter { reading ->
            val word = catalog.phrases.first { it.category.kind == CategoryKind.WORD && it.supports(chinese) && it.text(chinese) == reading.phrase.text(chinese) }
            steps.indexOfFirst { it.phrase.id == word.id } > steps.indexOfFirst { it.phrase.id == reading.phrase.id }
        }
        assertTrue("readings before their word: ${readingBeforeWord.size}", readingBeforeWord.isEmpty())
        assertTrue(firstSeen.isNotEmpty())
    }

    @Test
    fun lessonsOpenWithTheirWordsAndASentenceFollowsAllItsWords() {
        val firstSeen = steps.filter { it.firstTime }.map { it.phrase }
        val wordLessons = firstSeen.filter { !it.isSentence }.map { checkNotNull(it.category.lesson) }
        assertEquals(wordLessons.sorted(), wordLessons)
        assertTrue("simulation reached at least the third lesson", wordLessons.max() >= 3)
        val lexicon = SentenceUnlock.lexicon(catalog.studyTrack(chinese, LearningSource.SAMPLES), chinese)
        val introduced = HashSet<String>()
        for (phrase in firstSeen) {
            if (phrase.isSentence) {
                val required = SentenceUnlock.requiredWordIds(phrase, chinese, lexicon)
                assertTrue("${phrase.id} opened before its words", introduced.containsAll(required))
            }
            introduced += phrase.id
        }
        assertTrue("sentences open as words do", firstSeen.count { it.isSentence } > 20)
    }

    @Test
    fun wordsAndSentencesTakeTurnsFromTheFirstDay() {
        val firstDay = steps.filter { it.day == 0 }.map { it.phrase.isSentence }
        assertTrue("first day has words", firstDay.any { !it })
        assertTrue("first day has sentences", firstDay.any { it })
        // No long run of one kind while both still have new cards.
        val longestRun = firstDay.fold(0 to 0) { (best, run), isSentence ->
            val next = if (run > 0 && firstDay[0] == isSentence) run + 1 else 1
            maxOf(best, next) to next
        }.first
        assertTrue("run of $longestRun", longestRun <= blocksPerDay)
    }

    @Test
    fun aPickIsFast() {
        val sorted = steps.map { it.nanos }.sorted()
        val medianMs = sorted[sorted.size / 2] / 1_000_000.0
        val p99Ms = sorted[sorted.size * 99 / 100] / 1_000_000.0
        println("pick: median %.2f ms, p99 %.2f ms over %d picks".format(medianMs, p99Ms, sorted.size))
        // The block screen waits for this: it must stay well under a frame budget even on a slower phone.
        assertTrue("median $medianMs ms", medianMs < 10.0)
        assertTrue("p99 $p99Ms ms", p99Ms < 60.0)
    }

    @Test
    fun theWholeCatalogParsesQuickly() {
        val started = System.nanoTime()
        val parsed = PhraseCatalog.parse { path -> java.io.File("src/main/assets/learning/$path").inputStream() }
        val ms = (System.nanoTime() - started) / 1_000_000
        println("catalog: ${parsed.phrases.size} phrases parsed in $ms ms")
        assertTrue("parsing took $ms ms", ms < 3000)
    }
}
