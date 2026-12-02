package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Recognition introduces each word before its reading. Sentences have their own practice turns. */
class WordCardsTest {
    private val catalog = TestCatalog.full
    private val chinese = catalog.languages.first { it.readingSystem != null }
    private val english = catalog.languages.first { it.readingSystem == null }
    private val words = catalog.phrases.filter { it.category.kind == CategoryKind.WORD }
    private val typing = catalog.phrases.filter { it.category.kind == CategoryKind.TYPING }

    private fun answered(phrase: Phrase, stage: Int = 1) = PhraseProgress(phrase.id, chinese.tag, 0L, 0L, 1, stage, Long.MAX_VALUE)

    @Test
    fun onlyTheLanguageWithWordCardsHasThemAndEveryWordHasAReadingCard() {
        assertTrue(words.isNotEmpty())
        assertEquals(words.size, typing.size)
        assertEquals(words.map { it.text(chinese) }, typing.map { it.text(chinese) })
        (words + typing).forEach { assertFalse(it.supports(english)) }
        assertTrue(catalog.studyTrack(english, LearningSource.SAMPLES).none { !it.isSentence })
    }

    @Test
    fun everyWordCardHasThreeWrongWordsAndOneMeaning() {
        words.forEach { word ->
            val wrong = word.distractors(chinese)
            assertEquals(word.id, 3, wrong.size)
            assertFalse(word.id, word.text(chinese) in wrong)
            assertEquals(word.id, 3, word.distractorReadings(chinese).size)
            assertTrue(word.id, catalog.phrases.any { it.text(chinese) in wrong })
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
    fun everyWordThenEveryReadingThenTheSentences() {
        val vocabulary = words + typing
        val sentences = catalog.phrases.filter { it.isSentence }
        val none = WordPractice.plan(vocabulary, sentences, emptyMap())
        assertEquals(WordPractice.WORDS, none.stage)
        assertTrue(none.inOrder)
        assertEquals(words, none.track)

        val almost = words.dropLast(1).associate { it.id to answered(it) }
        assertEquals(WordPractice.WORDS, WordPractice.plan(vocabulary, sentences, almost).stage)

        val wordsDone = words.associate { it.id to answered(it) }
        val readings = WordPractice.plan(vocabulary, sentences, wordsDone)
        assertEquals(WordPractice.READINGS, readings.stage)
        assertTrue(readings.track.none { it.isSentence })

        val allDone = wordsDone + typing.associate { it.id to answered(it) }
        val last = WordPractice.plan(vocabulary, sentences, allDone)
        assertEquals(WordPractice.SENTENCES, last.stage)
        assertFalse(last.inOrder)
        assertTrue(sentences.all { it in last.track })
    }

    @Test
    fun aMissedCardLaterNeverSendsTheLearnerBackAStage() {
        val vocabulary = words + typing
        val sentences = catalog.phrases.filter { it.isSentence }
        val missed = words.associate { it.id to answered(it, stage = 0) }
        assertEquals(WordPractice.WORDS, WordPractice.plan(vocabulary, sentences, missed).stage)
        assertEquals(
            WordPractice.SENTENCES,
            WordPractice.plan(vocabulary, sentences, missed, reached = WordPractice.SENTENCES).stage
        )
    }

    @Test
    fun aLanguageWithoutWordCardsStudiesSentencesAtOnce() {
        val sentences = catalog.phrases.filter { it.isSentence }
        assertEquals(WordPractice.SENTENCES, WordPractice.plan(emptyList(), sentences, emptyMap()).stage)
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
    fun aWordIsPickedFromWordsThenReadFromTheWordTheOtherWayAndATypingCardAsksTheReading() {
        assertEquals(listOf(ExerciseMode.CHOOSE), ExerciseEngine.wordModesFor(CategoryKind.WORD, 0, 5))
        assertEquals(ExerciseMode.MEANING, ExerciseEngine.wordModesFor(CategoryKind.WORD, 1, 4).first())
        assertEquals(ExerciseMode.HAN, ExerciseEngine.wordModesFor(CategoryKind.WORD, 2, 4).first())
        assertEquals(ExerciseMode.CHOOSE, ExerciseEngine.wordModesFor(CategoryKind.WORD, 2, 5).first())
        assertEquals(ExerciseMode.PINYIN, ExerciseEngine.wordModesFor(CategoryKind.TYPING, 0, 1).first())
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
}
