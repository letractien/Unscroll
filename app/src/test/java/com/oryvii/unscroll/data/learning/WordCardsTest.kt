package com.oryvii.unscroll.data.learning

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Recognition introduces each word before its reading. Sentences have their own practice turns. */
class WordCardsTest {
    private val catalog = TestCatalog.full
    private val chinese = catalog.languages.first { it.readingSystem != null }
    private val english = catalog.languages.first { it.readingSystem == null }
    private val words = catalog.phrases.filter { it.category.kind == CategoryKind.WORD && it.supports(chinese) }
    private val typing = catalog.phrases.filter { it.category.kind == CategoryKind.TYPING }

    private fun answered(phrase: Phrase, stage: Int = 1) = PhraseProgress(phrase.id, chinese.tag, 0L, 0L, 1, stage, Long.MAX_VALUE)

    @Test
    fun everyTaiwanMandarinWordHasAReadingCard() {
        assertTrue(words.isNotEmpty())
        assertEquals(words.size, typing.size)
        assertEquals(words.map { it.text(chinese) }, typing.map { it.text(chinese) })
        (words + typing).forEach { assertFalse(it.supports(english)) }
        assertTrue(catalog.studyTrack(english, LearningSource.SAMPLES).none { it.category.kind == CategoryKind.TYPING })
    }

    @Test
    fun eachLessonStartsWithItsCoreWordsThenSecondaryWords() {
        val seen = HashSet<String>()
        for (lesson in 1..5) {
            val file = File("../tools/lessons/bai_${lesson.toString().padStart(2, '0')}.json")
            val specification = file.reader().use { JsonParser.parseReader(it).asJsonObject }
            val vocabulary = (specification.getAsJsonArray("vocabulary").toList() +
                specification.getAsJsonArray("supplementalVocabulary")?.toList().orEmpty())
                .map { it.asJsonArray[0].asString }.filter { seen.add(it) }
            val priority = specification.getAsJsonObject("wordPriority")
            val core = priority.getAsJsonArray("core").map { it.asString }
            val secondary = priority.getAsJsonArray("secondary").map { it.asString }
            assertTrue("Lesson $lesson needs both priority groups", core.isNotEmpty() && secondary.isNotEmpty())
            val expected = core + secondary + (vocabulary - (core + secondary).toSet())
            val actual = words.filter { it.category.lesson == lesson }.map { it.text(chinese) }
            assertEquals("Lesson $lesson study order", expected, actual)
        }
    }

    @Test
    fun everyWordCardHasThreeWrongWordsAndOneMeaning() {
        val textsByLesson = words.groupBy { it.category.lesson }
            .mapValues { (_, cards) -> cards.mapTo(HashSet()) { it.text(chinese) } }
        (words + typing).forEach { word ->
            val wrong = word.distractors(chinese)
            assertEquals(word.id, 3, wrong.size)
            assertFalse(word.id, word.text(chinese) in wrong)
            assertEquals(word.id, 3, word.distractorReadings(chinese).size)
            assertTrue(word.id, textsByLesson.getValue(word.category.lesson).containsAll(wrong))
        }
        // Two words of one lesson may not share a meaning, or the cue would fit both.
        words.groupBy { it.category.id }.forEach { (category, cards) ->
            val repeated = cards.groupBy { it.meaning.lowercase() }.filterValues { it.size > 1 }.keys
            assertTrue("$category repeats $repeated", repeated.isEmpty())
        }
    }

    @Test
    fun theReadingOfAWordCanBeTypedAndHasTheExpectedSyllableCount() {
        (words + typing).forEach { card ->
            val reading = card.reading(chinese)!!
            assertTrue(card.id, ExerciseEngine.canTypeReading(card, chinese))
            val expected = TestRules.rules.withoutErhuaSuffix(card.text(chinese)).length
            assertEquals(card.id, expected, reading.split(' ').size)
            assertTrue(card.id, PinyinAnswer.matches(reading, listOf(reading)))
        }
    }

    @Test
    fun aReadingFollowsItsOwnWordAndStaysAvailableAfterAMiss() {
        val word = words.first()
        val reading = typing.first()
        val vocabulary = words + typing
        assertEquals(words, WordPractice.cards(vocabulary, chinese, emptyMap()))
        val right = mapOf(word.id to answered(word))
        assertEquals(listOf(word, reading, words[1]), WordPractice.cards(vocabulary, chinese, right).take(3))
        val missed = mapOf(word.id to answered(word, stage = 0))
        assertEquals(words, WordPractice.cards(vocabulary, chinese, missed))
        assertEquals(
            listOf(word, reading, words[1]),
            WordPractice.cards(vocabulary, chinese, missed + (reading.id to answered(reading))).take(3)
        )
    }

    @Test
    fun newWordsComeInTheOrderTheyAreWritten() {
        val selector = PhraseSelector(catalog.poolWeights, Random(1))
        val first = selector.pick(words, emptyMap(), now = 1_000L, dayStart = 0L, inOrder = true)
        assertEquals(words.first().id, first.id)
        val second = selector.pick(
            words, mapOf(first.id to PhraseProgress(first.id, chinese.tag, 1_000L, 1_000L, 1, 1, Long.MAX_VALUE)),
            now = 2_000L + PhraseSelector.REPEAT_COOLDOWN_MS, dayStart = 0L, inOrder = true
        )
        assertEquals(words[1].id, second.id)
    }

    @Test
    fun wordPracticeUsesBothDirectionsAndWritingOnTheFirstDayAndInReview() {
        assertEquals(listOf(ExerciseMode.CHOOSE), ExerciseEngine.wordModesFor(CategoryKind.WORD, 0, 5))
        for ((seenCount, mode) in listOf(ExerciseMode.MEANING, ExerciseMode.HAN, ExerciseMode.CHOOSE).withIndex()) {
            assertEquals(mode, ExerciseEngine.wordModesFor(CategoryKind.WORD, 1, seenCount + 2, introducedToday = true).first())
        }
        assertEquals(ExerciseMode.MEANING, ExerciseEngine.wordModesFor(CategoryKind.WORD, 1, 4).first())
        assertEquals(ExerciseMode.HAN, ExerciseEngine.wordModesFor(CategoryKind.WORD, 2, 4).first())
        assertEquals(ExerciseMode.CHOOSE, ExerciseEngine.wordModesFor(CategoryKind.WORD, 2, 5).first())
        assertEquals(ExerciseMode.PINYIN, ExerciseEngine.wordModesFor(CategoryKind.TYPING, 0, 1, introducedToday = true).first())
        assertEquals(ExerciseMode.CHOOSE, ExerciseEngine.wordModesFor(CategoryKind.TYPING, 3, 9).last())
    }

    @Test
    fun theOptionsOfAWordAreTheWordAndItsThreeWrongWords() {
        val word = words.first()
        val options = ExerciseEngine.options(word, catalog.phrases, chinese, hard = false, Random(3))
        assertEquals(4, options.size)
        assertEquals(1, options.count { it == word.text(chinese) })
        assertNotEquals(word.text(chinese), options.filter { it != word.text(chinese) }.firstOrNull())
    }

    @Test
    fun readingAWordUsesTheMeaningsOfItsThreeReviewedAlternatives() {
        val byText = words.associateBy { it.text(chinese) }
        for (word in words) {
            val alternatives = word.distractors(chinese).map { byText.getValue(it).meaning }
            val options = ExerciseEngine.meaningOptions(word, words, Random(1))
            assertEquals(word.id, (alternatives + word.meaning).toSet(), options.toSet())
            assertEquals(word.id, 4, options.toSet().size)
        }
    }
}
