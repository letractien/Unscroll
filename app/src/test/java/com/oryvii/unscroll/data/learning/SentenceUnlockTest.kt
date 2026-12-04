package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceUnlockTest {
    private val catalog = TestCatalog.full
    private val chinese = catalog.languages.first { it.readingSystem == "pinyin" }
    private val course = catalog.studyTrack(chinese, LearningSource.SAMPLES)
    private val lexicon = SentenceUnlock.lexicon(course, chinese)
    private val sentences = course.filter { it.isSentence }

    @Test
    fun aSentenceStaysLockedUntilEveryCourseWordInItIsIntroduced() {
        val sentence = sentences.first { SentenceUnlock.requiredWordIds(it, chinese, lexicon).size >= 2 }
        val required = SentenceUnlock.requiredWordIds(sentence, chinese, lexicon).toList()
        assertFalse(SentenceUnlock.isUnlocked(sentence, chinese, lexicon, emptySet(), 1))
        assertFalse(SentenceUnlock.isUnlocked(sentence, chinese, lexicon, required.dropLast(1).toSet(), 1))
        assertTrue(SentenceUnlock.isUnlocked(sentence, chinese, lexicon, required.toSet(), 1))
    }

    @Test
    fun charactersThatAreNotCourseWordsNeverBlockASentence() {
        // A name or a suffix is not a word of the course: only the course words matter.
        val sentence = sentences.first { ExerciseEngine.hanChunks(it.text(chinese), lexicon.keys).any { chunk -> chunk.text !in lexicon } }
        val required = SentenceUnlock.requiredWordIds(sentence, chinese, lexicon)
        assertTrue(required.isNotEmpty())
        assertTrue(SentenceUnlock.isUnlocked(sentence, chinese, lexicon, required, 1))
    }

    @Test
    fun wordsAreCutLongestFirstSoAKnownCompoundIsOneWord() {
        val compound = lexicon.keys.first { it.length > 1 }
        val single = lexicon.keys.first { it == compound.take(1) }.takeIf { it in lexicon }
        val sentence = sentences.firstOrNull { compound in it.text(chinese) }
        assertNotNull(sentence)
        val required = SentenceUnlock.requiredWordIds(checkNotNull(sentence), chinese, lexicon)
        assertTrue(lexicon.getValue(compound) in required)
        assertEquals(null, single?.let { if (lexicon.getValue(it) in required && it == compound.take(1)) it else null })
    }

    @Test
    fun noSentenceNeedsAWordOfAnotherLessonToFinishALesson() {
        // Sentences are not counted by a lesson, so one that needs later words cannot hold the next lesson back.
        val words = course.filter { !it.isSentence }
        val allWordsOfLessonOne = words.filter { it.category.lesson == 1 && it.introducesStudyItem }.map { it.id }.toSet()
        val lesson = CourseLesson.active(course, allWordsOfLessonOne + words.filter { it.category.lesson == 1 }.map { it.id })
        assertEquals(2, lesson?.number)
    }

    @Test
    fun sentencesWithAWordLearnedTodayComeFirst() {
        val dayStart = 1_000_000L
        val withWords = sentences.filter { SentenceUnlock.requiredWordIds(it, chinese, lexicon).isNotEmpty() }
        val anchor = withWords.first()
        val word = SentenceUnlock.requiredWordIds(anchor, chinese, lexicon).first()
        fun row(id: String, firstSeen: Long) = ReviewSchedule.firstSeen(id, chinese.tag, firstSeen)
        val openable = listOf(anchor) + withWords.filter { s ->
            word !in SentenceUnlock.requiredWordIds(s, chinese, lexicon)
        }.take(3)

        val today = mapOf(word to row(word, dayStart))
        assertEquals(
            openable.filter { word in SentenceUnlock.requiredWordIds(it, chinese, lexicon) },
            SentenceUnlock.preferAnchored(openable, chinese, lexicon, today, dayStart)
        )
        val yesterday = mapOf(word to row(word, dayStart - 1))
        assertEquals(openable, SentenceUnlock.preferAnchored(openable, chinese, lexicon, yesterday, dayStart))
    }
}
