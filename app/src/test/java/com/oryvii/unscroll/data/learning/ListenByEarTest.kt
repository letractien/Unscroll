package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Listening questions answered in writing: by ear there must still be exactly one right answer. */
class ListenByEarTest {
    private val catalog = TestCatalog.catalog
    private val chinese = catalog.languages.first { it.hasReading }
    private val pool = catalog.phrases.filter { it.supports(chinese) && it.isSentence }

    private fun questions(kind: ListenAnswer) =
        pool.mapNotNull { target -> ExerciseEngine.listenByEar(target, pool, chinese, kind, Random(7))?.let { target to it } }

    @Test
    fun aLanguageWithoutAReadingIsOnlyAskedForTheMeaning() {
        for (seen in 0..5) {
            assertEquals(listOf(ListenAnswer.MEANING), ExerciseEngine.listenAnswersFor(seen, hasReading = false))
        }
    }

    @Test
    fun theThreeKindsTakeTurnsAndNoneIsLeftOut() {
        val firsts = (0..5).map { ExerciseEngine.listenAnswersFor(it, hasReading = true).first() }
        assertEquals(ListenAnswer.entries.toSet(), firsts.toSet())
        for (seen in 0..5) {
            assertEquals(ListenAnswer.entries.toSet(), ExerciseEngine.listenAnswersFor(seen, hasReading = true).toSet())
        }
    }

    @Test
    fun meaningHasNoByEarQuestion() {
        val target = pool.first()
        assertEquals(null, ExerciseEngine.listenByEar(target, pool, chinese, ListenAnswer.MEANING, Random(1)))
    }

    @Test
    fun theWrittenSentencesHaveOneRightAnswerByEar() {
        val made = questions(ListenAnswer.HAN)
        assertTrue("some sentences must be askable by ear", made.isNotEmpty())
        for ((target, question) in made) {
            val sentence = target.text(chinese)
            assertEquals(target.id, ExerciseEngine.OPTION_COUNT, question.options.size)
            assertEquals(target.id, question.options.size, question.options.toSet().size)
            assertEquals(sentence, question.target)
            assertTrue(target.id, sentence in question.options)
            val accepted = listOf(checkNotNull(target.reading(chinese))) + target.alternativeReadings(chinese)
            question.options.filter { it != sentence }.forEach { other ->
                val reading = checkNotNull(question.readings[other]) { "${target.id}: no reading for $other" }
                assertFalse("${target.id}: '$other' sounds like the answer", PinyinAnswer.matches(reading, accepted))
            }
            question.options.forEach { assertNotNull(question.readings[it]) }
        }
    }

    @Test
    fun theReadingOptionsAreDistinctAndOnlyTheTargetIsRight() {
        val made = questions(ListenAnswer.PINYIN)
        assertTrue("some sentences must be askable by ear", made.isNotEmpty())
        for ((target, question) in made) {
            assertEquals(target.id, ExerciseEngine.OPTION_COUNT, question.options.size)
            assertEquals(target.reading(chinese), question.target)
            assertTrue(target.id, question.target in question.options)
            assertTrue(question.readings.isEmpty())
            val accepted = listOf(checkNotNull(target.reading(chinese))) + target.alternativeReadings(chinese)
            // Exactly one option is right: no other sounds like the target or any accepted alternative.
            val right = question.options.count { PinyinAnswer.matches(it, accepted) }
            assertEquals(target.id, 1, right)
            for (i in question.options.indices) for (j in i + 1 until question.options.size) {
                assertFalse(
                    "${target.id}: two options sound the same",
                    PinyinAnswer.matches(question.options[i], listOf(question.options[j]))
                )
            }
        }
    }
}
