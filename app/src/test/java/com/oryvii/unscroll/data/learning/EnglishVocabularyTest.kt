package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishVocabularyTest {
    @Test
    fun builtInEnglishUsesTheSameWordCardsForPracticeAndTheVocabularyPanel() {
        val catalog = TestCatalog.full
        val language = catalog.languages.single { it.tag == "en-US" }
        val track = catalog.studyTrack(language, LearningSource.SAMPLES)
        val words = track.filter { it.category.kind == CategoryKind.WORD }
        val reference = checkNotNull(VocabularyReference.fromWordCards(language, track))

        assertTrue(SentenceUnlock.usesWordsFirst(track))
        assertEquals((1..5).toList(), reference.lessons.map { it.number })
        assertEquals(words.map { it.text(language) }.toSet(), reference.lessons.flatMap { it.words }.map { it.text }.toSet())
        assertTrue(words.all { it.meaning.isNotBlank() && it.meaningDistractors.size == 3 })
        assertEquals(CourseLesson(1, 0, 18), CourseLesson.active(track, emptySet()))

        val lexicon = SentenceUnlock.lexicon(words, language)
        val sentence = track.first { it.isSentence && "I" in it.text(language).split(' ') }
        val required = SentenceUnlock.requiredWordIds(sentence, language, lexicon)
        assertTrue(lexicon.getValue("i") in required)
        assertFalse(SentenceUnlock.isUnlocked(sentence, language, lexicon, emptySet(), 1))
        assertTrue(SentenceUnlock.isUnlocked(sentence, language, lexicon, required, 1))
    }
}